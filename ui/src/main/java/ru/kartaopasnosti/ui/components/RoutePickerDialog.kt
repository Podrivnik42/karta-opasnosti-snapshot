package ru.kartaopasnosti.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.kartaopasnosti.ui.map.FederalRoads
import ru.kartaopasnosti.ui.map.RoadRoute
import ru.kartaopasnosti.ui.map.ROAD_SEARCH_EMPTY_TEXT
import ru.kartaopasnosti.ui.map.filterRoadRoutes
import ru.kartaopasnosti.ui.map.roadSearchCountLabel
import ru.kartaopasnosti.ui.theme.DangerColors

/** Д-2: перечень «ТРАССА: ...» по тапу на трассу или из настроек. */
@Composable
fun RoutePickerDialog(
    roads: FederalRoads,
    initialRef: String?,
    selectedRef: String?,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val initial = roads.find(initialRef)
    var query by remember { mutableStateOf("") }
    val filtered = remember(roads, query) { filterRoadRoutes(roads, query) }
    val routes = filtered.sortedWith(
        compareBy<RoadRoute>(
            { if (it.ref == selectedRef) 0 else if (it.ref == initialRef) 1 else 2 },
            { it.ref },
        ),
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = DangerColors.Panel,
        title = {
            Text(
                text = if (initial != null) "ТРАССА: ${initial.title}" else "ВЫБОР ТРАССЫ",
                color = DangerColors.TextPrimary,
                fontSize = 16.sp,
                lineHeight = 21.sp,
                fontWeight = FontWeight.Bold,
            )
        },
        text = {
            Column(Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    placeholder = {
                        Text(
                            "Поиск по номеру или названию",
                            color = DangerColors.TextMuted,
                            fontSize = 12.sp,
                        )
                    },
                    textStyle = TextStyle(color = DangerColors.TextPrimary, fontSize = 13.sp),
                )
                Spacer(Modifier.height(7.dp))
                Text(
                    text = roadSearchCountLabel(routes.size),
                    color = DangerColors.TextSecondary,
                    fontSize = 11.sp,
                    lineHeight = 15.sp,
                )
                Spacer(Modifier.height(4.dp))
                if (routes.isEmpty()) {
                    Text(
                        text = ROAD_SEARCH_EMPTY_TEXT,
                        color = DangerColors.TextSecondary,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(vertical = 18.dp),
                    )
                } else {
                    LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 390.dp)) {
                        items(routes, key = { it.ref }) { route ->
                            val selected = route.ref == selectedRef
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onSelect(route.ref) }
                                    .padding(vertical = 9.dp, horizontal = 2.dp),
                            ) {
                                Text(
                                    text = route.ref,
                                    color = if (selected) DangerColors.Accent else DangerColors.TextPrimary,
                                    fontSize = 14.sp,
                                    lineHeight = 18.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                                if (route.name.isNotBlank() && route.name != route.ref) {
                                    Text(
                                        text = route.name,
                                        color = if (selected) DangerColors.Accent else DangerColors.TextSecondary,
                                        fontSize = 11.sp,
                                        lineHeight = 15.sp,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("ЗАКРЫТЬ", color = DangerColors.Accent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
        },
    )
}
