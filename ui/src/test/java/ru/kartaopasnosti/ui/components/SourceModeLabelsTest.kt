package ru.kartaopasnosti.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test
import ru.kartaopasnosti.data.model.DataSourceMode

class SourceModeLabelsTest {
    @Test
    fun visibleModeNamesAreRussianWhileInternalValuesStayStable() {
        assertEquals("ДЕМО", sourceModeDisplayName(DataSourceMode.DEMO))
        assertEquals("ОНЛАЙН", sourceModeDisplayName(DataSourceMode.REMOTE))
        assertEquals("DEMO", DataSourceMode.DEMO.name)
        assertEquals("REMOTE", DataSourceMode.REMOTE.name)
    }
}
