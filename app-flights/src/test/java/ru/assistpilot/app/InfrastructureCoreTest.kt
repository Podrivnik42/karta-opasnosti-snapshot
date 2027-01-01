package ru.assistpilot.app

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import ru.assistpilot.app.config.CalibrationConfig
import ru.assistpilot.app.geo.LatLon
import ru.assistpilot.app.geo.GeoBounds
import ru.assistpilot.app.geo.Sk42Converter
import ru.assistpilot.app.layers.ImportedLayer
import ru.assistpilot.app.layers.LayerType
import ru.assistpilot.app.layers.orderedLayers
import ru.assistpilot.app.logging.AppLog
import ru.assistpilot.app.offline.OfflinePolicy
import ru.assistpilot.app.offline.OfflineStatus
import ru.assistpilot.app.security.PinPolicy
import ru.assistpilot.app.security.PinState
import java.io.File

/** JVM-тесты инфраструктуры волны В1 (не математика калькуляции — она в В3а/В3б). */
class InfrastructureCoreTest {
    private fun file(path: String): File =
        listOf(File(path), File("app-flights/$path"), File("../app-flights/$path")).firstOrNull { it.exists() }
            ?: error("Файл не найден: $path (cwd=${File(".").absolutePath})")

    private fun calibration(): CalibrationConfig =
        CalibrationConfig.parse(file("src/main/assets/calibration_config_v01_2027-01-01.json").readText(Charsets.UTF_8))

    @Test
    fun calibrationConfigLoadsFromAssetAndKeepsThresholdsAsData() {
        val cfg = calibration()
        assertEquals(1, cfg.version)
        assertEquals("2027-01-01", cfg.date)
        assertEquals(30.0, cfg.offlineArea.maxRadiusKm, 0.0)
        assertEquals(5, cfg.offlineArea.zoomMin)
        assertEquals(16, cfg.offlineArea.zoomMax)
        assertEquals("wifi_only", cfg.offlineArea.downloadNetwork)
        assertTrue(cfg.offlineArea.wifiOnly)
        assertEquals(5, cfg.archiveMaxCalculations)
        assertEquals(1.3, cfg.fontScaleAcceptance, 0.0001)
        assertTrue(cfg.radiusPresetsKm.contains(30.0))
        // Пороги маржи читаются из конфига, а не из кода.
        val margin = cfg.raw["margin_thresholds_db"]!!.jsonObject
        assertEquals(10.0, margin["sector_green_min"]!!.jsonPrimitive.content.toDouble(), 0.0)
        assertEquals(0.0, margin["sector_yellow_min"]!!.jsonPrimitive.content.toDouble(), 0.0)
    }

    @Test
    fun calibrationConfigRejectsMissingSections() {
        try {
            CalibrationConfig.parse("{}")
            fail("ожидалась ошибка отсутствия секции")
        } catch (e: IllegalStateException) {
            assertTrue(e.message.orEmpty().contains("offline_area"))
        }
    }

    @Test
    fun wgs84FormattedWithSixDecimals() {
        assertEquals("55.755800, 37.617300", LatLon(55.7558, 37.6173).formatWgs84())
        assertEquals("55.008400, 82.934600", LatLon(55.0084, 82.9346).formatWgs84())
    }

    @Test
    fun latLonRejectsOutOfRange() {
        try {
            LatLon(91.0, 37.0)
            fail("широта 91 должна быть отклонена")
        } catch (_: IllegalArgumentException) {
        }
        try {
            LatLon(55.0, 181.0)
            fail("долгота 181 должна быть отклонена")
        } catch (_: IllegalArgumentException) {
        }
    }

    @Test
    fun sk42ZonesAndGaussKrugerReferencePoints() {
        assertEquals(7, Sk42Converter.zoneForLon(37.6173))
        assertEquals(14, Sk42Converter.zoneForLon(82.9346))
        assertEquals(16, Sk42Converter.zoneForLon(92.8712))
        assertEquals(39.0, Sk42Converter.centralMeridianDeg(7), 0.0)
        assertEquals(81.0, Sk42Converter.centralMeridianDeg(14), 0.0)

        // Эталоны получены независимой реализацией ГОСТ 51794-2001 + Гаусс-Крюгер (Красовский).
        val moscow = Sk42Converter.toSk42(LatLon(55.7558, 37.6173))
        assertEquals(7, moscow.zone)
        assertEquals(6_182_333.0, moscow.xMeters, 3.0)
        assertEquals(7_413_314.2, moscow.yMeters, 3.0)

        val novosibirsk = Sk42Converter.toSk42(LatLon(55.0084, 82.9346))
        assertEquals(14, novosibirsk.zone)
        assertEquals(6_099_917.0, novosibirsk.xMeters, 3.0)
        assertEquals(14_623_814.2, novosibirsk.yMeters, 3.0)

        val saratov = Sk42Converter.toSk42(LatLon(51.5336, 46.0343))
        assertEquals(8, saratov.zone)
        assertEquals(5_712_040.8, saratov.xMeters, 3.0)
        assertEquals(8_571_885.4, saratov.yMeters, 3.0)

        assertTrue(Sk42Converter.formatSk42(LatLon(55.7558, 37.6173)).contains("зона 7"))
    }

