package ru.assistpilot.app

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.assistpilot.app.cabinet.Battery
import ru.assistpilot.app.cabinet.CabinetData
import ru.assistpilot.app.cabinet.CabinetReadiness
import ru.assistpilot.app.cabinet.DroneConfiguration
import ru.assistpilot.app.cabinet.DroneType
import ru.assistpilot.app.cabinet.Energy
import ru.assistpilot.app.cabinet.EquipmentAutofill
import ru.assistpilot.app.cabinet.EquipmentCatalogRoot
import ru.assistpilot.app.cabinet.EquipmentRecord
import ru.assistpilot.app.cabinet.ModuleMode
import ru.assistpilot.app.cabinet.RadioChannel
import ru.assistpilot.app.cabinet.RadioSpec
import ru.assistpilot.app.cabinet.Receiver
import ru.assistpilot.app.cabinet.VideoLink
import java.io.File

class EquipmentWaveB2Test {
    private fun file(path: String): File =
        listOf(File(path), File("app-flights/$path"), File("../app-flights/$path")).firstOrNull { it.exists() }
            ?: error("Файл не найден: $path")

    private fun catalog(): EquipmentCatalogRoot {
        val text = file("src/main/assets/equipment_catalog_v1.json").readText(Charsets.UTF_8)
        return Json { ignoreUnknownKeys = true; isLenient = true }.decodeFromString<EquipmentCatalogRoot>(text)
    }

    private fun djiCatalog(): ru.assistpilot.app.cabinet.DjiCatalogRoot {
        val text = file("src/main/assets/dji_catalog_v1.json").readText(Charsets.UTF_8)
        return Json { ignoreUnknownKeys = true; isLenient = true }.decodeFromString<ru.assistpilot.app.cabinet.DjiCatalogRoot>(text)
    }

