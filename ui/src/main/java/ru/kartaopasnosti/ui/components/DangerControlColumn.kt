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
import ru.kartaopasnosti.ui.map.CityDirectory
import ru.kartaopasnosti.ui.map.DirectoryCity
import ru.kartaopasnosti.ui.map.WorldMap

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
    cityDirectory: CityDirectory? = null,
    mapWorld: WorldMap? = null,
    citySearchExpanded: Boolean = false,
    onCitySearchToggle: () -> Unit = {},
    onCitySearchDismiss: () -> Unit = {},
    onCitySelected: (DirectoryCity, String?) -> Unit = { _, _ -> },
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
            MapHeader(
                sourceMode = sourceMode,
                connection = connection,
                onSettingsClick = onSettingsClick,
                showRightControls = false,
                compact = compact,
                logoTextMaxWidth = (
                    (if (compact) ru.kartaopasnosti.ui.PHONE_CHIP_WIDTH_DP else ru.kartaopasnosti.ui.LAYER_COLUMN_WIDTH_DP) -
                        LOGO_CHIP_HORIZONTAL_PADDING_DP * 2f - LOGO_ICON_SIZE_DP - LOGO_ICON_TEXT_GAP_DP
                    ).dp,
                modifier = Modifier,
            )
        }
        Spacer(Modifier.height(4.dp))
        // Д-9: зум-панель — первый ряд после логотипа; активные/ранние чипы теперь в баре ленты.
        MapControls(
            onZoomIn = onZoomIn,
            onZoomOut = onZoomOut,
            onOverview = onOverview,
            onRefresh = onRefresh,
            refreshing = refreshing,
            horizontal = true,
            compact = compact,
        )
        Spacer(Modifier.height(4.dp))
        // Д-13: чип «ПОИСК ГОРОДА» под зум-панелью; редактор раскрывается здесь же.
        CitySearchSection(
            directory = cityDirectory,
            world = mapWorld,
            expanded = citySearchExpanded,
            onToggle = onCitySearchToggle,
            onDismiss = onCitySearchDismiss,
            onCitySelected = onCitySelected,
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
