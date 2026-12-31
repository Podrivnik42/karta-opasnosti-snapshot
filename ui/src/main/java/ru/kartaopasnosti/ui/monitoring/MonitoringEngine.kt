package ru.kartaopasnosti.ui.monitoring

import android.content.Context
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.scan
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import ru.kartaopasnosti.data.history.SharedPreferencesEventHistoryStore
import ru.kartaopasnosti.data.early.EarlySignalMonitor
import ru.kartaopasnosti.data.early.EarlySignalState
import ru.kartaopasnosti.data.model.ConnectionStatus
import ru.kartaopasnosti.data.model.DangerEvent
import ru.kartaopasnosti.data.model.DangerMonitorState
import ru.kartaopasnosti.data.model.DangerRecord
import ru.kartaopasnosti.data.model.DangerUpdate
import ru.kartaopasnosti.data.model.DataSourceMode
import ru.kartaopasnosti.data.model.EarlySignal
import ru.kartaopasnosti.data.model.EarlySource
import ru.kartaopasnosti.data.model.RegionCatalog
import ru.kartaopasnosti.data.monitor.DangerMonitorReducer
import ru.kartaopasnosti.data.settings.AppSettings
import ru.kartaopasnosti.data.settings.DataStoreUserPreferencesRepository
import ru.kartaopasnosti.data.settings.SharedPreferencesSettingsRepository
import ru.kartaopasnosti.data.settings.UserPreferences
import ru.kartaopasnosti.data.settings.UserPreferencesRepository
import ru.kartaopasnosti.data.source.DangerDataSource
import ru.kartaopasnosti.data.source.DemoDangerDataSource
import ru.kartaopasnosti.data.source.DemoAlternationPreferences
import ru.kartaopasnosti.data.source.EarlySignalParser
import ru.kartaopasnosti.data.source.EarlyUpdate
import ru.kartaopasnosti.data.source.RemoteDangerDataSource
import ru.kartaopasnosti.data.source.fetchEarlySources
import ru.kartaopasnosti.data.support.SupportConfig
import ru.kartaopasnosti.data.support.SupportConfigLoader
import ru.kartaopasnosti.ui.alerts.AlertEffects
import ru.kartaopasnosti.ui.alerts.AndroidTextToSpeechAnnouncer
import ru.kartaopasnosti.ui.alerts.BellBlinkController
import ru.kartaopasnosti.ui.alerts.EarlySignalEffects
import ru.kartaopasnosti.ui.alerts.EarlyBannerController
import ru.kartaopasnosti.ui.alerts.EarlyNotificationLog
import ru.kartaopasnosti.ui.alerts.EventSpeechAnnouncer
import ru.kartaopasnosti.ui.alerts.ThreatBannerController
import ru.kartaopasnosti.ui.alerts.ToneAlertNotifier
import ru.kartaopasnosti.ui.map.CityHotPointsLoader
import ru.kartaopasnosti.ui.map.CityDirectory
import ru.kartaopasnosti.ui.map.CityDirectoryAssetLoader
import ru.kartaopasnosti.ui.map.routeCityForEvent
import ru.kartaopasnosti.ui.map.FederalRoads
import ru.kartaopasnosti.ui.map.FederalRoadsAssetLoader
import ru.kartaopasnosti.ui.map.RoadRoute
import ru.kartaopasnosti.ui.roads.RouteThreatPolicy
import ru.kartaopasnosti.ui.roads.orderEarlySignalsForRoute
import ru.kartaopasnosti.ui.roads.normalizeSelectedRouteRefs
import ru.kartaopasnosti.ui.logging.EventLog
import ru.kartaopasnosti.ui.logging.EventLogStatus
import ru.kartaopasnosti.ui.logging.FileEventLog
import ru.kartaopasnosti.ui.statistics.StatisticsJournal
import ru.kartaopasnosti.ui.statistics.toStatisticsRecord
import ru.kartaopasnosti.ui.chips.ChipSnapshotData
import ru.kartaopasnosti.ui.chips.ChipSnapshotStore

/** Состояние кнопки «Обновить карту» и короткой плашки результата у нижней кромки. */
data class MapRefreshState(
    val refreshing: Boolean = false,
    val message: String? = null,
    val messageId: Long = 0L,
)

