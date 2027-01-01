package ru.assistpilot.app.admin

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import ru.assistpilot.app.cabinet.Applicant
import ru.assistpilot.app.cabinet.Drone
import ru.assistpilot.app.cabinet.DroneConfiguration
import ru.assistpilot.app.cabinet.DroneType

@Serializable
data class BlankFieldDef(
    val key: String,
    val label: String,
)

@Serializable
data class BlankTemplate(
    val id: String,
    val title: String,
    val subtitle: String = "",
    val implemented: Boolean = false,
    val applicantStatus: String = "",
    val note: String = "",
    val fields: List<BlankFieldDef> = emptyList(),
)

@Serializable
data class BlankTemplatesRoot(
    val meta: BlankTemplatesMeta = BlankTemplatesMeta(),
    val templates: List<BlankTemplate> = emptyList(),
)

@Serializable
data class BlankTemplatesMeta(
    val version: Int = 1,
    val date: String = "2027-01-01",
    val note: String = "",
)

data class BlankValue(val label: String, val value: String)

data class BlankContent(
    val template: BlankTemplate,
    val rows: List<BlankValue>,
    val missing: List<String>,
    val totalMassG: String,
)

/** Генератор-каркас: шаблон + подстановка. Незаполненное → прочерк «внести от руки»; без блокировок. */
object BlankBuilder {
    const val DASH = "— (внести от руки)"

    fun loadTemplates(context: Context): List<BlankTemplate> {
        return try {
            val text = context.assets.open("blank_templates.json").bufferedReader(Charsets.UTF_8).use { it.readText() }
            Json { ignoreUnknownKeys = true; isLenient = true }.decodeFromString<BlankTemplatesRoot>(text).templates
        } catch (_: Throwable) {
            emptyList()
        }
    }

    fun resolve(key: String, applicant: Applicant, drone: Drone?, config: DroneConfiguration?, photoExists: Boolean): String {
        return when (key) {
            "applicant.fullName" -> applicant.fullName
            "applicant.birthDate" -> applicant.birthDate
            "applicant.birthPlace" -> applicant.birthPlace
            "applicant.snils" -> applicant.snils
            "applicant.passportSeries" -> applicant.passportSeries
            "applicant.passportNumber" -> applicant.passportNumber
            "applicant.passportIssuedBy" -> applicant.passportIssuedBy
            "applicant.passportIssuedDate" -> applicant.passportIssuedDate
            "applicant.address" -> applicant.address
            "applicant.phone" -> applicant.phone
            "applicant.email" -> applicant.email
            "applicant.orgName" -> applicant.orgName
            "applicant.ogrn" -> applicant.ogrn
            "applicant.inn" -> applicant.inn
            "applicant.ogrnip" -> applicant.ogrnip
            "drone.type" -> drone?.let { DroneType.label(it.type) } ?: ""
            "drone.serial" -> drone?.serial ?: ""
            "drone.motorType" -> drone?.motorType ?: ""
            "drone.motorCount" -> drone?.motorCount ?: ""
            "drone.sizeInches" -> drone?.sizeInches ?: ""
            "drone.maxTakeoffMassG" -> totalMassG(config)
            "drone.photo" -> if (photoExists) "Фото БВС приложено (встроено в бланк)" else ""
            else -> ""
        }
    }

    fun totalMassG(config: DroneConfiguration?): String {
        if (config == null) return ""
        val parts = listOf(config.energy.droneMassG, config.energy.batteryMassG, config.energy.payloadMassG.ifBlank { "0" })
        if (parts.take(2).any { it.isBlank() }) return ""
        val nums = parts.map { it.trim().replace(',', '.').toDoubleOrNull() ?: return "" }
        val total = nums.sum()
        return if (total == total.toLong().toDouble()) total.toLong().toString() else total.toString()
    }

    fun build(
        template: BlankTemplate,
        applicant: Applicant,
        drone: Drone?,
        config: DroneConfiguration?,
        photoExists: Boolean,
    ): BlankContent {
        val rows = mutableListOf<BlankValue>()
        val missing = mutableListOf<String>()
        for (f in template.fields) {
            val raw = resolve(f.key, applicant, drone, config, photoExists).trim()
            if (raw.isEmpty()) {
                rows += BlankValue(f.label, DASH)
                missing += f.label
            } else {
                rows += BlankValue(f.label, raw)
            }
        }
        return BlankContent(template, rows, missing, totalMassG(config))
    }

    /** Мягкая подсказка перед генерацией: перечень незаполненного (без блокировки). */
    fun missingHint(missing: List<String>): String? =
        if (missing.isEmpty()) null else "Не заполнено из кабинета: ${missing.joinToString(", ")}. " +
            "Незаполненные поля будут отмечены «— (внести от руки)»; генерация не блокируется."
}
