package com.gowayki.nesh

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.ToneGenerator
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Servicio en primer plano para audio de emergencia (audio-first SOS).
 * Maneja tanto la reproducción automática entrante como la autorización
 * del micrófono del sistema para grabaciones iniciadas con la app en segundo plano.
 */
class WaykiAudioPlaybackService : Service() {
    private var player: MediaPlayer? = null
    /** Notas que llegaron mientras sonaba otra: se reproducen en orden, sin cortar la primera. */
    private val pendingAudioFiles = ArrayDeque<File>()
    private var wakeLock: PowerManager.WakeLock? = null
    private var toneGenerator: ToneGenerator? = null
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var focusRequest: AudioFocusRequest? = null

    override fun onCreate() {
        super.onCreate()
        val powerManager = getSystemService(Context.POWER_SERVICE) as? PowerManager
        wakeLock = powerManager?.newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK,
            "WaykiNest:AudioServiceWakeLock"
        )?.apply { setReferenceCounted(false) }

        try {
            toneGenerator = ToneGenerator(AudioManager.STREAM_ALARM, 95)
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
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && isRecording) {
            val micType = ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE or
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
            try {
                startForeground(NOTIFICATION_ID, notif, micType)
                return
            } catch (e: Exception) {
                // Android 14+ rechaza la promoción a micrófono si el permiso fue
                // denegado. El startForeground ocurre DENTRO del servicio, fuera
                // del alcance del runCatching del llamador: hay que caer a un
                // tipo seguro aquí para que la app no termine.
                Log.w(TAG, "Promoción a micrófono rechazada: ${e.message}")
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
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
        serviceScope.launch {
            val localFile = withContext(Dispatchers.IO) {
                if (url.startsWith("http://") || url.startsWith("https://")) {
                    downloadAudioFile(url)
                } else {
                    val f = File(url)
                    if (f.exists() && f.length() > 0) f else null
                }
            }

            if (localFile == null || !localFile.exists() || localFile.length() == 0L) {
                Log.e(TAG, "No se pudo obtener archivo de audio para reproducir: $url")
                startForegroundWithTypes("Canal de ruta activo", isRecording = false)
                releaseWakeLock()
                return@launch
            }

            playLocalAudioFile(localFile)
        }
    }

    private fun downloadAudioFile(urlString: String): File? {
        return try {
            val dest = File(cacheDir, "incoming_sos_${System.currentTimeMillis()}.m4a")
            val conn = URL(urlString).openConnection() as HttpURLConnection
            conn.connectTimeout = 12_000
            conn.readTimeout = 12_000
            conn.instanceFollowRedirects = true
            conn.connect()
            if (conn.responseCode in 200..299) {
                conn.inputStream.use { input ->
                    dest.outputStream().use { output ->
                        input.copyTo(output)
                    }
                }
                dest
            } else {
                Log.e(TAG, "Error HTTP ${conn.responseCode} al descargar audio desde $urlString")
                null
            }
        } catch (e: Exception) {
            Log.e(TAG, "Excepción descargando audio desde $urlString: ${e.message}")
            null
        }
    }

    private fun playLocalAudioFile(file: File) {
        // player != null también cubre el instante entre prepareAsync() y start():
        // ahí isPlaying todavía es false pero el audio ya está en camino.
        if (player != null) {
            // Llega otra nota durante la reproducción: encolar, NO reemplazar
            // al MediaPlayer actual. Así no se pierde el resto del primer audio.
            synchronized(pendingAudioFiles) { pendingAudioFiles.addLast(file) }
            acquireWakeLock(60_000L)
            return
        }
        requestPlaybackFocus()
        startLocalAudioFile(file)
    }

    /** Pedir foco de audio para silenciar otras apps; se libera al vaciar la cola. */
    private fun requestPlaybackFocus() {
        val audioManager = getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val playbackAttributes = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
                focusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                    .setAudioAttributes(playbackAttributes)
                    .build()
                focusRequest?.let { audioManager.requestAudioFocus(it) }
            } else {
                @Suppress("DEPRECATION")
                audioManager.requestAudioFocus(null, AudioManager.STREAM_ALARM, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            }
        } catch (_: Exception) {}
    }

    private fun startLocalAudioFile(file: File) {
        runCatching {
            player?.apply {
                runCatching { if (isPlaying) stop() }
                release()
            }
        }
        player = null

        val mp = MediaPlayer()
        player = mp
        mp.setWakeMode(applicationContext, PowerManager.PARTIAL_WAKE_LOCK)
        // USAGE_ALARM garantiza que suene por el altavoz como alerta de radio aunque el volumen de música esté bajo
        mp.setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()
        )
        mp.setOnPreparedListener { it.start() }
        mp.setOnCompletionListener { finished ->
            onPlaybackFinished(finished, file)
        }
        mp.setOnErrorListener { finished, what, extra ->
            Log.e(TAG, "MediaPlayer error local: what=$what extra=$extra")
            onPlaybackFinished(finished, file)
            true
        }
        try {
            mp.setDataSource(file.absolutePath)
            mp.prepareAsync()
        } catch (e: Exception) {
            Log.e(TAG, "Error iniciando reproducción de ${file.absolutePath}: ${e.message}")
            onPlaybackFinished(mp, file)
        }
    }

    /** Cierra el archivo actual y continúa con la siguiente nota encolada. */
    private fun onPlaybackFinished(finished: MediaPlayer, file: File) {
        runCatching { finished.release() }
        if (player === finished) player = null
        runCatching { file.delete() }

        val next: File? = synchronized(pendingAudioFiles) { pendingAudioFiles.removeFirstOrNull() }
        if (next != null) {
            startLocalAudioFile(next)
            return
        }
        val audioManager = getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        if (audioManager != null) abandonAudioFocus(audioManager)
        startForegroundWithTypes("Canal de ruta activo", isRecording = false)
        releaseWakeLock()
    }

    private fun abandonAudioFocus(audioManager: AudioManager) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                focusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
                focusRequest = null
            } else {
                @Suppress("DEPRECATION")
                audioManager.abandonAudioFocus(null)
            }
        } catch (_: Exception) {}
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
        serviceScope.cancel()
        synchronized(pendingAudioFiles) {
            pendingAudioFiles.forEach { runCatching { it.delete() } }
            pendingAudioFiles.clear()
        }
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
        private const val TAG = "WaykiAudio"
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