    @Test
    fun radiomasterCatalogFirstQueueArchiveSurfaceAndModules() {
        val root = catalog()
        val rm = root.transmitters.filter { it.brand == "RadioMaster" && it.queue == 1 && !it.surface }
        assertEquals(17, rm.size)
        val byId = rm.associateBy { it.id }
        val required = listOf(
            "rm-gx12", "rm-gx12-crush", "rm-tx16s-mk3", "rm-tx16s-mk3-max", "rm-tx15", "rm-tx15-max",
            "rm-gx15", "rm-gx15-max", "rm-gx10", "rm-gx10-max", "rm-pocket", "rm-pocket-crush",
            "rm-boxer", "rm-tx12-mk2", "rm-zorro", "rm-t8l", "rm-ax12",
        )
        for (id in required) assertNotNull("нет $id", byId[id])
        // GX12: Gemini-XROSSBAND, 2,4+900 одновременно, Dual 1000 мВт
        val gx12 = byId["rm-gx12"]!!
        assertEquals(ModuleMode.SIMULTANEOUS, gx12.moduleMode)
        assertEquals(listOf("2.4 ГГц", "900 МГц"), gx12.bandList)
        assertEquals("1000", gx12.maxPowerFccMw)
        assertTrue(gx12.notes.contains("Gemini-XROSSBAND"))
        assertTrue(gx12.notes.contains("ДВЕ строки"))
        assertEquals(ModuleMode.SIMULTANEOUS, byId["rm-tx16s-mk3"]!!.moduleMode)
        assertTrue(byId["rm-tx16s-mk3"]!!.bandList.contains("915 МГц"))
        assertTrue(byId["rm-tx16s-mk3"]!!.displaySticks.contains("800×480"))
        assertEquals(ModuleMode.SIMULTANEOUS, byId["rm-tx15"]!!.moduleMode)
        // GX15 — только 2,4 ГГц, НЕ двухдиапазонный
        assertEquals(ModuleMode.SINGLE, byId["rm-gx15"]!!.moduleMode)
        assertEquals(listOf("2.4 ГГц"), byId["rm-gx15"]!!.bandList)
        assertTrue(byId["rm-gx15"]!!.notes.contains("ТОЛЬКО"))
        // GX10 — переключаемый, НЕ одновременно
        val gx10 = byId["rm-gx10"]!!
        assertEquals(ModuleMode.SWITCHABLE, gx10.moduleMode)
        assertEquals(listOf("2.4 ГГц", "900 МГц"), gx10.bandList)
        assertTrue(gx10.notes.contains("НЕ одновременно"))
        assertTrue(gx10.massWithoutBatteryG.contains("456"))
        assertTrue(byId["rm-gx10-max"]!!.massWithoutBatteryG.contains("485"))
        // Pocket / Crush
        val pocket = byId["rm-pocket"]!!
        assertEquals("250", pocket.maxPowerFccMw)
        assertEquals("100", pocket.maxPowerEuLbtMw)
        assertTrue(pocket.notes.contains("CC2500 100"))
        assertTrue(pocket.notes.contains("2×18650"))
        assertTrue(pocket.notes.contains("USB-C QC3"))
        // Boxer: 30 дБм FCC / 20 дБм EU LBT, 4-in-1 до 20 дБм, вентилятор, 6200 мАч
        val boxer = byId["rm-boxer"]!!
        assertTrue(boxer.model.contains("Boxer Crush"))
        assertTrue(boxer.maxPowerFccMw.contains("30 дБм"))
        assertTrue(boxer.maxPowerEuLbtMw.contains("20 дБм"))
        assertTrue(boxer.notes.contains("4-in-1"))
        assertTrue(boxer.notes.contains("вентилятор"))
        assertTrue(boxer.notes.contains("6200"))
        // TX12 MK II, Zorro, T8L, AX12
        assertEquals("363", byId["rm-tx12-mk2"]!!.massWithoutBatteryG)
        assertTrue(byId["rm-zorro"]!!.maxPowerFccMw.contains("250"))
        assertTrue(byId["rm-t8l"]!!.maxPowerFccMw.contains("уточнить"))
        assertTrue(byId["rm-ax12"]!!.notes.contains("уточнить"))
        // Архив (снят с продажи)
        val archive = root.transmitters.filter { it.brand == "RadioMaster" && it.queue == 2 }
        assertEquals(3, archive.size)
        assertTrue(archive.all { it.notes.contains("снят с продажи") })
        // Surface — не для БВС
        assertEquals(2, root.surfaceControllers.size)
        assertTrue(root.surfaceControllers.all { it.surface && it.notes.contains("surface — не для БВС") })
        assertEquals(setOf("MT12 (surface)", "MT8 (surface)"), root.surfaceControllers.map { it.model }.toSet())
        // Внешние модули: TBS Crossfire + RadioMaster
        val ext = root.externalModules.associateBy { it.id }
        assertEquals(8, ext.size)
        assertTrue(ext.keys.containsAll(listOf("tbs-crossfire-tx", "tbs-crossfire-micro-tx-v2", "tbs-crossfire-nano-tx", "rm-bandit-micro", "rm-bandit-nano", "rm-nomad-dual-gemini", "rm-ranger-micro", "rm-ranger-pro")))
        val cfTx = ext["tbs-crossfire-tx"]!!
        assertTrue(cfTx.frequencies.contains("868/915"))
        assertTrue(cfTx.maxPowerFccMw.contains("2000"))
        assertTrue(cfTx.notes.contains("10–2000"))
        assertTrue(cfTx.notes.contains("OLED"))
        assertTrue(cfTx.notes.contains("Lite"))
        val cfMicro = ext["tbs-crossfire-micro-tx-v2"]!!
        assertTrue(cfMicro.maxPowerFccMw.contains("250"))
        assertTrue(cfMicro.connectorType.contains("JR"))
        assertTrue(cfMicro.notes.contains("25–250"))
        assertTrue(cfMicro.notes.contains("150 Гц"))
        assertTrue(ext["tbs-crossfire-nano-tx"]!!.connectorType.contains("Nano"))
        assertEquals(ModuleMode.SIMULTANEOUS, ext["rm-nomad-dual-gemini"]!!.moduleMode)
        assertEquals(listOf("2.4 ГГц", "900 МГц"), ext["rm-nomad-dual-gemini"]!!.bandList)
        // Приёмники: 25 RadioMaster + 2 TBS Crossfire
        assertEquals(27, root.receivers.size)
        val rxModels = root.receivers.map { it.model }
        for (m in listOf("RP1 (v2)", "RP2 (v2)", "RP3", "RP3 V2", "RP3-H", "RP4TD", "RP4TD-M", "R81", "R84 V2", "R85C", "R86 V2", "R86C V2", "R88 V2", "BR1", "BR3", "ER3C-i", "ER4", "ER5A V2", "ER5C", "ER8-G", "XR1", "XR2", "XR3 Diversity", "XR4 Gemini", "DBR4 Xross")) {
            assertTrue("нет приёмника $m", rxModels.contains(m))
        }
        val xr4 = root.receivers.first { it.model == "XR4 Gemini" }
        val dbr4 = root.receivers.first { it.model == "DBR4 Xross" }
        assertEquals(ModuleMode.SIMULTANEOUS, xr4.moduleMode)
        assertEquals(ModuleMode.SIMULTANEOUS, dbr4.moduleMode)
        assertEquals(listOf("2.4 ГГц", "915 МГц"), xr4.bandList)
        assertEquals(listOf("2.4 ГГц", "915 МГц"), dbr4.bandList)
        val xr3 = root.receivers.first { it.model == "XR3 Diversity" }
        assertEquals("уточнить", xr3.moduleMode)
        assertTrue(rxModels.any { it.contains("Crossfire Diversity Nano Rx") })
        assertTrue(rxModels.any { it.contains("Crossfire Nano Rx") })
        assertEquals(2, root.videoReceivers.size)
        assertTrue(root.meta.note.contains("уточнить"))
    }

