package com.marco.nuvox.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.*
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
import com.marco.nuvox.data.ArtistAlbum
import com.marco.nuvox.data.ArtistDetails
import com.marco.nuvox.data.ArtistsStore
import com.marco.nuvox.data.FavoritesStore
import com.marco.nuvox.data.FollowedArtist
import com.marco.nuvox.data.SearchResult
import com.marco.nuvox.data.YTMusicApi
import com.marco.nuvox.data.toFavoriteSong
import com.marco.nuvox.data.toSearchResult
import kotlinx.coroutines.launch

/**
 * Cache en memoria de ArtistDetails, a nivel de proceso (no de composable).
 *
 * Por qué existe: `ArtistScreen` guardaba su estado en `remember {}`, que se
 * pierde cada vez que Compose destruye la instancia del composable (por
 * ejemplo, al volver atrás y reentrar a la misma pantalla). El resultado era
 * que reingresar al perfil del mismo artista, aunque fuera 20 segundos
 * después, disparaba de nuevo `getArtistDetails` + el fallback de
 * `searchSongs` desde cero: avatar en blanco, spinner en "Populares", como
 * si nunca lo hubieras visitado.
 *
 * Este objeto vive mientras el proceso esté vivo, así que sobrevive a que la
 * pantalla se destruya y se recree. TTL de 30 minutos para no servir datos
 * demasiado viejos si el artista actualiza algo (nueva canción, etc.).
 */
private object ArtistDetailsCache {
    private const val TTL_MS = 30 * 60 * 1000L
    private data class Entry(val details: ArtistDetails, val savedAt: Long)

    private val cache = mutableMapOf<String, Entry>()

    fun get(artistName: String): ArtistDetails? {
        val entry = cache[artistName.lowercase()] ?: return null
        if (System.currentTimeMillis() - entry.savedAt > TTL_MS) {
            cache.remove(artistName.lowercase())
            return null
        }
        return entry.details
    }

    fun put(artistName: String, details: ArtistDetails) {
        cache[artistName.lowercase()] = Entry(details, System.currentTimeMillis())
    }
}

