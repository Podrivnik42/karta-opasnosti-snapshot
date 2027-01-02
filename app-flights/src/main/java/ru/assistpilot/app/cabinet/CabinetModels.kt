package ru.assistpilot.app.cabinet

import kotlinx.serialization.Serializable

@Serializable
data class Applicant(
    val status: String = "individual", // individual | ip | legal
    val fullName: String = "",
    val birthDate: String = "",
    val birthPlace: String = "",
    val snils: String = "",
    val passportSeries: String = "",
    val passportNumber: String = "",
    val passportIssuedBy: String = "",
    val passportIssuedDate: String = "",
    val address: String = "",
    val phone: String = "",
    val email: String = "",
    val ogrnip: String = "",
    val inn: String = "",
    val orgName: String = "",
    val ogrn: String = "",
    val legalAddress: String = "",
    val actualAddress: String = "",
    val signatoryPosition: String = "",
    val signatoryName: String = "",
    val signatoryBasis: String = "",
)

@Serializable
data class ExternalPilot(
    val enabled: Boolean = false,
    val certificateType: String = "",
    val number: String = "",
    val validUntil: String = "",
    val note: String = "",
)

@Serializable
data class RadioChannel(
    /** Ссылка на запись реестра аппаратуры (пульт); строки канала хранят фактические частоту/мощность сессии. */
    val equipmentId: String = "",
    val protocol: String = "",
    val frequencyMhz: String = "",
    val powerMw: String = "",
    /** Человеческое имя ПУТИ СВЯЗИ (альтернативы): «2,4 ГГц», «900 МГц», «ОБА ДИАПАЗОНА…», «ВНЕШНИЙ МОДУЛЬ…». */
    val pathLabel: String = "",
    /** Путь «оба диапазона сразу» (Gemini-XROSSBAND); только у поддерживающих пультов/модулей. */
    val simultaneous: Boolean = false,
    /** Флаг активного пути; активен ровно один, В3а считает по нему. */
    val active: Boolean = false,
)

@Serializable
data class Receiver(
    val equipmentId: String = "",
    val protocol: String = "",
    val frequencyMhz: String = "",
    val powerMw: String = "",
    val antennas: String = "",
)

@Serializable
data class VideoLink(
    val equipmentId: String = "",
    val watchWhere: String = "helmet", // helmet | monitor
    val videoReceiverFrequencyMhz: String = "",
    val vtxPowerMw: String = "",
    val antennas: String = "",
)

@Serializable
data class RadioSpec(
    val branch: String = "digital", // analog | digital
    val controlChannels: List<RadioChannel> = listOf(RadioChannel()),
    /** Активный канал для расчёта (выбирает пилот; В3а считает по активному). */
    val activeChannelIndex: Int = 0,
    /** Выбранный пульт из реестра (для проверки совместимости путей с приёмником). */
    val transmitterEquipmentId: String = "",
    val receiver: Receiver = Receiver(),
    val video: VideoLink = VideoLink(),
)

@Serializable
data class Battery(
    val chemistry: String = "LiPo",
    val cellsS: String = "",
    val capacityMah: String = "",
    val cRating: String = "",
    val ageCycles: String = "",
    val condition: String = "",
)

@Serializable
data class Energy(
    val battery: Battery = Battery(),
    val droneMassG: String = "",
    val batteryMassG: String = "",
    val payloadMassG: String = "0",
    // TZ-AP-V3A: параметры энергетики для калькуляции (только из кабинета).
    val powerBaseW: String = "",
    val eta: String = "",
    val kThermal: String = "",
    val kHumidity: String = "",
    val kWind: String = "",
    val vMaxMs: String = "",
    val reserveFraction: String = "",
)

@Serializable
data class WingSpec(
    val areaDm2: String = "",
    val airfoil: String = "",
)

@Serializable
data class DroneConfiguration(
    val id: String,
    val name: String = "",
    val radio: RadioSpec = RadioSpec(),
    val energy: Energy = Energy(),
    val wing: WingSpec = WingSpec(),
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L,
    val isStock: Boolean = false,
    val origin: String = "own", // own | commercial | quick
)

@Serializable
data class Drone(
    val id: String,
    val name: String = "",
    val type: String = "quadcopter", // quadcopter | wing
    val branch: String = "self", // self | commercial
    val brand: String = "",
    val model: String = "",
    val serial: String = "",
    val motorCount: String = "",
    val motorType: String = "",
    val photoPath: String = "",
    val acquiredDate: String = "",
    val registrationNumber: String = "",
    val identificationIndex: String = "",
    val registrationStatus: String = "not_registered", // not_registered | registered | deregistered
    val sizeInches: String = "",
    val priority: Boolean = false,
    val configurations: List<DroneConfiguration> = emptyList(),
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L,
)

