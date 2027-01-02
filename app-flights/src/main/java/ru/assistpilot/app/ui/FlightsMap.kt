package ru.assistpilot.app.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import ru.assistpilot.app.logging.AppLog
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import ru.assistpilot.app.data.AppRepository
import ru.assistpilot.app.geo.LatLon
import ru.assistpilot.app.layers.GeoJsonValidator
import ru.assistpilot.app.layers.ImportedLayer
import ru.assistpilot.app.layers.LayerFormat
import ru.assistpilot.app.layers.LayerType
import ru.assistpilot.app.layers.ZoneCategory
import ru.assistpilot.app.layers.ZoneImportParser
import ru.assistpilot.app.layers.ZoneGeometry
import ru.assistpilot.app.offline.OfflinePolicy
import ru.assistpilot.app.ui.theme.AssistColors
import java.io.File
import kotlin.math.PI
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.sinh
import kotlin.math.tan

/** Контроллер камеры/карты: базовая точка = центр экрана (прицел). */
class FlightsMapController {
    var map: MapLibreMap? = null
        private set
    var ready by mutableStateOf(false)
        private set
    var cameraTick by mutableIntStateOf(0)
        private set
    var onCameraMove: ((LatLon, Double) -> Unit)? = null
    var onCameraIdle: ((LatLon, Double) -> Unit)? = null
    var onStyleError: ((String) -> Unit)? = null
    var onMapTap: ((LatLon) -> Unit)? = null

    fun attach(m: MapLibreMap) {
        map = m
    }

    fun markReady() {
        ready = true
    }

    fun notifyMove(cam: CameraPosition) {
        val target = cam.target ?: return
        cameraTick++
        onCameraMove?.invoke(LatLon(target.latitude, target.longitude), cam.zoom)
    }

    fun notifyIdle(cam: CameraPosition) {
        val target = cam.target ?: return
        cameraTick++
        onCameraIdle?.invoke(LatLon(target.latitude, target.longitude), cam.zoom)
    }

    fun moveTo(lat: Double, lon: Double, zoom: Double? = null, animate: Boolean = true) {
        val m = map ?: return
        val builder = CameraPosition.Builder(m.cameraPosition).target(LatLng(lat, lon))
        if (zoom != null) builder.zoom(zoom)
        val pos = builder.build()
        val update = CameraUpdateFactory.newCameraPosition(pos)
        if (animate) m.animateCamera(update, 450) else m.moveCamera(update)
    }

    fun currentZoom(): Double = map?.cameraPosition?.zoom ?: 6.0
}

@Composable
fun FlightsMapView(
    controller: FlightsMapController,
    initialLat: Double,
    initialLon: Double,
    initialZoom: Double,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var mapView by remember { mutableStateOf<MapView?>(null) }
    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            MapView(ctx).also { mv ->
                mapView = mv
                mv.onCreate(null)
                try {
                    mv.addOnDidFailLoadingMapListener { msg ->
                        AppLog.e("MAP", "didFailLoadingMap: $msg")
                    }
                    mv.addOnDidFinishLoadingStyleListener {
                        AppLog.i("MAP", "didFinishLoadingStyle")
                    }
                } catch (t: Throwable) {
                    AppLog.w("MAP", "listener registration failed: ${t.message}")
                }
                mv.getMapAsync { map ->
                    AppLog.i("MAP", "onMapReady callback")
                    controller.attach(map)
                    map.uiSettings.isRotateGesturesEnabled = false
                    map.uiSettings.isTiltGesturesEnabled = false
                    map.uiSettings.isCompassEnabled = false
                    map.cameraPosition = CameraPosition.Builder()
                        .target(LatLng(initialLat, initialLon))
                        .zoom(initialZoom)
                        .build()
                    map.addOnCameraMoveListener { controller.notifyMove(map.cameraPosition) }
                    map.addOnCameraIdleListener { controller.notifyIdle(map.cameraPosition) }
                    try {
                        map.addOnMapClickListener { latLng ->
                            val callback = controller.onMapTap
                            if (callback != null) {
                                callback(LatLon(latLng.latitude, latLng.longitude))
                                true
                            } else false
                        }
                    } catch (_: Throwable) {}
                    try {
                        map.setStyle(Style.Builder().fromUri(OfflinePolicy.STYLE_URL)) {
                            AppLog.i("MAP", "style loaded: ${OfflinePolicy.STYLE_URL}")
                            controller.markReady()
                        }
                    } catch (t: Throwable) {
                        AppLog.e("MAP", "setStyle failed", t)
                        controller.onStyleError?.invoke(t.message ?: "ошибка стиля карты")
                    }
                }
            }
        },
    )
    DisposableEffect(lifecycleOwner, mapView) {
        val mv = mapView
        if (mv != null) {
            // Если activity уже в STARTED/RESUMED к моменту подписки, догоняем жизненный цикл MapView.
            val state = lifecycleOwner.lifecycle.currentState
            if (state.isAtLeast(Lifecycle.State.STARTED)) mv.onStart()
            if (state.isAtLeast(Lifecycle.State.RESUMED)) mv.onResume()
        }
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> mv?.onStart()
                Lifecycle.Event.ON_RESUME -> mv?.onResume()
                Lifecycle.Event.ON_PAUSE -> mv?.onPause()
                Lifecycle.Event.ON_STOP -> mv?.onStop()
                Lifecycle.Event.ON_DESTROY -> mv?.onDestroy()
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            // Промежуточный перезапуск эффекта (смена ключа) не должен уничтожать MapView:
            // иначе повторный запуск получит destroyed=true. Уничтожение — по ON_DESTROY activity.
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }
    // Реальное покидание композиции (например, экран блокировки) — корректно освобождаем MapView.
    DisposableEffect(Unit) {
        onDispose {
            try { mapView?.onStop() } catch (_: Throwable) {}
            try { mapView?.onDestroy() } catch (_: Throwable) {}
        }
    }
}

