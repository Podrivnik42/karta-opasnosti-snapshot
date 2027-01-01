package ru.assistpilot.app

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.assistpilot.app.admin.BlankBuilder
import ru.assistpilot.app.admin.BlankDocxWriter
import ru.assistpilot.app.admin.BlankFieldDef
import ru.assistpilot.app.admin.BlankTemplate
import ru.assistpilot.app.admin.BlankValue
import ru.assistpilot.app.cabinet.Applicant
import ru.assistpilot.app.cabinet.Battery
import ru.assistpilot.app.cabinet.CabinetReadiness
import ru.assistpilot.app.cabinet.DjiCatalogRoot
import ru.assistpilot.app.cabinet.Drone
import ru.assistpilot.app.cabinet.DroneConfiguration
import ru.assistpilot.app.cabinet.DroneType
import ru.assistpilot.app.cabinet.Energy
import ru.assistpilot.app.cabinet.EquipmentAutofill
import ru.assistpilot.app.cabinet.EquipmentCatalogRoot
import ru.assistpilot.app.cabinet.EquipmentRecord
import ru.assistpilot.app.cabinet.InputMasks
import ru.assistpilot.app.cabinet.MaskField
import ru.assistpilot.app.cabinet.RadioChannel
import ru.assistpilot.app.cabinet.RadioSpec
import ru.assistpilot.app.cabinet.RadioStructure
import ru.assistpilot.app.cabinet.Receiver
import ru.assistpilot.app.cabinet.VideoLink
import ru.assistpilot.app.cabinet.WingSpec
import ru.assistpilot.shared.contracts.ApplicantContract
import ru.assistpilot.shared.contracts.DroneConfigurationContract
import ru.assistpilot.shared.contracts.PilotProfileContract
import ru.assistpilot.shared.contracts.RegionContract
import java.io.File
import java.util.zip.ZipInputStream

class CabinetWaveB2Test {
    private fun file(path: String): File =
        listOf(File(path), File("app-flights/$path"), File("../app-flights/$path")).firstOrNull { it.exists() }
            ?: error("Файл не найден: $path")

    private fun sharedFile(path: String): File =
        listOf(File(path), File("../$path")).firstOrNull { it.exists() }
            ?: error("Файл не найден: $path")

    @Test
    fun inputMasksFormatAndSoftHints() {
        assertEquals("123-456-789 01", InputMasks.formatSnils("12345678901"))
        assertEquals("123-4", InputMasks.formatSnils("12-34"))
        assertEquals("свободный текст", InputMasks.formatSnils("свободный текст"))
        assertEquals("1234", InputMasks.formatPassportSeries("12345"))
        assertEquals("123456", InputMasks.formatPassportNumber("1234567"))
        assertEquals("123456789012345", InputMasks.formatOgrn("1234567890123456"))
        assertEquals("123456789012", InputMasks.formatInn("1234567890123"))
        assertEquals("01.02.2027", InputMasks.formatDate("01022027"))
        assertEquals("01.02", InputMasks.formatDate("0102"))
        assertNull(InputMasks.softHint(MaskField.SNILS, "123-456-789 01"))
        assertNotNull(InputMasks.softHint(MaskField.SNILS, "123"))
        assertNotNull(InputMasks.softHint(MaskField.SNILS, "12a"))
        assertNull(InputMasks.softHint(MaskField.DATE, "01.02.2027"))
        assertNotNull(InputMasks.softHint(MaskField.DATE, "1.2.27"))
        assertNull(InputMasks.softHint(MaskField.PASSPORT_SERIES, "1234"))
        assertNotNull(InputMasks.softHint(MaskField.PASSPORT_NUMBER, "123"))
        assertNull(InputMasks.softHint(MaskField.OGRN, "123456789012345"))
        assertNull(InputMasks.softHint(MaskField.INN, "1234567890"))
        assertNull(InputMasks.softHint(MaskField.INN, "123456789012"))
        assertNotNull(InputMasks.softHint(MaskField.INN, "123"))
        // Мягкость: даже «неправильный» ввод допустим — подсказка не является запретом.
        assertNotNull(InputMasks.softHint(MaskField.EMAIL, "без-собаки"))
        assertNull(InputMasks.softHint(MaskField.EMAIL, "user@example.com"))
    }

    private fun completeConfig(): DroneConfiguration = DroneConfiguration(
        id = "cfg-1",
        name = "Полная",
        radio = RadioSpec(
            branch = "digital",
            controlChannels = listOf(RadioChannel(protocol = "ELRS", frequencyMhz = "868", powerMw = "100")),
            receiver = Receiver(protocol = "ELRS", frequencyMhz = "868", powerMw = "100"),
            video = VideoLink(watchWhere = "helmet", videoReceiverFrequencyMhz = "5800", vtxPowerMw = "500"),
        ),
        energy = Energy(
            battery = Battery(chemistry = "LiPo", cellsS = "6", capacityMah = "1300", cRating = "20C"),
            droneMassG = "500", batteryMassG = "100", payloadMassG = "0",
        ),
        wing = WingSpec(areaDm2 = "30", airfoil = "Clark Y"),
    )

