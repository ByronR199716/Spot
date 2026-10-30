package com.marco.nuvox.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.marco.nuvox.data.MoodPlaylist
import com.marco.nuvox.data.SearchResult
import com.marco.nuvox.data.YTMusicApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun MoodGenreDetailScreen(
    title: String,
    params: String,
    onBackClick: () -> Unit,
    onSongClick: (List<SearchResult>, Int) -> Unit
    // TODO (pedido 4.A, wiring pendiente — necesita PlaybackQueue.kt,
    // DownloadsStore.kt y PinsStore.kt que no se vieron completos esta
    // sesión): agregar acá los callbacks reales que hoy están comentados
    // como TODO más abajo (insertNext, appendToQueue, comenzar mix manual,
    // descarga, pin, share, shortcut) y pasarlos desde MainScreen/NavHost
    // igual que onSongClick.
) {
    var playlists by remember { mutableStateOf<List<MoodPlaylist>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }

    var selectedPlaylist by remember { mutableStateOf<MoodPlaylist?>(null) }
    var playlistTracks by remember { mutableStateOf<List<SearchResult>>(emptyList()) }
    var isLoadingTracks by remember { mutableStateOf(false) }

    // Qué está mostrando el sheet de opciones ahora mismo (null = cerrado).
    // Guarda tanto el target (para el header) como de qué playlist/canción
    // se trata, para que los callbacks TODO sepan sobre qué actuar.
    var optionsSheetFor by remember { mutableStateOf<OptionsTarget?>(null) }

    LaunchedEffect(params) {
        isLoading = true
        try {
            playlists = withContext(Dispatchers.IO) {
                if (params.isBlank()) {
                    emptyList()
                } else {
                    YTMusicApi.getMoodCategoryPlaylists(params)
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        } finally {
            isLoading = false
        }
    }

    LaunchedEffect(selectedPlaylist) {
        val playlist = selectedPlaylist
        if (playlist == null) {
            playlistTracks = emptyList()
            return@LaunchedEffect
        }
        isLoadingTracks = true
        try {
            playlistTracks = withContext(Dispatchers.IO) {
                YTMusicApi.getAlbumTracks(playlist.browseId, "Varios artistas")
            }
        } catch (e: Exception) {
            e.printStackTrace()
            playlistTracks = emptyList()
        } finally {
            isLoadingTracks = false
        }
    }

    BackHandler(enabled = selectedPlaylist != null) {
        selectedPlaylist = null
    }

    Box(modifier = Modifier.fillMaxSize().background(Color(0xFF121212))) {
        Column(modifier = Modifier.fillMaxSize()) {

            // --- Hero: imagen de fondo difuminada + back button ---
            // Nota: usa la carátula de la primera playlist como hero (no hay
            // una imagen dedicada por categoría en el modelo actual). Si
            // YTMusicApi devuelve una imagen de categoría en el futuro,
            // conviene usar esa en vez de esto.
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(180.dp)
            ) {
                val heroThumb = selectedPlaylist?.thumbnail
                    ?: playlists.firstOrNull { it.thumbnail.isNotBlank() }?.thumbnail
                AsyncImage(
                    model = heroThumb,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.DarkGray)
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color.Black.copy(alpha = 0.35f), Color(0xFF121212))
                            )
                        )
                )
                IconButton(
                    onClick = { if (selectedPlaylist != null) selectedPlaylist = null else onBackClick() },
                    modifier = Modifier.statusBarsPadding().padding(4.dp)
                ) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Volver", tint = Color.White)
                }
            }

            // --- Chip de categoría ---
            // Nota: hoy MoodGenreDetailScreen recibe una sola categoría por
            // ruta ("moodgenre/{title}/{params}"), no una lista de categorías
            // hermanas para armar una fila de chips scrolleable como en la
            // captura de referencia. Este chip muestra solo la categoría
            // actual. Para chips reales que cambien de categoría sin volver
            // atrás, hace falta rediseñar la navegación (traer la lista de
            // categorías hermanas y cambiar `params` in-place) — no incluido
            // acá, avisar si se quiere ese alcance.
            Row(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(20.dp))
                        .background(Color.White)
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = selectedPlaylist?.title ?: title,
                        color = Color.Black,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            val playlist = selectedPlaylist
            if (playlist == null) {
                // --- "Selección rápida": lista de playlists de la categoría ---
                if (isLoading) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = Color(0xFF1ED760))
                    }
                } else if (playlists.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(text = "No se encontraron playlists para esta categoría", color = Color.Gray, fontSize = 14.sp)
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(text = "Selección rápida", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                        // TODO: "Reproducir todo" necesita una función tipo
                        // playbackQueue.playFrom(...) armada con las canciones
                        // combinadas de las playlists visibles — no wireado acá.
                        AssistChip(
                            onClick = { /* TODO: reproducir todo */ },
                            label = { Text("Reproducir todo", fontSize = 13.sp) },
                            leadingIcon = { Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp)) }
                        )
                    }
                    LazyColumn(contentPadding = PaddingValues(bottom = 140.dp)) {
                        items(playlists) { item ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { selectedPlaylist = item }
                                    .padding(horizontal = 16.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                AsyncImage(
                                    model = item.thumbnail,
                                    contentDescription = item.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(56.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(Color.DarkGray)
                                )
                                Spacer(modifier = Modifier.width(16.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.title,
                                        color = Color.White,
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    // Nota: se sigue usando item.subtitle tal cual
                                    // viene de MoodPlaylist. El modelo actual no
                                    // tiene un campo dedicado de conteo de
                                    // reproducciones ("146 M reproducciones") —
                                    // si YTMusicApi.getMoodCategoryPlaylists lo
                                    // expone en el futuro, mostrarlo acá en vez
                                    // de/además de subtitle.
                                    if (item.subtitle.isNotBlank()) {
                                        Text(
                                            text = item.subtitle,
                                            color = Color.Gray,
                                            fontSize = 13.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                IconButton(onClick = {
                                    optionsSheetFor = OptionsTarget.Playlist(
                                        title = item.title,
                                        subtitle = item.subtitle,
                                        thumbnail = item.thumbnail
                                    )
                                }) {
                                    Icon(Icons.Rounded.MoreVert, contentDescription = "Opciones", tint = Color.LightGray)
                                }
                            }
                        }
                    }
                }
            } else {
                // --- Lista de canciones de la playlist elegida ---
                if (isLoadingTracks) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = Color(0xFF1ED760))
                    }
                } else if (playlistTracks.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(text = "No se encontraron canciones en esta playlist", color = Color.Gray, fontSize = 14.sp)
                    }
                } else {
                    LazyColumn(contentPadding = PaddingValues(bottom = 140.dp)) {
                        itemsIndexed(playlistTracks) { index, track ->
                            val nowPlaying = isNowPlaying(track.videoId)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .nowPlayingBackground(nowPlaying)
                                    .clickable { onSongClick(playlistTracks, index) }
                                    .padding(horizontal = 16.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box {
                                    AsyncImage(
                                        model = track.thumbnail,
                                        contentDescription = track.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(56.dp)
                                            .clip(RoundedCornerShape(4.dp))
                                            .background(Color.DarkGray)
                                    )
                                    if (nowPlaying) NowPlayingCoverOverlay(4.dp)
                                }
                                Spacer(modifier = Modifier.width(16.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = track.title,
                                        color = if (nowPlaying) NowPlayingGreen else Color.White,
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = track.artist,
                                        color = Color.Gray,
                                        fontSize = 13.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                IconButton(onClick = {
                                    optionsSheetFor = OptionsTarget.Song(
                                        title = track.title,
                                        artist = track.artist,
                                        thumbnail = track.thumbnail
                                    )
                                }) {
                                    Icon(Icons.Rounded.MoreVert, contentDescription = "Opciones", tint = Color.LightGray)
                                }
                            }
                        }
                    }
                }
            }
        }

        val target = optionsSheetFor
        if (target != null) {
            SongOptionsSheet(
                target = target,
                // TODO: estados reales de descarga/pin — hoy hardcodeados
                // porque DownloadsStore.kt y PinsStore.kt no se vieron
                // completos esta sesión. Reemplazar por el estado real
                // (ej. downloadsStore.isDownloaded(id), pinsStore.isPinned(id)).
                isDownloaded = false,
                isDownloading = false,
                isPinned = false,
                onDismiss = { optionsSheetFor = null },
                onPlayNext = { /* TODO: playbackQueue.insertNext(...) — falta agregar esa función en PlaybackQueue.kt */ optionsSheetFor = null },
                onAddToQueue = { /* TODO: playbackQueue.appendToQueue(...) — falta agregar esa función en PlaybackQueue.kt */ optionsSheetFor = null },
                onAddToPlaylist = { /* TODO: abrir AddToPlaylistDialog con esta canción/playlist */ optionsSheetFor = null },
                onShare = { /* TODO: Android share intent (Intent.ACTION_SEND) */ optionsSheetFor = null },
                onStartMix = { /* TODO: separar fetchAndAppendSmartRadio() de PlaybackQueue.kt en función reusable y llamarla acá */ optionsSheetFor = null },
                onDownloadToggle = { /* TODO: downloadsStore toggle */ optionsSheetFor = null },
                onPinToShortcut = { /* TODO: ShortcutManagerCompat.pushDynamicShortcut(...) */ optionsSheetFor = null },
                onPinToggle = { /* TODO: pinsStore toggle */ optionsSheetFor = null }
            )
        }
    }
}