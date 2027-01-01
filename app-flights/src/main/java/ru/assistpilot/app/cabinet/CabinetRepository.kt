package ru.assistpilot.app.cabinet

import android.content.Context
import android.net.Uri
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import ru.assistpilot.app.logging.AppLog
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

/**
 * Локальное шифрованное хранилище личного кабинета (ТЗ-1 §9, п.7 блока В2):
 * текстовые данные — EncryptedSharedPreferences (AES256-SIV/GCM через Android Keystore),
 * фото — приватная директория приложения. Сети из кабинета нет, аналитики нет.
 */
class CabinetStore(private val context: Context) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; isLenient = true }

    private val prefs by lazy {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            context,
            "assist_pilot_cabinet_encrypted",
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    }

    fun load(): CabinetData {
        return try {
            val text = prefs.getString(KEY_DATA, null) ?: return CabinetData()
            json.decodeFromString<CabinetData>(text)
        } catch (t: Throwable) {
            AppLog.w("CABINET", "load failed, using empty cabinet: ${t.message}")
            CabinetData()
        }
    }

    fun save(data: CabinetData) {
        prefs.edit().putString(KEY_DATA, json.encodeToString(data)).commit()
    }

    /** «Выгрузить» (В2): просто JSON в приватную папку приложения, без сети. */
    fun exportJson(data: CabinetData): File {
        val dir = File(context.filesDir, "exports").apply { mkdirs() }
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val file = File(dir, "cabinet_export_$stamp.json")
        file.writeText(json.encodeToString(data), Charsets.UTF_8)
        return file
    }

    private companion object {
        const val KEY_DATA = "cabinet_data_v1"
    }
}

/** Репозиторий кабинета: CRUD с сохранением в шифрованное хранилище и событиями логгера. */
class CabinetRepository(private val context: Context) {
    private val store = CabinetStore(context)
    private val _data = MutableStateFlow(store.load())
    val data: StateFlow<CabinetData> = _data

    private fun mutate(transform: (CabinetData) -> CabinetData): CabinetData {
        val updated = transform(_data.value)
        _data.value = updated
        store.save(updated)
        return updated
    }

    fun setOnboardingShown() {
        mutate { it.copy(onboardingShown = true) }
    }

    fun updateApplicant(applicant: Applicant) {
        mutate { it.copy(applicant = applicant) }
        AppLog.i("CABINET", "applicant updated")
    }

    fun updateExternalPilot(block: ExternalPilot) {
        mutate { it.copy(externalPilot = block) }
        AppLog.i("CABINET", "external pilot updated")
    }

    fun updateEraGlonass(block: EraGlonass) {
        mutate { it.copy(eraGlonass = block) }
        AppLog.i("CABINET", "era glonass flag updated")
    }

    fun updateNotificationContacts(contacts: NotificationContacts) {
        mutate { it.copy(notificationContacts = contacts) }
        AppLog.i("CABINET", "notification contacts updated")
    }

    fun addDrone(drone: Drone) {
        mutate { d ->
            val existing = if (drone.priority) d.drones.map { it.copy(priority = false) } else d.drones
            val firstDroneId = d.activeDroneId ?: drone.id
            val firstConfigId = d.activeConfigurationId ?: drone.configurations.firstOrNull()?.id
            d.copy(
                drones = existing + drone,
                activeDroneId = firstDroneId,
                activeConfigurationId = firstConfigId,
            )
        }
        AppLog.i("CABINET", "drone added id=${drone.id} type=${drone.type} branch=${drone.branch} name=${drone.name}")
    }

    fun updateDrone(id: String, transform: (Drone) -> Drone) {
        mutate { d ->
            val transformed = d.drones.map { if (it.id == id) transform(it) else it }
            val target = transformed.firstOrNull { it.id == id }
            val normalized = if (target?.priority == true) {
                transformed.map { if (it.id == id) it else it.copy(priority = false) }
            } else transformed
            d.copy(drones = normalized)
        }
        AppLog.i("CABINET", "drone updated id=$id")
    }

    fun deleteDrone(id: String) {
        val target = _data.value.drones.firstOrNull { it.id == id }
        target?.photoPath?.takeIf { it.isNotBlank() }?.let { runCatching { File(it).delete() } }
        mutate { d ->
            val remaining = d.drones.filterNot { it.id == id }
            val activeId = if (d.activeDroneId == id) remaining.firstOrNull()?.id else d.activeDroneId
            val activeCfg = if (d.activeDroneId == id) remaining.firstOrNull()?.configurations?.firstOrNull()?.id else d.activeConfigurationId
            d.copy(drones = remaining, activeDroneId = activeId, activeConfigurationId = activeCfg)
        }
        AppLog.i("CABINET", "drone deleted id=$id")
    }

    fun setPriorityDrone(id: String) {
        mutate { d ->
            d.copy(drones = d.drones.map { it.copy(priority = it.id == id) })
        }
        AppLog.i("CABINET", "priority drone set id=$id")
    }

    fun setActiveConfiguration(droneId: String, configId: String) {
        mutate { d -> d.copy(activeDroneId = droneId, activeConfigurationId = configId) }
        AppLog.i("CABINET", "active configuration set drone=$droneId config=$configId")
    }

    fun addConfiguration(droneId: String, configuration: DroneConfiguration) {
        mutate { d ->
            d.copy(
                drones = d.drones.map { if (it.id == droneId) it.copy(configurations = it.configurations + configuration, updatedAt = System.currentTimeMillis()) else it },
                activeConfigurationId = d.activeConfigurationId ?: configuration.id,
            )
        }
        AppLog.i("CABINET", "configuration added drone=$droneId config=${configuration.id} name=${configuration.name}")
    }

