package ru.assistpilot.app.cabinet

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Реестр аппаратуры (ТЗ-1 §13, п.12 блока В2): пульты, приёмники, видеоприёмники —
 * самостоятельные сущности, на которые ссылаются конфигурации (один пульт — много дронов).
 * Встроенные каталоги (DJI, RadioMaster) — данные assets; «свой пульт» хранится в кабинете.
 */
@Serializable
data class EquipmentRecord(
    val id: String,
    val kind: String = "transmitter", // transmitter | receiver | video_receiver
    val brand: String = "",
    val model: String = "",
    val moduleVersion: String = "", // ELRS / CC2500 / 4-in-1 / фирменный RF
    val frequencies: String = "",
    /** FCC-вариант (для РФ значим FCC); строка, чтобы можно было честно написать «уточнить». */
    val maxPowerFccMw: String = "",
    /** EU-LBT-вариант — отдельно от FCC. */
    val maxPowerEuLbtMw: String = "",
    val powerSupply: String = "", // 2×18650 / 2×21700 / LiPo 2S / встроенная АКБ
    val massWithoutBatteryG: String = "",
    val protocolText: String = "",
    val displaySticks: String = "",
    val channelsCount: String = "",
    val antennaType: String = "",
    /** Разъём внешнего модуля: JR / Nano / Lite / Micro и т.п. */
    val connectorType: String = "",
    /** Ссылка на установленный внешний модуль (для пульта); личные связки — в кабинете. */
    val installedModuleId: String = "",
    val notes: String = "",
    val builtIn: Boolean = false,
    /** Для двухдиапазонных пультов (GX12): список диапазонов, каждый создаёт строку канала. */
    val bandList: List<String> = emptyList(),
    val source: String = "",
    /** Очередь каталога: 1 — первая, 2 — архив/снят с продажи. */
    val queue: Int = 1,
    /** Наземные пульты (surface): в дроновый каталог не включаются. */
    val surface: Boolean = false,
    /** Поддерживает одновременно-двухдиапазонный режим (Gemini-XROSSBAND): путь «оба диапазона сразу». */
    val simultaneousDualBand: Boolean = false,
    /** Явный режим модуля: single — однодиапазонный; switchable — 2,4 ИЛИ 900 (одна строка-путь, выбор); simultaneous — Gemini-XROSSBAND (A, B, A+B). */
    val moduleMode: String = "single",
) {
    val displayName: String get() = listOf(brand, model).filter { it.isNotBlank() }.joinToString(" ").ifBlank { id }
    val isDualBand: Boolean get() = bandList.size > 1
}

object ModuleMode {
    const val SINGLE = "single"
    const val SWITCHABLE = "switchable"
    const val SIMULTANEOUS = "simultaneous"
    fun label(mode: String): String = when (mode) {
        SWITCHABLE -> "переключаемый (2,4 ИЛИ 900)"
        SIMULTANEOUS -> "одновременно-двухдиапазонный (Gemini-XROSSBAND)"
        "уточнить" -> "уточнить"
        else -> "однодиапазонный"
    }
}

@Serializable
data class EquipmentCatalogMeta(
    val snapshot: String = "v1",
    val date: String = "2027-01-01",
    val note: String = "",
)

@Serializable
data class EquipmentCatalogRoot(
    val meta: EquipmentCatalogMeta = EquipmentCatalogMeta(),
    val transmitters: List<EquipmentRecord> = emptyList(),
    val receivers: List<EquipmentRecord> = emptyList(),
    val videoReceivers: List<EquipmentRecord> = emptyList(),
    val externalModules: List<EquipmentRecord> = emptyList(),
    val surfaceControllers: List<EquipmentRecord> = emptyList(),
)

