package com.lipsync.cam60.audio

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Foreground service hosting the live MediaProjection instance for AudioPlaybackCapture.
 * Required on Android 14/15/16 (API 34–36) with foregroundServiceType="mediaProjection".
 * Keeps the live MediaProjection alive between takes so the one-time Intent token is never reused;
 * fresh AudioRecord instances are created/destroyed on every take inside AudioTrackRecorder.
 */
class InternalAudioCaptureService : Service() {

    private val projectionCallback = object : MediaProjection.Callback() {
        override fun onStop() {
            clearProjection()
            stopSelf()
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                clearProjection()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }

            ACTION_START -> {
                startForegroundWithProjectionType()
                val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
                val data: Intent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(EXTRA_DATA, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(EXTRA_DATA)
                }
                if (resultCode == Activity.RESULT_OK && data != null) {
                    val mpm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
                    clearProjection()
                    val proj = runCatching { mpm.getMediaProjection(resultCode, data) }.getOrNull()
                    if (proj != null) {
                        proj.registerCallback(projectionCallback, Handler(Looper.getMainLooper()))
                        activeProjection = proj
                        _isReady.value = true
                    } else {
                        _isReady.value = false
                        stopSelf()
                    }
                } else if (activeProjection == null) {
                    _isReady.value = false
                    stopSelf()
                }
            }
        }
        return START_NOT_STICKY
    }

    private fun startForegroundWithProjectionType() {
        ensureNotificationChannel()
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun ensureNotificationChannel() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Захват звука плеера",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Активно во время записи внутреннего звука YouTube Music"
                setShowBadge(false)
            }
            nm.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("LipSync Cam 60")
            .setContentText("Захват внутреннего звука готов")
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .build()
    }

    private fun clearProjection() {
        val proj = activeProjection
        activeProjection = null
        _isReady.value = false
        if (proj != null) {
            runCatching { proj.unregisterCallback(projectionCallback) }
            runCatching { proj.stop() }
        }
    }

    override fun onDestroy() {
        clearProjection()
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL_ID = "lipsync_internal_audio"
        private const val NOTIFICATION_ID = 6060
        private const val ACTION_START = "com.lipsync.cam60.action.START_AUDIO_PROJECTION"
        private const val ACTION_STOP = "com.lipsync.cam60.action.STOP_AUDIO_PROJECTION"
        private const val EXTRA_RESULT_CODE = "result_code"
        private const val EXTRA_DATA = "projection_data"

        @Volatile
        var activeProjection: MediaProjection? = null
            private set

        private val _isReady = MutableStateFlow(false)
        val isReady: StateFlow<Boolean> = _isReady.asStateFlow()

        fun start(context: Context, resultCode: Int, data: Intent) {
            val intent = Intent(context, InternalAudioCaptureService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_RESULT_CODE, resultCode)
                putExtra(EXTRA_DATA, data)
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, InternalAudioCaptureService::class.java).apply {
                action = ACTION_STOP
            }
            runCatching { context.startService(intent) }
        }
    }
}
