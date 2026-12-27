package ru.kartaopasnosti.ui.statistics

import android.content.res.AssetManager
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import ru.kartaopasnosti.data.model.RegionCatalog

@Serializable
data class RegionCenter(
    val code: String,
    val center: String,
    val lat: Double,
    val lon: Double,
    val distance_km: Double,
    val zone: String,
)

class RegionCenters(val centers: List<RegionCenter>) {
    private val byCode = centers.associateBy { it.code.uppercase() }
    fun find(code: String?): RegionCenter? = code?.uppercase()?.let { byCode[it] }
    fun inZone(zone: String): List<RegionCenter> = centers.filter { it.zone == zone }
    fun zoneOf(code: String?): String? = find(code)?.zone
}

@Serializable
private data class RawRegionCenters(val centers: List<RegionCenter>)

object RegionCentersAssetLoader {
    const val ASSET_NAME = "region_centers.json"
    private val json = Json { ignoreUnknownKeys = true }
    fun decode(text: String): RegionCenters = RegionCenters(json.decodeFromString(RawRegionCenters.serializer(), text).centers)
    fun load(assets: AssetManager): RegionCenters =
        decode(assets.open(ASSET_NAME).bufferedReader(Charsets.UTF_8).use { it.readText() })
}

fun inlineBorderZone(zone: String?): String = when (zone) {
    "0-100" -> "0–100"
    "100-500" -> "100–500"
    "500-1000" -> "500–1000"
    ">1000" -> ">1000"
    null -> "—"
    else -> zone
}

fun regionDisplayName(code: String): String = RegionCatalog.findForFeed(code)?.name ?: code

fun formatRegionDistance(code: String, centers: RegionCenters?): String {
    val name = regionDisplayName(code)
    val c = centers?.find(code) ?: return "$name · —"
    return "$name · ${Math.round(c.distance_km)} км · зона ${inlineBorderZone(c.zone)}"
}

fun distanceSuffix(km: Double?, zone: String?): String =
    " · ${km?.let { Math.round(it).toString() } ?: "—"} км · зона ${inlineBorderZone(zone)}"
