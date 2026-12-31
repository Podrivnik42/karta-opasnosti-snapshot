package ru.kartaopasnosti.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import ru.kartaopasnosti.data.model.ActiveDanger
import ru.kartaopasnosti.data.model.ConnectionStatus
import ru.kartaopasnosti.data.model.DangerEvent
import ru.kartaopasnosti.data.model.DataSourceMode
import ru.kartaopasnosti.data.model.EarlySignal
import ru.kartaopasnosti.data.model.EarlySource
import ru.kartaopasnosti.data.settings.AppSettings
import ru.kartaopasnosti.data.settings.UserPreferences
import ru.kartaopasnosti.data.support.SupportConfig
import ru.kartaopasnosti.ui.alerts.ThreatBannerController
import ru.kartaopasnosti.ui.autozoom.AutoZoomSnapshot
import ru.kartaopasnosti.ui.autozoom.autoZoomAfterBanner
import ru.kartaopasnosti.ui.logging.EventLogStatus
import ru.kartaopasnosti.ui.monitoring.MapRefreshState
import ru.kartaopasnosti.ui.monitoring.MonitoringDiagnostics
import ru.kartaopasnosti.ui.monitoring.MonitoringEngine
import ru.kartaopasnosti.ui.chips.ChipSnapshotData

/** Полное состояние экрана карты, настроек, автозума, звука, плашки и сервисных подсказок. */
data class DangerScreenState(
    val settings: AppSettings = AppSettings(),
    val active: List<ActiveDanger> = emptyList(),
    val events: List<DangerEvent> = emptyList(),
    val connection: ConnectionStatus = ConnectionStatus.CONNECTING,
    val errorMessage: String? = null,
    val lastSuccessAt: Long? = null,
    val autoZoom: AutoZoomSnapshot = AutoZoomSnapshot(),
    val bellBlinking: Boolean = false,
    val soundEnabled: Boolean = true,
    /** Только самое новое событие ALERT; null, когда 10-секундный показ завершён. */
    val bannerEvent: DangerEvent? = null,
    val selectedRegionCode: String? = null,
    val selectedRegionCodes: List<String> = emptyList(),
    val selectedRouteRefs: List<String> = emptyList(),
    val backgroundMonitoringEnabled: Boolean = false,
    /** Системная TTS-озвучка новых событий; по умолчанию включена. */
    val ttsEnabled: Boolean = true,
    /** Диагностика Foreground Service, последних опросов/ошибок и системных перезапусков. */
    val monitoring: MonitoringDiagnostics = MonitoringDiagnostics(),
    val logStatus: EventLogStatus = EventLogStatus.Idle,
    val supportConfig: SupportConfig = SupportConfig(),
    val mapRefreshing: Boolean = false,
    val mapRefreshMessage: String? = null,
    val mapRefreshMessageId: Long = 0L,
    val earlySignals: List<EarlySignal> = emptyList(),
    val earlySources: List<EarlySource> = emptyList(),
    val earlyLastSuccessAt: Long? = null,
    val earlyError: String? = null,
    /** Текущая ранняя on-screen плашка (отдельный planned=10с FIFO; не боевой bannerEvent). */
    val earlyBannerSignal: EarlySignal? = null,
    /** ТЗ-6: данные чипов из последнего снапшота (rhb_report, срезы, tz5_reports). */
    val chips: ChipSnapshotData = ChipSnapshotData(),
)

private data class AlertOverlayState(
    val autoZoom: AutoZoomSnapshot = AutoZoomSnapshot(),
    val bellBlinking: Boolean = false,
    val bannerEvent: DangerEvent? = null,
)

private data class ExtraOverlayState(
    val supportConfig: SupportConfig = SupportConfig(),
    val refresh: MapRefreshState = MapRefreshState(),
    val diagnostics: MonitoringDiagnostics = MonitoringDiagnostics(),
    val logStatus: EventLogStatus = EventLogStatus.Idle,
    val earlySignals: List<EarlySignal> = emptyList(),
    val earlySources: List<EarlySource> = emptyList(),
    val earlyLastSuccessAt: Long? = null,
    val earlyError: String? = null,
    val earlyBannerSignal: EarlySignal? = null,
    val chips: ChipSnapshotData = ChipSnapshotData(),
)

