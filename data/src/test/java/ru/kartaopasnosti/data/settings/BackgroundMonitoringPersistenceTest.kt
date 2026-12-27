package ru.kartaopasnosti.data.settings

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackgroundMonitoringPersistenceTest {
    @Test
    fun defaultAppliesOnlyWhenKeyIsAbsentAndStoredValueSurvivesUpgrade() {
        assertFalse(resolveBackgroundMonitoring(stored = null, hasKey = false))
        assertTrue(resolveBackgroundMonitoring(stored = true, hasKey = true))
        // Явно выключенный пользователем фон не перезатирается дефолтом при обновлении APK.
        assertFalse(resolveBackgroundMonitoring(stored = false, hasKey = true))
    }

    @Test
    fun dataStoreMappingUsesKeyPresenceNotUnconditionalDefault() {
        val source = listOf(
            File("src/main/java/ru/kartaopasnosti/data/settings/UserPreferencesRepository.kt"),
            File("data/src/main/java/ru/kartaopasnosti/data/settings/UserPreferencesRepository.kt"),
        ).first { it.exists() }.readText(Charsets.UTF_8)
        assertTrue(source.contains("resolveBackgroundMonitoring("))
        assertTrue(source.contains("hasKey = prefs.contains(BACKGROUND_MONITORING_KEY)"))
        assertTrue(source.contains("setBackgroundMonitoringEnabled"))
        assertFalse("дефолт не должен применяться поверх существующего ключа", source.contains("BACKGROUND_MONITORING_KEY] ?: false"))
    }
}
