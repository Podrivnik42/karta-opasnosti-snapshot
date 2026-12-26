package ru.kartaopasnosti.ui.updates

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ru.kartaopasnosti.ui.R

const val EXTRA_OPEN_UPDATES = "ru.kartaopasnosti.extra.OPEN_UPDATES"

/** Проверка релиза и показ одного уведомления на code; используется при старте и WorkManager. */
object ReleaseNotificationChecker {
    private const val CHANNEL_ID = "updates"
    private const val CHANNEL_NAME = "Обновления"
    private const val NOTIFICATION_ID = 2008

    suspend fun checkAndNotify(context: Context, currentCode: Int): Boolean = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        val store = ReleaseNotificationPreferences(appContext)
        val policy = ReleaseNotificationPolicy(store, currentCode)
        if (!policy.shouldCheck()) return@withContext false
        val release = runCatching { fetchLatest(context) }.getOrNull() ?: return@withContext false
        if (!policy.shouldNotify(release)) return@withContext false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(appContext, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return@withContext false
        val manager = appContext.getSystemService(NotificationManager::class.java) ?: return@withContext false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, CHANNEL_NAME, NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = "Новые версии ИНФОРМ БЮРО"
                    setShowBadge(true)
                },
            )
        }
        val launch = appContext.packageManager.getLaunchIntentForPackage(appContext.packageName)
            ?: Intent().setClassName(appContext.packageName, "ru.kartaopasnosti.app.MainActivity")
        launch.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        launch.putExtra(EXTRA_OPEN_UPDATES, true)
        val pending = PendingIntent.getActivity(
            appContext, 2008, launch, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val text = releaseNotificationText(release.notes)
        val notification = Notification.Builder(appContext, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_monitoring)
            .setContentTitle("Доступна новая версия ИНФОРМ БЮРО")
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .setContentIntent(pending)
            .setCategory(Notification.CATEGORY_RECOMMENDATION)
            .build()
        manager.notify(NOTIFICATION_ID, notification)
        policy.onShown(release.code!!)
        true
    }

    private fun fetchLatest(context: Context): UpdateRelease = loadLatestWithFallback(
        manifest = { fetchText(context, UPDATE_MANIFEST_URL).let(::parseUpdateManifest) },
        apiFallback = { fetchText(context, UPDATE_API_URL, "application/vnd.github+json").let(::parseLatestRelease) },
    )

    private fun fetchText(context: Context, url: String, accept: String = "application/json"): String {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 15_000
            readTimeout = 20_000
            setRequestProperty("Accept", accept)
            setRequestProperty("User-Agent", "KartaOpasnosti/" + context.packageName)
        }
        try {
            val code = connection.responseCode
            if (code !in 200..299) throw IOException("HTTP $code")
            return connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }
}

class ReleaseNotificationWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        runCatching { ReleaseNotificationChecker.checkAndNotify(applicationContext, currentCode = versionCode()) }
        return Result.success()
    }

    private fun versionCode(): Int = applicationContext.packageManager
        .getPackageInfo(applicationContext.packageName, 0).let {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) it.longVersionCode.toInt() else @Suppress("DEPRECATION") it.versionCode
        }
}

/** Периодическая фоновая проверка раз в 6 часов; работает только при включённом переключателе. */
object ReleaseNotificationScheduler {
    const val WORK_NAME = "inform_buro_release_notifications"
    private const val PERIOD_HOURS = 6L

    fun scheduleIfEnabled(context: Context): Boolean {
        val appContext = context.applicationContext
        if (!ReleaseNotificationPreferences(appContext).notificationsEnabled) {
            WorkManager.getInstance(appContext).cancelUniqueWork(WORK_NAME)
            return false
        }
        val request = PeriodicWorkRequestBuilder<ReleaseNotificationWorker>(PERIOD_HOURS, TimeUnit.HOURS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        WorkManager.getInstance(appContext).enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.UPDATE, request)
        return true
    }
}
