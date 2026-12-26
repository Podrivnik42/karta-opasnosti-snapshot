package ru.kartaopasnosti.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FeedbackTest {
    @Test
    fun feedbackUsesOnlyRequiredEmailAndDefaultSubject() {
        assertEquals("karta.opasnosti@yandex.ru", FEEDBACK_EMAIL)
        assertEquals("ИНФОРМ БЮРО: обратная связь", FEEDBACK_SUBJECT)
    }

    @Test
    fun legalTextContainsFeedbackLine() {
        assertTrue(LEGAL_INFO_TEXT.endsWith("Обратная связь: $FEEDBACK_EMAIL"))
    }

    @Test
    fun logAttachmentDraftUsesRequiredAddressAndVersionSubject() {
        val draft = feedbackLogDraft(
            versionName = "0.9.9",
            versionCode = 27L,
            attachmentUri = "content://ru.kartaopasnosti.app.fileprovider/logs/karta-opasnosti-log.txt",
        )
        assertEquals("karta.opasnosti@yandex.ru", draft.recipient)
        assertEquals("Лог ИНФОРМ БЮРО v0.9.9 (code 27)", draft.subject)
        assertEquals(
            "content://ru.kartaopasnosti.app.fileprovider/logs/karta-opasnosti-log.txt",
            draft.attachmentUri,
        )
    }

    @Test
    fun logFileProviderAuthorityMatchesManifestAuthority() {
        assertEquals("ru.kartaopasnosti.app.fileprovider", logFileProviderAuthority("ru.kartaopasnosti.app"))
    }
}
