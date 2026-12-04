package com.marco.nuvox.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.marco.nuvox.data.EpisodeProgress
import com.marco.nuvox.data.FeedEpisode

// NUEVO (pestaña "Seguiendo" de Podcasts): piezas de interfaz que usa
// LibraryScreen cuando está activo el filtro "Podcasts".
//
//  - PodcastSubTabs: "Seguiendo" (episodios más recientes) y "Mis podcasts"
//    (la lista de siempre con PodcastRow).
//  - FollowingEmptyState: sin podcasts seguidos, con botón "Explorar podcasts".
//  - FeedEpisodeRow: un episodio con el nombre del podcast, progreso y título
//    en verde si está sonando.

enum class PodcastSubTab { FOLLOWING, MY_PODCASTS }

@Composable
fun PodcastSubTabs(selected: PodcastSubTab, onSelect: (PodcastSubTab) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(24.dp)
    ) {
        SubTabLabel(
            text = "Seguiendo",
            isSelected = selected == PodcastSubTab.FOLLOWING,
            onClick = { onSelect(PodcastSubTab.FOLLOWING) }
        )
        SubTabLabel(
            text = "Mis podcasts",
            isSelected = selected == PodcastSubTab.MY_PODCASTS,
            onClick = { onSelect(PodcastSubTab.MY_PODCASTS) }
        )
    }
}

@Composable
private fun SubTabLabel(text: String, isSelected: Boolean, onClick: () -> Unit) {
    // IntrinsicSize.Max: el subrayado mide lo mismo que el texto, no todo el ancho.
    Column(modifier = Modifier.width(IntrinsicSize.Max).clickable { onClick() }) {
        Text(
            text = text,
            color = if (isSelected) Color.White else Color.Gray,
            fontSize = 15.sp,
            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
            modifier = Modifier.padding(vertical = 8.dp)
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(2.dp)
                .background(if (isSelected) Color(0xFF1DB954) else Color.Transparent)
        )
    }
}

@Composable
fun FollowingHeader() {
    Text(
        text = "Episodios más recientes",
        color = Color.White,
        fontSize = 16.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
    )
}

@Composable
fun FollowingEmptyState(onExploreClick: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            Icons.Rounded.MusicNote,
            contentDescription = null,
            tint = Color.Gray,
            modifier = Modifier.size(40.dp)
        )
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = "Todavía no sigues ningún podcast",
            color = Color.White,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "Sigue tus podcasts favoritos y aquí vas a ver sus episodios más recientes.",
            color = Color.Gray,
            fontSize = 14.sp,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(24.dp))
        Button(
            onClick = onExploreClick,
            colors = ButtonDefaults.buttonColors(
                containerColor = Color(0xFF1DB954),
                contentColor = Color.Black
            )
        ) {
            Text("Explorar podcasts", fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
fun FollowingLoading() {
    Box(
        modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp),
        contentAlignment = Alignment.Center
    ) {
        CircularProgressIndicator(color = Color(0xFF1DB954))
    }
}

// Mensaje simple; con onRetry muestra además el botón "Reintentar".
@Composable
fun FollowingMessage(message: String, onRetry: (() -> Unit)? = null) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = message,
            color = Color.Gray,
            fontSize = 14.sp,
            textAlign = TextAlign.Center
        )
        if (onRetry != null) {
            Spacer(modifier = Modifier.height(16.dp))
            Button(
                onClick = onRetry,
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFF2A2A2A),
                    contentColor = Color.White
                )
            ) {
                Text("Reintentar")
            }
        }
    }
}

// Tocar la fila reproduce el episodio; tocar el nombre del podcast abre su ficha.
@Composable
fun FeedEpisodeRow(
    item: FeedEpisode,
    isCurrent: Boolean,
    progress: EpisodeProgress?,
    onPlay: () -> Unit,
    onOpenPodcast: () -> Unit
) {
    val episode = item.episode
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onPlay() }
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val thumbnail = episode.thumbnail.ifBlank { item.podcastThumbnail }
        val context = androidx.compose.ui.platform.LocalContext.current
        val imageRequest = remember(item.podcastBrowseId, thumbnail) {
            podcastCoverRequest(context, item.podcastBrowseId, thumbnail)
        }
        Box(
            modifier = Modifier
                .size(64.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(Color(0xFF2A2A2A)),
            contentAlignment = Alignment.Center
        ) {
            if (thumbnail.isNotBlank()) {
                AsyncImage(
                    model = imageRequest,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Icon(
                    Icons.Rounded.MusicNote,
                    contentDescription = null,
                    tint = Color.Gray,
                    modifier = Modifier.size(24.dp)
                )
            }
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.podcastTitle,
                color = Color.Gray,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.clickable { onOpenPodcast() }.padding(vertical = 2.dp)
            )
            val titleColor by animateColorAsState(
                targetValue = if (isCurrent) Color(0xFF1DB954) else Color.White,
                label = "feedTitleColor"
            )
            Text(
                text = episode.title,
                color = titleColor,
                fontSize = 15.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            val metaParts = listOfNotNull(
                episode.publishedText?.takeIf { it.isNotBlank() },
                feedProgressLabel(progress) ?: episode.durationText?.takeIf { it.isNotBlank() }
            )
            if (metaParts.isNotEmpty()) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = metaParts.joinToString(" • "),
                    color = Color.Gray,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (progress != null && !progress.isFinished) {
                Spacer(modifier = Modifier.height(6.dp))
                FeedProgressBar(
                    fraction = progress.fraction,
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(2.dp))
                )
            }
        }
        Icon(
            Icons.Rounded.PlayArrow,
            contentDescription = "Reproducir",
            tint = Color(0xFF1DB954),
            modifier = Modifier.size(28.dp).clip(CircleShape)
        )
    }
}

// Barra fina de avance (misma idea que la de PodcastDetailScreen, que es privada
// de ese archivo).
@Composable
private fun FeedProgressBar(fraction: Float, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .height(3.dp)
            .background(Color(0xFF3A3A3A))
    ) {
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .fillMaxWidth(fraction.coerceIn(0f, 1f))
                .background(Color(0xFF1DB954))
        )
    }
}

// "Quedan 18 min" / "Escuchado"; null si el episodio no tiene avance guardado.
private fun feedProgressLabel(progress: EpisodeProgress?): String? = when {
    progress == null -> null
    progress.isFinished -> "Escuchado"
    else -> "Quedan ${formatFeedRemaining(progress.remainingMs)}"
}

private fun formatFeedRemaining(ms: Long): String {
    val totalMin = (ms / 60_000L).toInt()
    return when {
        totalMin >= 60 -> {
            val hours = totalMin / 60
            val minutes = totalMin % 60
            if (minutes == 0) "$hours h" else "$hours h $minutes min"
        }
        totalMin >= 1 -> "$totalMin min"
        else -> "menos de 1 min"
    }
}