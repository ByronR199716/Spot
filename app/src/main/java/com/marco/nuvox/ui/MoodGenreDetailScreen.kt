package com.marco.nuvox.ui

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.marco.nuvox.data.AppSettings
import com.marco.nuvox.data.DownloadStatus
import com.marco.nuvox.data.DownloadsStore
import com.marco.nuvox.data.PinResult
import com.marco.nuvox.data.PinnedItem
import com.marco.nuvox.data.PinnedItemType
import com.marco.nuvox.data.PinsStore
import com.marco.nuvox.data.deleteDownload
import com.marco.nuvox.data.downloadSong
import com.marco.nuvox.player.PlaybackQueue
import com.marco.nuvox.util.SynchronizedCache
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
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
) {
    var playlists by remember { mutableStateOf<List<MoodPlaylist>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }

    var selectedPlaylist by remember { mutableStateOf<MoodPlaylist?>(null) }
    var playlistTracks by remember { mutableStateOf<List<SearchResult>>(emptyList()) }
    var isLoadingTracks by remember { mutableStateOf(false) }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val downloads by remember(context) { DownloadsStore.getDownloads(context) }
        .collectAsStateWithLifecycle(initialValue = emptyList())
    val downloading by DownloadStatus.downloading.collectAsStateWithLifecycle()
    val pins by remember(context) { PinsStore.getPins(context) }.collectAsStateWithLifecycle(initialValue = emptyList())
    val country = AppSettings.catalogCountry
    val trackCache = remember(params, country) { SynchronizedCache<String, List<SearchResult>>() }
    var option by remember { mutableStateOf<MoodAction?>(null) }
    var pendingCollection by remember { mutableStateOf<List<SearchResult>?>(null) }
    var actionInProgress by remember { mutableStateOf(false) }
    var menuTracks by remember(option) { mutableStateOf<List<SearchResult>>(emptyList()) }

    suspend fun tracksFor(playlist: MoodPlaylist): List<SearchResult> =
        trackCache.getOrPut(playlist.browseId) {
            YTMusicApi.getAlbumTracks(playlist.browseId, "Varios artistas").takeIf { it.isNotEmpty() }
        }.orEmpty()

    fun tell(message: String) = Toast.makeText(context, message, Toast.LENGTH_SHORT).show()

    fun runAction(work: suspend () -> Unit) {
        if (actionInProgress) return
        actionInProgress = true
        option = null
        scope.launch {
            try {
                work()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                tell("No se pudo completar la acción. Prueba de nuevo.")
            } finally {
                actionInProgress = false
            }
        }
    }

    LaunchedEffect(option, trackCache) {
        val playlist = (option as? MoodAction.Playlist)?.playlist ?: return@LaunchedEffect
        menuTracks = loadMoodTracks(listOf(playlist), ::tracksFor).tracks
    }

    LaunchedEffect(params, country) {
        isLoading = true
        try {
            playlists = withContext(Dispatchers.IO) {
                if (params.isBlank()) {
                    emptyList()
                } else {
                    YTMusicApi.getMoodCategoryPlaylists(params)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            e.printStackTrace()
        } finally {
            isLoading = false
        }
    }

    LaunchedEffect(selectedPlaylist, trackCache) {
        val playlist = selectedPlaylist
        if (playlist == null) {
            playlistTracks = emptyList()
            return@LaunchedEffect
        }
        isLoadingTracks = true
        try {
            playlistTracks = withContext(Dispatchers.IO) {
                tracksFor(playlist)
            }
        } catch (e: CancellationException) {
            throw e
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

    val background = MaterialTheme.colorScheme.background
    val accent = MaterialTheme.colorScheme.primary
    Box(modifier = Modifier.fillMaxSize().background(background)) {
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
                                colors = listOf(Color.Black.copy(alpha = 0.35f), background)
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
            // aquí, avisar si se quiere ese alcance.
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
                        CircularProgressIndicator(color = accent)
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
                        AssistChip(
                            enabled = !actionInProgress,
                            onClick = {
                                runAction {
                                    val result = loadMoodTracks(playlists, ::tracksFor)
                                    if (result.tracks.isEmpty()) tell("No se pudieron cargar canciones de esta categoría.")
                                    else {
                                        PlaybackQueue.setSourcePlaylist(null)
                                        onSongClick(result.tracks, 0)
                                        if (result.unavailable > 0) tell("Hay playlists de la categoría sin pistas disponibles.")
                                    }
                                }
                            },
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
                                    // expone en el futuro, mostrarlo aquí en vez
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
                                    option = MoodAction.Playlist(item)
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
                        CircularProgressIndicator(color = accent)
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
                                    .clickable {
                                        PlaybackQueue.setSourcePlaylist(playlist.browseId, playlist.title, playlist.subtitle, playlist.thumbnail)
                                        onSongClick(playlistTracks, index)
                                    }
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
                                    option = MoodAction.Song(track)
                                }) {
                                    Icon(Icons.Rounded.MoreVert, contentDescription = "Opciones", tint = Color.LightGray)
                                }
                            }
                        }
                    }
                }
            }
        }

        if (actionInProgress) LinearProgressIndicator(Modifier.fillMaxWidth().align(Alignment.TopCenter))
    }

    option?.let { target ->
        val song = (target as? MoodAction.Song)?.track
        val playlist = (target as? MoodAction.Playlist)?.playlist
        val download = song?.let { track -> downloads.firstOrNull { it.videoId == track.videoId && !it.isVideo } }
        val ownedDownloads = if (playlist == null) emptyList() else downloads.filter { it.playlistId == playlist.browseId }
        val downloadedIds = downloads.mapTo(HashSet()) { it.videoId }
        val allDownloaded = menuTracks.isNotEmpty() && menuTracks.all { it.videoId in downloadedIds }
        val isDownloading = if (song != null) song.videoId in downloading
            else menuTracks.any { it.videoId in downloading }
        val pinned = if (song != null) {
            PinnedItem(song.videoId, PinnedItemType.SONG, song.title, song.artist, song.thumbnail, System.currentTimeMillis())
        } else {
            requireNotNull(playlist)
            PinnedItem(playlist.browseId, PinnedItemType.PLAYLIST, playlist.title, playlist.subtitle,
                playlist.thumbnail, System.currentTimeMillis())
        }

        fun actOnTracks(action: suspend (List<SearchResult>) -> Unit) = runAction {
            val tracks = if (song != null) listOf(song) else tracksFor(requireNotNull(playlist))
            if (tracks.isEmpty()) tell("No se encontraron canciones disponibles.")
            else action(tracks)
        }

        SongOptionsSheet(
            target = if (song != null) OptionsTarget.Song(song.title, song.artist, song.thumbnail)
                else OptionsTarget.Playlist(pinned.title, pinned.subtitle, pinned.thumbnail),
            isDownloaded = download != null || (allDownloaded && ownedDownloads.isNotEmpty()),
            isDownloading = isDownloading,
            isPinned = PinsStore.isPinned(pins, pinned.id, pinned.type),
            onDismiss = { option = null },
            onPlayNext = {
                actOnTracks {
                    val added = PlaybackQueue.addToQueue(it, next = true)
                    tell(if (added == 0) "Las canciones ya están en la cola." else "Agregadas a continuación: $added")
                }
            },
            onAddToQueue = {
                actOnTracks {
                    val added = PlaybackQueue.addToQueue(it, next = false)
                    tell(if (added == 0) "Las canciones ya están en la cola." else "Agregadas a la cola: $added")
                }
            },
            onAddToPlaylist = { actOnTracks { pendingCollection = it } },
            onShare = {
                runAction {
                    if (song != null) shareSong(context, song) else shareCatalogPlaylist(context, requireNotNull(playlist))
                }
            },
            onStartMix = {
                actOnTracks {
                    onSongClick(listOf(it.first()), 0)
                    PlaybackQueue.startMix(it.first(), scope)
                }
            },
            onDownloadToggle = {
                when {
                    download != null -> runAction { deleteDownload(context, download) }
                    song != null -> runAction { downloadSong(context, song) }
                    allDownloaded && ownedDownloads.isNotEmpty() -> runAction {
                        ownedDownloads.forEach { deleteDownload(context, it) }
                    }
                    else -> actOnTracks { songs ->
                        requireNotNull(playlist)
                        val missing = songs.filterNot { it.videoId in downloadedIds || it.videoId in downloading }
                        missing.forEach { downloadSong(context, it, playlist.browseId, playlist.title, playlist.thumbnail) }
                        tell(if (missing.isEmpty()) "Estas canciones ya están descargadas o en curso."
                            else "Descargas iniciadas: ${missing.size}")
                    }
                }
            },
            onPinToShortcut = {
                runAction {
                    val requested = if (song != null) pinSongShortcut(context, song)
                        else pinPlaylistShortcut(context, requireNotNull(playlist))
                    if (!requested) tell("El iniciador no admite accesos directos o rechazó la solicitud.")
                }
            },
            onPinToggle = {
                runAction {
                    if (PinsStore.togglePin(context, pinned) == PinResult.LIMIT_REACHED) {
                        tell("La sección Fijados alcanzó su límite.")
                    }
                }
            },
            onGoToArtist = song?.takeIf { it.artist.isNotBlank() }?.let { s ->
                { option = null; SpotNav.goToArtists(s.artist) }
            },
            onGoToAlbum = song?.let { s ->
                {
                    option = null
                    SpotNav.openAlbumForSong?.invoke(s.videoId, s.title, s.artist, true)
                }
            }
        )
    }
    pendingCollection?.let { AddToPlaylistDialog(songs = it, onDismiss = { pendingCollection = null }) }
}

private sealed interface MoodAction {
    data class Playlist(val playlist: MoodPlaylist) : MoodAction
    data class Song(val track: SearchResult) : MoodAction
}
