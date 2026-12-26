package ru.kartaopasnosti.ui.monitoring

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import ru.kartaopasnosti.ui.R
import ru.kartaopasnosti.ui.logging.EventLogStatus
import ru.kartaopasnosti.ui.logging.formatLogNotificationLine

/**
 * Foreground Service v0.9.2 с типом dataSync.
 *
 * Критичный порядок запуска: канал уведомлений создаётся в onCreate, а
 * startForeground(...) вызывается СРАЗУ в onStartCommand до инициализации движка
 * и любых других действий. Канал — IMPORTANCE_DEFAULT (видимый в шторке);
 * прежний LOW-канал удаляется, поскольку Android не повышает важность канала
 * существующего приложения автоматически. START_STICKY обеспечивает автоперезапуск.
 */
class MonitoringService : Service() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var engine: MonitoringEngine? = null
    private var observingBackgroundSetting = false
    private var observingLogStatus = false
    private var preparationFailure: Throwable? = null

    override fun onCreate() {
        super.onCreate()
        try {
            createNotificationChannel()
        } catch (error: Throwable) {
            preparationFailure = error
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Первое действие в onStartCommand: немедленный foreground-режим с видимым уведомлением.
        try {
            startForegroundCompat(buildNotification(EventLogStatus.Idle))
        } catch (error: Throwable) {
            reportFailureSafely(preparationFailure ?: error)
            stopSelf()
            return START_STICKY
        }
        preparationFailure?.let { error ->
            reportFailureSafely(error)
            stopSelf()
            return START_STICKY
        }

        val monitoringEngine = try {
            MonitoringEngine.getInstance(applicationContext)
        } catch (error: Throwable) {
            reportFailureSafely(error)
            stopSelf()
            return START_STICKY
        }
        engine = monitoringEngine
        val restartedBySystem = intent == null ||
            !intent.getBooleanExtra(EXTRA_USER_START, false)
        monitoringEngine.onServiceStarted(restartedBySystem = restartedBySystem)
        startObservingBackgroundSetting(monitoringEngine)
        startObservingLogStatus(monitoringEngine)
        return START_STICKY
    }

    private fun startObservingBackgroundSetting(monitoringEngine: MonitoringEngine) {
        if (observingBackgroundSetting) return
        observingBackgroundSetting = true
        serviceScope.launch {
            monitoringEngine.userPreferences
                .map { it.backgroundMonitoringEnabled }
                .distinctUntilChanged()
                .collect { enabled ->
                    if (!enabled) stopSelf()
                }
        }
    }

    /**
     * Каждая попытка записи меняет logStatus, но уведомление обновляется не чаще
     * раза в 30 секунд: conflate оставляет последнее состояние, delay задаёт окно.
     */
    private fun startObservingLogStatus(monitoringEngine: MonitoringEngine) {
        if (observingLogStatus) return
        observingLogStatus = true
        serviceScope.launch {
            monitoringEngine.logStatus.collect { status ->
                runCatching {
                    getSystemService(NotificationManager::class.java)?.notify(
                        NOTIFICATION_ID,
                        buildNotification(status),
                    )
                }
                delay(LOG_STATUS_UPDATE_INTERVAL_MS)
            }
        }
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        // Activity удалена из недавних задач — движок должен считать приложение фоновым.
        AppForegroundTracker.setForeground(false)
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        runCatching { engine?.onServiceStopped() }
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun startForegroundCompat(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun reportFailureSafely(error: Throwable) {
        runCatching {
            val target = engine ?: MonitoringEngine.getInstance(applicationContext)
            target.reportServiceFailure(error)
        }
    }

    private fun createNotificationChannel() {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        // Старый LOW-канал нельзя повысить: удаляем его и создаём новый видимый DEFAULT-канал.
        runCatching { manager.deleteNotificationChannel(LEGACY_LOW_CHANNEL_ID) }
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Мониторинг опасностей",
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = "Постоянное уведомление фонового мониторинга «ИНФОРМ БЮРО»"
            setShowBadge(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        manager.createNotificationChannel(channel)
    }

    private fun buildNotification(logStatus: EventLogStatus): Notification {
        val launchIntent = packageManager.getLaunchIntentForPackage(packageName)
        val contentIntent = launchIntent?.let { intent ->
            PendingIntent.getActivity(
                this,
                0,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }
        val logLine = formatLogNotificationLine(logStatus)
        val builder = Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_monitoring)
            .setContentTitle("ИНФОРМ БЮРО: мониторинг активен")
            .setContentText(logLine)
            .setStyle(
                Notification.BigTextStyle().bigText(
                    "Сервис активен · опрос источника каждые 30 секунд\n$logLine",
                ),
            )
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(Notification.CATEGORY_SERVICE)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
        if (contentIntent != null) builder.setContentIntent(contentIntent)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            builder.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
        }
        return builder.build()
    }

    companion object {
        /** true только для явного запуска из Activity; null/false означает перезапуск системой. */
        const val EXTRA_USER_START = "ru.kartaopasnosti.extra.USER_START"

        private const val CHANNEL_ID = "danger_monitoring_foreground_v2"
        private const val LEGACY_LOW_CHANNEL_ID = "danger_monitoring_foreground"
        private const val NOTIFICATION_ID = 1007
        private const val LOG_STATUS_UPDATE_INTERVAL_MS = 30_000L
    }
}

/** Краткая стабильная причина для статуса «Падает: <причина>»; без потери типа исключения. */
fun describeServiceFailure(error: Throwable): String {
    val detail = error.message?.trim()?.takeIf { it.isNotEmpty() } ?: "без описания"
    return "${error.javaClass.simpleName}: $detail"
}
