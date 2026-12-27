package ru.kartaopasnosti.data.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import ru.kartaopasnosti.data.model.DataSourceMode

class AppSettingsTest {
    @Test
    fun defaultsMatchRequirements() {
        val defaults = AppSettings()
        assertEquals(DataSourceMode.REMOTE, defaults.sourceMode)
        assertEquals(30, defaults.pollIntervalSeconds)
        assertEquals(true, defaults.autoZoomEnabled)
        assertEquals(
            "https://podrivnik42.github.io/karta-opasnosti-snapshot/snapshot_v2.json",
            defaults.remoteUrl,
        )
        assertEquals(AppSettings.DEFAULT_REMOTE_URL, defaults.remoteUrl)
        assertEquals(false, defaults.earlySignalsEnabled)
        assertEquals(true, defaults.earlySoundEnabled)
    }

    @Test
    fun pollIntervalIsClamped() {
        assertEquals(5, AppSettings(pollIntervalSeconds = -100).normalizedPollIntervalSeconds)
        assertEquals(300, AppSettings(pollIntervalSeconds = 9999).normalizedPollIntervalSeconds)
        assertEquals(45, AppSettings(pollIntervalSeconds = 45).normalizedPollIntervalSeconds)
    }

    @Test
    fun connectionKeyChangesOnlyForSourceParametersNotForAutoZoom() {
        val base = AppSettings(sourceMode = DataSourceMode.REMOTE)
        val same = base.copy(autoZoomEnabled = false)
        val otherPoll = base.copy(pollIntervalSeconds = 60)
        val otherUrl = base.copy(remoteUrl = "https://example.org/other.json")

        assertEquals(base.connectionKey, same.connectionKey)
        assertEquals(base.connectionKey, base.copy(earlySignalsEnabled = true, earlySoundEnabled = false).connectionKey)
        assertNotEquals(base.connectionKey, otherPoll.connectionKey)
        assertNotEquals(base.connectionKey, otherUrl.connectionKey)
        assertNotEquals(base.connectionKey, base.copy(sourceMode = DataSourceMode.DEMO).connectionKey)
    }

    @Test
    fun existingUserRemoteUrlTakesPriorityOverDefault() {
        val custom = "https://example.org/private-feed.json"
        val configured = AppSettings(sourceMode = DataSourceMode.REMOTE, remoteUrl = custom)
        assertEquals(custom, configured.remoteUrl)
        assertNotEquals(AppSettings.DEFAULT_REMOTE_URL, configured.remoteUrl)
        assertEquals(custom, configured.connectionKey.url)
    }

    @Test
    fun legacyDefaultUrlMigratesToSnapshotV2ButCustomUrlIsPreserved() {
        assertEquals(AppSettings.DEFAULT_REMOTE_URL, resolveSavedRemoteUrl(null))
        assertEquals(AppSettings.DEFAULT_REMOTE_URL, resolveSavedRemoteUrl(AppSettings.LEGACY_DEFAULT_REMOTE_URL))
        assertEquals(
            "https://example.org/legacy.json",
            resolveSavedRemoteUrl("https://example.org/legacy.json"),
        )
    }

    @Test
    fun firstInstallDefaultsToRemoteButExplicitlySavedDemoIsPreserved() {
        assertEquals(DataSourceMode.REMOTE, resolveSourceMode(null))
        assertEquals(DataSourceMode.REMOTE, AppSettings().sourceMode)
        assertEquals("Явно сохранённый пользователем DEMO не перезаписывается дефолтом", DataSourceMode.DEMO, resolveSourceMode("DEMO"))
        assertEquals(DataSourceMode.REMOTE, resolveSourceMode("REMOTE"))
        assertEquals("DEMO остаётся доступным явным переключением", DataSourceMode.DEMO, AppSettings(sourceMode = DataSourceMode.DEMO).sourceMode)
    }
}
