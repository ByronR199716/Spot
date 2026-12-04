package com.marco.nuvox.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.History
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.marco.nuvox.data.EpisodeProgress
import com.marco.nuvox.data.EpisodeProgressStore
import com.marco.nuvox.data.PodcastsStore
import com.marco.nuvox.player.PlaybackQueue
import java.util.Calendar

// Pantalla "Recientes" de episodios (handoff 55). Lee todo de
// EpisodeProgressStore (avance + título + canal + miniatura), ordenado por
// el último momento en que se escuchó cada episodio y agrupado por día.
//
// Solo se listan episodios que ya tienen título guardado: los avances viejos
// (de antes del handoff 55) se completan solos la próxima vez que suenan.

private val BgColor = Color(0xFF121212)
private val SubtleText = Color(0xFFB3B3B3)
private val Accent = Color(0xFF1DB954)
private val TrackColor = Color(0xFF3A3A3A)

private enum class RecentsFilter { ALL, PODCASTS, PLAYED }

private data class RecentEpisode(
    val videoId: String,
    val progress: EpisodeProgress,
    val title: String,
    val channel: String,
    val thumbnail: String
)

/**
 * [onPlayEpisode] recibe los datos del episodio tocado; quien arma la
 * navegación decide cómo convertirlos en lo que necesite el reproductor.
 */
