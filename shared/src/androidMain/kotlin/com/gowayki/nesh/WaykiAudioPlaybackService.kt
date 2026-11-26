package com.gowayki.nesh

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.ToneGenerator
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat

/**
 * Servicio en primer plano para audio de emergencia (audio-first SOS).
 * Maneja tanto la reproducción automática entrante como la autorización
 * del micrófono del sistema para grabaciones iniciadas con la app en segundo plano.
 */
class WaykiAudioPlaybackService : Service() {
    private var player: MediaPlayer? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var toneGenerator: ToneGenerator? = null

    override fun onCreate() {
        super.onCreate()
        val powerManager = getSystemService(Context.POWER_SERVICE) as? PowerManager
        wakeLock = powerManager?.newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK,
            "WaykiNest:AudioServiceWakeLock"
        )?.apply { setReferenceCounted(false) }

        try {
            toneGenerator = ToneGenerator(AudioManager.STREAM_ALARM, 90)
        } catch (_: Exception) {}
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action ?: ACTION_START_MONITORING

        when (action) {
            ACTION_START_MONITORING -> {
                startForegroundWithTypes("Canal de ruta activo", isRecording = false)
            }
            ACTION_START_RECORDING -> {
                acquireWakeLock(30_000L)
                startForegroundWithTypes("Grabando audio SOS...", isRecording = true)
                playBeepAudible(1)
            }
            ACTION_STOP_RECORDING -> {
                startForegroundWithTypes("Canal de ruta activo", isRecording = false)
                releaseWakeLock()
            }
            ACTION_PLAY_AUDIO -> {
                val url = intent?.getStringExtra(EXTRA_AUDIO_URL)
                if (url != null) {
                    acquireWakeLock(60_000L)
                    startForegroundWithTypes("Reproduciendo nota de voz", isRecording = false)
                    playAudioUrl(url)
                }
            }
            ACTION_STOP_SERVICE -> {
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }

        return START_STICKY
    }

    private fun startForegroundWithTypes(text: String, isRecording: Boolean) {
        val notif = buildNotification(text)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val type = if (isRecording) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE or ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
            } else {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
            }
            startForeground(NOTIFICATION_ID, notif, type)
        } else {
            startForeground(NOTIFICATION_ID, notif)
        }
    }

    private fun playBeepAudible(count: Int) {
        try {
            repeat(count) { i ->
                if (i > 0) Thread.sleep(150)
                toneGenerator?.startTone(ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, 220)
            }
        } catch (_: Exception) {}
    }

    private fun playAudioUrl(url: String) {
        player?.release()
        player = MediaPlayer().apply {
            setWakeMode(applicationContext, PowerManager.PARTIAL_WAKE_LOCK)
            setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            try {
                setDataSource(url)
                setOnPreparedListener { it.start() }
                setOnCompletionListener {
                    startForegroundWithTypes("Canal de ruta activo", isRecording = false)
                    releaseWakeLock()
                }
                setOnErrorListener { _, _, _ ->
                    startForegroundWithTypes("Canal de ruta activo", isRecording = false)
                    releaseWakeLock()
                    true
                }
                prepareAsync()
            } catch (e: Exception) {
                startForegroundWithTypes("Canal de ruta activo", isRecording = false)
                releaseWakeLock()
            }
        }
    }

    private fun acquireWakeLock(timeoutMs: Long) {
        try {
            wakeLock?.acquire(timeoutMs)
        } catch (_: Exception) {}
    }

    private fun releaseWakeLock() {
        try {
            if (wakeLock?.isHeld == true) {
                wakeLock?.release()
            }
        } catch (_: Exception) {}
    }

    override fun onDestroy() {
        player?.release()
        player = null
        toneGenerator?.release()
        toneGenerator = null
        releaseWakeLock()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun buildNotification(text: String): android.app.Notification {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Wayki Nest Audio SOS",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Canal para grabación y reproducción de audio de emergencia"
                setShowBadge(false)
            }
            manager.createNotificationChannel(channel)
        }
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("Wayki Nest")
            .setContentText(text)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    companion object {
        const val ACTION_START_MONITORING = "com.gowayki.nesh.action.START_MONITORING"
        const val ACTION_START_RECORDING = "com.gowayki.nesh.action.START_RECORDING"
        const val ACTION_STOP_RECORDING = "com.gowayki.nesh.action.STOP_RECORDING"
        const val ACTION_PLAY_AUDIO = "com.gowayki.nesh.action.PLAY_AUDIO"
        const val ACTION_STOP_SERVICE = "com.gowayki.nesh.action.STOP_SERVICE"

        const val EXTRA_AUDIO_URL = "audio_url"
        private const val CHANNEL_ID = "wayki_audio_sos_channel"
        private const val NOTIFICATION_ID = 7401

        fun startMonitoring(context: Context) {
            val intent = Intent(context, WaykiAudioPlaybackService::class.java).apply {
                action = ACTION_START_MONITORING
            }
            runCatching { ContextCompat.startForegroundService(context, intent) }
        }

        fun startRecordingMode(context: Context) {
            val intent = Intent(context, WaykiAudioPlaybackService::class.java).apply {
                action = ACTION_START_RECORDING
            }
            runCatching { ContextCompat.startForegroundService(context, intent) }
        }

        fun stopRecordingMode(context: Context) {
            val intent = Intent(context, WaykiAudioPlaybackService::class.java).apply {
                action = ACTION_STOP_RECORDING
            }
            runCatching { ContextCompat.startForegroundService(context, intent) }
        }

        fun playAudio(context: Context, url: String) {
            val intent = Intent(context, WaykiAudioPlaybackService::class.java).apply {
                action = ACTION_PLAY_AUDIO
                putExtra(EXTRA_AUDIO_URL, url)
            }
            runCatching { ContextCompat.startForegroundService(context, intent) }
        }

        fun stopService(context: Context) {
            val intent = Intent(context, WaykiAudioPlaybackService::class.java).apply {
                action = ACTION_STOP_SERVICE
            }
            runCatching { context.startService(intent) }
        }
    }
}
