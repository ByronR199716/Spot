package com.marco.nuvox.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.marco.nuvox.player.PlaybackQueue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

// NUEVO (handoff 60): destaque de la canción que está sonando en TODAS las
// listas de canciones. Un solo lugar para cambiar el color o el efecto.
// Efecto: título en verde y negrita, fondo apenas verdoso en las filas,
// y sobre la portada un velo oscuro con barras de ecualizador animadas
// (se congelan en pausa).

val NowPlayingGreen = Color(0xFF1ED760)

/** videoId de la canción que suena ahora (null si no hay cola). */
object NowPlaying {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    val videoId: StateFlow<String?> = combine(
        PlaybackQueue.queueFlow,
        PlaybackQueue.currentIndexFlow
    ) { queue, index -> queue.getOrNull(index)?.videoId }
        .stateIn(scope, SharingStarted.Eagerly, null)
}

/** true si [videoId] es la canción que está sonando (o en pausa) ahora. */
@Composable
fun isNowPlaying(videoId: String): Boolean {
    val current by NowPlaying.videoId.collectAsState()
    return videoId.isNotEmpty() && videoId == current
}

/** Fondo apenas verdoso para filas de la canción actual; sin efecto si no suena. */
fun Modifier.nowPlayingBackground(
    active: Boolean,
    shape: Shape = RoundedCornerShape(8.dp)
): Modifier =
    if (active) this.background(NowPlayingGreen.copy(alpha = 0.12f), shape) else this

/**
 * Velo oscuro + barras de ecualizador sobre una portada. Se usa dentro de un
 * Box, después de la imagen: Box { AsyncImage(...); if (x) NowPlayingCoverOverlay(8.dp) }
 */
@Composable
fun BoxScope.NowPlayingCoverOverlay(cornerRadius: Dp = 4.dp) {
    Box(
        modifier = Modifier
            .matchParentSize()
            .clip(RoundedCornerShape(cornerRadius))
            .background(Color.Black.copy(alpha = 0.5f)),
        contentAlignment = Alignment.Center
    ) {
        NowPlayingBars()
    }
}

/** Tres barras animadas; quedan quietas (a media altura) si está en pausa. */
@Composable
fun NowPlayingBars(
    modifier: Modifier = Modifier,
    tint: Color = NowPlayingGreen
) {
    val isPlaying by PlaybackQueue.isPlayingFlow.collectAsState()
    val transition = rememberInfiniteTransition(label = "nowPlayingBars")
    val bar1 by transition.animateFloat(
        initialValue = 0.3f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(420, easing = LinearEasing), RepeatMode.Reverse),
        label = "bar1"
    )
    val bar2 by transition.animateFloat(
        initialValue = 0.55f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(500, delayMillis = 120, easing = LinearEasing), RepeatMode.Reverse),
        label = "bar2"
    )
    val bar3 by transition.animateFloat(
        initialValue = 0.25f,
        targetValue = 0.9f,
        animationSpec = infiniteRepeatable(tween(360, delayMillis = 200, easing = LinearEasing), RepeatMode.Reverse),
        label = "bar3"
    )

    val heights = if (isPlaying) listOf(bar1, bar2, bar3) else listOf(0.4f, 0.7f, 0.4f)

    Row(
        modifier = modifier.height(16.dp),
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        heights.forEach { h ->
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .fillMaxHeight(h)
                    .clip(RoundedCornerShape(2.dp))
                    .background(tint)
            )
        }
    }
}