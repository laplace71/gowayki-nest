package com.gowayki.nesh.core.audio

import android.content.Intent
import androidx.core.content.ContextCompat
import com.gowayki.nesh.WaykiAudioPlaybackService
import com.gowayki.nesh.app.features.sos.domain.model.AndroidSosContext

actual object AutoPlayBridge {
    actual fun playRemoteAudio(url: String) {
        val context = AndroidSosContext.appContext ?: return
        val intent = Intent(context, WaykiAudioPlaybackService::class.java)
            .putExtra(WaykiAudioPlaybackService.EXTRA_AUDIO_URL, url)
        runCatching { ContextCompat.startForegroundService(context, intent) }
    }
}
