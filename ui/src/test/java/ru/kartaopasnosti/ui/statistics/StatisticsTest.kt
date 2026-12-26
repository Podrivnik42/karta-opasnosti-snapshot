package ru.kartaopasnosti.ui.statistics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.kartaopasnosti.data.model.DangerType

class StatisticsTest {
    private val hour = 3_600_000L
    private val now = 2_000_000_000_000L
    private fun rec(at: Long, kind: String = "ALERT", type: String = "DRONE", region: String = "RU-MOW") =
        StatisticsRecord(at, null, region, kind, type, null, null, "fresh")

    @Test
    fun jsonlRoundTripAndSeventyTwoHourRotation() {
        val rows = listOf(rec(now - 73 * hour), rec(now - 71 * hour), rec(now - hour, kind = "ALL_CLEAR"))
        val decoded = StatisticsCodec.decode(rows.joinToString("\n") { StatisticsCodec.encode(it) })
        assertEquals(rows, decoded)
        assertEquals(2, StatisticsCodec.retain(decoded, now).size)
        assertTrue(StatisticsCodec.retain(decoded, now).all { it.received_at >= now - 72 * hour })
    }

    @Test
    fun overviewCounts24And48HoursManuallyAndKeepsClearSeparate() {
        val rows = listOf(
            rec(now - hour, type = "DRONE", region = "RU-MOW"),
            rec(now - 2 * hour, type = "MISSILE", region = "RU-SPE"),
            rec(now - 23 * hour, type = "AIR", region = "RU-MOW"),
            rec(now - 25 * hour, type = "DRONE", region = "RU-KHER"),
            rec(now - 30 * hour, kind = "ALL_CLEAR", region = "RU-MOW"),
            rec(now - 47 * hour, type = "DRONE", region = "RU-SPE"),
            rec(now - 49 * hour, kind = "ALL_CLEAR"),
        )
        val d = StatisticsAggregator.overview(rows, now, 24)
        assertEquals(3, d.alerts); assertEquals(0, d.clears); assertEquals(2, d.territories)
        assertEquals(mapOf(DangerType.DRONE to 1, DangerType.MISSILE to 1, DangerType.AIR to 1, DangerType.AVIATION to 0), d.byType)
        val f = StatisticsAggregator.overview(rows, now, 48)
        assertEquals(5, f.alerts); assertEquals(1, f.clears); assertEquals(3, f.territories)
        assertEquals(3, f.byType[DangerType.DRONE])
        assertEquals("RU-MOW", StatisticsAggregator.regions(rows, now, 24).first().regionCode)
    }
}
