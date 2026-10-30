package com.marco.nuvox.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.marco.nuvox.data.DownloadStatus
import com.marco.nuvox.data.DownloadsStore
import com.marco.nuvox.data.SearchResult
import com.marco.nuvox.data.deleteDownload
import kotlinx.coroutines.launch

/**
 * Canciones descargadas (DownloadsStore). Tocar una reproduce la lista de
 * descargas desde ahí; el ícono de basura la elimina (archivo + registro,
 * con la misma deleteDownload() que usa el reproductor).
 *
 * Reproducir sin conexión depende de PlaybackQueue (según el comentario de
 * MainActivity, init(this) existe para leer los archivos descargados) —
 * pendiente de probar en el teléfono con modo avión.
 */
@Composable
fun DownloadsScreen(
    onBackClick: () -> Unit,
    onSongClick: (List<SearchResult>, Int) -> Unit
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    val downloads by DownloadsStore.getDownloads(context).collectAsState(initial = emptyList())
    val downloadingIds by DownloadStatus.downloading.collectAsState()

    val songs = remember(downloads) {
        downloads.map { d ->
            SearchResult(
                videoId = d.videoId,
                title = d.title,
                artist = d.artist,
                duration = 0,
                thumbnail = d.thumbnail,
                views = "",
                durationText = "",
                publishedTime = ""
            )
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF121212))
            .statusBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBackClick) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Volver", tint = Color.White)
            }
            Column {
                Text(
                    text = "Descargas",
                    color = Color.White,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold
                )
                if (downloads.isNotEmpty()) {
                    Text(
                        text = if (downloads.size == 1) "1 canción" else "${downloads.size} canciones",
                        color = Color(0xFFB3B3B3),
                        fontSize = 13.sp
                    )
                }
            }
        }

        if (downloadingIds.isNotEmpty()) {
            Text(
                text = if (downloadingIds.size == 1) "Descargando 1 canción…" else "Descargando ${downloadingIds.size} canciones…",
                color = Color(0xFF1ED760),
                fontSize = 13.sp,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
            )
        }

        if (songs.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize().padding(horizontal = 32.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Todavía no descargaste ninguna canción.",
                    color = Color.Gray,
                    fontSize = 16.sp
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                itemsIndexed(songs, key = { _, song -> song.videoId }) { index, song ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSongClick(songs, index) }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AsyncImage(
                            model = song.thumbnail,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(52.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(Color.DarkGray)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = song.title,
                                color = Color.White,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = song.artist,
                                color = Color(0xFFB3B3B3),
                                fontSize = 13.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(onClick = {
                            val downloaded = downloads.find { it.videoId == song.videoId }
                                ?: return@IconButton
                            coroutineScope.launch { deleteDownload(context, downloaded) }
                        }) {
                            Icon(
                                Icons.Rounded.Delete,
                                contentDescription = "Eliminar descarga",
                                tint = Color(0xFFB3B3B3)
                            )
                        }
                    }
                }
            }
        }
    }
}