package ru.kartaopasnosti.ui.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.AnchoredDraggableState
import androidx.compose.foundation.gestures.DraggableAnchors
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.anchoredDraggable
import androidx.compose.foundation.gestures.animateTo
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.sp
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import ru.kartaopasnosti.data.model.DangerEvent
import ru.kartaopasnosti.data.model.EarlySignal
import ru.kartaopasnosti.data.model.EarlySignalStatus
import ru.kartaopasnosti.data.model.earlyCounterShouldShow
import ru.kartaopasnosti.data.model.EventKind
import ru.kartaopasnosti.ui.alerts.NotificationLexicon
import ru.kartaopasnosti.ui.theme.DangerColors
import ru.kartaopasnosti.ui.roads.RouteThreatMatch
import ru.kartaopasnosti.ui.R
import ru.kartaopasnosti.ui.monitoring.formatLocalTime
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

private val CLEAR_GRAY = Color(0xFF9BA7B4)

private enum class FeedPanelAnchor { Expanded, Collapsed }

/**
 * Нижняя лента последних событий. Показывает время, регион, канонический тип
 * и уровень опасности; отбой отмечается отдельной серой записью. Колокольчик
 * слева от заголовка мигает, пока [bellBlinking] истинно (не дольше двух минут
 * после нового события и до отбоя/снятия записи) и по тапу переключает звук.
 * Верхняя чёрточка — drag-handle на AnchoredDraggableState: вниз сворачивает
 * панель до строки заголовка, вверх разворачивает обратно. Список прокручивается
 * и сам возвращается к новой записи, когда событие появляется сверху.
 * [maxPanelHeight] ограничивает полную высоту панели (в landscape — 40% экрана);
 * тело ленты при этом сжимается и остаётся прокручиваемым.
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
fun EventFeedPanel(
    events: List<DangerEvent>,
    bellBlinking: Boolean,
    soundEnabled: Boolean,
    onToggleSound: () -> Unit,
    onEventClick: (DangerEvent) -> Unit,
    cityNameForEvent: (DangerEvent) -> String?,
    maxPanelHeight: Dp,
    modifier: Modifier = Modifier,
    onFeedPanelLog: (String) -> Unit = {},
    compact: Boolean = false,
    onFeedTopChanged: (Int) -> Unit = {},
    earlyLinkMinutesForEvent: (DangerEvent) -> Int? = { null },
    earlyNotifications: List<EarlySignal> = emptyList(),
    onEarlyNotificationClick: (EarlySignal) -> Unit = {},
    routeHitForEvent: (DangerEvent) -> RouteThreatMatch? = { null },
    routeHitForEarly: (EarlySignal) -> RouteThreatMatch? = { null },
    onClearHistory: () -> Unit = {},
    activeCount: Int = 0,
    earlyCount: Int = 0,
    earlyEnabled: Boolean = false,
    confirmedEarlyCount: Int = 0,
    onConfirmedEarlyClick: () -> Unit = {},
    selectedRouteRefs: List<String> = emptyList(),
    selectedRouteAlert: Boolean = false,
    onClearSelectedRoute: () -> Unit = {},
    onSelectedRouteAlertClick: () -> Unit = {},
    cityFocus: String? = null,
    onClearCityFocus: () -> Unit = {},
    lastSuccessAt: Long? = null,
) {
    val listState = rememberLazyListState()
    val freshnessLine = feedFreshnessLine(events.firstOrNull()?.occurredAt, lastSuccessAt)
    val rowHeights = remember { mutableStateMapOf<Long, Int>() }
    val earlyRowHeights = remember { mutableStateMapOf<String, Int>() }
    var showClearConfirm by remember { mutableStateOf(false) }
    LaunchedEffect(events.firstOrNull()?.id) {
        if (events.isNotEmpty()) listState.animateScrollToItem(0)
    }
    LaunchedEffect(earlyNotifications.firstOrNull()?.id) {
        if (earlyNotifications.isNotEmpty()) listState.animateScrollToItem(0)
    }
    LaunchedEffect(cityFocus) {
        if (!cityFocus.isNullOrBlank()) listState.animateScrollToItem(0)
    }

    // Свёрнутое состояние — те же пиксели вниз, что занимает тело под заголовком.
    var bodyContainerHeightPx by remember { mutableIntStateOf(0) }
    var headerHeightPx by remember { mutableIntStateOf(0) }
    var earlyHeaderHeightPx by remember { mutableIntStateOf(0) }
    val density = LocalDensity.current
    val bottomInsetPx = WindowInsets.navigationBars.getBottom(density)
    // 0.10.44 / задача 3: максимум ТРИ строки ленты суммарно, включая ранние уведомления
    // (раньше считались только events.take(3), поэтому четыре короткие ранние строки влезали).
    // Стартовый предел ограничен 216 dp, затем — фактическая сумма трёх видимых строк + шапка ранних.
    val earlyHeadRows = earlyNotifications.take(3)
    val displayedEventRows = events.take((3 - earlyHeadRows.size).coerceAtLeast(0))
    val displayedRowHeights = earlyHeadRows.mapNotNull { earlyRowHeights[it.id] } +
        displayedEventRows.mapNotNull { rowHeights[it.id] }
    val expectedDisplayedRows = earlyHeadRows.size + displayedEventRows.size
    val earlyHeaderPx = if (earlyNotifications.isNotEmpty()) earlyHeaderHeightPx else 0
    val lashHeight = with(density) {
        val maxPx = maxPanelHeight.roundToPx()
        val fallbackTotalPx = 216.dp.roundToPx()
        if (expectedDisplayedRows == 0) minOf(fallbackTotalPx, maxPx).toDp()
        else {
            val rowsBudgetPx = (maxPx - earlyHeaderPx).coerceAtLeast(0)
            val rowsFallbackPx = (fallbackTotalPx - earlyHeaderPx).coerceAtLeast(0)
            val rowsPartPx = feedLashHeightPx(
                displayedRowHeights, rowsBudgetPx, rowsFallbackPx, expectedRows = expectedDisplayedRows,
            )
            (earlyHeaderPx + rowsPartPx).coerceAtMost(maxPx).toDp()
        }
    }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val feedPrefs = remember(context) { FeedPanelPreferences(context) }
    val initialExpanded = remember(feedPrefs) { feedPrefs.expanded }
    val dragState = remember(density, initialExpanded) {
        AnchoredDraggableState(
            initialValue = if (initialExpanded) FeedPanelAnchor.Expanded else FeedPanelAnchor.Collapsed,
            positionalThreshold = { distance -> distance * 0.5f },
            velocityThreshold = { with(density) { 125.dp.toPx() } },
            snapAnimationSpec = tween(durationMillis = 260),
            decayAnimationSpec = exponentialDecay(),
        )
    }
    val collapsedOffsetPx = feedPanelOffset(0f, bodyContainerHeightPx, headerHeightPx, collapsed = true, bottomInsetPx = bottomInsetPx)
    val anchors = remember(bodyContainerHeightPx, bottomInsetPx, collapsedOffsetPx) {
        DraggableAnchors {
            FeedPanelAnchor.Expanded at 0f
            FeedPanelAnchor.Collapsed at collapsedOffsetPx
        }
    }
    LaunchedEffect(anchors) {
        dragState.updateAnchors(anchors, dragState.currentValue)
    }
    // Сохраняем только выбор пользователя (свайп/тап). Автораскрытия при событиях нет.
    LaunchedEffect(dragState.currentValue) {
        feedPrefs.expanded = dragState.currentValue == FeedPanelAnchor.Expanded
    }
    // Задача 3: тап по всей ресничке — основной способ. Жест-протяжка ниже остаётся дополнением.
    val toggleExpanded: () -> Unit = {
        val target = if (feedTapTogglesExpanded(dragState.currentValue == FeedPanelAnchor.Expanded)) {
            FeedPanelAnchor.Expanded
        } else FeedPanelAnchor.Collapsed
        scope.launch { dragState.animateTo(target) }
    }
    LaunchedEffect(dragState.currentValue, bodyContainerHeightPx, bottomInsetPx, headerHeightPx) {
        if (dragState.currentValue == FeedPanelAnchor.Collapsed && bodyContainerHeightPx > 0) {
            val rowsSumPx = displayedRowHeights.sum()
            onFeedPanelLog(
                "FEED_PANEL: collapsed=true, offsetComputedPx=${collapsedOffsetPx.roundToInt()}, " +
                    "offsetCappedPx=none, bodyContainerHeightPx=$bodyContainerHeightPx, " +
                    "rowsSumPx=$rowsSumPx, headerHeightPx=$headerHeightPx, bottomInsetPx=$bottomInsetPx, " +
                    "capFound=none, mirroredElementFound=none",
            )
        }
    }

    val shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .offset {
                val raw = dragState.offset
                val collapsed = dragState.currentValue == FeedPanelAnchor.Collapsed
                IntOffset(0, feedPanelOffset(raw, bodyContainerHeightPx, headerHeightPx, collapsed, bottomInsetPx).roundToInt())
            }
            // v0.10.26: измеряем ПОСЛЕ offset-а — фактический видимый верх ленты.
            // Раньше слой стоял до offset и сообщал верх ещё не сдвинутой полной панели.
            .onGloballyPositioned { coordinates ->
                onFeedTopChanged(coordinates.positionInRoot().y.roundToInt())
            }
            .heightIn(max = maxPanelHeight)
            .clip(shape)
            .clipToBounds()
            .background(
                Brush.verticalGradient(
                    colors = listOf(Color(0xFF0F2032), Color(0xFF0A1522), Color(0xFF08111B)),
                ),
            )
            .border(1.dp, DangerColors.BorderBright.copy(alpha = 0.55f), shape)
            .navigationBarsPadding(),
    ) {
        // Рабочая ресничка: тап по чёрточке/полосе переключает состояние, протяжка — дополнение.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(if (compact) 21.dp else 26.dp)
                .clickable(role = Role.Button, onClick = toggleExpanded)
                .anchoredDraggable(state = dragState, orientation = Orientation.Vertical)
                .semantics {
                    contentDescription = if (dragState.currentValue == FeedPanelAnchor.Expanded) {
                        "Лента событий развёрнута. Нажмите, чтобы свернуть"
                    } else {
                        "Лента событий свёрнута. Нажмите, чтобы развернуть"
                    }
                    stateDescription = if (dragState.currentValue == FeedPanelAnchor.Expanded) "Развёрнута" else "Свёрнута"
                },
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier
                    .width(if (compact) 29.dp else 36.dp)
                    .height(if (compact) 3.dp else 4.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF39566E)),
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clipToBounds()
                .background(Color(0xFF0F2032))
                // Заголовок, статистика и свободная область бара тоже переключают ленту.
                // Вложенные колокольчик/корзина/чипы с собственным onClick потребляют свой тап.
                .clickable(role = Role.Button, onClick = toggleExpanded)
                .onSizeChanged { headerHeightPx = it.height }
                // Симметрия по содержимому: верхний inset меньше нижнего — надпись и иконка
                // подняты на 3 dp к верху строки; бейдж остаётся центрирован Row.
                .padding(start = 18.dp, end = 16.dp, top = 1.dp, bottom = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FeedBellIcon(
                blinking = bellBlinking,
                soundEnabled = soundEnabled,
                onToggleSound = onToggleSound,
                compact = compact,
            )
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Text(
                        text = "Лента событий",
                        color = DangerColors.TextPrimary,
                        fontSize = if (compact) 12.sp else 15.sp,
                        lineHeight = if (compact) 16.sp else 20.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    MapStatusChip(
                        status = activeThreatCounter(activeCount),
                        compact = compact,
                        activeThreats = true,
                    )
                    if (earlyCounterShouldShow(earlyEnabled, earlyCount)) {
                        EarlyCounterChip(count = earlyCount, compact = compact)
                    }
                    ConfirmedEarlyCounterChip(
                        count = confirmedEarlyCount,
                        onClick = onConfirmedEarlyClick,
                        compact = compact,
                    )
                    if (!cityFocus.isNullOrBlank()) {
                        Text(
                            text = "ГОРОД: $cityFocus ×",
                            color = DangerColors.Accent,
                            fontSize = if (compact) 8.sp else 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(DangerColors.Accent.copy(alpha = 0.12f))
                                .clickable(onClick = onClearCityFocus)
                                .padding(horizontal = 7.dp, vertical = 3.dp),
                        )
                    }
                    selectedRouteRefs.filter { it.isNotBlank() }.distinct().forEach { ref ->
                        SelectedRouteChip(
                            selectedRouteRef = ref,
                            alert = selectedRouteAlert,
                            onClick = if (selectedRouteAlert) onSelectedRouteAlertClick else onClearSelectedRoute,
                            compact = compact,
                        )
                    }
                }
            }
            // Правка 10: «ЗАПИСЕЙ: N» — отдельное компактное окно максимально справа, у корзины.
            Spacer(Modifier.width(6.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(DangerColors.Accent.copy(alpha = 0.11f))
                    .border(1.dp, DangerColors.Accent.copy(alpha = 0.18f), RoundedCornerShape(50))
                    .padding(horizontal = if (compact) 7.dp else 9.dp, vertical = if (compact) 3.dp else 4.dp),
            ) {
                Text(
                    text = eventHistoryCounterText(events.size),
                    color = DangerColors.Accent,
                    fontSize = if (compact) 7.sp else 8.5.sp,
                    lineHeight = if (compact) 9.sp else 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.6.sp,
                )
            }
            IconButton(
                onClick = { showClearConfirm = true },
                modifier = Modifier.size(if (compact) 26.dp else 30.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.Delete,
                    contentDescription = "Очистить ленту",
                    tint = DangerColors.TextSecondary,
                    modifier = Modifier.size(if (compact) 15.dp else 17.dp),
                )
            }
        }
        if (showClearConfirm) {
            AlertDialog(
                onDismissRequest = { showClearConfirm = false },
                containerColor = DangerColors.Panel,
                title = {
                    Text(
                        "Очистить ленту событий?",
                        color = DangerColors.TextPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                    )
                },
                text = {
                    Text(
                        "История ленты будет очищена. Снапшот, ранние сигналы, выбранная трасса, регионы и настройки не изменятся.",
                        color = DangerColors.TextSecondary,
                        fontSize = 13.sp,
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        showClearConfirm = false
                        onClearHistory()
                    }) {
                        Text("Очистить", color = DangerColors.DangerBright, fontWeight = FontWeight.Bold)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showClearConfirm = false }) {
                        Text("Отмена", color = DangerColors.TextSecondary)
                    }
                },
            )
        }
        if (events.isNotEmpty()) {
            HorizontalDivider(
                modifier = Modifier.padding(start = 100.dp, end = 8.dp),
                thickness = 0.5.dp,
                color = DangerColors.Border.copy(alpha = 0.55f),
            )
        }
        // Тело измеряется целиком и остаётся в композиции, чтобы его высота задавала якорь Collapsed.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clipToBounds()
                .weight(1f, fill = false)
                .onSizeChanged { bodyContainerHeightPx = it.height },
        ) {
            if (events.isEmpty() && earlyNotifications.isEmpty()) {
                EmptyFeed(feedFreshnessLine(null, lastSuccessAt))
            } else {
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxWidth().heightIn(max = lashHeight).padding(horizontal = 10.dp),
                    contentPadding = PaddingValues(bottom = 8.dp),
                ) {
                    if (freshnessLine != null) {
                        item(key = "feed-freshness") {
                            FeedFreshnessNote(freshnessLine)
                        }
                    }
                    if (earlyNotifications.isNotEmpty()) {
                        item(key = "early-notifications-header") {
                            EarlyNotificationsHeader(
                                count = earlyNotifications.size,
                                onHeightMeasured = { h -> if (h != earlyHeaderHeightPx) earlyHeaderHeightPx = h },
                            )
                        }
                        itemsIndexed(
                            items = earlyNotifications,
                            key = { _, signal -> "early:${signal.id}" },
                        ) { index, signal ->
                            EarlyNotificationRowWithRoute(
                                signal = signal,
                                onClick = { onEarlyNotificationClick(signal) },
                                routeHit = routeHitForEarly(signal),
                                onHeightMeasured = { h -> earlyRowHeights[signal.id] = h },
                            )
                            if (index < earlyNotifications.lastIndex || events.isNotEmpty()) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(start = 32.dp, end = 8.dp),
                                    thickness = 0.5.dp,
                                    color = DangerColors.Border.copy(alpha = 0.55f),
                                )
                            }
                        }
                    }
                    itemsIndexed(events, key = { _, event -> event.id }) { index, event ->
                        EventRow(
                            event = event,
                            cityName = cityNameForEvent(event),
                            onClick = { onEventClick(event) },
                            onHeightMeasured = { height -> rowHeights[event.id] = height },
                            earlyLinkMinutes = earlyLinkMinutesForEvent(event),
                            routeHit = routeHitForEvent(event),
                        )
                        if (index < events.lastIndex) {
                            HorizontalDivider(
                                modifier = Modifier.padding(start = 100.dp, end = 8.dp),
                                thickness = 0.5.dp,
                                color = DangerColors.Border.copy(alpha = 0.55f),
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Д-6: фактическое число записей истории (0–1000), а не фиксированный максимум. */
fun eventHistoryCounterText(count: Int): String = "ЗАПИСЕЙ: $count"

