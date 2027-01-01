package ru.assistpilot.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.core.view.WindowCompat
import org.maplibre.android.MapLibre
import ru.assistpilot.app.data.AppRepository
import ru.assistpilot.app.logging.AppLog
import ru.assistpilot.app.ui.FlightsApp
import ru.assistpilot.app.ui.theme.AssistTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        AppLog.init(applicationContext)
        AppLog.i("APP", "start version=${BuildConfig.VERSION_NAME} code=${BuildConfig.VERSION_CODE}")
        try {
            MapLibre.getInstance(applicationContext)
        } catch (t: Throwable) {
            AppLog.e("MAP", "MapLibre init failed", t)
        }
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val repo = AppRepository(applicationContext)
        setContent {
            AssistTheme {
                FlightsApp(repo)
            }
        }
    }

    override fun onStart() {
        super.onStart()
        AppLog.i("APP", "onStart")
    }

    override fun onStop() {
        super.onStop()
        AppLog.i("APP", "onStop")
    }
}
