package ru.kartaopasnosti.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.kartaopasnosti.data.model.ConnectionStatus
import ru.kartaopasnosti.data.model.DangerEvent
import ru.kartaopasnosti.data.model.DataSourceMode
import ru.kartaopasnosti.data.model.EarlySignal
import ru.kartaopasnosti.data.model.earlyCounterShouldShow
import ru.kartaopasnosti.ui.BANNER_ZONE_HEIGHT_DP
import ru.kartaopasnosti.ui.CHIP_BACKGROUND_ALPHA
import ru.kartaopasnosti.ui.theme.DangerColors
import ru.kartaopasnosti.ui.roads.selectedRouteChipText

/**
 * v0.10.20: блок без общей непрозрачной колонки. Между отдельными полупрозрачными
 * чипами фон полностью прозрачен — там живая карта, принимающая тапы/пинч.
 * Под чипами зарезервирована постоянная зона плашки тех же габаритов.
 * Чипы: заголовок → счётчик → панель управления; плашка независима и живёт в своей зоне.
 */
@Composable
fun DangerControlColumn(
    sourceMode: DataSourceMode,
    connection: ConnectionStatus,
    errorMessage: String?,
    activeCount: Int,
    bannerEvent: DangerEvent?,
    bannerCityName: String?,
    refreshing: Boolean,
    onSettingsClick: () -> Unit,
    onZoomIn: () -> Unit,
    onZoomOut: () -> Unit,
    onOverview: () -> Unit,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    earlyBannerSignal: EarlySignal? = null,
    earlyCount: Int = 0,
    earlyEnabled: Boolean = false,
    selectedRouteRef: String? = null,
    onClearSelectedRoute: () -> Unit = {},
    selectedRouteAlert: Boolean = false,
    onSelectedRouteAlertClick: () -> Unit = {},
    onRouteSearchClick: () -> Unit = {},
) {
    Column(
        modifier = modifier.statusBarsPadding().padding(top = 6.dp, bottom = 6.dp),
        horizontalAlignment = Alignment.Start,
    ) {
        // Чип 1: знак «Страж» + название. Без общей колонки — только собственный rounded-фон ~88%.
        Column(
            modifier = Modifier
                .then(if (compact) Modifier.wrapContentWidth() else Modifier.fillMaxWidth())
                .clip(RoundedCornerShape(18.dp))
                .background(DangerColors.Panel.copy(alpha = CHIP_BACKGROUND_ALPHA))
                .border(1.dp, DangerColors.BorderBright.copy(alpha = 0.55f), RoundedCornerShape(18.dp))
                .padding(horizontal = 8.dp, vertical = 2.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                MapHeader(
                    sourceMode = sourceMode,
                    connection = connection,
                    onSettingsClick = onSettingsClick,
                    showRightControls = false,
                    compact = compact,
                    logoTextMaxWidth = (
                        (if (compact) ru.kartaopasnosti.ui.PHONE_CHIP_WIDTH_DP else ru.kartaopasnosti.ui.LAYER_COLUMN_WIDTH_DP) -
                            LOGO_CHIP_HORIZONTAL_PADDING_DP * 2f - LOGO_ICON_SIZE_DP - LOGO_ICON_TEXT_GAP_DP -
                            ROUTE_SEARCH_BUTTON_SLOT_DP
                        ).dp,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(4.dp))
                RouteSearchButton(onClick = onRouteSearchClick)
            }
        }
        Spacer(Modifier.height(4.dp))
        // Чип 2: компактный счётчик по содержимому (полупрозрачный фон уже внутри MapStatusChip).
        MapStatusChip(
            status = activeThreatCounter(activeCount),
            modifier = Modifier.widthIn(min = if (compact) 116.dp else 144.dp),
            compact = compact,
            activeThreats = true,
        )
        if (earlyCounterShouldShow(earlyEnabled, earlyCount)) {
            Spacer(Modifier.height(4.dp))
            EarlyCounterChip(
                count = earlyCount,
                compact = compact,
            )
        }
        if (!selectedRouteRef.isNullOrBlank()) {
            Spacer(Modifier.height(4.dp))
            val blink = if (selectedRouteAlert) {
                val transition = rememberInfiniteTransition(label = "Трасса: тревога")
                val value by transition.animateFloat(
                    initialValue = 0.30f,
                    targetValue = 1f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(durationMillis = 480, easing = FastOutSlowInEasing),
                        repeatMode = RepeatMode.Reverse,
                    ),
                    label = "Мигание чипа трассы",
                )
                value
            } else {
                1f
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(
                        if (selectedRouteAlert) DangerColors.Danger.copy(alpha = 0.10f + 0.16f * blink)
                        else DangerColors.Accent.copy(alpha = 0.12f),
                    )
                    .border(
                        1.dp,
                        if (selectedRouteAlert) DangerColors.DangerBright.copy(alpha = 0.50f + 0.50f * blink)
                        else DangerColors.Accent.copy(alpha = 0.52f),
                        RoundedCornerShape(10.dp),
                    )
                    .clickable(
                        role = Role.Button,
                        onClick = if (selectedRouteAlert) onSelectedRouteAlertClick else onClearSelectedRoute,
                    )
                    .padding(horizontal = 10.dp, vertical = 5.dp),
            ) {
                Text(
                    text = selectedRouteChipText(selectedRouteRef),
                    color = if (selectedRouteAlert) {
                        DangerColors.DangerBright.copy(alpha = 0.60f + 0.40f * blink)
                    } else {
                        DangerColors.Accent
                    },
                    fontSize = if (compact) 8.5.sp else 10.sp,
                    lineHeight = if (compact) 11.sp else 13.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.5.sp,
                    maxLines = 1,
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        // Чип 3: панель сразу под счётчиком (полупрозрачный контейнер уже внутри MapControls).
        MapControls(
            onZoomIn = onZoomIn,
            onZoomOut = onZoomOut,
            onOverview = onOverview,
            onRefresh = onRefresh,
            refreshing = refreshing,
            horizontal = true,
            compact = compact,
        )
        AnimatedVisibility(
            visible = connection == ConnectionStatus.ERROR && errorMessage != null,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically(),
        ) {
            if (errorMessage != null) {
                Column(Modifier.fillMaxWidth()) {
                    Spacer(Modifier.height(5.dp))
                    SourceErrorNotice(message = errorMessage)
                }
            }
        }
        // НЕЗАВИСИМАЯ зона плашки: постоянное место/размер под блоком; анимация внутри.
        Spacer(Modifier.height(4.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (compact) Modifier else Modifier.height(BANNER_ZONE_HEIGHT_DP.dp)),
            contentAlignment = Alignment.TopStart,
        ) {
            EarlyAlertBannerHost(
                signal = earlyBannerSignal.takeIf { bannerEvent == null },
                modifier = Modifier.fillMaxWidth(),
            )
            AlertBannerHost(
                event = bannerEvent,
                cityName = bannerCityName,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

private const val ROUTE_SEARCH_BUTTON_SLOT_DP = 34f

@Composable
private fun RouteSearchButton(onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = DangerColors.Panel.copy(alpha = 0.86f),
        border = BorderStroke(1.dp, DangerColors.Border.copy(alpha = 0.95f)),
        modifier = Modifier.size(30.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = Icons.Filled.Search,
                contentDescription = "Поиск трассы",
                tint = DangerColors.TextSecondary,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}