/**
 * Кликабельный колокольчик слева от заголовка ленты. При новом событии пульсирует
 * яркостью независимо от звука; при выключенном звуке перечёркнут диагональной mute-линией.
 */
@Composable
private fun FeedBellIcon(
    blinking: Boolean,
    soundEnabled: Boolean,
    onToggleSound: () -> Unit,
    compact: Boolean = false,
) {
    val accent = if (blinking) DangerColors.DangerBright else DangerColors.Accent
    val pulse = rememberInfiniteTransition(label = "Мигание колокольчика новых событий")
    val pulseAlpha by pulse.animateFloat(
        initialValue = 0.22f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 450),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "Яркость колокольчика",
    )
    val shape = RoundedCornerShape(11.dp)
    val description = if (soundEnabled) {
        "Звук оповещений включён. Нажмите, чтобы выключить"
    } else {
        "Звук оповещений выключен. Нажмите, чтобы включить"
    }
    Box(
        modifier = Modifier
            .size(if (compact) 29.dp else 36.dp)
            .clip(shape)
            .background(accent.copy(alpha = if (blinking) 0.18f else 0.10f))
            .border(1.dp, accent.copy(alpha = if (blinking) 0.42f else 0.18f), shape)
            .clickable(role = Role.Button, onClick = onToggleSound)
            .semantics {
                contentDescription = description
                stateDescription = if (soundEnabled) "Звук включён" else "Звук выключен"
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Filled.Notifications,
            contentDescription = null,
            tint = accent,
            modifier = Modifier.size(if (compact) 15.dp else 18.dp).alpha(if (blinking) pulseAlpha else 1f),
        )
        if (!soundEnabled) {
            // Перечёркивающая линия mute поверх колокольчика; сама иконка продолжает мигать при событиях.
            Canvas(Modifier.size(if (compact) 19.dp else 24.dp)) {
                drawLine(
                    color = Color(0xFFFFE4E6),
                    start = Offset(size.width * 0.20f, size.height * 0.82f),
                    end = Offset(size.width * 0.80f, size.height * 0.18f),
                    strokeWidth = 2.2.dp.toPx(),
                    cap = StrokeCap.Round,
                )
            }
        }
    }
}

