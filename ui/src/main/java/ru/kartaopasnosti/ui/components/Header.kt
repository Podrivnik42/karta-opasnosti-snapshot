package ru.kartaopasnosti.ui.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.kartaopasnosti.data.model.ConnectionStatus
import ru.kartaopasnosti.data.model.DataSourceMode
import ru.kartaopasnosti.ui.R
import ru.kartaopasnosti.ui.theme.DangerColors

/** Верхняя строка приложения: знак, название, индикатор источника и кнопка настроек. */
@Composable
fun MapHeader(
    sourceMode: DataSourceMode,
    connection: ConnectionStatus,
    onSettingsClick: () -> Unit,
    modifier: Modifier = Modifier,
    showRightControls: Boolean = true,
    compact: Boolean = false,
    logoTextMaxWidth: Dp = 144.dp,
) {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val maxWidthPx = with(density) { logoTextMaxWidth.toPx() }
    val titleLargestSize = if (compact) LOGO_TITLE_BASE_PHONE_SP.sp else LOGO_TITLE_BASE_TABLET_SP.sp
    val titleTracking = if (compact) 0.5.sp else 0.85.sp
    val titleSize = remember(compact, maxWidthPx, titleLargestSize, titleTracking) {
        fitLogoFontSizeSp(
            baseSp = if (compact) LOGO_TITLE_BASE_PHONE_SP else LOGO_TITLE_BASE_TABLET_SP,
            minSp = LOGO_TITLE_MIN_SP,
        ) { candidate ->
            measurer.measure(
                text = "ИНФОРМ БЮРО",
                style = TextStyle(
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = candidate.sp,
                    letterSpacing = titleTracking,
                ),
                maxLines = 1,
                softWrap = false,
            ).size.width <= maxWidthPx
        }.sp
    }
    val subtitleLargestSize = if (compact) LOGO_SUBTITLE_BASE_PHONE_SP.sp else LOGO_SUBTITLE_BASE_TABLET_SP.sp
    val subtitleSize = remember(compact, maxWidthPx, subtitleLargestSize) {
        fitLogoFontSizeSp(
            baseSp = if (compact) LOGO_SUBTITLE_BASE_PHONE_SP else LOGO_SUBTITLE_BASE_TABLET_SP,
            minSp = LOGO_SUBTITLE_MIN_SP,
        ) { candidate ->
            measurer.measure(
                text = "МОНИТОРИНГ РЕГИОНОВ",
                style = TextStyle(
                    fontWeight = FontWeight.Light,
                    fontSize = candidate.sp,
                    letterSpacing = 0.1.sp,
                ),
                maxLines = 1,
                softWrap = false,
            ).size.width <= maxWidthPx
        }.sp
    }
    Row(
        modifier = modifier.then(if (showRightControls) Modifier.fillMaxWidth() else Modifier).height(48.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BrandMark(Modifier.size(38.dp))
        Spacer(Modifier.width(10.dp))
        Column(modifier = if (showRightControls) Modifier.weight(1f) else Modifier) {
            Text(
                text = "ИНФОРМ БЮРО",
                color = DangerColors.TextPrimary,
                fontSize = titleSize,
                lineHeight = (titleSize.value * 1.25f).sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = titleTracking,
                softWrap = false,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = "МОНИТОРИНГ РЕГИОНОВ",
                color = DangerColors.TextMuted,
                // v0.10.27: тонкая мелкая подпись, автоуменьшение по фактической ширине TextMeasurer.
                fontSize = subtitleSize,
                lineHeight = (subtitleSize.value * 1.25f).sp,
                fontWeight = FontWeight.Light,
                letterSpacing = 0.1.sp,
                softWrap = false,
            )
        }
        if (showRightControls) {
            SourceStatusChip(sourceMode = sourceMode, connection = connection)
            Spacer(Modifier.width(7.dp))
            SettingsButton(onClick = onSettingsClick)
        }
    }
}

/** v0.10.19: DEMO/REMOTE-бейдж и шестерёнка — отдельный слой в правом верхнем углу экрана. */
@Composable
fun MapTopRightControls(
    sourceMode: DataSourceMode,
    connection: ConnectionStatus,
    onSettingsClick: () -> Unit,
    modifier: Modifier = Modifier,
    topAlign: Boolean = false,
    leadingSpacerDp: Dp = 0.dp,
) {
    Row(
        modifier = modifier,
        verticalAlignment = if (topAlign) Alignment.Top else Alignment.CenterVertically,
    ) {
        // TZ-TIMEFIX: в телефонном landscape расширяем строку влево (правый
        // край не двигается), чтобы колонка чипов получила запас под время.
        if (leadingSpacerDp > 0.dp) Spacer(Modifier.width(leadingSpacerDp))
        SourceStatusChip(sourceMode = sourceMode, connection = connection)
        Spacer(Modifier.width(7.dp))
        SettingsButton(onClick = onSettingsClick)
    }
}

@Composable
private fun BrandMark(modifier: Modifier = Modifier) {
    Image(
        painter = painterResource(R.drawable.brand_logo),
        contentDescription = "Знак ИНФОРМ БЮРО",
        contentScale = ContentScale.Crop,
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .border(1.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(12.dp)),
    )
}

@Composable
private fun SourceStatusChip(sourceMode: DataSourceMode, connection: ConnectionStatus) {
    // DEMO работает локально и не требует установления соединения: зелёный индикатор с запуска.
    val dotColor = when {
        sourceMode == DataSourceMode.DEMO -> DangerColors.Safe
        connection == ConnectionStatus.ONLINE -> DangerColors.Safe
        connection == ConnectionStatus.CONNECTING -> DangerColors.Accent
        else -> DangerColors.Warning
    }
    val statusText = when {
        sourceMode == DataSourceMode.DEMO -> "источник ДЕМО активен"
        connection == ConnectionStatus.ONLINE -> "ОНЛАЙН, связь есть"
        connection == ConnectionStatus.CONNECTING -> "ОНЛАЙН, подключение"
        else -> "ОНЛАЙН, ошибка связи"
    }
    val pulse = rememberInfiniteTransition(label = "Индикатор источника")
    val pulseAlpha by pulse.animateFloat(
        initialValue = if (connection == ConnectionStatus.CONNECTING && sourceMode == DataSourceMode.REMOTE) 0.3f else 1f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 750),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "Пульсация индикатора",
    )
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(DangerColors.Panel.copy(alpha = 0.82f))
            .border(1.dp, DangerColors.Border.copy(alpha = 0.9f), RoundedCornerShape(50))
            .padding(horizontal = 9.dp, vertical = 7.dp)
            .semantics { contentDescription = statusText },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(dotColor.copy(alpha = if (pulseAlpha < 1f) pulseAlpha else 1f)),
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = sourceModeDisplayName(sourceMode),
            color = DangerColors.TextSecondary,
            fontFamily = FontFamily.Monospace,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.5.sp,
            maxLines = 1,
        )
    }
}

