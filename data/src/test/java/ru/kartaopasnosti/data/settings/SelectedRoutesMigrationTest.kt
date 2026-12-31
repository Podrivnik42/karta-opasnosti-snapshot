package ru.kartaopasnosti.data.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** TZ-CONT-0129: мультивыбор трасс и мягкая миграция старого одиночного ключа. */
class SelectedRoutesMigrationTest {
    @Test
    fun legacySingleRouteMigratesToList() {
        assertEquals(listOf("Р-158"), resolveSelectedRouteRefs(null, " Р-158 ", hasMultiKey = false))
        assertEquals(emptyList<String>(), resolveSelectedRouteRefs(null, null, hasMultiKey = false))
        assertEquals(emptyList<String>(), resolveSelectedRouteRefs(null, "   ", hasMultiKey = false))
    }

    @Test
    fun newKeyWinsEvenWhenItIsEmpty() {
        assertTrue(resolveSelectedRouteRefs("", "Р-158", hasMultiKey = true).isEmpty())
        assertEquals(
            listOf("М-4", "Р-158"),
            resolveSelectedRouteRefs(" М-4 , Р-158 ,М-4", "Р-158", hasMultiKey = true),
        )
    }

    @Test
    fun encodeKeepsOrderDeduplicatesAndDropsBlanks() {
        assertEquals("М-4,Р-158", encodeSelectedRouteRefs(listOf(" М-4 ", "Р-158", "М-4", "  ")))
        assertEquals(listOf("А-106", "М-4"), parseSelectedRouteRefs("А-106, М-4, А-106,"))
    }
}
