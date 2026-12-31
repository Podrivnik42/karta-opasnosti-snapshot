package ru.kartaopasnosti.ui.map

import androidx.compose.ui.graphics.Color
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.kartaopasnosti.data.model.DangerEvent
import ru.kartaopasnosti.data.model.DangerLevel
import ru.kartaopasnosti.data.model.DangerType
import ru.kartaopasnosti.data.model.EarlySignal
import ru.kartaopasnosti.data.model.EarlySignalConfidence
import ru.kartaopasnosti.data.model.EarlySignalStatus
import ru.kartaopasnosti.data.model.EarlySignalType
import ru.kartaopasnosti.data.model.EventKind

class RegionCardTest {
    private val now = 2_000_000_000_000L
    private val h = 60L * 60L * 1000L

    private fun ringSquare(x0: Float, y0: Float, x1: Float, y1: Float) =
        floatArrayOf(x0, y0, x1, y0, x1, y1, x0, y1, x0, y0)

    private fun region(code: String, x0: Float, y0: Float, x1: Float, y1: Float): RegionShape {
        val ring = ringSquare(x0, y0, x1, y1)
        return RegionShape(
            code = code, name = if (code == "RU-BEL") "Белгородская область" else code,
            polygons = listOf(ProjectedPolygon(listOf(ring), MapPoint((x0 + x1) / 2.0, (y0 + y1) / 2.0), 1.0)),
            bounds = MapBounds(x0.toDouble(), y0.toDouble(), x1.toDouble(), y1.toDouble()),
            labelPoint = MapPoint((x0 + x1) / 2.0, (y0 + y1) / 2.0),
        )
    }

    private fun world() = WorldMap(
        regions = listOf(
            region("RU-BEL", -1f, -1f, 1f, 1f),
            region("RU-MOW", -0.25f, -0.25f, 0.25f, 0.25f),
        ),
        bounds = MapBounds(-1.0, -1.0, 1.0, 1.0),
    )

    private fun model() = MapCameraModel(
        worldBounds = MapBounds(-1.0, -1.0, 1.0, 1.0), width = 1000f, height = 700f,
        overviewRect = ScreenRect(0f, 0f, 1000f, 700f), zoomRect = ScreenRect(0f, 0f, 1000f, 700f),
    )

    private fun event(
        id: Long, type: DangerType, ageHours: Long, place: String?, kind: EventKind = EventKind.ALERT,
    ) = DangerEvent(
        id = id, occurredAt = now - ageHours * h, regionCode = "RU-BEL", regionName = "Белгородская область",
        dangerType = type, level = DangerLevel.ATTACK, activatedAt = "12:00", kind = kind, place = place,
    )

    private fun early(
        id: String, type: EarlySignalType, ageHours: Long, place: String?,
        confirmed: Boolean = false,
    ) = EarlySignal(
        id = id, regionCode = "RU-BEL", type = type, place = place,
        sourceIds = listOf("s"), confirmations = if (confirmed) 2 else 1,
        confidence = if (confirmed) EarlySignalConfidence.CONFIDENT else EarlySignalConfidence.WEAK,
        firstAt = now - ageHours * h, lastAt = now - ageHours * h,
        displayUntil = now + 2 * h, linkUntil = now + 3 * h,
        status = if (confirmed) EarlySignalStatus.CONFIRMED_OFFICIAL else EarlySignalStatus.ACTIVE,
    )

