package ru.kartaopasnosti.ui.updates

import java.io.File
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateManifestTest {
    private val sha = "1213471a93b7f898502a1ffbf02dcd82532f751e83919fe698708145b9314f20"
    private val json = """{"code":53,"versionName":"0.10.23","url":"https://github.com/Podrivnik42/karta-opasnosti-snapshot/releases/download/v0.10.23/karta-opasnosti_v23_2026-12-25.apk","sha256":"$sha","size_bytes":2710364,"notes":"Изменения\ncode=53"}"""

    @Test fun parsesPagesManifestSchema() {
        val r = parseUpdateManifest(json)
        assertEquals(53, r.code)
        assertEquals("v0.10.23", r.tagName)
        assertEquals("https://github.com/Podrivnik42/karta-opasnosti-snapshot/releases/download/v0.10.23/karta-opasnosti_v23_2026-12-25.apk", r.downloadUrl)
        assertEquals("sha256:$sha", r.digest)
        assertEquals(2710364L, r.sizeBytes)
        assertEquals("Изменения\ncode=53", r.notes)
        assertTrue(isUpdateAvailable(r, 50))
        assertFalse(isUpdateAvailable(r, 53))
    }

    @Test fun manifestFailureFallsBackToApiAndSuccessDoesNotCallApi() {
        val api = UpdateRelease("v0.10.22", 52, "https://github.com/Podrivnik42/karta-opasnosti-snapshot/releases/download/v0.10.22/a.apk", 10, "sha256:$sha", "")
        var fallbackCalls = 0
        val fallback = loadLatestWithFallback(manifest = { throw IOException("HTTP 404") }, apiFallback = { fallbackCalls++; api })
        assertEquals(api, fallback)
        assertEquals(1, fallbackCalls)
        var manifestCalls = 0
        val primary = loadLatestWithFallback(manifest = { manifestCalls++; parseUpdateManifest(json) }, apiFallback = { error("API не должен вызываться") })
        assertEquals(53, primary.code)
        assertEquals(1, manifestCalls)
        assertTrue(UPDATE_MANIFEST_URL.startsWith("https://podrivnik42.github.io/") && UPDATE_MANIFEST_URL.endsWith("/latest.json"))
    }

    @Test fun manifestDigestValidatesDownloadedApk() {
        val f = File.createTempFile("manifest-apk", ".apk")
        try {
            f.writeBytes(byteArrayOf(1, 2, 3, 4, 5))
            val goodHex = sha256Hex(f)
            val parsed = parseUpdateManifest(json.replace(sha, goodHex))
            assertTrue(verifyApkSha256(f, parsed.digest))
            f.writeBytes(byteArrayOf(1, 2, 3, 4, 6))
            assertFalse("Подмена APK отклоняется по sha256 из latest.json", verifyApkSha256(f, parsed.digest))
        } finally { f.delete() }
    }
}