class EquipmentCatalog(context: Context) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true; encodeDefaults = true }
    val root: EquipmentCatalogRoot by lazy {
        try {
            val text = context.assets.open("equipment_catalog_v1.json").bufferedReader(Charsets.UTF_8).use { it.readText() }
            json.decodeFromString<EquipmentCatalogRoot>(text)
        } catch (_: Throwable) {
            EquipmentCatalogRoot()
        }
    }
    val transmitters: List<EquipmentRecord> get() = root.transmitters
    val receivers: List<EquipmentRecord> get() = root.receivers
    val videoReceivers: List<EquipmentRecord> get() = root.videoReceivers
    val externalModules: List<EquipmentRecord> get() = root.externalModules
    val surfaceControllers: List<EquipmentRecord> get() = root.surfaceControllers
    val snapshotNote: String get() = root.meta.note

    fun builtInAll(): List<EquipmentRecord> = transmitters + receivers + videoReceivers + externalModules + surfaceControllers

    fun byId(id: String): EquipmentRecord? = builtInAll().firstOrNull { it.id == id }
}

object EquipmentAutofill {
    val ACTUAL_POWER_PRESETS_MW = listOf("25", "50", "100", "250", "1000", "2000")
    private val numberRegex = Regex("\\d+(?:[.,]\\d+)?")

    fun firstNumber(text: String): String? = numberRegex.find(text)?.value?.replace(',', '.')

    /** Нормализует диапазон в МГц для поля строки канала (2.4 ГГц → 2400, 900 МГц → 900). */
    fun normalizeFrequencyMhz(raw: String): String {
        val t = raw.trim()
        if (t.isEmpty()) return ""
        if (Regex("^\\d+(\\.\\d+)?$").matches(t)) return t
        val lower = t.lowercase()
        return when {
            lower.contains("2.4") || lower.contains("2,4") -> "2400"
            lower.contains("5.8") || lower.contains("5,8") -> "5800"
            lower.contains("900") -> "900"
            lower.contains("868") -> "868"
            lower.contains("915") -> "915"
            else -> t
        }
    }

    fun maxPower(tx: EquipmentRecord): String {
        val fcc = tx.maxPowerFccMw.trim()
        if (fcc.isNotEmpty() && !fcc.contains("уточнить", ignoreCase = true)) return firstNumber(fcc) ?: fcc
        val lbt = tx.maxPowerEuLbtMw.trim()
        if (lbt.isNotEmpty() && !lbt.contains("уточнить", ignoreCase = true)) return firstNumber(lbt) ?: lbt
        return fcc.ifBlank { lbt }.ifBlank { "уточнить" }
    }

    fun parseBands(frequencies: String): List<String> {
        val parts = frequencies.split("+", ";").map { it.trim() }.filter { it.isNotEmpty() }
        return if (parts.size > 1) parts else listOf(frequencies.trim()).filter { it.isNotEmpty() }
    }

    fun bandsOf(record: EquipmentRecord): List<String> =
        record.bandList.ifEmpty { parseBands(record.frequencies).ifEmpty { listOf(record.frequencies) } }

    /** Ключ диапазона: 900 и 915 считаются одной поддиапазонной группой; 868 — отдельно. */
    fun bandKey(raw: String): String {
        val n = normalizeFrequencyMhz(raw)
        return when (n) {
            "900", "915" -> "900/915"
            else -> n
        }
    }

    fun isReceiverDual(rx: EquipmentRecord?): Boolean =
        rx != null && rx.moduleMode == ModuleMode.SIMULTANEOUS && bandsOf(rx).size >= 2

    fun isReceiverUnknown(rx: EquipmentRecord?): Boolean =
        rx != null && rx.moduleMode.contains("уточнить", ignoreCase = true)

    fun humanBandLabel(raw: String): String = raw.replace("2.4", "2,4").replace("5.8", "5,8")

    fun applyTransmitterToRadio(
        radio: RadioSpec,
        tx: EquipmentRecord,
        equipment: List<EquipmentRecord>,
    ): RadioSpec {
        val (channels, receiver) = applyTransmitter(radio.controlChannels, radio.receiver, tx, equipment)
        val idx = channels.indexOfFirst { it.active }.let { if (it >= 0) it else 0 }
        return radio.copy(
            transmitterEquipmentId = tx.id,
            controlChannels = channels,
            activeChannelIndex = idx.coerceIn(0, (channels.size - 1).coerceAtLeast(0)),
            receiver = receiver,
        )
    }

