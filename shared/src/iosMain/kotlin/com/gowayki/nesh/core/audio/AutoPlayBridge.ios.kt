package com.gowayki.nesh.core.audio

/** iOS requiere interacción/notificación propia para iniciar audio en segundo plano. */
actual object AutoPlayBridge {
    actual fun playRemoteAudio(url: String) = Unit
}
