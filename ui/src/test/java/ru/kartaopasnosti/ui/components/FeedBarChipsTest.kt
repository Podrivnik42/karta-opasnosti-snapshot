package ru.kartaopasnosti.ui.components

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.kartaopasnosti.data.model.Corroboration
import ru.kartaopasnosti.data.model.CorroborationStrength
import ru.kartaopasnosti.data.model.EarlySignal
import ru.kartaopasnosti.data.model.EarlySignalConfidence
import ru.kartaopasnosti.data.model.EarlySignalStatus
import ru.kartaopasnosti.data.model.EarlySignalType
import ru.kartaopasnosti.data.model.confirmedEarlyCounterShouldShow
import ru.kartaopasnosti.data.model.confirmedEarlyCounterText
import ru.kartaopasnosti.data.model.confirmedEarlySignals
import ru.kartaopasnosti.data.model.newestConfirmedEarlySignal
import ru.kartaopasnosti.data.source.EarlySignalParser

class FeedBarChipsTest {
    private val base = 1_800_000_000_000L
    private fun src(path: String): String =
        listOf(File(path), File("ui/$path")).first { it.exists() }.readText(Charsets.UTF_8)

    private fun signal(
        id: String,
        status: EarlySignalStatus = EarlySignalStatus.CONFIRMED_OFFICIAL,
        lastAt: Long = base,
        corroboration: Corroboration? = null,
    ) = EarlySignal(
        id = id,
        regionCode = "RU-BEL",
        type = EarlySignalType.DRONE,
        place = "Шебекино",
        sourceIds = listOf("a", "b"),
        confirmations = 2,
        confidence = EarlySignalConfidence.CONFIDENT,
        firstAt = base,
        lastAt = lastAt,
        displayUntil = lastAt + 120 * 60_000L,
        linkUntil = base + 3 * 60 * 60_000L,
        status = status,
        corroboration = corroboration,
    )

    @Test
    fun confirmedCountIncludesStatusOrStrongOfficialCorroborationAndExcludesExpiredCleared() {
        val signals = listOf(
            signal("confirmed", EarlySignalStatus.CONFIRMED_OFFICIAL, lastAt = base + 3),
            signal(
                "strong-official",
                EarlySignalStatus.ACTIVE,
                lastAt = base + 5,
                corroboration = Corroboration(listOf("primary", "official"), CorroborationStrength.STRONG),
            ),
            signal("active", EarlySignalStatus.ACTIVE, lastAt = base + 7),
            signal("expired", EarlySignalStatus.EXPIRED_UNCONFIRMED, lastAt = base + 9),
            signal("cleared", EarlySignalStatus.CLEARED_BY_SOURCE, lastAt = base + 11),
            signal("weak-official", EarlySignalStatus.ACTIVE, corroboration = Corroboration(listOf("official"), CorroborationStrength.WEAK)),
        )
        val confirmed = confirmedEarlySignals(signals)
        assertEquals(setOf("confirmed", "strong-official"), confirmed.map { it.id }.toSet())
        assertEquals(2, confirmed.size)
        assertEquals("strong-official", newestConfirmedEarlySignal(signals)?.id)
        assertTrue(confirmedEarlyCounterShouldShow(2))
        assertFalse("N=0 → чип скрыт", confirmedEarlyCounterShouldShow(0))
        assertEquals("ПОДТВЕРЖДЁННЫХ: 2", confirmedEarlyCounterText(2))
        // После cleared/expired список пересчитывается и N уменьшается/скрывается.
        assertEquals(1, confirmedEarlySignals(signals - signals[0]).size)
        assertFalse(confirmedEarlyCounterShouldShow(confirmedEarlySignals(emptyList()).size))
    }