    @Test
    fun readinessMinimumAndWingRequirement() {
        val complete = completeConfig()
        assertTrue(CabinetReadiness.evaluate(complete, DroneType.QUADCOPTER).ready)
        val wingReadiness = CabinetReadiness.evaluate(complete, DroneType.WING)
        assertTrue(wingReadiness.ready)
        val noArea = complete.copy(wing = WingSpec())
        val wingMissing = CabinetReadiness.evaluate(noArea, DroneType.WING)
        assertFalse(wingMissing.ready)
        assertTrue(wingMissing.missing.any { it.contains("площадь крыла") })
        // Для квадрокоптера площадь крыла не требуется.
        assertTrue(CabinetReadiness.evaluate(noArea, DroneType.QUADCOPTER).ready)
    }

    @Test
    fun readinessEmptyConfigListsSpecificMissing() {
        val empty = DroneConfiguration(id = "empty")
        val r = CabinetReadiness.evaluate(empty, DroneType.QUADCOPTER)
        assertFalse(r.ready)
        assertTrue(r.missing.contains("пульт: протокол"))
        assertTrue(r.missing.contains("пульт: частота"))
        assertTrue(r.missing.contains("пульт: мощность"))
        assertTrue(r.missing.contains("приёмник: протокол"))
        assertTrue(r.missing.contains("видеоприёмник: частота"))
        assertTrue(r.missing.contains("VTX: мощность"))
        assertTrue(r.missing.contains("АКБ: S"))
        assertTrue(r.missing.contains("масса дрона, г"))
        assertTrue(r.missing.contains("масса АКБ, г"))
        assertFalse(r.missing.contains("масса полезной нагрузки, г")) // нагрузка может быть 0
    }

    @Test
    fun radioStructureMarksCustomProtocolWithoutBlocking() {
        assertEquals("ELRS", RadioStructure.protocolLabel("ELRS"))
        assertEquals("elrs", RadioStructure.protocolLabel("elrs"))
        assertEquals("Свой протокол", RadioStructure.protocolLabel("МойСамодельныйПротокол"))
        assertEquals("", RadioStructure.protocolLabel(""))
        assertTrue(RadioStructure.isKnownProtocol("DJI O3"))
        assertFalse(RadioStructure.isKnownProtocol("Неизвестный"))
        assertEquals("АНАЛОГ", RadioStructure.branchLabel("analog"))
        assertEquals("ЦИФРА", RadioStructure.branchLabel("digital"))
        assertEquals("ШЛЕМ", RadioStructure.watchLabel("helmet"))
        assertEquals("МОНИТОР", RadioStructure.watchLabel("monitor"))
    }

    private val blankTemplate = BlankTemplate(
        id = "test",
        title = "Тестовый бланк",
        subtitle = "подзаголовок",
        implemented = true,
        fields = listOf(
            BlankFieldDef("applicant.fullName", "ФИО заявителя"),
            BlankFieldDef("drone.serial", "Серийный номер БВС"),
            BlankFieldDef("drone.maxTakeoffMassG", "Максимальная взлётная масса, г"),
            BlankFieldDef("drone.photo", "Фото БВС"),
        ),
    )

    @Test
    fun blankBuilderNeverBlocksAndMarksMissingWithDash() {
        val emptyContent = BlankBuilder.build(blankTemplate, Applicant(), null, null, photoExists = false)
        assertEquals(4, emptyContent.rows.size)
        assertTrue(emptyContent.rows.all { it.value == BlankBuilder.DASH })
        assertEquals(4, emptyContent.missing.size)
        assertNotNull(BlankBuilder.missingHint(emptyContent.missing))
        assertTrue(BlankBuilder.missingHint(emptyContent.missing)!!.contains("Не заполнено из кабинета"))

        val applicant = Applicant(fullName = "Иванов Иван Иванович")
        val drone = Drone(
            id = "d1", name = "Тест", type = DroneType.QUADCOPTER, serial = "SN-123",
            motorCount = "4", motorType = "Бесколлекторные",
        )
        val config = DroneConfiguration(
            id = "c1",
            energy = Energy(droneMassG = "500", batteryMassG = "100", payloadMassG = "200"),
        )
        val content = BlankBuilder.build(blankTemplate, applicant, drone, config, photoExists = true)
        assertEquals("Иванов Иван Иванович", content.rows[0].value)
        assertEquals("SN-123", content.rows[1].value)
        assertEquals("800", content.rows[2].value)
        assertEquals("800", content.totalMassG)
        assertTrue(content.missing.isEmpty())
        assertNull(BlankBuilder.missingHint(content.missing))
    }

