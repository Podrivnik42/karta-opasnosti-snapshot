package ru.kartaopasnosti.ui.chips

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.kartaopasnosti.ui.theme.DangerColors

/**
 * ТЗ-6: общий каркас раскрытого чипа в стиле целевых чипов ТЗ-5.
 * В правом верхнем углу — значок обновления «обновляется» → «обновлено HH:MM»;
 * внизу — «ВЫГРУЗИТЬ СТАТИСТИКУ» (текстовая сводка в системный шеринг).
 */
@Composable
fun ChipScreenFrame(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    refresh: ChipRefreshUi = ChipRefreshUi(),
    onRefresh: (() -> Unit)? = null,
    sliceText: String? = null,
    exportText: String? = null,
    exportTitle: String = title,
    content: @Composable () -> Unit,
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = modifier.fillMaxSize().background(DangerColors.Night)
            .clickable(interactionSource = interaction, indication = null, onClick = {}),
    ) {
        Column(
            modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth().widthIn(max = 1120.dp)
                .statusBarsPadding().navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp, vertical = 12.dp),
        ) {
            Row(verticalAlignment = Alignment.Top) {
                Text(
                    "← Назад",
                    color = DangerColors.DangerBright,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable(onClick = onBack).padding(horizontal = 8.dp, vertical = 8.dp),
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    title,
                    color = DangerColors.TextPrimary,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier.weight(1f).padding(top = 4.dp),
                )
                if (onRefresh != null) {
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            "↻",
                            color = DangerColors.Accent,
                            fontSize = 24.sp,
                            lineHeight = 26.sp,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .clickable(role = Role.Button, onClick = onRefresh)
                                .semantics { contentDescription = "Обновить" }
                                .padding(horizontal = 10.dp, vertical = 2.dp),
                        )
                        val state = refresh.text()
                        if (state.isNotEmpty()) {
                            Text(state, color = DangerColors.TextSecondary, fontSize = 10.sp, lineHeight = 13.sp)
                        }
                    }
                }
            }
            if (!sliceText.isNullOrBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(sliceText, color = DangerColors.TextSecondary, fontSize = 11.5.sp, lineHeight = 16.sp, modifier = Modifier.padding(horizontal = 8.dp))
            }
            Spacer(Modifier.height(4.dp))
            content()
            if (exportText != null) {
                Spacer(Modifier.height(14.dp))
                val shape = RoundedCornerShape(12.dp)
                Box(
                    modifier = Modifier.fillMaxWidth().clip(shape)
                        .background(DangerColors.PanelElevated)
                        .border(1.dp, DangerColors.Accent.copy(alpha = 0.65f), shape)
                        .clickable(role = Role.Button) { ChipExports.share(context, exportTitle, exportText) }
                        .padding(vertical = 12.dp, horizontal = 14.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        "ВЫГРУЗИТЬ СТАТИСТИКУ",
                        color = DangerColors.Accent,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 0.6.sp,
                    )
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
fun ChipSectionTitle(text: String) {
    Text(
        text,
        color = DangerColors.Accent,
        fontSize = 11.5.sp,
        lineHeight = 15.sp,
        fontWeight = FontWeight.ExtraBold,
        letterSpacing = 0.8.sp,
        modifier = Modifier.padding(top = 12.dp, bottom = 4.dp),
    )
}

@Composable
fun ChipCard(content: @Composable () -> Unit) {
    val shape = RoundedCornerShape(13.dp)
    Column(
        modifier = Modifier.padding(vertical = 3.dp).fillMaxWidth()
            .clip(shape).background(DangerColors.Panel.copy(alpha = 0.96f))
            .border(1.dp, DangerColors.Border.copy(alpha = 0.95f), shape)
            .padding(horizontal = 13.dp, vertical = 9.dp),
        content = { content() },
    )
}
