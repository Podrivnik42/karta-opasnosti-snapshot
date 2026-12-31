package ru.kartaopasnosti.ui.monitoring

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationIconAuditTest {
    private fun projectFile(relative: String): File =
        listOf(File("../$relative"), File(relative)).firstOrNull { it.exists() }
            ?: error("Не найден $relative")

    private fun productionSources(): List<File> = listOf("ui", "app", "data").flatMap { module ->
        projectFile("$module/src/main/java").walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
    }

    @Test
    fun everyNotificationUsesOnlyMonochromeStrazhSmallIconAndNoLargeIcon() {
        val sources = productionSources()
        val smallIcons = sources.flatMap { file ->
            Regex("""setSmallIcon\(([^)]+)\)""").findAll(file.readText()).map { file to it.groupValues[1] }.toList()
        }
        assertEquals(2, smallIcons.size)
        assertTrue(smallIcons.all { it.second == "R.drawable.ic_stat_monitoring" })
        assertEquals(
            setOf("MonitoringService.kt", "ReleaseNotificationWorker.kt"),
            smallIcons.map { it.first.name }.toSet(),
        )
        assertTrue(sources.none { it.readText().contains("setLargeIcon") })
        assertTrue(sources.none { it.readText().contains("NotificationCompat") })
    }

    @Test
    fun notificationResourceIsWhiteEvenOddStrazhAndNoRadarAssetsRemain() {
        val vector = projectFile("ui/src/main/res/drawable/ic_stat_monitoring.xml").readText()
        assertTrue(vector.contains("""android:fillColor="#FFFFFFFF""""))
        assertTrue(vector.contains("""android:fillType="evenOdd""""))
        assertTrue(vector.contains("M12,1.8"))
        assertTrue(vector.contains("Страж"))
        val uiRes = projectFile("ui/src/main/res").walkTopDown().filter { it.isFile }.toList()
        assertTrue(uiRes.none { it.name.contains("radar", ignoreCase = true) })
        assertEquals(setOf("ic_stat_monitoring.xml", "brand_logo.png"), uiRes.map { it.name }.toSet())
        val brand = projectFile("ui/src/main/res/drawable-nodpi/brand_logo.png")
        val png = brand.readBytes()
        assertEquals("PNG signature", byteArrayOf(-119, 80, 78, 71, 13, 10, 26, 10).toList(), png.copyOfRange(0, 8).toList())
        fun intAt(offset: Int): Int = ((png[offset].toInt() and 0xFF) shl 24) or
            ((png[offset + 1].toInt() and 0xFF) shl 16) or
            ((png[offset + 2].toInt() and 0xFF) shl 8) or (png[offset + 3].toInt() and 0xFF)
        assertEquals(256, intAt(16))
        assertEquals(256, intAt(20))
        assertEquals("truecolor RGB PNG", 2, png[25].toInt() and 0xFF)
        val appDrawable = File("../app/src/main/res/drawable")
        assertTrue(appDrawable.listFiles().orEmpty().isEmpty())
    }

    @Test
    fun headerBrandMarkUsesFullColorBrandLogoAndNoRadarPrimitives() {
        val source = projectFile("ui/src/main/java/ru/kartaopasnosti/ui/components/Header.kt").readText()
        assertTrue(source.contains("painterResource(R.drawable.brand_logo)"))
        assertTrue(!source.contains("painterResource(R.drawable.ic_stat_monitoring)"))
        assertTrue(source.contains("Знак ИНФОРМ БЮРО"))
        assertTrue(!source.contains("drawCircle("))
        assertTrue(!source.contains("drawLine("))
        assertTrue(!source.contains("ImageVector.Builder"))
    }

    @Test
    fun emptyFeedUsesSameFullColorBrandLogoWithDimming() {
        val source = projectFile("ui/src/main/java/ru/kartaopasnosti/ui/components/EventFeed.kt").readText()
        val start = source.indexOf("private fun EmptyFeed(freshness: String?)")
        assertTrue(start >= 0)
        val block = source.substring(start, minOf(source.length, start + 1800))
        assertTrue(block.contains("painterResource(R.drawable.brand_logo)"))
        assertTrue(block.contains("alpha(0.8f)"))
        assertTrue(block.contains("Знак ИНФОРМ БЮРО"))
        assertTrue(!block.contains("R.drawable.ic_stat_monitoring"))
        assertTrue(!block.contains("drawCircle("))
        assertTrue(!block.contains("drawLine("))
        assertTrue(!source.contains("drawCircle("))
    }
}
