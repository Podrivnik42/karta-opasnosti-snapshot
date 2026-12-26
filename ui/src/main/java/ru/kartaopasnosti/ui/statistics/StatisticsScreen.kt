package ru.kartaopasnosti.ui.statistics

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import ru.kartaopasnosti.data.model.DangerType
import ru.kartaopasnosti.data.model.EarlySignal
import ru.kartaopasnosti.data.model.earlySignalStats
import ru.kartaopasnosti.ui.theme.DangerColors
import ru.kartaopasnosti.ui.monitoring.formatLocalTime

private enum class StatisticsLevel { OVERVIEW, TYPES, REGIONS, REGION }

@Composable
fun StatisticsScreen(
    onBack: () -> Unit,
    onShowRegionOnMap: (String) -> Unit,
    earlySignals: List<EarlySignal> = emptyList(),
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val now = remember { System.currentTimeMillis() }
    val journal = remember { StatisticsJournal(context) }
    val records = remember { journal.read(now) }
    var period by remember { mutableIntStateOf(24) }
    var level by remember { mutableStateOf(StatisticsLevel.OVERVIEW) }
    var selectedType by remember { mutableStateOf<DangerType?>(null) }
    var selectedRegion by remember { mutableStateOf<String?>(null) }
    val overview = remember(records, period) { StatisticsAggregator.overview(records, now, period) }
    val regionsAll = remember(records, period) { StatisticsAggregator.regions(records, now, period) }
    val regions = remember(regionsAll, selectedType) {
        selectedType?.let { t -> regionsAll.filter { it.byType[t].orZero() > 0 } } ?: regionsAll
    }
    BackHandler(enabled = level != StatisticsLevel.OVERVIEW) {
        level = when (level) {
            StatisticsLevel.REGION -> StatisticsLevel.REGIONS
            else -> StatisticsLevel.OVERVIEW
        }
    }
    Column(
        modifier = Modifier.fillMaxSize().background(DangerColors.Night)
            .statusBarsPadding().navigationBarsPadding().padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "← Назад",
                color = DangerColors.DangerBright,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.clickable {
                    when (level) {
                        StatisticsLevel.OVERVIEW -> onBack()
                        StatisticsLevel.REGION -> level = StatisticsLevel.REGIONS
                        else -> level = StatisticsLevel.OVERVIEW
                    }
                }.padding(8.dp),
            )
            Text("Статистика", color = DangerColors.TextPrimary, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        }
        when (level) {
            StatisticsLevel.OVERVIEW -> {
                Row(Modifier.padding(vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(24, 48).forEach { h ->
                        Button(onClick = { period = h }) { Text(if (h == period) "● ${h} ч" else "$h ч") }
                    }
                }
                Info("Сработок: ${overview.alerts}")
                Info("Отбоев: ${overview.clears}")
                Info("Пиковый час: ${overview.peakHour?.let { "%02d:00–%02d:59".format(it, it) + " " + formatLocalTime(now, pattern = "z") } ?: "—"}")
                Info("Территорий-участников: ${overview.territories}")
                Info("Отработано конвейером ${overview.processed} из ${overview.accepted} — за текущую сессию")
                val early24 = remember(earlySignals, now) { earlySignalStats(earlySignals, 24, now) }
                val early48 = remember(earlySignals, now) { earlySignalStats(earlySignals, 48, now) }
                fun pct(share: Double): String = String.format(java.util.Locale.ROOT, "%.1f", share * 100.0).replace('.', ',') + "%"
                Spacer(Modifier.height(10.dp))
                Info("РАННИЙ СЛОЙ · КАЧЕСТВО ПУЛА")
                Info("24 ч: сигналов ${early24.total}; подтверждено офиц. ${early24.confirmedOfficial} (${pct(early24.shareConfirmed)}); истекло без подтв. ${early24.expiredUnconfirmed} (${pct(early24.shareExpiredUnconfirmed)})")
                Info("48 ч: сигналов ${early48.total}; подтверждено офиц. ${early48.confirmedOfficial} (${pct(early48.shareConfirmed)}); истекло без подтв. ${early48.expiredUnconfirmed} (${pct(early48.shareExpiredUnconfirmed)})")
                Info("Ещё в наблюдении: ${early24.active + early24.expiredDisplay}; уверенных: ${early24.confident}; снято отбоем: ${early24.clearedBySource}")
                Spacer(Modifier.height(12.dp))
                MenuRow("Опасности: БПЛА ${overview.byType[DangerType.DRONE]}, ракетная ${overview.byType[DangerType.MISSILE]}, воздушная ${overview.byType[DangerType.AIR]}") {
                    selectedType = null; level = StatisticsLevel.TYPES
                }
                MenuRow("Регионы (${overview.territories})") { level = StatisticsLevel.REGIONS }
            }
            StatisticsLevel.TYPES -> {
                Info("Опасности за $period ч")
                DangerType.entries.forEach { t ->
                    MenuRow("${t.displayTitle}: ${overview.byType[t].orZero()}") {
                        selectedType = t; level = StatisticsLevel.REGIONS
                    }
                }
            }
            StatisticsLevel.REGIONS -> {
                Info(if (selectedType == null) "Регионы за $period ч" else "${selectedType!!.displayTitle}: регионы")
                LazyColumn {
                    items(regions, key = { it.regionCode }) { row ->
                        MenuRow("${row.regionCode}: ${row.total}") {
                            selectedRegion = row.regionCode; level = StatisticsLevel.REGION
                        }
                    }
                }
            }
            StatisticsLevel.REGION -> {
                val code = selectedRegion
                val row = regionsAll.firstOrNull { it.regionCode == code }
                if (row != null) {
                    Info("Регион $code за $period ч")
                    DangerType.entries.forEach { t -> Info("${t.displayTitle}: ${row.byType[t].orZero()}") }
                    Info("Первая сработка: ${format(row.firstAt)}")
                    Info("Последняя сработка: ${format(row.lastAt)}")
                    Button(onClick = { onShowRegionOnMap(row.regionCode) }, Modifier.padding(top = 12.dp)) {
                        Text("Показать на карте")
                    }
                }
            }
        }
    }
}

private fun Int?.orZero(): Int = this ?: 0

@Composable
private fun Info(text: String) {
    Text(text, color = DangerColors.TextPrimary, fontSize = 15.sp, lineHeight = 22.sp, modifier = Modifier.padding(vertical = 4.dp))
}

@Composable
private fun MenuRow(text: String, onClick: () -> Unit) {
    Text(
        text = text,
        color = DangerColors.TextPrimary,
        fontSize = 16.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp).clickable(onClick = onClick)
            .background(DangerColors.Panel, RoundedCornerShape(12.dp)).padding(12.dp),
    )
}

private fun format(at: Long?): String =
    formatLocalTime(at, pattern = "dd.MM HH:mm z")
