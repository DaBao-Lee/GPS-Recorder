package com.gpscamera.app.location

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Looper
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class LocationSnapshot(
    val latitude: Double,
    val longitude: Double,
    val altitude_m: Double,
    val accuracy_m: Float,
    val time_ms: Long,
    val speed_mps: Double = Double.NaN,
    val bearing_deg: Double = Double.NaN,
    val provider: String = "",
)

const val LOCATION_MAX_AGE_MS = 30_000L
private const val REPLACE_WHEN_STALE_MS = 15_000L
private const val ACCURACY_TOLERANCE = 1.25

fun LocationSnapshot?.isUsable(now_ms: Long): Boolean =
    this != null && now_ms - time_ms <= LOCATION_MAX_AGE_MS

// GPS 与网络定位交替上报：更准的优先，粗定位不能覆盖新鲜的高精度定位
fun isBetterFix(current: LocationSnapshot?, candidate: LocationSnapshot, now_ms: Long): Boolean {
    if (current == null) return true
    if (now_ms - current.time_ms > REPLACE_WHEN_STALE_MS) return true
    if (candidate.time_ms < current.time_ms) return false

    val current_accuracy = current.accuracy_m.takeIf { !it.isNaN() }?.toDouble()
        ?: Double.POSITIVE_INFINITY
    val candidate_accuracy = candidate.accuracy_m.takeIf { !it.isNaN() }?.toDouble()
        ?: Double.POSITIVE_INFINITY
    if (candidate_accuracy * ACCURACY_TOLERANCE < current_accuracy) return true
    if (current_accuracy * ACCURACY_TOLERANCE < candidate_accuracy) return false
    return true
}

class LocationTracker(private val context: Context) {

    private val location_manager: LocationManager =
        context.getSystemService(LocationManager::class.java)
    private val _location = MutableStateFlow<LocationSnapshot?>(null)
    val location: StateFlow<LocationSnapshot?> = _location.asStateFlow()
    private var is_started = false

    private val listener = LocationListener { update -> offer(update) }

    private fun offer(update: Location) {
        val candidate = update.toSnapshot()
        if (isBetterFix(_location.value, candidate, System.currentTimeMillis())) {
            _location.value = candidate
        }
    }

    @SuppressLint("MissingPermission")
    fun start() {
        if (is_started) return
        is_started = true
        val has_fine_location = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
        if (!has_fine_location) return

        for (provider in listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)) {
            if (!location_manager.isProviderEnabled(provider)) continue
            runCatching { location_manager.getLastKnownLocation(provider) }
                .getOrNull()
                ?.let { offer(it) }
            runCatching {
                location_manager.requestLocationUpdates(
                    provider,
                    1000L,
                    0f,
                    listener,
                    Looper.getMainLooper(),
                )
            }
        }
    }

    fun stop() {
        if (!is_started) return
        is_started = false
        runCatching { location_manager.removeUpdates(listener) }
    }
}

internal fun Location.toSnapshot(): LocationSnapshot = LocationSnapshot(
    latitude = latitude,
    longitude = longitude,
    altitude_m = if (hasAltitude()) altitude else Double.NaN,
    accuracy_m = if (hasAccuracy()) accuracy else Float.NaN,
    time_ms = time,
    speed_mps = if (hasSpeed()) speed.toDouble() else Double.NaN,
    bearing_deg = if (hasBearing()) bearing.toDouble() else Double.NaN,
    provider = provider.orEmpty(),
)
