package com.marco.nuvox.player

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import coil.compose.AsyncImage
import com.marco.nuvox.data.FavoriteSong
import com.marco.nuvox.data.FavoritesStore
import com.marco.nuvox.ui.theme.BackgroundBlack
import com.marco.nuvox.ui.theme.SpotifyGreen
import com.marco.nuvox.ui.theme.TextSecondary
import com.marco.nuvox.ui.util.rememberDominantColorFromArtwork
import kotlinx.coroutines.launch

@Composable
fun MiniPlayer(
    controller: MediaController?,
    onClick: () -> Unit,
    onSleepTimerClick: () -> Unit = {}
) {
    if (controller == null) return

    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    var isPlaying by remember { mutableStateOf(controller.isPlaying) }
    var currentMediaItem by remember { mutableStateOf(controller.currentMediaItem) }
    var progress by remember { mutableFloatStateOf(0f) }

    // --- ESTADO DE "SIGUIENTE" TOMADO DE PlaybackQueue, NO DEL Player NATIVO ---
    val queue by PlaybackQueue.queueFlow.collectAsState()
    val currentIndex by PlaybackQueue.currentIndexFlow.collectAsState()
    val repeatMode by PlaybackQueue.repeatModeFlow.collectAsState()
    val shuffleEnabled by PlaybackQueue.shuffleEnabledFlow.collectAsState()
    val hasNext = PlaybackQueue.hasNext()

    val favorites by FavoritesStore.getFavorites(context).collectAsState(initial = emptyList())
    val sleepTimerRemaining by SleepTimer.remainingMillis.collectAsState()

    DisposableEffect(controller) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(isPlayingState: Boolean) {
                isPlaying = isPlayingState
            }
            override fun onMediaItemTransition(mediaItem: androidx.media3.common.MediaItem?, reason: Int) {
                currentMediaItem = mediaItem
            }
            override fun onPlaybackStateChanged(playbackState: Int) {
                isPlaying = controller.isPlaying
            }
        }
        controller.addListener(listener)
        onDispose {
            controller.removeListener(listener)
        }
    }

    LaunchedEffect(isPlaying, currentMediaItem) {
        while (isPlaying) {
            val duration = controller.duration
            if (duration > 0) {
                progress = controller.currentPosition.toFloat() / duration.toFloat()
            }
            kotlinx.coroutines.delay(500)
        }
    }

    if (currentMediaItem == null) return

    val isFavorite = favorites.any { it.videoId == currentMediaItem?.mediaId }

    // --- COLOR DE FONDO DINÁMICO SEGÚN LA CARÁTULA ---
    val artworkUrl = currentMediaItem?.mediaMetadata?.artworkUri?.toString()
    val dominantColor = rememberDominantColorFromArtwork(artworkUrl)
    val animatedBackgroundColor by animateColorAsState(
        targetValue = dominantColor,
        animationSpec = tween(durationMillis = 600),
        label = "miniPlayerBackgroundColor"
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .wrapContentHeight()
            .background(Brush.verticalGradient(listOf(animatedBackgroundColor, BackgroundBlack)))
            .clickable { onClick() }
    ) {
        LinearProgressIndicator(
            progress = { progress },
            modifier = Modifier
                .fillMaxWidth()
                .height(2.dp),
            color = SpotifyGreen,
            trackColor = Color.Transparent
        )

        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp)
        ) {
            AsyncImage(
                model = currentMediaItem?.mediaMetadata?.artworkUri,
                contentDescription = "Portada",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color.DarkGray)
            )

            Spacer(modifier = Modifier.width(10.dp))

            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 4.dp)
            ) {
                // SpotMusic: título → álbum de la canción; artista → artista (lista si son varios).
                val miniArtist = currentMediaItem?.mediaMetadata?.artist?.toString()
                com.marco.nuvox.ui.SpotLinkText(
                    text = currentMediaItem?.mediaMetadata?.title?.toString() ?: "Desconocido",
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    onClick = {
                        val item = currentMediaItem ?: return@SpotLinkText
                        com.marco.nuvox.ui.SpotNav.openAlbumForSong?.invoke(
                            item.mediaId,
                            item.mediaMetadata.title?.toString().orEmpty(),
                            miniArtist.orEmpty()
                        )
                    }
                )
                com.marco.nuvox.ui.SpotLinkText(
                    text = miniArtist ?: "Artista",
                    color = TextSecondary,
                    fontSize = 12.sp,
                    enabled = !miniArtist.isNullOrBlank(),
                    onClick = { com.marco.nuvox.ui.SpotNav.goToArtists(miniArtist.orEmpty()) }
                )
            }

            IconButton(
                onClick = onSleepTimerClick,
                modifier = Modifier.size(32.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Bedtime,
                    contentDescription = "Temporizador para dormir",
                    tint = if (sleepTimerRemaining != null) SpotifyGreen else Color.White,
                    modifier = Modifier.size(20.dp)
                )
            }

            Spacer(modifier = Modifier.width(4.dp))

            IconButton(
                onClick = {
                    currentMediaItem?.let { item ->
                        coroutineScope.launch {
                            val songToSave = FavoriteSong(
                                videoId = item.mediaId ?: "",
                                title = item.mediaMetadata.title?.toString() ?: "Desconocido",
                                artist = item.mediaMetadata.artist?.toString() ?: "Desconocido",
                                thumbnail = item.mediaMetadata.artworkUri?.toString() ?: "",
                                addedAt = System.currentTimeMillis()
                            )
                            FavoritesStore.toggleFavorite(context, songToSave)
                        }
                    }
                },
                modifier = Modifier.size(32.dp)
            ) {
                Icon(
                    imageVector = if (isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                    contentDescription = "Favorito",
                    tint = if (isFavorite) SpotifyGreen else Color.White,
                    modifier = Modifier.size(20.dp)
                )
            }

            Spacer(modifier = Modifier.width(4.dp))

            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(Color.White)
                    .clickable {
                        if (controller.isPlaying) {
                            controller.pause()
                        } else {
                            if (controller.playbackState == Player.STATE_ENDED) {
                                controller.seekTo(0)
                            }
                            controller.prepare()
                            controller.play()
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = "Play/Pause",
                    tint = Color.Black,
                    modifier = Modifier.size(22.dp)
                )
            }

            Spacer(modifier = Modifier.width(4.dp))

            IconButton(
                onClick = { PlaybackQueue.playNext(controller, coroutineScope) },
                enabled = hasNext,
                modifier = Modifier.size(32.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.SkipNext,
                    contentDescription = "Siguiente",
                    tint = if (hasNext) Color.White else Color.White.copy(alpha = 0.3f),
                    modifier = Modifier.size(24.dp)
                )
            }
        }
    }
}