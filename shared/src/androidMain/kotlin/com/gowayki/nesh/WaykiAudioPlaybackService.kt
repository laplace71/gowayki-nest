package com.gowayki.nesh

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat

/** Servicio visible mientras se descarga y reproduce una nota entrante. */
class WaykiAudioPlaybackService : Service() {
    private var player: MediaPlayer? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForeground(NOTIFICATION_ID, notification("Reproduciendo nota de voz"))
        val url = intent?.getStringExtra(EXTRA_AUDIO_URL) ?: return START_NOT_STICKY
        player?.release()
        player = MediaPlayer().apply {
            setAudioAttributes(
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
            )
            setDataSource(url)
            setOnPreparedListener { it.start() }
            setOnCompletionListener { stopSelf(startId) }
            setOnErrorListener { _, _, _ -> stopSelf(startId); true }
            prepareAsync()
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() { player?.release(); player = null; super.onDestroy() }
    override fun onBind(intent: Intent?): IBinder? = null

    private fun notification(text: String): android.app.Notification {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(NotificationChannel(CHANNEL_ID, "Notas de voz", NotificationManager.IMPORTANCE_LOW))
        }
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_media_play).setContentTitle("Wayki Nest")
            .setContentText(text).setOngoing(true).build()
    }

    companion object {
        const val EXTRA_AUDIO_URL = "audio_url"
        private const val CHANNEL_ID = "wayki_audio_playback"
        private const val NOTIFICATION_ID = 7401
    }
}
