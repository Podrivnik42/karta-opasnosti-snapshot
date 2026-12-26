package ru.kartaopasnosti.app

import android.graphics.Color
import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import ru.kartaopasnosti.ui.DangerRoute
import ru.kartaopasnosti.ui.DangerViewModel
import ru.kartaopasnosti.ui.LocalAppVersionLabel
import ru.kartaopasnosti.ui.LocalAppVersionCode
import ru.kartaopasnosti.ui.LocalOpenUpdatesRequest
import ru.kartaopasnosti.ui.appVersionLabel
import ru.kartaopasnosti.ui.updates.UpdateManager
import ru.kartaopasnosti.ui.updates.EXTRA_OPEN_UPDATES
import ru.kartaopasnosti.ui.updates.ReleaseNotificationChecker
import ru.kartaopasnosti.ui.updates.ReleaseNotificationScheduler
import ru.kartaopasnosti.ui.monitoring.AppForegroundTracker
import ru.kartaopasnosti.ui.monitoring.MonitoringEngine

/**
 * Единственная Activity приложения. Карта рисуется на весь экран edge-to-edge
 * в portrait и landscape; Activity сообщает движку о пребывании на переднем плане.
 */
class MainActivity : ComponentActivity() {
    private var openUpdatesRequest by mutableIntStateOf(0)
    private val viewModel: DangerViewModel by viewModels {
        DangerViewModel.factory(MonitoringEngine.getInstance(applicationContext))
    }

    override fun onStart() {
        super.onStart()
        AppForegroundTracker.setForeground(true)
    }

    override fun onStop() {
        // При повороте экрана Activity пересоздаётся, но приложение остаётся на переднем плане.
        if (!isChangingConfigurations) {
            AppForegroundTracker.setForeground(false)
        }
        super.onStop()
    }

    override fun onDestroy() {
        if (!isChangingConfigurations) {
            AppForegroundTracker.setForeground(false)
        }
        super.onDestroy()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (intent?.getBooleanExtra(EXTRA_OPEN_UPDATES, false) == true) openUpdatesRequest = 1
        UpdateManager.cleanupOnStart(this)
        ReleaseNotificationScheduler.scheduleIfEnabled(applicationContext)
        lifecycleScope.launch(Dispatchers.IO) {
            ReleaseNotificationChecker.checkAndNotify(applicationContext, BuildConfig.VERSION_CODE)
        }
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        setContent {
            CompositionLocalProvider(
                LocalAppVersionLabel provides appVersionLabel(BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE),
                LocalAppVersionCode provides BuildConfig.VERSION_CODE,
                LocalOpenUpdatesRequest provides openUpdatesRequest,
            ) {
                DisposableEffect(Unit) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    onDispose {
                        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    }
                }
                DangerRoute(viewModel)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra(EXTRA_OPEN_UPDATES, false)) openUpdatesRequest++
    }
}