@Composable
private fun SettingsButton(onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = DangerColors.Panel.copy(alpha = 0.86f),
        border = androidx.compose.foundation.BorderStroke(1.dp, DangerColors.Border.copy(alpha = 0.95f)),
        modifier = Modifier.size(40.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = Icons.Filled.Settings,
                contentDescription = "Настройки",
                tint = DangerColors.TextSecondary,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

/** Компактное уведомление об ошибке выбранного источника; не перекрывает красную плашку тревоги. */
@Composable
fun SourceErrorNotice(message: String, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xFF241811).copy(alpha = 0.95f))
            .border(1.dp, DangerColors.Warning.copy(alpha = 0.45f), RoundedCornerShape(16.dp))
            .padding(horizontal = 13.dp, vertical = 10.dp)
            .semantics { contentDescription = "Ошибка источника данных: $message" },
        verticalAlignment = Alignment.Top,
    ) {
        Icon(
            imageVector = Icons.Filled.Warning,
            contentDescription = null,
            tint = DangerColors.Warning,
            modifier = Modifier.padding(top = 1.dp).size(17.dp),
        )
        Spacer(Modifier.width(9.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = "Источник недоступен",
                color = DangerColors.Warning,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(1.dp))
            Text(
                text = message,
                color = DangerColors.DangerSoft,
                fontSize = 11.5.sp,
                lineHeight = 15.sp,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
