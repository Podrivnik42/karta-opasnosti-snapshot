package ru.kartaopasnosti.ui.alerts

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale
import ru.kartaopasnosti.data.model.DangerEvent
import ru.kartaopasnosti.data.model.DangerLevel
import ru.kartaopasnosti.data.model.DangerType
import ru.kartaopasnosti.ui.logging.EventLog
import ru.kartaopasnosti.ui.logging.NoOpEventLog
import ru.kartaopasnosti.ui.roads.routeThreatSpeechText

/** Подготовленная для TTS фраза и её pitch (rate общий — [DangerSpeech.SPEECH_RATE]). */
data class SpeechUtterance(
    val text: String,
    val pitch: Float,
    val eventId: Long? = null,
)

data class SpeechCompletion(val success: Boolean, val reason: String? = null)

/**
 * Канонические фразы озвучки v0.9.1. Полные слова, без сокращений и аббревиатур.
 * Озвучиваются только новые ALERT; отбой и дубликаты остаются без голоса.
 */
object DangerSpeech {
    const val DEFAULT_PITCH = 0.8f
    const val IMPORTANT_REGION_PITCH = 0.66f
    const val SPEECH_RATE = 0.95f

    fun utterance(
        event: DangerEvent,
        isUsersRegion: Boolean,
        cityName: String? = null,
    ): SpeechUtterance {
        val dangerPhrase = when (event.dangerType) {
            DangerType.DRONE -> if (event.level == DangerLevel.ATTACK) {
                "Опасность атаки беспилотных летательных аппаратов"
            } else {
                "Объявлена беспилотная опасность"
            }

            DangerType.MISSILE -> if (event.level == DangerLevel.ATTACK) {
                "Ракетная опасность"
            } else {
                "Объявлена ракетная опасность"
            }

            DangerType.AIR -> if (event.level == DangerLevel.ATTACK) {
                "Воздушная тревога"
            } else {
                "Объявлена воздушная опасность"
            }

            DangerType.AVIATION -> if (event.level == DangerLevel.ATTACK) {
                "Авиационная опасность"
            } else {
                "Объявлена авиационная опасность"
            }
        }
        val attention = if (isUsersRegion) "Внимание! " else ""
        val base = "${event.regionName}. $attention$dangerPhrase"
        val text = if (!cityName.isNullOrBlank()) {
            // Название города — отдельным предложением ПОСЛЕ канонической фразы;
            // сама фраза, «Внимание!» и pitch не изменяются.
            "$base. ${cityName.trim()}."
        } else {
            base
        }
        return SpeechUtterance(
            text = text,
            pitch = if (isUsersRegion) IMPORTANT_REGION_PITCH else DEFAULT_PITCH,
            eventId = event.id,
        )
    }
}

/** Произносит каноническую фразу для нового события; не бросает исключений наружу. */
fun interface EventSpeechAnnouncer {
    fun announce(event: DangerEvent, isUsersRegion: Boolean, cityName: String?)

    /** Трассовый TTS; по умолчанию — обычная фраза (для тестовых/legacy announcer). */
    fun announceRouteThreat(event: DangerEvent, routeRef: String, regionName: String, cityName: String? = null) {
        announce(event, false, null)
    }
}

interface CompletionAwareSpeechAnnouncer : EventSpeechAnnouncer {
    fun announceWithCompletion(
        event: DangerEvent,
        isUsersRegion: Boolean,
        cityName: String?,
        onFinished: (SpeechCompletion) -> Unit,
    )

    fun stopSpeech()

    fun announceRouteThreatWithCompletion(
        event: DangerEvent,
        routeRef: String,
        regionName: String,
        cityName: String? = null,
        onFinished: (SpeechCompletion) -> Unit,
    ) {
        announceWithCompletion(event, false, null, onFinished)
    }
}

