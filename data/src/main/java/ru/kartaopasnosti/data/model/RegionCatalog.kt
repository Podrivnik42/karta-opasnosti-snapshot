package ru.kartaopasnosti.data.model

/**
 * Сведения о субъекте РФ: канонический код и отображаемое название.
 *
 * Коды основаны на ISO 3166-2:RU. Для Республики Крым и Севастополя
 * используются коды RU-CR и RU-SEV соответственно. Эти же значения
 * применяются в поле region_code удалённой ленты и в regions.json.
 */
data class RegionInfo(val code: String, val name: String)

/** Справочник 85 субъектов РФ, совпадающий с набором полигонов офлайн-карты. */
object RegionCatalog {
    val all: List<RegionInfo> = listOf(
        RegionInfo("RU-AD", "Республика Адыгея"),
        RegionInfo("RU-AL", "Республика Алтай"),
        RegionInfo("RU-ALT", "Алтайский край"),
        RegionInfo("RU-AMU", "Амурская область"),
        RegionInfo("RU-ARK", "Архангельская область"),
        RegionInfo("RU-AST", "Астраханская область"),
        RegionInfo("RU-BA", "Республика Башкортостан"),
        RegionInfo("RU-BEL", "Белгородская область"),
        RegionInfo("RU-BRY", "Брянская область"),
        RegionInfo("RU-BU", "Республика Бурятия"),
        RegionInfo("RU-CE", "Чеченская Республика"),
        RegionInfo("RU-CHE", "Челябинская область"),
        RegionInfo("RU-CHU", "Чукотский автономный округ"),
        RegionInfo("RU-CR", "Республика Крым"),
        RegionInfo("RU-CU", "Чувашская Республика — Чувашия"),
        RegionInfo("RU-DA", "Республика Дагестан"),
        RegionInfo("RU-IN", "Республика Ингушетия"),
        RegionInfo("RU-IRK", "Иркутская область"),
        RegionInfo("RU-IVA", "Ивановская область"),
        RegionInfo("RU-KAM", "Камчатский край"),
        RegionInfo("RU-KB", "Кабардино-Балкарская Республика"),
        RegionInfo("RU-KC", "Карачаево-Черкесская Республика"),
        RegionInfo("RU-KDA", "Краснодарский край"),
        RegionInfo("RU-KEM", "Кемеровская область — Кузбасс"),
        RegionInfo("RU-KGD", "Калининградская область"),
        RegionInfo("RU-KGN", "Курганская область"),
        RegionInfo("RU-KHA", "Хабаровский край"),
        RegionInfo("RU-KHM", "Ханты-Мансийский автономный округ — Югра"),
        RegionInfo("RU-KIR", "Кировская область"),
        RegionInfo("RU-KK", "Республика Хакасия"),
        RegionInfo("RU-KL", "Республика Калмыкия"),
        RegionInfo("RU-KLU", "Калужская область"),
        RegionInfo("RU-KO", "Республика Коми"),
        RegionInfo("RU-KOS", "Костромская область"),
        RegionInfo("RU-KR", "Республика Карелия"),
        RegionInfo("RU-KRS", "Курская область"),
        RegionInfo("RU-KYA", "Красноярский край"),
        RegionInfo("RU-LEN", "Ленинградская область"),
        RegionInfo("RU-LIP", "Липецкая область"),
        RegionInfo("RU-MAG", "Магаданская область"),
        RegionInfo("RU-ME", "Республика Марий Эл"),
        RegionInfo("RU-MO", "Республика Мордовия"),
        RegionInfo("RU-MOS", "Московская область"),
        RegionInfo("RU-MOW", "Москва"),
        RegionInfo("RU-MUR", "Мурманская область"),
        RegionInfo("RU-NEN", "Ненецкий автономный округ"),
        RegionInfo("RU-NGR", "Новгородская область"),
        RegionInfo("RU-NIZ", "Нижегородская область"),
        RegionInfo("RU-NVS", "Новосибирская область"),
        RegionInfo("RU-OMS", "Омская область"),
        RegionInfo("RU-ORE", "Оренбургская область"),
        RegionInfo("RU-ORL", "Орловская область"),
        RegionInfo("RU-PER", "Пермский край"),
        RegionInfo("RU-PNZ", "Пензенская область"),
        RegionInfo("RU-PRI", "Приморский край"),
        RegionInfo("RU-PSK", "Псковская область"),
        RegionInfo("RU-ROS", "Ростовская область"),
        RegionInfo("RU-RYA", "Рязанская область"),
        RegionInfo("RU-SA", "Республика Саха (Якутия)"),
        RegionInfo("RU-SAK", "Сахалинская область"),
        RegionInfo("RU-SAM", "Самарская область"),
        RegionInfo("RU-SAR", "Саратовская область"),
        RegionInfo("RU-SE", "Республика Северная Осетия — Алания"),
        RegionInfo("RU-SEV", "Севастополь"),
        RegionInfo("RU-SMO", "Смоленская область"),
        RegionInfo("RU-SPE", "Санкт-Петербург"),
        RegionInfo("RU-STA", "Ставропольский край"),
        RegionInfo("RU-SVE", "Свердловская область"),
        RegionInfo("RU-TA", "Республика Татарстан"),
        RegionInfo("RU-TAM", "Тамбовская область"),
        RegionInfo("RU-TOM", "Томская область"),
        RegionInfo("RU-TUL", "Тульская область"),
        RegionInfo("RU-TVE", "Тверская область"),
        RegionInfo("RU-TY", "Республика Тыва"),
        RegionInfo("RU-TYU", "Тюменская область"),
        RegionInfo("RU-UD", "Удмуртская Республика"),
        RegionInfo("RU-ULY", "Ульяновская область"),
        RegionInfo("RU-VGG", "Волгоградская область"),
        RegionInfo("RU-VLA", "Владимирская область"),
        RegionInfo("RU-VLG", "Вологодская область"),
        RegionInfo("RU-VOR", "Воронежская область"),
        RegionInfo("RU-YAN", "Ямало-Ненецкий автономный округ"),
        RegionInfo("RU-YAR", "Ярославская область"),
        RegionInfo("RU-YEV", "Еврейская автономная область"),
        RegionInfo("RU-ZAB", "Забайкальский край"),
    )

