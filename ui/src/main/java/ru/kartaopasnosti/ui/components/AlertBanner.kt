package ru.kartaopasnosti.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.kartaopasnosti.data.model.DangerEvent
import ru.kartaopasnosti.data.model.DangerLevel
import ru.kartaopasnosti.data.model.DangerType
import ru.kartaopasnosti.data.model.EarlySignal
import ru.kartaopasnosti.ui.ALERT_BANNER_ALPHA

/**
 * Событийная верхняя плашка v0.8. Показывает только самое новое событие ALERT:
 * выскакивает при его появлении, держится 10 секунд (таймером управляет
 * ThreatBannerController) и плавно сворачивается, когда event становится null.
 * Карусели и счётчика очереди нет. Градиент, иконка и текст зависят от типа и уровня.
 */
@Composable
fun AlertBannerHost(
    event: DangerEvent?,
    cityName: String? = null,
    modifier: Modifier = Modifier,
) {
    // Сохраняем последнее событие, чтобы содержимое не исчезало мгновенно во время анимации сворачивания.
    var lastShownEvent by remember { mutableStateOf<DangerEvent?>(null) }
    var lastShownCityName by remember { mutableStateOf<String?>(null) }
    SideEffect {
        if (event != null) {
            lastShownEvent = event
            lastShownCityName = cityName
        }
    }
    val displayed = event ?: lastShownEvent
    val displayedCityName = if (event != null) cityName else lastShownCityName

    AnimatedVisibility(
        visible = event != null,
        enter = fadeIn(tween(220)) +
            expandVertically(tween(300), expandFrom = Alignment.Top) +
            slideInVertically(tween(300)) { -it / 3 },
        exit = fadeOut(tween(220)) +
            shrinkVertically(tween(300), shrinkTowards = Alignment.Top) +
            slideOutVertically(tween(300)) { -it / 4 },
        modifier = modifier,
    ) {
        if (displayed != null) {
            AlertBannerContent(event = displayed, cityName = displayedCityName)
        }
    }
}

/**
 * Ранняя on-screen плашка. Геометрия/позиция/типографика — тот же BannerCard,
 * что у боевого AlertBannerHost; родитель задаёт ту же фиксированную ширину
 * блока (не fillMaxWidth экрана). Отдельный planned-таймер ведёт
 * EarlyBannerController; TTL 15 минут к этой плашке отношения не имеет.
 */
@Composable
fun EarlyAlertBannerHost(
    signal: EarlySignal?,
    modifier: Modifier = Modifier,
) {
    var lastShownSignal by remember { mutableStateOf<EarlySignal?>(null) }
    SideEffect {
        if (signal != null) lastShownSignal = signal
    }
    val displayed = signal ?: lastShownSignal
    AnimatedVisibility(
        visible = signal != null,
        enter = fadeIn(tween(220)) +
            expandVertically(tween(300), expandFrom = Alignment.Top) +
            slideInVertically(tween(300)) { -it / 3 },
        exit = fadeOut(tween(220)) +
            shrinkVertically(tween(300), shrinkTowards = Alignment.Top) +
            slideOutVertically(tween(300)) { -it / 4 },
        modifier = modifier,
    ) {
        if (displayed != null) EarlyAlertBannerContent(signal = displayed)
    }
}

internal fun earlyAlertBannerTitle(signal: EarlySignal): String {
    val place = signal.place?.trim()?.takeIf { it.isNotEmpty() }
    val prefix = if (!place.isNullOrBlank() && !place.equals(signal.regionName.trim(), ignoreCase = true)) {
        "$place — ${signal.regionName}"
    } else {
        signal.regionName
    }
    return "⚡ $prefix: ${signal.type.displayTitle}"
}

internal fun earlyAlertBannerCaption(signal: EarlySignal): String =
    "РАННИЙ СИГНАЛ · НЕПОДТВЕРЖДЕНО · ${if (signal.confident) "УВЕРЕННЫЙ" else "СЛАБЫЙ"}"

@Composable
private fun EarlyAlertBannerContent(signal: EarlySignal) {
    val title = earlyAlertBannerTitle(signal)
    val caption = earlyAlertBannerCaption(signal)
    // Тот же визуальный стиль, что у боевого Banner предупредительного уровня:
    // золотая палитра отличает ранний слой, геометрия/типографика — общий BannerCard.
    val style = dangerVisualStyle(DangerType.DRONE, DangerLevel.WARNING)
    BannerCard(
        title = title,
        caption = caption,
        gradientStart = style.gradientStart.copy(alpha = ALERT_BANNER_ALPHA),
        gradientEnd = style.gradientEnd.copy(alpha = ALERT_BANNER_ALPHA),
        isAttack = false,
        contentDescription = "$title. $caption",
    )
}

@Composable
private fun AlertBannerContent(event: DangerEvent, cityName: String?) {
    val title = alertBannerTitle(event, cityName)
    val isAttack = event.level == DangerLevel.ATTACK
    val style = dangerVisualStyle(event.dangerType, event.level)
    BannerCard(
        title = title,
        caption = event.level.bannerCaption,
        gradientStart = style.gradientStart.copy(alpha = ALERT_BANNER_ALPHA),
        gradientEnd = style.gradientEnd.copy(alpha = ALERT_BANNER_ALPHA),
        isAttack = isAttack,
        contentDescription = title,
    )
}

@Composable
private fun BannerCard(
    title: String,
    caption: String,
    gradientStart: Color,
    gradientEnd: Color,
    isAttack: Boolean,
    contentDescription: String,
) {
    val shape = RoundedCornerShape(16.dp)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(
                Brush.linearGradient(
                    colors = listOf(gradientStart, gradientEnd),
                    start = Offset.Zero,
                    end = Offset.Infinite,
                ),
            )
            .border(1.dp, Color.White.copy(alpha = if (isAttack) 0.38f else 0.26f), shape)
            .semantics {
                liveRegion = LiveRegionMode.Assertive
                this.contentDescription = contentDescription
            },
    ) {
        // v0.10.20: компактная карточка для зоны 208dp. Крупная иконка убрана,
        // чтобы длинный регион переносился целиком и карточка помещалась над лентой.
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp)) {
            Text(
                text = title,
                color = Color.White,
                fontSize = 12.sp,
                lineHeight = 15.sp,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(3.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(4.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.9f)))
                Spacer(Modifier.width(4.dp))
                Text(
                    text = caption,
                    color = Color.White.copy(alpha = 0.92f),
                    fontSize = 8.sp,
                    lineHeight = 10.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.6.sp,
                )
            }
        }
    }
}

/**
 * Текст верхней плашки. Для городского события — каноническое имя города,
 * затем область и каноническая фраза типа/уровня; для области — прежний шаблон.
 */
internal fun alertBannerTitle(event: DangerEvent, cityName: String?): String =
    if (!cityName.isNullOrBlank() && !event.place.isNullOrBlank() &&
        !cityName.trim().equals(event.regionName.trim(), ignoreCase = true)
    ) {
        // Например: «Лазурное — Херсонская область: Угроза атаки БПЛА».
        "$cityName — ${event.regionName}: ${event.dangerType.alertPhrase(event.level)}"
    } else {
        event.bannerText
    }
