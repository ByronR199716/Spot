package com.marco.nuvoxtube.ui.player

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.marco.nuvoxtube.*
import com.marco.nuvoxtube.ui.home.CardSurface
import com.marco.nuvoxtube.ui.home.TubeRed
import kotlinx.coroutines.delay

@Composable
internal fun VideoStage(
    video: TubeVideo,
    state: PlayerUiState,
    controller: TubePlayerController,
    attachVideo: Boolean,
    isFullscreen: Boolean,
    onMinimize: () -> Unit,
    onToggleFullscreen: () -> Unit,
    onEnterPictureInPicture: () -> Boolean,
    onAppSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var controlsVisible by remember(video.id) { mutableStateOf(true) }
    var interaction by remember(video.id) { mutableIntStateOf(0) }
    var seekForward by remember(video.id) { mutableStateOf<Boolean?>(null) }
    var seekCount by remember(video.id) { mutableIntStateOf(0) }
    var settingsMenuExpanded by remember { mutableStateOf(false) }
    var dragging by remember { mutableStateOf(false) }
    var draggedFraction by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(state.isPlaying, video.id) {
        if (!state.isPlaying) controlsVisible = true
    }
    LaunchedEffect(controlsVisible, state.isPlaying, settingsMenuExpanded, dragging, interaction, video.id) {
        if (controlsVisible && state.isPlaying && !settingsMenuExpanded && !dragging) {
            delay(3_000)
            controlsVisible = false
        }
    }
    LaunchedEffect(seekCount, video.id) {
        if (seekForward != null) {
            delay(650)
            seekForward = null
        }
    }

    Box(
        modifier = modifier.background(
            Brush.linearGradient(listOf(CardSurface, Color.Black))
        )
    ) {
        if (state.audioOnly) {
            AudioOnlyArtwork(video = video, modifier = Modifier.fillMaxSize())
        } else {
            TubePlayerSurface(
                attach = attachVideo,
                modifier = Modifier.fillMaxSize()
            )
        }

        if (state.isBuffering) {
            CircularProgressIndicator(
                color = TubeRed,
                modifier = Modifier
                    .size(38.dp)
                    .align(Alignment.Center)
            )
        }

        Box(Modifier.matchParentSize().pointerInput(video.id, controller) {
            detectTapGestures(
                onTap = { controlsVisible = !controlsVisible },
                onDoubleTap = { tap ->
                    val forward = tap.x >= size.width / 2f
                    controller.seekBy(if (forward) 10_000L else -10_000L)
                    seekForward = forward
                    seekCount++
                    interaction++
                }
            )
        }.semantics {
            onClick(label = if (controlsVisible) "Ocultar controles" else "Mostrar controles") {
                controlsVisible = !controlsVisible
                true
            }
        })

        if (controlsVisible) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (isFullscreen) {
                    IconButton(onClick = onToggleFullscreen) {
                        Icon(
                            Icons.Rounded.FullscreenExit,
                            contentDescription = "Salir de pantalla completa",
                            tint = Color.White,
                            modifier = Modifier.size(30.dp)
                        )
                    }
                } else {
                    IconButton(onClick = onMinimize) {
                        Icon(
                            Icons.Rounded.KeyboardArrowDown,
                            contentDescription = "Minimizar",
                            tint = Color.White,
                            modifier = Modifier.size(30.dp)
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { interaction++; controller.toggleSubtitles() }) {
                        Icon(
                            Icons.Rounded.Subtitles,
                            contentDescription = "Subtitulos",
                            tint = when {
                                state.subtitlesEnabled -> TubeRed
                                state.hasSubtitles -> Color.White
                                else -> Color.White.copy(alpha = 0.55f)
                            }
                        )
                    }
                    IconButton(onClick = {
                        if (!onEnterPictureInPicture()) {
                            Toast.makeText(
                                context,
                                "Picture-in-Picture no está disponible en este dispositivo.",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }) {
                        Icon(Icons.Rounded.PictureInPictureAlt, contentDescription = "Ventana PiP", tint = Color.White)
                    }
                    IconButton(onClick = { settingsMenuExpanded = true }) {
                        Icon(Icons.Rounded.Settings, contentDescription = "Opciones de reproducción", tint = Color.White)
                    }
                }
            }

            Row(
                modifier = Modifier.align(Alignment.Center),
                horizontalArrangement = Arrangement.spacedBy(28.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { interaction++; controller.seekBy(-10_000L) }) {
                    Icon(Icons.Rounded.Replay10, contentDescription = "-10s", tint = Color.White, modifier = Modifier.size(36.dp))
                }
                IconButton(
                    onClick = controller::togglePlayPause,
                    modifier = Modifier
                        .size(56.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.55f))
                ) {
                    Icon(
                        imageVector = if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = "Play/Pause",
                        tint = Color.White,
                        modifier = Modifier.size(36.dp)
                    )
                }
                IconButton(onClick = { interaction++; controller.seekBy(10_000L) }) {
                    Icon(Icons.Rounded.Forward10, contentDescription = "+10s", tint = Color.White, modifier = Modifier.size(36.dp))
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 12.dp, vertical = 4.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${formatDurationMs(state.positionMs)} / " +
                            if (state.durationMs > 0) formatDurationMs(state.durationMs) else video.durationText.ifBlank { "--:--" },
                        color = Color.White,
                        fontSize = 12.sp
                    )
                    IconButton(onClick = onToggleFullscreen, modifier = Modifier.size(28.dp)) {
                        Icon(
                            imageVector = if (isFullscreen) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
                            contentDescription = "Pantalla completa",
                            tint = Color.White,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }

                val progress = if (dragging) draggedFraction else playerProgress(state)
                Slider(
                    value = progress,
                    onValueChange = {
                        dragging = true
                        draggedFraction = it
                    },
                    onValueChangeFinished = {
                        dragging = false
                        if (state.durationMs > 0) {
                            controller.seekTo((draggedFraction * state.durationMs).toLong())
                        }
                    },
                    enabled = state.durationMs > 0,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(22.dp),
                    colors = SliderDefaults.colors(
                        thumbColor = TubeRed,
                        activeTrackColor = TubeRed,
                        inactiveTrackColor = Color.White.copy(alpha = 0.3f),
                        disabledThumbColor = Color.White.copy(alpha = 0.4f),
                        disabledActiveTrackColor = Color.White.copy(alpha = 0.2f),
                        disabledInactiveTrackColor = Color.White.copy(alpha = 0.15f)
                    )
                )
            }
        }

        seekForward?.let { forward ->
            Text(
                text = if (forward) "+10s" else "-10s",
                modifier = Modifier
                    .align(if (forward) AbsoluteAlignment.CenterRight else AbsoluteAlignment.CenterLeft)
                    .padding(horizontal = 20.dp)
                    .background(Color.Black.copy(alpha = 0.7f), CircleShape)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                color = Color.White
            )
        }
        if (settingsMenuExpanded) {
            TubePlaybackOptions(state, controller, onAppSettings) { settingsMenuExpanded = false }
        }
    }
}
