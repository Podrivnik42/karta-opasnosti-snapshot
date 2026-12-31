package ru.kartaopasnosti.ui.tz5

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.kartaopasnosti.ui.statistics.RegionCenters
import ru.kartaopasnosti.ui.statistics.RegionCentersAssetLoader
import ru.kartaopasnosti.ui.theme.DangerColors
import ru.kartaopasnosti.ui.chips.ChipRefreshUi
import ru.kartaopasnosti.ui.chips.ChipScreenFrame

/**
 * ТЗ-5: два независимых экрана. Оборона и удары не смешиваются, карта под
 * экранами не меняется; цели показываются только списком, без оверлея.
 */
@Composable
fun Tz5ThreatsScreen(
    data: Tz5Data,
    lex: Tz5Lexicon,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    refresh: ChipRefreshUi = ChipRefreshUi(),
    onRefresh: () -> Unit = {},
    sliceText: String? = null,
    exportText: String? = null,
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val centers = remember(context) {
        runCatching { RegionCentersAssetLoader.load(context.applicationContext.assets) }.getOrNull()
    }
    Tz5ScreenFrame(
        title = lex.title("threats_screen"),
        lex = lex,
        onBack = onBack,
        modifier = modifier,
        refresh = refresh,
        onRefresh = onRefresh,
        sliceText = sliceText,
        exportText = exportText,
    ) {
        val daily = data.daily.sortedByDescending { it.publishedAt }
        val lastDaily = daily.firstOrNull()?.publishedAt
        val checked = data.generatedFor
        val lastDailyDate = lastDaily?.take(10)
        Text(lex.note("only_mo"), color = DangerColors.TextSecondary, fontSize = 12.sp, lineHeight = 17.sp)
        Spacer(Modifier.height(4.dp))
        Text(lex.note("slices_no_sum"), color = DangerColors.TextSecondary, fontSize = 12.sp, lineHeight = 17.sp)
        Text(
            lex.note("ew_separate") + " " + lex.note("feed_tts_label") + ".",
            color = DangerColors.Warning, fontSize = 11.5.sp, lineHeight = 16.sp,
        )
        if (lastDailyDate != null && lastDailyDate < checked) {
            Text(noChangesLine(lex, lastDaily, checked), color = DangerColors.Warning, fontSize = 11.5.sp, lineHeight = 16.sp)
        }
        Tz5SectionTitle(lex.note("section_slices"))
        for (slice in listOf("night", "day", "day_total")) {
            val rows = daily.filter { it.slice == slice }
            Tz5Card {
                Text(lex.sliceHeading(slice), color = DangerColors.Accent, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.8.sp)
                if (rows.isEmpty()) {
                    Text(noChangesLine(lex, lastDaily, checked), color = DangerColors.Warning, fontSize = 12.sp, lineHeight = 17.sp)
                }
                rows.forEachIndexed { index, report ->
                    if (index > 0) {
                        Spacer(Modifier.height(6.dp))
                        Text("— — —", color = DangerColors.BorderBright, fontSize = 10.sp)
                        Spacer(Modifier.height(2.dp))
                    }
                    Tz5DailyReportBody(report, lex, centers)
                }
            }
        }
        Tz5SectionTitle(lex.note("section_horizons"))
        Text(lex.note("horizons_only_mo"), color = DangerColors.TextSecondary, fontSize = 11.5.sp, lineHeight = 16.sp)
        for (horizon in data.horizons) {
            Tz5Card {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(horizon.label.uppercase(), color = DangerColors.Accent, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.5.sp)
                    Text("  ·  ${horizon.period}", color = DangerColors.TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
                for (line in tz5HorizonLines(horizon, lex)) {
                    Text(
                        line,
                        color = if (horizon.reportsCount == 0) DangerColors.Warning else DangerColors.TextPrimary,
                        fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold,
                    )
                }
                if (horizon.key != "day") {
                    Text(lex.note("accumulated_from"), color = DangerColors.Accent, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                }
                if (horizon.key == "day" && horizon.reportsCount == 0) {
                    Text(lex.note("no_day_total"), color = DangerColors.TextMuted, fontSize = 10.5.sp, lineHeight = 14.sp)
                }
                if (horizon.reportsCount == 0) {
                    Text(noChangesLine(lex, lastDaily, checked), color = DangerColors.Warning, fontSize = 11.sp, lineHeight = 15.sp)
                }
                Text(
                    lex.render("source_line", "source" to "${horizon.sourceName} · ${horizon.period}"),
                    color = DangerColors.TextMuted, fontSize = 10.5.sp, lineHeight = 14.sp, modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
        Tz5SectionTitle(lex.note("section_since"))
        Tz5Card {
            Text(lex.template("cumulative_label"), color = DangerColors.TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            Text(lex.note("no_cumulative"), color = DangerColors.Warning, fontSize = 12.sp, lineHeight = 17.sp)
            Text(
                lex.render("source_line", "source" to "${data.sourceName} · проверенные сводки по ${formatDateOnly(checked)}"),
                color = DangerColors.TextMuted, fontSize = 10.5.sp, lineHeight = 14.sp,
            )
        }
    }
}

@Composable
private fun Tz5DailyReportBody(report: Tz5DailyReport, lex: Tz5Lexicon, centers: RegionCenters?) {
    Text(formatMsk(report.publishedAt), color = DangerColors.TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
    Text(lex.note("destroyed").uppercase(), color = DangerColors.TextMuted, fontSize = 9.5.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.7.sp)
    if (report.destroyed.isEmpty()) {
        Text(lex.note("not_specified"), color = DangerColors.Warning, fontSize = 12.sp)
    }
    for (item in report.destroyed) {
        Text(
            lex.airDefenseDestroyed(report.slice, item.count, item.targetType),
            color = DangerColors.TextPrimary, fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.Bold,
        )
        Text(
            "${lex.targetLabel(item.targetType)} — ${item.count}",
            color = DangerColors.TextSecondary, fontSize = 11.5.sp, lineHeight = 16.sp,
        )
    }
    Spacer(Modifier.height(3.dp))
    Text("${lex.note("suppressed").uppercase()} · ОТДЕЛЬНО, НЕ СУММИРУЕТСЯ", color = DangerColors.TextMuted, fontSize = 9.5.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.5.sp)
    if (report.suppressedEw.isEmpty()) {
        Text("${lex.note("suppressed")}: ${lex.note("not_specified")}", color = DangerColors.Warning, fontSize = 12.sp)
    }
    for (item in report.suppressedEw) {
        Text(
            lex.airDefenseSuppressed(report.slice, item.count, item.targetType),
            color = DangerColors.TextPrimary, fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.Bold,
        )
        Text("${lex.targetLabel(item.targetType)} — ${item.count}", color = DangerColors.TextSecondary, fontSize = 11.5.sp)
    }
    Spacer(Modifier.height(3.dp))
    Text(lex.note("regional_direct_only"), color = DangerColors.TextMuted, fontSize = 10.5.sp, lineHeight = 14.sp)
    for (block in tz5RegionalBlocks(report, centers, lex)) {
        val heading = if (block.outcome == "destroyed") lex.note("destroyed") else lex.note("suppressed")
        Text("$heading · ${block.label} — ${block.total}", color = DangerColors.TextPrimary, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
        for (row in block.rows) {
            Text("• ${row.label}", color = DangerColors.TextSecondary, fontSize = 11.5.sp, lineHeight = 16.sp)
        }
        Text(
            lex.render("without_regional", "count" to block.withoutRegionalAttribution),
            color = DangerColors.Warning, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold,
        )
        if (block.regionalSum > 0) {
            Text(
                lex.render("regional_sum", "count" to block.regionalSum, "total" to block.total),
                color = DangerColors.TextMuted, fontSize = 10.5.sp,
            )
        }
    }
    if (report.mentionedRegions.isNotEmpty()) {
        Text(
            "Перечислены без чисел: " + report.mentionedRegions.joinToString(", ") { it.name } +
                report.mentionedWaterAreas.takeIf { it.isNotEmpty() }?.joinToString(prefix = "; акватории: ") { it }.orEmpty(),
            color = DangerColors.TextMuted, fontSize = 10.5.sp, lineHeight = 14.sp,
        )
        Text(lex.note("regions_mentions_not_counts"), color = DangerColors.TextMuted, fontSize = 10.sp, lineHeight = 13.sp)
    }
    Text(
        lex.sourceCaption(report.source),
        color = DangerColors.TextSecondary, fontSize = 10.5.sp, lineHeight = 14.sp, modifier = Modifier.padding(top = 2.dp),
    )
}

@Composable
fun Tz5StrikesScreen(
    data: Tz5Data,
    lex: Tz5Lexicon,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    refresh: ChipRefreshUi = ChipRefreshUi(),
    onRefresh: () -> Unit = {},
    sliceText: String? = null,
    exportText: String? = null,
) {
    BackHandler(onBack = onBack)
    val ctx = data.enemyContext
    val checked = data.generatedFor
    val enemy = data.enemy.sortedByDescending { it.publishedAt }
    val lastEnemy = enemy.firstOrNull()?.publishedAt
    val liberated = ctx.liberatedSettlements.sortedByDescending { it.publishedAt }
    val lastLib = liberated.firstOrNull()?.publishedAt
    Tz5ScreenFrame(
        title = lex.title("strikes_screen"),
        lex = lex,
        onBack = onBack,
        modifier = modifier,
        refresh = refresh,
        onRefresh = onRefresh,
        sliceText = sliceText,
        exportText = exportText,
    ) {
        Text(lex.note("only_mo"), color = DangerColors.TextSecondary, fontSize = 12.sp, lineHeight = 17.sp)
        if (enemy.isEmpty() || (lastEnemy != null && lastEnemy.take(10) < checked)) {
            Text(noChangesLine(lex, lastEnemy, checked), color = DangerColors.Warning, fontSize = 11.5.sp, lineHeight = 16.sp)
        }
        Tz5SectionTitle(lex.note("section_scale"))
        Tz5Card {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(lex.template("scale_label"), color = DangerColors.TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.width(10.dp))
                if (ctx.scaleDistricts != null) {
                    Text(lex.render("scale_value", "count" to ctx.scaleDistricts), color = DangerColors.TextPrimary, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
                } else {
                    Text(lex.note("no_scale"), color = DangerColors.Warning, fontSize = 12.sp, lineHeight = 17.sp)
                }
            }
            Text(
                "${enemy.size} сводки МО · ${enemy.sumOf { it.targets.size }} целей в перечне",
                color = DangerColors.TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
            )
            Text(lex.note("targets_derived"), color = DangerColors.TextMuted, fontSize = 10.5.sp, lineHeight = 14.sp)
            Text(
                lex.render("source_line", "source" to "${data.sourceName} · ${formatDateOnly(checked)}"),
                color = DangerColors.TextMuted, fontSize = 10.5.sp,
            )
        }
        Tz5SectionTitle(lex.note("section_cumulative_losses"))
        Tz5Card {
            if (!ctx.cumulativeLossesPresent) {
                Text(lex.note("no_cumulative_losses"), color = DangerColors.Warning, fontSize = 12.sp, lineHeight = 17.sp)
                Text(lex.render("source_line", "source" to "${data.sourceName} · проверенные сводки по ${formatDateOnly(checked)}"), color = DangerColors.TextMuted, fontSize = 10.5.sp)
            }
        }
        Tz5SectionTitle(lex.note("section_group_losses"))
        Tz5Card {
            if (ctx.groupLosses.isEmpty()) {
                Text(lex.note("no_group_losses"), color = DangerColors.Warning, fontSize = 12.sp, lineHeight = 17.sp)
                Text(lex.render("source_line", "source" to "${data.sourceName} · проверенные сводки по ${formatDateOnly(checked)}"), color = DangerColors.TextMuted, fontSize = 10.5.sp)
            } else {
                ctx.groupLosses.forEach { Text(it, color = DangerColors.TextPrimary, fontSize = 12.sp) }
            }
        }
        Tz5SectionTitle(lex.note("section_liberated"))
        Tz5Card {
            if (liberated.isEmpty() || (lastLib != null && lastLib.take(10) < checked)) {
                Text(noChangesLine(lex, lastLib, checked), color = DangerColors.Warning, fontSize = 12.sp, lineHeight = 17.sp)
            }
            for (item in liberated) {
                Text(
                    item.name + " · " + item.region + (item.group?.let { " · группировка «$it»" } ?: ""),
                    color = DangerColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold,
                )
                Text(
                    lex.render("source_line", "source" to "${item.sourceName} · ${formatMsk(item.publishedAt)} · ${item.sourceUrl.removePrefix("https://")}"),
                    color = DangerColors.TextSecondary, fontSize = 10.5.sp, lineHeight = 14.sp,
                )
            }
        }
        Tz5SectionTitle(lex.note("section_targets"))
        Text(lex.note("geography_source_only"), color = DangerColors.TextSecondary, fontSize = 11.5.sp, lineHeight = 16.sp)
        Text(lex.note("targets_list_only"), color = DangerColors.Accent, fontSize = 11.5.sp, lineHeight = 16.sp)
        for (report in enemy) {
            Tz5Card {
                Text(
                    "СВОДКА МО · ${formatMsk(report.publishedAt)} · ${report.period?.let { lex.sliceLabel(it) } ?: "период не указан"}",
                    color = DangerColors.Accent, fontSize = 11.5.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.3.sp,
                )
                for (target in report.targets) {
                    Text(lex.categoryLabel(target.category).uppercase(), color = DangerColors.Warning, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.5.sp)
                    Text(target.description, color = DangerColors.TextPrimary, fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold)
                    val geography = target.geography
                    val geoParts = buildList {
                        geography?.settlements?.forEach { if (it.isNotBlank()) add(it) }
                        geography?.regions?.forEach { if (it.isNotBlank()) add(it) }
                        geography?.ports?.forEach { if (it.isNotBlank()) add("порт $it") }
                        geography?.waterAreas?.forEach { if (it.isNotBlank()) add("акватория $it") }
                        geography?.relativeLocation?.let { add(it) }
                    }
                    Text(
                        "География: " + (geoParts.joinToString(" · ").takeIf { it.isNotBlank() } ?: lex.note("no_geo")),
                        color = DangerColors.TextSecondary, fontSize = 11.5.sp, lineHeight = 16.sp,
                    )
                    if (geography != null) Text(lex.note("coordinates_absent") + " " + lex.note("targets_list_only"), color = DangerColors.TextMuted, fontSize = 10.5.sp, lineHeight = 14.sp)
                    Text(
                        lex.render("source_line", "source" to "${target.sourceName} · ${formatMsk(target.publishedAt)} · ${target.sourceUrl.removePrefix("https://")}"),
                        color = DangerColors.TextSecondary, fontSize = 10.5.sp, lineHeight = 14.sp,
                    )
                }
            }
        }
    }
}

@Composable
private fun Tz5ScreenFrame(
    title: String,
    lex: Tz5Lexicon,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    refresh: ChipRefreshUi = ChipRefreshUi(),
    onRefresh: (() -> Unit)? = null,
    sliceText: String? = null,
    exportText: String? = null,
    content: @Composable () -> Unit,
) {
    ChipScreenFrame(
        title = title,
        onBack = onBack,
        modifier = modifier,
        refresh = refresh,
        onRefresh = onRefresh,
        sliceText = sliceText,
        exportText = exportText,
        exportTitle = title,
    ) {
        content()
    }
}

@Composable
private fun Tz5SectionTitle(text: String) {
    Text(
        text,
        color = DangerColors.Accent,
        fontSize = 11.5.sp,
        lineHeight = 15.sp,
        fontWeight = FontWeight.ExtraBold,
        letterSpacing = 0.8.sp,
        modifier = Modifier.padding(top = 12.dp, bottom = 4.dp),
    )
}

@Composable
private fun Tz5Card(content: @Composable () -> Unit) {
    val shape = RoundedCornerShape(13.dp)
    Column(
        modifier = Modifier.padding(vertical = 3.dp).fillMaxWidth()
            .clip(shape).background(DangerColors.Panel.copy(alpha = 0.96f))
            .border(1.dp, DangerColors.Border.copy(alpha = 0.95f), shape)
            .padding(horizontal = 13.dp, vertical = 9.dp),
        verticalArrangement = Arrangement.spacedBy(1.dp),
        content = { content() },
    )
}
