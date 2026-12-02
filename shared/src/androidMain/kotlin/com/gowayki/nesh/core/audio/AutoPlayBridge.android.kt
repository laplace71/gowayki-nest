package com.gowayki.nesh.core.audio

import com.gowayki.nesh.WaykiAudioPlaybackService
import com.gowayki.nesh.app.features.sos.domain.model.AndroidSosContext

actual object AutoPlayBridge {
    actual fun playRemoteAudio(url: String) {
        val context = AndroidSosContext.appContext ?: return
        WaykiAudioPlaybackService.playAudio(context, url)
    }
}