    @Test
    fun pathAutofillModesAndReceiverCompatibility() {
        val root = catalog()
        val equipment = root.transmitters + root.receivers + root.videoReceivers + root.externalModules + root.surfaceControllers
        val gx12 = root.transmitters.first { it.id == "rm-gx12" }

        // GX12 без выбранного приёмника: A и B — два пути-альтернативы; путь A+B НЕ появляется без двухдиапазонного приёмника.
        val r0 = EquipmentAutofill.applyTransmitterToRadio(RadioSpec(), gx12, equipment)
        assertEquals(2, r0.controlChannels.size)
        assertEquals(1, r0.controlChannels.count { it.active })
        assertTrue(r0.controlChannels.none { it.simultaneous })
        assertEquals(listOf("2400", "900"), r0.controlChannels.map { it.frequencyMhz })
        assertEquals(gx12.id, r0.transmitterEquipmentId)
        // Смена пульта поверх штатной DJI-конфигурации: старый путь DJI RC-N1 не сохраняется,
        // а несвязанный приёмник перезаполняется полями нового линка.
        val oldRadio = RadioSpec(
            transmitterEquipmentId = "dji-rc-n1",
            controlChannels = listOf(RadioChannel(equipmentId = "dji-rc-n1", protocol = "DJI O3", frequencyMhz = "2400", powerMw = "уточнить", active = true)),
            receiver = Receiver(protocol = "DJI O3", frequencyMhz = "2400", powerMw = "уточнить"),
        )
        val replaced = EquipmentAutofill.applyTransmitterToRadio(oldRadio, gx12, equipment)
        assertEquals(2, replaced.controlChannels.size)
        assertTrue(replaced.controlChannels.none { it.equipmentId == "dji-rc-n1" })
        assertEquals("ELRS (Gemini-X / XROSSBAND)", replaced.receiver.protocol)
        assertEquals("2400", replaced.receiver.frequencyMhz)
        assertEquals("1000", replaced.receiver.powerMw)

        // GX12 + двухдиапазонный приёмник XR4 Gemini: пути A, B, A+B (оба диапазона сразу).
        val radioDual = RadioSpec(receiver = Receiver(equipmentId = "rm-xr4-gemini"))
        val rDual = EquipmentAutofill.applyTransmitterToRadio(radioDual, gx12, equipment)
        assertEquals(3, rDual.controlChannels.size)
        assertEquals(1, rDual.controlChannels.count { it.active })
        val both = rDual.controlChannels.first { it.simultaneous }
        assertEquals("2400+900", both.frequencyMhz)
        assertEquals("1000", both.powerMw)
        assertTrue(both.pathLabel.contains("ОБА ДИАПАЗОНА"))
        assertTrue(both.pathLabel.contains("500+500"))

        // GX12 + однодиапазонный приёмник RP1 (2,4 ГГц): только путь на частоте приёмника + мягкая подсказка.
        val radioSingle = RadioSpec(receiver = Receiver(equipmentId = "rm-rp1-v2"))
        val rSingle = EquipmentAutofill.applyTransmitterToRadio(radioSingle, gx12, equipment)
        assertEquals(1, rSingle.controlChannels.size)
        assertEquals("2400", rSingle.controlChannels[0].frequencyMhz)
        assertFalse(rSingle.controlChannels[0].simultaneous)
        val hintSingle = EquipmentAutofill.compatibilityHint(rSingle, equipment)
        assertNotNull(hintSingle)
        assertTrue(hintSingle!!.contains("Приёмник однодиапазонный (2,4 ГГц) · пульт двухдиапазонный — связь только на частоте приёмника"))

        // XR3 Diversity — режим «уточнить»: мягкая подсказка, не блокировка.
        val rXr3 = EquipmentAutofill.applyTransmitterToRadio(RadioSpec(receiver = Receiver(equipmentId = "rm-xr3-diversity")), gx12, equipment)
        val hintXr3 = EquipmentAutofill.compatibilityHint(rXr3, equipment)
        assertNotNull(hintXr3)
        assertTrue(hintXr3!!.contains("уточнить"))

        // GX10 переключаемый: ОДНА строка-путь с выбором диапазона; с однодиапазонным приёмником — частота приёмника.
        val gx10 = root.transmitters.first { it.id == "rm-gx10" }
        val gx10Blank = EquipmentAutofill.applyTransmitterToRadio(RadioSpec(), gx10, equipment)
        assertEquals(1, gx10Blank.controlChannels.size)
        assertTrue(gx10Blank.controlChannels[0].pathLabel.contains("ПЕРЕКЛЮЧАЕМЫЙ"))
        assertTrue(gx10Blank.controlChannels[0].frequencyMhz.contains("2400 / 900"))
        val gx10Single = EquipmentAutofill.applyTransmitterToRadio(RadioSpec(receiver = Receiver(equipmentId = "rm-rp1-v2")), gx10, equipment)
        assertEquals(1, gx10Single.controlChannels.size)
        assertEquals("2400", gx10Single.controlChannels[0].frequencyMhz)
        assertTrue(gx10Single.controlChannels[0].pathLabel.contains("по приёмнику"))
        assertTrue(EquipmentAutofill.compatibilityHint(gx10Single, equipment)!!.contains("Приёмник однодиапазонный"))

        // GX15 — только 2,4 ГГц: один путь
        val gx15 = root.transmitters.first { it.id == "rm-gx15" }
        val gx15Radio = EquipmentAutofill.applyTransmitterToRadio(RadioSpec(), gx15, equipment)
        assertEquals(1, gx15Radio.controlChannels.size)
        assertEquals("2400", gx15Radio.controlChannels[0].frequencyMhz)

        // Личная связка GX12 + внешний модуль TBS Crossfire TX (без выбранного приёмника):
        // 2 встроенных пути (A, B; A+B без приёмника не появляется) + 1 путь внешнего модуля = 3 альтернативы.
        val bundle = gx12.copy(id = "my-gx12-crossfire", model = "GX12 + Crossfire (личная связка)", installedModuleId = "tbs-crossfire-tx", builtIn = false)
        val equipmentPlus = equipment + bundle
        val rBundle = EquipmentAutofill.applyTransmitterToRadio(RadioSpec(), bundle, equipmentPlus)
        assertEquals(3, rBundle.controlChannels.size)
        assertEquals(1, rBundle.controlChannels.count { it.active })
        val modulePath = rBundle.controlChannels.first { it.equipmentId == "tbs-crossfire-tx" }
        assertEquals("Crossfire (CRSF)", modulePath.protocol)
        assertEquals("868", modulePath.frequencyMhz)
        assertEquals("", modulePath.powerMw) // фактическая мощность выбирается пилотом, не максимум из каталога
        assertTrue(modulePath.pathLabel.contains("ВНЕШНИЙ МОДУЛЬ"))
        assertEquals(2, rBundle.controlChannels.count { it.equipmentId == bundle.id })
        // Приёмник автозаполнен полями внешнего модуля, но НЕ выбран как запись реестра
        assertEquals("Crossfire (CRSF)", rBundle.receiver.protocol)
        assertEquals("868", rBundle.receiver.frequencyMhz)
        assertEquals("", rBundle.receiver.equipmentId)

        // Выбор однодиапазонного приёмника Crossfire (868): пути встроенного ELRS недоступны, остаётся путь внешнего модуля.
        val rxCross = root.receivers.first { it.model.contains("Crossfire Diversity Nano Rx") }
        val rWithRx = EquipmentAutofill.applyReceiverToRadio(rBundle, rxCross, equipmentPlus)
        assertEquals(1, rWithRx.controlChannels.size)
        assertEquals("tbs-crossfire-tx", rWithRx.controlChannels[0].equipmentId)
        assertTrue(rWithRx.controlChannels[0].active)
        assertEquals("", rWithRx.controlChannels[0].powerMw)
        assertEquals(rxCross.id, rWithRx.receiver.equipmentId)
        assertEquals("Crossfire (CRSF)", rWithRx.receiver.protocol)
        assertEquals("868", rWithRx.receiver.frequencyMhz)
        val hintModule = EquipmentAutofill.compatibilityHint(rWithRx, equipmentPlus)
        assertNotNull(hintModule)
        assertTrue(hintModule!!.contains("связь только на частоте приёмника"))

        fun configWith(radio: RadioSpec, power: String?): DroneConfiguration {
            val chs = radio.controlChannels.mapIndexed { i, c ->
                if (i == 0 && power != null) c.copy(powerMw = power) else c
            }
            return DroneConfiguration(
                id = "cfg",
                name = "test",
                radio = radio.copy(controlChannels = chs),
                energy = Energy(
                    battery = Battery(chemistry = "LiPo", cellsS = "6", capacityMah = "1300", cRating = "20C"),
                    droneMassG = "500", batteryMassG = "100", payloadMassG = "0",
                ),
                wing = ru.assistpilot.app.cabinet.WingSpec(),
            )
        }
        val baseRadio = rWithRx.copy(
            receiver = rWithRx.receiver.copy(protocol = "Crossfire (CRSF)", frequencyMhz = "868"),
            video = VideoLink(watchWhere = "helmet", videoReceiverFrequencyMhz = "5800", vtxPowerMw = "500"),
        )
        val notReady = CabinetReadiness.evaluate(configWith(baseRadio, null), DroneType.QUADCOPTER)
        assertFalse(notReady.ready)
        assertTrue(notReady.missing.contains("пульт: мощность"))
        assertTrue(CabinetReadiness.evaluate(configWith(baseRadio, "1000"), DroneType.QUADCOPTER).ready)
    }

