package ru.kartaopasnosti.ui.chips

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.round
import ru.kartaopasnosti.ui.theme.DangerColors

private fun formatDateTime(epochMillis: Long, zone: ZoneId): String =
    Instant.ofEpochMilli(epochMillis).atZone(zone).format(DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm"))

/**
 * ТЗ-6: чип «МЕТЕОДАННЫЕ» (APK, паритет веб v02.12).
 * Свёрнутый вид — только название; раскрытый — город, погода, города региона.
 * Реальное время: не привязано к срезам 06:00/18:00.
 */
@Composable
fun WeatherScreen(
    regionCode: String,
    regionName: String,
    cities: List<WeatherCity>,
    cache: WeatherCache?,
    selectedCityId: String?,
    loading: Boolean,
    error: String?,
    slice: ChipSlice,
    nowMillis: Long,
    refresh: ChipRefreshUi,
    onRefresh: () -> Unit,
    onSelectCity: (String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val uriHandler = LocalUriHandler.current
    val zone = runCatching { ZoneId.of(cache?.timezone ?: slice.zoneId) }.getOrDefault(ZoneId.of(slice.zoneId))
    val city = cities.firstOrNull { it.id == selectedCityId } ?: cities.firstOrNull()
    val wx = cache?.cities?.firstOrNull { it.cityId == city?.id }
    ChipScreenFrame(
        title = "МЕТЕОДАННЫЕ",
        onBack = onBack,
        modifier = modifier,
        refresh = refresh,
        onRefresh = onRefresh,
        sliceText = "Реальное время — по состоянию на ${formatDateTime(nowMillis, zone)} (${zone.id})",
        exportText = ChipExports.weather(cache, city?.id, slice, regionCode, nowMillis),
        exportTitle = "МЕТЕОДАННЫЕ",
    ) {
        Text(
            "Погода по населённому пункту. Регион: $regionName ($regionCode).",
            color = DangerColors.TextSecondary, fontSize = 12.sp, lineHeight = 17.sp,
        )
        ChipSectionTitle("ВЫБРАННЫЙ ГОРОД")
        if (wx == null || wx.temperature == null) {
            ChipCard {
                Text(
                    if (loading) "Загрузка…" else "Данные погоды недоступны",
                    color = DangerColors.Warning, fontSize = 12.sp, lineHeight = 17.sp,
                )
                Text("Источник: Open-Meteo", color = DangerColors.TextMuted, fontSize = 10.5.sp)
            }
        } else {
            ChipCard {
                Text(city?.name ?: wx.name, color = DangerColors.Accent, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.8.sp)
                Text(
                    "${weatherWmoLabel(wx.weatherCode)} · 🌡 ${formatTemp(wx.temperature)} (ощущ. ${formatTemp(wx.apparent)})",
                    color = DangerColors.TextPrimary, fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.Bold,
                )
                Text(
                    "Ветер: ${formatWind(wx.windSpeed)}, ${weatherWindDirection(wx.windDirection)} (${round(wx.windDirection ?: 0.0).toInt()}°)",
                    color = DangerColors.TextSecondary, fontSize = 11.5.sp, lineHeight = 16.sp,
                )
                Text("Влажность: ${wx.humidity?.let { "${it.toInt()}%" } ?: "—"}", color = DangerColors.TextSecondary, fontSize = 11.5.sp)
                if ((wx.precipitation ?: 0.0) > 0.0) {
                    Text("Осадки: ${formatPrecip(wx.precipitation)}", color = DangerColors.Warning, fontSize = 11.5.sp)
                }
                Text(
                    "🌅 Восход: ${weatherHHMM(wx.sunrise)} · 🌇 Закат: ${weatherHHMM(wx.sunset)} · таймзона ${wx.timezone}",
                    color = DangerColors.TextSecondary, fontSize = 11.5.sp, lineHeight = 16.sp,
                )
                Text("Обновлено: ${formatHHMM(cache.fetchedAtMillis, zone)}", color = DangerColors.TextSecondary, fontSize = 10.5.sp)
                Text(
                    "Источник: Open-Meteo · высота " + (wx.elevation?.let { "${round(it).toInt()} м" } ?: "—"),
                    color = DangerColors.TextMuted, fontSize = 10.5.sp,
                )
            }
        }
        ChipSectionTitle("ГОРОДА РЕГИОНА · ${cities.size}")
        for (x in cities) {
            val q = cache?.cities?.firstOrNull { it.cityId == x.id }
            val active = city != null && x.id == city.id
            val shape = RoundedCornerShape(11.dp)
            Column(
                modifier = Modifier.padding(vertical = 2.dp).fillMaxWidth().clip(shape)
                    .background(if (active) DangerColors.PanelSoft else DangerColors.Panel.copy(alpha = 0.9f))
                    .border(1.dp, if (active) DangerColors.Accent.copy(alpha = 0.8f) else DangerColors.Border, shape)
                    .clickable { onSelectCity(x.id) }
                    .padding(horizontal = 12.dp, vertical = 7.dp),
            ) {
                Text(x.name, color = DangerColors.TextPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                Text(
                    if (q == null || q.temperature == null) "—" else
                        "${weatherWmoLabel(q.weatherCode)} · ${formatTemp(q.temperature)} (ощущ. ${formatTemp(q.apparent)}) · " +
                            "ветер ${formatWind(q.windSpeed)} ${weatherWindDirection(q.windDirection)} · влажн. ${q.humidity?.let { "${it.toInt()}%" } ?: "—"}",
                    color = DangerColors.TextSecondary, fontSize = 11.sp, lineHeight = 15.sp,
                )
            }
        }
        if (error != null) {
            val message = "Сеть недоступна. " + if (cache != null) {
                "Показаны данные из кэша: данные от ${formatHHMM(cache.fetchedAtMillis, zone)}."
            } else {
                "Сохранённого кэша нет — данные погоды недоступны."
            }
            Text(message, color = DangerColors.Warning, fontSize = 11.5.sp, lineHeight = 16.sp, modifier = Modifier.padding(top = 8.dp))
        }
        Text(
            OPEN_METEO_ATTRIBUTION,
            color = DangerColors.Accent, fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
            textDecoration = TextDecoration.Underline,
            modifier = Modifier.padding(top = 10.dp).clickable { uriHandler.openUri(OPEN_METEO_URL) },
        )
    }
}

/**
 * ТЗ-6: чип «РХБ ОБСТАНОВКА» (APK, по ТЗ-5).
 * Свёрнутый = только название; пустое состояние — ровно одна строка
 * «нет данных по сводке за период»; TTS РХБ выключен.
 */
@Composable
fun RhbScreen(
    report: RhbReport?,
    slice: ChipSlice,
    regionCode: String?,
    refresh: ChipRefreshUi,
    onRefresh: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    background: RadiationBackground? = null,
    cities: List<WeatherCity> = emptyList(),
    selectedCityId: String? = null,
    loading: Boolean = false,
    error: String? = null,
    onSelectCity: (String) -> Unit = {},
) {
    ChipScreenFrame(
        title = "РХБ ОБСТАНОВКА",
        onBack = onBack,
        modifier = modifier,
        refresh = refresh,
        onRefresh = onRefresh,
        sliceText = slice.stateLabel,
        exportText = ChipExports.rhb(report, slice, regionCode),
        exportTitle = "РХБ ОБСТАНОВКА",
    ) {
        if (report == null && background == null) {
            ChipCard {
                Text(RHB_EMPTY_TEXT, color = DangerColors.Warning, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, lineHeight = 18.sp)
                Text("Источник: официальный боевой слой", color = DangerColors.TextMuted, fontSize = 10.5.sp)
            }
            return@ChipScreenFrame
        }
        ChipSectionTitle("ОБЩАЯ ОБСТАНОВКА")
        ChipCard {
            Text("РАДИАЦИОННЫЙ ФОН", color = DangerColors.Accent, fontSize = 10.5.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.7.sp)
            if (background != null) {
                Text(
                    "Фон по постам Росгидромета по состоянию на ${background.measuredAt}",
                    color = DangerColors.TextPrimary, fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Bold,
                )
                Text(
                    "Постов: ${background.stats.count}; МЭД ${background.stats.minMkr}–${background.stats.maxMkr} мкР/ч; медиана ${background.stats.medianMkr}; выше ${background.normalLimitMkr} мкР/ч: ${background.stats.aboveNorm}",
                    color = DangerColors.TextSecondary, fontSize = 11.5.sp, lineHeight = 16.sp,
                )
                Text(
                    "Ориентир нормы: 0,30 мкЗв/ч (~35 мкР/ч) — справочно; слой 1, ${background.source}.",
                    color = DangerColors.TextMuted, fontSize = 10.5.sp, lineHeight = 14.sp,
                )
            } else {
                Text(
                    if (loading) "Загрузка данных Росгидромета…" else "нет данных по радиационному фону",
                    color = DangerColors.Warning, fontSize = 12.sp, lineHeight = 17.sp,
                )
            }
        }
        ChipCard {
            Text("РХБ-СОБЫТИЯ", color = DangerColors.Accent, fontSize = 10.5.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.7.sp)
            if (report != null) {
                Text(
                    report.status.uppercase(),
                    color = if (report.status == "не нормальная") DangerColors.DangerBright else DangerColors.Safe,
                    fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.5.sp,
                )
                Text(
                    "Источник: ${report.sourceName} · время сводки: ${report.sourceTime}",
                    color = DangerColors.TextSecondary, fontSize = 11.5.sp, lineHeight = 16.sp,
                )
                report.sliceAt?.let {
                    Text("Срез: $it", color = DangerColors.TextSecondary, fontSize = 11.5.sp)
                }
                if (report.quote.isNotBlank()) {
                    Text("«${report.quote}»", color = DangerColors.TextPrimary, fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.padding(top = 3.dp))
                }
            } else {
                Text(
                    "изменений не зафиксировано по состоянию на ${background?.measuredAt ?: "—"}",
                    color = DangerColors.Warning, fontSize = 12.sp, lineHeight = 17.sp, fontWeight = FontWeight.SemiBold,
                )
            }
        }
        if (report != null && report.history.isNotEmpty()) {
            ChipSectionTitle("ИСТОРИЯ ПЕРЕХОДОВ")
            ChipCard {
                for (h in report.history.sortedByDescending { rhbTimeValue(it.sourceTime) }) {
                    Text(
                        "${h.slice} · ${h.sourceTime} · ${h.status} · ${h.sourceName}",
                        color = DangerColors.TextSecondary, fontSize = 11.5.sp, lineHeight = 16.sp,
                    )
                }
            }
        }
        ChipSectionTitle("ВЫБРАННЫЙ ГОРОД")
        val city = cities.firstOrNull { it.id == selectedCityId } ?: cities.firstOrNull()
        if (cities.isEmpty()) {
            ChipCard {
                Text("города региона не найдены", color = DangerColors.Warning, fontSize = 12.sp)
            }
        } else {
            ChipCard {
                if (city != null) {
                    Text(city.name, color = DangerColors.Accent, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
                    if (background == null) {
                        Text("нет данных о постах Росгидромета", color = DangerColors.Warning, fontSize = 12.sp, lineHeight = 17.sp)
                    } else {
                        val near = nearbyRadiation(city, background, RADIATION_DEFAULT_RADIUS_KM)
                        val nearest = nearestRadiation(city, background)
                        if (near.isEmpty() && nearest != null) {
                            Text(
                                "посты наблюдения в радиусе 50 км отсутствуют; ближайший пост: ${nearest.post.name}, ${(round(nearest.distanceKm * 10) / 10)} км",
                                color = DangerColors.Warning, fontSize = 12.sp, lineHeight = 17.sp,
                            )
                        } else {
                            Text(
                                "Постов в радиусе 50 км: ${near.size}",
                                color = DangerColors.TextSecondary, fontSize = 11.5.sp,
                            )
                            for (x in near.take(6)) {
                                Text(
                                    "${x.post.name} · ${x.post.valueMkrH} мкР/ч (${x.post.valueUsvH} мкЗв/ч) · ${(round(x.distanceKm * 10) / 10)} км · замер ${x.post.measuredAt}",
                                    color = DangerColors.TextPrimary, fontSize = 11.5.sp, lineHeight = 16.sp,
                                )
                            }
                            if (nearest != null) {
                                Text(
                                    "Ближайший пост: ${nearest.post.name}, ${(round(nearest.distanceKm * 10) / 10)} км",
                                    color = DangerColors.TextMuted, fontSize = 10.5.sp,
                                )
                            }
                        }
                    }
                }
            }
            ChipSectionTitle("ГОРОДА РЕГИОНА · ${cities.size}")
            for (x in cities) {
                val active = city != null && x.id == city.id
                val nearCount = if (background != null) nearbyRadiation(x, background).size else null
                val shape = RoundedCornerShape(11.dp)
                Column(
                    modifier = Modifier.padding(vertical = 2.dp).fillMaxWidth().clip(shape)
                        .background(if (active) DangerColors.PanelSoft else DangerColors.Panel.copy(alpha = 0.9f))
                        .border(1.dp, if (active) DangerColors.Accent.copy(alpha = 0.8f) else DangerColors.Border, shape)
                        .clickable { onSelectCity(x.id) }
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                ) {
                    Text(x.name, color = DangerColors.TextPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                    Text(
                        when {
                            nearCount == null -> "нет данных по постам"
                            nearCount > 0 -> "постов в радиусе 50 км: $nearCount"
                            else -> {
                                val n = nearestRadiation(x, background)
                                if (n != null) "в радиусе 50 км постов нет · ближайший ${(round(n.distanceKm * 10) / 10)} км" else "постов нет"
                            }
                        },
                        color = DangerColors.TextSecondary, fontSize = 11.sp, lineHeight = 15.sp,
                    )
                }
            }
        }
        if (error != null) {
            Text(
                error,
                color = DangerColors.Warning, fontSize = 11.5.sp, lineHeight = 16.sp, modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
}