private fun formatFeedDate(epochMillis: Long): String =
    Instant.ofEpochMilli(epochMillis).atZone(ZoneId.systemDefault())
        .format(DateTimeFormatter.ofPattern("dd.MM.yyyy"))

private fun feedFreshnessLine(lastEventAt: Long?, lastSuccessAt: Long?): String? {
    if (lastSuccessAt == null) return null
    val checked = formatFeedDate(lastSuccessAt)
    if (lastEventAt == null) {
        return "последняя запись: — · изменений не зафиксировано · проверено по состоянию на $checked"
    }
    val last = formatFeedDate(lastEventAt)
    if (last == checked) return null
    return "последняя запись: $last · изменений не зафиксировано · проверено по состоянию на $checked"
}

@Composable
private fun FeedFreshnessNote(text: String) {
    val shape = RoundedCornerShape(8.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 6.dp, vertical = 4.dp)
            .clip(shape)
            .background(DangerColors.PanelElevated)
            .border(1.dp, DangerColors.Warning.copy(alpha = 0.45f), shape)
            .padding(horizontal = 8.dp, vertical = 6.dp),
    ) {
        Text(text, color = DangerColors.Warning, fontSize = 10.5.sp, lineHeight = 14.sp)
    }
}

@Composable
private fun EmptyFeed(freshness: String?) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(top = 3.dp, bottom = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Image(
            painter = painterResource(R.drawable.brand_logo),
            contentDescription = "Знак ИНФОРМ БЮРО",
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(42.dp)
                .clip(CircleShape)
                .alpha(0.8f)
                .border(1.dp, DangerColors.Border, CircleShape),
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "Пока тихо",
            color = DangerColors.TextSecondary,
            fontSize = 13.sp,
            lineHeight = 17.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = "Здесь появятся тревоги и отбои",
            color = DangerColors.TextMuted,
            fontSize = 11.5.sp,
            lineHeight = 15.sp,
        )
        if (freshness != null) {
            Spacer(Modifier.height(6.dp))
            FeedFreshnessNote(freshness)
        }
    }
}