private data class ZoneDrawLayer(val layer: ImportedLayer, val geometry: ZoneGeometry)

/** Оверлеи слоёв поверх базовой карты: растровые MBTiles (база) → зоны (третий слой сверху). */
@Composable
fun MapOverlays(
    controller: FlightsMapController,
    layers: List<ImportedLayer>,
    repo: AppRepository,
    modifier: Modifier = Modifier,
    showZones: Boolean = true,
    gpsPoint: LatLon? = null,
    manualStartPoint: LatLon? = null,
) {
    val zoneKey = if (!showZones) "" else layers.filter { it.type == LayerType.ZONES && it.visible }
        .joinToString("|") { "${it.id}:${it.path}:${it.format}:${it.zoneCategory}" }
    val zoneLayers: List<ZoneDrawLayer> = remember(zoneKey) {
        if (!showZones) return@remember emptyList()
        layers.filter { it.type == LayerType.ZONES && it.visible }.mapNotNull { layer ->
            try {
                val text = File(layer.path).readText(Charsets.UTF_8)
                val geometry = if (layer.format == LayerFormat.KML) {
                    ZoneImportParser.parse(text, LayerFormat.KML).takeIf { it.ok }?.geometry
                } else {
                    GeoJsonValidator.parseZones(text)
                }
                geometry?.let { ZoneDrawLayer(layer, it) }
            } catch (_: Throwable) { null }
        }
    }
    val bitmapCache = remember { object : LinkedHashMap<String, Bitmap>(24, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Bitmap>?): Boolean = size > 48
    } }

    Canvas(modifier = modifier) {
        // Чтение tick в DrawScope: перерисовка при движении камеры.
        val tick = controller.cameraTick
        if (tick < 0) return@Canvas
        val map = controller.map ?: return@Canvas
        val projection = map.projection
        val camera = map.cameraPosition

        // 1) Растровые MBTiles (база) — тайлы из приватного хранилища.
        for (layer in layers.filter { it.type == LayerType.BASE && it.raster && it.visible }) {
            val minZ = layer.minZoom ?: 5
            val maxZ = layer.maxZoom ?: 16
            val z = camera.zoom.toInt().coerceIn(minZ, maxZ)
            val n = 1 shl z
            val center = camera.target ?: return@Canvas
            val cx = ((center.longitude + 180.0) / 360.0 * n).toInt()
            val rad = Math.toRadians(center.latitude.coerceIn(-85.0511, 85.0511))
            val cy = ((1.0 - ln(tan(rad) + 1.0 / cos(rad)) / PI) / 2.0 * n).toInt()
            for (dx in -2..2) for (dy in -2..2) {
                val x = (cx + dx).mod(n)
                val y = cy + dy
                if (y !in 0 until n) continue
                val key = "${layer.id}:$z:$x:$y"
                val bmp = synchronized(bitmapCache) { bitmapCache[key] }
                    ?: repo.decodeRasterTile(layer, z, x, y)?.also { b -> synchronized(bitmapCache) { bitmapCache[key] = b } }
                    ?: continue
                val lonW = x.toDouble() / n * 360.0 - 180.0
                val lonE = (x + 1.0) / n * 360.0 - 180.0
                val latN = Math.toDegrees(atan(sinh(PI * (1.0 - 2.0 * y / n))))
                val latS = Math.toDegrees(atan(sinh(PI * (1.0 - 2.0 * (y + 1.0) / n))))
                val nw = projection.toScreenLocation(LatLng(latN, lonW))
                val se = projection.toScreenLocation(LatLng(latS, lonE))
                val left = nw.x.toInt()
                val top = nw.y.toInt()
                val width = (se.x - nw.x).toInt()
                val height = (se.y - nw.y).toInt()
                if (width <= 0 || height <= 0) continue
                if (left > size.width || top > size.height || left + width < 0 || top + height < 0) continue
                drawImage(
                    image = bmp.asImageBitmap(),
                    dstOffset = IntOffset(left, top),
                    dstSize = IntSize(width, height),
                    alpha = 0.82f,
                    filterQuality = FilterQuality.Low,
                )
            }
        }

        // 2) Бесполётные зоны — поверх базы и высот; цвет по типу слоя (красный/оранжевый/зелёный).
        for (drawLayer in zoneLayers) {
            val color = Color(ZoneCategory.colorArgb(drawLayer.layer.zoneCategory))
            val fill = color.copy(alpha = ZoneCategory.fillAlpha(drawLayer.layer.zoneCategory))
            for (polygon in drawLayer.geometry.polygons) {
                val path = Path().apply { fillType = PathFillType.EvenOdd }
                var hasPoints = false
                for (ring in polygon) {
                    if (ring.size < 3) continue
                    for ((i, p) in ring.withIndex()) {
                        val sp = projection.toScreenLocation(LatLng(p.lat, p.lon))
                        if (i == 0) path.moveTo(sp.x, sp.y) else path.lineTo(sp.x, sp.y)
                        hasPoints = true
                    }
                    path.close()
                }
                if (hasPoints) {
                    drawPath(path, color = fill)
                    drawPath(path, color = color, style = Stroke(width = 1.5.dp.toPx()))
                }
            }
            for (line in drawLayer.geometry.lines) {
                if (line.size < 2) continue
                val path = Path()
                for ((i, p) in line.withIndex()) {
                    val sp = projection.toScreenLocation(LatLng(p.lat, p.lon))
                    if (i == 0) path.moveTo(sp.x, sp.y) else path.lineTo(sp.x, sp.y)
                }
                drawPath(path, color = color, style = Stroke(width = 2.dp.toPx()))
            }
            for (p in drawLayer.geometry.points) {
                val sp = projection.toScreenLocation(LatLng(p.lat, p.lon))
                drawCircle(color = color, radius = 5.dp.toPx(), center = Offset(sp.x, sp.y))
                drawCircle(color = Color.White.copy(alpha = 0.85f), radius = 1.8.dp.toPx(), center = Offset(sp.x, sp.y))
            }
        }

        // 3) Маркер точки позиционирования GPS — отдельно от прицела базовой точки (центр экрана).
        gpsPoint?.let { gp ->
            val sp = projection.toScreenLocation(LatLng(gp.lat, gp.lon))
            if (sp.x in -40f..(size.width + 40f) && sp.y in -40f..(size.height + 40f)) {
                drawCircle(Color(0xCC040A12), radius = 11.dp.toPx(), center = Offset(sp.x, sp.y))
                drawCircle(AssistColors.Accent.copy(alpha = 0.30f), radius = 10.dp.toPx(), center = Offset(sp.x, sp.y))
                drawCircle(AssistColors.Accent, radius = 6.5.dp.toPx(), center = Offset(sp.x, sp.y))
                drawCircle(Color.White, radius = 2.2.dp.toPx(), center = Offset(sp.x, sp.y))
            }
        }
        // Ручная точка старта (REV.3, GPS выкл.) — отдельный маркер, не прицел и не GPS-точка.
        manualStartPoint?.let { sp ->
            val screen = projection.toScreenLocation(LatLng(sp.lat, sp.lon))
            if (screen.x in -40f..(size.width + 40f) && screen.y in -40f..(size.height + 40f)) {
                drawCircle(Color(0xCC040A12), radius = 11.dp.toPx(), center = Offset(screen.x, screen.y))
                drawCircle(Color(0xFFE67E22), radius = 8.dp.toPx(), center = Offset(screen.x, screen.y))
                drawCircle(Color.White, radius = 3.dp.toPx(), center = Offset(screen.x, screen.y))
                drawLine(Color.White, Offset(screen.x, screen.y - 14.dp.toPx()), Offset(screen.x, screen.y - 8.dp.toPx()), 2.dp.toPx())
            }
        }
    }
}
