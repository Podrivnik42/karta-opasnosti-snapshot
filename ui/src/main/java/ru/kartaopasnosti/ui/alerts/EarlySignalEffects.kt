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
import android.speech.tts.TextToSpeech
import java.util.Locale
import ru.kartaopasnosti.data.model.EarlySignal
import ru.kartaopasnosti.data.model.hasOfficialConfirmation
import ru.kartaopasnosti.ui.logging.EventLog
import ru.kartaopasnosti.ui.logging.NoOpEventLog
import ru.kartaopasnosti.ui.roads.routeThreatSpeechText

enum class EarlySoundDecision { MUTED_VIBRATE, WEAK_BEEP, CONFIDENT_TTS }

/** Решение о звуке раннего сигнала: только поднастройка «Звук ранних сигналов». */
fun earlySoundDecision(signal: EarlySignal, earlySoundEnabled: Boolean): EarlySoundDecision = when {
    !earlySoundEnabled -> EarlySoundDecision.MUTED_VIBRATE
    signal.confident -> EarlySoundDecision.CONFIDENT_TTS
    else -> EarlySoundDecision.WEAK_BEEP
}

/** TTS слоя 2 v0.10.45: раннее/подтверждённое — по живой лексике, без канцелярского префикса. */
fun earlySpeechText(signal: EarlySignal): String {
    val lexicon = NotificationLexicon.shared
    val status = if (signal.hasOfficialConfirmation()) NotificationSpeechStatus.CONFIRMED else NotificationSpeechStatus.EARLY
    return lexicon.speechText(status, signal.regionName, lexicon.phraseForEarly(signal))
}

/**
 * Отдельный от боевого конвейера звук раннего слоя.
 * Слабый — один тихий бип 120 мс + вибрация 300 мс; уверенный — короткий TTS + вибрация 300 мс;
 * при выключенной поднастройке — только вибрация 150 мс. Боевые очереди не используются.
 */
class EarlySignalEffects(
    context: Context,
    private val eventLog: EventLog = NoOpEventLog,
) {
    private val appContext = context.applicationContext
    private val handler = Handler(Looper.getMainLooper())
    private val vibrator: Vibrator? = resolveEarlyVibrator(appContext)
    private val toneGenerator: ToneGenerator? = runCatching {
        ToneGenerator(AudioManager.STREAM_MUSIC, WEAK_VOLUME)
    }.getOrNull()
    private val pending = ArrayDeque<String>()
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var ttsUnavailable = false
    private var utteranceCounter = 0L

    init {
        if (Looper.myLooper() == Looper.getMainLooper()) initializeTts() else handler.post { initializeTts() }
    }

    private fun initializeTts() {
        if (tts != null || ttsUnavailable) return
        try {
            tts = TextToSpeech(appContext) { status ->
                handler.post {
                    val engine = tts
                    if (status != TextToSpeech.SUCCESS || engine == null) {
                        ttsUnavailable = true
                        pending.clear()
                        return@post
                    }
                    val language = runCatching { engine.setLanguage(Locale.forLanguageTag("ru-RU")) }
                        .getOrDefault(TextToSpeech.LANG_NOT_SUPPORTED)
                    if (language == TextToSpeech.LANG_MISSING_DATA || language == TextToSpeech.LANG_NOT_SUPPORTED) {
                        ttsUnavailable = true
                        pending.clear()
                        return@post
                    }
                    ttsReady = true
                    while (pending.isNotEmpty()) speakReady(engine, pending.removeFirst())
                }
            }
        } catch (_: Throwable) {
            ttsUnavailable = true
        }
    }

    fun onNewActiveSignals(
        signals: List<EarlySignal>,
        earlySoundEnabled: Boolean,
        routeRefForSignal: (EarlySignal) -> String? = { null },
        routeCityForSignal: (EarlySignal) -> String? = { null },
    ) {
        signals.forEach { signal ->
            when (earlySoundDecision(signal, earlySoundEnabled)) {
                EarlySoundDecision.MUTED_VIBRATE -> {
                    vibrate(150)
                    eventLog.log("R-SIGNAL", "sound_muted id=${signal.id} vibrate=150")
                }
                EarlySoundDecision.WEAK_BEEP -> {
                    vibrate(300)
                    val sent = runCatching {
                        toneGenerator?.startTone(ToneGenerator.TONE_PROP_BEEP, 120) == true
                    }.getOrDefault(false)
                    eventLog.log("R-SIGNAL", "sound_weak id=${signal.id} beepMs=120 gain=quiet")
                    eventLog.log("R-SIGNAL", "beep_sent id=${signal.id} ms=120 sent=$sent")
                }
                EarlySoundDecision.CONFIDENT_TTS -> {
                    vibrate(300)
                    val routeRef = routeRefForSignal(signal)
                    val text = if (routeRef != null) {
                        routeThreatSpeechText(routeRef, signal.regionName, routeCityForSignal(signal))
                    } else earlySpeechText(signal)
                    eventLog.log("R-SIGNAL", "sound_confident id=${signal.id} text=$text")
                    if (Looper.myLooper() != Looper.getMainLooper()) handler.post { speak(text) } else speak(text)
                }
            }
        }
    }

    private fun speak(text: String) {
        val engine = tts
        if (ttsUnavailable || engine == null) return
        if (!ttsReady) {
            if (pending.size >= MAX_PENDING) pending.removeFirst()
            pending.addLast(text)
            return
        }
        speakReady(engine, text)
    }

    private fun speakReady(engine: TextToSpeech, text: String) {
        runCatching {
            engine.setPitch(0.8f)
            engine.setSpeechRate(0.95f)
            engine.speak(text, TextToSpeech.QUEUE_ADD, null, "early_signal_${++utteranceCounter}")
        }.onFailure { eventLog.log("R-SIGNAL", "tts_error ${it.message}") }
    }

    /** Боевой TTS/баннер имеет приоритет: ранний голос останавливается, очередь очищается. */
    fun yieldToBattle() {
        if (pending.isNotEmpty() || ttsReady) {
            pending.clear()
            runCatching { tts?.stop() }
            eventLog.log("R-SIGNAL", "tts_yield_to_battle")
        }
    }

    fun release() {
        pending.clear()
        runCatching { tts?.stop(); tts?.shutdown() }
        runCatching { toneGenerator?.release() }
    }

    private fun vibrate(ms: Long) {
        val device = vibrator ?: return
        if (!device.hasVibrator()) return
        runCatching {
            device.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE))
        }
    }

    private companion object {
        const val WEAK_VOLUME = 35
        const val MAX_PENDING = 3

        fun resolveEarlyVibrator(context: Context): Vibrator? =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                context.getSystemService(VibratorManager::class.java)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
    }
}