    @Test
    fun blankDocxContainsSubstitutionDashAndPhoto() {
        val rows = listOf(
            BlankValue("ФИО заявителя", "Иванов Иван Иванович"),
            BlankValue("СНИЛС", BlankBuilder.DASH),
            BlankValue("Примечание", "A&B <тест>"),
        )
        val bytes = BlankDocxWriter.buildBytes(
            title = "Постановка на учёт БВС · физлицо",
            subtitle = "Тестовый бланк",
            rows = rows,
            note = "Справка В3+",
            photoJpeg = byteArrayOf(1, 2, 3, 4),
        )
        val entries = mutableMapOf<String, ByteArray>()
        ZipInputStream(bytes.inputStream()).use { zis ->
            var e = zis.nextEntry
            while (e != null) {
                entries[e.name] = zis.readBytes()
                e = zis.nextEntry
            }
        }
        assertTrue(entries.containsKey("[Content_Types].xml"))
        assertTrue(entries.containsKey("_rels/.rels"))
        assertTrue(entries.containsKey("word/document.xml"))
        assertTrue(entries.containsKey("word/_rels/document.xml.rels"))
        assertTrue(entries.containsKey("word/media/photo.jpg"))
        val xml = String(entries["word/document.xml"]!!, Charsets.UTF_8)
        assertTrue(xml.contains("Иванов Иван Иванович"))
        assertTrue(xml.contains(BlankBuilder.DASH))
        assertTrue(xml.contains("A&amp;B &lt;тест&gt;"))
        assertTrue(xml.contains("r:embed=\"rId1\""))
        val rels = String(entries["word/_rels/document.xml.rels"]!!, Charsets.UTF_8)
        assertTrue(rels.contains("media/photo.jpg"))

        val noPhoto = BlankDocxWriter.buildBytes("T", "S", rows)
        var hasMedia = false
        ZipInputStream(noPhoto.inputStream()).use { zis ->
            var e = zis.nextEntry
            while (e != null) { if (e.name == "word/media/photo.jpg") hasMedia = true; e = zis.nextEntry }
        }
        assertFalse(hasMedia)
    }

    @Test
    fun djiCatalogAssetHasSnapshotModels() {
        val text = file("src/main/assets/dji_catalog_v1.json").readText(Charsets.UTF_8)
        val root = Json { ignoreUnknownKeys = true; isLenient = true }.decodeFromString<DjiCatalogRoot>(text)
        assertEquals(35, root.models.size)
        assertEquals(30, root.models.count { it.queue == 1 })
        assertEquals(5, root.models.count { it.queue == 2 })
        assertTrue(root.meta.note.contains("Первая очередь"))
        assertTrue(root.models.any { it.model.contains("Mini") })
        assertTrue(root.models.any { it.model.contains("Mavic") })
        assertTrue(root.models.any { it.model.contains("Air") })
        assertTrue(root.models.any { it.model.contains("Avata") })
        assertTrue(root.models.any { it.model.contains("Matrice") })
        assertTrue(root.models.any { it.model.contains("Phantom") })
        assertEquals(35, root.models.map { it.id }.toSet().size)
        assertTrue(root.models.all { it.stockControllerId.isNotBlank() })
        assertTrue(root.models.all { it.rangeFccKm.contains("уточнить", ignoreCase = true) && it.unconfirmed.contains("уточнить", ignoreCase = true) })
    }

    @Test
    fun bridgeContractsSerializeAndSchemasExist() {
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        val pilot = PilotProfileContract(applicant = ApplicantContract(fullName = "Иванов"))
        val pilotText = json.encodeToString(pilot)
        assertTrue(pilotText.contains("contractVersion"))
        assertTrue(json.decodeFromString<PilotProfileContract>(pilotText).applicant.fullName == "Иванов")

        val config = DroneConfigurationContract()
        assertEquals(1, json.decodeFromString<DroneConfigurationContract>(json.encodeToString(config)).contractVersion)
        val region = RegionContract(code = "RU-NVS", name = "Новосибирская область", lat = 55.0288, lon = 82.9227, south = 53.3, west = 75.0, north = 57.2, east = 85.0)
        assertEquals("RU-NVS", json.decodeFromString<RegionContract>(json.encodeToString(region)).code)

        assertTrue(sharedFile("shared/src/main/resources/schemas/pilot_profile.schema.json").exists())
        assertTrue(sharedFile("shared/src/main/resources/schemas/drone_configuration.schema.json").exists())
        assertTrue(sharedFile("shared/src/main/resources/schemas/region.schema.json").exists())
        assertTrue(sharedFile("shared/src/main/resources/schemas/pilot_profile.schema.json").readText().contains("PilotProfileContract v1"))
    }
}