/**
 * Системный TextToSpeech по умолчанию, русский язык, pitch 0.8/0.66 и rate 0.95.
 *
 * Инициализация асинхронная. До готовности движка новые фразы накапливаются в короткой
 * очереди и произносятся после успешного onInit. Если конструктор/движок не
 * инициализировался, русский язык отсутствует или speak вернул ERROR, TTS молча
 * отключается — существующий обычный бип/вибрация и особый сигнал не затрагиваются.
 */
class AndroidTextToSpeechAnnouncer(
    context: Context,
    private val eventLog: EventLog = NoOpEventLog,
) : CompletionAwareSpeechAnnouncer {
    private enum class State { INITIALIZING, READY, UNAVAILABLE }

    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val pending = ArrayDeque<Pair<SpeechUtterance, (SpeechCompletion) -> Unit>>()
    private var textToSpeech: TextToSpeech? = null
    private var state = State.INITIALIZING
    private var utteranceCounter = 0L
    private var speechGeneration = 0L
    private val inFlight = mutableMapOf<String, SpeechUtterance>()
    private val completionCallbacks = mutableMapOf<String, (SpeechCompletion) -> Unit>()
    private val startedAt = mutableMapOf<String, Long>()

    init {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            initialize()
        } else {
            mainHandler.post { initialize() }
        }
    }

    private fun initialize() {
        if (state != State.INITIALIZING || textToSpeech != null) return
        try {
            // Конструктор без engine выбирает системный движок по умолчанию.
            textToSpeech = TextToSpeech(appContext) { status ->
                mainHandler.post { onInitialized(status) }
            }
        } catch (_: Throwable) {
            becomeUnavailable()
        }
    }

    private fun onInitialized(status: Int) {
        if (state != State.INITIALIZING) return
        val engine = textToSpeech
        if (status != TextToSpeech.SUCCESS || engine == null) {
            becomeUnavailable()
            return
        }
        val languageResult = runCatching {
            engine.setLanguage(Locale.forLanguageTag("ru-RU"))
        }.getOrDefault(TextToSpeech.LANG_NOT_SUPPORTED)
        if (languageResult == TextToSpeech.LANG_MISSING_DATA ||
            languageResult == TextToSpeech.LANG_NOT_SUPPORTED
        ) {
            becomeUnavailable()
            return
        }
        runCatching {
            engine.setPitch(DangerSpeech.DEFAULT_PITCH)
            engine.setSpeechRate(DangerSpeech.SPEECH_RATE)
            engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String) {
                    mainHandler.post {
                        val utterance = inFlight[utteranceId] ?: return@post
                        startedAt[utteranceId] = SystemClock.elapsedRealtime()
                        eventLog.log(
                            "Banner",
                            "TTS начата: id=${utterance.eventId}, chars=${utterance.text.length}",
                        )
                    }
                }

                override fun onDone(utteranceId: String) {
                    mainHandler.post {
                        val utterance = inFlight.remove(utteranceId) ?: return@post
                        val started = startedAt.remove(utteranceId)
                        val actual = started?.let { SystemClock.elapsedRealtime() - it } ?: 0L
                        eventLog.log("Banner", "TTS завершена: id=${utterance.eventId}, actual=$actual")
                        completionCallbacks.remove(utteranceId)?.invoke(SpeechCompletion(true))
                    }
                }

                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String) {
                    onTtsError(utteranceId, "engine error")
                }

                override fun onError(utteranceId: String, errorCode: Int) {
                    onTtsError(utteranceId, "errorCode=$errorCode")
                }
            })
        }
        state = State.READY
        while (pending.isNotEmpty()) {
            val (utterance, callback) = pending.removeFirst()
            speakReady(engine, utterance, callback)
        }
    }

    override fun announce(event: DangerEvent, isUsersRegion: Boolean, cityName: String?) {
        announceWithCompletion(event, isUsersRegion, cityName) { }
    }

    override fun announceWithCompletion(
        event: DangerEvent,
        isUsersRegion: Boolean,
        cityName: String?,
        onFinished: (SpeechCompletion) -> Unit,
    ) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post { announceWithCompletion(event, isUsersRegion, cityName, onFinished) }
            return
        }
        val utterance = DangerSpeech.utterance(event, isUsersRegion, cityName)
        speakOrQueue(utterance, onFinished)
    }

    override fun announceRouteThreat(event: DangerEvent, routeRef: String, regionName: String, cityName: String?) {
        announceRouteThreatWithCompletion(event, routeRef, regionName, cityName) { }
    }

    override fun announceRouteThreatWithCompletion(
        event: DangerEvent,
        routeRef: String,
        regionName: String,
        cityName: String?,
        onFinished: (SpeechCompletion) -> Unit,
    ) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post { announceRouteThreatWithCompletion(event, routeRef, regionName, cityName, onFinished) }
            return
        }
        val utterance = SpeechUtterance(
            text = routeThreatSpeechText(routeRef, regionName, cityName),
            pitch = DangerSpeech.DEFAULT_PITCH,
            eventId = event.id,
        )
        speakOrQueue(utterance, onFinished)
    }

    private fun speakOrQueue(utterance: SpeechUtterance, onFinished: (SpeechCompletion) -> Unit) {
        when (state) {
            State.READY -> {
                val engine = textToSpeech
                if (engine == null) onFinished(SpeechCompletion(false, "TTS unavailable"))
                else speakReady(engine, utterance, onFinished)
            }
            State.INITIALIZING -> {
                if (pending.size >= MAX_PENDING_UTTERANCES) pending.removeFirst()
                pending.addLast(utterance to onFinished)
            }

            State.UNAVAILABLE -> onFinished(SpeechCompletion(false, "TTS unavailable"))
        }
    }

    private fun speakReady(
        engine: TextToSpeech,
        utterance: SpeechUtterance,
        onFinished: (SpeechCompletion) -> Unit,
    ) {
        val utteranceId = "danger_event_${utterance.eventId ?: 0}_${++utteranceCounter}"
        inFlight[utteranceId] = utterance
        completionCallbacks[utteranceId] = onFinished
        val result = runCatching {
            engine.setPitch(utterance.pitch)
            engine.setSpeechRate(DangerSpeech.SPEECH_RATE)
            engine.speak(
                utterance.text,
                TextToSpeech.QUEUE_ADD,
                null,
                utteranceId,
            )
        }.getOrDefault(TextToSpeech.ERROR)
        if (result == TextToSpeech.ERROR) {
            // Обычный бип уже запущен AlertEffects; при ошибке TTS просто молчим.
            inFlight.remove(utteranceId)
            startedAt.remove(utteranceId)
            eventLog.log("Banner", "TTS ошибка: id=${utterance.eventId}, причина=speak returned ERROR")
            completionCallbacks.remove(utteranceId)?.invoke(SpeechCompletion(false, "speak returned ERROR"))
            becomeUnavailable()
        }
    }

    private fun onTtsError(utteranceId: String, reason: String) {
        mainHandler.post {
            val utterance = inFlight.remove(utteranceId) ?: return@post
            startedAt.remove(utteranceId)
            eventLog.log("Banner", "TTS ошибка: id=${utterance.eventId}, причина=$reason")
            completionCallbacks.remove(utteranceId)?.invoke(SpeechCompletion(false, reason))
        }
    }

    override fun stopSpeech() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post { stopSpeech() }
            return
        }
        speechGeneration++
        runCatching { textToSpeech?.stop() }
        inFlight.clear()
        startedAt.clear()
        completionCallbacks.clear()
        val dropped = pending.toList()
        pending.clear()
        dropped.forEach { (_, callback) -> callback(SpeechCompletion(false, "stopped")) }
    }

    private fun becomeUnavailable() {
        state = State.UNAVAILABLE
        completionCallbacks.clear()
        pending.clear()
        val engine = textToSpeech
        textToSpeech = null
        runCatching { engine?.shutdown() }
    }

    private companion object {
        const val MAX_PENDING_UTTERANCES = 12
    }
}