    @Test
    fun offlinePolicyUsesCalibrationLimits() {
        val policy = calibration().offlineArea
        val center = LatLon(55.7558, 37.6173)
        assertTrue(OfflinePolicy.validateArea(center, 30.0, 5, 16, policy).isEmpty())
        assertTrue(OfflinePolicy.validateArea(center, 0.5, 5, 16, policy).isEmpty())
        assertFalse(OfflinePolicy.validateArea(center, 30.5, 5, 16, policy).isEmpty())
        assertFalse(OfflinePolicy.validateArea(center, 10.0, 4, 16, policy).isEmpty())
        assertFalse(OfflinePolicy.validateArea(center, 10.0, 5, 17, policy).isEmpty())
        assertFalse(OfflinePolicy.validateArea(center, 10.0, 10, 5, policy).isEmpty())
        assertFalse(OfflinePolicy.validateArea(center, 0.0, 5, 16, policy).isEmpty())
    }

    @Test
    fun offlineEstimateAndWifiOnlyPolicy() {
        val policy = calibration().offlineArea
        val mb = 1024.0 * 1024.0
        val estimate30 = OfflinePolicy.estimateTotalBytes(55.7558, 30.0, policy)
        val estimate10 = OfflinePolicy.estimateTotalBytes(55.7558, 10.0, policy)
        val estimate1 = OfflinePolicy.estimateTotalBytes(55.7558, 1.0, policy)
        // Ориентир ТЗ: участок 30 км ≈ 100–200 МБ (вектор + DEM).
        assertTrue("оценка 30 км = ${estimate30 / mb} МБ", estimate30 / mb in 100.0..250.0)
        assertTrue(estimate30 > estimate10)
        assertTrue(estimate10 > estimate1)
        assertTrue(estimate1 > 0)
        assertTrue(OfflinePolicy.estimateDemBytes(55.7558, 30.0) > 0)
        assertTrue(OfflinePolicy.demTileCount(55.7558, 30.0) > 0)
        // DEM в комплекте первой загрузки: политика всегда включает DEM.
        val rec = ru.assistpilot.app.offline.OfflineRegionRecord(
            id = "x", name = "test", centerLat = 55.7558, centerLon = 37.6173,
            radiusKm = 30.0, minZoom = 5, maxZoom = 16,
        )
        assertTrue(rec.demIncluded)
        assertTrue(rec.styleUrl.contains("openfreemap"))

        assertTrue(OfflinePolicy.canDownload(policy, "wifi"))
        assertFalse(OfflinePolicy.canDownload(policy, "cellular"))
        assertFalse(OfflinePolicy.canDownload(policy, "ethernet"))
        assertFalse(OfflinePolicy.canDownload(policy, "none"))
        val anyPolicy = policy.copy(downloadNetwork = "any")
        assertTrue(OfflinePolicy.canDownload(anyPolicy, "cellular"))

        assertEquals("1 КБ", OfflinePolicy.formatBytes(1024))
        assertEquals("1.0 МБ", OfflinePolicy.formatBytes(1024 * 1024))
        assertEquals("1.00 ГБ", OfflinePolicy.formatBytes(1024L * 1024L * 1024L))
    }

    @Test
    fun offlineStatusLabels() {
        assertEquals("ЗАГРУЖЕНО", OfflineStatus.label(OfflineStatus.READY))
        assertEquals("ОШИБКА", OfflineStatus.label(OfflineStatus.ERROR))
        assertEquals("ОЖИДАЕТ WI-FI", OfflineStatus.label(OfflineStatus.WAITING_WIFI))
    }

    @Test
    fun pinPolicyDefaultOffAndHashVerification() {
        val defaultState = PinState.DEFAULT
        assertFalse(defaultState.enabled)
        assertFalse(PinPolicy.verifyPin("1234", defaultState))

        assertTrue(PinPolicy.isValid("1234"))
        assertTrue(PinPolicy.isValid("123456"))
        assertFalse(PinPolicy.isValid("123"))
        assertFalse(PinPolicy.isValid("1234567"))
        assertFalse(PinPolicy.isValid("12a4"))
        assertFalse(PinPolicy.isValid(""))

        val state = PinPolicy.createState("2468")
        assertTrue(state.enabled)
        assertTrue(PinPolicy.verifyPin("2468", state))
        assertFalse(PinPolicy.verifyPin("2469", state))
        assertFalse(PinPolicy.verifyPin("24680", state))
        val state2 = PinPolicy.createState("2468")
        assertTrue(state.saltHex != state2.saltHex)
        assertEquals(32, state.saltHex.length)
        assertEquals(64, state.hashHex.length)
    }

