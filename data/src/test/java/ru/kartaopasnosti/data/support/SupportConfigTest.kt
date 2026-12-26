package ru.kartaopasnosti.data.support

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SupportConfigTest {
    @Test
    fun parsesRequiredUrlAndOptionalDescription() {
        val config = SupportConfigParser.parse(
            """{"support_url":"https://example.org/support","support_text":"  Помочь проекту  "}""",
        )
        assertEquals("https://example.org/support", config.supportUrl)
        assertEquals("Помочь проекту", config.supportText)
    }

    @Test
    fun descriptionIsOptional() {
        val config = SupportConfigParser.parse("""{"support_url":"https://example.org/support"}""")
        assertEquals("https://example.org/support", config.supportUrl)
        assertNull(config.supportText)
    }

    @Test
    fun missingOrInvalidUrlFallsBackToBuiltInConstant() {
        assertEquals(DEFAULT_SUPPORT_URL, SupportConfigParser.parse("""{"support_text":"x"}""").supportUrl)
        assertEquals(DEFAULT_SUPPORT_URL, SupportConfigParser.parse("""{"support_url":""}""").supportUrl)
        assertEquals(DEFAULT_SUPPORT_URL, SupportConfigParser.parse("""{"support_url":"javascript:alert(1)"}""").supportUrl)
        assertEquals(DEFAULT_SUPPORT_URL, SupportConfigParser.parse("not json").supportUrl)
    }

    @Test
    fun configUrlIsSiblingOfSnapshotOnSameDomain() {
        assertEquals(
            "https://user.github.io/repo/config.json",
            supportConfigUrl("https://user.github.io/repo/snapshot.json?v=1"),
        )
        assertNull(supportConfigUrl("not-a-url"))
    }

    @Test
    fun loaderUsesFetchedConfigAndFallsBackOnNetworkFailure() = runTest {
        var requested = ""
        val loader = SupportConfigLoader { url ->
            requested = url
            """{"support_url":"https://example.org/donate","support_text":"Описание"}"""
        }
        val loaded = loader.load("https://user.github.io/repo/snapshot.json")
        assertEquals("https://user.github.io/repo/config.json", requested)
        assertEquals("https://example.org/donate", loaded.supportUrl)
        assertEquals("Описание", loaded.supportText)

        val failing = SupportConfigLoader { throw java.io.IOException("offline") }
        val fallback = failing.load("https://user.github.io/repo/snapshot.json")
        assertEquals(DEFAULT_SUPPORT_URL, fallback.supportUrl)
        assertNull(fallback.supportText)
    }
}
