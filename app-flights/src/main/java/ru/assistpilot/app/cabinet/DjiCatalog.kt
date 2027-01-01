package ru.assistpilot.app.cabinet

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.util.UUID

@Serializable
data class CatalogMeta(
    val snapshot: String = "v1",
    val date: String = "2027-01-01",
    val note: String = "Справочник-снапшот v1 — расширяется",
)

@Serializable
data class CatalogModel(
    val id: String,
    val brand: String = "DJI",
    val model: String,
    val type: String = "quadcopter",
    val sizeInches: String = "",
    val weightG: String = "",
    val maxTakeoffMassG: String = "",
    val motorCount: String = "4",
    val motorType: String = "Бесколлекторные",
    val batteryChemistry: String = "LiPo",
    val batteryS: String = "",
    val batteryCapacityMah: String = "",
    val batteryCRating: String = "",
    val batteryMassG: String = "",
    val radioBranch: String = "digital",
    val protocol: String = "",
    val watchWhere: String = "helmet",
    val note: String = "",
    /** Очередь каталога: 1 — массовые 30 моделей, 2 — «очередь 2». */
    val queue: Int = 1,
    /** Штатный пульт DJI: ссылка на запись реестра аппаратуры. */
    val stockControllerId: String = "",
    val controlFrequencies: String = "",
    val rangeFccKm: String = "",
    val rangeCeKm: String = "",
    /** Что не подтверждено официальной спецификацией — «уточнить». */
    val unconfirmed: String = "",
)

@Serializable
data class DjiCatalogRoot(
    val meta: CatalogMeta = CatalogMeta(),
    val models: List<CatalogModel> = emptyList(),
)

/** Офлайн-справочник моделей БВС (каркас В2, снапшот v1): только данные, без сети. */
class DjiCatalog(context: Context) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    val root: DjiCatalogRoot by lazy {
        try {
            val text = context.assets.open("dji_catalog_v1.json").bufferedReader(Charsets.UTF_8).use { it.readText() }
            json.decodeFromString<DjiCatalogRoot>(text)
        } catch (_: Throwable) {
            DjiCatalogRoot()
        }
    }
    val models: List<CatalogModel> get() = root.models
    val snapshotNote: String get() = root.meta.note
    val brands: List<String> get() = models.map { it.brand }.distinct().ifEmpty { listOf("DJI") }

    fun modelsByBrand(brand: String): List<CatalogModel> = models.filter { it.brand == brand }

    /** Штатная комплектация коммерческой модели — конфигурация по умолчанию. */
    fun buildStockConfiguration(
        model: CatalogModel,
        controller: EquipmentRecord? = null,
        id: String = UUID.randomUUID().toString(),
        name: String = "Штатная комплектация",
    ): DroneConfiguration = EquipmentAutofill.buildStockConfiguration(model, controller, id, name)

    fun buildCommercialDrone(
        model: CatalogModel,
        controller: EquipmentRecord? = null,
        userConfigId: String = UUID.randomUUID().toString(),
    ): Drone {
        val now = System.currentTimeMillis()
        return Drone(
            id = UUID.randomUUID().toString(),
            name = model.model,
            type = model.type.ifBlank { "quadcopter" },
            branch = "commercial",
            brand = model.brand,
            model = model.model,
            serial = "",
            motorCount = model.motorCount,
            motorType = model.motorType,
            acquiredDate = "",
            registrationNumber = "",
            identificationIndex = "",
            registrationStatus = RegistrationStatus.NOT_REGISTERED,
            sizeInches = model.sizeInches,
            priority = false,
            configurations = listOf(buildStockConfiguration(model, controller = controller, id = userConfigId)),
            createdAt = now,
            updatedAt = now,
        )
    }
}
