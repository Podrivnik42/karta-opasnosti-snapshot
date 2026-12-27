package ru.kartaopasnosti.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.kartaopasnosti.ui.theme.DangerColors

/** Полный правовой текст v0.9 для экрана «Информация и условия». */
const val LEGAL_INFO_TEXT =
    "Приложение не является официальным источником оповещения о чрезвычайных ситуациях. " +
        "Информация собирается из открытых мониторинговых каналов и может быть неполной или запаздывающей. " +
        "При получении угроз действуйте по официальным сигналам МЧС России и региональных органов оповещения.\n\n" +
        "Ранние сигналы — сообщения открытых источников, не являются официальным оповещением " +
        "и не заменяют указания экстренных служб. При угрозе — 112.\n\n" +
        "Приложение разработано для личного и учебного использования в узком кругу. " +
        "Предоставляется бесплатно «как есть», без гарантий. Коммерческое распространение и продажа запрещены; " +
        "передавая копию третьему лицу, вы передаёте ему те же условия использования.\n\n" +
        "Перечисление средств добровольное и безвозмездное, не является оплатой услуг и не даёт никаких преимуществ. " +
        "Все средства направляются исключительно на развитие проекта. Донаты не возвращаются.\n\n" +
        "Пожертвования являются безвозмездным дарением (п. 1 ст. 572 ГК РФ). " +
        "Денежные дары от физических лиц не облагаются НДФЛ в силу п. 18.1 ст. 217 НК РФ независимо от суммы. " +
        "Встречного предоставления за пожертвование не предусмотрено.\n\n" +
        "Граница Российской Федерации на карте показана по открытым геоданным (OpenStreetMap) методом составного контура " +
        "с генерализацией 0,02 градуса. Схематическое изображение, не официальный картографический документ.\n\n" +
        "Обратная связь: $FEEDBACK_EMAIL"

const val DATA_DELAY_TITLE = "О задержке данных"
const val DATA_DELAY_TEXT =
    "Данные обновляются периодически, задержки могут достигать 30 минут. Приложение — про понимание обстановки в целом, а не про решения в реальном времени. Для оповещения о непосредственной угрозе используйте официальные каналы экстренных служб.\n\n" +
        "Скорость ограничена настройкой мониторинговых инструментов: бесплатная версия работает в заданных интервалах с периодической отдачей. Мгновенный режим требует постоянно работающей платной инфраструктуры, которая в бесплатной версии не заложена."

const val LICENSE_TITLE = "Лицензия и авторство"
const val LICENSE_TEXT =
    "Код и справочники распространяются по лицензии MIT. © 2026 ИНФОРМ БЮРО. Автор — «Турист»."

/** Обязательная атрибуция локального дорожного слоя (Д-1). */
const val ROAD_DATA_ATTRIBUTION = "Данные дорожной сети © участники OpenStreetMap (лицензия ODbL)"

/** Атрибуция полного справочника НП России (Д-12). */
const val SETTLEMENT_DATA_ATTRIBUTION = "Справочник населённых пунктов © участники OpenStreetMap (лицензия ODbL)"

/**
 * Модальный BottomSheet с правовым блоком. Тап в любом месте содержимого
 * (а также по затемнению/системной кнопке «Назад») закрывает окно.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LegalInfoBottomSheet(onDismiss: () -> Unit) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val interactionSource = remember { MutableInteractionSource() }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = DangerColors.Panel,
        contentColor = DangerColors.TextPrimary,
        tonalElevation = 0.dp,
        scrimColor = Color.Black.copy(alpha = 0.72f),
        dragHandle = {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(
                        interactionSource = interactionSource,
                        indication = null,
                        onClick = onDismiss,
                    )
                    .padding(top = 10.dp, bottom = 4.dp),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .width(38.dp)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF3B566E)),
                )
            }
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    onClick = onDismiss,
                )
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 22.dp)
                .padding(bottom = 22.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(DangerColors.Accent.copy(alpha = 0.12f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Filled.Info,
                        contentDescription = null,
                        tint = DangerColors.Accent,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Spacer(Modifier.width(12.dp))
                Text(
                    text = "Информация и условия",
                    color = DangerColors.TextPrimary,
                    fontSize = 21.sp,
                    lineHeight = 26.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
            Spacer(Modifier.height(16.dp))
            Text(
                text = LEGAL_INFO_TEXT,
                color = DangerColors.TextSecondary,
                fontSize = 13.5.sp,
                lineHeight = 21.sp,
            )
            Spacer(Modifier.height(20.dp))
            Text(
                text = DATA_DELAY_TITLE,
                color = DangerColors.TextPrimary,
                fontSize = 16.sp,
                lineHeight = 21.sp,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = DATA_DELAY_TEXT,
                color = DangerColors.TextSecondary,
                fontSize = 13.5.sp,
                lineHeight = 21.sp,
            )
            Spacer(Modifier.height(20.dp))
            Text(
                text = LICENSE_TITLE,
                color = DangerColors.TextPrimary,
                fontSize = 16.sp,
                lineHeight = 21.sp,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = LICENSE_TEXT,
                color = DangerColors.TextSecondary,
                fontSize = 13.5.sp,
                lineHeight = 21.sp,
            )
            Spacer(Modifier.height(10.dp))
            Text(
                text = ROAD_DATA_ATTRIBUTION,
                color = DangerColors.TextMuted,
                fontSize = 11.5.sp,
                lineHeight = 16.sp,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = SETTLEMENT_DATA_ATTRIBUTION,
                color = DangerColors.TextMuted,
                fontSize = 11.5.sp,
                lineHeight = 16.sp,
            )
            Spacer(Modifier.height(18.dp))
            Text(
                text = "Нажмите в любом месте, чтобы закрыть",
                color = DangerColors.TextMuted,
                fontSize = 11.sp,
                lineHeight = 15.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
