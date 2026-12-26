package ru.kartaopasnosti.data.model

/**
 * Состояние монитора тревог: активные угрозы, лента и сведения о соединении.
 *
 * @param active активные угрозы в порядке появления; по этому порядку строится очередь плашек.
 * @param events последние события, сначала самые новые.
 * @param nextEventId внутренний счётчик для стабильных ключей списка.
 */
data class DangerMonitorState(
    val active: List<ActiveDanger> = emptyList(),
    val events: List<DangerEvent> = emptyList(),
    val connection: ConnectionStatus = ConnectionStatus.CONNECTING,
    val errorMessage: String? = null,
    val lastSuccessAt: Long? = null,
    val nextEventId: Long = 1L,
)