@Composable
fun ArtistScreen(
    artistName: String,
    onBackClick: () -> Unit,
    onSongClick: (List<SearchResult>, Int) -> Unit,
    // (álbum/single tocado, nombre del artista actual — para usarlo como fallback
    // de artista en las canciones del álbum si YT Music no lo trae por fila)
    onReleaseClick: (ArtistAlbum, String) -> Unit = { _, _ -> },
    // SpotMusic: "Ver todos" (enlace a la discografía, título de la sección, nombre del artista)
    onSeeAllReleases: (com.marco.nuvox.data.ArtistReleasesLink, String, String) -> Unit = { _, _, _ -> }
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    var artistDetails by remember { mutableStateOf<ArtistDetails?>(null) }
    var isLoading by remember { mutableStateOf(true) }
    var bioExpanded by remember { mutableStateOf(false) }

    val followedArtists by ArtistsStore.getFollowedArtists(context).collectAsState(initial = emptyList())
    val isFollowing = remember(followedArtists, artistName) {
        followedArtists.any { it.name.equals(artistName, ignoreCase = true) }
    }

    val favorites by FavoritesStore.getFavorites(context).collectAsState(initial = emptyList())
    val favoriteIds = remember(favorites) { favorites.map { it.videoId }.toSet() }
    val favoritesOfArtist = remember(favorites, artistName) {
        favorites.filter { it.artist.equals(artistName, ignoreCase = true) }
    }

    var songForPlaylistDialog by remember { mutableStateOf<SearchResult?>(null) }

    LaunchedEffect(artistName) {
        // Primero preguntamos al cache en memoria. Si ya lo tenemos y no venció,
        // mostramos de inmediato y ni tocamos la red — esto es lo que arregla
        // el reingreso rápido al mismo artista.
        val cached = ArtistDetailsCache.get(artistName)
        if (cached != null) {
            artistDetails = cached
            isLoading = false
            return@LaunchedEffect
        }

        isLoading = true
        var resolved = try {
            YTMusicApi.getArtistDetails(artistName)
        } catch (e: Exception) {
            null
        }
        // Si la API interna de artista no encontró nada (puede pasar, es un
        // endpoint no oficial), caemos a la búsqueda genérica que ya andaba
        // antes, para no dejar la pantalla vacía.
        if (resolved == null || resolved.topSongs.isNullOrEmpty()) {
            val fallbackSongs = try {
                YTMusicApi.searchSongs(artistName)
            } catch (e: Exception) {
                emptyList()
            }
            resolved = if (resolved == null) {
                ArtistDetails(
                    name = artistName,
                    thumbnail = fallbackSongs.firstOrNull()?.thumbnail ?: "",
                    bio = null,
                    listenersText = null,
                    subscriberCount = null,
                    topSongs = fallbackSongs,
                    albums = emptyList(),
                    singles = emptyList()
                )
            } else if (resolved.topSongs.isEmpty()) {
                resolved.copy(topSongs = fallbackSongs)
            } else {
                resolved
            }
        }

        artistDetails = resolved
        isLoading = false
        // Solo cacheamos resultados que realmente trajeron algo — no queremos
        // guardar un ArtistDetails vacío y que la próxima vez que entres se
        // quede mostrando "No encontramos canciones" por 30 minutos si fue
        // solo un hipo de red.
        if (resolved.topSongs.isNotEmpty()) {
            ArtistDetailsCache.put(artistName, resolved)
        }
    }

    val details = artistDetails
    val popularSongs = details?.topSongs ?: emptyList()
    val avatarThumbnail = details?.thumbnail?.takeIf { it.isNotBlank() }
        ?: favoritesOfArtist.firstOrNull()?.thumbnail

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF121212))
            .statusBarsPadding()
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBackClick) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Volver", tint = Color.White)
            }
        }

        LazyColumn(contentPadding = PaddingValues(bottom = 120.dp)) {
            // --- PERFIL DEL ARTISTA ---
            item {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier.size(140.dp).clip(CircleShape).background(Color(0xFF2A2A2A))
                    ) {
                        if (avatarThumbnail != null) {
                            AsyncImage(
                                model = avatarThumbnail,
                                contentDescription = artistName,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = details?.name ?: artistName,
                        color = Color.White,
                        fontSize = 26.sp,
                        fontWeight = FontWeight.ExtraBold,
                        textAlign = TextAlign.Center
                    )

                    // --- OYENTES / SEGUIDORES, ESTILO SPOTIFY ---
                    val statsLine = listOfNotNull(details?.listenersText, details?.subscriberCount)
                        .joinToString("  •  ")
                    if (statsLine.isNotBlank()) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = statsLine,
                            color = Color.Gray,
                            fontSize = 13.sp,
                            textAlign = TextAlign.Center
                        )
                    }

                    Spacer(modifier = Modifier.height(16.dp))
                    Button(
                        onClick = {
                            coroutineScope.launch {
                                ArtistsStore.toggleFollow(
                                    context,
                                    FollowedArtist(
                                        name = artistName,
                                        thumbnail = avatarThumbnail ?: "",
                                        followedAt = System.currentTimeMillis()
                                    )
                                )
                            }
                        },
                        shape = RoundedCornerShape(50),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isFollowing) Color(0xFF1ED760) else Color.Transparent,
                            contentColor = if (isFollowing) Color.Black else Color.White
                        ),
                        border = if (isFollowing) null else BorderStroke(1.dp, Color.Gray)
                    ) {
                        if (isFollowing) {
                            Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                        }
                        Text(if (isFollowing) "Siguiendo" else "Seguir", fontWeight = FontWeight.Bold)
                    }
                }
                Spacer(modifier = Modifier.height(28.dp))
            }

            // --- BIO ---
            val bio = details?.bio
            if (!bio.isNullOrBlank()) {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .clickable { bioExpanded = !bioExpanded }
                    ) {
                        Text(
                            text = "Sobre el artista",
                            color = Color.White,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(bottom = 6.dp)
                        )
                        Text(
                            text = bio,
                            color = Color(0xFFB3B3B3),
                            fontSize = 13.sp,
                            maxLines = if (bioExpanded) Int.MAX_VALUE else 3,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (bioExpanded) "Ver menos" else "Ver más",
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(top = 6.dp)
                        )
                    }
                }
                item { Spacer(modifier = Modifier.height(24.dp)) }
            }

            // --- TUS FAVORITOS DE ESTE ARTISTA (si tienes) ---
            if (favoritesOfArtist.isNotEmpty()) {
                item {
                    Text(
                        text = "Tus favoritos de este artista",
                        color = Color.White,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                }
                itemsIndexed(favoritesOfArtist, key = { _, s -> "fav_${s.videoId}" }) { index, favSong ->
                    ArtistSongRow(
                        song = favSong.toSearchResult(),
                        index = index + 1,
                        isFavorite = true,
                        onClick = {
                            val list = favoritesOfArtist.map { it.toSearchResult() }
                            onSongClick(list, index)
                        },
                        onToggleFavorite = {
                            coroutineScope.launch { FavoritesStore.toggleFavorite(context, favSong) }
                        },
                        onAddToPlaylist = { songForPlaylistDialog = favSong.toSearchResult() }
                    )
                }
                item { Spacer(modifier = Modifier.height(24.dp)) }
            }

            // --- POPULARES ---
            item {
                Text(
                    text = "Populares",
                    color = Color.White,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                )
            }

            if (isLoading) {
                item {
                    Box(modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = Color(0xFF1ED760))
                    }
                }
            } else if (popularSongs.isEmpty()) {
                item {
                    Box(modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp).padding(horizontal = 32.dp), contentAlignment = Alignment.Center) {
                        Text("No encontramos canciones de $artistName.", color = Color.Gray, fontSize = 14.sp, textAlign = TextAlign.Center)
                    }
                }
            } else {
                itemsIndexed(popularSongs.take(10), key = { _, s -> "pop_${s.videoId}" }) { index, song ->
                    ArtistSongRow(
                        song = song,
                        index = index + 1,
                        isFavorite = favoriteIds.contains(song.videoId),
                        onClick = { onSongClick(popularSongs, index) },
                        onToggleFavorite = {
                            coroutineScope.launch { FavoritesStore.toggleFavorite(context, song.toFavoriteSong()) }
                        },
                        onAddToPlaylist = { songForPlaylistDialog = song }
                    )
                }
            }

            // --- ÁLBUMES ---
            val albums = details?.albums.orEmpty()
            if (albums.isNotEmpty()) {
                item { Spacer(modifier = Modifier.height(24.dp)) }
                item {
                    SectionHeaderWithSeeAll(
                        title = "Álbumes",
                        onSeeAll = details?.albumsMore?.let { link -> { onSeeAllReleases(link, "Álbumes", artistName) } }
                    )
                }
                item {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(albums, key = { it.browseId }) { album ->
                            ArtistReleaseCard(
                                title = album.title,
                                subtitle = album.subtitle,
                                thumbnail = album.thumbnail,
                                onClick = { onReleaseClick(album, artistName) }
                            )
                        }
                    }
                }
            }

            // --- SINGLES ---
            val singles = details?.singles.orEmpty()
            if (singles.isNotEmpty()) {
                item { Spacer(modifier = Modifier.height(24.dp)) }
                item {
                    SectionHeaderWithSeeAll(
                        title = "Singles y EPs",
                        onSeeAll = details?.singlesMore?.let { link -> { onSeeAllReleases(link, "Singles y EPs", artistName) } }
                    )
                }
                item {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(singles, key = { it.browseId }) { single ->
                            ArtistReleaseCard(
                                title = single.title,
                                subtitle = single.subtitle,
                                thumbnail = single.thumbnail,
                                onClick = { onReleaseClick(single, artistName) }
                            )
                        }
                    }
                }
            }
        }
    }

    songForPlaylistDialog?.let { song ->
        AddToPlaylistDialog(songs = listOf(song), onDismiss = { songForPlaylistDialog = null })
    }
}

