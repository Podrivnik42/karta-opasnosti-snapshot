package ru.assistpilot.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import ru.assistpilot.app.cabinet.CabinetRepository
import ru.assistpilot.app.data.AppRepository
import ru.assistpilot.app.geo.LatLon
import ru.assistpilot.app.offline.DemSample
import ru.assistpilot.app.offline.RadioHorizonMath
import ru.assistpilot.app.layers.LayerFormat
import ru.assistpilot.app.layers.LayerType
import ru.assistpilot.app.layers.ZoneImportParser
import ru.assistpilot.app.route.RouteCalc
import ru.assistpilot.app.route.RouteCalcInputs
import ru.assistpilot.app.route.RouteCalcResult
import ru.assistpilot.app.route.RoutePlanCodec
import ru.assistpilot.app.route.RouteWaypoint
import ru.assistpilot.app.route.RouteWeather
import ru.assistpilot.app.route.SavedRoute
import ru.assistpilot.app.route.WeatherOnline
import ru.assistpilot.app.ui.theme.AssistColors
import java.util.UUID
import java.io.File
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

@Composable
fun RouteCalcScreen(
    repo: AppRepository,
    cabinetRepo: CabinetRepository,
    initialPoint: LatLon,
    initialMode: String,
    initialSaved: SavedRoute? = null,
    visible: Boolean = true,
    pendingPick: LatLon? = null,
    onPickConsumed: () -> Unit = {},
    onRequestMapPick: () -> Unit = {},
    onDismiss: () -> Unit,
) {
    val savedPoints = initialSaved?.inputs?.waypoints.orEmpty()
    val savedWeather = initialSaved?.inputs?.weather
    val cachedWeather = remember { WeatherOnline.decodeCache(repo.prefs.weatherCacheJson) }
    var mode by remember { mutableStateOf(initialSaved?.inputs?.mode ?: if (initialMode == "RADIUS") "RADIUS" else "AB") }
    var latA by remember { mutableStateOf("%.6f".format(savedPoints.getOrNull(0)?.lat ?: initialPoint.lat)) }
    var lonA by remember { mutableStateOf("%.6f".format(savedPoints.getOrNull(0)?.lon ?: initialPoint.lon)) }
    val second = remember(initialPoint) { RadioHorizonMath.destination(initialPoint, 90.0, 2_000.0) }
    var latB by remember { mutableStateOf("%.6f".format(savedPoints.getOrNull(1)?.lat ?: second.lat)) }
    var lonB by remember { mutableStateOf("%.6f".format(savedPoints.getOrNull(1)?.lon ?: second.lon)) }
    var extraLat by remember { mutableStateOf("") }
    var extraLon by remember { mutableStateOf("") }
    var extras by remember { mutableStateOf(savedPoints.drop(2)) }
    var radiusText by remember { mutableStateOf("5") }
    var radiusResult by remember { mutableStateOf<List<ru.assistpilot.app.route.RadiusSector>>(emptyList()) }
    var tempText by remember { mutableStateOf((savedWeather ?: cachedWeather)?.temperatureC?.toString() ?: "15") }
    var windText by remember { mutableStateOf((savedWeather ?: cachedWeather)?.windMs?.toString() ?: "0") }
    var humidityText by remember { mutableStateOf((savedWeather ?: cachedWeather)?.humidityPct?.toString() ?: "50") }
    var pressureText by remember { mutableStateOf((savedWeather ?: cachedWeather)?.pressureHpa?.toString() ?: "1013") }
    var useWeather by remember { mutableStateOf(initialSaved?.inputs?.useWeatherCorrection ?: false) }
    var routeName by remember { mutableStateOf(initialSaved?.name ?: "") }
    var result by remember { mutableStateOf(initialSaved?.result) }
    var helpOpen by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    var autoFetchTried by remember { mutableStateOf(false) }
    fun applyWeather(w: ru.assistpilot.app.route.RouteWeather) {
        tempText = w.temperatureC.toString()
        windText = w.windMs.toString()
        humidityText = w.humidityPct.toString()
        pressureText = w.pressureHpa.toString()
        repo.prefs.weatherCacheJson = WeatherOnline.encodeCache(w)
        message = if (w.fresh) "Погода Open-Meteo от ${RouteCalc.formatTime(w.observedAtMs)}" else "Данные погоды из кэша"
    }
    LaunchedEffect(visible) {
        if (visible && !autoFetchTried && initialSaved == null) {
            autoFetchTried = true
            val la = latA.toDoubleOrNull(); val lo = lonA.toDoubleOrNull()
            if (la != null && lo != null) {
                val w = WeatherOnline.fetch(la, lo)
                if (w != null) applyWeather(w) else message = "Онлайн-метео недоступно — ручной ввод"
            }
        }
    }
    LaunchedEffect(pendingPick) {
        pendingPick?.let {
            extras = extras + RouteWaypoint(it.lat, it.lon, "Т${extras.size + 3}")
            message = "Добавлена точка тапом по карте: ${"%.6f".format(it.lat)}, ${"%.6f".format(it.lon)}"
            onPickConsumed()
        }
    }
    val active = cabinetRepo.activeConfiguration()
    val cfg = active?.second
    val battery = cfg?.energy?.battery
    val capacity = battery?.capacityMah?.toDoubleOrNull() ?: 5000.0
    val cells = battery?.cellsS?.toIntOrNull() ?: 6
    fun num(raw: String?, fallback: Double): Double = raw?.trim()?.replace(',', '.')?.toDoubleOrNull() ?: fallback
    val energyCfg = cfg?.energy
    val pBase = num(energyCfg?.powerBaseW, 200.0)
    val eta = num(energyCfg?.eta, 0.9)
    val kT = num(energyCfg?.kThermal, 1.0)
    val kH = num(energyCfg?.kHumidity, 0.8)
    val kW = num(energyCfg?.kWind, 0.8)
    val vMax = num(energyCfg?.vMaxMs, 20.0)
    val reserve = num(energyCfg?.reserveFraction, 0.2)
    val context = LocalContext.current
    val layers by repo.layers.collectAsState()
    val zonePolygons = remember(layers) {
        layers.filter { it.type == LayerType.ZONES && it.visible }.flatMap { layer ->
            runCatching {
                val text = File(layer.path).readText(Charsets.UTF_8)
                val format = if (layer.path.endsWith(".kml", true)) LayerFormat.KML else LayerFormat.GEOJSON
                ZoneImportParser.parse(text, format).takeIf { it.ok }?.geometry?.polygons ?: emptyList()
            }.getOrDefault(emptyList())
        }
    }
    fun zoneHit(p: LatLon): Boolean = RouteCalc.pointInZones(p.lat, p.lon, zonePolygons)

    if (!visible) return
    Dialog(onDismissRequest = onDismiss) {
        Surface(color = AssistColors.Panel, shape = androidx.compose.foundation.shape.RoundedCornerShape(20.dp)) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("КАЛЬКУЛЯЦИЯ МАРШРУТА", color = AssistColors.TextPrimary, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                Text("Режим: $mode", color = AssistColors.TextSecondary, fontSize = 11.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { mode = "RADIUS" }) { Text("РАДИУС") }
                    TextButton(onClick = { mode = "AB" }) { Text("А→Б") }
                }
                if (mode == "RADIUS") {
                    OutlinedTextField(radiusText, { radiusText = it }, label = { Text("Радиус, км") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                }
                Text(
                    "Дрон: ${active?.first?.name?.ifBlank { "из кабинета" } ?: "нет активного"} · АКБ ${capacity.roundToInt()} мАч ${cells}S",
                    color = AssistColors.TextSecondary, fontSize = 10.sp,
                )
                initialSaved?.let { saved ->
                    Text(
                        "Сохранённый расчёт от ${RouteCalc.formatTime(saved.savedAtMs)}: " +
                            "${"%.1f".format(saved.result.totalDistanceKm)} км, коридор ${saved.result.corridorAltitudeM.roundToInt()} м. " +
                            "Текущий расчёт — после нажатия РАССЧИТАТЬ.",
                        color = AssistColors.Accent, fontSize = 9.5.sp,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(latA, { latA = it }, label = { Text("Широта A") }, modifier = Modifier.weight(1f), singleLine = true)
                    OutlinedTextField(lonA, { lonA = it }, label = { Text("Долгота A") }, modifier = Modifier.weight(1f), singleLine = true)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(latB, { latB = it }, label = { Text("Широта Б") }, modifier = Modifier.weight(1f), singleLine = true)
                    OutlinedTextField(lonB, { lonB = it }, label = { Text("Долгота Б") }, modifier = Modifier.weight(1f), singleLine = true)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(extraLat, { extraLat = it }, label = { Text("Широта доп.") }, modifier = Modifier.weight(1f), singleLine = true)
                    OutlinedTextField(extraLon, { extraLon = it }, label = { Text("Долгота доп.") }, modifier = Modifier.weight(1f), singleLine = true)
                    TextButton(onClick = {
                        val la = extraLat.toDoubleOrNull(); val lo = extraLon.toDoubleOrNull()
                        if (la != null && lo != null) {
                            extras = extras + RouteWaypoint(la, lo, "Т${extras.size + 3}")
                            extraLat = ""; extraLon = ""
                        } else message = "Введите координаты дополнительной точки"
                    }) { Text("+ТОЧКА") }
                }
                if (extras.isNotEmpty()) {
                    Text("Доп. точки: " + extras.joinToString("; ") { "${it.lat}, ${it.lon}" }, color = AssistColors.TextSecondary, fontSize = 9.5.sp)
                }
                TextButton(onClick = {
                    extras = extras + RouteWaypoint(initialPoint.lat, initialPoint.lon, "Т${extras.size + 3}")
                    message = "Добавлена точка по текущему прицелу (на момент открытия калькулятора)"
                }) { Text("+ТОЧКА ПО ТЕКУЩЕМУ ПРИЦЕЛУ") }
                TextButton(onClick = onRequestMapPick) { Text("+ТОЧКА ТАПОМ ПО КАРТЕ") }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(tempText, { tempText = it }, label = { Text("Температура, °C") }, modifier = Modifier.weight(1f), singleLine = true)
                    OutlinedTextField(windText, { windText = it }, label = { Text("Ветер, м/с") }, modifier = Modifier.weight(1f), singleLine = true)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(humidityText, { humidityText = it }, label = { Text("Влажность, %") }, modifier = Modifier.weight(1f), singleLine = true)
                    OutlinedTextField(pressureText, { pressureText = it }, label = { Text("Давление, гПа") }, modifier = Modifier.weight(1f), singleLine = true)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(useWeather, onCheckedChange = { useWeather = it })
                    Text("Поправка на метеоусловия", color = AssistColors.TextPrimary, fontSize = 11.sp)
                }
                TextButton(onClick = {
                    scope.launch {
                        val la = latA.toDoubleOrNull(); val lo = lonA.toDoubleOrNull()
                        if (la == null || lo == null) {
                            message = "Проверьте координаты точки A для метео"
                        } else {
                            message = "Запрос метео Open-Meteo…"
                            val w = WeatherOnline.fetch(la, lo)
                            if (w != null) applyWeather(w) else message = "Онлайн-метео недоступно — используйте ручной ввод"
                        }
                    }
                }) { Text("ОБНОВИТЬ ПОГОДУ ОНЛАЙН") }
                Text(
                    "Слой бесполётных зон: ${if (repo.prefs.zonesLayerEnabled) "ВКЛ" else "ВЫКЛ"} (меняется в настройках)",
                    color = AssistColors.TextSecondary, fontSize = 10.sp,
                )
                Button(onClick = {
                    val la = latA.toDoubleOrNull(); val lo = lonA.toDoubleOrNull()
                    val lb = latB.toDoubleOrNull(); val lob = lonB.toDoubleOrNull()
                    if (la == null || lo == null || lb == null || lob == null) {
                        message = "Проверьте координаты точек"
                    } else {
                        val weather = RouteWeather(
                            temperatureC = tempText.toDoubleOrNull() ?: 15.0,
                            windMs = windText.toDoubleOrNull() ?: 0.0,
                            humidityPct = humidityText.toDoubleOrNull() ?: 50.0,
                            pressureHpa = pressureText.toDoubleOrNull() ?: 1013.0,
                        )
                        val inputs = RouteCalcInputs(
                            mode = mode,
                            waypoints = listOf(RouteWaypoint(la, lo, "A"), RouteWaypoint(lb, lob, "Б")) + extras,
                            batteryCapacityMah = capacity,
                            cellsS = cells,
                            nominalV = cells * 3.7,
                            pBaseW = pBase,
                            eta = eta,
                            kT = kT,
                            kH = kH,
                            kW = kW,
                            vMaxMs = vMax,
                            reserveFraction = reserve,
                            zonesEnabled = repo.prefs.zonesLayerEnabled,
                            useWeatherCorrection = useWeather,
                            weather = weather,
                        )
                        val terrain: (LatLon) -> Double? = { p ->
                            val sample = repo.elevationLocalAt(p.lat, p.lon, repo.prefs.selectedRegionCode)
                            (sample as? DemSample.Height)?.meters
                        }
                        if (mode == "RADIUS") {
                            val radius = radiusText.toDoubleOrNull()
                            if (radius == null || radius <= 0.0) {
                                message = "Проверьте радиус"
                            } else {
                                val center = RouteWaypoint(la, lo, "Центр")
                                val rangeKm = RouteCalc.flightTimeHours(inputs) * 10.0 * 3.6
                                radiusResult = RouteCalc.radiusSectors(
                                    center = center,
                                    radiusKm = radius,
                                    terrainAt = terrain,
                                    zonesEnabled = repo.prefs.zonesLayerEnabled,
                                    zoneHit = { p -> zoneHit(p) },
                                    batteryRangeKm = rangeKm,
                                )
                                result = null
                                message = "Секторов: ${radiusResult.size}; мёртвых: ${radiusResult.count { it.reason != null }}"
                            }
                        } else {
                            val r = RouteCalc.calculate(inputs, terrain)
                            result = r
                            radiusResult = emptyList()
                            message = r.weatherHint ?: "Расчёт выполнен офлайн"
                        }
                    }
                }, modifier = Modifier.fillMaxWidth()) { Text("РАССЧИТАТЬ") }
                result?.let { r ->
                    Text("Время: ${RouteCalc.formatMinutes(r.timeMinutes)} · Энергия: ${"%.1f".format(r.energyWh)} Вт·ч", color = AssistColors.TextPrimary, fontWeight = FontWeight.Bold)
                    Text("Коридор: не ниже ${r.corridorAltitudeM.roundToInt()} м MSL · ветер ${"%.1f".format(r.windAtCorridorMs)} м/с", color = AssistColors.TextPrimary)
                    r.segments.forEach { s ->
                        Text("на отрезке ${s.fromName} → ${s.toName} (${"%.1f".format(s.distanceKm)} км) снижаться не ниже ${s.requiredAltitudeM.roundToInt()} м", color = AssistColors.TextSecondary, fontSize = 10.sp)
                    }
                    Text(r.weatherLine, color = AssistColors.TextSecondary, fontSize = 10.sp)
                    Text(r.legalZoneLine, color = AssistColors.Warning, fontSize = 10.sp)
                    val startWp = RouteWaypoint(latA.toDoubleOrNull() ?: 0.0, lonA.toDoubleOrNull() ?: 0.0, "A")
                    val endWp = RouteWaypoint(latB.toDoubleOrNull() ?: 0.0, lonB.toDoubleOrNull() ?: 0.0, "Б")
                    val zonesEnabled = repo.prefs.zonesLayerEnabled
                    val hits = zonesEnabled && RouteCalc.segmentHitsZones(startWp, endWp, zonePolygons)
                    if (hits) {
                        Text("Трасса пересекает бесполётную зону. Варианты:", color = AssistColors.Warning, fontSize = 10.sp)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(onClick = {
                                val via = RouteCalc.bypassWaypoint(startWp, endWp, zonePolygons, 1.5)
                                if (via != null) {
                                    extras = extras + via
                                    message = "Добавлена точка облёта; нажмите РАССЧИТАТЬ"
                                } else {
                                    message = "Обход одной точкой не найден"
                                }
                            }) { Text("ОБОЙТИ ЗОНЫ") }
                            TextButton(onClick = {
                                message = "Дерзкий маршрут: допускаются просадки связи; штраф за нарушение зон 20–50 тыс. ₽"
                            }) { Text("ИГНОРИРОВАТЬ ЗОНЫ") }
                        }
                    }
                    Text("Справка: η=$eta, kT=$kT, kH=$kH, kW=$kW, P=$pBase Вт, Vmax=$vMax м/с, резерв ${(reserve * 100).roundToInt()}%", color = AssistColors.TextMuted, fontSize = 9.5.sp)
                    Text("Резерв: ${"%.1f".format(r.reserveWh)} Вт·ч · средняя мощность ${"%.1f".format(r.avgPowerW)} Вт", color = AssistColors.TextMuted, fontSize = 9.5.sp)
                }
                if (radiusResult.isNotEmpty()) {
                    Text("МЁРТВЫЕ СЕКТОРА · РАДИУС", color = AssistColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                    if (radiusResult.none { it.reason != null }) {
                        Text("Мёртвых секторов нет", color = AssistColors.Safe, fontSize = 10.sp)
                    } else {
                        radiusResult.filter { it.reason != null }.forEach { s ->
                            Text("${s.azimuthDeg.roundToInt()}° · ${s.reason} · требуется ${s.requiredAltitudeM.takeIf { it.isFinite() }?.roundToInt() ?: "—"} м", color = AssistColors.Warning, fontSize = 10.sp)
                        }
                    }
                }
                if (result != null) {
                    TextButton(onClick = { helpOpen = !helpOpen }) { Text("СПРАВКА ПОЛЁТА") }
                    if (helpOpen) {
                        result?.let { r ->
                            Text("СПРАВКА ПОЛЁТА · все аспекты расчёта", color = AssistColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                            Text("Маршрут: ${r.mode} · точек ${2 + extras.size} · дистанция ${"%.2f".format(r.totalDistanceKm)} км", color = AssistColors.TextSecondary, fontSize = 10.sp)
                            Text("Время: ${RouteCalc.formatMinutes(r.timeMinutes)} · энергия ${"%.1f".format(r.energyWh)} Вт·ч · резерв ${"%.1f".format(r.reserveWh)} Вт·ч · средняя мощность ${"%.1f".format(r.avgPowerW)} Вт", color = AssistColors.TextSecondary, fontSize = 10.sp)
                            Text("Коридор: ${r.corridorAltitudeM.roundToInt()} м MSL · ветер на коридоре ${"%.1f".format(r.windAtCorridorMs)} м/с", color = AssistColors.TextSecondary, fontSize = 10.sp)
                            r.segments.forEach { s ->
                                Text("на отрезке ${s.fromName} → ${s.toName} снижаться не ниже ${s.requiredAltitudeM.roundToInt()} м", color = AssistColors.TextSecondary, fontSize = 10.sp)
                            }
                            Text("Метео: ${r.weatherLine} · ${r.weatherHint ?: "поправка не требуется"}", color = AssistColors.TextSecondary, fontSize = 10.sp)
                            Text("Бесполётные зоны: ${if (repo.prefs.zonesLayerEnabled) "слой включён" else "слой выключен"} · ${r.legalZoneLine}", color = AssistColors.Warning, fontSize = 10.sp)
                            Text("Штраф за нарушение зон: 20–50 тыс. ₽. Решение всегда за пилотом.", color = AssistColors.Warning, fontSize = 10.sp)
                        }
                    }
                }
                message?.let { Text(it, color = AssistColors.Accent, fontSize = 10.sp) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(routeName, { routeName = it }, label = { Text("Название маршрута") }, modifier = Modifier.weight(1f), singleLine = true)
                    TextButton(onClick = {
                        val r = result
                        if (r == null) {
                            message = "Сначала выполните расчёт"
                        } else {
                            val name = routeName.ifBlank { "Маршрут ${RouteCalc.formatTime(System.currentTimeMillis())}" }
                            val inputs = RouteCalcInputs(
                                mode = mode,
                                waypoints = listOf(
                                    RouteWaypoint(latA.toDoubleOrNull() ?: 0.0, lonA.toDoubleOrNull() ?: 0.0, "A"),
                                    RouteWaypoint(latB.toDoubleOrNull() ?: 0.0, lonB.toDoubleOrNull() ?: 0.0, "Б"),
                                ) + extras,
                                batteryCapacityMah = capacity,
                                cellsS = cells,
                                nominalV = cells * 3.7,
                                pBaseW = pBase,
                                eta = eta,
                                kT = kT,
                                kH = kH,
                                kW = kW,
                                vMaxMs = vMax,
                                reserveFraction = reserve,
                                zonesEnabled = repo.prefs.zonesLayerEnabled,
                                useWeatherCorrection = useWeather,
                                weather = RouteWeather(
                                    temperatureC = tempText.toDoubleOrNull() ?: 15.0,
                                    windMs = windText.toDoubleOrNull() ?: 0.0,
                                    humidityPct = humidityText.toDoubleOrNull() ?: 50.0,
                                    pressureHpa = pressureText.toDoubleOrNull() ?: 1013.0,
                                ),
                            )
                            val list = RoutePlanCodec.upsert(
                                RoutePlanCodec.decode(repo.prefs.savedRoutesJson),
                                SavedRoute(UUID.randomUUID().toString(), name, inputs, r, System.currentTimeMillis()),
                            )
                            repo.prefs.savedRoutesJson = RoutePlanCodec.encode(list)
                            message = "Маршрут сохранён: $name"
                        }
                    }) { Text("СОХРАНИТЬ") }
                }
                TextButton(onClick = onDismiss, modifier = Modifier.align(Alignment.End)) { Text("ЗАКРЫТЬ") }
            }
        }
    }
}
