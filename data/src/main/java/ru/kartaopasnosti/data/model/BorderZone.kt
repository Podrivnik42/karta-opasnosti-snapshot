package ru.kartaopasnosti.data.model

const val BORDER_ZONE_0_100 = "0-100"
const val BORDER_ZONE_100_500 = "100-500"
const val BORDER_ZONE_500_1000 = "500-1000"
const val BORDER_ZONE_OVER_1000 = ">1000"

val BORDER_ZONE_KEYS: List<String> = listOf(
    BORDER_ZONE_0_100,
    BORDER_ZONE_100_500,
    BORDER_ZONE_500_1000,
    BORDER_ZONE_OVER_1000,
)

/** Д-10: допустимые зоны из snapshot_v2; неизвестное/отсутствующее значение → null. */
fun normalizeBorderZone(raw: String?): String? =
    raw?.trim()?.takeIf { it in BORDER_ZONE_KEYS }
