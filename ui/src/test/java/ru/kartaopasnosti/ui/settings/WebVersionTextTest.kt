package ru.kartaopasnosti.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.URLDecoder

class WebVersionTextTest {
    @Test fun canonicalUrlIsSinglePagesPanelAddress() {
        assertEquals("https://podrivnik42.github.io/karta-opasnosti-snapshot/panel-v02.html", WEB_VERSION_URL)
        assertEquals(WEB_VERSION_URL, clipboardWebVersionText())
    }

    @Test fun exactSubjectGreetingUrlThreeLinesAndSignature() {
        assertEquals("Карта опасности — веб-версия (ИНФОРМ БЮРО)", WEB_VERSION_SUBJECT)
        assertEquals(
            "Здравствуйте!\n\n" +
                "https://podrivnik42.github.io/karta-opasnosti-snapshot/panel-v02.html\n\n" +
                "Открой ссылку в браузере на телефоне или ПК.\n\n" +
                "На ПК можно развернуть на весь экран клавишей F11.\n\n" +
                "Можно добавить на главный экран/на рабочий стол — значок всегда актуальный.\n\n" +
                "Отправлено из приложения Карта опасности",
            webVersionEmailBody(),
        )
        assertTrue(WEB_VERSION_INSTRUCTION_2.contains("F11"))
        assertEquals(1, Regex(Regex.escape(WEB_VERSION_URL)).findAll(webVersionEmailBody()).count())
    }

    @Test fun mailtoWithoutRecipientIsPrimary() {
        val raw = webVersionMailtoString()
        assertTrue(raw.startsWith("mailto:?subject="))
        val query = raw.substringAfter("?")
        assertEquals(WEB_VERSION_SUBJECT, URLDecoder.decode(query.substringAfter("subject=").substringBefore("&body="), "UTF-8").replace("+", " "))
        val body = URLDecoder.decode(query.substringAfter("&body="), "UTF-8").replace("+", " ")
        assertEquals(webVersionEmailBody(), body)
    }

    @Test fun rememberedRecipientIsEncodedInMailto() {
        val raw = webVersionMailtoString(" user+tag@example.org ")
        assertTrue(raw.startsWith("mailto:user%2Btag%40example.org?subject="))
        assertTrue(raw.contains("&body="))
    }

    @Test fun recipientsLatestFirstDeduplicatedMaxThree() {
        var h = emptyList<String>()
        h = rememberRecipient(h, "one@example.org")
        h = rememberRecipient(h, "two@example.org")
        h = rememberRecipient(h, "three@example.org")
        h = rememberRecipient(h, "four@example.org")
        assertEquals(listOf("four@example.org", "three@example.org", "two@example.org"), h)
        h = rememberRecipient(h, " THREE@example.org ")
        assertEquals(listOf("THREE@example.org", "four@example.org", "two@example.org"), h)
        assertFalse(rememberRecipient(h, "not-an-address").first() == "not-an-address")
        assertEquals(listOf("four@example.org", "two@example.org"), forgetRecipient(h, "three@example.org"))
    }
}