    /** Выбор приёмника: пути связи пересобираются с учётом совместимости обеих сторон (12.8.8). */
    fun applyReceiverToRadio(
        radio: RadioSpec,
        rx: EquipmentRecord,
        equipment: List<EquipmentRecord>,
    ): RadioSpec {
        val newReceiver = applyReceiver(radio.receiver, rx)
        val tx = equipment.firstOrNull { it.id == radio.transmitterEquipmentId }
            ?: equipment.firstOrNull { candidate ->
                candidate.kind == "transmitter" && (
                    radio.controlChannels.any { it.equipmentId == candidate.id } ||
                        (candidate.installedModuleId.isNotBlank() && radio.controlChannels.any { it.equipmentId == candidate.installedModuleId })
                    )
            }
        if (tx == null) return radio.copy(receiver = newReceiver)
        val (channels, receiver) = applyTransmitter(radio.controlChannels, newReceiver, tx, equipment)
        val idx = channels.indexOfFirst { it.active }.let { if (it >= 0) it else 0 }
        return radio.copy(
            transmitterEquipmentId = tx.id,
            controlChannels = channels,
            activeChannelIndex = idx.coerceIn(0, (channels.size - 1).coerceAtLeast(0)),
            receiver = receiver,
        )
    }

    /** Мягкая подсказка совместимости путей пульта и приёмника (не блокировка). */
    fun compatibilityHint(radio: RadioSpec, equipment: List<EquipmentRecord>): String? {
        val tx = equipment.firstOrNull { it.id == radio.transmitterEquipmentId } ?: return null
        val rx = equipment.firstOrNull { it.kind == "receiver" && it.id == radio.receiver.equipmentId }
        val hints = mutableListOf<String>()
        if (rx == null) {
            if (tx.moduleMode != ModuleMode.SINGLE || tx.installedModuleId.isNotBlank() || bandsOf(tx).size > 1) {
                hints += "Приёмник не выбран из реестра — совместимость путей не проверена (мягкая подсказка)"
            }
            return hints.joinToString(" · ").ifBlank { null }
        }
        val rxBands = bandsOf(rx)
        val rxDual = isReceiverDual(rx)
        val rxUnknown = isReceiverUnknown(rx)
        val module = tx.installedModuleId.takeIf { it.isNotBlank() }?.let { id -> equipment.firstOrNull { it.id == id } }
        val rxBandLabel = rxBands.joinToString(" + ") { humanBandLabel(it) }
        if (rxUnknown) {
            hints += "Совместимость приёмника ${rx.displayName} уточнить по официальной странице (мягкая подсказка, не блокировка)"
        } else {
            when {
                !rxDual && tx.moduleMode == ModuleMode.SIMULTANEOUS ->
                    hints += "Приёмник однодиапазонный ($rxBandLabel) · пульт двухдиапазонный — связь только на частоте приёмника"
                !rxDual && tx.moduleMode == ModuleMode.SWITCHABLE ->
                    hints += "Приёмник однодиапазонный ($rxBandLabel) · пульт переключаемый — доступна только частота приёмника"
                rxDual && tx.moduleMode == ModuleMode.SINGLE && module == null ->
                    hints += "Приёмник двухдиапазонный ($rxBandLabel) · пульт однодиапазонный — доступен только путь ${humanBandLabel(bandsOf(tx).firstOrNull() ?: "—")}"
            }
        }
        val activeIdx = radio.controlChannels.indexOfFirst { it.active }
            .let { if (it >= 0) it else radio.activeChannelIndex }
            .coerceIn(0, (radio.controlChannels.size - 1).coerceAtLeast(0))
        val active = radio.controlChannels.getOrNull(activeIdx)
        if (active != null) {
            val ap = active.protocol.trim()
            val rp = rx.protocolText.ifBlank { rx.moduleVersion }.trim()
            val synonyms = (ap.contains("crossfire", true) && rp.contains("crossfire", true)) ||
                (ap.contains("elrs", true) && rp.contains("elrs", true))
            if (ap.isNotBlank() && rp.isNotBlank() && !ap.contains("уточнить", true) && !rp.contains("уточнить", true) &&
                !ap.contains(rp, ignoreCase = true) && !rp.contains(ap, ignoreCase = true) && !synonyms
            ) {
                hints += "Проверьте совместимость протоколов ($ap ↔ $rp) — текстом до В3б"
            }
        }
        return hints.joinToString(" · ").ifBlank { null }
    }

