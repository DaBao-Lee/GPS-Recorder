package com.gpscamera.app.gps

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.widget.RemoteViews
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.gpscamera.app.MainActivity
import com.gpscamera.app.R
import com.gpscamera.app.location.LOCATION_MAX_AGE_MS
import com.gpscamera.app.location.LocationSnapshot
import com.gpscamera.app.location.isBetterFix
import com.gpscamera.app.location.toSnapshot
import com.gpscamera.app.media.VideoTrackPoint
import com.gpscamera.app.media.buildGpsRecordJson
import com.gpscamera.app.media.gpsRecordFileName
import com.gpscamera.app.media.trackPointFrom
import com.gpscamera.app.media.writeSidecarJson
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class GpsRecordService : Service() {

    companion object {
        private const val ACTION_START = "com.gpscamera.app.action.GPS_RECORD_START"
        private const val ACTION_STOP = "com.gpscamera.app.action.GPS_RECORD_STOP"
        private const val CHANNEL_ID = "gps_record"
        private const val NOTIFICATION_ID = 1001

        fun start(context: Context) {
            val intent = Intent(context, GpsRecordService::class.java).setAction(ACTION_START)
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, GpsRecordService::class.java).setAction(ACTION_STOP)
            context.startService(intent)
        }
    }

    private val service_scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var location_manager: LocationManager? = null
    private var wake_lock: PowerManager.WakeLock? = null
    private var sample_job: Job? = null
    private var recording = false
    private var stopping = false
    private var start_ms = 0L
    private val points = mutableListOf<VideoTrackPoint>()
    private var latest_snapshot: LocationSnapshot? = null

    private val listener = LocationListener { location -> offerFix(location) }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> startRecording()
            ACTION_STOP -> stopRecording()
            else -> if (!recording) stopSelf()
        }
        return START_NOT_STICKY
    }

    @SuppressLint("MissingPermission")
    private fun startRecording() {
        if (recording) return
        if (!hasLocationPermission()) {
            stopSelf()
            return
        }
        recording = true
        stopping = false
        start_ms = System.currentTimeMillis()
        points.clear()
        latest_snapshot = null
        GpsRecordRepository.on_started(start_ms)

        createChannel()
        ServiceCompat.startForeground(
            this,
            NOTIFICATION_ID,
            buildNotification(),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION,
        )
        acquireWakeLock()

        val manager = getSystemService(LocationManager::class.java)
        location_manager = manager
        for (provider in listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)) {
            if (!manager.isProviderEnabled(provider)) continue
            runCatching { manager.getLastKnownLocation(provider) }
                .getOrNull()
                ?.let { offerFix(it) }
            runCatching {
                manager.requestLocationUpdates(
                    provider,
                    1000L,
                    0f,
                    listener,
                    Looper.getMainLooper(),
                )
            }
        }

        sample_job = service_scope.launch {
            while (recording) {
                val now_ms = System.currentTimeMillis()
                val snapshot = latest_snapshot?.takeIf { now_ms - it.time_ms <= LOCATION_MAX_AGE_MS }
                points.add(trackPointFrom(now_ms - start_ms, now_ms, snapshot))
                GpsRecordRepository.on_point_count(points.size)
                delay(1000L)
            }
        }
    }

    private fun offerFix(location: Location) {
        val candidate = location.toSnapshot()
        if (isBetterFix(latest_snapshot, candidate, System.currentTimeMillis())) {
            latest_snapshot = candidate
        }
    }

    private fun stopRecording() {
        if (!recording) {
            if (!stopping) stopSelf()
            return
        }
        recording = false
        stopping = true
        sample_job?.cancel()
        sample_job = null
        location_manager?.let { runCatching { it.removeUpdates(listener) } }
        location_manager = null
        releaseWakeLock()

        val end_ms = System.currentTimeMillis()
        val finished_points = points.toList()
        val file_name = gpsRecordFileName(start_ms)
        val json_text = buildGpsRecordJson(file_name, start_ms, end_ms, finished_points)

        service_scope.launch(Dispatchers.IO) {
            val saved_path = runCatching {
                writeSidecarJson(this@GpsRecordService, file_name, json_text)
            }.getOrNull()?.let { "$it/$file_name" }
            GpsRecordRepository.on_stopped(saved_path)
            ServiceCompat.stopForeground(this@GpsRecordService, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    override fun onDestroy() {
        sample_job?.cancel()
        location_manager?.let { runCatching { it.removeUpdates(listener) } }
        location_manager = null
        releaseWakeLock()
        if (recording) {
            recording = false
            GpsRecordRepository.on_stopped(null)
        }
        service_scope.cancel()
        super.onDestroy()
    }

    private fun hasLocationPermission(): Boolean {
        val fine = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.ACCESS_FINE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.ACCESS_COARSE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    private fun acquireWakeLock() {
        if (wake_lock != null) return
        wake_lock = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "GpsCamera:GpsRecord")
            .apply {
                setReferenceCounted(false)
                acquire()
            }
    }

    private fun releaseWakeLock() {
        wake_lock?.let { runCatching { it.release() } }
        wake_lock = null
    }

    private fun createChannel() {
        val manager = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.gps_record_channel),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            setShowBadge(false)
            description = getString(R.string.gps_record_notification_text)
        }
        manager.createNotificationChannel(channel)
    }

    private fun buildNotification(): Notification {
        val stop_intent = PendingIntent.getService(
            this,
            1,
            Intent(this, GpsRecordService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val open_intent = PendingIntent.getActivity(
            this,
            2,
            Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(getString(R.string.gps_record_notification_title))
            .setContentText(getString(R.string.gps_record_notification_text))
            .setSmallIcon(R.drawable.ic_stat_gps)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setWhen(start_ms)
            .setUsesChronometer(true)
            .setShowWhen(true)
            .setContentIntent(open_intent)
            .addAction(0, getString(R.string.gps_record_stop), stop_intent)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setCustomContentView(buildContentView(stop_intent, open_intent))
            .setCustomBigContentView(buildContentView(stop_intent, open_intent))
            .build()
    }

    private fun buildContentView(
        stop_intent: PendingIntent,
        open_intent: PendingIntent,
    ): RemoteViews {
        val views = RemoteViews(packageName, R.layout.notification_gps_record)
        views.setChronometer(
            R.id.notification_gps_chrono,
            SystemClock.elapsedRealtime() - (System.currentTimeMillis() - start_ms),
            null,
            true,
        )
        views.setOnClickPendingIntent(R.id.notification_gps_stop, stop_intent)
        views.setOnClickPendingIntent(R.id.notification_gps_root, open_intent)
        return views
    }
}
