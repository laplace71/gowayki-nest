// Ventana emergente global (Material 3) para las grabaciones SOS iniciadas
// desde el botón físico ESP32. Se muestra encima del módulo abierto y bloquea
// la pantalla hasta enviar, reproducir o descartar.
// La lógica del botón ESP32 no cambia: solo se rediseñó la interfaz.
@file:Suppress("SpellCheckingInspection")
package com.gowayki.nesh.app.features.sos.presentation.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.gowayki.nesh.app.common.ui.shared.BackHandler
import com.gowayki.nesh.app.features.communication.presentation.components.VoiceNoteMode
import com.gowayki.nesh.app.features.communication.presentation.components.VoiceNotePanel
import com.gowayki.nesh.app.features.sos.presentation.stateflow.SosViewModel

@Composable
fun SosAudioPopup(vm: SosViewModel) {
    val ui = vm.ui
    val hasRecording = ui.lastRecordedFilePath != null
    val isRecording = ui.audioRecording
    val isPlaying = ui.isPlayingAudio
    val hasError = ui.audioError != null
    val visible = isRecording || isPlaying || hasRecording || hasError || ui.audioSending

    if (!visible) return

    val mode = when {
        ui.audioSending -> VoiceNoteMode.SENDING
        isRecording -> VoiceNoteMode.RECORDING
        isPlaying -> VoiceNoteMode.PLAYING
        hasRecording -> VoiceNoteMode.PREVIEW
        else -> VoiceNoteMode.ERROR
    }
    val totalMillis = if (hasRecording) {
        maxOf(ui.lastRecordedDurationMillis, ui.audioPlaybackDuration)
    } else {
        0L
    }

    // La ventana emergente modal no deja salir con Back.
    BackHandler(enabled = true) { }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xB3000000))
            .clickable { }
            .padding(horizontal = 20.dp, vertical = 40.dp),
        contentAlignment = Alignment.Center,
    ) {
        VoiceNotePanel(
            mode = mode,
            statusText = when {
                isRecording -> "Grabando desde el botón ESP32"
                isPlaying -> "Reproduciendo tu grabación"
                ui.audioSending -> "Enviando al grupo de ruta"
                hasRecording -> "Audio listo para reenviar"
                else -> "No se pudo grabar el audio"
            },
            elapsedMillis = ui.audioDuration,
            totalMillis = totalMillis,
            positionMillis = ui.audioPlaybackPosition,
            error = ui.audioError,
            kicker = "NOTA DE VOZ · SOS",
            onCancel = { vm.cancelAudioRecording() },
            onStop = { vm.stopAndSendAudio() },
            onPlayPause = {
                if (isPlaying) vm.stopPlayback() else vm.playLastRecording()
            },
            onSeek = { vm.seekAudioTo(it) },
            onSend = { vm.retrySendAudio() },
            onDiscard = { vm.discardRecordedAudio() },
            onRetry = { vm.retrySendAudio() },
            onDismissError = { vm.clearAudioError() },
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 440.dp),
        )
    }

}
