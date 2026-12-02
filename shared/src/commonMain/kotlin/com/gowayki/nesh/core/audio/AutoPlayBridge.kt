package com.gowayki.nesh.core.audio

/** Reproduce una nota ajena sin acoplar el repositorio común a Android. */
expect object AutoPlayBridge {
    fun playRemoteAudio(url: String)
}
