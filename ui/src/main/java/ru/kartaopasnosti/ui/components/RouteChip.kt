package ru.kartaopasnosti.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.kartaopasnosti.ui.roads.selectedRouteChipText
import ru.kartaopasnosti.ui.theme.DangerColors

/** Правка 10: чип выбранной трассы в баре ленты; alert-палитра и тап не менялись. */
@Composable
fun SelectedRouteChip(
    selectedRouteRef: String,
    alert: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    val blink = if (alert) {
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
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(
                if (alert) DangerColors.Danger.copy(alpha = 0.10f + 0.16f * blink)
                else DangerColors.Accent.copy(alpha = 0.12f),
            )
            .border(
                1.dp,
                if (alert) DangerColors.DangerBright.copy(alpha = 0.50f + 0.50f * blink)
                else DangerColors.Accent.copy(alpha = 0.52f),
                RoundedCornerShape(10.dp),
            )
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp),
    ) {
        Text(
            text = selectedRouteChipText(selectedRouteRef),
            color = if (alert) {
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