    private val byCode: Map<String, RegionInfo> = all.associateBy { it.code }

    /**
     * Территории, которые есть в геоданных карты, но не входят в мониторируемый
     * список 85 регионов. Нужны только для валидации region_code входящей ленты:
     * настройки «Мой регион» и DEMO по-прежнему используют [all].
     */
    val feedOnly: List<RegionInfo> = listOf(
        RegionInfo("RU-DNR", "Донецкая Народная Республика"),
        RegionInfo("RU-LNR", "Луганская Народная Республика"),
        RegionInfo("RU-KHER", "Херсонская область"),
        RegionInfo("RU-ZAP", "Запорожская область"),
    )
    private val feedByCode: Map<String, RegionInfo> = feedOnly.associateBy { it.code }

    /** Находит регион по коду без учёта регистра; для неизвестного кода возвращает null. */
    fun find(code: String): RegionInfo? = byCode[code.trim().uppercase(java.util.Locale.ROOT)]

    /** Поиск для входящей ленты: 85 регионов + четыре территории с полигонами в regions.json. */
    fun findForFeed(code: String): RegionInfo? {
        val normalized = code.trim().uppercase(java.util.Locale.ROOT)
        return byCode[normalized] ?: feedByCode[normalized]
    }

    /** Возвращает регион по коду или выбрасывает исключение для неизвестного кода. */
    fun require(code: String): RegionInfo = find(code) ?: error("Неизвестный код региона: $code")

    val codes: Set<String> get() = byCode.keys
}
