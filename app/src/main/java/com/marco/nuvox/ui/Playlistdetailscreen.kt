package com.marco.nuvox.ui

import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.LibraryAdd
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.OndemandVideo
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.marco.nuvox.data.AlbumOrPlaylistDetails
import com.marco.nuvox.data.AlbumsStore
import com.marco.nuvox.data.FavoritesStore
import com.marco.nuvox.data.PinResult
import com.marco.nuvox.data.PinnedItem
import com.marco.nuvox.data.PinnedItemType
import com.marco.nuvox.data.PinsStore
import com.marco.nuvox.data.PlaylistHeader
import com.marco.nuvox.data.PlaylistsStore
import com.marco.nuvox.data.SavedAlbum
import com.marco.nuvox.data.SearchResult
import com.marco.nuvox.data.YTMusicApi
import com.marco.nuvox.data.downloadSong
import com.marco.nuvox.data.toFavoriteSong
import com.marco.nuvox.data.toSearchResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URI

private val PLAY_COUNT_REGEX = Regex(
    pattern = """^\d+([.,]\d+)?\s*[KMBkmbMm]?\s*(de\s+)?(reproducciones|vistas|views|plays|oyentes|suscriptores).*$""",
    option = RegexOption.IGNORE_CASE
)

private val DURATION_ONLY_REGEX = Regex("""^\d{1,2}:\d{2}(:\d{2})?$""")

private fun isPlayCountOrNoise(text: String): Boolean {
    val trimmed = text.trim()
    if (trimmed.isBlank()) return true
    if (PLAY_COUNT_REGEX.matches(trimmed)) return true
    if (DURATION_ONLY_REGEX.matches(trimmed)) return true
    val lower = trimmed.lowercase()
    return lower.endsWith("reproducciones") ||
            lower.endsWith("vistas") ||
            lower.endsWith("views") ||
            lower.endsWith("plays")
}

private fun sanitizeTrackArtist(rawArtist: String, fallbackArtist: String?): String {
    val parts = rawArtist
        .split("•", "·", "|")
        .map { it.trim() }
        .filter { it.isNotBlank() && !isPlayCountOrNoise(it) }

    if (parts.isNotEmpty()) {
        return parts.first()
    }

    val cleanFallback = fallbackArtist?.trim()
        ?.takeIf { it.isNotBlank() && !it.equals("YouTube Music", ignoreCase = true) && !isPlayCountOrNoise(it) }

    return cleanFallback ?: ""
}

private fun fetchRealArtistForVideo(videoId: String): String? {
    return try {
        val url = URI.create("https://www.youtube.com/oembed?url=https://www.youtube.com/watch?v=$videoId&format=json").toURL()
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 5_000
            readTimeout = 5_000
        }
        val author = if (conn.responseCode in 200..299) {
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            JSONObject(body).optString("author_name")
                .removeSuffix(" - Topic")
                .removeSuffix("VEVO")
                .trim()
                .takeIf { it.isNotBlank() }
        } else null
        conn.disconnect()
        author
    } catch (_: Exception) {
        null
    }
}