@Composable
fun ArtistSongRow(
    song: SearchResult,
    index: Int,
    isFavorite: Boolean,
    onClick: () -> Unit,
    onToggleFavorite: () -> Unit,
    onAddToPlaylist: () -> Unit
) {
    val nowPlaying = isNowPlaying(song.videoId)
    Row(
        modifier = Modifier.fillMaxWidth().nowPlayingBackground(nowPlaying).clickable { onClick() }.padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = index.toString(),
            color = if (nowPlaying) NowPlayingGreen else Color.Gray,
            fontSize = 14.sp,
            modifier = Modifier.width(24.dp)
        )
        Box {
            AsyncImage(
                model = song.thumbnail,
                contentDescription = "Portada",
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(48.dp).clip(RoundedCornerShape(4.dp)).background(Color.DarkGray)
            )
            if (nowPlaying) NowPlayingCoverOverlay(4.dp)
        }
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = song.title,
            color = if (nowPlaying) NowPlayingGreen else Color.White,
            fontSize = 15.sp,
            fontWeight = if (nowPlaying) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        IconButton(onClick = onToggleFavorite) {
            Icon(
                imageVector = if (isFavorite) Icons.Rounded.Check else Icons.Rounded.Add,
                contentDescription = if (isFavorite) "En Favoritos" else "Agregar a Favoritos",
                tint = if (isFavorite) Color(0xFF1ED760) else Color.Gray
            )
        }
        IconButton(onClick = onAddToPlaylist) {
            Icon(Icons.Rounded.MoreVert, contentDescription = "Más", tint = Color.Gray, modifier = Modifier.size(20.dp))
        }
    }
}

/** Título de sección con "Ver todos" a la derecha (solo si YouTube Music da la discografía completa). */
@Composable
private fun SectionHeaderWithSeeAll(title: String, onSeeAll: (() -> Unit)?) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            color = Color.White,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.weight(1f)
        )
        if (onSeeAll != null) {
            androidx.compose.material3.TextButton(onClick = onSeeAll) {
                Text("Ver todos", color = Color(0xFFB3B3B3), fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

/** Tarjeta chica para álbumes/singles en los carruseles horizontales. */
@Composable
fun ArtistReleaseCard(title: String, subtitle: String, thumbnail: String, onClick: () -> Unit) {
    Column(modifier = Modifier.width(140.dp).clickable { onClick() }) {
        AsyncImage(
            model = thumbnail,
            contentDescription = title,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(8.dp))
                .background(Color.DarkGray)
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = title,
            color = Color.White,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (subtitle.isNotBlank()) {
            Text(
                text = subtitle,
                color = Color.Gray,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}