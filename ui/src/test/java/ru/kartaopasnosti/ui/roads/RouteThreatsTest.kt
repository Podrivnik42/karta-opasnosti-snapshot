package ru.kartaopasnosti.ui.roads

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.kartaopasnosti.data.model.EarlySignal
import ru.kartaopasnosti.data.model.EarlySignalConfidence
import ru.kartaopasnosti.data.model.EarlySignalStatus
import ru.kartaopasnosti.data.model.EarlySignalType
import ru.kartaopasnosti.data.model.ActiveDanger
import ru.kartaopasnosti.data.model.DangerLevel
import ru.kartaopasnosti.data.model.DangerType
import ru.kartaopasnosti.data.settings.UserPreferences
import ru.kartaopasnosti.ui.map.CityHotPoint
import ru.kartaopasnosti.ui.map.CityHotPoints
import ru.kartaopasnosti.ui.map.FederalRoads
import ru.kartaopasnosti.ui.map.LonLat
import ru.kartaopasnosti.ui.map.RoadRoute
import ru.kartaopasnosti.ui.map.filterRoadRoutes

class RouteThreatsTest {
    private val route = RoadRoute(
        ref = "Р-158",
        name = "Нижний Новгород — Саратов",
        lines = listOf(listOf(LonLat(37.0, 55.0), LonLat(37.0, 56.0))),
        regions = setOf("RU-BEL", "RU-MOS"),
    )
    private val kmPerDegree = 6371.0088 * Math.PI / 180.0

    private fun cityAtKm(km: Double): CityHotPoints = CityHotPoints.from(
        listOf(
            CityHotPoint(
                "Тест", emptyList(), "RU-BEL", 55.5,
                37.0 + km / (kmPerDegree * Math.cos(Math.toRadians(55.5))),
            ),
        ),
    )

    @Test
    fun bufferFiftyKmInsideBoundaryAndOutside() {
        val inside = RouteThreatPolicy.match("Тест", "RU-BEL", cityAtKm(40.0), route)
        assertEquals(RouteThreatKind.ON_ROUTE, inside?.kind)
        assertEquals("🛣 на трассе", inside?.markerText)
        assertTrue(inside!!.distanceKm!! < 50.0)

        val boundary = RouteThreatPolicy.match("Тест", "RU-BEL", cityAtKm(50.0), route)
        assertNotNull("точка ровно на 50 км должна попадать", boundary)
        assertEquals(RouteThreatKind.ON_ROUTE, boundary?.kind)
        assertTrue(boundary!!.distanceKm!! <= 50.001)

        assertNull(RouteThreatPolicy.match("Тест", "RU-BEL", cityAtKm(50.2), route))
    }

    @Test
    fun regionFallbackOnlyWithoutGeoreferenceAndMarkedWeaker() {
        val regionOnly = RouteThreatPolicy.match(null, "RU-BEL", null, route)
        assertEquals(RouteThreatKind.ON_ROUTE_REGION, regionOnly?.kind)
        assertTrue(regionOnly!!.weakRegion)
        assertEquals("🛣 на трассе (регион)", regionOnly.markerText)
        assertNull(regionOnly.distanceKm)

        val unknownPlace = RouteThreatPolicy.match("Неизвестный НП", "RU-MOS", CityHotPoints.from(emptyList()), route)
        assertEquals(RouteThreatKind.ON_ROUTE_REGION, unknownPlace?.kind)
        assertNull(RouteThreatPolicy.match(null, "RU-KDA", null, route))
        // Если у события есть геопривязка вне 50 км, региональная подсказка не применяется.
        assertNull(RouteThreatPolicy.match("Тест", "RU-BEL", cityAtKm(60.0), route))
    }