    @Test
    fun tapRegionShowsCardWithAggregation() {
        val w = world(); val m = model(); val pose = m.overview
        // Внешний RU-BEL: точный тап по пустому месту контура.
        val tapped = hitTestRegion(740f, 350f, w, m, pose)
        assertNotNull(tapped)
        assertEquals("RU-BEL", tapped!!.code)
        // Вложенный регион выбирается как наименьший содержащий.
        assertEquals("RU-MOW", hitTestRegion(500f, 350f, w, m, pose, emptyList())?.code)
        assertEquals("RU-BEL", hitTestRegion(500f, 350f, w, m, pose, listOf(RegionLabelHit("RU-BEL", LabelRect(480f, 340f, 520f, 360f))))?.code)
        // Новая точка вне подписи, но внутри большого контура и вне малого.
        assertEquals("RU-BEL", tapped?.code)

        val events = listOf(
            event(1, DangerType.DRONE, 1, "Шебекино"),
            event(2, DangerType.AIR, 30, "Новая Таволжанка"),
            event(3, DangerType.MISSILE, 2, "Шебекино", EventKind.ALL_CLEAR),
            event(4, DangerType.MISSILE, 49, "Шебекино"),
        )
        val signals = listOf(
            early("e1", EarlySignalType.DRONE, 1, "Новая Таволжанка"),
            early("e2", EarlySignalType.MISSILE, 2, "Шебекино", confirmed = true),
            early("e3", EarlySignalType.AVIATION, 30, "Шебекино", confirmed = true),
            early("e4", EarlySignalType.RECON, 1, "Новая Таволжанка"),
        )
        val card = buildRegionCardData("RU-BEL", "Белгородская область", events, signals, now)

        // Активные: 24 ч — только БПЛА(1); 48 ч — БПЛА(1)+воздушная(1). Отбой и 49 ч не считаются.
        assertEquals(RegionDangerCounts(drone = 1), card.aggregate24.active)
        assertEquals(RegionDangerCounts(drone = 1, air = 1), card.aggregate48.active)
        // Ранние: неподтверждённые 24/48 — БПЛА(1); RECON вне трёх колонок.
        assertEquals(RegionDangerCounts(drone = 1), card.aggregate24.early)
        assertEquals(RegionDangerCounts(drone = 1), card.aggregate48.early)
        // Подтверждённые: 24 ч — ракетная(1); 48 ч — ракетная(1)+воздушная(1).
        assertEquals(RegionDangerCounts(missile = 1), card.aggregate24.confirmed)
        assertEquals(RegionDangerCounts(air = 1, missile = 1), card.aggregate48.confirmed)

        val shebekino = card.settlements.first { it.name == "Шебекино" }
        assertEquals(1, shebekino.active24); assertEquals(1, shebekino.active48)
        assertEquals(1, shebekino.confirmed24); assertEquals(2, shebekino.confirmed48)
        assertEquals(2, shebekino.total24); assertEquals(3, shebekino.total48)
        val tav = card.settlements.first { it.name == "Новая Таволжанка" }
        assertEquals(1, tav.early24); assertEquals(1, tav.active48)
        assertEquals(1, tav.total24); assertEquals(2, tav.total48)
        // Каждая строка НП содержит оба окна.
        assertEquals(listOf("Шебекино", "Новая Таволжанка"), card.settlements.map { it.name })

        val source = File("src/main/java/ru/kartaopasnosti/ui/map/RegionCard.kt").readText()
        assertTrue(source.contains("ScrollableSheet(title = data.name"))
        val sheet = File("src/main/java/ru/kartaopasnosti/ui/components/ScrollableSheet.kt").readText()
        assertTrue(sheet.contains("verticalScroll"))
        assertTrue(source.contains("РАЗБИВКА ПО НП"))
        assertTrue(source.contains("\"24 ч:"))
        assertTrue(source.contains("\"48 ч:"))
        assertTrue(source.contains("АГРЕГАТ · 24 / 48 Ч"))
        val screen = File("src/main/java/ru/kartaopasnosti/ui/DangerScreen.kt").readText()
        assertTrue(screen.contains("RegionCardOverlay(data = regionCardData"))
        assertTrue(screen.contains("buildRegionCardData("))
        assertTrue(screen.contains("regionCardHighlightCode = regionCardCode"))
    }

    @Test
    fun tapRegionHighlightsBoundaryYellow() {
        assertEquals(Color(0xFFFFD54A), RegionCardBoundaryYellow)
        val canvas = File("src/main/java/ru/kartaopasnosti/ui/map/DangerMapCanvas.kt").readText()
        val renderer = File("src/main/java/ru/kartaopasnosti/ui/map/StaticMapRasterRenderer.kt").readText()
        // 2Б-27: жёлтая граница карточки — в offscreen selection-overlay.
        assertTrue(canvas.contains("cardColor = RegionCardBoundaryYellow.toArgb()"))
        assertTrue(canvas.contains("regionCardHighlightCode = regionCardHighlightCode"))
        assertTrue(renderer.contains("regionCardHighlightCode"))
        assertTrue(renderer.contains("3.2f * density"))
        assertTrue(renderer.contains("5.4f * density"))
        assertTrue(canvas.contains("if (region != null) currentOnRegionTap(region.code)"))
        // Город проверяется раньше региона, регион — раньше «пустого» тапа.
        assertTrue(canvas.indexOf("val cityHit = cityLabelHits.hit") < canvas.indexOf("hitTestRegion("))
        assertTrue(canvas.indexOf("hitTestRegion(") < canvas.indexOf("else currentOnMapEmptyTap()"))
        // Подпись региона важнее пересекающей её реки/трассы.
        assertTrue(canvas.indexOf("val labelRegion = regionLabelHits.hit") < canvas.indexOf("val riverHit = hitTestRiver"))
    }

