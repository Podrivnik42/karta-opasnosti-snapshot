package ru.kartaopasnosti.ui.tz5

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.kartaopasnosti.ui.statistics.RegionCenter
import ru.kartaopasnosti.ui.statistics.RegionCenters

class Tz5ReportsTest {
    private val lex = Tz5Lexicon.load()
    private val data = Tz5Repository.loadBundled()

    @Test
    fun bundledSnapshotComesFromAllVerifiedServerEntities() {
        assertEquals(4, data.daily.size)
        assertEquals(4, data.enemy.size)
        assertEquals(18, data.enemy.sumOf { it.targets.size })
        assertEquals("2026-12-29", data.generatedFor)
        assertEquals("2026-12-29", data.featureStart)
        assertTrue(data.daily.all { it.source.name == "Минобороны России" && it.source.group == "official_mod" })
        assertTrue(data.enemy.all { it.source.name == "Минобороны России" && it.source.group == "official_mod" })
    }

    @Test
    fun slicesStaySeparateAndRealCountsAreNotReplacedByOwnerExamples() {
        val night = data.daily.filter { it.slice == "night" }
        val day = data.daily.filter { it.slice == "day" }
        val total = data.daily.filter { it.slice == "day_total" }
        assertEquals(listOf(153, 198), night.map { it.destroyed.single().count })
        assertEquals(listOf(16, 29), day.map { it.destroyed.single().count })
        assertTrue(total.isEmpty())
        assertEquals("ночь", lex.sliceLabel("night"))
        assertEquals("день", lex.sliceLabel("day"))
        assertEquals("сутки", lex.sliceLabel("day_total"))
        assertFalse(data.daily.any { it.destroyed.single().count == 335 })
    }

    @Test
    fun ownerTtsAndFeedExamplesAreRenderedByLexicon() {
        assertEquals(
            "За сутки ПВО уничтожила 335 БПЛА",
            lex.airDefenseDestroyed("day_total", 335, "uav_aircraft"),
        )
        assertEquals("Поражены объекты в 143 районах", lex.strikesDistricts(143))
        assertEquals("За ночь ПВО уничтожила 198 БПЛА", lex.reportFeedLines(data.daily[2]).single())
        assertEquals("За день ПВО уничтожила 29 БПЛА", lex.reportFeedLines(data.daily[3]).single())
    }

    @Test
    fun destroyedAndSuppressedEwAreSeparateNeverSummed() {
        val base = data.daily.first()
        val synthetic = base.copy(
            slice = "day_total",
            destroyed = listOf(Tz5Count("uav_aircraft", lex.targetLabel("uav_aircraft"), 10)),
            suppressedEw = listOf(Tz5Count("uav_aircraft", lex.targetLabel("uav_aircraft"), 7)),
        )
        assertEquals(
            listOf("За сутки ПВО уничтожила 10 БПЛА", "За сутки РЭБ подавила 7 БПЛА"),
            lex.reportFeedLines(synthetic),
        )
        assertEquals(2, lex.reportFeedLines(synthetic).size)
    }

    @Test
    fun noRegionalNumbersMeansExplicitUnattributedLineNotMentionedRegions() {
        val first = data.daily.first()
        val block = tz5RegionalBlocks(first, null, lex).single()
        assertEquals(153, block.total)
        assertEquals(0, block.regionalSum)
        assertEquals(153, block.withoutRegionalAttribution)
        assertTrue(block.rows.isEmpty())
        assertEquals("без региональной привязки: 153", first.reconciliation.single().unattributedLabel)
        assertEquals(9, first.mentionedRegions.size)
    }

    @Test
    fun regionalRowsUseOnlyDirectCountsAndExistingRegionZoneBridge() {
        val base = data.daily.first()
        val synthetic = base.copy(
            destroyed = listOf(Tz5Count("uav_aircraft", lex.targetLabel("uav_aircraft"), 10)),
            suppressedEw = listOf(Tz5Count("uav_aircraft", lex.targetLabel("uav_aircraft"), 2)),
            regionalCounts = listOf(
                Tz5RegionCount("Белгородская область", "RU-BEL", "destroyed", "uav_aircraft", 4),
                Tz5RegionCount("Курская область", "RU-KRS", "destroyed", "uav_aircraft", 3),
                Tz5RegionCount("Белгородская область", "RU-BEL", "suppressed_ew", "uav_aircraft", 1),
            ),
            reconciliation = listOf(
                Tz5Reconciliation("destroyed", "uav_aircraft", lex.targetLabel("uav_aircraft"), 10, 7, 3, "без региональной привязки: 3"),
                Tz5Reconciliation("suppressed_ew", "uav_aircraft", lex.targetLabel("uav_aircraft"), 2, 1, 1, "без региональной привязки: 1"),
            ),
        )
        val centers = RegionCenters(listOf(
            RegionCenter("RU-BEL", "Белгород", 50.59, 36.59, 31.41, "0-100"),
            RegionCenter("RU-KRS", "Курск", 51.73, 36.19, 91.61, "0-100"),
        ))
        val blocks = tz5RegionalBlocks(synthetic, centers, lex)
        assertEquals(2, blocks.size)
        val destroyed = blocks.first { it.outcome == "destroyed" }
        assertEquals(7, destroyed.regionalSum)
        assertEquals(3, destroyed.withoutRegionalAttribution)
        assertTrue(destroyed.regionalSum <= destroyed.total)
        assertEquals(setOf("RU-BEL", "RU-KRS"), destroyed.rows.map { it.regionName }.let { names ->
            names.map { if (it == "Белгородская область") "RU-BEL" else "RU-KRS" }.toSet()
        })
        assertTrue(destroyed.rows.all { it.zone == "0-100" && it.label.contains("зона 0–100") })
        assertEquals("Белгородская область · зона 0–100 — 4", destroyed.rows.first { it.regionName == "Белгородская область" }.label)
        val ew = blocks.first { it.outcome == "suppressed_ew" }
        assertEquals(1, ew.regionalSum)
        assertEquals(1, ew.withoutRegionalAttribution)
        assertTrue(ew.rows.single().label.endsWith("— 1"))
    }