/** Состояние Foreground Service для раздела диагностики. */
enum class MonitoringServiceState { STOPPED, ACTIVE, FAILED }

/**
 * Наблюдаемая диагностика мониторинга для «Состояния мониторинга» в настройках.
 * Времена хранятся как epoch millis и показываются в локальном поясе устройства.
 */
data class MonitoringDiagnostics(
    val serviceState: MonitoringServiceState = MonitoringServiceState.STOPPED,
    val failureReason: String? = null,
    val lastSuccessAt: Long? = null,
    val lastErrorAt: Long? = null,
    val lastErrorMessage: String? = null,
    val systemRestartedAt: Long? = null,
)

/**
 * Единый процессный движок мониторинга v0.9.
 *
 * Один экземпляр обслуживает Activity/ViewModel и Foreground Service: опрос источника,
 * событийную модель, журнал с дедупликацией, звук/вибрацию, колокольчик и верхнюю плашку.
 * Поэтому при переходе приложения в фон и обратно нет двух параллельных опросов и
 * повторных уведомлений. Опрос активен, когда приложение на переднем плане ИЛИ когда
 * пользователь включил фоновый мониторинг.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class MonitoringEngine private constructor(context: Context) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val settingsRepository = SharedPreferencesSettingsRepository(appContext)
    private val userPreferencesRepository: UserPreferencesRepository =
        DataStoreUserPreferencesRepository(appContext)
    private val historyStore = SharedPreferencesEventHistoryStore(appContext)
    private val notifier = ToneAlertNotifier(appContext)
    private val eventLog: FileEventLog = FileEventLog.create(appContext)
    val logStatus: StateFlow<EventLogStatus> = eventLog.logStatus
    private val earlyMonitor = EarlySignalMonitor()
    val earlyState: StateFlow<EarlySignalState> = earlyMonitor.state
    private val _earlySources = MutableStateFlow<List<EarlySource>>(emptyList())
    val earlySources: StateFlow<List<EarlySource>> = _earlySources.asStateFlow()
    private val earlyEffects = EarlySignalEffects(appContext, eventLog)
    private val earlyBannerController = EarlyBannerController(scope, eventLog = eventLog)
    val earlyBannerEvent: StateFlow<EarlySignal?> = earlyBannerController.event
    private val earlyNotificationLog = EarlyNotificationLog(eventLog)
    private var earlySourcesJob: Job? = null
    private val statisticsJournal = StatisticsJournal(appContext)
    private val speechAnnouncer: EventSpeechAnnouncer = AndroidTextToSpeechAnnouncer(appContext, eventLog)
    private val cityDirectory = runCatching { CityHotPointsLoader.load(appContext.assets) }.getOrNull()
    private val settlementsDirectory: CityDirectory? = runCatching {
        CityDirectoryAssetLoader.load(appContext.assets)
    }.getOrNull()
    private val roads: FederalRoads? = runCatching { FederalRoadsAssetLoader.load(appContext.assets) }.getOrNull()
    private val supportConfigLoader = SupportConfigLoader()

    /** Основные настройки источника/карты (SharedPreferences). */
    val settings: StateFlow<AppSettings> = settingsRepository.settings

    private val _userPreferences: MutableStateFlow<UserPreferences>
    /** Звук, «Мой регион» и фоновый мониторинг (DataStore Preferences). */
    val userPreferences: StateFlow<UserPreferences>

    private val _supportConfig = MutableStateFlow(SupportConfig())
    val supportConfig: StateFlow<SupportConfig> = _supportConfig.asStateFlow()

    private val bellBlinkController = BellBlinkController(scope, eventLog = eventLog)
    val bellBlinking: StateFlow<Boolean> = bellBlinkController.blinking
    private val threatBannerController = ThreatBannerController(scope, eventLog = eventLog)
    val bannerEvent: StateFlow<DangerEvent?> = threatBannerController.event

    private val _refreshState = MutableStateFlow(MapRefreshState())
    val refreshState: StateFlow<MapRefreshState> = _refreshState.asStateFlow()

    private val _diagnostics = MutableStateFlow(MonitoringDiagnostics())
    val diagnostics: StateFlow<MonitoringDiagnostics> = _diagnostics.asStateFlow()

    /** ТЗ-6: последний снапшот для чипов (rhb_report, chip_slices, tz5_reports). */
    private val chipSnapshotStore = ChipSnapshotStore()
    val chipSnapshots: StateFlow<ChipSnapshotData> = chipSnapshotStore.state

    private val manualUpdates = MutableSharedFlow<DangerUpdate>(extraBufferCapacity = 32)
    private var lastSuccessfulSignature: String? = null
    private var refreshJob: Job? = null
    private var refreshMessageJob: Job? = null
    private var supportConfigJob: Job? = null

    val monitorState: StateFlow<DangerMonitorState>

    private fun selectedRoutes(): List<RoadRoute> =
        _userPreferences.value.selectedRouteRefs.mapNotNull { roads?.find(it) }

    private fun routeRefForEvent(event: DangerEvent): String? =
        RouteThreatPolicy.matchAny(event.place, event.regionCode, cityDirectory, selectedRoutes())?.routeRef

    private fun routeRefForSignal(signal: EarlySignal): String? =
        RouteThreatPolicy.matchAny(signal, cityDirectory, selectedRoutes())?.routeRef

    init {
        // Полный перезапуск процесса начинает чередование DEMO заново; смена источника счётчик сохраняет.
        DemoAlternationPreferences(appContext).resetAtProcessStart()
        val initialPrefs = runBlocking { userPreferencesRepository.preferences.first() }
        if (settingsRepository.settings.value.myRegionCode == null && initialPrefs.selectedRegionCode != null) {
            settingsRepository.setMyRegionCode(initialPrefs.selectedRegionCode)
        }
        _userPreferences = MutableStateFlow(initialPrefs)
        userPreferences = _userPreferences.asStateFlow()

        val storedEvents = historyStore.load()
        runCatching {
            appContext.assets.open("early_sources.json").bufferedReader(Charsets.UTF_8).use { it.readText() }
        }.mapCatching { EarlySignalParser.parseSources(it) }
            .onSuccess { list -> if (list.isNotEmpty()) _earlySources.value = list }
            .onFailure { eventLog.log("R-SIGNAL", "bundled_sources_error ${it.message}") }
        val initialLastEventId = storedEvents.maxOfOrNull { it.id } ?: 0L
        val initialMonitorState = DangerMonitorState(
            events = storedEvents,
            nextEventId = initialLastEventId + 1L,
        )

        val activeSourceKey: Flow<AppSettings.ConnectionKey?> = combine(
            AppForegroundTracker.foreground,
            _userPreferences.map { it.backgroundMonitoringEnabled }.distinctUntilChanged(),
            settingsRepository.settings.map { it.connectionKey }.distinctUntilChanged(),
        ) { foreground, backgroundEnabled, key ->
            if (foreground || backgroundEnabled) key else null
        }.distinctUntilChanged()

        val pollingUpdates: Flow<DangerUpdate> = activeSourceKey.flatMapLatest { key ->
            if (key == null) {
                emptyFlow()
            } else {
                flow {
                    emit(DangerUpdate.Reset)
                    emitAll(createSource(key).observe())
                }
            }
        }

        monitorState = merge(pollingUpdates, manualUpdates)
            .onEach { update ->
                when (update) {
                    DangerUpdate.Reset -> {
                        earlyMonitor.reset()
                        earlyBannerController.reset("source_reset")
                        earlyNotificationLog.reset()
                        chipSnapshotStore.reset()
                    }
                    is DangerUpdate.Snapshot -> {
                        lastSuccessfulSignature = snapshotSignature(update.records)
                        _diagnostics.value = _diagnostics.value.copy(lastSuccessAt = update.receivedAt)
                    }

                    is DangerUpdate.Failure -> {
                        _diagnostics.value = _diagnostics.value.copy(
                            lastErrorAt = update.at,
                            lastErrorMessage = update.message,
                        )
                    }

                    else -> Unit
                }
            }
            .scan(initialMonitorState) { state, update ->
                val next = DangerMonitorReducer.reduce(state, update)
                if (update is DangerUpdate.Snapshot) {
                    val knownIds = state.events.mapTo(HashSet()) { it.id }
                    val freshCount = next.events.count { it.id !in knownIds }
                    eventLog.log(
                        "Snapshot",
                        "получен снапшот: записей=${update.records.size}, fresh событий=$freshCount",
                    )
                }
                next
            }
            .stateIn(scope, SharingStarted.Eagerly, initialMonitorState)

        val alertEffects = AlertEffects(
            notifier = notifier,
            bellBlinkController = bellBlinkController,
            threatBannerController = threatBannerController,
            initialLastEventId = initialLastEventId,
            isSoundEnabled = { _userPreferences.value.soundEnabled },
            isSelectedRegion = { code -> _userPreferences.value.selectedRegionCode == code },
            speechAnnouncer = speechAnnouncer,
            isTtsEnabled = { _userPreferences.value.ttsEnabled },
            cityNameForEvent = { event ->
                val place = event.place
                if (place.isNullOrBlank()) null else cityDirectory?.find(place)?.name ?: place
            },
            eventLog = eventLog,
            onEventRecorded = { event, now, stale ->
                val city = cityDirectory?.find(event.place)
                statisticsJournal.append(
                    event.toStatisticsRecord(now, stale, latitude = city?.lat, longitude = city?.lon),
                    now,
                )
            },
            routeRefForEvent = ::routeRefForEvent,
            routeCityForEvent = { event ->
                routeCityForEvent(roads?.find(routeRefForEvent(event)), event.place, cityDirectory, settlementsDirectory)
            },
        )
        scope.launch {
            monitorState.collect { state ->
                alertEffects.onEvents(
                    events = state.events,
                    now = System.currentTimeMillis(),
                    activeKeys = state.active.map { it.key }.toSet(),
                )
            }
        }
        scope.launch {
            monitorState
                .map { it.events }
                .distinctUntilChanged()
                .collect { events -> historyStore.save(events) }
        }
        scope.launch {
            settingsRepository.settings.map { it.earlySignalsEnabled }.distinctUntilChanged()
                .collect { enabled ->
                    if (!enabled) {
                        earlyMonitor.reset()
                        earlyBannerController.reset("early_disabled")
                        earlyNotificationLog.reset()
                    }
                }
        }
        scope.launch {
            while (true) {
                delay(1_000L)
                val now = System.currentTimeMillis()
                val changes = earlyMonitor.tick(now)
                changes.forEach { change ->
                    eventLog.log("R-SIGNAL", "status id=${change.id} ${change.from.wireValue}->${change.to.wireValue}")
                }
                earlyNotificationLog.sync(earlyMonitor.state.value.signals, now)
            }
        }
        scope.launch {
            monitorState.map { it.events }.distinctUntilChanged().collect { events ->
                val linked = earlyMonitor.reconcileOfficial(events, System.currentTimeMillis())
                if (linked.isNotEmpty()) {
                    eventLog.log("R-SIGNAL", "official_link count=${linked.size} delay=${linked.mapNotNull { it.delayMinutes }}")
                }
                earlyNotificationLog.sync(earlyMonitor.state.value.signals, System.currentTimeMillis())
            }
        }
        scope.launch {
            bannerEvent.collect { event ->
                earlyBannerController.onBattleBannerVisible(event != null)
                if (event != null) earlyEffects.yieldToBattle()
            }
        }

        // config.json загружается при старте приложения, а не вшивается в APK.
        refreshSupportConfig()
    }

    private fun createSource(key: AppSettings.ConnectionKey): DangerDataSource = when (key.mode) {
        DataSourceMode.DEMO -> DemoDangerDataSource(
            alternationStore = DemoAlternationPreferences(appContext),
            myRegionCode = { settingsRepository.settings.value.myRegionCode },
        )
        DataSourceMode.REMOTE -> RemoteDangerDataSource(
            urlProvider = { key.url },
            pollIntervalMillis = key.pollIntervalSeconds * 1_000L,
            onPoll = { message -> eventLog.log("Poll", message) },
            earlyEnabled = { settingsRepository.settings.value.earlySignalsEnabled },
            onEarly = { update -> handleEarlyUpdate(update) },
            onSnapshotBody = { body -> chipSnapshotStore.ingest(body, System.currentTimeMillis()) },
        )
    }

    /** ТЗ-6: пересчёт чипов из последнего снапшота без сетевого запроса. */
    fun refreshChipsFromSnapshot() {
        chipSnapshotStore.recompute(System.currentTimeMillis())
    }

    private fun handleEarlyUpdate(update: EarlyUpdate) {
        if (!settingsRepository.settings.value.earlySignalsEnabled) return
        when (update) {
            is EarlyUpdate.Snapshot -> {
                val result = earlyMonitor.apply(update.signals, update.receivedAt)
                eventLog.log(
                    "R-SIGNAL",
                    "получен r_signals: ${update.signals.size}; новых=${result.added.size}; новых активных=${result.newlyActive.size}",
                )
                result.changes.forEach { change ->
                    eventLog.log("R-SIGNAL", "status id=${change.id} ${change.from.wireValue}->${change.to.wireValue}")
                }
                result.added.forEach { signal ->
                    eventLog.log(
                        "R-SIGNAL",
                        "получен сигнал id=${signal.id} region=${signal.regionCode} type=${signal.type.wireValue} " +
                            "status=${signal.status.wireValue}",
                    )
                }
                earlyNotificationLog.sync(earlyMonitor.state.value.signals, update.receivedAt)
                if (result.newlyActive.isNotEmpty()) {
                    val ordered = orderEarlySignalsForRoute(result.newlyActive) { routeRefForSignal(it) != null }
                    earlyBannerController.onNewSignals(result.newlyActive)
                    earlyEffects.onNewActiveSignals(
                        ordered,
                        settingsRepository.settings.value.earlySoundEnabled,
                        routeRefForSignal = ::routeRefForSignal,
                        routeCityForSignal = { signal ->
                            routeCityForEvent(
                                roads?.find(routeRefForSignal(signal)), signal.place,
                                cityDirectory, settlementsDirectory,
                            )
                        },
                    )
                }
            }
            is EarlyUpdate.Failure -> {
                earlyMonitor.onFailure(update.message, update.at)
                eventLog.log("R-SIGNAL", "ошибка: ${update.message}")
            }
        }
    }

    fun setSourceMode(mode: DataSourceMode) = settingsRepository.setSourceMode(mode)

    /** Логирование переходов камеры в общий файловый лог v0.9.9. */
    internal fun logUiEvent(tag: String, message: String) = eventLog.log(tag, message)

    fun setRemoteUrl(url: String) = settingsRepository.setRemoteUrl(url)

    fun setPollIntervalSeconds(seconds: Int) = settingsRepository.setPollIntervalSeconds(seconds)

    fun setAutoZoomEnabled(enabled: Boolean) = settingsRepository.setAutoZoomEnabled(enabled)

    fun setEarlySignalsEnabled(enabled: Boolean) = settingsRepository.setEarlySignalsEnabled(enabled)

    fun setEarlySoundEnabled(enabled: Boolean) = settingsRepository.setEarlySoundEnabled(enabled)

    /** A-1 v0.10.40: тумблер «Слой трасс» (по умолчанию включён). */
    fun setRoadsLayerEnabled(enabled: Boolean) = settingsRepository.setRoadsLayerEnabled(enabled)

    /** Р-26.3/2а: тумблер «Слой рек» (по умолчанию включён). */
    fun setRiversLayerEnabled(enabled: Boolean) = settingsRepository.setRiversLayerEnabled(enabled)

    /** Переключает звук и вибрацию; значение сразу доступно движку и сохраняется в DataStore. */
    fun toggleSound() {
        val next = !_userPreferences.value.soundEnabled
        _userPreferences.value = _userPreferences.value.copy(soundEnabled = next)
        scope.launch {
            runCatching { userPreferencesRepository.setSoundEnabled(next) }
        }
    }

    /** Устанавливает «Мой регион» (null снимает выбор); сохраняется в DataStore. */
    fun setSelectedRegionCode(code: String?) {
        setSelectedRegionCodes(listOfNotNull(code))
    }

    /** Д-3: несколько регионов; первый — приоритетный «Мой регион» (TTS/карта при запуске). */
    fun setSelectedRegionCodes(codes: List<String>) {
        val normalized = codes.mapNotNull { RegionCatalog.find(it)?.code }.distinct()
        _userPreferences.value = _userPreferences.value.copy(
            selectedRegionCodes = normalized,
            selectedRegionCode = normalized.firstOrNull(),
        )
        settingsRepository.setMyRegionCode(normalized.firstOrNull())
        scope.launch {
            runCatching { userPreferencesRepository.setSelectedRegionCodes(normalized) }
        }
    }

    /** Мультивыбор федеральных трасс; пустой список сбрасывает выбор. */
    fun setSelectedRouteRefs(refs: List<String>) {
        val normalized = normalizeSelectedRouteRefs(refs, roads)
        _userPreferences.value = _userPreferences.value.copy(selectedRouteRefs = normalized)
        scope.launch {
            runCatching { userPreferencesRepository.setSelectedRouteRefs(normalized) }
                .onFailure { eventLog.log("Route", "persist_error ${it.message}") }
        }
        eventLog.log("Route", "selected=${normalized.joinToString(",").ifEmpty { "none" }}")
    }

    /** Д-6: очистка только истории ленты; активные угрозы и остальные данные не меняются. */
    fun clearEventHistory() {
        manualUpdates.tryEmit(DangerUpdate.ClearHistory)
        eventLog.log("History", "cleared")
    }

    /** Осознанное включение/выключение фонового Foreground Service; сохраняется в DataStore. */
    fun setBackgroundMonitoringEnabled(enabled: Boolean) {
        _userPreferences.value = _userPreferences.value.copy(backgroundMonitoringEnabled = enabled)
        if (!enabled) {
            _diagnostics.value = _diagnostics.value.copy(
                serviceState = MonitoringServiceState.STOPPED,
                failureReason = null,
                systemRestartedAt = null,
            )
        }
        scope.launch {
            runCatching { userPreferencesRepository.setBackgroundMonitoringEnabled(enabled) }
        }
    }

    /** Успешный startForeground в onStartCommand: сервис реально активен. */
    fun onServiceStarted(restartedBySystem: Boolean, now: Long = System.currentTimeMillis()) {
        _diagnostics.value = _diagnostics.value.copy(
            serviceState = MonitoringServiceState.ACTIVE,
            failureReason = null,
            systemRestartedAt = if (restartedBySystem) now else _diagnostics.value.systemRestartedAt,
        )
    }

    /** onDestroy сервиса; статус FAILED с причиной не затирается обычной остановкой. */
    fun onServiceStopped() {
        val current = _diagnostics.value
        if (current.serviceState == MonitoringServiceState.FAILED) return
        _diagnostics.value = current.copy(serviceState = MonitoringServiceState.STOPPED)
    }

    /** Записывает причину падения запуска/работы сервиса в наблюдаемое состояние. */
    fun reportServiceFailure(error: Throwable) {
        reportServiceFailure(describeServiceFailure(error))
    }

    fun reportServiceFailure(reason: String) {
        val safeReason = reason.trim().ifEmpty { "неизвестная причина" }
        _diagnostics.value = _diagnostics.value.copy(
            serviceState = MonitoringServiceState.FAILED,
            failureReason = safeReason,
        )
    }

    /** Осознанное включение/выключение TTS-озвучки; по умолчанию включена, хранится в DataStore. */
    fun setTtsEnabled(enabled: Boolean) {
        _userPreferences.value = _userPreferences.value.copy(ttsEnabled = enabled)
        scope.launch {
            runCatching { userPreferencesRepository.setTtsEnabled(enabled) }
        }
    }

    /** Повторно загружает config.json (вызывается при входе в настройки). */
    fun refreshSupportConfig() {
        supportConfigJob?.cancel()
        supportConfigJob = scope.launch {
            val snapshotUrl = settingsRepository.settings.value.remoteUrl
            _supportConfig.value = supportConfigLoader.load(snapshotUrl)
        }
        refreshEarlySources()
    }

    private fun refreshEarlySources() {
        earlySourcesJob?.cancel()
        earlySourcesJob = scope.launch {
            val snapshotUrl = settingsRepository.settings.value.remoteUrl
            runCatching { fetchEarlySources(snapshotUrl) }
                .onSuccess { list ->
                    if (list.isNotEmpty()) {
                        _earlySources.value = list
                        eventLog.log("R-SIGNAL", "sources_config count=${list.size}")
                    }
                }
                .onFailure { eventLog.log("R-SIGNAL", "sources_config_error ${it.message}") }
        }
    }

    /**
     * Немедленный опрос REMOTE вне 30-секундного таймера с cache-busting ?v=<timestamp>.
     * Спиннер ограничен 2 секундами. Неизменившиеся данные не создают новых событий,
     * звуков и автозума; результат показывается короткой плашкой у нижней кромки карты.
     */
    fun refreshNow() {
        if (refreshJob?.isActive == true) return
        refreshMessageJob?.cancel()
        _refreshState.value = _refreshState.value.copy(refreshing = true, message = null)
        val settingsSnapshot = settingsRepository.settings.value
        refreshJob = scope.launch {
            val previousSignature = lastSuccessfulSignature
            val message: String
            if (settingsSnapshot.sourceMode != DataSourceMode.REMOTE) {
                // DEMO — локальный генератор без сети: принудительно обновлять нечего.
                message = "Нет изменений"
            } else {
                val remote = RemoteDangerDataSource(
                    urlProvider = { settingsSnapshot.remoteUrl },
                    pollIntervalMillis = settingsSnapshot.normalizedPollIntervalSeconds * 1_000L,
                    onPoll = { message -> eventLog.log("Poll", message) },
                    earlyEnabled = { settingsRepository.settings.value.earlySignalsEnabled },
                    onEarly = { update -> handleEarlyUpdate(update) },
                    onSnapshotBody = { body -> chipSnapshotStore.ingest(body, System.currentTimeMillis()) },
                )
                val result = withTimeoutOrNull(MANUAL_REFRESH_TIMEOUT_MS) { remote.refreshNow() }
                when (result) {
                    is DangerUpdate.Snapshot -> {
                        val newSignature = snapshotSignature(result.records)
                        message = if (previousSignature == null || previousSignature != newSignature) {
                            "Карта обновлена ${formatTime(result.receivedAt)}"
                        } else {
                            "Нет изменений"
                        }
                        manualUpdates.emit(result)
                    }

                    is DangerUpdate.Failure -> {
                        message = "Источник недоступен"
                        manualUpdates.emit(result)
                    }

                    else -> {
                        message = "Источник недоступен"
                        manualUpdates.emit(
                            DangerUpdate.Failure(
                                "Сервер не ответил вовремя",
                                System.currentTimeMillis(),
                            ),
                        )
                    }
                }
            }
            val messageId = _refreshState.value.messageId + 1L
            _refreshState.value = MapRefreshState(
                refreshing = false,
                message = message,
                messageId = messageId,
            )
            refreshMessageJob = scope.launch {
                delay(REFRESH_MESSAGE_DURATION_MS)
                if (_refreshState.value.messageId == messageId) {
                    _refreshState.value = _refreshState.value.copy(message = null)
                }
            }
        }
    }

    private fun snapshotSignature(records: List<DangerRecord>): String =
        records.sortedWith(
            compareBy<DangerRecord>(
                { it.regionCode },
                { it.dangerType.wireValue },
                { it.level.wireValue },
                { it.status.wireValue },
                { it.activatedAt.orEmpty() },
            ),
        ).joinToString(";") { record ->
            listOf(
                record.regionCode,
                record.dangerType.wireValue,
                record.level.wireValue,
                record.status.wireValue,
                record.activatedAt.orEmpty(),
            ).joinToString(":")
        }

    private fun formatTime(epochMillis: Long): String = formatLocalTime(epochMillis)

    companion object {
        private const val MANUAL_REFRESH_TIMEOUT_MS = 2_000L
        private const val REFRESH_MESSAGE_DURATION_MS = 3_000L
        @Volatile
        private var instance: MonitoringEngine? = null

        fun getInstance(context: Context): MonitoringEngine =
            instance ?: synchronized(this) {
                instance ?: MonitoringEngine(context.applicationContext).also { instance = it }
            }
    }
}