    @Test
    fun selectionPersistsInPreferencesAndResetClearsIt() {
        val m4 = RoadRoute(
            ref = "М-4",
            name = "«Дон»",
            lines = listOf(listOf(LonLat(38.0, 55.0), LonLat(38.0, 56.0))),
        )
        val roads = FederalRoads(listOf(route, m4))
        assertEquals(listOf("Р-158"), UserPreferences(selectedRouteRefs = listOf("Р-158")).selectedRouteRefs)
        assertEquals("Р-158", normalizeSelectedRouteRef(" Р-158 ", FederalRoads(listOf(route))))
        assertNull(normalizeSelectedRouteRef(null, FederalRoads(listOf(route))))
        assertNull(normalizeSelectedRouteRef("М-999", FederalRoads(listOf(route))))
        assertEquals(listOf("Р-158", "М-4"), normalizeSelectedRouteRefs(listOf(" Р-158 ", "М-4", "М-999", "Р-158"), roads))
        assertEquals(listOf("Р-158", "М-4"), toggleSelectedRouteRef(emptyList(), "Р-158", roads).let {
            toggleSelectedRouteRef(it, "М-4", roads)
        })
        assertEquals(listOf("М-4"), toggleSelectedRouteRef(listOf("Р-158", "М-4"), "Р-158", roads))
        assertTrue(toggleSelectedRouteRef(listOf("Р-158"), "М-999", roads) == listOf("Р-158"))
        val reset = UserPreferences(selectedRouteRefs = listOf("Р-158")).copy(selectedRouteRefs = emptyList())
        assertTrue(reset.selectedRouteRefs.isEmpty())
        assertEquals("ТРАССА: Р-158", selectedRouteChipText("Р-158"))
        assertEquals("Выбрано трасс: 2 — Р-158, М-4", selectedRoutesCardSubtitle(listOf(route, m4)))
    }

    @Test
    fun ttsOnlyBattleOrConfidentEarlyAndWeakEarlyNeverSpeaks() {
        val battle = routeTtsDecision(
            isBattle = true, earlyConfident = false, onRoute = true,
            routeRef = "Р-158", regionName = "Белгородская область",
        )
        assertTrue(battle.allowed)
        assertEquals("Угроза на выбранной трассе Р-158, Белгородская область", battle.text)

        val confident = routeTtsDecision(
            isBattle = false, earlyConfident = true, onRoute = true,
            routeRef = "Р-158", regionName = "Белгородская область",
        )
        assertEquals(battle, confident)

        val weak = routeTtsDecision(
            isBattle = false, earlyConfident = false, onRoute = true,
            routeRef = "Р-158", regionName = "Белгородская область",
        )
        assertFalse(weak.allowed)
        assertNull(weak.text)
        assertFalse(routeTtsDecision(true, false, false, "Р-158", "Белгородская область").allowed)
    }

    @Test
    fun notificationOrderIsBattleThenRouteThenOrdinary() {
        assertEquals(RouteNotificationPriority.BATTLE, routeNotificationPriority(isBattle = true, onRoute = true))
        assertEquals(RouteNotificationPriority.ROUTE, routeNotificationPriority(isBattle = false, onRoute = true))
        assertEquals(RouteNotificationPriority.ORDINARY, routeNotificationPriority(isBattle = false, onRoute = false))
        assertTrue(RouteNotificationPriority.BATTLE.rank < RouteNotificationPriority.ROUTE.rank)
        assertTrue(RouteNotificationPriority.ROUTE.rank < RouteNotificationPriority.ORDINARY.rank)

        fun signal(id: String, confident: Boolean) = EarlySignal(
            id = id, regionCode = "RU-BEL", type = EarlySignalType.DRONE, place = null,
            sourceIds = if (confident) listOf("a", "b") else listOf("a"), confirmations = if (confident) 2 else 1,
            confidence = if (confident) EarlySignalConfidence.CONFIDENT else EarlySignalConfidence.WEAK,
            firstAt = 1L, lastAt = 1L, displayUntil = 2L, linkUntil = 3L,
            status = EarlySignalStatus.ACTIVE,
        )
        val ordinary = signal("ordinary", false)
        val onRoute = signal("route", true)
        val ordered = orderEarlySignalsForRoute(listOf(ordinary, onRoute)) { it.id == "route" }
        assertEquals(listOf("route", "ordinary"), ordered.map { it.id })
        assertEquals(2, ordered.first().confirmations)
        assertEquals(EarlySignalConfidence.CONFIDENT, ordered.first().confidence)
    }

