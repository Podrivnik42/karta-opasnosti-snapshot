package ru.kartaopasnosti.ui.autozoom

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import ru.kartaopasnosti.data.model.DangerEvent
import ru.kartaopasnosti.ui.map.CameraPose
import ru.kartaopasnosti.ui.map.MapCameraModel

/**
 * Команда камере от планировщика автозума.
 *
 * @param targetRegionCode регион, который нужно показать крупным планом; null — обзор.
 * @param returnToOverview true означает, что завершившийся тур нужно плавно вернуть к обзору.
 *   После жеста пользователя этот флаг равен false, чтобы карта не «вырывалась» из рук.
 */
data class AutoZoomSnapshot(
    val targetRegionCode: String? = null,
    val returnToOverview: Boolean = false,
    /** id события плашки, сменившей активный элемент конвейера v0.9.9. */
    val targetEventId: Long? = null,
)

/** 2Б-30 A3: автозум тревоги не выше 68% максимального диапазона (logZoom ≤ 4.08). */
const val ALARM_AUTO_ZOOM_MAX_FRACTION: Float = 0.68f
val ALARM_AUTO_ZOOM_MAX_LOG_ZOOM: Float =
    MapCameraModel.MAX_LOG_ZOOM * ALARM_AUTO_ZOOM_MAX_FRACTION

/** Крупные регионы остаются ниже cap, мелкие ограничиваются 68% максимума. */
fun alarmAutoZoomPose(fit: CameraPose): CameraPose =
    fit.copy(logZoom = minOf(fit.logZoom, ALARM_AUTO_ZOOM_MAX_LOG_ZOOM))

/**
 * v0.10.21: переходы камеры по плашке. Показ тревоги — зум к региону;
 * скрытие плашки (после TTS/таймера) — команда плавного возврата к fit-обзору.
 * Новая тревога при активном возврате заменяет его новым зумом.
 */
fun autoZoomAfterBanner(
    previous: AutoZoomSnapshot,
    event: DangerEvent?,
    autoZoomEnabled: Boolean,
): AutoZoomSnapshot = when {
    !autoZoomEnabled -> AutoZoomSnapshot()
    event != null -> if (event.id != previous.targetEventId) {
        AutoZoomSnapshot(targetRegionCode = event.regionCode, returnToOverview = false, targetEventId = event.id)
    } else previous
    previous.targetRegionCode != null || previous.targetEventId != null ->
        AutoZoomSnapshot(targetRegionCode = null, returnToOverview = true)
    else -> previous
}

/**
 * Планировщик очереди автозума.
 *
 * При первой активности региона в нём он ставится в очередь. Каждый регион
 * удерживается [dwellMillis] (по умолчанию 5 секунд), после чего камера
 * переходит к следующему активному региону из очереди. Когда очередь пуста,
 * выдаётся команда на возврат к обзору России. Истёкшие угрозы пропускаются,
 * а досрочно отменённая угроза освобождает камеру для следующей в очереди.
 *
 * Жест пользователя вызывает [cancelByUser] и отменяет только текущий тур;
 * новые тревоги по-прежнему смогут запускать автозум.
 */
class AutoZoomCoordinator(
    private val scope: CoroutineScope,
    private val dwellMillis: Long = DEFAULT_DWELL_MILLIS,
    private val onSnapshot: (AutoZoomSnapshot) -> Unit = {},
) {
    var snapshot: AutoZoomSnapshot = AutoZoomSnapshot()
        private set

    private val queue = ArrayDeque<String>()
    private var enabled: Boolean? = null
    private var knownActive: Set<String> = emptySet()
    private var active: Set<String> = emptySet()
    private var dwellJob: Job? = null

    init {
        require(dwellMillis > 0L) { "Время удержания автозума должно быть положительным" }
    }

    /**
     * Сообщает планировщику новый список активных регионов (в порядке появления)
     * и текущее значение настройки автозума.
     */
    fun update(activeRegionsInOrder: List<String>, autoZoomEnabled: Boolean) {
        val newActive = activeRegionsInOrder.toSet()
        val wasEnabled = enabled
        active = newActive

        if (!autoZoomEnabled) {
            enabled = false
            knownActive = newActive
            queue.clear()
            cancelDwell()
            if (snapshot.targetRegionCode != null) {
                // Выключение настройки во время показа возвращает пользователя к обзору.
                publish(AutoZoomSnapshot(targetRegionCode = null, returnToOverview = true))
            }
            return
        }

        enabled = true
        val newlyActive = if (wasEnabled == true) {
            activeRegionsInOrder.filter { it !in knownActive }
        } else {
            // При включении настройки ставим в очередь уже действующие угрозы.
            activeRegionsInOrder
        }
        knownActive = newActive
        enqueue(newlyActive)

        val current = snapshot.targetRegionCode
        when {
            current == null -> if (queue.isNotEmpty()) startNext()
            current !in newActive -> {
                // Угроза в текущем регионе закончилась — сразу переходим к следующей.
                cancelDwell()
                startNext()
            }
        }
    }

    /** Жест пользователя или кнопка ручного управления останавливает текущий тур. */
    fun cancelByUser() {
        queue.clear()
        cancelDwell()
        if (snapshot != AutoZoomSnapshot()) {
            publish(AutoZoomSnapshot())
        }
    }

    private fun enqueue(codes: List<String>) {
        codes.forEach { code ->
            if (code != snapshot.targetRegionCode && code !in queue) queue.addLast(code)
        }
    }

    private fun startNext() {
        cancelDwell()
        while (queue.isNotEmpty()) {
            val code = queue.removeFirst()
            if (code !in active) continue
            publish(AutoZoomSnapshot(targetRegionCode = code, returnToOverview = false))
            dwellJob = scope.launch {
                delay(dwellMillis)
                dwellJob = null
                // Пока ждали, цель могла быть снята жестом или отключением настройки.
                if (snapshot.targetRegionCode == code) startNext()
            }
            return
        }
        // Очередь закончилась: если до этого был показан регион, возвращаемся к обзору.
        if (snapshot.targetRegionCode != null) {
            publish(AutoZoomSnapshot(targetRegionCode = null, returnToOverview = true))
        }
    }

    private fun cancelDwell() {
        dwellJob?.cancel()
        dwellJob = null
    }

    private fun publish(next: AutoZoomSnapshot) {
        if (next == snapshot) return
        snapshot = next
        onSnapshot(next)
    }

    companion object {
        const val DEFAULT_DWELL_MILLIS = 5_000L
    }
}