    @Test
    fun regionZoneIsNearestSettlementAndRowsSortByDistanceWithOwnZones() {
        // Три НП внутри контура и один далёкий вне его. Проекция реальная, расстояния задаём
        // таблицей, чтобы проверить именно агрегацию/сортировку, а не геодезию.
        val ближний = DirectoryCity("Ближний", 50.50, 36.30)
        val средний = DirectoryCity("Средний", 50.50, 36.50)
        val дальний = DirectoryCity("Дальний", 50.50, 36.70)
        val вне = DirectoryCity("Вне региона", 60.0, 100.0)
        val projectedInside = listOf(ближний, средний, дальний).map { AlbersRussia.project(it.lon, it.lat) }
        val outsidePoint = AlbersRussia.project(вне.lon, вне.lat)
        val x0 = projectedInside.minOf { it.x } - 0.01
        val x1 = projectedInside.maxOf { it.x } + 0.01
        val y0 = projectedInside.minOf { it.y } - 0.01
        val y1 = projectedInside.maxOf { it.y } + 0.01
        assertFalse(outsidePoint.x in x0..x1 && outsidePoint.y in y0..y1)
        val belgorod = region("RU-BEL", x0.toFloat(), y0.toFloat(), x1.toFloat(), y1.toFloat())
        val distances = mapOf("Ближний" to 50.0, "Средний" to 250.0, "Дальний" to 650.0, "Вне региона" to 1.0)
        val context = buildRegionBorderContext(
            belgorod, listOf(ближний, средний, дальний, вне), distanceKm = { distances[it.name] },
        )
        assertNotNull(context)
        context!!
        assertEquals("0-100", context.borderZone)
        assertEquals("Ближний", context.nearestSettlement)
        assertEquals(50.0, context.nearestSettlementKm!!, 0.0)
        assertFalse("НП вне контура не участвует", context.placeDistancesKm.containsKey("вне региона"))

        // Специально даём дальнему больше всего событий, а «Без привязки» — ещё больше:
        // алфавит/количество не должны перебивать удалённость; неизвестный НП — в конце.
        val events = listOf(
            event(1, DangerType.DRONE, 1, "Ближний"),
            event(2, DangerType.DRONE, 1, "Средний"),
            event(3, DangerType.DRONE, 1, "Средний"),
            event(4, DangerType.DRONE, 1, "Дальний"),
            event(5, DangerType.DRONE, 1, "Дальний"),
            event(6, DangerType.DRONE, 1, "Дальний"),
            event(7, DangerType.DRONE, 1, "Без привязки к НП"),
            event(8, DangerType.DRONE, 1, "Без привязки к НП"),
            event(9, DangerType.DRONE, 1, "Без привязки к НП"),
            event(10, DangerType.DRONE, 1, "Без привязки к НП"),
            event(11, DangerType.DRONE, 1, "Без привязки к НП"),
        )
        val card = buildRegionCardData(
            "RU-BEL", "Белгородская область", events, emptyList(), now, borderContext = context,
        )
        assertEquals("0-100", card.borderZone)
        assertEquals("в зоне 0–100 км", regionZoneHeader(card.borderZone!!))
        assertEquals(
            listOf("Ближний", "Средний", "Дальний", "Без привязки к НП"),
            card.settlements.map { it.name },
        )
        // У каждой строки собственная зона/расстояние и собственный агрегат.
        assertEquals("0-100", card.settlements[0].borderZone)
        assertEquals(50.0, card.settlements[0].distanceKm!!, 0.0)
        assertEquals("100-500", card.settlements[1].borderZone)
        assertEquals(2, card.settlements[1].total24)
        assertEquals("500-1000", card.settlements[2].borderZone)
        assertEquals(3, card.settlements[2].total24)
        assertNull(card.settlements[3].distanceKm)
        assertNull(card.settlements[3].borderZone)
        assertEquals(5, card.settlements[3].total24)
        // Событийный НП может отсутствовать в полном справочнике (live: Красногвардейское
        // Белгородской обл.). Он приходит из cities-hot-points и тоже получает свою зону.
        val hot = CityHotPoint("Красногвардейское", emptyList(), "RU-BEL", 50.50, 36.45)
        val fallbackDistances = mapOf("Ближний" to 50.0, "Красногвардейское" to 75.0)
        val hotContext = buildRegionBorderContext(
            belgorod, listOf(ближний), distanceKm = { fallbackDistances[it.name] }, hotPoints = listOf(hot),
        )
        assertNotNull(hotContext)
        assertEquals(75.0, hotContext!!.placeDistancesKm["красногвардейское"]!!, 0.0)
        val hotCard = buildRegionCardData(
            "RU-BEL", "Белгородская область",
            listOf(event(12, DangerType.DRONE, 1, "Красногвардейское")), emptyList(), now,
            borderContext = hotContext,
        )
        assertEquals(75.0, hotCard.settlements.single().distanceKm!!, 0.0)
        assertEquals("0-100", hotCard.settlements.single().borderZone)
        // Заголовок — не зона центра/среднего НП: в карточке показываем именно worst-case.
        val source = File("src/main/java/ru/kartaopasnosti/ui/map/RegionCard.kt").readText()
        assertTrue(source.contains("subtitle = data.borderZone?.let(::regionZoneHeader)"))
        assertTrue(source.contains("${'$'}{row.distanceKm?.let"))
        assertTrue(source.contains("regionZoneHeader(row.borderZone)"))
    }
}