    fun applyTransmitter(
        channels: List<RadioChannel>,
        receiver: Receiver,
        tx: EquipmentRecord,
        equipment: List<EquipmentRecord>,
    ): Pair<List<RadioChannel>, Receiver> {
        val module = tx.installedModuleId.takeIf { it.isNotBlank() }?.let { id -> equipment.firstOrNull { it.id == id } }
        val bands = tx.bandList.ifEmpty { parseBands(tx.frequencies).ifEmpty { listOf(tx.frequencies) } }
        val protocol = tx.protocolText.ifBlank { tx.moduleVersion }.trim().ifBlank { "уточнить" }
        val power = maxPower(tx)
        val receiverEq = equipment.firstOrNull { it.kind == "receiver" && it.id == receiver.equipmentId }
        val rxBands = receiverEq?.let { bandsOf(it) } ?: emptyList()
        val rxDual = isReceiverDual(receiverEq)
        val rxUnknown = isReceiverUnknown(receiverEq)
        fun compatibleWithReceiver(band: String): Boolean {
            if (receiverEq == null || rxUnknown) return true
            return bandKey(band) in rxBands.map { bandKey(it) }.toSet()
        }
        // ПУТИ СВЯЗИ — альтернативы, а не сумма. Смена пульта пересобирает весь пул путей:
        // старые пути прежнего пульта/модуля в конфигурации не сохраняются.

        fun buildPaths(
            equipmentId: String,
            protocolName: String,
            powerMw: String,
            bandList: List<String>,
            mode: String,
            labelPrefix: String,
        ): List<RadioChannel> {
            val distinctBands = bandList.distinct()
            val paths = mutableListOf<RadioChannel>()
            if (mode == ModuleMode.SWITCHABLE) {
                // Переключаемый (GX10): ОДНА строка-путь, диапазон выбирает пилот; при однодиапазонном
                // приёмнике доступна только частота приёмника.
                if (receiverEq != null && !rxUnknown && !rxDual) {
                    val rxBand = rxBands.firstOrNull()
                    if (rxBand != null && compatibleWithReceiver(rxBand)) {
                        paths += RadioChannel(
                            equipmentId = equipmentId,
                            protocol = protocolName,
                            frequencyMhz = normalizeFrequencyMhz(rxBand),
                            powerMw = powerMw,
                            pathLabel = "$labelPrefix · ПЕРЕКЛЮЧАЕМЫЙ · выбрано ${humanBandLabel(rxBand)} (по приёмнику)",
                            simultaneous = false,
                            active = false,
                        )
                    }
                } else {
                    paths += RadioChannel(
                        equipmentId = equipmentId,
                        protocol = protocolName,
                        frequencyMhz = distinctBands.map { normalizeFrequencyMhz(it) }.distinct().joinToString(" / "),
                        powerMw = powerMw,
                        pathLabel = "$labelPrefix · ПЕРЕКЛЮЧАЕМЫЙ · ${distinctBands.joinToString(" ИЛИ ")} (выбор пилота)",
                        simultaneous = false,
                        active = false,
                    )
                }
            } else {
                val candidateBands = if (mode == ModuleMode.SIMULTANEOUS) distinctBands else distinctBands.take(1)
                for (band in candidateBands) {
                    if (!compatibleWithReceiver(band)) continue
                    paths += RadioChannel(
                        equipmentId = equipmentId,
                        protocol = protocolName,
                        frequencyMhz = normalizeFrequencyMhz(band),
                        powerMw = powerMw,
                        pathLabel = "$labelPrefix · $band",
                        simultaneous = false,
                        active = false,
                    )
                }
            }
            // Путь «A+B сразу» — ТОЛЬКО если пульт/модуль поддерживает одновременно-двухдиапазонный
            // режим И приёмник конфигурации — двухдиапазонный (12.8.8).
            if (mode == ModuleMode.SIMULTANEOUS && distinctBands.size >= 2 && rxDual &&
                distinctBands.all { compatibleWithReceiver(it) }
            ) {
                val names = distinctBands.map { normalizeFrequencyMhz(it) }
                paths += RadioChannel(
                    equipmentId = equipmentId,
                    protocol = protocolName,
                    frequencyMhz = names.joinToString("+"),
                    powerMw = powerMw,
                    pathLabel = "ОБА ДИАПАЗОНА (${distinctBands.joinToString(" + ")}) · двойная мощность" +
                        (if (powerMw.isNotBlank() && !powerMw.contains("уточнить")) " $powerMw мВт = 500+500 по диапазонам (уточнить арифметику по официальным данным)" else ""),
                    simultaneous = true,
                    active = false,
                )
            }
            return paths
        }
        val txMode = tx.moduleMode.ifBlank {
            if (tx.simultaneousDualBand) ModuleMode.SIMULTANEOUS else if (bands.size > 1) ModuleMode.SWITCHABLE else ModuleMode.SINGLE
        }
        val txChannels = buildPaths(tx.id, protocol, power, bands, txMode, "ВСТРОЕННЫЙ")
        val moduleChannels = if (module != null) {
            val moduleBands = module.bandList.ifEmpty { parseBands(module.frequencies).ifEmpty { listOf(module.frequencies) } }
            val moduleProtocol = module.protocolText.ifBlank { module.moduleVersion }.trim().ifBlank { "уточнить" }
            // Внешний модуль — ОТДЕЛЬНЫЙ путь (работает ВМЕСТО встроенного, не одновременно с ним).
            // Мощность — ФАКТИЧЕСКАЯ (25/50/100/250/1000/2000 мВт), не каталожный максимум; пока не задана — пусто.
            val moduleMode = module.moduleMode.ifBlank {
                if (module.simultaneousDualBand) ModuleMode.SIMULTANEOUS else if (moduleBands.size > 1) ModuleMode.SWITCHABLE else ModuleMode.SINGLE
            }
            buildPaths(module.id, moduleProtocol, "", moduleBands, moduleMode, "ВНЕШНИЙ МОДУЛЬ: ${module.displayName}")
        } else emptyList()
        val resultChannels = (txChannels + moduleChannels)
            .mapIndexed { i, ch -> ch.copy(active = i == 0) }
        val allReceivers = equipment.filter { it.kind == "receiver" }
        val linkProtocol = if (module != null) module.protocolText.ifBlank { module.moduleVersion }.ifBlank { protocol } else protocol
        val linkBands = if (module != null) module.bandList.ifEmpty { parseBands(module.frequencies).ifEmpty { listOf(module.frequencies) } } else bands
        val matched = allReceivers.firstOrNull { rx ->
            val p = rx.protocolText.ifBlank { rx.moduleVersion }
            (p.isNotBlank() && linkProtocol.contains(p, ignoreCase = true)) || linkProtocol.contains(rx.model, ignoreCase = true) ||
                (rx.frequencies.isNotBlank() && linkBands.any { band -> rx.frequencies.contains(band.substringBefore(' '), ignoreCase = true) })
        }
        val baseFrequency = normalizeFrequencyMhz(bands.firstOrNull() ?: "")
        val receiverProtocol = linkProtocol
        val receiverFrequency = normalizeFrequencyMhz(linkBands.firstOrNull() ?: baseFrequency)
        val receiverLinked = receiver.equipmentId.isNotBlank()
        val newReceiver = Receiver(
            equipmentId = receiver.equipmentId,
            protocol = if (receiverLinked) receiver.protocol.ifBlank { receiverProtocol } else receiverProtocol,
            frequencyMhz = if (receiverLinked) receiver.frequencyMhz.ifBlank { receiverFrequency } else receiverFrequency,
            powerMw = if (receiverLinked) receiver.powerMw.ifBlank { if (module != null) "" else power } else if (module != null) "" else power,
            antennas = if (receiverLinked) receiver.antennas.ifBlank { matched?.antennaType.orEmpty() } else matched?.antennaType.orEmpty(),
        )
        return resultChannels to newReceiver
    }