private fun looksLikeCatalogBrowseId(id: String): Boolean {
    return id.startsWith("VL") ||
            id.startsWith("MPRE") ||
            id.startsWith("OLAK") ||
            id.startsWith("RDCLAK") ||
            id.startsWith("PL") ||
            id.startsWith("RD")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaylistDetailScreen(
    playlistId: String,
    catalogTitle: String? = null,
    catalogArtist: String? = null,
    catalogThumbnail: String? = null,
    onBackClick: () -> Unit,
    onSongClick: (List<SearchResult>, Int) -> Unit,
    onArtistClick: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    val playlists by PlaylistsStore.getPlaylists(context).collectAsState(initial = emptyList())
    val localPlaylist = remember(playlists, playlistId) { playlists.find { it.id == playlistId } }

    val isCatalogAlbum = localPlaylist == null && (catalogTitle != null || looksLikeCatalogBrowseId(playlistId))

    var catalogAlbumSongs by remember(playlistId) { mutableStateOf<List<SearchResult>?>(null) }
    var catalogHeader by remember(playlistId) { mutableStateOf<PlaylistHeader?>(null) }
    var catalogAlbumLoading by remember(playlistId) { mutableStateOf(false) }
    var catalogAlbumFailed by remember(playlistId) { mutableStateOf(false) }

    var isSearchInPlaylistActive by remember { mutableStateOf(false) }
    var inPlaylistQuery by remember { mutableStateOf("") }
    var pendingDownloadTarget by remember { mutableStateOf<List<SearchResult>?>(null) }

    LaunchedEffect(playlistId, isCatalogAlbum) {
        if (isCatalogAlbum) {
            catalogAlbumLoading = true
            catalogAlbumFailed = false
            val details: AlbumOrPlaylistDetails? = try {
                withContext(Dispatchers.IO) {
                    YTMusicApi.getAlbumOrPlaylistDetails(playlistId, catalogArtist ?: "")
                }
            } catch (_: Exception) {
                null
            }
            if (details == null || details.tracks.isEmpty()) {
                catalogAlbumFailed = true
                catalogAlbumLoading = false
            } else {
                val fallbackCreator = details.header?.creatorName ?: catalogArtist
                val sanitizedTracks = details.tracks.map { track ->
                    val cleanedArtist = sanitizeTrackArtist(track.artist, fallbackCreator)
                    track.copy(artist = cleanedArtist)
                }
                catalogAlbumSongs = sanitizedTracks
                catalogHeader = details.header
                catalogAlbumLoading = false

                val missingArtistIds = sanitizedTracks.filter { it.artist.isBlank() }.map { it.videoId }.distinct()
                if (missingArtistIds.isNotEmpty()) {
                    val resolvedMap = withContext(Dispatchers.IO) {
                        coroutineScope {
                            missingArtistIds.map { vid ->
                                async {
                                    vid to fetchRealArtistForVideo(vid)
                                }
                            }.awaitAll().toMap()
                        }
                    }
                    catalogAlbumSongs = sanitizedTracks.map { track ->
                        if (track.artist.isBlank()) {
                            val resolved = resolvedMap[track.videoId]
                            if (!resolved.isNullOrBlank()) track.copy(artist = resolved) else track
                        } else {
                            track
                        }
                    }
                }
            }
        }
    }

    val favorites by FavoritesStore.getFavorites(context).collectAsState(initial = emptyList())
    val favoriteIds = remember(favorites) { favorites.map { it.videoId }.toSet() }

    val pins by PinsStore.getPins(context).collectAsState(initial = emptyList())
    val savedAlbums by AlbumsStore.getSavedAlbums(context).collectAsState(initial = emptyList())
    var showOptionsSheet by remember { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }

    val notFound = !isCatalogAlbum && localPlaylist == null
    val catalogAlbumErrored = isCatalogAlbum && !catalogAlbumLoading && catalogAlbumFailed

    Box(modifier = Modifier.fillMaxSize().background(Color(0xFF121212))) {
        if (isCatalogAlbum && catalogAlbumLoading) {
            Column(modifier = Modifier.fillMaxSize().statusBarsPadding()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onBackClick) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Volver", tint = Color.White)
                    }
                }
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = Color(0xFF1ED760))
                }
            }
            return@Box
        }

        if (notFound || catalogAlbumErrored) {
            Column(
                modifier = Modifier.fillMaxSize().statusBarsPadding(),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onBackClick) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Volver", tint = Color.White)
                    }
                }
                Box(
                    modifier = Modifier.fillMaxSize().padding(horizontal = 32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (catalogAlbumErrored)
                            "No se pudo cargar este álbum o playlist. Probá de nuevo más tarde."
                        else
                            "Esta playlist ya no existe.",
                        color = Color.Gray,
                        fontSize = 16.sp,
                        textAlign = TextAlign.Center
                    )
                }
            }
            return@Box
        }

        val displayName = catalogHeader?.title ?: localPlaylist?.name ?: catalogTitle.orEmpty()
        val songsAsResults = remember(localPlaylist, catalogAlbumSongs, catalogHeader, catalogArtist) {
            val rawList = localPlaylist?.songs?.map { it.toSearchResult() } ?: catalogAlbumSongs.orEmpty()
            val fallbackCreator = catalogHeader?.creatorName ?: catalogArtist
            rawList.map { song ->
                val cleanArtist = sanitizeTrackArtist(song.artist, fallbackCreator)
                if (cleanArtist != song.artist) song.copy(artist = cleanArtist) else song
            }
        }
        val visibleSongs = remember(songsAsResults, inPlaylistQuery) {
            val q = inPlaylistQuery.trim()
            if (q.isBlank()) songsAsResults
            else songsAsResults.filter {
                it.title.contains(q, ignoreCase = true) || it.artist.contains(q, ignoreCase = true)
            }
        }
        val duplicateCount = remember(songsAsResults) {
            songsAsResults.size - songsAsResults.distinctBy { it.videoId }.size
        }

        val coverThumbnail = catalogHeader?.thumbnail?.takeIf { it.isNotBlank() }
            ?: localPlaylist?.songs?.firstOrNull()?.thumbnail
            ?: catalogThumbnail?.takeIf { it.isNotBlank() }
            ?: songsAsResults.firstOrNull()?.thumbnail

        val sectionLabel = if (isCatalogAlbum && playlistId.startsWith("MPRE")) "Álbum" else "Playlist"
        val pinId = localPlaylist?.id ?: playlistId
        val isPinned = remember(pins, pinId) { PinsStore.isPinned(pins, pinId, PinnedItemType.PLAYLIST) }
        val isAlbumSaved = remember(savedAlbums, playlistId, isCatalogAlbum) {
            isCatalogAlbum && AlbumsStore.isSaved(savedAlbums, playlistId)
        }

        val cleanDuplicatesAction: () -> Unit = {
            coroutineScope.launch {
                if (duplicateCount <= 0) {
                    snackbarHostState.showSnackbar("No hay canciones duplicadas en esta lista")
                } else if (localPlaylist != null) {
                    val uniqueSongs = localPlaylist.songs.distinctBy { it.videoId }
                    val uniqueIds = uniqueSongs.map { it.videoId }.toSet()
                    PlaylistsStore.removeSongsFromPlaylist(context, localPlaylist.id, uniqueIds)
                    uniqueSongs.forEach { song ->
                        PlaylistsStore.addSongToPlaylist(context, localPlaylist.id, song, allowDuplicate = false)
                    }
                    snackbarHostState.showSnackbar("Se limpiaron $duplicateCount canciones duplicadas")
                } else {
                    catalogAlbumSongs = catalogAlbumSongs?.distinctBy { it.videoId }
                    snackbarHostState.showSnackbar("Se ocultaron $duplicateCount canciones duplicadas")
                }
            }
        }

        val saveCopyToLocalLibraryAction: () -> Unit = {
            if (songsAsResults.isNotEmpty()) {
                coroutineScope.launch {
                    val copyName = if (localPlaylist != null) "$displayName (Copia)" else displayName.ifBlank { "Mi Playlist" }
                    withContext(Dispatchers.IO) {
                        PlaylistsStore.createMixPlaylistFromSong(
                            context = context,
                            seedSong = songsAsResults.first(),
                            relatedSongs = songsAsResults.drop(1),
                            customName = copyName
                        )
                    }
                    snackbarHostState.showSnackbar("Guardada una copia en tu Biblioteca local")
                }
            } else {
                coroutineScope.launch { snackbarHostState.showSnackbar("La lista está vacía") }
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize().statusBarsPadding(),
            contentPadding = PaddingValues(bottom = 120.dp)
        ) {
            // --- CABECERA ---
            item {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onBackClick) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Volver", tint = Color.White)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (songsAsResults.isNotEmpty()) {
                            IconButton(onClick = { pendingDownloadTarget = songsAsResults }) {
                                Icon(
                                    imageVector = Icons.Rounded.Download,
                                    contentDescription = "Descargar playlist entera",
                                    tint = Color(0xFF1ED760)
                                )
                            }
                        }
                        if (isCatalogAlbum) {
                            IconButton(onClick = {
                                coroutineScope.launch {
                                    AlbumsStore.toggleAlbumSaved(
                                        context,
                                        SavedAlbum(
                                            id = playlistId,
                                            title = displayName,
                                            artist = catalogHeader?.creatorName ?: catalogArtist ?: "",
                                            thumbnail = coverThumbnail ?: "",
                                            songs = songsAsResults.map { it.toFavoriteSong() },
                                            savedAt = System.currentTimeMillis()
                                        )
                                    )
                                }
                            }) {
                                Icon(
                                    imageVector = if (isAlbumSaved) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                                    contentDescription = if (isAlbumSaved) "Quitar de guardados" else "Guardar en Biblioteca",
                                    tint = if (isAlbumSaved) Color(0xFF1ED760) else Color.White
                                )
                            }
                        }
                        IconButton(onClick = { showOptionsSheet = true }) {
                            Icon(Icons.Rounded.MoreVert, contentDescription = "Opciones Pro", tint = Color.White)
                        }
                    }
                }
            }

            if (isSearchInPlaylistActive) {
                item {
                    OutlinedTextField(
                        value = inPlaylistQuery,
                        onValueChange = { inPlaylistQuery = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                        placeholder = { Text("Buscar dentro de esta lista...", color = Color.Gray) },
                        singleLine = true,
                        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = Color.Gray) },
                        trailingIcon = {
                            IconButton(onClick = {
                                isSearchInPlaylistActive = false
                                inPlaylistQuery = ""
                            }) {
                                Icon(Icons.Rounded.Close, contentDescription = "Cerrar", tint = Color.Gray)
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White,
                            focusedBorderColor = Color(0xFF1ED760),
                            unfocusedBorderColor = Color(0xFF2A2A2A)
                        )
                    )
                }
            }

            // --- PORTADA + NOMBRE ---
            item {
                val header = catalogHeader
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .size(200.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xFF2A2A2A)),
                        contentAlignment = Alignment.Center
                    ) {
                        if (coverThumbnail != null) {
                            AsyncImage(
                                model = coverThumbnail,
                                contentDescription = "Portada de $displayName",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Icon(
                                Icons.AutoMirrored.Rounded.QueueMusic,
                                contentDescription = null,
                                tint = Color(0xFF5A5A5A),
                                modifier = Modifier.size(64.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = displayName,
                        color = Color.White,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.ExtraBold,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )

                    if (header != null) {
                        if (header.subtitleText.isNotBlank()) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = header.subtitleText,
                                color = Color.Gray,
                                fontSize = 13.sp,
                                textAlign = TextAlign.Center
                            )
                        }

                        val statsLine = listOfNotNull(header.viewsText, header.trackCountText, header.durationText)
                            .joinToString(" • ")
                        if (statsLine.isNotBlank()) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = statsLine,
                                color = Color.Gray,
                                fontSize = 13.sp,
                                textAlign = TextAlign.Center
                            )
                        }

                        val creatorName = header.creatorName
                        if (!creatorName.isNullOrBlank()) {
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = creatorName,
                                color = Color.White,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.clickable { onArtistClick(creatorName) }
                            )
                        }
                    } else {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "$sectionLabel • ${songsAsResults.size} canciones",
                            color = Color.Gray,
                            fontSize = 14.sp
                        )
                    }
                }
                Spacer(modifier = Modifier.height(20.dp))
            }

            // --- BOTÓN REPRODUCIR TODO ---
            if (visibleSongs.isNotEmpty()) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(56.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF1ED760))
                                .clickable { onSongClick(visibleSongs, 0) },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = "Reproducir todo", tint = Color.Black)
                        }
                    }
                    Spacer(modifier = Modifier.height(20.dp))
                }
            }

            // --- LISTA DE CANCIONES ---
            if (visibleSongs.isEmpty()) {
                item {
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp).padding(horizontal = 32.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (inPlaylistQuery.isNotBlank())
                                "No hay canciones que coincidan con \"$inPlaylistQuery\"."
                            else if (isCatalogAlbum)
                                "Este álbum o playlist no tiene canciones para mostrar."
                            else
                                "Todavía no agregaste canciones a esta playlist.",
                            color = Color.Gray,
                            fontSize = 14.sp,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            } else {
                itemsIndexed(visibleSongs, key = { idx, s -> "playlist_song_${s.videoId}_$idx" }) { index, song ->
                    PlaylistSongRow(
                        song = song,
                        isFavorite = favoriteIds.contains(song.videoId),
                        onClick = { onSongClick(visibleSongs, index) },
                        onToggleFavorite = {
                            coroutineScope.launch { FavoritesStore.toggleFavorite(context, song.toFavoriteSong()) }
                        },
                        onRemoveFromPlaylist = if (isCatalogAlbum) null else {
                            {
                                coroutineScope.launch {
                                    PlaylistsStore.removeSongFromPlaylist(context, playlistId, song.videoId)
                                }
                            }
                        }
                    )
                }
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 16.dp)
        )

        // --- MENÚ DE 3 PUNTOS ---
        if (showOptionsSheet) {
            PlaylistOptionsSheet(
                playlistName = displayName,
                subtitle = "$sectionLabel • ${songsAsResults.size} canciones",
                thumbnail = coverThumbnail,
                isPinned = isPinned,
                onShuffle = {
                    showOptionsSheet = false
                    if (songsAsResults.isEmpty()) {
                        coroutineScope.launch { snackbarHostState.showSnackbar("Esta $sectionLabel no tiene canciones") }
                    } else {
                        val startIndex = songsAsResults.indices.random()
                        if (!com.marco.nuvox.player.PlaybackQueue.shuffleEnabledFlow.value) {
                            com.marco.nuvox.player.PlaybackQueue.toggleShuffle()
                        }
                        onSongClick(songsAsResults, startIndex)
                    }
                },
                onSearchInList = {
                    showOptionsSheet = false
                    isSearchInPlaylistActive = true
                },
                onStartMix = {
                    showOptionsSheet = false
                    songsAsResults.firstOrNull()?.let { seed ->
                        com.marco.nuvox.player.PlaybackQueue.startMix(seed, coroutineScope)
                    }
                },
                onPlayNext = {
                    showOptionsSheet = false
                    songsAsResults.asReversed().forEach { com.marco.nuvox.player.PlaybackQueue.insertNext(it) }
                    coroutineScope.launch { snackbarHostState.showSnackbar("Se reproducirá a continuación") }
                },
                onAddToQueue = {
                    showOptionsSheet = false
                    songsAsResults.forEach { com.marco.nuvox.player.PlaybackQueue.appendToQueue(it) }
                    coroutineScope.launch { snackbarHostState.showSnackbar("Agregada a la fila") }
                },
                onAddToPlaylistRequest = {
                    showOptionsSheet = false
                    saveCopyToLocalLibraryAction()
                },
                onShare = {
                    showOptionsSheet = false
                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(
                            Intent.EXTRA_TEXT,
                            if (isCatalogAlbum || catalogHeader != null)
                                "$displayName\nhttps://music.youtube.com/playlist?list=$playlistId"
                            else
                                displayName
                        )
                    }
                    context.startActivity(Intent.createChooser(shareIntent, null))
                },
                onPinToggle = {
                    showOptionsSheet = false
                    coroutineScope.launch {
                        val result = PinsStore.togglePin(
                            context,
                            PinnedItem(
                                id = pinId,
                                type = PinnedItemType.PLAYLIST,
                                title = displayName,
                                subtitle = sectionLabel,
                                thumbnail = coverThumbnail ?: "",
                                pinnedAt = System.currentTimeMillis()
                            )
                        )
                        if (result == PinResult.LIMIT_REACHED) {
                            snackbarHostState.showSnackbar("Ya tenés 4 ítems pineados")
                        }
                    }
                },
                onDeletePlaylist = if (localPlaylist != null) {
                    {
                        showOptionsSheet = false
                        coroutineScope.launch {
                            PlaylistsStore.deletePlaylist(context, localPlaylist.id)
                            Toast.makeText(context, "Playlist eliminada", Toast.LENGTH_SHORT).show()
                            onBackClick()
                        }
                    }
                } else null,
                onDismiss = { showOptionsSheet = false }
            )
        }

        // Selector de formato para descargar toda la playlist (Solo Audio vs Video MP4)
        pendingDownloadTarget?.let { targetSongs ->
            AlertDialog(
                onDismissRequest = { pendingDownloadTarget = null },
                containerColor = Color(0xFF1A1A1A),
                shape = RoundedCornerShape(22.dp),
                title = {
                    Column {
                        Text(
                            text = "Descargar playlist (${targetSongs.size} temas)",
                            color = Color.White,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 18.sp
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = displayName,
                            color = Color(0xFFA7A7A7),
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color(0xFF242424))
                                .border(1.dp, Color(0xFF1ED760).copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                                .clickable {
                                    val listToDownload = targetSongs
                                    pendingDownloadTarget = null
                                    coroutineScope.launch {
                                        listToDownload.forEach { s -> downloadSong(context, s) }
                                        snackbarHostState.showSnackbar("Descargando ${listToDownload.size} canciones en segundo plano...")
                                    }
                                }
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFF1ED760).copy(alpha = 0.2f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Rounded.Headphones, contentDescription = null, tint = Color(0xFF1ED760))
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Solo Audio (${targetSongs.size} canciones)", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                Text("Escuchá toda la playlist sin conexión", color = Color(0xFFA7A7A7), fontSize = 11.sp)
                            }
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color(0xFF242424))
                                .border(1.dp, Color(0xFF3B82F6).copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                                .clickable {
                                    val listToDownload = targetSongs
                                    pendingDownloadTarget = null
                                    coroutineScope.launch {
                                        listToDownload.forEach { s -> downloadSong(context, s) }
                                        snackbarHostState.showSnackbar("Descargando ${listToDownload.size} videos en segundo plano...")
                                    }
                                }
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFF3B82F6).copy(alpha = 0.2f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Rounded.OndemandVideo, contentDescription = null, tint = Color(0xFF3B82F6))
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Video + Audio (${targetSongs.size} videos)", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                Text("Guarda los videoclips completos offline", color = Color(0xFFA7A7A7), fontSize = 11.sp)
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { pendingDownloadTarget = null }) {
                        Text("Cancelar", color = Color.Gray, fontWeight = FontWeight.Bold)
                    }
                }
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ProPlaylistOptionsBottomSheet(
    playlistName: String,
    songCount: Int,
    duplicateCount: Int,
    isPinned: Boolean,
    onDownloadEntirePlaylist: () -> Unit,
    onSaveLocalCopy: () -> Unit,
    onCleanDuplicates: () -> Unit,
    onShuffle: () -> Unit,
    onSearchInList: () -> Unit,
    onStartMix: () -> Unit,
    onPlayNext: () -> Unit,
    onAddToQueue: () -> Unit,
    onPinToggle: () -> Unit,
    onShare: () -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF181818),
        dragHandle = { BottomSheetDefaults.DragHandle(color = Color.Gray) }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(bottom = 24.dp)
        ) {
            Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
                Text(
                    text = "OPCIONES DE PLAYLIST PRO",
                    color = Color(0xFF1ED760),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Text(
                    text = playlistName,
                    color = Color.White,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "$songCount canciones",
                    color = Color.Gray,
                    fontSize = 12.sp
                )
            }

            HorizontalDivider(color = Color(0xFF2A2A2A), modifier = Modifier.padding(vertical = 8.dp))

            // 3 Acciones Pro destacadas
            ProSheetOptionRow(
                icon = Icons.Rounded.Download,
                title = "Descargar playlist entera",
                subtitle = "Bajar las $songCount canciones para escuchar offline",
                accentTint = Color(0xFF1ED760),
                onClick = onDownloadEntirePlaylist
            )
            ProSheetOptionRow(
                icon = Icons.Rounded.LibraryAdd,
                title = "Guardar una copia en tu biblioteca local",
                subtitle = "Crea una versión editable en tus playlists de Nuvox",
                accentTint = Color(0xFF3B82F6),
                onClick = onSaveLocalCopy
            )
            ProSheetOptionRow(
                icon = Icons.Rounded.CleaningServices,
                title = if (duplicateCount > 0) "Limpiar canciones duplicadas ($duplicateCount)" else "Limpiar canciones duplicadas",
                subtitle = if (duplicateCount > 0) "Se detectaron $duplicateCount copias repetidas en la lista" else "Verifica y elimina temas repetidos",
                accentTint = Color(0xFFF59E0B),
                onClick = onCleanDuplicates
            )

            HorizontalDivider(color = Color(0xFF2A2A2A), modifier = Modifier.padding(vertical = 8.dp))

            ProSheetOptionRow(
                icon = Icons.Rounded.Shuffle,
                title = "Reproducir en modo aleatorio",
                onClick = onShuffle
            )
            ProSheetOptionRow(
                icon = Icons.Rounded.Search,
                title = "Buscar dentro de la playlist",
                onClick = onSearchInList
            )
            ProSheetOptionRow(
                icon = Icons.Rounded.AutoAwesome,
                title = "Iniciar Mix IA basado en esta lista",
                onClick = onStartMix
            )
            ProSheetOptionRow(
                icon = Icons.AutoMirrored.Rounded.PlaylistAdd,
                title = "Reproducir siguiente",
                onClick = onPlayNext
            )
            ProSheetOptionRow(
                icon = Icons.AutoMirrored.Rounded.QueueMusic,
                title = "Agregar toda la lista a la cola",
                onClick = onAddToQueue
            )
            ProSheetOptionRow(
                icon = Icons.Rounded.PushPin,
                title = if (isPinned) "Desfijar de Tu Biblioteca" else "Fijar arriba en Tu Biblioteca",
                onClick = onPinToggle
            )
            ProSheetOptionRow(
                icon = Icons.Rounded.Share,
                title = "Compartir playlist",
                onClick = onShare
            )
        }
    }
}

