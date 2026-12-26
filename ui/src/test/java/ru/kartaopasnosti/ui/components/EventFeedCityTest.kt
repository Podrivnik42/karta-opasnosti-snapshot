package ru.kartaopasnosti.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test
import ru.kartaopasnosti.data.model.DangerEvent
import ru.kartaopasnosti.data.model.DangerLevel
import ru.kartaopasnosti.data.model.DangerType
import ru.kartaopasnosti.data.model.EventKind

class EventFeedCityTest {
    private fun event(place: String?) = DangerEvent(
        id = 1L,
        occurredAt = 1_000L,
        regionCode = "RU-KHER",
        regionName = "Херсонская область",
        dangerType = DangerType.DRONE,
        level = DangerLevel.ATTACK,
        activatedAt = "10:00",
        kind = EventKind.ALERT,
        place = place,
    )

    @Test
    fun cityEventShowsCanonicalCityThenRegion() {
        assertEquals(
            "Лазурное — Херсонская область",
            feedEventLocation(event("Лазурное"), cityName = "Лазурное"),
        )
    }

    @Test
    fun aliasUsesCanonicalNameInFeed() {
        assertEquals(
            "Чистяково — Херсонская область",
            feedEventLocation(event("Торез"), cityName = "Чистяково"),
        )
    }

    @Test
    fun oblastEventKeepsRegionOnlyFormat() {
        assertEquals(
            "Херсонская область",
            feedEventLocation(event(place = null), cityName = null),
        )
    }
}