@Serializable
data class EraGlonass(
    val confirmed: Boolean = false,
    val date: String = "",
)

@Serializable
data class NotificationContacts(
    val phone: String = "",
    val email: String = "",
)

@Serializable
data class CabinetData(
    val applicant: Applicant = Applicant(),
    val externalPilot: ExternalPilot = ExternalPilot(),
    val drones: List<Drone> = emptyList(),
    val eraGlonass: EraGlonass = EraGlonass(),
    val notificationContacts: NotificationContacts = NotificationContacts(),
    val activeDroneId: String? = null,
    val activeConfigurationId: String? = null,
    val onboardingShown: Boolean = false,
    /** Пользовательская аппаратура («Свой пульт / своя аппаратура»); встроенные каталоги — в assets. */
    val equipment: List<EquipmentRecord> = emptyList(),
)

object DroneType {
    const val QUADCOPTER = "quadcopter"
    const val WING = "wing"
    fun label(type: String): String = if (type == WING) "Крыло" else "Квадрокоптер"
}

object RegistrationStatus {
    const val NOT_REGISTERED = "not_registered"
    const val REGISTERED = "registered"
    const val DEREGISTERED = "deregistered"
    fun label(status: String): String = when (status) {
        REGISTERED -> "Поставлен на учёт"
        DEREGISTERED -> "Снят с учёта"
        else -> "Не поставлен на учёт"
    }
}

object BatteryChemistry {
    val options = listOf("LiPo", "Li-ion 18650", "Li-ion 21700", "LiHV", "LiFePO4")
}

/** Индикатор «готова к калькуляции»: конкретный перечень недостающего (ТЗ-1 §9, п.4 блока В2). */
data class Readiness(val ready: Boolean, val missing: List<String>)

object CabinetReadiness {
    fun isUnknown(v: String): Boolean = v.isBlank() || v.contains("уточнить", ignoreCase = true)

    fun evaluate(config: DroneConfiguration, droneType: String): Readiness {
        val missing = mutableListOf<String>()
        val radio = config.radio
        val activeFlagIndex = radio.controlChannels.indexOfFirst { it.active }
        val activeIndex = (if (activeFlagIndex >= 0) activeFlagIndex else radio.activeChannelIndex)
            .coerceIn(0, (radio.controlChannels.size - 1).coerceAtLeast(0))
        val c = radio.controlChannels.getOrNull(activeIndex) ?: RadioChannel()
        if (isUnknown(c.protocol)) missing += "пульт: протокол"
        if (isUnknown(c.frequencyMhz)) missing += "пульт: частота"
        if (isUnknown(c.powerMw)) missing += "пульт: мощность"
        if (isUnknown(radio.receiver.protocol)) missing += "приёмник: протокол"
        if (isUnknown(radio.receiver.frequencyMhz)) missing += "приёмник: частота"
        if (isUnknown(radio.video.videoReceiverFrequencyMhz)) missing += "видеоприёмник: частота"
        if (isUnknown(radio.video.vtxPowerMw)) missing += "VTX: мощность"
        val b = config.energy.battery
        if (isUnknown(b.chemistry)) missing += "АКБ: химия"
        if (isUnknown(b.cellsS)) missing += "АКБ: S"
        if (isUnknown(b.capacityMah)) missing += "АКБ: ёмкость, мАч"
        if (isUnknown(b.cRating)) missing += "АКБ: C-rating"
        if (isUnknown(config.energy.droneMassG)) missing += "масса дрона, г"
        if (isUnknown(config.energy.batteryMassG)) missing += "масса АКБ, г"
        if (droneType == DroneType.WING && isUnknown(config.wing.areaDm2)) missing += "крыло: площадь крыла, дм²"
        return Readiness(ready = missing.isEmpty(), missing = missing)
    }
}

object RadioStructure {
    private val knownProtocols = listOf(
        "ELRS", "ExpressLRS", "Crossfire", "Tracer", "FrSky", "ACCST", "ACCESS", "R9M",
        "FlySky", "AFHDS", "Spektrum", "DSM-X", "DSMX", "DJI O2", "DJI O3", "DJI O4", "O2", "O3", "O4",
        "BEAST", "KADUMM", "KADAMM", "ИМОТЭК", "IMOTEK", "PROMODEM", "SIYI HM30", "HM30",
        "Sprintlink", "РЛ-Барсук", "Горизонт", "COFDM",
    )

    fun isKnownProtocol(protocol: String): Boolean {
        val p = protocol.trim()
        if (p.isEmpty()) return false
        return knownProtocols.any { known -> p.equals(known, ignoreCase = true) || p.contains(known, ignoreCase = true) }
    }

