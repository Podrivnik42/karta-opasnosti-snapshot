package ru.kartaopasnosti.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.kartaopasnosti.ui.theme.DangerColors

/**
 * Д-19: единый скроллируемый шит. Шапка (название + крестик) фиксирована,
 * тело прокручивается только при переполнении; клики/жесты внутри не доходят до карты.
 * maxHeight = null — для полноэкранных экранов (например статистики) без ограничения.
 */
@Composable
fun ScrollableSheet(
    title: String,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    closeContentDescription: String = "Закрыть",
    maxHeight: Dp? = 560.dp,
    showClose: Boolean = true,
    subtitle: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    BackHandler(onBack = onClose)
    var columnModifier = modifier
        .padding(16.dp)
        .widthIn(max = 360.dp)
        .fillMaxWidth()
    if (maxHeight != null) columnModifier = columnModifier.heightIn(max = maxHeight)
    Column(
        modifier = columnModifier
            .clip(RoundedCornerShape(18.dp))
            .background(DangerColors.Panel.copy(alpha = 0.97f))
            .border(1.dp, DangerColors.BorderBright.copy(alpha = 0.6f), RoundedCornerShape(18.dp))
            .clickable(enabled = true, onClick = {})
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, color = DangerColors.TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                if (subtitle != null) {
                    Text(
                        subtitle, color = DangerColors.TextSecondary, fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 1.dp),
                    )
                }
            }
            if (showClose) {
                IconButton(onClick = onClose, modifier = Modifier.padding(0.dp)) {
                    Icon(Icons.Filled.Close, contentDescription = closeContentDescription, tint = DangerColors.TextSecondary)
                }
            }
        }
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), content = content)
    }
}

/** Единое тело скролла для экранов, которые сами задают внешнюю поверхность. */
@Composable
fun ScrollableBody(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier.verticalScroll(rememberScrollState()), content = content)
}