    fun applyReceiver(receiver: Receiver, rx: EquipmentRecord): Receiver {
        val protocol = rx.protocolText.ifBlank { rx.moduleVersion }.trim().ifBlank { "уточнить" }
        val freq = normalizeFrequencyMhz(parseBands(rx.frequencies).firstOrNull() ?: rx.frequencies)
        val power = maxPower(rx)
        return receiver.copy(
            equipmentId = rx.id,
            protocol = protocol,
            frequencyMhz = freq,
            powerMw = if (power == "уточнить" && receiver.powerMw.isNotBlank()) receiver.powerMw else power,
            antennas = rx.antennaType.ifBlank { receiver.antennas },
        )
    }

    /** Выбор приёмника; двухдиапазонный приёмник (XR4/DBR4) порождает ДВЕ строки-канала. */
    fun applyReceiverWithChannels(
        channels: List<RadioChannel>,
        receiver: Receiver,
        rx: EquipmentRecord,
    ): Pair<List<RadioChannel>, Receiver> {
        val newReceiver = applyReceiver(receiver, rx)
        if (!rx.isDualBand) return channels to newReceiver
        val protocol = rx.protocolText.ifBlank { rx.moduleVersion }.trim().ifBlank { "уточнить" }
        val power = maxPower(rx)
        val newChannels = rx.bandList.distinct().map { band ->
            RadioChannel(
                equipmentId = rx.id,
                protocol = protocol,
                frequencyMhz = normalizeFrequencyMhz(band),
                powerMw = power,
                pathLabel = "ПРИЁМНИК: ${rx.displayName} · $band",
                simultaneous = false,
                active = false,
            )
        }.mapIndexed { i, ch -> ch.copy(active = i == 0) }
        return newChannels to newReceiver
    }

