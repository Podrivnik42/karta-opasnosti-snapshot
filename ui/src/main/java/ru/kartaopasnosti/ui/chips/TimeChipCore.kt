package ru.kartaopasnosti.ui.chips

import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

data class TimeZoneOption(
    val id: String,
    val name: String,
    val label: String,
    val offsetMinutes: Int,
)

/** Расчёт двух строк часа: Москва UTC+3 и настраиваемый пояс (по умолчанию НСК UTC+7). */
object TimeChipCore {
    val moscow = TimeZoneOption("Europe/Moscow", "Москва", "МСК", 180)
    val zones = listOf(
        TimeZoneOption("Asia/Kaliningrad", "Калининград", "КЛД", 120),
        moscow,
        TimeZoneOption("Europe/Samara", "Самара", "САМ", 240),
        TimeZoneOption("Asia/Yekaterinburg", "Екатеринбург", "ЕКБ", 300),
        TimeZoneOption("Asia/Omsk", "Омск", "ОМСК", 360),
        TimeZoneOption("Asia/Novosibirsk", "Новосибирск", "НСК", 420),
        TimeZoneOption("Asia/Krasnoyarsk", "Красноярск", "КРСК", 420),
        TimeZoneOption("Asia/Irkutsk", "Иркутск", "ИРК", 480),
        TimeZoneOption("Asia/Yakutsk", "Якутск", "ЯК", 540),
        TimeZoneOption("Asia/Vladivostok", "Владивосток", "ВЛД", 600),
        TimeZoneOption("Asia/Magadan", "Магадан", "МАГ", 660),
        TimeZoneOption("Asia/Sakhalin", "Сахалин", "САХ", 660),
        TimeZoneOption("Asia/Kamchatka", "Камчатка", "ПКТ", 720),
        TimeZoneOption("Asia/Anadyr", "Анадырь", "АНД", 720),
    )
    val defaultZone: TimeZoneOption = zones.first { it.id == "Asia/Novosibirsk" }

    data class Parts(val date: String, val time: String)

    private val DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd")
    private val TIME = DateTimeFormatter.ofPattern("HH:mm:ss")

    fun partsAt(epochMillis: Long, offsetMinutes: Int): Parts {
        val offset = ZoneOffset.ofTotalSeconds(offsetMinutes * 60)
        val value = Instant.ofEpochMilli(epochMillis).atOffset(offset)
        return Parts(value.format(DATE), value.format(TIME))
    }

    fun formatOffset(offsetMinutes: Int): String {
        val sign = if (offsetMinutes < 0) "-" else "+"
        val abs = kotlin.math.abs(offsetMinutes)
        val hours = abs / 60
        val minutes = abs % 60
        return "UTC$sign$hours" + if (minutes != 0) ":" + minutes.toString().padStart(2, '0') else ""
    }
}