    @Test
    fun customEquipmentAndModuleModesWork() {
        val root = catalog()
        val gx10 = root.transmitters.first { it.id == "rm-gx10" }
        val equipment = root.transmitters + root.receivers + root.videoReceivers + root.externalModules + root.surfaceControllers
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

        // «Свой внешний модуль» с режимом Gemini-XROSSBAND (2,4 + 900): работает как каталожный.
        val customModule = EquipmentRecord(
            id = "my-module", kind = "external_module", brand = "Самосбор", model = "Мой Gemini-модуль",
            moduleVersion = "ELRS", frequencies = "2.4 ГГц + 900 МГц", maxPowerFccMw = "1000", maxPowerEuLbtMw = "100",
            powerSupply = "2S", connectorType = "JR", protocolText = "свой", notes = "свой CRSF/ELRS; уточнить",
            builtIn = false, bandList = listOf("2.4 ГГц", "900 МГц"), moduleMode = ModuleMode.SIMULTANEOUS,
        )
        val roundtrip = json.decodeFromString<EquipmentRecord>(json.encodeToString(customModule))
        assertEquals(ModuleMode.SIMULTANEOUS, roundtrip.moduleMode)
        assertEquals("JR", roundtrip.connectorType)
        assertEquals(listOf("2.4 ГГц", "900 МГц"), roundtrip.bandList)

        // «Свой приёмник» с ручным режимом Gemini (2,4 + 915)
        val customRx = EquipmentRecord(
            id = "my-rx", kind = "receiver", brand = "Самосбор", model = "Мой Gemini-приёмник",
            moduleVersion = "ELRS", frequencies = "2.4 ГГц + 915 МГц", protocolText = "ELRS", builtIn = false,
            bandList = listOf("2.4 ГГц", "915 МГц"), moduleMode = ModuleMode.SIMULTANEOUS, notes = "свой; уточнить канальность",
        )
        val customTx = gx10.copy(
            id = "my-custom-tx", brand = "Самосбор", model = "Мой пульт", moduleMode = ModuleMode.SINGLE,
            frequencies = "2.4 ГГц", bandList = listOf("2.4 ГГц"), installedModuleId = "my-module", builtIn = false,
            maxPowerFccMw = "250",
        )
        val equipmentPlus = equipment + customModule + customRx + customTx
        val radio = EquipmentAutofill.applyTransmitterToRadio(
            RadioSpec(receiver = Receiver(equipmentId = customRx.id)),
            customTx,
            equipmentPlus,
        )
        // 1 встроенный путь пульта (2,4) + 3 пути своего Gemini-модуля (A, B, A+B) = 4 альтернативы, активен один.
        assertEquals(4, radio.controlChannels.size)
        assertEquals(1, radio.controlChannels.count { it.active })
        assertEquals(1, radio.controlChannels.count { it.equipmentId == customTx.id })
        assertEquals(3, radio.controlChannels.count { it.equipmentId == "my-module" })
        assertTrue(radio.controlChannels.filter { it.equipmentId == "my-module" }.all { it.powerMw.isEmpty() })
        assertTrue(radio.controlChannels.any { it.equipmentId == "my-module" && it.simultaneous })

        // Свой переключаемый пульт (ручной режим switchable): одна строка-путь
        val customSwitch = EquipmentRecord(
            id = "my-switch", kind = "transmitter", brand = "Самосбор", model = "Мой переключаемый",
            moduleVersion = "ELRS", frequencies = "2.4 ГГц + 900 МГц", protocolText = "ELRS", builtIn = false,
            bandList = listOf("2.4 ГГц", "900 МГц"), moduleMode = ModuleMode.SWITCHABLE, maxPowerFccMw = "250",
        )
        val swRadio = EquipmentAutofill.applyTransmitterToRadio(RadioSpec(), customSwitch, equipmentPlus + customSwitch)
        assertEquals(1, swRadio.controlChannels.size)
        assertTrue(swRadio.controlChannels[0].pathLabel.contains("ПЕРЕКЛЮЧАЕМЫЙ"))
        assertTrue(swRadio.controlChannels[0].frequencyMhz.contains("2400 / 900"))

        val data = CabinetData(equipment = listOf(customModule, customRx))
        val dataRoundtrip = json.decodeFromString<CabinetData>(json.encodeToString(data))
        assertEquals(2, dataRoundtrip.equipment.size)
        assertEquals("Мой Gemini-модуль", dataRoundtrip.equipment[0].model)
        assertEquals(ModuleMode.SIMULTANEOUS, dataRoundtrip.equipment[1].moduleMode)
        assertEquals("уточнить", ModuleMode.label("уточнить"))
    }

