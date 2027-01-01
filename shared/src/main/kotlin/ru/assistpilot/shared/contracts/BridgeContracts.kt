package ru.assistpilot.shared.contracts

import kotlinx.serialization.Serializable

/**
 * Контракты моста «Ассистент пилота» ↔ «Информ Бюро» (ТЗ-1 §17).
 * Самодостаточны: строятся «будто второй стороны нет». Версия контракта неизменяема;
 * изменения — только новой версией с номером. Модуль shared не зависит от Android
 * и не содержит кода ИБ (никаких слияний с app-monitoring).
 */

@Serializable
data class ApplicantContract(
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
data class ExternalPilotContract(
    val enabled: Boolean = false,
    val certificateType: String = "",
    val number: String = "",
    val validUntil: String = "",
    val note: String = "",
)

@Serializable
data class EraGlonassContract(
    val confirmed: Boolean = false,
    val date: String = "",
)

@Serializable
data class NotificationContactsContract(
    val phone: String = "",
    val email: String = "",
)

/** Профиль пилота: заявитель + опциональный допуск + ЭРА-ГЛОНАСС + контакты уведомлений. */
@Serializable
data class PilotProfileContract(
    val contractVersion: Int = 1,
    val applicant: ApplicantContract = ApplicantContract(),
    val externalPilot: ExternalPilotContract = ExternalPilotContract(),
    val eraGlonass: EraGlonassContract = EraGlonassContract(),
    val notificationContacts: NotificationContactsContract = NotificationContactsContract(),
)

@Serializable
data class RadioChannelContract(
    val protocol: String = "",
    val frequencyMhz: String = "",
    val powerMw: String = "",
)

@Serializable
data class ReceiverContract(
    val protocol: String = "",
    val frequencyMhz: String = "",
    val powerMw: String = "",
    val antennas: String = "",
)

@Serializable
data class VideoLinkContract(
    val watchWhere: String = "helmet", // helmet | monitor
    val videoReceiverFrequencyMhz: String = "",
    val vtxPowerMw: String = "",
    val antennas: String = "",
)

@Serializable
data class RadioSpecContract(
    val branch: String = "digital", // analog | digital
    val controlChannels: List<RadioChannelContract> = listOf(RadioChannelContract()),
    val receiver: ReceiverContract = ReceiverContract(),
    val video: VideoLinkContract = VideoLinkContract(),
)

@Serializable
data class BatteryContract(
    val chemistry: String = "LiPo",
    val cellsS: String = "",
    val capacityMah: String = "",
    val cRating: String = "",
    val ageCycles: String = "",
    val condition: String = "",
)

@Serializable
data class EnergyContract(
    val battery: BatteryContract = BatteryContract(),
    val droneMassG: String = "",
    val batteryMassG: String = "",
    val payloadMassG: String = "0",
)

@Serializable
data class WingSpecContract(
    val areaDm2: String = "",
    val airfoil: String = "",
)

@Serializable
data class ConfigurationContract(
    val id: String = "",
    val name: String = "",
    val radio: RadioSpecContract = RadioSpecContract(),
    val energy: EnergyContract = EnergyContract(),
    val wing: WingSpecContract = WingSpecContract(),
)

@Serializable
data class DroneContract(
    val id: String = "",
    val name: String = "",
    val type: String = "quadcopter", // quadcopter | wing
    val serial: String = "",
    val motorCount: String = "",
    val motorType: String = "",
    val sizeInches: String = "",
    val registrationStatus: String = "not_registered",
    val configuration: ConfigurationContract = ConfigurationContract(),
)

/** Конфигурация дрона: уровень дрона + выбранная конфигурация (для расчётов В3а/В3б). */
@Serializable
data class DroneConfigurationContract(
    val contractVersion: Int = 1,
    val drone: DroneContract = DroneContract(),
    val configuration: ConfigurationContract = ConfigurationContract(),
)

@Serializable
data class RegionContract(
    val contractVersion: Int = 1,
    val code: String,
    val name: String,
    val center: String = "",
    val lat: Double,
    val lon: Double,
    val south: Double? = null,
    val west: Double? = null,
    val north: Double? = null,
    val east: Double? = null,
    val snapshotAvailable: Boolean = false,
)