    @Test
    fun horizonsBeginOnLaunchDateAndDoNotInventMissingDailyTotals() {
        assertEquals(listOf("day", "week", "month", "quarter", "year"), data.horizons.map { it.key })
        assertEquals("29.12.2026", data.horizons.first().period)
        assertEquals("29.12.2026–04.01.2027", data.horizons[1].period)
        assertTrue(data.horizons.all { it.reportsCount == 0 && it.destroyed.isEmpty() && it.suppressedEw.isEmpty() })
        assertTrue(data.horizons.all { it.sourceName == "Минобороны России" })
        assertEquals("данные накоплены с 29.12", lex.note("accumulated_from"))
        assertEquals("— · опубликованных сводок за период нет", tz5HorizonLines(data.horizons.first(), lex).single())
    }

    @Test
    fun horizonSummaryKeepsOnlyMoMethodAndSeparateEw() {
        val synthetic = Tz5Horizon(
            key = "day", label = "сутки", period = "29.12.2026", sourceName = "Минобороны России", reportsCount = 1,
            destroyed = listOf(Tz5HorizonCount("uav_aircraft", lex.targetLabel("uav_aircraft"), "БПЛА", 335)),
            suppressedEw = listOf(Tz5HorizonCount("uav_aircraft", lex.targetLabel("uav_aircraft"), "БПЛА", 7)),
        )
        assertEquals(
            listOf("сутки: 335 БПЛА", "Итого за сутки: 335", "сутки · подавлено РЭБ: 7 БПЛА"),
            tz5HorizonLines(synthetic, lex),
        )
        assertEquals("335", tz5HorizonLines(synthetic, lex)[1].substringAfterLast(" "))
    }

    @Test
    fun enemyTargetsHaveCategoryExplicitGeographyTimeSourceAndNoCoordinates() {
        val all = data.enemy.flatMap { it.targets }
        assertTrue(all.all { it.categoryLabel == lex.categoryLabel(it.category) })
        assertTrue(all.all { it.publishedAt.isNotBlank() && it.sourceName == "Минобороны России" })
        assertTrue(all.all { it.sourceUrl.startsWith("https://t.me/mod_russia/") })
        assertTrue(all.all { it.sourceGroup == "official_mod" })
        assertTrue(all.all { it.geography == null || !it.geography.coordinatesPresent })
        val explicit = all.mapNotNull { it.geography }.flatMap { it.settlements + it.regions + it.waterAreas }.filter { it.isNotBlank() }
        assertTrue(explicit.isNotEmpty())
    }

    @Test
    fun enemyContextIsHonestAndLiberatedSettlementsAreSourced() {
        val ctx = data.enemyContext
        assertNull(ctx.scaleDistricts)
        assertFalse(ctx.cumulativeLossesPresent)
        assertTrue(ctx.groupLosses.isEmpty())
        assertEquals(listOf("Святогоровка", "Боковое", "Урицкое"), ctx.liberatedSettlements.map { it.name })
        assertEquals(listOf(null, "Центр", "Центр"), ctx.liberatedSettlements.map { it.group })
        assertTrue(ctx.liberatedSettlements.all { it.region == "Донецкая Народная Республика" })
        assertTrue(ctx.liberatedSettlements.all { it.sourceName == "Минобороны России" && it.sourceUrl.startsWith("https://t.me/mod_russia/") })
        assertTrue(ctx.liberatedSettlements.all { it.quote.isNotBlank() && it.publishedAt.endsWith("+03:00") })
    }

    @Test
    fun screenTitlesAndChipTitlesMatchTheRequiredWordingExactly() {
        assertEquals("УНИЧТОЖЕННЫЕ УГРОЗЫ", lex.title("chip_threats"))
        assertEquals("УДАРЫ ПО ПРОТИВНИКУ", lex.title("chip_strikes"))
        assertEquals(lex.title("chip_threats"), lex.title("threats_screen"))
        assertEquals(lex.title("chip_strikes"), lex.title("strikes_screen"))
        assertNotNull(lex.template("air_defense_destroyed"))
        assertNotNull(lex.template("strikes_districts"))
    }
}
