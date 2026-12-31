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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.kartaopasnosti.ui.map.FederalRoads
import ru.kartaopasnosti.ui.map.RoadRoute
import ru.kartaopasnosti.ui.theme.DangerColors

/** Д-2: перечень «ТРАССА: ...» по тапу на бейдж; поиск сюда не входит (он в настройках). */
@Composable
fun RoutePickerDialog(
    roads: FederalRoads,
    initialRef: String?,
    selectedRefs: List<String>,
    onToggle: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val initial = roads.find(initialRef)
    val routes = roads.routes.sortedWith(
        compareBy<RoadRoute>(
            { if (it.ref in selectedRefs) 0 else if (it.ref == initialRef) 1 else 2 },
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
                if (initial != null) {
                    val intersections = initial.intersects.sorted().joinToString(", ").ifBlank { "нет" }
                    Text(
                        text = "Пересечения с другими трассами: $intersections",
                        color = DangerColors.TextSecondary,
                        fontSize = 11.sp,
                        lineHeight = 15.sp,
                        maxLines = 3,
                    )
                    Spacer(Modifier.height(8.dp))
                }
                LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 390.dp)) {
                    items(routes, key = { it.ref }) { route ->
                        val selected = route.ref in selectedRefs
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onToggle(route.ref) }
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
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("ЗАКРЫТЬ", color = DangerColors.Accent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
        },
    )
}
