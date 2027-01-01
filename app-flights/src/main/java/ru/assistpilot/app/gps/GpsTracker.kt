package ru.assistpilot.app.gps

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Looper
import androidx.core.content.ContextCompat
import ru.assistpilot.app.logging.AppLog

/**
 * GPS-трекер (ТЗ-1 §4): по умолчанию выключен; разрешение запрашивается только при первом
 * включении GPS-кругляша. Использует системный LocationManager (без Google Play Services).
 */
class GpsTracker(private val context: Context) {
    private val locationManager: LocationManager? =
        context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
    private var listener: LocationListener? = null

    fun hasPermission(): Boolean {
        val fine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    fun start(onLocation: (lat: Double, lon: Double) -> Unit): Boolean {
        if (!hasPermission()) return false
        stop()
        val l = object : LocationListener {
            override fun onLocationChanged(location: Location) {
                onLocation(location.latitude, location.longitude)
            }

            @Deprecated("Deprecated in Java")
            override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
            override fun onProviderEnabled(provider: String) {}
            override fun onProviderDisabled(provider: String) {}
        }
        listener = l
        var started = false
        try {
            val lm = locationManager ?: return false
            for (provider in listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)) {
                if (lm.allProviders.contains(provider)) {
                    try {
                        lm.requestLocationUpdates(provider, 1000L, 0.5f, l, Looper.getMainLooper())
                        started = true
                    } catch (t: Throwable) {
                        AppLog.w("GPS", "requestLocationUpdates($provider) failed: ${t.message}")
                    }
                }
            }
            val last: Location? = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
                .mapNotNull { p -> try { lm.getLastKnownLocation(p) } catch (_: Throwable) { null } }
                .maxByOrNull { it.time }
            if (last != null) onLocation(last.latitude, last.longitude)
        } catch (t: Throwable) {
            AppLog.w("GPS", "start failed: ${t.message}")
        }
        AppLog.i("GPS", "tracker started=$started")
        return started
    }

    fun stop() {
        try {
            listener?.let { locationManager?.removeUpdates(it) }
        } catch (_: Throwable) {}
        listener = null
    }
}