    /** Честная подпись: введённое вне известного перечня помечается «Свой протокол» (В3б — механика). */
    fun protocolLabel(protocol: String): String {
        val p = protocol.trim()
        return when {
            p.isEmpty() -> ""
            isKnownProtocol(p) -> p
            else -> "Свой протокол"
        }
    }

    fun branchLabel(branch: String): String = if (branch == "analog") "АНАЛОГ" else "ЦИФРА"

    fun watchLabel(watchWhere: String): String = if (watchWhere == "monitor") "МОНИТОР" else "ШЛЕМ"
}

enum class MaskField { SNILS, PASSPORT_SERIES, PASSPORT_NUMBER, OGRN, OGRNIP, INN, DATE, PHONE, EMAIL }

/**
 * Маски ввода мягкие: форматируют цифровой ввод, но НЕ блокируют сохранение
 * и свободный ввод. Проверка возвращает подсказку, а не запрет (ТЗ-1 §9, п.3 блока В2).
 */
object InputMasks {
    private fun hasLetters(raw: String): Boolean = raw.any { it.isLetter() }

    fun formatSnils(raw: String): String {
        if (hasLetters(raw)) return raw
        val d = raw.filter { it.isDigit() }.take(11)
        val sb = StringBuilder()
        for (i in d.indices) {
            if (i == 3 || i == 6) sb.append('-')
            else if (i == 9) sb.append(' ')
            sb.append(d[i])
        }
        return sb.toString()
    }

    fun formatPassportSeries(raw: String): String =
        if (hasLetters(raw)) raw else raw.filter { it.isDigit() }.take(4)

    fun formatPassportNumber(raw: String): String =
        if (hasLetters(raw)) raw else raw.filter { it.isDigit() }.take(6)

    fun formatOgrn(raw: String): String =
        if (hasLetters(raw)) raw else raw.filter { it.isDigit() }.take(15)

    fun formatOgrnip(raw: String): String = formatOgrn(raw)

    fun formatInn(raw: String): String =
        if (hasLetters(raw)) raw else raw.filter { it.isDigit() }.take(12)

    fun formatDate(raw: String): String {
        if (hasLetters(raw)) return raw
        val d = raw.filter { it.isDigit() }.take(8)
        val sb = StringBuilder()
        for (i in d.indices) {
            if (i == 2 || i == 4) sb.append('.')
            sb.append(d[i])
        }
        return sb.toString()
    }

    /** Мягкая подсказка по формату; null — всё в порядке или поле пустое. */
    fun softHint(field: MaskField, value: String): String? {
        val v = value.trim()
        if (v.isEmpty()) return null
        return when (field) {
            MaskField.SNILS -> {
                val digits = v.filter { it.isDigit() }
                if (digits.length != 11 || v.any { it.isLetter() }) "Формат СНИЛС: XXX-XXX-XXX XX (сохранение не блокируется)" else null
            }
            MaskField.PASSPORT_SERIES -> {
                val digits = v.filter { it.isDigit() }
                if (digits.length != 4 || v.any { it.isLetter() }) "Серия паспорта — 4 цифры (сохранение не блокируется)" else null
            }
            MaskField.PASSPORT_NUMBER -> {
                val digits = v.filter { it.isDigit() }
                if (digits.length != 6 || v.any { it.isLetter() }) "Номер паспорта — 6 цифр (сохранение не блокируется)" else null
            }
            MaskField.OGRN -> {
                val digits = v.filter { it.isDigit() }
                if (digits.length != 15 || v.any { it.isLetter() }) "ОГРН/ОГРНИП — 15 цифр (сохранение не блокируется)" else null
            }
            MaskField.OGRNIP -> {
                val digits = v.filter { it.isDigit() }
                if (digits.length != 15 || v.any { it.isLetter() }) "ОГРНИП — 15 цифр (сохранение не блокируется)" else null
            }
            MaskField.INN -> {
                val digits = v.filter { it.isDigit() }
                if ((digits.length != 10 && digits.length != 12) || v.any { it.isLetter() }) "ИНН — 10 или 12 цифр (сохранение не блокируется)" else null
            }
            MaskField.DATE -> {
                val digits = v.filter { it.isDigit() }
                if (digits.length != 8 || v.any { it.isLetter() } || !Regex("^\\d{2}\\.\\d{2}\\.\\d{4}$").matches(v)) "Дата в формате ДД.ММ.ГГГГ (сохранение не блокируется)" else null
            }
            MaskField.PHONE -> if (!Regex("^[+0-9()\\-\\s]{5,}$").matches(v)) "Телефон: свободный формат (сохранение не блокируется)" else null
            MaskField.EMAIL -> if (!v.contains('@')) "Email обычно содержит @ (сохранение не блокируется)" else null
        }
    }
}