    @Test
    fun loggerFormatContainsLevelTagMessageAndError() {
        val line = AppLog.formatLine(0L, "INFO", "APP", "hello", null)
        assertTrue(line.contains("INFO [APP] hello"))
        assertTrue(line.contains("1970-01-01"))
        val errLine = AppLog.formatLine(0L, "ERROR", "GPS", "boom", IllegalStateException("bad"))
        assertTrue(errLine.contains("ERROR [GPS] boom"))
        assertTrue(errLine.contains("IllegalStateException: bad"))
    }

    @Test
    fun regionCatalogAssetHasSingleBindingList() {
        val text = file("src/main/assets/regions_flights.json").readText(Charsets.UTF_8)
        val arr = Json.parseToJsonElement(text).jsonArray
        assertEquals(89, arr.size)
        val first = arr[0].jsonObject
        assertTrue(first["code"]!!.jsonPrimitive.content.isNotBlank())
        assertTrue(first["name"]!!.jsonPrimitive.content.isNotBlank())
        assertTrue(first["lat"]!!.jsonPrimitive.content.toDouble() in -90.0..90.0)
        assertTrue(first["lon"]!!.jsonPrimitive.content.toDouble() in -180.0..180.0)
        assertTrue(arr.any { it.jsonObject["name"]!!.jsonPrimitive.content.contains("Новосибирск") })
        // Уникальность кодов регионов.
        val codes = arr.map { it.jsonObject["code"]!!.jsonPrimitive.content }
        assertEquals(codes.size, codes.toSet().size)
    }

    @Test
    fun regionDemEstimateForNovosibirskRegionMatchesOwnerOrientation() {
        val text = file("src/main/assets/regions_flights.json").readText(Charsets.UTF_8)
        val arr = Json.parseToJsonElement(text).jsonArray.map { it.jsonObject }
        // Все регионы имеют границы (bbox) для DEM-снапшота.
        for (o in arr) {
            assertNotNull(o["south"]?.jsonPrimitive?.content)
            assertNotNull(o["west"]?.jsonPrimitive?.content)
            assertNotNull(o["north"]?.jsonPrimitive?.content)
            assertNotNull(o["east"]?.jsonPrimitive?.content)
        }
        val nso = arr.first { it["name"]!!.jsonPrimitive.content.contains("Новосибирская область") }
        val bounds = GeoBounds(
            south = nso["south"]!!.jsonPrimitive.content.toDouble(),
            west = nso["west"]!!.jsonPrimitive.content.toDouble(),
            north = nso["north"]!!.jsonPrimitive.content.toDouble(),
            east = nso["east"]!!.jsonPrimitive.content.toDouble(),
        )
        val tiles = OfflinePolicy.tileCountForBounds(bounds, OfflinePolicy.REGION_DEM_ZOOM)
        assertEquals(2320, tiles)
        val mb = OfflinePolicy.estimateRegionDemBytes(bounds) / (1024.0 * 1024.0)
        // Ориентир владельца: НСО целиком ≈ 60–80 МБ.
        assertTrue("оценка DEM НСО = $mb МБ", mb in 60.0..80.0)
    }

    @Test
    fun testVectorsFixtureIsPresentAndConsistent() {
        val text = file("src/test/resources/fixtures/test_vectors_v01_2027-01-01.json").readText(Charsets.UTF_8)
        val root = Json.parseToJsonElement(text).jsonObject
        val meta = root["meta"]!!.jsonObject
        assertEquals("Ассистент пилота (app-flights)", meta["project"]!!.jsonPrimitive.content)
        assertEquals(1, meta["version"]!!.jsonPrimitive.int)
        val vectors = root["vectors"]!!.jsonArray
        assertEquals(25, vectors.size)
        val ids = vectors.map { it.jsonObject["id"]!!.jsonPrimitive.content }
        assertEquals(ids.size, ids.toSet().size)
        val modules = vectors.map { it.jsonObject["module"]!!.jsonPrimitive.content }.toSet()
        assertTrue(modules.containsAll(listOf("radio_horizon", "friis", "fresnel", "wind_profile", "wca_gs", "energy", "reverse_energy", "twr", "eta", "air_density", "wing_loading", "corridor", "mass", "lipo_sag")))
        // Фикстуры В3а подключены, но математика калькуляции в В1 не реализуется.
        assertNotNull(vectors.first().jsonObject["expected"])
    }

    @Test
    fun layersAreOrderedBaseHeightsZones() {
        fun layer(id: String, type: String, addedAt: Long) = ImportedLayer(
            id = id, name = id, type = type, format = "geojson", path = "/tmp/$id",
            sizeBytes = 1, addedAt = addedAt,
        )
        val ordered = orderedLayers(
            listOf(
                layer("z", LayerType.ZONES, 1),
                layer("h", LayerType.HEIGHTS, 2),
                layer("b", LayerType.BASE, 3),
            ),
        )
        assertEquals(listOf(LayerType.BASE, LayerType.HEIGHTS, LayerType.ZONES), ordered.map { it.type })
    }
}
