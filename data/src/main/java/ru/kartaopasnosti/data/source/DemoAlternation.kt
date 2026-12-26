package ru.kartaopasnosti.data.source

import android.content.Context

/** Счётчик выданных DEMO-событий. */
interface DemoAlternationStore {
    var count: Int
}

/** Процессное хранилище по умолчанию (для чистых тестов/самостоятельного source). */
class InMemoryDemoAlternationStore(initial: Int = 0) : DemoAlternationStore {
    override var count: Int = initial
}

/**
 * SharedPreferences "demo_alternation": ценность переживает смену источника
 * DEMO↔REMOTE в процессе. MonitoringEngine сбрасывает её один раз при создании
 * процесса — полный перезапуск начинает чередование заново.
 */
class DemoAlternationPreferences(context: Context) : DemoAlternationStore {
    private val prefs = context.applicationContext.getSharedPreferences("demo_alternation", Context.MODE_PRIVATE)
    override var count: Int
        get() = prefs.getInt(KEY_COUNT, 0)
        set(value) { prefs.edit().putInt(KEY_COUNT, value).apply() }
    fun resetAtProcessStart() { prefs.edit().putInt(KEY_COUNT, 0).commit() }
    private companion object { const val KEY_COUNT = "count" }
}

enum class DemoAlternationKind { RANDOM, HOME }

/** 1-е событие (нечётное) — случайное, 2-е (чётное) — домашняя НСО. */
fun demoKindForOrdinal(ordinal: Int): DemoAlternationKind {
    require(ordinal > 0)
    return if (ordinal % 2 == 1) DemoAlternationKind.RANDOM else DemoAlternationKind.HOME
}
