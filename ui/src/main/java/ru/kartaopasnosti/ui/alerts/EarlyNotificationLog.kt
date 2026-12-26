package ru.kartaopasnosti.ui.alerts

import ru.kartaopasnosti.data.model.EarlySignal
import ru.kartaopasnosti.data.model.EarlySignalStatus
import ru.kartaopasnosti.ui.logging.EventLog
import ru.kartaopasnosti.ui.logging.NoOpEventLog

/**
 * Диагностика жизненного цикла системных уведомлений слоя 2 в ленте.
 * Пишет в тот же FileEventLog, что и боевой конвейер, тегом R-SIGNAL.
 * Баннерные planned-события логирует EarlyBannerController.
 */
class EarlyNotificationLog(private val eventLog: EventLog = NoOpEventLog) {
    private val applied = HashSet<String>()
    private val finished = HashSet<String>()
    private val confirmed = HashSet<String>()

    fun reset() {
        applied.clear()
        finished.clear()
        confirmed.clear()
    }

    /** Вызывать после apply/tick/reconcileOfficial с тем же now, что и у монитора. */
    fun sync(signals: List<EarlySignal>, now: Long) {
        signals.forEach { signal ->
            if (signal.status == EarlySignalStatus.ACTIVE && applied.add(signal.id)) {
                eventLog.log(
                    TAG,
                    "notification_ttl_applied id=${signal.id} activated_at=${signal.activatedAt} " +
                        "expires_at=${signal.notificationExpiresAt} ttlMs=${signal.notificationExpiresAt - signal.activatedAt}",
                )
            }
            if (signal.id in applied && signal.id !in finished) {
                val ttlEnded = signal.status == EarlySignalStatus.EXPIRED_DISPLAY ||
                    signal.status == EarlySignalStatus.EXPIRED_UNCONFIRMED ||
                    (signal.status == EarlySignalStatus.ACTIVE && now >= signal.notificationExpiresAt)
                when {
                    ttlEnded -> {
                        finished += signal.id
                        eventLog.log(TAG, "notification_ttl_expired id=${signal.id} reason=ttl_15m")
                    }
                    signal.status == EarlySignalStatus.CLEARED_BY_SOURCE -> {
                        finished += signal.id
                        eventLog.log(TAG, "notification_ttl_cancelled id=${signal.id} reason=source_cancel")
                    }
                }
            }
            if (signal.status == EarlySignalStatus.CONFIRMED_OFFICIAL && confirmed.add(signal.id)) {
                eventLog.log(
                    TAG,
                    "notification_confirmed id=${signal.id} badge=${signal.notificationBadge ?: "подтверждено официально"}",
                )
            }
        }
    }

    private companion object {
        const val TAG = "R-SIGNAL"
    }
}
