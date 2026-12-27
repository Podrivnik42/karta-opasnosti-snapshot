package ru.kartaopasnosti.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.kartaopasnosti.ui.map.CityDirectory
import ru.kartaopasnosti.ui.map.DirectoryCity
import ru.kartaopasnosti.ui.map.WorldMap
import ru.kartaopasnosti.ui.map.searchCityDirectory
import ru.kartaopasnosti.ui.theme.DangerColors

/** Д-13: чип «ПОИСК ГОРОДА» под зум-панелью + защищённый редактор с подсказками. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CitySearchSection(
    directory: CityDirectory?,
    world: WorldMap?,
    expanded: Boolean,
    onToggle: () -> Unit,
    onDismiss: () -> Unit,
    onCitySelected: (DirectoryCity, String?) -> Unit,
    compact: Boolean = false,
) {
    var query by rememberSaveable { mutableStateOf("") }
    val focusRequester = remember { FocusRequester() }
    val bringIntoViewRequester = remember { BringIntoViewRequester() }
    LaunchedEffect(expanded) {
        if (expanded) {
            // Правка 9: фокус только после компоновки/лейаута поля и без краша при гонке.
            withFrameNanos { }
            withFrameNanos { }
            runCatching { bringIntoViewRequester.bringIntoView() }
            runCatching { focusRequester.requestFocus() }
        } else {
            query = ""
        }
    }
    BackHandler(enabled = expanded) { onDismiss() }
    Column(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(DangerColors.Panel.copy(alpha = 0.42f))
                .border(0.5.dp, DangerColors.BorderBright.copy(alpha = 0.55f), RoundedCornerShape(50))
                .clickable(role = Role.Button, onClick = onToggle)
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Filled.Search,
                contentDescription = "Поиск города",
                tint = DangerColors.TextSecondary,
                modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(5.dp))
            Text(
                text = "ПОИСК ГОРОДА",
                color = DangerColors.TextSecondary,
                fontSize = if (compact) 8.5.sp else 10.sp,
                lineHeight = if (compact) 11.sp else 13.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.5.sp,
            )
        }
        if (expanded) {
            Spacer(Modifier.size(4.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(DangerColors.Panel.copy(alpha = 0.94f))
                    .border(0.5.dp, DangerColors.BorderBright.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
                    .padding(6.dp),
            ) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .bringIntoViewRequester(bringIntoViewRequester)
                        .focusRequester(focusRequester),
                    singleLine = true,
                    placeholder = { Text("Название города", color = DangerColors.TextMuted, fontSize = 10.5.sp) },
                    textStyle = androidx.compose.ui.text.TextStyle(color = DangerColors.TextPrimary, fontSize = 12.sp),
                )
                val suggestions = remember(query, directory, world) {
                    searchCityDirectory(directory, query, world)
                }
                if (query.isNotBlank() && suggestions.isEmpty()) {
                    Text(
                        "Ничего не найдено",
                        color = DangerColors.TextMuted,
                        fontSize = 10.5.sp,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp),
                    )
                }
                suggestions.forEach { suggestion ->
                    Text(
                        text = "${suggestion.city.name} · ${suggestion.regionName}",
                        color = DangerColors.TextPrimary,
                        fontSize = 10.5.sp,
                        lineHeight = 14.sp,
                        maxLines = 2,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(role = Role.Button) {
                                onCitySelected(suggestion.city, suggestion.regionCode)
                                onDismiss()
                            }
                            .padding(horizontal = 4.dp, vertical = 6.dp),
                    )
                }
            }
        }
    }
}