/**
 * UI-адаптер v0.9. Опрос, событийная история, звук, колокольчик и верхняя плашка
 * принадлежат единому [MonitoringEngine], общему с Foreground Service. ViewModel
 * добавляет только зависящий от экрана автозум (удержание региона 5 секунд)
 * и собирает состояние для Compose.
 */
class DangerViewModel(private val engine: MonitoringEngine) : ViewModel() {

    private val _autoZoom = MutableStateFlow(AutoZoomSnapshot())
    /** Состояние для Compose; пока экран не подписан, комбинация не считается. */
    val uiState: StateFlow<DangerScreenState>

    init {
        // Единственный источник автозума v0.9.9 — смена активной плашки.
        viewModelScope.launch {
            combine(
                engine.bannerEvent,
                engine.settings.map { it.autoZoomEnabled }.distinctUntilChanged(),
            ) { event, enabled -> event to enabled }
                .collect { (event, enabled) ->
                    val previous = _autoZoom.value
                    val next = autoZoomAfterBanner(previous, event, enabled)
                    if (next != previous) {
                        _autoZoom.value = next
                        if (event != null) engine.logUiEvent("Banner", "зум: id=${event.id}, region=${event.regionCode}")
                        else if (next.returnToOverview) engine.logUiEvent("Banner", "возврат к обзору: плашка скрыта")
                    }
                }
        }

        val alertOverlays = combine(
            _autoZoom,
            engine.bellBlinking,
            engine.bannerEvent,
        ) { autoZoom, bellBlinking, bannerEvent ->
            AlertOverlayState(
                autoZoom = autoZoom,
                bellBlinking = bellBlinking,
                bannerEvent = bannerEvent,
            )
        }
        val earlyUi = combine(
            engine.earlyState,
            engine.earlySources,
            engine.earlyBannerEvent,
        ) { earlyState, earlySources, earlyBannerSignal ->
            Triple(earlyState, earlySources, earlyBannerSignal)
        }
        val extraOverlays = combine(
            engine.supportConfig,
            engine.refreshState,
            engine.diagnostics,
            engine.logStatus,
            combine(earlyUi, engine.chipSnapshots) { early, chips -> early to chips },
        ) { supportConfig, refresh, diagnostics, logStatus, earlyAndChips ->
            val (early, chips) = earlyAndChips
            ExtraOverlayState(
                supportConfig = supportConfig,
                refresh = refresh,
                diagnostics = diagnostics,
                logStatus = logStatus,
                earlySignals = early.first.signals,
                earlySources = early.second,
                earlyLastSuccessAt = early.first.lastSuccessAt,
                earlyError = early.first.lastError,
                earlyBannerSignal = early.third,
                chips = chips,
            )
        }

        val initialPreferences = engine.userPreferences.value
        uiState = combine(
            engine.settings,
            engine.monitorState,
            engine.userPreferences,
            alertOverlays,
            extraOverlays,
        ) { settings, monitor, preferences, alerts, extras ->
            DangerScreenState(
                settings = settings,
                active = monitor.active,
                events = monitor.events,
                connection = monitor.connection,
                errorMessage = monitor.errorMessage,
                lastSuccessAt = monitor.lastSuccessAt,
                autoZoom = alerts.autoZoom,
                bellBlinking = alerts.bellBlinking,
                soundEnabled = preferences.soundEnabled,
                bannerEvent = alerts.bannerEvent,
                selectedRegionCode = preferences.selectedRegionCode,
                selectedRegionCodes = preferences.selectedRegionCodes,
                selectedRouteRefs = preferences.selectedRouteRefs,
                backgroundMonitoringEnabled = preferences.backgroundMonitoringEnabled,
                ttsEnabled = preferences.ttsEnabled,
                monitoring = extras.diagnostics,
                logStatus = extras.logStatus,
                supportConfig = extras.supportConfig,
                mapRefreshing = extras.refresh.refreshing,
                mapRefreshMessage = extras.refresh.message,
                mapRefreshMessageId = extras.refresh.messageId,
                earlySignals = extras.earlySignals,
                earlySources = extras.earlySources,
                earlyLastSuccessAt = extras.earlyLastSuccessAt,
                earlyError = extras.earlyError,
                earlyBannerSignal = extras.earlyBannerSignal,
                chips = extras.chips,
            )
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = DangerScreenState(
                settings = engine.settings.value,
                events = engine.monitorState.value.events,
                active = engine.monitorState.value.active,
                soundEnabled = initialPreferences.soundEnabled,
                selectedRegionCode = initialPreferences.selectedRegionCode,
                selectedRegionCodes = initialPreferences.selectedRegionCodes,
                selectedRouteRefs = initialPreferences.selectedRouteRefs,
                backgroundMonitoringEnabled = initialPreferences.backgroundMonitoringEnabled,
                ttsEnabled = initialPreferences.ttsEnabled,
                monitoring = engine.diagnostics.value,
                logStatus = engine.logStatus.value,
                supportConfig = engine.supportConfig.value,
                earlySignals = engine.earlyState.value.signals,
                earlySources = engine.earlySources.value,
                earlyLastSuccessAt = engine.earlyState.value.lastSuccessAt,
                earlyError = engine.earlyState.value.lastError,
                chips = engine.chipSnapshots.value,
            ),
        )
    }