    @Test
    fun chipAlertUsesActiveOnRouteAndRegionFallbackAndPicksNewestEvent() {
        val cities = cityAtKm(0.0)
        fun active(place: String?, region: String, since: Long, type: DangerType = DangerType.DRONE) = ActiveDanger(
            regionCode = region, regionName = region, dangerType = type, level = DangerLevel.ATTACK,
            activatedAt = null, since = since, sourceUpdatedAt = "", place = place,
        )
        fun early(id: String, place: String?, lastAt: Long) = EarlySignal(
            id = id, regionCode = "RU-BEL", type = EarlySignalType.DRONE, place = place,
            sourceIds = listOf("a", "b"), confirmations = 2,
            confidence = EarlySignalConfidence.CONFIDENT,
            firstAt = lastAt, lastAt = lastAt, displayUntil = lastAt + 10, linkUntil = lastAt + 20,
            status = EarlySignalStatus.ACTIVE,
        )
        val onRoute = active("Тест", "RU-BEL", 100)
        val onRouteRegion = active(null, "RU-BEL", 150, DangerType.MISSILE)
        val earlyOnRoute = early("e1", "Тест", 300)
        val targets = routeAlertTargets(listOf(onRoute, onRouteRegion), listOf(earlyOnRoute), cities, route)
        assertEquals(3, targets.size)
        assertTrue("ON_ROUTE даёт alert", targets.any { it.place == "Тест" && !it.isEarly })
        assertTrue("ON_ROUTE_REGION даёт alert", targets.any { it.place == null && !it.isEarly })
        assertEquals("самое новое событие — early с lastAt=300", "early:e1", newestRouteAlertTarget(
            listOf(onRoute, onRouteRegion), listOf(earlyOnRoute), cities, route,
        )?.id)
        assertTrue("без активных событий alert нет", routeAlertTargets(emptyList(), emptyList(), cities, route).isEmpty())
        // После «истечения/очистки» списки активных пусты → чип возвращается в обычный вид.
        assertNull(newestRouteAlertTarget(emptyList(), emptyList(), cities, route))
        assertEquals(SelectedRouteChipAction.FOCUS_ALERT_EVENT, selectedRouteChipAction(alert = true))
        assertEquals(SelectedRouteChipAction.CLEAR_SELECTION, selectedRouteChipAction(alert = false))
    }

    @Test
    fun multiRouteSelectionKeepsOrderAndDoesNotLeakUnknownRefs() {
        val roads = FederalRoads(
            listOf(
                RoadRoute("А-106", "Рублёво-Успенское шоссе", listOf(listOf(LonLat(37.0, 55.7), LonLat(37.1, 55.8)))),
                route,
                RoadRoute("М-4", "«Дон»", listOf(listOf(LonLat(38.0, 55.0), LonLat(38.0, 56.0)))),
            ),
        )
        val filteredChoice = filterRoadRoutes(roads, "106").single().ref
        val first = toggleSelectedRouteRef(emptyList(), filteredChoice, roads)
        val second = toggleSelectedRouteRef(first, "Р-158", roads)
        val third = toggleSelectedRouteRef(second, "М-4", roads)
        assertEquals(listOf("А-106", "Р-158", "М-4"), third)
        assertEquals(listOf("А-106", "М-4"), toggleSelectedRouteRef(third, "Р-158", roads))
        assertEquals(listOf("А-106", "Р-158", "М-4"), normalizeSelectedRouteRefs(listOf("А-106", "Р-158", "М-4", "нет"), roads))
        assertEquals(listOf("А-106", "Р-158", "М-4"), UserPreferences(selectedRouteRefs = third).selectedRouteRefs)
    }
}
