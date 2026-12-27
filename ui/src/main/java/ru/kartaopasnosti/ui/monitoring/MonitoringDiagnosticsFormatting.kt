package ru.kartaopasnosti.ui.monitoring

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val RUSSIAN_ZONE_LABELS = mapOf(
    "Europe/Kaliningrad" to "КЛГ",
    "Europe/Moscow" to "МСК",
    "Europe/Kirov" to "МСК",
    "Europe/Volgograd" to "ВЛГ",
    "Europe/Astrakhan" to "АСТ",
    "Europe/Saratov" to "САР",
    "Europe/Samara" to "САМ",
    "Europe/Ulyanovsk" to "УЛЬ",
    "Asia/Yekaterinburg" to "ЕКБ",
    "Asia/Omsk" to "ОМСК",
    "Asia/Novosibirsk" to "НСК",
    "Asia/Barnaul" to "БРН",
    "Asia/Tomsk" to "ТОМ",
    "Asia/Novokuznetsk" to "КРТ",
    "Asia/Krasnoyarsk" to "КРСК",
    "Asia/Irkutsk" to "ИРК",
    "Asia/Chita" to "ЧИТ",
    "Asia/Yakutsk" to "ЯКТ",
    "Asia/Vladivostok" to "ВЛД",
    "Asia/Magadan" to "МАГ",
    "Asia/Sakhalin" to "САХ",
    "Asia/Kamchatka" to "ПКТ",
    "Asia/Anadyr" to "АНД",
)

/** Короткая метка пояса в текущей локали; для русского — принятые в РФ аббревиатуры. */
fun localZoneLabel(
    epochMillis: Long,
    zone: ZoneId = ZoneId.systemDefault(),
    locale: Locale = Locale.getDefault(),
): String {
    if (locale.language == "ru") RUSSIAN_ZONE_LABELS[zone.id]?.let { return it }
    return DateTimeFormatter.ofPattern("z", locale).format(Instant.ofEpochMilli(epochMillis).atZone(zone))
}

/**
 * Локальное время устройства с короткой меткой его пояса в текущей локали
 * (например «23:37 НСК»). Зона и локаль параметризованы для фиксированных тестов.
 */
fun formatLocalTime(
    epochMillis: Long?,
    pattern: String = "HH:mm z",
    zone: ZoneId = ZoneId.systemDefault(),
    locale: Locale = Locale.getDefault(),
): String {
    if (epochMillis == null) return "—"
    if (pattern == "z") return localZoneLabel(epochMillis, zone, locale)
    val withZone = pattern.endsWith(" z")
    val basePattern = if (withZone) pattern.removeSuffix(" z") else pattern
    val base = DateTimeFormatter.ofPattern(basePattern, locale).format(Instant.ofEpochMilli(epochMillis).atZone(zone))
    return if (withZone) "$base ${localZoneLabel(epochMillis, zone, locale)}" else base
}

/** Точный текст статуса для раздела «Состояние мониторинга». */
fun monitoringStatusText(diagnostics: MonitoringDiagnostics): String = when (diagnostics.serviceState) {
    MonitoringServiceState.ACTIVE -> "Сервис активен"
    MonitoringServiceState.STOPPED -> "Сервис остановлен"
    MonitoringServiceState.FAILED -> "Падает: ${diagnostics.failureReason ?: "неизвестная причина"}"
}

/** Д-5: три честных состояния карточки — по тумблеру и фактическому сервису, не по lastError. */
enum class MonitoringCardState { BACKGROUND_DISABLED, SUSPENDED_BY_SYSTEM, WORKING }

fun monitoringCardState(backgroundEnabled: Boolean, diagnostics: MonitoringDiagnostics): MonitoringCardState =
    when {
        !backgroundEnabled -> MonitoringCardState.BACKGROUND_DISABLED
        diagnostics.serviceState == MonitoringServiceState.ACTIVE -> MonitoringCardState.WORKING
        else -> MonitoringCardState.SUSPENDED_BY_SYSTEM
    }

fun monitoringCardStatusText(state: MonitoringCardState): String = when (state) {
    MonitoringCardState.BACKGROUND_DISABLED -> "Фоновый режим выключен в настройках приложения"
    MonitoringCardState.SUSPENDED_BY_SYSTEM -> "Фоновый сервис приостановлен системой"
    MonitoringCardState.WORKING -> "Работает"
}

fun monitoringCardHintText(state: MonitoringCardState): String? = when (state) {
    MonitoringCardState.BACKGROUND_DISABLED -> "Данные обновляются при открытии приложения"
    MonitoringCardState.SUSPENDED_BY_SYSTEM -> "Проверьте настройки батареи и автозапуск"
    MonitoringCardState.WORKING -> null
}
