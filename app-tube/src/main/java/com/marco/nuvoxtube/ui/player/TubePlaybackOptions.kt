package com.marco.nuvoxtube.ui.player

import com.marco.nuvoxtube.*

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.runtime.*

@Composable
internal fun TubePlaybackOptions(state: PlayerUiState, controller: TubePlayerController, appSettings: () -> Unit, dismiss: () -> Unit) {
    var option by remember { mutableStateOf("") }
    when (option) {
        "quality" -> TubeChoiceSheet("Calidad de video", Icons.Rounded.HighQuality, TubePlayerController.QUALITY_OPTIONS,
            state.qualityHeight, { "${it}p" }, dismiss, controller::setQuality)
        "speed" -> TubeChoiceSheet("Velocidad", Icons.Rounded.Speed, TubeSettings.SPEED_OPTIONS,
            state.playbackSpeed, { "${it}×" }, dismiss, controller::setPlaybackSpeed)
        else -> TubeSheet("Reproducción", dismiss) {
            TubeRow("Calidad de video", Icons.Rounded.HighQuality, state.qualityLabel) { option = "quality" }
            TubeRow("Velocidad", Icons.Rounded.Speed, "${state.playbackSpeed}×") { option = "speed" }
            TubeRow("Solo audio", Icons.Rounded.Headphones, if (state.audioOnly) "Activado" else "Desactivado") {
                dismiss()
                controller.toggleAudioOnly()
            }
            TubeRow("Subtítulos", Icons.Rounded.Subtitles, if (state.subtitlesEnabled) "Activados" else "Desactivados") {
                dismiss()
                controller.toggleSubtitles()
            }
            TubeRow("Ajustes de Tube", Icons.Rounded.Settings) {
                dismiss()
                appSettings()
            }
        }
    }
}