@Composable
fun RecentEpisodesScreen(
    onBackClick: () -> Unit,
    onPlayEpisode: (videoId: String, title: String, channel: String, thumbnail: String) -> Unit
) {
    val context = LocalContext.current

    val progressFlow = remember { EpisodeProgressStore.progressFlow(context) }
    val progressMap by progressFlow.collectAsState()
    val followedPodcasts by PodcastsStore.getFollowedPodcasts(context).collectAsState(initial = emptyList())

    // Episodio que suena ahora (título en verde).
    val queueState = PlaybackQueue.queueFlow.collectAsState()
    val indexState = PlaybackQueue.currentIndexFlow.collectAsState()
    val currentVideoId by remember {
        derivedStateOf { queueState.value.getOrNull(indexState.value)?.videoId }
    }

    var filter by remember { mutableStateOf(RecentsFilter.ALL) }

    val episodes = remember(progressMap) {
        progressMap.entries.mapNotNull { (id, p) ->
            val title = p.title ?: return@mapNotNull null
            RecentEpisode(
                videoId = id,
                progress = p,
                title = title,
                channel = p.channel.orEmpty(),
                thumbnail = p.thumbnailUrl.orEmpty()
            )
        }.sortedByDescending { it.progress.updatedAtMs }
    }

    // "Podcasts": el canal del episodio coincide con el nombre de un podcast
    // que sigues. "Reproducido": ya terminado.
    val followedTitles = remember(followedPodcasts) {
        followedPodcasts.map { it.title.trim().lowercase() }.toSet()
    }
    val filtered = remember(episodes, filter, followedTitles) {
        when (filter) {
            RecentsFilter.ALL -> episodes
            RecentsFilter.PODCASTS -> episodes.filter { it.channel.trim().lowercase() in followedTitles }
            RecentsFilter.PLAYED -> episodes.filter { it.progress.isFinished }
        }
    }
    val groups = remember(filtered) {
        val now = System.currentTimeMillis()
        filtered.groupBy { dayLabel(it.progress.updatedAtMs, now) }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BgColor)
            .statusBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBackClick) {
                Icon(Icons.Rounded.ArrowBack, contentDescription = "Volver", tint = Color.White)
            }
            Text(
                text = "Episodios recientes",
                color = Color.White,
                fontSize = 22.sp,
                fontWeight = FontWeight.ExtraBold,
                modifier = Modifier.padding(start = 8.dp)
            )
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            LibraryFilterChip(
                text = "Podcasts",
                isSelected = filter == RecentsFilter.PODCASTS,
                onClick = {
                    filter = if (filter == RecentsFilter.PODCASTS) RecentsFilter.ALL else RecentsFilter.PODCASTS
                }
            )
            LibraryFilterChip(
                text = "Reproducido",
                isSelected = filter == RecentsFilter.PLAYED,
                onClick = {
                    filter = if (filter == RecentsFilter.PLAYED) RecentsFilter.ALL else RecentsFilter.PLAYED
                }
            )
        }

        if (filtered.isEmpty()) {
            val message = when {
                episodes.isEmpty() ->
                    "Todavía no hay episodios recientes. Cuando escuches un podcast o un episodio largo, va a aparecer aquí con tu avance."
                filter == RecentsFilter.PODCASTS ->
                    "No hay episodios recientes de los podcasts que sigues."
                else ->
                    "Todavía no terminaste ningún episodio."
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 64.dp, horizontal = 32.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(message, color = Color.Gray, fontSize = 14.sp, textAlign = TextAlign.Center)
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(bottom = 100.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                groups.forEach { (label, dayEpisodes) ->
                    item(key = "header_$label") {
                        Text(
                            text = label,
                            color = Color.White,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                        )
                    }
                    items(dayEpisodes, key = { "recent_${it.videoId}" }) { episode ->
                        RecentEpisodeRow(
                            episode = episode,
                            isCurrent = currentVideoId == episode.videoId,
                            onClick = {
                                onPlayEpisode(
                                    episode.videoId,
                                    episode.title,
                                    episode.channel,
                                    episode.thumbnail
                                )
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RecentEpisodeRow(
    episode: RecentEpisode,
    isCurrent: Boolean,
    onClick: () -> Unit
) {
    val progress = episode.progress
    val finished = progress.isFinished
    val status = if (finished) "Reproducido" else "Quedan ${formatRecentRemaining(progress.remainingMs)}"
    val subtitle = if (episode.channel.isNotBlank()) "${episode.channel} • $status" else status

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AsyncImage(
            model = episode.thumbnail,
            contentDescription = "Portada de ${episode.title}",
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(64.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(Color(0xFF2A2A2A))
        )
        Spacer(modifier = Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = episode.title,
                color = if (isCurrent) Accent else Color.White,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = subtitle,
                color = SubtleText,
                fontSize = 14.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!finished && progress.fraction > 0f) {
                Spacer(modifier = Modifier.height(8.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(TrackColor)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(progress.fraction)
                            .fillMaxHeight()
                            .background(Accent)
                    )
                }
            }
        }
    }
}

/**
 * Fila de acceso a "Episodios recientes", para poner arriba de la lista del
 * filtro Podcasts en la Biblioteca.
 */
@Composable
fun RecentEpisodesEntryRow(onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(Color(0xFF2A2A2A)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Rounded.History,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(22.dp)
            )
        }
        Spacer(modifier = Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "Episodios recientes",
                color = Color.White,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "Lo último que escuchaste, con tu avance",
                color = Color.Gray,
                fontSize = 14.sp
            )
        }
    }
}

private fun dayLabel(updatedAtMs: Long, nowMs: Long): String {
    val startToday = Calendar.getInstance().apply {
        timeInMillis = nowMs
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis
    val dayMs = 24L * 60L * 60L * 1000L
    return when {
        updatedAtMs >= startToday -> "Hoy"
        updatedAtMs >= startToday - dayMs -> "Ayer"
        updatedAtMs >= startToday - 6 * dayMs -> "Esta semana"
        else -> "Anteriores"
    }
}

/** "menos de 1 min", "35 min", "1 h", "1 h 20 min". */
private fun formatRecentRemaining(ms: Long): String {
    val totalMin = ((ms + 59_999L) / 60_000L).toInt()
    return when {
        totalMin < 1 -> "menos de 1 min"
        totalMin < 60 -> "$totalMin min"
        else -> {
            val h = totalMin / 60
            val m = totalMin % 60
            if (m == 0) "$h h" else "$h h $m min"
        }
    }
}