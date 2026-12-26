package ru.kartaopasnosti.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test
import ru.kartaopasnosti.data.model.DangerEvent
import ru.kartaopasnosti.data.model.DangerLevel
import ru.kartaopasnosti.data.model.DangerType
import ru.kartaopasnosti.data.model.EventKind

class AlertBannerTitleTest {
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
    fun cityBannerUsesCanonicalCityThenRegionAndCanonicalDangerPhrase() {
        assertEquals(
            "Лазурное — Херсонская область: Угроза атаки БПЛА",
            alertBannerTitle(event("Лазурное"), cityName = "Лазурное"),
        )
        assertEquals(
            "Чистяково — Херсонская область: Угроза атаки БПЛА",
            alertBannerTitle(event("Торез"), cityName = "Чистяково"),
        )
    }

    @Test
    fun oblastBannerKeepsExistingRegionOnlyTemplate() {
        assertEquals(
            "Херсонская область: Угроза атаки БПЛА",
            alertBannerTitle(event(place = null), cityName = null),
        )
    }
}