    fun setSourceMode(mode: DataSourceMode) = engine.setSourceMode(mode)

    fun setRemoteUrl(url: String) = engine.setRemoteUrl(url)

    fun setPollIntervalSeconds(seconds: Int) = engine.setPollIntervalSeconds(seconds)

    fun setAutoZoomEnabled(enabled: Boolean) = engine.setAutoZoomEnabled(enabled)

    /** Ручной жест гасит текущую команду камере; следующий баннер снова её включит. */
    fun cancelAutoZoom() {
        if (_autoZoom.value != AutoZoomSnapshot()) _autoZoom.value = AutoZoomSnapshot()
    }

    fun toggleSound() = engine.toggleSound()

    fun setSelectedRegionCode(code: String?) = engine.setSelectedRegionCode(code)

    fun setSelectedRegionCodes(codes: List<String>) = engine.setSelectedRegionCodes(codes)

    fun setSelectedRouteRefs(refs: List<String>) = engine.setSelectedRouteRefs(refs)

    fun clearEventHistory() = engine.clearEventHistory()

    fun setBackgroundMonitoringEnabled(enabled: Boolean) =
        engine.setBackgroundMonitoringEnabled(enabled)

    fun setTtsEnabled(enabled: Boolean) = engine.setTtsEnabled(enabled)

    fun setEarlySignalsEnabled(enabled: Boolean) = engine.setEarlySignalsEnabled(enabled)

    fun setEarlySoundEnabled(enabled: Boolean) = engine.setEarlySoundEnabled(enabled)

    fun setRoadsLayerEnabled(enabled: Boolean) = engine.setRoadsLayerEnabled(enabled)

    fun setRiversLayerEnabled(enabled: Boolean) = engine.setRiversLayerEnabled(enabled)

    /** Записывает причину исключения ContextCompat.startForegroundService в диагностику. */
    fun reportServiceStartFailure(error: Throwable) = engine.reportServiceFailure(error)

    fun refreshSupportConfig() = engine.refreshSupportConfig()

    fun refreshMapNow() = engine.refreshNow()

    /** ТЗ-6: пересчёт чипов из последнего снапшота, без сети. */
    fun refreshChipsFromSnapshot() = engine.refreshChipsFromSnapshot()

    fun logFeedPanelDiagnostic(message: String) = engine.logUiEvent("FeedPanel", message)

    companion object {
        /** Фабрика для получения ViewModel в Activity без DI-фреймворка. */
        fun factory(engine: MonitoringEngine): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                DangerViewModel(engine)
            }
        }
    }
}