@Composable
private fun ProSheetOptionRow(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    accentTint: Color = Color.White,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = title,
            tint = accentTint,
            modifier = Modifier.size(22.dp)
        )
        Spacer(modifier = Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = Color.White,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    color = Color(0xFFA7A7A7),
                    fontSize = 12.sp
                )
            }
        }
    }
}

@Composable
fun PlaylistSongRow(
    song: SearchResult,
    isFavorite: Boolean,
    onClick: () -> Unit,
    onToggleFavorite: () -> Unit,
    onRemoveFromPlaylist: (() -> Unit)? = null
) {
    val nowPlaying = isNowPlaying(song.videoId)
    val displayArtist = song.artist.takeIf { it.isNotBlank() && !isPlayCountOrNoise(it) } ?: "Artista"
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .nowPlayingBackground(nowPlaying)
            .clickable { onClick() }
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box {
            AsyncImage(
                model = song.thumbnail,
                contentDescription = "Portada",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(56.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color.DarkGray)
            )
            if (nowPlaying) NowPlayingCoverOverlay(4.dp)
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
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = displayArtist,
                color = Color.Gray,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        IconButton(onClick = onToggleFavorite) {
            Icon(
                imageVector = if (isFavorite) Icons.Rounded.Check else Icons.Rounded.Add,
                contentDescription = if (isFavorite) "En Favoritos" else "Agregar a Favoritos",
                tint = if (isFavorite) Color(0xFF1ED760) else Color.Gray
            )
        }
        if (onRemoveFromPlaylist != null) {
            IconButton(onClick = onRemoveFromPlaylist) {
                Icon(Icons.Rounded.Close, contentDescription = "Quitar de la playlist", tint = Color.Gray, modifier = Modifier.size(20.dp))
            }
        }
    }
}