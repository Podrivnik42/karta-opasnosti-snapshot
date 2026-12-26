package ru.kartaopasnosti.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LegalInfoTextTest {
    @Test
    fun legalTextContainsAllRequiredParagraphsVerbatim() {
        val expected = listOf(
            "Приложение не является официальным источником оповещения о чрезвычайных ситуациях. Информация собирается из открытых мониторинговых каналов и может быть неполной или запаздывающей. При получении угроз действуйте по официальным сигналам МЧС России и региональных органов оповещения.",
            "Ранние сигналы — сообщения открытых источников, не являются официальным оповещением и не заменяют указания экстренных служб. При угрозе — 112.",
            "Приложение разработано для личного и учебного использования в узком кругу. Предоставляется бесплатно «как есть», без гарантий. Коммерческое распространение и продажа запрещены; передавая копию третьему лицу, вы передаёте ему те же условия использования.",
            "Перечисление средств добровольное и безвозмездное, не является оплатой услуг и не даёт никаких преимуществ. Все средства направляются исключительно на развитие проекта. Донаты не возвращаются.",
            "Пожертвования являются безвозмездным дарением (п. 1 ст. 572 ГК РФ). Денежные дары от физических лиц не облагаются НДФЛ в силу п. 18.1 ст. 217 НК РФ независимо от суммы. Встречного предоставления за пожертвование не предусмотрено.",
            "Граница Российской Федерации на карте показана по открытым геоданным (OpenStreetMap) методом составного контура с генерализацией 0,02 градуса. Схематическое изображение, не официальный картографический документ.",
            "Обратная связь: karta.opasnosti@yandex.ru",
        ).joinToString("\n\n")
        assertEquals(expected, LEGAL_INFO_TEXT)
    }

    @Test
    fun dataDelaySectionIsExactAndPlacedAfterLegalBlock() {
        assertEquals("О задержке данных", DATA_DELAY_TITLE)
        assertEquals(
            "Данные обновляются периодически, задержки могут достигать 30 минут. Приложение — про понимание обстановки в целом, а не про решения в реальном времени. Для оповещения о непосредственной угрозе используйте официальные каналы экстренных служб.\n\n" +
                "Скорость ограничена настройкой мониторинговых инструментов: бесплатная версия работает в заданных интервалах с периодической отдачей. Мгновенный режим требует постоянно работающей платной инфраструктуры, которая в бесплатной версии не заложена.",
            DATA_DELAY_TEXT,
        )
        val screen = listOf(
            java.io.File("../ui/src/main/java/ru/kartaopasnosti/ui/settings/LegalInfoBottomSheet.kt"),
            java.io.File("ui/src/main/java/ru/kartaopasnosti/ui/settings/LegalInfoBottomSheet.kt"),
        ).first { it.exists() }.readText()
        assertTrue(screen.indexOf("text = LEGAL_INFO_TEXT") < screen.indexOf("text = DATA_DELAY_TITLE"))
        assertTrue(screen.indexOf("text = DATA_DELAY_TITLE") < screen.indexOf("text = DATA_DELAY_TEXT"))
        assertTrue(screen.indexOf("text = DATA_DELAY_TEXT") < screen.indexOf("Нажмите в любом месте"))
    }

    @Test
    fun licenseAndAuthorshipSectionIsExactAndPlacedAfterDataDelay() {
        assertEquals("Лицензия и авторство", LICENSE_TITLE)
        assertEquals(
            "Код и справочники распространяются по лицензии MIT. © 2026 ИНФОРМ БЮРО. Автор — «Турист».",
            LICENSE_TEXT,
        )
        val screen = listOf(
            java.io.File("../ui/src/main/java/ru/kartaopasnosti/ui/settings/LegalInfoBottomSheet.kt"),
            java.io.File("ui/src/main/java/ru/kartaopasnosti/ui/settings/LegalInfoBottomSheet.kt"),
        ).first { it.exists() }.readText()
        assertTrue(screen.indexOf("text = DATA_DELAY_TEXT") < screen.indexOf("text = LICENSE_TITLE"))
        assertTrue(screen.indexOf("text = LICENSE_TITLE") < screen.indexOf("text = LICENSE_TEXT"))
        assertTrue(screen.indexOf("text = LICENSE_TEXT") < screen.indexOf("Нажмите в любом месте"))
    }
}
