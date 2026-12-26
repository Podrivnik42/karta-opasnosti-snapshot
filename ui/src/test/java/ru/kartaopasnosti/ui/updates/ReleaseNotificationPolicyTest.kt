package ru.kartaopasnosti.ui.updates

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReleaseNotificationPolicyTest {
    private class MemoryStore(
        override var notificationsEnabled: Boolean = true,
        override var proposedForCode: Int? = null,
    ) : ReleaseNotificationStore

    private fun release(code: Int?, notes: String = "Новая версия\ncode=${code ?: 0}") = UpdateRelease(
        tagName = "v0.10.${code ?: 0}",
        code = code,
        downloadUrl = "https://github.com/Podrivnik42/karta-opasnosti-snapshot/releases/download/x/k.apk",
        sizeBytes = 1L,
        digest = null,
        notes = notes,
    )

    @Test fun notShownWhenProposedForCodeAlreadyEqualsReleaseCode() {
        val store = MemoryStore(proposedForCode = 46)
        assertFalse(ReleaseNotificationPolicy(store, currentCode = 45).shouldNotify(release(46)))
    }

    @Test fun shownWhenCodeHigherThanCurrentAndFlagEmpty() {
        val store = MemoryStore()
        assertTrue(ReleaseNotificationPolicy(store, currentCode = 45).shouldNotify(release(46)))
        assertFalse("Установленный release 45 сам себе не показывается", ReleaseNotificationPolicy(store, 45).shouldNotify(release(45)))
    }

    @Test fun disabledFlagStopsBothCheckAndNotification() {
        val store = MemoryStore(notificationsEnabled = false)
        val policy = ReleaseNotificationPolicy(store, currentCode = 45)
        assertFalse(policy.shouldCheck())
        assertFalse(policy.shouldNotify(release(46)))
    }

    @Test fun notesForV01015WithCode45AreParsedForDecision() {
        val notes = "Уведомления о новых релизах и раздел о задержке данных\nКоннектор не изменён.\ncode=45"
        assertEquals(45, parseReleaseCode(notes))
        val parsed = parseLatestRelease(
            """{"tag_name":"v0.10.15","body":"Уведомления о новых релизах и раздел о задержке данных\ncode=45","assets":[{"browser_download_url":"https://github.com/Podrivnik42/karta-opasnosti-snapshot/releases/download/v0.10.15/karta.apk","size":1,"digest":null}]}""",
        )
        assertEquals(45, parsed.code)
        assertTrue(ReleaseNotificationPolicy(MemoryStore(), currentCode = 44).shouldNotify(parsed))
        assertFalse(ReleaseNotificationPolicy(MemoryStore(), currentCode = 45).shouldNotify(parsed))
    }

    @Test fun proposedCodePersistsBetweenPolicyInstancesAndDoesNotBlockFutureRelease() {
        val persistentStore = MemoryStore()
        val first = ReleaseNotificationPolicy(persistentStore, currentCode = 45)
        assertTrue(first.shouldNotify(release(46)))
        first.onShown(46)
        assertEquals(46, persistentStore.proposedForCode)
        val afterRestart = ReleaseNotificationPolicy(persistentStore, currentCode = 45)
        assertFalse(afterRestart.shouldNotify(release(46)))
        assertTrue("Более новый code 47 не блокируется старым флагом 46", afterRestart.shouldNotify(release(47)))
        val installedNew = ReleaseNotificationPolicy(persistentStore, currentCode = 47)
        assertTrue("После установки 47 будущий 48 снова показывается", installedNew.shouldNotify(release(48)))
    }

    @Test fun notificationTextUsesFirstLineAndTruncatesTo120Chars() {
        val notes = "\n  Уведомления о новых релизах ИНФОРМ БЮРО и исправления\ncode=45"
        assertEquals("Уведомления о новых релизах ИНФОРМ БЮРО и исправления", releaseNotificationText(notes))
        val long = "А".repeat(200)
        assertEquals(120, releaseNotificationText(long).length)
    }
}