    @Test
    fun snapshotV2ParsesEarlyCorroborationAndStatusForConfirmedChip() {
        val text = """
            {"schema_version":2,"r_signals":[
              {"id":"RU-BEL:drone:1","region":"RU-BEL","type":"drone","place":"Шебекино",
               "source_ids":["a"],"confirmations":1,"confidence":"weak",
               "first_at":"2026-12-26T05:00:00Z","last_at":"2026-12-26T05:01:00Z",
               "display_until":"2026-12-26T07:00:00Z","link_until":"2026-12-26T08:00:00Z",
               "status":"active","corroboration":{"types":["primary","official"],"strength":"strong"}},
              {"id":"RU-BEL:drone:2","region":"RU-BEL","type":"drone",
               "source_ids":["a"],"confirmations":1,"confidence":"weak",
               "first_at":"2026-12-26T05:00:00Z","last_at":"2026-12-26T05:02:00Z",
               "display_until":"2026-12-26T07:00:00Z","link_until":"2026-12-26T08:00:00Z",
               "status":"confirmed_official"},
              {"id":"RU-BEL:drone:3","region":"RU-BEL","type":"drone",
               "source_ids":["a"],"confirmations":1,"confidence":"weak",
               "first_at":"2026-12-26T05:00:00Z","last_at":"2026-12-26T05:03:00Z",
               "display_until":"2026-12-26T07:00:00Z","link_until":"2026-12-26T08:00:00Z",
               "status":"cleared_by_source"}
            ]}
        """.trimIndent()
        val parsed = EarlySignalParser.parse(text, base)
        assertEquals(2, confirmedEarlySignals(parsed).size)
        assertEquals(CorroborationStrength.STRONG, parsed.first { it.id.endsWith(":1") }.corroboration?.strength)
        assertEquals("RU-BEL:drone:2", newestConfirmedEarlySignal(parsed)?.id)
    }

    @Test
    fun feedBarOrderAndPhoneWrapAndFocusWiring() {
        val feed = src("src/main/java/ru/kartaopasnosti/ui/components/EventFeed.kt")
        val column = src("src/main/java/ru/kartaopasnosti/ui/components/DangerControlColumn.kt")
        val screen = src("src/main/java/ru/kartaopasnosti/ui/DangerScreen.kt")
        val title = feed.indexOf("text = \"Лента событий\"")
        val active = feed.indexOf("MapStatusChip(", title)
        val early = feed.indexOf("EarlyCounterChip(", active)
        val confirmed = feed.indexOf("ConfirmedEarlyCounterChip(", early)
        val records = feed.indexOf("eventHistoryCounterText(events.size)", confirmed)
        assertTrue("порядок: заголовок → Активных → Ранних → Подтверждённых → Записей", title in 0 until active && active < early && early < confirmed && confirmed < records)
        assertTrue("телефонный перенос: FlowRow", feed.contains("FlowRow("))
        assertTrue(feed.contains("verticalArrangement = Arrangement.spacedBy(3.dp)"))
        assertTrue("чип подтверждённых скрыт при N=0", src("src/main/java/ru/kartaopasnosti/ui/components/EarlyCounterChip.kt").contains("if (!confirmedEarlyCounterShouldShow(count)) return"))
        assertTrue(screen.contains("confirmedEarlyCount = confirmedEarly.size"))
        assertTrue(screen.contains("onConfirmedEarlyClick = {"))
        assertTrue(screen.contains("newestConfirmedEarlySignal(state.earlySignals)"))
        assertTrue("Д-9: зум под логотипом", column.indexOf("MapHeader(") < column.indexOf("MapControls("))
        assertTrue("Правка 10: ТРАССА перенесена в бар ленты", feed.contains("SelectedRouteChip("))
        assertTrue(feed.contains("selectedRouteAlert"))
        assertTrue(feed.indexOf("ConfirmedEarlyCounterChip(") < feed.indexOf("SelectedRouteChip("))
        assertTrue("Правка 10: колонка без трассового чипа", !column.contains("selectedRouteChipText") && !column.contains("selectedRouteAlert"))
        val routeChip = src("src/main/java/ru/kartaopasnosti/ui/components/RouteChip.kt")
        assertTrue(routeChip.contains("DangerColors.DangerBright"))
        assertTrue(routeChip.contains("rememberInfiniteTransition"))
        assertTrue(routeChip.contains("onClick"))
        assertTrue("Правка 10: Записей справа после визуального отступа", feed.indexOf("Spacer(Modifier.width(6.dp))") < feed.indexOf("eventHistoryCounterText(events.size)"))
        assertTrue(feed.indexOf("eventHistoryCounterText(events.size)") < feed.indexOf("IconButton(", feed.indexOf("eventHistoryCounterText(events.size)")))
        assertFalse(column.contains("MapStatusChip("))
        assertFalse(column.contains("EarlyCounterChip("))
    }
}