    fun applyVideo(video: VideoLink, vr: EquipmentRecord): VideoLink {
        val freq = normalizeFrequencyMhz(parseBands(vr.frequencies).firstOrNull() ?: vr.frequencies)
        return video.copy(
            equipmentId = vr.id,
            videoReceiverFrequencyMhz = freq,
            antennas = vr.antennaType.ifBlank { video.antennas },
        )
    }

    /** Штатная конфигурация коммерческой модели DJI из данных каталога и пульта. */
    fun buildStockConfiguration(
        model: CatalogModel,
        controller: EquipmentRecord?,
        id: String,
        name: String = "Штатная комплектация",
    ): DroneConfiguration {
        val now = System.currentTimeMillis()
        val protocol = controller?.protocolText?.ifBlank { controller.moduleVersion }?.ifBlank { model.protocol } ?: model.protocol
        val band = controller?.let { it.bandList.firstOrNull() ?: parseBands(it.frequencies).firstOrNull() } ?: model.controlFrequencies
        val freq = normalizeFrequencyMhz(band ?: "")
        val power = controller?.let { maxPower(it) } ?: "уточнить"
        val rxProtocol = protocol.ifBlank { "уточнить" }
        val videoFreq = when {
            rxProtocol.contains("O3") || rxProtocol.contains("O4") -> "5800"
            else -> ""
        }
        return DroneConfiguration(
            id = id,
            name = name,
            radio = RadioSpec(
                branch = model.radioBranch.ifBlank { "digital" },
                transmitterEquipmentId = controller?.id ?: "",
                controlChannels = listOf(
                    RadioChannel(
                        equipmentId = controller?.id ?: "",
                        protocol = protocol.ifBlank { "уточнить" },
                        frequencyMhz = freq.ifBlank { "уточнить" },
                        powerMw = power,
                    ),
                ),
                receiver = Receiver(
                    equipmentId = "",
                    protocol = rxProtocol,
                    frequencyMhz = freq.ifBlank { "уточнить" },
                    powerMw = power,
                ),
                video = VideoLink(
                    equipmentId = "",
                    watchWhere = model.watchWhere.ifBlank { "helmet" },
                    videoReceiverFrequencyMhz = videoFreq,
                    vtxPowerMw = if (videoFreq.isNotBlank()) "уточнить" else "",
                    antennas = "",
                ),
            ),
            energy = Energy(
                battery = Battery(
                    chemistry = model.batteryChemistry,
                    cellsS = model.batteryS,
                    capacityMah = model.batteryCapacityMah,
                    cRating = model.batteryCRating,
                    ageCycles = "",
                    condition = "",
                ),
                droneMassG = model.weightG,
                batteryMassG = model.batteryMassG,
                payloadMassG = "0",
            ),
            wing = WingSpec(),
            createdAt = now,
            updatedAt = now,
            isStock = true,
            origin = "commercial",
        )
    }
}
