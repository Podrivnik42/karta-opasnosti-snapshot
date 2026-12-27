package ru.kartaopasnosti.ui.regions

import java.util.Locale
import ru.kartaopasnosti.data.model.RegionCatalog
import ru.kartaopasnosti.data.model.RegionInfo

/** Д-3: поиск субъекта по названию (и коду) сверху полного списка. */
fun filterRegions(query: String): List<RegionInfo> {
    val needle = query.trim().lowercase(Locale.ROOT)
    if (needle.isEmpty()) return RegionCatalog.all
    return RegionCatalog.all.filter { region ->
        region.name.lowercase(Locale.ROOT).contains(needle) ||
            region.code.lowercase(Locale.ROOT).contains(needle)
    }
}

/** Д-3: переключает галочку, сохраняя порядок (первый выбранный — приоритетный). */
fun toggleSelectedRegion(codes: List<String>, code: String): List<String> {
    val normalized = codes.mapNotNull { RegionCatalog.find(it)?.code }.distinct()
    return if (code in normalized) normalized.filterNot { it == code } else normalized + code
}

fun selectedRegionsSubtitle(codes: List<String>): String {
    val names = codes.mapNotNull { RegionCatalog.find(it)?.name }
    return when {
        names.isEmpty() -> "не выбраны"
        names.size == 1 -> names.first()
        else -> "${names.first()} + ${names.size - 1}"
    }
}

fun selectedRegionsCounter(codes: List<String>): String = "Выбрано: ${codes.size}"

/** Пустой список выбранных регионов = фильтр не активен (все регионы показываются как раньше). */
fun regionMatchesSelection(selectedCodes: List<String>, regionCode: String): Boolean =
    selectedCodes.isEmpty() || regionCode in selectedCodes

/** Правка 11: все выбранные регионы (только существующие на карте), одинаково и без дублей. */
fun selectedRegionHighlightCodes(
    selectedCodes: List<String>,
    availableCodes: Collection<String>,
): List<String> = selectedCodes.filter { it in availableCodes }.distinct()
