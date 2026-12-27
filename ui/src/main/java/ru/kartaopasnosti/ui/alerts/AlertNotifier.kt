package ru.kartaopasnosti.ui.alerts

import android.content.Context
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

/** Интерфейс звуковой/вибрационной сигнализации; в тестах подменяется шпионом. */
interface AlertNotifier {
    /** Обычный новый регион: два коротких бипа и вибрация 300 мс. */
    fun notifyNewAlert()

    /** Новое событие выбранного «Моего региона»: звонкий непрерывный сигнал 5 с и длинная вибрация. */
    fun notifySelectedRegionAlert()

    /** Новое событие на выбранной трассе: системный сигнал трассового приоритета. */
    fun notifyRouteAlert() {
        notifyNewAlert()
    }

    /** Освобождает ToneGenerator и снимает отложенные callbacks. */
    fun release()
}

/**
 * Звук и вибрация v0.9 на ToneGenerator(STREAM_MUSIC).
 *
 * Обычное событие — два коротких бипа TONE_PROP_BEEP и вибрация 300 мс.
 * Событие выбранного региона — непрерывный более высокий/звонкий TONE_PROP_BEEP2
 * в течение 5 секунд и длинный вибрационный импульс 1000 мс; затем сигнал сам
 * прекращается. Особый сигнал прерывает очередь обычных бипов и запускает новый
 * пятисекундный отсчёт при повторном событии.
 */
class ToneAlertNotifier(context: Context) : AlertNotifier {
    private val appContext = context.applicationContext
    private val handler = Handler(Looper.getMainLooper())
    private val toneGenerator: ToneGenerator? = runCatching {
        ToneGenerator(AudioManager.STREAM_MUSIC, TONE_VOLUME)
    }.getOrNull()
    private val vibrator: Vibrator? = resolveVibrator(appContext)

    private var released = false
    private var pendingSequences = 0
    private var sequenceInProgress = false
    private var specialActive = false

    // Поколение отменяет отложенные callbacks прерванного обычного или особого сигнала.
    private var generation = 0L

    override fun notifyNewAlert() {
        if (released) return
        if (Looper.myLooper() != Looper.getMainLooper()) {
            handler.post { notifyNewAlert() }
            return
        }
        pendingSequences++
        if (!sequenceInProgress && !specialActive) startNextSequence()
    }

    override fun notifySelectedRegionAlert() {
        if (released) return
        if (Looper.myLooper() != Looper.getMainLooper()) {
            handler.post { notifySelectedRegionAlert() }
            return
        }
        generation++
        handler.removeCallbacksAndMessages(null)
        pendingSequences = 0
        sequenceInProgress = false
        specialActive = true
        val token = generation

        runCatching {
            toneGenerator?.stopTone()
            toneGenerator?.startTone(ToneGenerator.TONE_PROP_BEEP2, SPECIAL_DURATION_MS.toInt())
        }
        vibrate(SPECIAL_VIBRATION_MS)

        handler.postDelayed({
            if (released || token != generation) return@postDelayed
            runCatching { toneGenerator?.stopTone() }
            specialActive = false
            if (pendingSequences > 0) startNextSequence()
        }, SPECIAL_DURATION_MS)
    }

    override fun notifyRouteAlert() {
        notifyNewAlert()
    }

    private fun startNextSequence() {
        if (released || pendingSequences <= 0) {
            sequenceInProgress = false
            return
        }
        if (specialActive) return
        pendingSequences--
        sequenceInProgress = true
        val token = generation

        playBeep()
        vibrate(VIBRATION_DURATION_MS)
        handler.postDelayed({
            if (released || token != generation) return@postDelayed
            playBeep()
            handler.postDelayed({
                if (released || token != generation) return@postDelayed
                sequenceInProgress = false
                startNextSequence()
            }, SEQUENCE_PAUSE_MS)
        }, BEEP_GAP_MS)
    }

    private fun playBeep() {
        runCatching { toneGenerator?.startTone(ToneGenerator.TONE_PROP_BEEP, BEEP_DURATION_MS) }
    }

    private fun vibrate(durationMs: Long) {
        val device = vibrator ?: return
        if (!device.hasVibrator()) return
        runCatching {
            device.vibrate(
                VibrationEffect.createOneShot(durationMs, VibrationEffect.DEFAULT_AMPLITUDE),
            )
        }
    }

    override fun release() {
        if (released) return
        released = true
        generation++
        pendingSequences = 0
        sequenceInProgress = false
        specialActive = false
        handler.removeCallbacksAndMessages(null)
        runCatching {
            toneGenerator?.stopTone()
            toneGenerator?.release()
        }
    }

    private companion object {
        const val TONE_VOLUME = 85
        const val BEEP_DURATION_MS = 120
        const val BEEP_GAP_MS = 170L
        const val SEQUENCE_PAUSE_MS = 180L
        const val VIBRATION_DURATION_MS = 300L
        const val SPECIAL_DURATION_MS = 5_000L
        const val SPECIAL_VIBRATION_MS = 1_000L

        fun resolveVibrator(context: Context): Vibrator? =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                context.getSystemService(VibratorManager::class.java)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
    }
}