    @Test
    fun djiCatalogStockConfigurationUsesControllerAndFlagsUnknowns() {
        val dji = djiCatalog()
        val eq = catalog()
        val equipment = eq.transmitters + eq.receivers + eq.videoReceivers + eq.externalModules + eq.surfaceControllers
        assertEquals(35, dji.models.size)
        assertEquals(30, dji.models.count { it.queue == 1 })
        assertEquals(5, dji.models.count { it.queue == 2 })
        for (model in dji.models) {
            assertTrue("модель ${model.model} без штатного пульта", model.stockControllerId.isNotBlank())
            assertNotNull("пульт ${model.stockControllerId} не найден", equipment.firstOrNull { it.id == model.stockControllerId })
        }
        val model = dji.models.first { it.id == "dji-mini-4-pro" }
        val controller = equipment.first { it.id == model.stockControllerId }
        val cfg = EquipmentAutofill.buildStockConfiguration(model, controller, "cfg-1", "Штатная комплектация")
        assertTrue(cfg.isStock)
        assertEquals("commercial", cfg.origin)
        assertEquals(controller.id, cfg.radio.transmitterEquipmentId)
        assertEquals(1, cfg.radio.controlChannels.size)
        assertEquals(controller.id, cfg.radio.controlChannels[0].equipmentId)
        assertEquals("DJI O4", cfg.radio.controlChannels[0].protocol)
        assertEquals("2400", cfg.radio.controlChannels[0].frequencyMhz)
        assertEquals("уточнить", cfg.radio.controlChannels[0].powerMw) // не выдумываем мощность DJI-пульта
        assertEquals("2590", cfg.energy.battery.capacityMah)
        assertEquals("249", cfg.energy.droneMassG)
        // «уточнить» считается незаполненным для индикатора готовности
        val readiness = CabinetReadiness.evaluate(cfg, DroneType.QUADCOPTER)
        assertFalse(readiness.ready)
        assertTrue(readiness.missing.contains("пульт: мощность"))
        assertTrue(readiness.missing.contains("АКБ: C-rating"))
        assertTrue(CabinetReadiness.isUnknown("уточнить"))
        assertTrue(CabinetReadiness.isUnknown(""))
        assertFalse(CabinetReadiness.isUnknown("250"))
    }
}
