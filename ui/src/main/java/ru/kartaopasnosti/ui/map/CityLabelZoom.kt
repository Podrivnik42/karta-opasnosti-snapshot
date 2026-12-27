package ru.kartaopasnosti.ui.map

/** Правка 12: до первого порога подписей городов нет; на 1.0 — центры/крупные, на 2.0 — все. */
const val CITY_LABEL_MAJOR_MIN_LOG_ZOOM = 1.0f
const val CITY_LABEL_ALL_MIN_LOG_ZOOM = 2.0f

/** Областные центры и крупные города, присутствующие в справочнике городов. */
val CITY_LABEL_MAJOR_NAMES: Set<String> = setOf(
    "Белгород", "Курск", "Брянск", "Донецк", "Луганск", "Херсон", "Запорожье",
    "Симферополь", "Севастополь", "Керчь", "Мариуполь", "Макеевка", "Горловка",
    "Алчевск", "Енакиево", "Кадиевка", "Антрацит", "Красный Луч", "Снежное",
    "Шахтёрск", "Старый Оскол", "Губкин", "Железногорск", "Курчатов", "Мелитополь",
    "Бердянск", "Энергодар", "Новая Каховка", "Каховка", "Ялта", "Евпатория",
    "Феодосия", "Джанкой", "Бахчисарай", "Армянск", "Красноперекопск", "Судак", "Алушта",
)

fun cityLabelVisibleAtZoom(city: CityHotPoint, logZoom: Float): Boolean = when {
    logZoom < CITY_LABEL_MAJOR_MIN_LOG_ZOOM -> false
    logZoom < CITY_LABEL_ALL_MIN_LOG_ZOOM -> city.name in CITY_LABEL_MAJOR_NAMES
    else -> true
}

/** Подписи, разрешённые на текущем зуме; крупные идут первыми и занимают места первыми. */
fun visibleCityLabels(cities: List<CityHotPoint>, logZoom: Float): List<CityHotPoint> =
    if (logZoom < CITY_LABEL_MAJOR_MIN_LOG_ZOOM) emptyList() else cities
        .filter { cityLabelVisibleAtZoom(it, logZoom) }
        .sortedByDescending { it.name in CITY_LABEL_MAJOR_NAMES }