@Composable
private fun EarlyNotificationsHeader(count: Int, onHeightMeasured: (Int) -> Unit = {}) {
    val accent = earlyWarningVisualStyle().accent
    Row(
        modifier = Modifier.fillMaxWidth().onSizeChanged { onHeightMeasured(it.height) }.padding(horizontal = 5.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "⚡ РАННИЕ УВЕДОМЛЕНИЯ · 15 МИН",
            color = accent,
            fontSize = 9.sp,
            lineHeight = 12.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 0.5.sp,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = "РАННИХ: $count",
            color = accent,
            fontSize = 9.sp,
            lineHeight = 12.sp,
            fontWeight = FontWeight.Bold,
        )
    }
}

/**
 * Уведомление слоя 2 внутри ленты событий (не on-screen баннер и не панель карты).
 * TTL 15 минут от activated_at и бейдж подтверждения приходят уже отфильтрованными
 * из earlyVisibleNotifications; разворачивания нет — юрстрока остаётся в настройках.
 */
@Composable
private fun EarlyNotificationRow(signal: EarlySignal, onClick: () -> Unit) {
    EarlyNotificationRowWithRoute(signal = signal, onClick = onClick, routeHit = null)
}

@Composable
private fun EarlyNotificationRowWithRoute(
    signal: EarlySignal,
    onClick: () -> Unit,
    routeHit: RouteThreatMatch? = null,
    onHeightMeasured: (Int) -> Unit = {},
) {
    val confirmed = signal.status == EarlySignalStatus.CONFIRMED_OFFICIAL
    val accent = earlySignalAccent(signal)
    val dangerType = earlySignalBattleDangerType(signal)
    val time = remember(signal.lastAt) {
        formatLocalTime(signal.lastAt, pattern = "HH:mm:ss z")
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .onSizeChanged { onHeightMeasured(it.height) }
            .clip(RoundedCornerShape(11.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 5.dp, vertical = 8.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = time,
            color = DangerColors.TextSecondary,
            fontFamily = FontFamily.Monospace,
            fontSize = 10.5.sp,
            lineHeight = 14.sp,
            fontWeight = FontWeight.Medium,
            letterSpacing = (-0.2).sp,
            modifier = Modifier.width(76.dp).padding(top = 8.dp),
            maxLines = 1,
        )
        Box(
            modifier = Modifier
                .padding(top = 1.dp)
                .size(32.dp)
                .clip(CircleShape)
                .background(accent.copy(alpha = 0.12f))
                .border(1.dp, accent.copy(alpha = 0.27f), CircleShape)
                .semantics {
                    contentDescription = if (confirmed) {
                        "Ранний сигнал подтверждён официально: ${signal.type.displayTitle}"
                    } else {
                        "Ранний сигнал: ${signal.type.displayTitle}"
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            DangerTypeIcon(
                type = dangerType,
                tint = accent,
                modifier = Modifier.size(18.dp),
            )
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(0.38f)) {
            Text(
                text = "⚡ РАННИЙ · ${signal.regionName} · ${signal.type.displayTitle}",
                color = accent,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            val liveBody = remember(signal.id, signal.status, signal.sourceText) {
                NotificationLexicon.earlyFeedBody(signal)
            }
            Text(
                text = liveBody,
                color = DangerColors.TextPrimary,
                fontSize = 10.5.sp,
                lineHeight = 14.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val place = signal.place
            if (!place.isNullOrBlank()) {
                Text(
                    text = place,
                    color = DangerColors.TextSecondary,
                    fontSize = 10.5.sp,
                    lineHeight = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(2.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = if (confirmed) "ПОДТВЕРЖДЕНО ОФИЦИАЛЬНО" else "НЕПОДТВЕРЖДЕНО",
                    color = if (confirmed) accent else DangerColors.TextSecondary,
                    fontSize = 9.sp,
                    lineHeight = 12.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
            signal.notificationBadge?.let { badge ->
                Spacer(Modifier.height(2.dp))
                Text(
                    text = badge,
                    color = accent,
                    fontSize = 10.sp,
                    lineHeight = 13.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
            if (routeHit != null) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = routeHit.markerText,
                    color = DangerColors.Accent,
                    fontSize = 9.5.sp,
                    lineHeight = 12.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                )
            }
        }
        Spacer(Modifier.width(4.dp))
        EventMotionBand(
            eventId = earlyMotionEventId(signal.id),
            type = dangerType,
            color = accent,
            modifier = Modifier.weight(0.62f).height(44.dp),
        )
    }
}


/**
 * Название места в строке ленты в едином стиле с плашкой:
 * городское событие — «Канонический город — Область», областное — «Область».
 */
internal fun feedEventLocation(event: DangerEvent, cityName: String?): String =
    if (!event.place.isNullOrBlank() && !cityName.isNullOrBlank() &&
        !cityName.trim().equals(event.regionName.trim(), ignoreCase = true)
    ) {
        "$cityName — ${event.regionName}"
    } else {
        event.regionName
    }

@Composable
private fun EventRow(
    event: DangerEvent,
    cityName: String?,
    onClick: () -> Unit,
    onHeightMeasured: (Int) -> Unit,
    earlyLinkMinutes: Int? = null,
    routeHit: RouteThreatMatch? = null,
) {
    val isAlert = event.kind == EventKind.ALERT
    val visual = dangerVisualStyle(event.dangerType, event.level)
    // Отбой — отдельная серая запись; зелёный больше не используется в ленте.
    val accent = if (isAlert) visual.accent else CLEAR_GRAY
    val statusLabel = if (isAlert) "ТРЕВОГА" else "ОТБОЙ"
    val time = remember(event.occurredAt) {
        formatLocalTime(event.occurredAt, pattern = "HH:mm:ss z")
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .onSizeChanged { onHeightMeasured(it.height) }
            .clip(RoundedCornerShape(11.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 5.dp, vertical = 8.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = time,
            color = DangerColors.TextSecondary,
            fontFamily = FontFamily.Monospace,
            fontSize = 10.5.sp,
            lineHeight = 14.sp,
            fontWeight = FontWeight.Medium,
            letterSpacing = (-0.2).sp,
            modifier = Modifier.width(76.dp).padding(top = 8.dp),
            maxLines = 1,
        )
        Box(
            modifier = Modifier
                .padding(top = 1.dp)
                .size(32.dp)
                .clip(CircleShape)
                .background(accent.copy(alpha = 0.12f))
                .border(1.dp, accent.copy(alpha = 0.27f), CircleShape)
                .semantics {
                    contentDescription = if (isAlert) {
                        "Тревога: ${event.dangerType.displayTitle}, ${event.level.displayTitle}"
                    } else {
                        "Отбой: ${event.dangerType.displayTitle}, ${event.level.displayTitle}"
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            if (isAlert) {
                DangerTypeIcon(
                    type = event.dangerType,
                    tint = accent,
                    modifier = Modifier.size(18.dp),
                )
            } else {
                Icon(
                    imageVector = Icons.Filled.Check,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(0.38f)) {
            Text(
                        text = feedEventLocation(event, cityName),
                color = if (isAlert) DangerColors.TextPrimary else CLEAR_GRAY,
                fontSize = 13.5.sp,
                lineHeight = 18.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(5.dp))
                        .background(accent.copy(alpha = 0.14f))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = statusLabel,
                        color = accent,
                        fontSize = 8.5.sp,
                        lineHeight = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.7.sp,
                        maxLines = 1,
                    )
                }
                Spacer(Modifier.width(7.dp))
                Text(
                    text = event.dangerType.displayTitle,
                    color = if (isAlert) DangerColors.TextSecondary else CLEAR_GRAY,
                    fontSize = 11.5.sp,
                    lineHeight = 15.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
            val liveBody = remember(event.id, event.kind, event.sourceText) {
                NotificationLexicon.battleFeedBody(event)
            }
            if (liveBody != null) {
                Text(
                    text = liveBody,
                    color = if (isAlert) DangerColors.TextPrimary else CLEAR_GRAY,
                    fontSize = 10.5.sp,
                    lineHeight = 14.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(2.dp))
            Text(
                text = event.level.displayTitle,
                color = if (isAlert) accent else CLEAR_GRAY,
                fontSize = 10.5.sp,
                lineHeight = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            event.corroboration?.badgeText()?.let { badge ->
                Spacer(Modifier.height(3.dp))
                Text(
                    text = badge,
                    color = DangerColors.Accent,
                    fontSize = 8.5.sp,
                    lineHeight = 11.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (routeHit != null) {
                Spacer(Modifier.height(3.dp))
                Text(
                    text = routeHit.markerText,
                    color = DangerColors.Accent,
                    fontSize = 9.5.sp,
                    lineHeight = 12.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                )
            }
            if (isAlert && earlyLinkMinutes != null) {
                Spacer(Modifier.height(3.dp))
                Text(
                    text = "подтверждено через $earlyLinkMinutes мин после раннего сигнала",
                    color = Color(0xFFFFD23F),
                    fontSize = 9.sp,
                    lineHeight = 12.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.width(4.dp))
        EventMotionBand(
            eventId = event.id,
            type = event.dangerType,
            color = accent,
            modifier = Modifier.weight(0.62f).height(44.dp),
        )
    }
}
