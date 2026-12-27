package ru.kartaopasnosti.ui.statistics

import java.io.File
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.kartaopasnosti.data.model.Corroboration
import ru.kartaopasnosti.data.model.CorroborationStrength

class StatisticsExportTest {
    private val now = Instant.parse("2026-12-27T12:00:00Z").toEpochMilli()
    private val hour = 3_600_000L
    private fun src(path: String): String =
        listOf(File(path), File("ui/$path")).first { it.exists() }.readText(Charsets.UTF_8)

    private fun record(
        at: Long = now - hour,
        kind: String = "ALERT",
        region: String = "RU-BEL",
        place: String? = "Белгород",
        zone: String? = "0-100",
        distance: Double? = 31.41,
    ) = StatisticsRecord(
        received_at = at, activated_at = "2026-12-27T10:00:00Z", region_code = region,
        kind = kind, danger_type = "DRONE", place = place, source = "тестовый источник",
        flag = "fresh", border_distance_km = distance, border_zone = zone,
        latitude = 50.5956, longitude = 36.5873,
        corroboration = Corroboration(listOf("primary"), CorroborationStrength.WEAK),
    )

    @Test
    fun csvHasBomSemicolonsAllColumnsNskIsoAndStatuses() {
        val rows = listOf(
            record(place = "Белгород; \"центр\""),
            record(at = now - 2 * hour, kind = "ALL_CLEAR", place = null, zone = null, distance = null),
        )
        val csv = StatisticsExportGenerator.journalCsv(rows)
        assertTrue("UTF-8 BOM", csv.startsWith("\uFEFF"))
        val lines = csv.removePrefix("\uFEFF").trimEnd().split("\r\n")
        assertEquals("# Расстояния считаются от границы с Украиной", lines[0])
        assertTrue(lines[1].startsWith("Время (ISO, НСК);Тип опасности;Регион;Населённый пункт;Широта;Долгота;Расстояние до границы с Украиной, км;Зона;Корроборация;Источник;Статус"))
        assertTrue("ISO со смещением НСК", lines[2].contains("2026-12-27T18:00:00+07:00"))
        assertTrue(lines[2].contains("Белгородская область"))
        assertTrue("точка с ; и кавычками экранируется", lines[2].contains("\"Белгород; \"\"центр\"\"\""))
        assertTrue(lines[2].contains("31.41"))
        assertTrue(lines[2].contains("0-100"))
        assertTrue(lines[2].contains("ЧАСТИЧНО ПОДТВЕРЖДЕНО"))
        assertTrue(lines[2].endsWith(";сработка"))
        assertTrue(lines[3].endsWith(";отбой"))
    }

    @Test
    fun emptyJournalIsHeaderOnlyBomAndEmptySummaryHasZeros() {
        val csv = StatisticsExportGenerator.journalCsv(emptyList())
        assertTrue(csv.startsWith("\uFEFF"))
        assertEquals(2, csv.removePrefix("\uFEFF").trimEnd().split("\r\n").size)
        val summary = StatisticsExportGenerator.summary(StatisticsExportInput(now = now, records = emptyList()))
        assertTrue(summary.contains("Записей в журнале: 0"))
        assertTrue(summary.contains("Расстояния считаются от границы с Украиной"))
        assertTrue(summary.contains("Сработок: 0"))
        assertTrue(summary.contains("Отбоев: 0"))
        assertTrue(summary.contains("0–100 км: 24 ч — 0; 48 ч — 0"))
        assertTrue(summary.contains("Более 1000 км: 24 ч — 0; 48 ч — 0"))
        assertTrue(summary.contains("24 ч: сигналов 0; подтверждено офиц. 0 (0,0%)"))
    }

