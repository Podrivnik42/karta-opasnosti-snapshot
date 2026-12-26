package ru.kartaopasnosti.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.kartaopasnosti.ui.theme.DangerColors

/**
 * Короткая плашка результата ручного обновления у нижней кромки карты:
 * «Карта обновлена HH:MM», «Нет изменений» или «Источник недоступен».
 */
@Composable
fun RefreshStatusPlaque(message: String?, modifier: Modifier = Modifier) {
    var lastMessage by remember { mutableStateOf<String?>(null) }
    SideEffect {
        if (message != null) lastMessage = message
    }
    val shown = message ?: lastMessage
    AnimatedVisibility(
        visible = message != null,
        enter = fadeIn(tween(180)) + slideInVertically(tween(220)) { it / 3 },
        exit = fadeOut(tween(180)) + slideOutVertically(tween(220)) { it / 3 },
        modifier = modifier,
    ) {
        if (shown != null) {
            val dotColor = when {
                shown.startsWith("Источник недоступен") -> DangerColors.Warning
                shown == "Нет изменений" -> DangerColors.Accent
                else -> DangerColors.Safe
            }
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(DangerColors.Panel.copy(alpha = 0.96f))
                    .border(1.dp, DangerColors.BorderBright.copy(alpha = 0.75f), RoundedCornerShape(50))
                    .padding(horizontal = 14.dp, vertical = 9.dp)
                    .semantics {
                        liveRegion = LiveRegionMode.Polite
                    },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(7.dp).clip(CircleShape).background(dotColor))
                Spacer(Modifier.width(8.dp))
                Text(
                    text = shown,
                    color = DangerColors.TextPrimary,
                    fontSize = 12.sp,
                    lineHeight = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}
