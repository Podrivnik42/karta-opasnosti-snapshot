package ru.kartaopasnosti.data.source

import kotlinx.coroutines.flow.Flow
import ru.kartaopasnosti.data.model.DataSourceMode
import ru.kartaopasnosti.data.model.DangerUpdate

/**
 * Контракт источника данных. Реализации: встроенный генератор DEMO
 * и загрузчик JSON по URL REMOTE.
 */
interface DangerDataSource {
    val mode: DataSourceMode

    /**
     * Создаёт холодный поток обновлений. Подписка запускает работу источника,
     * отмена подписки останавливает таймеры и сетевые запросы.
     */
    fun observe(): Flow<DangerUpdate>
}

/**
 * Источник, умеющий по требованию выполнить немедленный запрос вне обычного
 * интервала опроса. REMOTE добавляет к URL cache-busting параметр v=<timestamp>.
 */
interface RefreshableDangerDataSource : DangerDataSource {
    suspend fun refreshNow(): DangerUpdate
}