    @Test
    fun summaryContainsAllVisibleNumbersAndFilenamesUseRequiredPattern() {
        val rows = listOf(
            record(place = "Белгород"),
            record(at = now - 2 * hour, place = "Старый Оскол", zone = "100-500", distance = 120.0),
            record(at = now - 30 * hour, place = "Мирный", zone = ">1000", distance = 1104.4),
            record(at = now - 3 * hour, kind = "ALL_CLEAR"),
        )
        val summary = StatisticsExportGenerator.summary(
            StatisticsExportInput(
                now = now, records = rows, periodHours = 24, activeTabTitle = "Выбранные регионы",
                selectedRegionCodes = listOf("RU-BEL"),
            ),
        )
        assertTrue(summary.contains("ПЕРИОД 24 Ч"))
        assertTrue(summary.contains("ПЕРИОД 48 Ч"))
        assertTrue(summary.contains("Сработок:"))
        assertTrue(summary.contains("Пиковый час:"))
        assertTrue(summary.contains("Территорий-участников:"))
        assertTrue(summary.contains("Топ-5 населённых пунктов"))
        assertTrue(summary.contains("Белгород"))
        assertTrue(summary.contains("0–100 км: 24 ч — 1; 48 ч — 1"))
        assertTrue(summary.contains("100–500 км: 24 ч — 1; 48 ч — 1"))
        assertTrue(summary.contains("Более 1000 км: 24 ч — 0; 48 ч — 1"))
        assertTrue(summary.contains("РАННИЙ СЛОЙ"))
        assertTrue(summary.contains("подтверждено офиц."))
        assertEquals("karta-statistika-svodka_2026-12-27_19-00.txt", StatisticsExportGenerator.summaryFileName(now))
        assertEquals("karta-statistika-zhurnal_2026-12-27_19-00.csv", StatisticsExportGenerator.journalFileName(now))
    }

    @Test
    fun shareUsesFileProviderCacheAndCleansTempFiles() {
        val files = src("src/main/java/ru/kartaopasnosti/ui/statistics/StatisticsExportFiles.kt")
        val screen = src("src/main/java/ru/kartaopasnosti/ui/statistics/StatisticsScreen.kt")
        val xml = src("../app/src/main/res/xml/file_paths.xml")
        assertTrue(files.contains("FileProvider.getUriForFile"))
        assertTrue(files.contains("Intent.ACTION_SEND_MULTIPLE"))
        assertTrue(files.contains("Intent.ACTION_SEND"))
        assertTrue(files.contains("Intent.EXTRA_STREAM"))
        assertTrue(files.contains("FLAG_GRANT_READ_URI_PERMISSION"))
        assertTrue(files.contains("context.cacheDir"))
        assertTrue(files.contains("cleanupStatisticsExportDirectory"))
        assertTrue(xml.contains("cache-path") && xml.contains("statistics-export/"))
        assertTrue(screen.contains("ВЫГРУЗИТЬ СТАТИСТИКУ"))
        assertTrue(screen.contains("Сводка (TXT)"))
        assertTrue(screen.contains("Журнал (CSV)"))
        assertTrue(screen.contains("Оба файла"))
        assertTrue(screen.contains("cleanupStatisticsExportDirectory(exportDirectory)"))
        assertTrue(screen.contains("rememberLauncherForActivityResult"))
        assertTrue(screen.contains("DisposableEffect(context)"))
        val dir = File(File(".").absoluteFile.parentFile ?: File("."), ".tooling/statistics-export-test")
        // Используем заведомо локальную папку внутри workspace, без Android Context.
        val local = listOf(File(".tooling/statistics-export-test"), File("../.tooling/statistics-export-test")).first { it.parentFile?.exists() == true }
        local.deleteRecursively(); local.mkdirs()
        File(local, "a.txt").writeText("x")
        File(local, "b.csv").writeText("y")
        assertTrue(cleanupStatisticsExportDirectory(local))
        assertTrue(!File(local, "a.txt").exists() && !File(local, "b.csv").exists())
        local.deleteRecursively(); dir.deleteRecursively()
    }

    @Test
    fun exportHasNoPersonalDataOrEmailAndNoAutoSend() {
        val files = src("src/main/java/ru/kartaopasnosti/ui/statistics/StatisticsExportFiles.kt")
        val generator = src("src/main/java/ru/kartaopasnosti/ui/statistics/StatisticsExportGenerator.kt")
        assertFalse("приложение само письма не отправляет", files.contains("ACTION_SENDTO") || files.contains("mailto:"))
        assertFalse("нет email пользователя в генераторе", generator.contains("@") && generator.contains("gmail"))
        val summary = StatisticsExportGenerator.summary(StatisticsExportInput(now = now, records = emptyList()))
        assertFalse(summary.contains("/storage/") || summary.contains("cacheDir") || summary.contains("karta.opasnosti@yandex.ru"))
    }
}
