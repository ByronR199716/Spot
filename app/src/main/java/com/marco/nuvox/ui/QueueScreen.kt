package com.marco.nuvox.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.media3.session.MediaController
import coil.compose.AsyncImage
import com.marco.nuvox.data.SearchResult
import com.marco.nuvox.player.PlaybackQueue
import kotlinx.coroutines.launch

@Composable
fun QueueScreen(
    controller: MediaController,
    onBackClick: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val queue by PlaybackQueue.queueFlow.collectAsState()
    val currentIndex by PlaybackQueue.currentIndexFlow.collectAsState()
    val backgroundBlack = Color(0xFF121212)
    val textWhite = Color.White

    val currentSong = queue.getOrNull(currentIndex)
    val upcomingStartIndex = currentIndex + 1
    val upcoming = if (upcomingStartIndex in 0..queue.size) queue.subList(upcomingStartIndex, queue.size) else emptyList()

    val itemHeightDp = 64.dp
    val itemHeightPx = with(androidx.compose.ui.platform.LocalDensity.current) { itemHeightDp.toPx() }

    var draggingIndex by remember { mutableStateOf<Int?>(null) }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(backgroundBlack)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // --- Cabecera ---
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp)
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBackClick) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Volver", tint = textWhite)
            }
            Text(
                text = "Cola de reproducción",
                color = textWhite,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold
            )
        }

        LazyColumn(modifier = Modifier.fillMaxSize()) {
            // --- Reproduciendo ahora ---
            if (currentSong != null) {
                item(key = "now_playing_header") {
                    Text(
                        text = "Reproduciendo ahora",
                        color = Color.Gray,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .padding(horizontal = 16.dp)
                            .padding(vertical = 8.dp)
                    )
                }
                item(key = "now_playing_${currentSong.videoId}") {
                    QueueRow(
                        song = currentSong,
                        isPlaying = true,
                        onClick = {},
                        onRemove = null,
                        dragHandleModifier = null,
                        modifier = Modifier.height(itemHeightDp)
                    )
                }
            }

            // --- A continuación ---
            if (upcoming.isNotEmpty()) {
                item(key = "next_header") {
                    Text(
                        text = "A continuación",
                        color = Color.Gray,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .padding(horizontal = 16.dp)
                            .padding(top = 16.dp, bottom = 8.dp)
                    )
                }

                itemsIndexed(upcoming, key = { _, song -> "queue_${song.videoId}" }) { index, song ->
                    val isDragging = draggingIndex == index
                    val translation = if (isDragging) dragOffsetY else 0f

                    val dragHandleModifier = Modifier.pointerInput(song.videoId) {
                        detectDragGesturesAfterLongPress(
                            onDragStart = {
                                draggingIndex = index
                                dragOffsetY = 0f
                            },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                dragOffsetY += dragAmount.y
                                val moveBy = (dragOffsetY / itemHeightPx).toInt()
                                if (moveBy != 0) {
                                    val fromReal = upcomingStartIndex + (draggingIndex ?: index)
                                    val toReal = (fromReal + moveBy).coerceIn(upcomingStartIndex, queue.size - 1)
                                    if (toReal != fromReal) {
                                        PlaybackQueue.moveItem(fromReal, toReal)
                                        draggingIndex = toReal - upcomingStartIndex
                                        dragOffsetY -= moveBy * itemHeightPx
                                    }
                                }
                            },
                            onDragEnd = {
                                draggingIndex = null
                                dragOffsetY = 0f
                            },
                            onDragCancel = {
                                draggingIndex = null
                                dragOffsetY = 0f
                            }
                        )
                    }

                    QueueRow(
                        song = song,
                        isPlaying = false,
                        onClick = {
                            PlaybackQueue.playAt(upcomingStartIndex + index, controller, scope)
                        },
                        onRemove = {
                            PlaybackQueue.removeAt(upcomingStartIndex + index)
                        },
                        dragHandleModifier = dragHandleModifier,
                        modifier = Modifier
                            .height(itemHeightDp)
                            .graphicsLayer { translationY = translation }
                            .zIndex(if (isDragging) 1f else 0f)
                    )
                }
            } else if (currentSong != null) {
                item(key = "empty_next") {
                    Text(
                        text = "No hay más canciones en la cola.",
                        color = Color.Gray,
                        fontSize = 14.sp,
                        modifier = Modifier.padding(24.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun QueueRow(
    song: SearchResult,
    isPlaying: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onRemove: (() -> Unit)? = null,
    dragHandleModifier: Modifier? = null
) {
    val nowPlaying = isPlaying || isNowPlaying(song.videoId)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .nowPlayingBackground(nowPlaying)
            .clickable(enabled = !isPlaying) { onClick() }
            .padding(horizontal = 16.dp)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box {
            AsyncImage(
                model = song.thumbnail,
                contentDescription = "Portada",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color.DarkGray)
            )
            if (nowPlaying) NowPlayingCoverOverlay(6.dp)
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = song.title,
                color = if (nowPlaying) NowPlayingGreen else Color.White,
                fontSize = 15.sp,
                fontWeight = if (nowPlaying) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = song.artist,
                color = Color.Gray,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (onRemove != null) {
            IconButton(onClick = onRemove) {
                Icon(Icons.Rounded.Close, contentDescription = "Quitar de la cola", tint = Color.Gray, modifier = Modifier.size(20.dp))
            }
        }
        if (dragHandleModifier != null) {
            Icon(
                imageVector = Icons.Rounded.DragHandle,
                contentDescription = "Arrastrar para reordenar",
                tint = Color.Gray,
                modifier = Modifier
                    .padding(start = 4.dp)
                    .size(24.dp)
                    .then(dragHandleModifier)
            )
        }
    }
}