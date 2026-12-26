package ru.kartaopasnosti.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class AppVersionTest {
    @Test
    fun labelUsesVersionNameAndVersionCodeFromArguments() {
        assertEquals("Версия 0.10.6 (сборка 36)", appVersionLabel("0.10.6", 36))
        assertEquals("Версия 9.8.7 (сборка 123)", appVersionLabel("9.8.7", 123))
    }
}
