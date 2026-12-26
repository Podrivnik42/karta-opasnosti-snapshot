package ru.kartaopasnosti.ui.map

/** Подпись крупной островной части мультиполигона и её якорь в координатах проекции. */
data class PolygonPartLabel(
    val text: String,
    val anchor: MapPoint,
)

private data class PartLabelDefinition(
    val regionCode: String,
    val partName: String,
    val polygonIndices: List<Int>,
)

/**
 * Названия крупных островных частей России (площадь частей от ~1000 км²).
 * Индексы относятся к порядку полигонов соответствующего региона в regions.json.
 * Земля Франца-Иосифа — группа островов 117..195; Новая Земля — два крупных острова.
 */
private val PART_LABEL_DEFINITIONS = listOf(
    PartLabelDefinition("RU-ARK", "Новая Земля", listOf(84, 116)),
    PartLabelDefinition("RU-ARK", "Земля Франца-Иосифа", (117..195).toList()),
    PartLabelDefinition("RU-SA", "Новосибирские острова", listOf(265, 250, 234, 243, 254, 77, 242)),
    PartLabelDefinition("RU-KYA", "Северная Земля", listOf(432, 398, 444, 425)),
    PartLabelDefinition("RU-KYA", "Большой Бегичев", listOf(146)),
    PartLabelDefinition("RU-CHU", "Остров Врангеля", listOf(2)),
    PartLabelDefinition("RU-CHU", "Айон", listOf(0)),
    PartLabelDefinition("RU-KAM", "Карагинский остров", listOf(24)),
    PartLabelDefinition("RU-KAM", "Командорские острова", listOf(56, 51)),
    PartLabelDefinition("RU-NEN", "Колгуев", listOf(65)),
    PartLabelDefinition("RU-NEN", "Вайгач", listOf(78)),
    PartLabelDefinition("RU-SAK", "Итуруп", listOf(21)),
    PartLabelDefinition("RU-SAK", "Парамушир", listOf(77)),
    PartLabelDefinition("RU-SAK", "Кунашир", listOf(19)),
    PartLabelDefinition("RU-SAK", "Уруп", listOf(28)),
    PartLabelDefinition("RU-KHA", "Большой Шантар", listOf(67)),
)

/**
 * Подписи «Название части (Область)» для активного региона.
 * Якорь — взвешенный по площади центроид частей группы (не континентальный
 * labelPoint региона). Неизвестный регион или изменение геометрии не падают.
 */
fun polygonPartLabels(region: RegionShape): List<PolygonPartLabel> =
    PART_LABEL_DEFINITIONS
        .asSequence()
        .filter { it.regionCode == region.code }
        .mapNotNull { definition ->
            val parts = definition.polygonIndices.mapNotNull { index ->
                region.polygons.getOrNull(index)?.takeIf { it.area > 0.0 && it.area.isFinite() }
            }
            val totalArea = parts.sumOf { it.area }
            if (parts.isEmpty() || totalArea <= 0.0) return@mapNotNull null
            val anchor = MapPoint(
                x = parts.sumOf { it.labelPoint.x * it.area } / totalArea,
                y = parts.sumOf { it.labelPoint.y * it.area } / totalArea,
            )
            PolygonPartLabel(
                text = "${definition.partName} (${region.name})",
                anchor = anchor,
            )
        }
        .toList()