    fun updateConfiguration(droneId: String, configuration: DroneConfiguration) {
        mutate { d ->
            d.copy(drones = d.drones.map { drone ->
                if (drone.id == droneId) {
                    drone.copy(
                        configurations = drone.configurations.map { if (it.id == configuration.id) configuration.copy(updatedAt = System.currentTimeMillis()) else it },
                        updatedAt = System.currentTimeMillis(),
                    )
                } else drone
            })
        }
        AppLog.i("CABINET", "configuration updated drone=$droneId config=${configuration.id} name=${configuration.name}")
    }

    fun deleteConfiguration(droneId: String, configId: String) {
        mutate { d ->
            d.copy(
                drones = d.drones.map { drone ->
                    if (drone.id == droneId) {
                        val remaining = drone.configurations.filterNot { it.id == configId }
                        val newActive = if (d.activeConfigurationId == configId) remaining.firstOrNull()?.id else d.activeConfigurationId
                        drone.copy(configurations = remaining)
                    } else drone
                },
            ).let { updated ->
                val activeDrone = updated.drones.firstOrNull { it.id == (updated.activeDroneId ?: droneId) } ?: updated.drones.firstOrNull()
                val activeCfg = updated.drones.firstOrNull { it.id == updated.activeDroneId }?.configurations?.any { it.id == updated.activeConfigurationId } == true
                if (activeCfg || activeDrone == null) updated
                else updated.copy(activeConfigurationId = activeDrone.configurations.firstOrNull()?.id)
            }
        }
        AppLog.i("CABINET", "configuration deleted drone=$droneId config=$configId")
    }

    /** Быстрая правка в Ангаре: ВСЕГДА дополнительная конфигурация, никогда не перезапись. */
    fun quickSaveAsAdditional(droneId: String, draft: DroneConfiguration): DroneConfiguration {
        val drone = _data.value.drones.firstOrNull { it.id == droneId } ?: return draft
        val baseName = draft.name.trim().ifBlank { "Быстрая правка" }
        var n = 1
        var newName = "$baseName · правка $n"
        val existingNames = drone.configurations.map { it.name }.toSet()
        while (newName in existingNames) { n++; newName = "$baseName · правка $n" }
        val now = System.currentTimeMillis()
        val clone = draft.copy(
            id = UUID.randomUUID().toString(),
            name = newName,
            createdAt = now,
            updatedAt = now,
            isStock = false,
            origin = "quick",
        )
        mutate { d ->
            d.copy(
                drones = d.drones.map { if (it.id == droneId) it.copy(configurations = it.configurations + clone, updatedAt = now) else it },
                activeDroneId = droneId,
                activeConfigurationId = clone.id,
            )
        }
        AppLog.i("CABINET", "quick-edit saved as ADDITIONAL configuration drone=$droneId config=${clone.id} name=${clone.name}")
        return clone
    }

    fun copyPhotoFromUri(uri: Uri, suggestedName: String): String? {
        return try {
            val dir = File(context.filesDir, "cabinet/photos").apply { mkdirs() }
            val safe = suggestedName.replace(Regex("[^A-Za-z0-9._\\-А-Яа-яЁё]"), "_").take(60).ifBlank { "photo" }
            val target = File(dir, "${UUID.randomUUID().toString().take(8)}_$safe")
            context.contentResolver.openInputStream(uri)?.use { input ->
                target.outputStream().use { out -> input.copyTo(out) }
            } ?: return null
            if (target.length() <= 0L) { target.delete(); return null }
            AppLog.i("CABINET", "uav photo copied bytes=${target.length()}")
            target.absolutePath
        } catch (t: Throwable) {
            AppLog.w("CABINET", "photo copy failed: ${t.message}")
            null
        }
    }

    fun exportJson(): File {
        val file = store.exportJson(_data.value)
        AppLog.i("CABINET", "data exported to private file ${file.name}")
        return file
    }

    fun logBlankGenerated(blankId: String, droneId: String?, missingCount: Int) {
        AppLog.i("BLANK", "generated blank=$blankId drone=${droneId ?: "-"} missingFields=$missingCount")
    }

    fun addEquipment(record: EquipmentRecord) {
        mutate { it.copy(equipment = it.equipment + record) }
        AppLog.i("EQUIP", "equipment added id=${record.id} kind=${record.kind} name=${record.displayName}")
    }

    fun updateEquipment(record: EquipmentRecord) {
        mutate { d -> d.copy(equipment = d.equipment.map { if (it.id == record.id) record else it }) }
        AppLog.i("EQUIP", "equipment updated id=${record.id} kind=${record.kind} name=${record.displayName}")
    }

    fun deleteEquipment(id: String) {
        mutate { d -> d.copy(equipment = d.equipment.filterNot { it.id == id }) }
        AppLog.i("EQUIP", "equipment deleted id=$id")
    }

    fun priorityDrone(): Drone? = _data.value.drones.firstOrNull { it.priority } ?: _data.value.drones.firstOrNull()

    fun activeDrone(): Drone? {
        val d = _data.value
        return d.drones.firstOrNull { it.id == d.activeDroneId } ?: priorityDrone()
    }

    fun activeConfiguration(): Pair<Drone, DroneConfiguration>? {
        val drone = activeDrone() ?: return null
        val cfg = drone.configurations.firstOrNull { it.id == _data.value.activeConfigurationId } ?: drone.configurations.firstOrNull()
        return if (cfg != null) drone to cfg else null
    }
}
