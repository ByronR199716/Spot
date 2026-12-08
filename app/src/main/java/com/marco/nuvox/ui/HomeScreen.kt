package com.marco.nuvox.ui

import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.session.MediaController
import coil.compose.AsyncImage
import com.marco.nuvox.data.AppSettings
import com.marco.nuvox.data.DownloadStatus
import com.marco.nuvox.data.DownloadsStore
import com.marco.nuvox.data.EpisodeProgressStore
import com.marco.nuvox.data.FavoritesStore
import com.marco.nuvox.data.FollowedArtist
import com.marco.nuvox.data.FollowedPodcast
import com.marco.nuvox.data.HomeItem
import com.marco.nuvox.data.HomeItemType
import com.marco.nuvox.data.HomeSection
import com.marco.nuvox.data.HomeSectionLayout
import com.marco.nuvox.data.MAX_PINNED_ITEMS
import com.marco.nuvox.data.PinResult
import com.marco.nuvox.data.PinnedItem
import com.marco.nuvox.data.PinnedItemType
import com.marco.nuvox.data.PinsStore
import com.marco.nuvox.data.Playlist
import com.marco.nuvox.data.PlaylistsStore
import com.marco.nuvox.data.PodcastDiscovery
import com.marco.nuvox.data.PodcastEpisode
import com.marco.nuvox.data.PodcastResult
import com.marco.nuvox.data.PodcastsStore
import com.marco.nuvox.data.RecentSong
import com.marco.nuvox.data.RecentsStore
import com.marco.nuvox.data.SearchResult
import com.marco.nuvox.data.YTMusicApi
import com.marco.nuvox.data.deleteDownload
import com.marco.nuvox.data.downloadSong
import com.marco.nuvox.data.toFavoriteSong
import com.marco.nuvox.data.toSearchResult
import com.marco.nuvox.player.PlaybackQueue
import com.marco.nuvox.player.SimilarSongsEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap

private sealed class HomeMenuTarget {
    data class SongActions(val song: SearchResult) : HomeMenuTarget()
    data class Song(val song: SearchResult) : HomeMenuTarget()
    data class CatalogPlaylist(val item: HomeItem) : HomeMenuTarget()
    data class CatalogArtist(val item: HomeItem) : HomeMenuTarget()
}

private enum class HomeSectionRenderKind {
    SHORTCUTS_GRID,
    SONG_LIST,
    SONG_CAROUSEL,
    CATALOG_CAROUSEL,
    MOOD_CAROUSEL,
    COMMUNITY_COMPOSITE
}

private fun renderKindFor(section: HomeSection): HomeSectionRenderKind = when {
    section.items.any { it.id.startsWith("mood:") || it.id.startsWith("mood_browse:") } ->
        HomeSectionRenderKind.MOOD_CAROUSEL
    section.title.contains("Estados de ánimo", ignoreCase = true) ||
            section.title.contains("ánimo", ignoreCase = true) ||
            section.title.contains("animo", ignoreCase = true) ||
            section.title.contains("género", ignoreCase = true) ||
            section.title.contains("genero", ignoreCase = true) ||
            section.title.contains("mood", ignoreCase = true) ||
            section.title.equals("Clásica", ignoreCase = true) -> HomeSectionRenderKind.MOOD_CAROUSEL
    section.layout == HomeSectionLayout.GRID -> HomeSectionRenderKind.SHORTCUTS_GRID
    section.title.equals("De la comunidad", ignoreCase = true) -> HomeSectionRenderKind.COMMUNITY_COMPOSITE
    section.layout == HomeSectionLayout.LIST -> HomeSectionRenderKind.SONG_LIST
    section.items.isNotEmpty() && section.items.all { it.type == HomeItemType.SONG } ->
        HomeSectionRenderKind.SONG_CAROUSEL
    else -> HomeSectionRenderKind.CATALOG_CAROUSEL
}

private fun HomeItem.toSearchResult(): SearchResult = SearchResult(
    videoId = id,
    title = title,
    artist = subtitle,
    duration = 0,
    thumbnail = thumbnail,
    views = "",
    durationText = "",
    publishedTime = ""
)

private sealed interface HomeUiState {
    data object Loading : HomeUiState
    data class Success(val sections: List<HomeSection>) : HomeUiState
    data class Error(val isOffline: Boolean) : HomeUiState
}

private const val HOME_LOAD_TIMEOUT_MS = 20_000L

private val YT_THUMB_SIZE_REGEX = Regex("w(\\d+)-h(\\d+)")

/**
 * Las miniaturas de YouTube Music llegan pedidas a 800x800. Para una tarjeta de [sizeDp] dp alcanza con
 * ~3 px por dp: se pide ese tamaño (más liviano y rápido de bajar). Si la URL no trae tamaño, queda igual.
 */
internal fun ytThumb(url: String?, sizeDp: Int): String? {
    if (url.isNullOrBlank()) return url
    val match = YT_THUMB_SIZE_REGEX.find(url) ?: return url
    val current = match.groupValues[1].toIntOrNull() ?: return url
    val target = sizeDp * 3
    if (current <= target) return url
    return url.replaceRange(match.range, "w$target-h$target")
}

private suspend fun loadHomeState(context: Context): HomeUiState {
    if (!NetworkMonitor.hasInternet(context)) return HomeUiState.Error(isOffline = true)

    var finished = false
    var feed: List<HomeSection>? = null
    try {
        withTimeoutOrNull(HOME_LOAD_TIMEOUT_MS) {
            feed = withContext(Dispatchers.IO) { YTMusicApi.getHomeFeed() }
            finished = true
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        return HomeUiState.Error(
            isOffline = NetworkMonitor.isNetworkError(e) || !NetworkMonitor.hasInternet(context)
        )
    }

    val sections = feed
    if (!finished) return HomeUiState.Error(isOffline = true)
    if (sections.isNullOrEmpty()) {
        val offline = !NetworkMonitor.hasInternet(context)
        return if (sections == null || offline) HomeUiState.Error(isOffline = offline)
        else HomeUiState.Success(emptyList())
    }
    return HomeUiState.Success(sections)
}

private suspend fun fetchCatalogPlaylistSongs(item: HomeItem): List<SearchResult>? =
    try {
        YTMusicApi.getAlbumOrPlaylistDetails(item.id, item.subtitle).tracks
    } catch (e: Exception) {
        null
    }

private enum class HomeFilter(val label: String) {
    ALL("Todas"),
    MUSIC("Música"),
    PODCASTS("Podcasts"),
    AUDIOBOOKS("Audiolibros")
}

private enum class MusicSub(val label: String, val pageTitle: String, val query: String) {
    FOLLOWING("Siguiendo", "Últimos lanzamientos", "nuevos lanzamientos musica argentina"),
    FOR_YOU("Para ti", "Selecciones para ti", "mix para ti musica"),
    MIXES("Mixes", "Tus mixes", "mixes de musica"),
    ENERGY("Energía", "Energía", "musica con energia"),
    RELAX("Relax", "Relax", "musica relax acustica"),
    WORKOUT("Para entrenar", "Para entrenar", "musica para entrenar gym")
}

private enum class PodcastSub(val label: String) {
    FOLLOWED("Siguiendo"),
    IN_PROGRESS("Por terminar"),
    SAVED("Guardados")
}

private val PODCAST_TOPICS = listOf(
    "Argentina" to "podcast argentino",
    "Noticias" to "noticias argentina podcast",
    "Fútbol" to "fútbol argentino podcast",
    "Historia" to "historia argentina podcast",
    "Humor" to "humor argentino podcast",
    "Educación" to "educación docentes argentina podcast",
    "Tecnología" to "tecnología argentina podcast",
    "Ciencia" to "ciencia divulgación argentina podcast",
    "Negocios" to "negocios emprendedores argentina podcast",
    "Salud y bienestar" to "salud bienestar argentina podcast",
    "Cultura" to "cultura argentina podcast",
    "Música" to "música argentina podcast",
    "Crímenes reales" to "crímenes reales argentina podcast"
)

private val DISCOVER_THEMES = listOf(
    "Destacados en Argentina" to "podcast argentino",
    "Noticias y actualidad" to "noticias argentina podcast",
    "Historia y cultura" to "historia argentina podcast",
    "Humor y entretenimiento" to "humor argentino podcast",
    "Entrevistas y charlas" to "entrevistas argentina podcast",
    "Crimen real" to "crímenes reales argentina podcast"
)

private const val MAX_PODCASTS_FOR_LATEST = 8
private const val LATEST_EPISODE_TTL_MS = 10 * 60 * 1000L

private data class PodcastCardData(
    val browseId: String,
    val title: String,
    val subtitle: String,
    val thumbnail: String
)

private fun FollowedPodcast.toCard() = PodcastCardData(browseId, title, subtitle, thumbnail)
private fun PodcastResult.toCard() = PodcastCardData(browseId, title, subtitle, thumbnail)

private data class PodcastGroup(val title: String, val podcasts: List<PodcastResult>)

private data class LatestEpisode(
    val podcastBrowseId: String,
    val podcastName: String,
    val episode: PodcastEpisode
)

private fun LatestEpisode.toSearchResult(): SearchResult = SearchResult(
    videoId = episode.videoId,
    title = episode.title,
    artist = podcastName,
    duration = 0,
    thumbnail = episode.thumbnail,
    views = "",
    durationText = episode.durationText ?: "",
    publishedTime = episode.publishedText ?: ""
)

private object PodcastDiscoverCache {
    @Volatile
    var groups: List<PodcastGroup>? = null
    @Volatile
    var countryCode: String = ""
}

private object LatestEpisodesCache {
    val map = ConcurrentHashMap<String, Pair<Long, PodcastEpisode>>()
}

private suspend fun safeSearchPodcasts(query: String): List<PodcastResult> =
    try {
        PodcastDiscovery.searchPodcasts(query)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        emptyList()
    }

private suspend fun loadDiscoverGroups(): List<PodcastGroup> = coroutineScope {
    val results = DISCOVER_THEMES
        .map { (title, query) -> async { Triple(title, query, safeSearchPodcasts(query)) } }
        .awaitAll()

    val seen = mutableSetOf<String>()
    results.mapNotNull { (title, _, podcasts) ->
        val fresh = podcasts.filter { seen.add(it.browseId) }
        if (fresh.isEmpty()) null else PodcastGroup(title, fresh)
    }
}

private suspend fun loadPodcastGroups(): List<PodcastGroup> {
    val localized = loadDiscoverGroups()
    if (localized.isNotEmpty()) return localized

    return try {
        PodcastDiscovery.getPodcastIdeas().map { PodcastGroup(it.title, it.podcasts) }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        emptyList()
    }
}

private suspend fun loadLatestEpisodes(podcasts: List<FollowedPodcast>): List<LatestEpisode> =
    coroutineScope {
        val now = System.currentTimeMillis()
        podcasts.map { podcast ->
            async {
                val cached = LatestEpisodesCache.map[podcast.browseId]
                val episode: PodcastEpisode? =
                    if (cached != null && now - cached.first < LATEST_EPISODE_TTL_MS) {
                        cached.second
                    } else {
                        val fetched = try {
                            YTMusicApi.getPodcastChannelDetails(podcast.browseId)
                                ?.episodes?.firstOrNull()
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            null
                        }
                        if (fetched != null) {
                            LatestEpisodesCache.map[podcast.browseId] = now to fetched
                        }
                        fetched
                    }
                episode?.let { LatestEpisode(podcast.browseId, podcast.title, it) }
            }
        }.awaitAll()
            .filterNotNull()
            .sortedBy { approximateAgeMinutes(it.episode.publishedText) }
    }

private fun approximateAgeMinutes(text: String?): Long {
    if (text == null) return Long.MAX_VALUE
    val lower = text.lowercase()
    if (!lower.contains("hace")) return Long.MAX_VALUE
    val match = Regex("""(\d+)\s*([a-zñ]+)""").find(lower) ?: return Long.MAX_VALUE
    val value = match.groupValues[1].toLongOrNull() ?: return Long.MAX_VALUE
    val unit = match.groupValues[2]
    val factor = when {
        unit.startsWith("min") -> 1L
        unit.startsWith("sem") -> 10_080L
        unit.startsWith("s") -> 0L
        unit.startsWith("h") -> 60L
        unit.startsWith("d") -> 1_440L
        unit.startsWith("mes") -> 43_200L
        unit.startsWith("a") -> 525_600L
        else -> return Long.MAX_VALUE
    }
    return value * factor
}

private const val RECENT_SHELF_MAX = 10

private data class HomeRecentEpisode(
    val videoId: String,
    val title: String,
    val channel: String,
    val thumbnail: String,
    val fraction: Float,
    val remainingMs: Long,
    val durationMs: Long,
    val isFinished: Boolean,
    val updatedAtMs: Long
)

private fun HomeRecentEpisode.toSearchResult(): SearchResult {
    val durationSec = (durationMs / 1000L).toInt().coerceAtLeast(0)
    return SearchResult(
        videoId = videoId,
        title = title,
        artist = channel,
        duration = durationSec,
        thumbnail = thumbnail,
        views = "",
        durationText = if (durationSec > 0) formatHomeDuration(durationSec) else "",
        publishedTime = ""
    )
}

private fun formatHomeDuration(totalSeconds: Int): String {
    val h = totalSeconds / 3600
    val m = (totalSeconds % 3600) / 60
    val s = totalSeconds % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

private fun formatHomeRemaining(ms: Long): String {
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

@Composable
private fun RecentShelfHeader(onSeeAll: (() -> Unit)?) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .padding(bottom = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = "Episodios recientes",
            color = Color.White,
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold
        )
        if (onSeeAll != null) {
            Text(
                text = "Mostrar todo",
                color = Color(0xFFB3B3B3),
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clickable { onSeeAll() }
            )
        }
    }
}

@Composable
private fun RecentEpisodeCard(episode: HomeRecentEpisode, onClick: () -> Unit) {
    val cornerShape = RoundedCornerShape(AppSettings.artworkCornerRadiusDp.dp)
    val accentColor = Color(AppSettings.accentColorHex)
    Column(
        modifier = Modifier
            .width(140.dp)
            .clickable { onClick() }
    ) {
        AsyncImage(
            model = ytThumb(episode.thumbnail, 140),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(140.dp)
                .clip(cornerShape)
                .background(Color(0xFF2A2A2A))
        )
        if (!episode.isFinished && episode.fraction > 0f) {
            Spacer(modifier = Modifier.height(8.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(Color(0xFF3A3A3A))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(episode.fraction.coerceIn(0f, 1f))
                        .fillMaxHeight()
                        .background(accentColor)
                )
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = episode.title,
            color = Color.White,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = if (episode.isFinished) "Reproducido"
            else "Quedan ${formatHomeRemaining(episode.remainingMs)}",
            color = Color(0xFFB3B3B3),
            fontSize = 13.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun RecentMusicCard(song: RecentSong, onClick: () -> Unit) {
    val cornerShape = RoundedCornerShape(AppSettings.artworkCornerRadiusDp.dp)
    Column(
        modifier = Modifier
            .width(130.dp)
            .clickable { onClick() }
    ) {
        AsyncImage(
            model = ytThumb(song.thumbnail, 130),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(130.dp)
                .clip(cornerShape)
                .background(Color(0xFF2A2A2A))
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = song.title,
            color = Color.White,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = song.artist.ifBlank { "Canción" },
            color = Color(0xFFA7A7A7),
            fontSize = 11.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun HomeScreen(
    controller: MediaController?,
    onSongClick: (List<SearchResult>, Int) -> Unit,
    onQueueClick: () -> Unit,
    onPlaylistClick: (String) -> Unit,
    onArtistClick: (String) -> Unit = {},
    onCatalogAlbumClick: (HomeItem) -> Unit = {},
    onCatalogPlaylistClick: (HomeItem) -> Unit = {},
    onDownloadRequest: (SearchResult) -> Unit = {},
    onAddToPlaylistRequest: (SearchResult) -> Unit = {},
    onAddSongsToPlaylistRequest: (List<SearchResult>) -> Unit = {},
    onFollowArtist: (String) -> Unit = {},
    onUnfollowArtist: (String) -> Unit = {},
    onRequestSearch: (String) -> Unit = {},
    onNavigateSettings: () -> Unit = {},
    onPodcastClick: (String) -> Unit = {},
    onRecentEpisodesClick: (() -> Unit)? = null,
    onMoodCategoryClick: (String, String) -> Unit = { _, _ -> },
    onExplorePodcastsClick: () -> Unit = {},
    onPodcastCategoryClick: (String, String) -> Unit = { _, _ -> },
    onNavigateLibrary: () -> Unit = {}
) {
    val context = LocalContext.current
    AppSettings.init(context)
    val coroutineScope = rememberCoroutineScope()
    val isOnline by NetworkMonitor.rememberIsOnline()
    val snackbarHostState = remember { SnackbarHostState() }

    val baseBgColor = if (AppSettings.pureBlackAmoled) Color.Black else Color(0xFF121212)
    val accentColor = Color(AppSettings.accentColorHex)
    val maxRecents = AppSettings.maxRecentSongsShown

    val favorites by FavoritesStore.getFavorites(context).collectAsState(initial = emptyList())
    val favoriteIds = remember(favorites) { favorites.map { it.videoId }.toSet() }
    val pins by PinsStore.getPins(context).collectAsState(initial = emptyList())
    val downloads by DownloadsStore.getDownloads(context).collectAsState(initial = emptyList())
    val downloadedIds = remember(downloads) { downloads.map { it.videoId }.toSet() }
    val downloadingIds by DownloadStatus.downloading.collectAsState()

    val hiddenHomeIds = remember { mutableStateListOf<String>() }

    val recentMusicSongs by RecentsStore.getRecents(context).collectAsState(initial = emptyList())
    val recentMusicList = remember(recentMusicSongs, hiddenHomeIds.size, maxRecents) {
        recentMusicSongs.filter { it.videoId !in hiddenHomeIds }.take(maxRecents)
    }

    val removeUnwantedHomeSong: (SearchResult) -> Unit = { song ->
        if (!hiddenHomeIds.contains(song.videoId)) {
            hiddenHomeIds.add(song.videoId)
        }
        PlaybackQueue.queueFlow.value.indexOfFirst { it.videoId == song.videoId }.let { idx ->
            if (idx >= 0 && idx != PlaybackQueue.currentIndexFlow.value) {
                PlaybackQueue.removeAt(idx)
            }
        }
        Toast.makeText(context, "Quitada: \"${song.title}\"", Toast.LENGTH_SHORT).show()
    }

    val queueState by PlaybackQueue.queueFlow.collectAsState()
    val currentIndexState by PlaybackQueue.currentIndexFlow.collectAsState()
    LaunchedEffect(queueState, currentIndexState, controller?.isPlaying) {
        val currentSong = queueState.getOrNull(currentIndexState)
        if (currentSong != null) {
            NuvoxWidgetProvider.pushUpdate(
                context = context,
                title = currentSong.title,
                artist = currentSong.artist,
                thumbnail = currentSong.thumbnail,
                isPlaying = controller?.isPlaying == true
            )
        }
    }

    var menuTarget by remember { mutableStateOf<HomeMenuTarget?>(null) }

    val homeKey = "${AppSettings.catalogCountry}|${AppSettings.activeAccountId}"
    var homeState by remember {
        mutableStateOf<HomeUiState>(HomeStateCache.get(homeKey) ?: HomeUiState.Loading)
    }
    var homeReloadTick by remember { mutableIntStateOf(0) }
    val homeSections = (homeState as? HomeUiState.Success)?.sections.orEmpty()

    var filterIndex by rememberSaveable { mutableIntStateOf(0) }
    val selectedFilter = HomeFilter.values().getOrElse(filterIndex) { HomeFilter.ALL }

    var musicSubIndex by rememberSaveable { mutableIntStateOf(-1) }
    val musicSub = MusicSub.values().getOrNull(musicSubIndex)

    var podcastSubIndex by rememberSaveable { mutableIntStateOf(-1) }
    val podcastSub = PodcastSub.values().getOrNull(podcastSubIndex)

    var musicSubSongs by remember { mutableStateOf<List<SearchResult>>(emptyList()) }
    var isLoadingMusicSub by remember { mutableStateOf(false) }

    var audiobookResults by remember { mutableStateOf<List<PodcastResult>>(emptyList()) }
    var isLoadingAudiobooks by remember { mutableStateOf(false) }

    val progressFlow = remember { EpisodeProgressStore.progressFlow(context) }
    val progressMap by progressFlow.collectAsState()
    val recentEpisodes = remember(progressMap, hiddenHomeIds.size) {
        progressMap.entries.mapNotNull { (id, p) ->
            if (id in hiddenHomeIds) return@mapNotNull null
            val title = p.title ?: return@mapNotNull null
            HomeRecentEpisode(
                videoId = id,
                title = title,
                channel = p.channel.orEmpty(),
                thumbnail = p.thumbnailUrl.orEmpty(),
                fraction = p.fraction,
                remainingMs = p.remainingMs,
                durationMs = p.durationMs,
                isFinished = p.isFinished,
                updatedAtMs = p.updatedAtMs
            )
        }.sortedByDescending { it.updatedAtMs }
    }

    val followedPodcasts by PodcastsStore.getFollowedPodcasts(context)
        .collectAsState(initial = emptyList())
    var discoverGroups by remember { mutableStateOf(PodcastDiscoverCache.groups) }
    var isLoadingDiscover by remember { mutableStateOf(false) }
    var latestEpisodes by remember { mutableStateOf<List<LatestEpisode>>(emptyList()) }
    var isLoadingEpisodes by remember { mutableStateOf(false) }

    var podcastQuery by rememberSaveable { mutableStateOf("") }
    var podcastResults by remember { mutableStateOf<List<PodcastResult>>(emptyList()) }
    var isSearchingPodcasts by remember { mutableStateOf(false) }

    LaunchedEffect(AppSettings.catalogCountry, AppSettings.activeAccountId, homeReloadTick) {
        val cached = HomeStateCache.get(homeKey)
        if (homeReloadTick == 0 && cached != null) {
            homeState = cached
            return@LaunchedEffect
        }
        homeState = HomeUiState.Loading
        val loaded = loadHomeState(context)
        homeState = loaded
        if (loaded is HomeUiState.Success) HomeStateCache.put(homeKey, loaded)
    }

    LaunchedEffect(isOnline) {
        val current = homeState
        if (!isOnline && current is HomeUiState.Loading) homeReloadTick++
        if (isOnline && current is HomeUiState.Error && current.isOffline) homeReloadTick++
    }

    // Carga de canciones dedicadas cuando se abre una subpastilla de Música
    LaunchedEffect(selectedFilter, musicSub, isOnline) {
        if (selectedFilter == HomeFilter.MUSIC && musicSub != null && isOnline) {
            isLoadingMusicSub = true
            try {
                val queryToSearch = if (musicSub == MusicSub.FOLLOWING) {
                    val topArtist = recentMusicSongs.firstOrNull()?.artist?.takeIf { it.isNotBlank() }
                        ?: favorites.firstOrNull()?.artist?.takeIf { it.isNotBlank() }
                    if (topArtist != null) "$topArtist últimos lanzamientos" else musicSub.query
                } else {
                    musicSub.query
                }
                val fetched = withContext(Dispatchers.IO) {
                    runCatching { YTMusicApi.searchSongs(queryToSearch) }.getOrDefault(emptyList())
                }
                musicSubSongs = fetched
            } finally {
                isLoadingMusicSub = false
            }
        }
    }

    LaunchedEffect(selectedFilter, isOnline) {
        if (selectedFilter == HomeFilter.AUDIOBOOKS && audiobookResults.isEmpty() && isOnline) {
            if (!NetworkMonitor.hasInternet(context)) return@LaunchedEffect
            isLoadingAudiobooks = true
            try {
                audiobookResults = safeSearchPodcasts("audiolibros completos en español")
            } finally {
                isLoadingAudiobooks = false
            }
        }
    }

    LaunchedEffect(selectedFilter, AppSettings.catalogCountry, isOnline) {
        val currentCountry = AppSettings.catalogCountry
        val needsReload = discoverGroups.isNullOrEmpty() || PodcastDiscoverCache.countryCode != currentCountry
        if (selectedFilter != HomeFilter.MUSIC && selectedFilter != HomeFilter.AUDIOBOOKS && needsReload) {
            if (!NetworkMonitor.hasInternet(context)) {
                isLoadingDiscover = false
                return@LaunchedEffect
            }
            isLoadingDiscover = true
            try {
                val loaded = loadPodcastGroups()
                if (loaded.isNotEmpty()) {
                    PodcastDiscoverCache.groups = loaded
                    PodcastDiscoverCache.countryCode = currentCountry
                }
                discoverGroups = loaded
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
            } finally {
                isLoadingDiscover = false
            }
        }
    }

    LaunchedEffect(podcastQuery) {
        val trimmed = podcastQuery.trim()
        if (trimmed.isBlank()) {
            podcastResults = emptyList()
            isSearchingPodcasts = false
            return@LaunchedEffect
        }
        isSearchingPodcasts = true
        delay(400)
        if (!NetworkMonitor.hasInternet(context)) {
            podcastResults = emptyList()
            isSearchingPodcasts = false
            Toast.makeText(context, "Sin conexión", Toast.LENGTH_SHORT).show()
            return@LaunchedEffect
        }
        podcastResults = safeSearchPodcasts(trimmed)
        isSearchingPodcasts = false
    }

    val followedKey = followedPodcasts.map { it.browseId }
    LaunchedEffect(selectedFilter, followedKey, isOnline) {
        if (followedPodcasts.isEmpty()) {
            latestEpisodes = emptyList()
        } else if (selectedFilter == HomeFilter.PODCASTS) {
            if (!NetworkMonitor.hasInternet(context)) {
                isLoadingEpisodes = false
                return@LaunchedEffect
            }
            isLoadingEpisodes = true
            try {
                latestEpisodes = loadLatestEpisodes(followedPodcasts.take(MAX_PODCASTS_FOR_LATEST))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
            } finally {
                isLoadingEpisodes = false
            }
        }
    }

    LaunchedEffect(latestEpisodes) {
        EpisodeProgressStore.registerPodcastEpisodes(
            context,
            latestEpisodes.map { it.episode.videoId }
        )
    }

    LaunchedEffect(followedPodcasts.filter { it.thumbnail.isBlank() }.joinToString { it.browseId }) {
        followedPodcasts.filter { it.thumbnail.isBlank() }.forEach { p ->
            val cover = YTMusicApi.getPodcastChannelDetails(p.browseId)?.thumbnail
            if (!cover.isNullOrBlank()) PodcastsStore.updateThumbnail(context, browseId = p.browseId, thumbnail = cover)
        }
    }

    val podcastsForYou = remember(followedPodcasts, discoverGroups) {
        (followedPodcasts.map { it.toCard() } +
                discoverGroups.orEmpty().flatMap { group -> group.podcasts.map { it.toCard() } })
            .distinctBy { it.browseId }
            .take(15)
    }

    val filteredHomeSections = remember(homeSections, hiddenHomeIds.size) {
        homeSections.mapNotNull { sec ->
            val remaining = sec.items.filter { it.id !in hiddenHomeIds }
            if (remaining.isEmpty()) null else sec.copy(items = remaining)
        }
    }

    // Indica si el usuario hizo click en una subpastilla (abre pantalla dedicada limpia estilo Spotify)
    val isInDedicatedSubScreen = (selectedFilter == HomeFilter.MUSIC && musicSub != null) ||
            (selectedFilter == HomeFilter.PODCASTS && podcastSub != null)

    Box(modifier = Modifier.fillMaxSize().background(baseBgColor)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(300.dp)
                .background(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            accentColor.copy(alpha = 0.22f),
                            baseBgColor
                        )
                    )
                )
        )

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
            contentPadding = PaddingValues(bottom = 140.dp)
        ) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .padding(vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Inicio",
                        color = Color.White,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f)
                    )
                    AccountMenuButton(onNavigateSettings = onNavigateSettings)
                }
            }

            item(key = "home_pills_bar") {
                HomePillsBar(
                    selectedFilter = selectedFilter,
                    musicSub = musicSub,
                    podcastSub = podcastSub,
                    onSelectFilter = { filter ->
                        if (selectedFilter == filter) {
                            if (musicSubIndex != -1 || podcastSubIndex != -1) {
                                musicSubIndex = -1
                                podcastSubIndex = -1
                            } else {
                                filterIndex = HomeFilter.ALL.ordinal
                            }
                        } else {
                            filterIndex = filter.ordinal
                            musicSubIndex = -1
                            podcastSubIndex = -1
                        }
                    },
                    onSelectMusicSub = { sub ->
                        musicSubIndex = if (musicSub == sub) -1 else (sub?.ordinal ?: -1)
                    },
                    onSelectPodcastSub = { sub ->
                        podcastSubIndex = if (podcastSub == sub) -1 else (sub?.ordinal ?: -1)
                    }
                )
            }

            // Solo mostramos "Episodios recientes" y "Escuchados recientemente" cuando NO hay subpastilla abierta
            if (!isInDedicatedSubScreen && selectedFilter == HomeFilter.ALL && recentEpisodes.isNotEmpty() && homeState !is HomeUiState.Error) {
                item(key = "home_recent_episodes") {
                    Column {
                        Spacer(modifier = Modifier.height(8.dp))
                        RecentShelfHeader(onSeeAll = onRecentEpisodesClick)
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            items(
                                recentEpisodes.take(RECENT_SHELF_MAX),
                                key = { "home_recent_${it.videoId}" }
                            ) { episode ->
                                RecentEpisodeCard(
                                    episode = episode,
                                    onClick = { onSongClick(listOf(episode.toSearchResult()), 0) }
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(24.dp))
                    }
                }
            }

            if (!isInDedicatedSubScreen &&
                (selectedFilter == HomeFilter.ALL || selectedFilter == HomeFilter.MUSIC) &&
                recentMusicList.isNotEmpty() && homeState !is HomeUiState.Error
            ) {
                item(key = "home_recent_music") {
                    Column {
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Escuchados recientemente",
                                color = Color.White,
                                fontSize = 22.sp,
                                fontWeight = FontWeight.Bold
                            )
                            TextButton(
                                onClick = {
                                    val queue = recentMusicList.map { it.toSearchResult() }
                                    onSongClick(queue, 0)
                                }
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PlayArrow,
                                    contentDescription = "Reproducir todo",
                                    tint = accentColor,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "Reproducir",
                                    color = accentColor,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            itemsIndexed(
                                items = recentMusicList,
                                key = { index, song -> "home_rec_music_${index}_${song.videoId}" }
                            ) { index, song ->
                                RecentMusicCard(
                                    song = song,
                                    onClick = {
                                        val queue = recentMusicList.map { it.toSearchResult() }
                                        onSongClick(queue, index)
                                    }
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(24.dp))
                    }
                }
            }

            when {
                // PANTALLA DEDICADA DE SUBPASTILLA DE MÚSICA (Reemplaza todo el feed, igual que en Spotify)
                selectedFilter == HomeFilter.MUSIC && musicSub != null -> {
                    musicSubDedicatedScreen(
                        sub = musicSub,
                        songs = musicSubSongs,
                        isLoading = isLoadingMusicSub,
                        favoriteIds = favoriteIds,
                        accentColor = accentColor,
                        onSongClick = onSongClick,
                        onToggleFavorite = { song ->
                            coroutineScope.launch { FavoritesStore.toggleFavorite(context, song.toFavoriteSong()) }
                        },
                        onSongMenuClick = { song -> menuTarget = HomeMenuTarget.Song(song) }
                    )
                }

                // PANTALLA DE PODCASTS (General o Subpastilla dedicada)
                selectedFilter == HomeFilter.PODCASTS -> {
                    podcastsTab(
                        sub = podcastSub,
                        followed = followedPodcasts,
                        recentEpisodes = recentEpisodes,
                        latestEpisodes = latestEpisodes,
                        isLoadingEpisodes = isLoadingEpisodes,
                        discoverGroups = discoverGroups,
                        isLoadingDiscover = isLoadingDiscover,
                        query = podcastQuery,
                        onQueryChange = { podcastQuery = it },
                        searchResults = podcastResults,
                        isSearching = isSearchingPodcasts,
                        onPodcastClick = onPodcastClick,
                        onEpisodeClick = { index ->
                            val queue = latestEpisodes.map { it.toSearchResult() }
                            onSongClick(queue, index)
                        },
                        onRecentEpisodeClick = { ep ->
                            onSongClick(listOf(ep.toSearchResult()), 0)
                        },
                        onExplorePodcastsClick = onExplorePodcastsClick,
                        onPodcastCategoryClick = onPodcastCategoryClick
                    )
                }

                // PANTALLA DEDICADA DE AUDIOLIBROS
                selectedFilter == HomeFilter.AUDIOBOOKS -> {
                    item(key = "audiobooks_header") {
                        Spacer(modifier = Modifier.height(16.dp))
                        SectionHeader(title = "Audiolibros para ti", showAll = false)
                    }
                    if (isLoadingAudiobooks) {
                        item(key = "audiobooks_loading") {
                            Box(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator(color = accentColor)
                            }
                        }
                    } else if (audiobookResults.isEmpty()) {
                        item(key = "audiobooks_empty") {
                            Text(
                                text = "No se encontraron audiolibros disponibles en este momento.",
                                color = Color(0xFFB3B3B3),
                                fontSize = 14.sp,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 24.dp)
                            )
                        }
                    } else {
                        items(audiobookResults, key = { "audiobook_${it.browseId}" }) { book ->
                            HomePodcastResultRow(
                                podcast = book.toCard(),
                                onClick = { onPodcastClick(book.browseId) }
                            )
                        }
                    }
                }

                // FEED PRINCIPAL ("Todas" o "Música" sin subpastilla)
                else -> {
                    when (val state = homeState) {
                        HomeUiState.Loading -> item(key = "home_loading") {
                            Box(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 64.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator(color = accentColor)
                            }
                        }

                        is HomeUiState.Error -> item(key = "home_error_state") {
                            OfflineEmptyState(
                                isOffline = state.isOffline,
                                accentColor = accentColor,
                                onGoToLibrary = onNavigateLibrary,
                                onRetry = {
                                    if (!NetworkMonitor.hasInternet(context)) {
                                        Toast.makeText(context, "Sigues sin conexión", Toast.LENGTH_SHORT).show()
                                    } else {
                                        homeReloadTick++
                                    }
                                },
                                modifier = Modifier.fillParentMaxHeight(0.7f)
                            )
                        }

                        is HomeUiState.Success -> if (filteredHomeSections.isEmpty()) {
                            item(key = "home_empty_state") {
                                Box(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 64.dp).padding(horizontal = 32.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "Todavía no hay nada para mostrar en tu Inicio.",
                                        color = Color.Gray,
                                        fontSize = 16.sp
                                    )
                                }
                            }
                        }
                    }

                    val podcastInsertIndex = minOf(2, filteredHomeSections.lastIndex)

                    filteredHomeSections.forEachIndexed { index, section ->
                        item {
                            HomeSectionBlock(
                                section = section,
                                kind = renderKindFor(section),
                                favoriteIds = favoriteIds,
                                onSongClick = onSongClick,
                                onSongMenuClick = { song -> menuTarget = HomeMenuTarget.Song(song) },
                                onSongLongClick = { song -> menuTarget = HomeMenuTarget.SongActions(song) },
                                onRemoveSongClick = { song -> removeUnwantedHomeSong(song) },
                                onToggleFavorite = { song ->
                                    coroutineScope.launch { FavoritesStore.toggleFavorite(context, song.toFavoriteSong()) }
                                },
                                onCatalogClick = { item ->
                                    if (item.id.startsWith("mood:")) {
                                        onMoodCategoryClick(item.title, item.id.removePrefix("mood:"))
                                    } else if (item.id.startsWith("mood_browse:")) {
                                        onMoodCategoryClick(item.title, item.id.removePrefix("mood_browse:"))
                                    } else if (item.id.contains("mood", ignoreCase = true) || item.id.contains("genre", ignoreCase = true)) {
                                        onMoodCategoryClick(item.title, "")
                                    } else {
                                        when (item.type) {
                                            HomeItemType.SONG -> {
                                                val song = item.toSearchResult()
                                                onSongClick(listOf(song), 0)
                                            }
                                            HomeItemType.ALBUM -> onCatalogAlbumClick(item)
                                            HomeItemType.PLAYLIST -> onCatalogPlaylistClick(item)
                                            HomeItemType.ARTIST -> onArtistClick(item.title)
                                        }
                                    }
                                },
                                onCatalogMenuClick = { item ->
                                    menuTarget = if (item.type == HomeItemType.ARTIST)
                                        HomeMenuTarget.CatalogArtist(item)
                                    else
                                        HomeMenuTarget.CatalogPlaylist(item)
                                }
                            )
                        }

                        if (index == 1) {
                            item { RequestMusicBanner(onRequestSearch = onRequestSearch) }
                        }

                        if (selectedFilter == HomeFilter.ALL &&
                            index == podcastInsertIndex &&
                            podcastsForYou.isNotEmpty()
                        ) {
                            item {
                                Spacer(modifier = Modifier.height(32.dp))
                                SectionHeader(title = "Podcasts para ti", showAll = false)
                                PodcastCardsRow(
                                    podcasts = podcastsForYou,
                                    onPodcastClick = onPodcastClick
                                )
                                Spacer(modifier = Modifier.height(24.dp))
                            }
                        }
                    }
                }
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 140.dp)
        )
    }

    when (val target = menuTarget) {
        is HomeMenuTarget.SongActions -> {
            HomeSongQuickSheet(
                song = target.song,
                onMoreOptions = { menuTarget = HomeMenuTarget.Song(target.song) },
                onRemove = {
                    menuTarget = null
                    removeUnwantedHomeSong(target.song)
                },
                onDismiss = { menuTarget = null }
            )
        }
        is HomeMenuTarget.Song -> {
            val song = target.song
            val isPinnedNow = PinsStore.isPinned(pins, song.videoId, PinnedItemType.SONG)
            val isDownloadedNow = downloadedIds.contains(song.videoId)
            val isDownloadingNow = downloadingIds.contains(song.videoId)
            val isFavNow = favoriteIds.contains(song.videoId)

            SongOptionsSheet(
                target = OptionsTarget.Song(song.title, song.artist, song.thumbnail),
                isDownloaded = isDownloadedNow,
                isDownloading = isDownloadingNow,
                isPinned = isPinnedNow,
                isFavorite = isFavNow,
                onToggleFavorite = {
                    coroutineScope.launch {
                        FavoritesStore.toggleFavorite(context, song.toFavoriteSong())
                    }
                },
                onDismiss = { menuTarget = null },
                onPlayNext = {
                    PlaybackQueue.insertNext(song)
                    menuTarget = null
                    coroutineScope.launch {
                        snackbarHostState.showSnackbar("Se reproducirá a continuación")
                    }
                },
                onAddToQueue = {
                    PlaybackQueue.appendToQueue(song)
                    menuTarget = null
                    coroutineScope.launch {
                        snackbarHostState.showSnackbar("Agregada al final de la fila")
                    }
                },
                onAddToPlaylist = {
                    onAddToPlaylistRequest(song)
                    menuTarget = null
                },
                onShare = {
                    shareSong(context, song)
                    menuTarget = null
                },
                onStartMix = {
                    menuTarget = null
                    onSongClick(listOf(song), 0)
                    PlaybackQueue.startMix(song, coroutineScope)
                },
                onCreatePlaylistFromSong = {
                    menuTarget = null
                    coroutineScope.launch {
                        Toast.makeText(context, "Generando playlist Mix de \"${song.title}\"...", Toast.LENGTH_SHORT).show()
                        val related = SimilarSongsEngine.generate(context, song, limit = 22,
                            useHistory = !AppSettings.incognitoMode)
                        if (related.isEmpty()) {
                            snackbarHostState.showSnackbar("No se encontraron canciones relacionadas para este mix")
                            return@launch
                        }
                        val created = PlaylistsStore.createMixPlaylistFromSong(
                            context = context,
                            seedSong = song,
                            relatedSongs = related
                        )
                        snackbarHostState.showSnackbar("Guardada \"${created.name}\" en Tu Biblioteca")
                    }
                },
                onDownloadToggle = {
                    val existingDownload = downloads.find { it.videoId == song.videoId }
                    menuTarget = null
                    coroutineScope.launch {
                        if (existingDownload != null) {
                            if (deleteDownload(context, existingDownload)) {
                                snackbarHostState.showSnackbar("Descarga eliminada")
                            }
                        } else {
                            snackbarHostState.showSnackbar("Descargando \"${song.title}\"...")
                            downloadSong(context, song)
                            onDownloadRequest(song)
                        }
                    }
                },
                onPinToggle = {
                    coroutineScope.launch {
                        val result = PinsStore.togglePin(
                            context,
                            PinnedItem(
                                id = song.videoId,
                                type = PinnedItemType.SONG,
                                title = song.title,
                                subtitle = song.artist,
                                thumbnail = song.thumbnail,
                                pinnedAt = System.currentTimeMillis()
                            )
                        )
                        if (result == PinResult.LIMIT_REACHED) {
                            snackbarHostState.showSnackbar("Máximo $MAX_PINNED_ITEMS ítems pineados")
                        }
                    }
                    menuTarget = null
                },
                onPinToShortcut = {
                    pinSongShortcut(context, song)
                    menuTarget = null
                },
                onGoToArtist = if (song.artist.isNotBlank()) {
                    {
                        menuTarget = null
                        onArtistClick(song.artist)
                    }
                } else null,
                onGoToAlbum = {
                    menuTarget = null
                    SpotNav.openAlbumForSong?.invoke(song.videoId, song.title, song.artist, true)
                }
            )
        }
        is HomeMenuTarget.CatalogPlaylist -> {
            val item = target.item
            val isPinnedNow = PinsStore.isPinned(pins, item.id, PinnedItemType.PLAYLIST)
            PlaylistOptionsSheet(
                playlistName = item.title,
                isPinned = isPinnedNow,
                onShuffle = {
                    menuTarget = null
                    coroutineScope.launch {
                        val songs = fetchCatalogPlaylistSongs(item)
                        if (songs.isNullOrEmpty()) {
                            snackbarHostState.showSnackbar("No se pudo cargar esta playlist")
                        } else {
                            val startIndex = songs.indices.random()
                            if (!PlaybackQueue.shuffleEnabledFlow.value) PlaybackQueue.toggleShuffle()
                            onSongClick(songs, startIndex)
                        }
                    }
                },
                onSearchInList = {
                    menuTarget = null
                },
                onStartMix = {
                    menuTarget = null
                    coroutineScope.launch {
                        val seed = fetchCatalogPlaylistSongs(item)?.firstOrNull()
                        if (seed == null) {
                            snackbarHostState.showSnackbar("No se pudo cargar esta playlist")
                        } else {
                            PlaybackQueue.startMix(seed, coroutineScope)
                        }
                    }
                },
                onPlayNext = {
                    menuTarget = null
                    coroutineScope.launch {
                        val songs = fetchCatalogPlaylistSongs(item)
                        if (songs.isNullOrEmpty()) {
                            snackbarHostState.showSnackbar("No se pudo cargar esta playlist")
                        } else {
                            songs.asReversed().forEach { PlaybackQueue.insertNext(it) }
                        }
                    }
                },
                onAddToQueue = {
                    menuTarget = null
                    coroutineScope.launch {
                        val songs = fetchCatalogPlaylistSongs(item)
                        if (songs.isNullOrEmpty()) {
                            snackbarHostState.showSnackbar("No se pudo cargar esta playlist")
                        } else {
                            songs.forEach { PlaybackQueue.appendToQueue(it) }
                        }
                    }
                },
                onAddToPlaylistRequest = {
                    menuTarget = null
                    coroutineScope.launch {
                        val songs = fetchCatalogPlaylistSongs(item)
                        if (songs.isNullOrEmpty()) {
                            snackbarHostState.showSnackbar("No se pudo cargar esta playlist")
                        } else {
                            onAddSongsToPlaylistRequest(songs)
                        }
                    }
                },
                onShare = {
                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(
                            Intent.EXTRA_TEXT,
                            "${item.title}\nhttps://music.youtube.com/playlist?list=${item.id}"
                        )
                    }
                    context.startActivity(Intent.createChooser(shareIntent, null))
                    menuTarget = null
                },
                onPinToggle = {
                    coroutineScope.launch {
                        val result = PinsStore.togglePin(
                            context,
                            PinnedItem(
                                id = item.id,
                                type = PinnedItemType.PLAYLIST,
                                title = item.title,
                                subtitle = item.subtitle,
                                thumbnail = item.thumbnail,
                                pinnedAt = System.currentTimeMillis()
                            )
                        )
                        if (result == PinResult.LIMIT_REACHED) {
                            snackbarHostState.showSnackbar("Máximo $MAX_PINNED_ITEMS ítems pineados")
                        }
                    }
                    menuTarget = null
                },
                onDismiss = { menuTarget = null }
            )
        }
        is HomeMenuTarget.CatalogArtist -> {
            val item = target.item
            val isPinnedNow = PinsStore.isPinned(pins, item.id, PinnedItemType.CREATOR)
            CreatorOptionsSheet(
                artistName = item.title,
                isPinned = isPinnedNow,
                onPinToggle = {
                    coroutineScope.launch {
                        val result = PinsStore.togglePin(
                            context,
                            PinnedItem(
                                id = item.id,
                                type = PinnedItemType.CREATOR,
                                title = item.title,
                                subtitle = "Canal",
                                thumbnail = item.thumbnail,
                                pinnedAt = System.currentTimeMillis()
                            )
                        )
                        if (result == PinResult.LIMIT_REACHED) {
                            snackbarHostState.showSnackbar("Máximo $MAX_PINNED_ITEMS ítems pineados")
                        }
                    }
                    menuTarget = null
                },
                onUnfollow = {
                    onUnfollowArtist(item.title)
                    menuTarget = null
                },
                onDismiss = { menuTarget = null }
            )
        }
        null -> {}
    }
}

private fun LazyListScope.musicSubDedicatedScreen(
    sub: MusicSub,
    songs: List<SearchResult>,
    isLoading: Boolean,
    favoriteIds: Set<String>,
    accentColor: Color,
    onSongClick: (List<SearchResult>, Int) -> Unit,
    onToggleFavorite: (SearchResult) -> Unit,
    onSongMenuClick: (SearchResult) -> Unit
) {
    item(key = "music_sub_title_${sub.name}") {
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = sub.pageTitle,
            color = Color.White,
            fontSize = 24.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
        )
    }

    if (isLoading) {
        item(key = "music_sub_loading") {
            Box(
                modifier = Modifier.fillMaxWidth().padding(vertical = 64.dp),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(color = accentColor)
            }
        }
        return
    }

    if (songs.isEmpty()) {
        item(key = "music_sub_empty") {
            Text(
                text = "No se encontraron lanzamientos para mostrar en este momento.",
                color = Color(0xFFB3B3B3),
                fontSize = 14.sp,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 24.dp)
            )
        }
        return
    }

    if (sub == MusicSub.FOLLOWING) {
        // Tarjetas grandes estilo Spotify ("Últimos lanzamientos")
        val cardColors = listOf(
            Color(0xFF282828),
            Color(0xFF1F4D53),
            Color(0xFF4C1F26),
            Color(0xFF2B3A26)
        )
        itemsIndexed(songs.take(15), key = { idx, s -> "release_${idx}_${s.videoId}" }) { index, song ->
            val bg = cardColors[index % cardColors.size]
            val isFav = favoriteIds.contains(song.videoId)
            SpotifyReleaseCard(
                song = song,
                containerColor = bg,
                isFavorite = isFav,
                onPlayClick = { onSongClick(songs, index) },
                onToggleFavorite = { onToggleFavorite(song) },
                onMenuClick = { onSongMenuClick(song) }
            )
        }
    } else {
        // Vista dedicada de canciones para Para ti / Mixes / Energía / Relax / Para entrenar
        itemsIndexed(songs, key = { idx, s -> "sub_song_${idx}_${s.videoId}" }) { index, song ->
            Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                DetailedListItem(
                    song = song,
                    isFavorite = favoriteIds.contains(song.videoId),
                    onClick = { onSongClick(songs, index) },
                    onToggleFavorite = { onToggleFavorite(song) },
                    onRemoveFromList = null,
                    onMenuClick = { onSongMenuClick(song) }
                )
            }
        }
    }
}

@Composable
private fun SpotifyReleaseCard(
    song: SearchResult,
    containerColor: Color,
    isFavorite: Boolean,
    onPlayClick: () -> Unit,
    onToggleFavorite: () -> Unit,
    onMenuClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(containerColor)
            .clickable { onPlayClick() }
            .padding(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AsyncImage(
                model = ytThumb(song.thumbnail, 84),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(84.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color.DarkGray)
            )
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = song.artist.ifBlank { "Artista" },
                    color = Color.White,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "${song.title} • Reciente",
                    color = Color.White.copy(alpha = 0.78f),
                    fontSize = 13.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(onClick = onMenuClick) {
                Icon(Icons.Rounded.MoreVert, contentDescription = "Opciones", tint = Color.White)
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = "Single • ${song.title} • ${song.artist}",
            color = Color.White.copy(alpha = 0.85f),
            fontSize = 12.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )

        Spacer(modifier = Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.28f))
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Text(
                    text = "Lanzamiento destacado",
                    color = Color.White.copy(alpha = 0.8f),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onToggleFavorite) {
                    Icon(
                        imageVector = if (isFavorite) Icons.Rounded.Check else Icons.Rounded.Add,
                        contentDescription = "Guardar",
                        tint = Color.White
                    )
                }
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(Color.White)
                        .clickable { onPlayClick() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = "Reproducir",
                        tint = Color.Black,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun HomePillsBar(
    selectedFilter: HomeFilter,
    musicSub: MusicSub?,
    podcastSub: PodcastSub?,
    onSelectFilter: (HomeFilter) -> Unit,
    onSelectMusicSub: (MusicSub?) -> Unit,
    onSelectPodcastSub: (PodcastSub?) -> Unit
) {
    val accentColor = Color(AppSettings.accentColorHex)
    val darkChipBg = Color(0xFF282828)
    val activeCapsuleBg = accentColor.copy(alpha = 0.28f)

    val enter = fadeIn() + expandHorizontally()
    val exit = fadeOut() + shrinkHorizontally()

    LazyRow(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp),
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        items(HomeFilter.values(), key = { it.name }) { filter ->
            val isMainSelected = selectedFilter == filter
            val hasActiveSub = (filter == HomeFilter.MUSIC && isMainSelected && musicSub != null) ||
                    (filter == HomeFilter.PODCASTS && isMainSelected && podcastSub != null)

            Surface(
                shape = CircleShape,
                color = if (hasActiveSub) activeCapsuleBg else darkChipBg,
                modifier = Modifier.animateContentSize()
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(
                                if (isMainSelected && !hasActiveSub) accentColor
                                else Color.Transparent
                            )
                            .clickable { onSelectFilter(filter) }
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = filter.label,
                            color = if (isMainSelected && !hasActiveSub) Color.Black else Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    if (filter == HomeFilter.MUSIC) {
                        AnimatedVisibility(
                            visible = isMainSelected,
                            enter = enter,
                            exit = exit
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(end = 4.dp)
                            ) {
                                MusicSub.values().forEach { sub ->
                                    val isSubSelected = musicSub == sub
                                    Box(
                                        modifier = Modifier
                                            .padding(start = 2.dp)
                                            .clip(CircleShape)
                                            .background(if (isSubSelected) accentColor else Color.Transparent)
                                            .clickable { onSelectMusicSub(sub) }
                                            .padding(horizontal = 11.dp, vertical = 6.dp)
                                    ) {
                                        Text(
                                            text = sub.label,
                                            color = if (isSubSelected) Color.Black else Color.White.copy(alpha = 0.9f),
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (filter == HomeFilter.PODCASTS) {
                        AnimatedVisibility(
                            visible = isMainSelected,
                            enter = enter,
                            exit = exit
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(end = 4.dp)
                            ) {
                                PodcastSub.values().forEach { sub ->
                                    val isSubSelected = podcastSub == sub
                                    Box(
                                        modifier = Modifier
                                            .padding(start = 2.dp)
                                            .clip(CircleShape)
                                            .background(if (isSubSelected) accentColor else Color.Transparent)
                                            .clickable { onSelectPodcastSub(sub) }
                                            .padding(horizontal = 11.dp, vertical = 6.dp)
                                    ) {
                                        Text(
                                            text = sub.label,
                                            color = if (isSubSelected) Color.Black else Color.White.copy(alpha = 0.9f),
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun LazyListScope.podcastsTab(
    sub: PodcastSub?,
    followed: List<FollowedPodcast>,
    recentEpisodes: List<HomeRecentEpisode>,
    latestEpisodes: List<LatestEpisode>,
    isLoadingEpisodes: Boolean,
    discoverGroups: List<PodcastGroup>?,
    isLoadingDiscover: Boolean,
    query: String,
    onQueryChange: (String) -> Unit,
    searchResults: List<PodcastResult>,
    isSearching: Boolean,
    onPodcastClick: (String) -> Unit,
    onEpisodeClick: (Int) -> Unit,
    onRecentEpisodeClick: (HomeRecentEpisode) -> Unit,
    onExplorePodcastsClick: () -> Unit,
    onPodcastCategoryClick: (String, String) -> Unit
) {
    // 1. Subpantalla dedicada: SIGUIENDO (igual a la captura 6 de Spotify)
    if (sub == PodcastSub.FOLLOWED) {
        item(key = "podcast_followed_screen_header") {
            Spacer(modifier = Modifier.height(16.dp))
            SectionHeader(title = "Episodios más recientes", showAll = false)
        }
        if (followed.isEmpty()) {
            item(key = "podcast_followed_empty_card") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF1E1E1E))
                        .padding(24.dp)
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Box(
                            modifier = Modifier
                                .size(56.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF1ED760).copy(alpha = 0.15f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Rounded.Mic,
                                contentDescription = null,
                                tint = Color(0xFF1ED760),
                                modifier = Modifier.size(30.dp)
                            )
                        }
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            text = "Todavía no sigues ningún podcast",
                            color = Color.White,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "Sigue tus podcasts favoritos para mantenerte al día.",
                            color = Color(0xFFB3B3B3),
                            fontSize = 13.sp,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(20.dp))
                        Button(
                            onClick = onExplorePodcastsClick,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color.White,
                                contentColor = Color.Black
                            ),
                            shape = RoundedCornerShape(50)
                        ) {
                            Text("Explorar podcasts", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        }
                    }
                }
            }
        } else {
            if (isLoadingEpisodes && latestEpisodes.isEmpty()) {
                item {
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(color = Color(0xFF1ED760))
                    }
                }
            } else {
                items(latestEpisodes.size) { index ->
                    LatestEpisodeRow(
                        latest = latestEpisodes[index],
                        onClick = { onEpisodeClick(index) }
                    )
                }
            }
        }
        return
    }

    // 2. Subpantalla dedicada: POR TERMINAR
    if (sub == PodcastSub.IN_PROGRESS) {
        val inProgressList = recentEpisodes.filter { !it.isFinished && it.fraction > 0f }
        item(key = "podcast_in_progress_header") {
            Spacer(modifier = Modifier.height(16.dp))
            SectionHeader(title = "Episodios por terminar", showAll = false)
        }
        if (inProgressList.isEmpty()) {
            item(key = "podcast_in_progress_empty") {
                Text(
                    text = "No tienes episodios a mitad de camino en este momento.",
                    color = Color(0xFFB3B3B3),
                    fontSize = 14.sp,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 24.dp)
                )
            }
        } else {
            items(inProgressList, key = { "in_prog_${it.videoId}" }) { ep ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onRecentEpisodeClick(ep) }
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AsyncImage(
                        model = ytThumb(ep.thumbnail, 64),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(64.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color.DarkGray)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(ep.title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 2)
                        Spacer(modifier = Modifier.height(4.dp))
                        Text("Quedan ${formatHomeRemaining(ep.remainingMs)}", color = Color(0xFFB3B3B3), fontSize = 12.sp)
                    }
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = Color(0xFF1ED760))
                }
            }
        }
        return
    }

    // 3. Subpantalla dedicada: GUARDADOS
    if (sub == PodcastSub.SAVED) {
        item(key = "podcast_saved_header") {
            Spacer(modifier = Modifier.height(16.dp))
            SectionHeader(title = "Episodios guardados e historial", showAll = false)
        }
        if (recentEpisodes.isEmpty()) {
            item(key = "podcast_saved_empty") {
                Text(
                    text = "Todavía no tienes episodios guardados o escuchados recientemente.",
                    color = Color(0xFFB3B3B3),
                    fontSize = 14.sp,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 24.dp)
                )
            }
        } else {
            items(recentEpisodes, key = { "saved_ep_${it.videoId}" }) { ep ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onRecentEpisodeClick(ep) }
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AsyncImage(
                        model = ytThumb(ep.thumbnail, 64),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(64.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color.DarkGray)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(ep.title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 2)
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(ep.channel.ifBlank { "Podcast" }, color = Color(0xFFB3B3B3), fontSize = 12.sp)
                    }
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = Color.White)
                }
            }
        }
        return
    }

    // 4. Vista general de PODCASTS (cuando no hay subpastilla seleccionada)
    item(key = "podcast_search_field") {
        PodcastSearchField(query = query, onQueryChange = onQueryChange)
    }
    item(key = "podcast_topic_chips") {
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(top = 12.dp)
        ) {
            items(PODCAST_TOPICS, key = { it.first }) { (label, topicQuery) ->
                PodcastTopicChip(
                    label = label,
                    selected = query.trim().equals(topicQuery, ignoreCase = true),
                    onClick = { onQueryChange(topicQuery) }
                )
            }
        }
    }

    if (query.isNotBlank()) {
        if (isSearching) {
            item(key = "podcast_search_loading") {
                Box(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 40.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = Color(0xFF1ED760))
                }
            }
        } else if (searchResults.isEmpty()) {
            item(key = "podcast_search_empty") {
                Text(
                    text = "No se encontraron podcasts para \"${query.trim()}\". " +
                            "Prueba con otro tema o con una palabra más corta.",
                    color = Color(0xFFB3B3B3),
                    fontSize = 14.sp,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 32.dp)
                )
            }
        } else {
            item(key = "podcast_search_header") {
                Spacer(modifier = Modifier.height(16.dp))
                SectionHeader(title = "Resultados", showAll = false)
            }
            items(searchResults, key = { "podcast_result_${it.browseId}" }) { podcast ->
                HomePodcastResultRow(
                    podcast = podcast.toCard(),
                    onClick = { onPodcastClick(podcast.browseId) }
                )
            }
        }
        return
    }

    if (followed.isNotEmpty()) {
        item {
            Spacer(modifier = Modifier.height(24.dp))
            SectionHeader(title = "Tus podcasts", showAll = false)
            PodcastCardsRow(
                podcasts = followed.map { it.toCard() },
                onPodcastClick = onPodcastClick
            )
        }
    }

    if (isLoadingDiscover && discoverGroups.isNullOrEmpty()) {
        item {
            Box(
                modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(color = Color(0xFF1ED760))
            }
        }
    }
    discoverGroups?.forEach { group ->
        item {
            Spacer(modifier = Modifier.height(32.dp))
            SectionHeader(title = group.title, showAll = false)
            PodcastCardsRow(
                podcasts = group.podcasts.map { it.toCard() },
                onPodcastClick = onPodcastClick
            )
        }
    }
}

@Composable
private fun PodcastSearchField(query: String, onQueryChange: (String) -> Unit) {
    TextField(
        value = query,
        onValueChange = onQueryChange,
        placeholder = { Text("Buscar podcasts o temas", color = Color.Gray) },
        leadingIcon = {
            Icon(Icons.Rounded.Search, contentDescription = "Buscar", tint = Color.White)
        },
        trailingIcon = {
            if (query.isNotEmpty()) {
                IconButton(onClick = { onQueryChange("") }) {
                    Icon(Icons.Rounded.Clear, contentDescription = "Borrar", tint = Color.White)
                }
            }
        },
        colors = TextFieldDefaults.colors(
            focusedContainerColor = Color(0xFF2A2A2A),
            unfocusedContainerColor = Color(0xFF2A2A2A),
            focusedTextColor = Color.White,
            unfocusedTextColor = Color.White,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
            cursorColor = Color(0xFF1ED760)
        ),
        shape = RoundedCornerShape(50),
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .padding(top = 8.dp)
    )
}

@Composable
private fun PodcastTopicChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val accentColor = Color(AppSettings.accentColorHex)
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (selected) accentColor else Color(0xFF2A2A2A))
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Text(
            text = label,
            color = if (selected) Color.Black else Color.White,
            fontSize = 12.sp
        )
    }
}

@Composable
private fun HomePodcastResultRow(podcast: PodcastCardData, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(64.dp)
                .clip(RoundedCornerShape(AppSettings.artworkCornerRadiusDp.dp))
                .background(Color(0xFF2A2A2A)),
            contentAlignment = Alignment.Center
        ) {
            if (podcast.thumbnail.isNotBlank()) {
                val context = LocalContext.current
                val imageRequest = remember(podcast.browseId, podcast.thumbnail) {
                    podcastCoverRequest(context, podcast.browseId, podcast.thumbnail)
                }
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
                    tint = Color(0xFF5A5A5A),
                    modifier = Modifier.size(28.dp)
                )
            }
        }
        Spacer(modifier = Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = podcast.title,
                color = Color.White,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = podcast.subtitle.ifBlank { "Podcast" },
                color = Color(0xFFB3B3B3),
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun PodcastCardsRow(
    podcasts: List<PodcastCardData>,
    onPodcastClick: (String) -> Unit
) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        items(podcasts, key = { it.browseId }) { podcast ->
            PodcastCard(podcast = podcast, onClick = { onPodcastClick(podcast.browseId) })
        }
    }
}

@Composable
private fun PodcastCard(podcast: PodcastCardData, onClick: () -> Unit) {
    val context = LocalContext.current
    val cornerShape = RoundedCornerShape(AppSettings.artworkCornerRadiusDp.dp)
    val imageRequest = remember(podcast.browseId, podcast.thumbnail) {
        podcastCoverRequest(context, podcast.browseId, podcast.thumbnail)
    }
    Column(
        modifier = Modifier
            .width(140.dp)
            .clickable { onClick() }
    ) {
        Box(
            modifier = Modifier
                .size(140.dp)
                .clip(cornerShape)
                .background(Color(0xFF2A2A2A)),
            contentAlignment = Alignment.Center
        ) {
            if (podcast.thumbnail.isNotBlank()) {
                AsyncImage(
                    model = imageRequest,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.MusicNote,
                    contentDescription = null,
                    tint = Color(0xFF5A5A5A),
                    modifier = Modifier.size(48.dp)
                )
            }
        }
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = podcast.title,
            color = Color.White,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = podcast.subtitle.ifBlank { "Podcast" },
            color = Color(0xFFB3B3B3),
            fontSize = 13.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun LatestEpisodeRow(latest: LatestEpisode, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(64.dp)
                .clip(RoundedCornerShape(AppSettings.artworkCornerRadiusDp.dp))
                .background(Color(0xFF2A2A2A)),
            contentAlignment = Alignment.Center
        ) {
            if (latest.episode.thumbnail.isNotBlank()) {
                AsyncImage(
                    model = ytThumb(latest.episode.thumbnail, 24),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Icon(
                    Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    tint = Color.Gray,
                    modifier = Modifier.size(24.dp)
                )
            }
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = latest.episode.title,
                color = Color.White,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            val meta = listOfNotNull(
                latest.podcastName.takeIf { it.isNotBlank() },
                latest.episode.publishedText?.takeIf { it.isNotBlank() },
                latest.episode.durationText?.takeIf { it.isNotBlank() }
            ).joinToString(" • ")
            if (meta.isNotBlank()) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = meta,
                    color = Color(0xFFB3B3B3),
                    fontSize = 12.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Icon(
            Icons.Rounded.PlayArrow,
            contentDescription = "Reproducir",
            tint = Color(0xFF1ED760),
            modifier = Modifier.size(28.dp)
        )
    }
}

@Composable
private fun HomeSectionBlock(
    section: HomeSection,
    kind: HomeSectionRenderKind,
    favoriteIds: Set<String>,
    onSongClick: (List<SearchResult>, Int) -> Unit,
    onSongMenuClick: (SearchResult) -> Unit,
    onSongLongClick: (SearchResult) -> Unit,
    onRemoveSongClick: (SearchResult) -> Unit,
    onToggleFavorite: (SearchResult) -> Unit,
    onCatalogClick: (HomeItem) -> Unit,
    onCatalogMenuClick: (HomeItem) -> Unit
) {
    Spacer(modifier = Modifier.height(32.dp))
    SectionHeader(title = section.title, showAll = false)

    when (kind) {
        HomeSectionRenderKind.SHORTCUTS_GRID -> {
            val rows = section.items.chunked(2)
            Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                rows.forEach { rowItems ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        rowItems.forEach { item ->
                            ShortcutQuickPickCard(
                                item = item,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    if (item.type == HomeItemType.SONG) {
                                        val songs = section.items.filter { it.type == HomeItemType.SONG }
                                            .map { it.toSearchResult() }
                                        onSongClick(songs, songs.indexOfFirst { it.videoId == item.id }.coerceAtLeast(0))
                                    } else {
                                        onCatalogClick(item)
                                    }
                                },
                                onLongClick = {
                                    if (item.type == HomeItemType.SONG) onSongLongClick(item.toSearchResult())
                                    else onCatalogMenuClick(item)
                                }
                            )
                        }
                        if (rowItems.size == 1) Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }

        HomeSectionRenderKind.SONG_LIST -> {
            val songs = remember(section) { section.items.map { it.toSearchResult() } }
            Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                songs.forEachIndexed { i, song ->
                    DetailedListItem(
                        song = song,
                        isFavorite = favoriteIds.contains(song.videoId),
                        onClick = { onSongClick(songs, i) },
                        onToggleFavorite = { onToggleFavorite(song) },
                        onRemoveFromList = { onRemoveSongClick(song) },
                        onMenuClick = { onSongMenuClick(song) }
                    )
                }
            }
        }

        HomeSectionRenderKind.SONG_CAROUSEL -> {
            val songs = remember(section) { section.items.map { it.toSearchResult() } }
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                items(songs, key = { it.videoId }) { song ->
                    StandardCard(
                        song = song,
                        onClick = { onSongClick(songs, songs.indexOf(song).coerceAtLeast(0)) },
                        onMenuClick = { onSongLongClick(song) }
                    )
                }
            }
        }

        HomeSectionRenderKind.CATALOG_CAROUSEL -> {
            val songsInSection = remember(section) { section.items.map { it.toSearchResult() } }
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                itemsIndexed(section.items, key = { index, item -> "${item.id}_${item.title}_$index" }) { _, item ->
                    if (item.type == HomeItemType.SONG) {
                        val song = item.toSearchResult()
                        StandardCard(
                            song = song,
                            onClick = { onSongClick(songsInSection, songsInSection.indexOf(song).coerceAtLeast(0)) },
                            onMenuClick = { onSongLongClick(song) }
                        )
                    } else {
                        CatalogCard(
                            item = item,
                            onClick = { onCatalogClick(item) },
                            onMenuClick = { onCatalogMenuClick(item) }
                        )
                    }
                }
            }
        }

        HomeSectionRenderKind.MOOD_CAROUSEL -> {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                itemsIndexed(section.items, key = { index, item -> "${item.id}_${item.title}_$index" }) { _, item ->
                    StationCard(
                        title = item.title,
                        subtitle = item.subtitle,
                        imageUrl = item.thumbnail,
                        colorArgb = item.colorArgb,
                        onClick = { onCatalogClick(item) }
                    )
                }
            }
        }

        HomeSectionRenderKind.COMMUNITY_COMPOSITE -> {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                items(section.items, key = { "${it.id}_${it.title}" }) { item ->
                    if (item.type == HomeItemType.SONG) {
                        val song = item.toSearchResult()
                        val songsInSection = remember(section) { section.items.map { it.toSearchResult() } }
                        StandardCard(
                            song = song,
                            onClick = { onSongClick(songsInSection, songsInSection.indexOf(song).coerceAtLeast(0)) },
                            onMenuClick = { onSongLongClick(song) }
                        )
                    } else {
                        CatalogCard(
                            item = item,
                            onClick = { onCatalogClick(item) },
                            onMenuClick = { onCatalogMenuClick(item) }
                        )
                    }
                }
            }
        }
    }

    Spacer(modifier = Modifier.height(24.dp))
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ShortcutQuickPickCard(
    item: HomeItem,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val nowPlaying = item.type == HomeItemType.SONG && isNowPlaying(item.id)
    val cardShape = RoundedCornerShape(AppSettings.artworkCornerRadiusDp.dp)
    Row(
        modifier = modifier
            .height(56.dp)
            .clip(cardShape)
            .background(Color(0xFF2A2A2A))
            .nowPlayingBackground(nowPlaying, cardShape)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box {
            AsyncImage(
                model = ytThumb(item.thumbnail, 56),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(56.dp).background(Color.DarkGray)
            )
            if (nowPlaying) NowPlayingCoverOverlay(0.dp)
        }
        Text(
            text = item.title,
            color = if (nowPlaying) NowPlayingGreen else Color.White,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 12.dp).weight(1f)
        )
    }
}

@Composable
private fun RequestMusicBanner(onRequestSearch: (String) -> Unit) {
    val suggestions = listOf(
        "Canciones inesperadas",
        "Grandes éxitos",
        "Al estilo de tus artistas",
        "Fuera de tu radar"
    )
    Column(modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Add, contentDescription = null, tint = Color.White)
            Spacer(modifier = Modifier.width(8.dp))
            Text("Pedir música", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(modifier = Modifier.height(8.dp))
        suggestions.chunked(2).forEach { rowSuggestions ->
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                rowSuggestions.forEach { label ->
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(AppSettings.artworkCornerRadiusDp.dp))
                            .background(Color(0xFF2A2A2A))
                            .clickable { onRequestSearch(label) }
                            .padding(12.dp)
                    ) {
                        Text(label, color = Color.White, fontSize = 13.sp)
                    }
                }
                if (rowSuggestions.size == 1) Spacer(modifier = Modifier.weight(1f))
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CatalogCard(item: HomeItem, onClick: () -> Unit, onMenuClick: () -> Unit) {
    val nowPlaying = item.type == HomeItemType.SONG && isNowPlaying(item.id)
    val cornerRadius = AppSettings.artworkCornerRadiusDp.dp
    Column(
        modifier = Modifier
            .width(140.dp)
            .combinedClickable(onClick = onClick, onLongClick = onMenuClick)
    ) {
        Box {
            AsyncImage(
                model = ytThumb(item.thumbnail, 140),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(140.dp)
                    .clip(if (item.type == HomeItemType.ARTIST) CircleShape else RoundedCornerShape(cornerRadius))
                    .background(Color.DarkGray)
            )
            if (nowPlaying) NowPlayingCoverOverlay(cornerRadius)
        }
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = item.title,
            color = if (nowPlaying) NowPlayingGreen else Color.White,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = item.subtitle,
            color = Color(0xFFB3B3B3),
            fontSize = 13.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun SectionHeader(title: String, showAll: Boolean) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .padding(bottom = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(text = title, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        if (showAll) {
            Text(text = "Mostrar todo", color = Color(0xFFB3B3B3), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun QuickPickCard(
    song: SearchResult,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onMenuClick: () -> Unit
) {
    val nowPlaying = isNowPlaying(song.videoId)
    val cardShape = RoundedCornerShape(AppSettings.artworkCornerRadiusDp.dp)
    Row(
        modifier = modifier
            .height(56.dp)
            .clip(cardShape)
            .background(Color(0xFF2A2A2A))
            .nowPlayingBackground(nowPlaying, cardShape)
            .combinedClickable(onClick = onClick, onLongClick = onMenuClick),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box {
            AsyncImage(
                model = ytThumb(song.thumbnail, 56),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(56.dp).background(Color.DarkGray)
            )
            if (nowPlaying) NowPlayingCoverOverlay(0.dp)
        }
        Text(
            text = song.title,
            color = if (nowPlaying) NowPlayingGreen else Color.White,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 12.dp).weight(1f)
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun StandardCard(
    song: SearchResult,
    onClick: () -> Unit,
    @Suppress("UNUSED_PARAMETER") onRemoveClick: (() -> Unit)? = null,
    onMenuClick: () -> Unit
) {
    val nowPlaying = isNowPlaying(song.videoId)
    val cornerRadius = AppSettings.artworkCornerRadiusDp.dp
    Column(
        modifier = Modifier
            .width(140.dp)
            .combinedClickable(onClick = onClick, onLongClick = onMenuClick)
    ) {
        Box {
            AsyncImage(
                model = ytThumb(song.thumbnail, 140),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(140.dp)
                    .clip(RoundedCornerShape(cornerRadius))
                    .background(Color.DarkGray)
            )
            if (nowPlaying) NowPlayingCoverOverlay(cornerRadius)
        }
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = song.title,
            color = if (nowPlaying) NowPlayingGreen else Color.White,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = song.artist,
            color = Color(0xFFB3B3B3),
            fontSize = 13.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PlaylistCard(playlist: Playlist, onClick: () -> Unit, onMenuClick: () -> Unit) {
    val coverUrl = remember(playlist) { playlist.songs.firstOrNull()?.thumbnail }
    val cornerRadius = AppSettings.artworkCornerRadiusDp.dp
    Column(
        modifier = Modifier
            .width(140.dp)
            .combinedClickable(onClick = onClick, onLongClick = onMenuClick)
    ) {
        Box(
            modifier = Modifier
                .size(140.dp)
                .clip(RoundedCornerShape(cornerRadius))
                .background(Color(0xFF2A2A2A)),
            contentAlignment = Alignment.Center
        ) {
            if (coverUrl != null) {
                AsyncImage(
                    model = ytThumb(coverUrl, 48),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.MusicNote,
                    contentDescription = null,
                    tint = Color(0xFF5A5A5A),
                    modifier = Modifier.size(48.dp)
                )
            }
        }
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = playlist.name,
            color = Color.White,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = "Playlist • ${playlist.songs.size} canciones",
            color = Color(0xFFB3B3B3),
            fontSize = 13.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ArtistCard(artist: FollowedArtist, onClick: () -> Unit, onMenuClick: () -> Unit) {
    Column(
        modifier = Modifier
            .width(110.dp)
            .combinedClickable(onClick = onClick, onLongClick = onMenuClick),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(110.dp)
                .clip(CircleShape)
                .background(Color(0xFF2A2A2A)),
            contentAlignment = Alignment.Center
        ) {
            if (!artist.thumbnail.isNullOrBlank()) {
                AsyncImage(
                    model = ytThumb(artist.thumbnail, 44),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().clip(CircleShape)
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.Person,
                    contentDescription = null,
                    tint = Color(0xFF5A5A5A),
                    modifier = Modifier.size(44.dp)
                )
            }
        }
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = artist.name,
            color = Color.White,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center
        )
    }
}

@Composable
fun StationCard(
    title: String,
    subtitle: String,
    imageUrl: String,
    colorArgb: Long? = null,
    onClick: () -> Unit
) {
    val cornerRadius = AppSettings.artworkCornerRadiusDp.dp
    Column(
        modifier = Modifier
            .width(240.dp)
            .clickable { onClick() }
    ) {
        val cardBg = if (colorArgb != null) Color(colorArgb) else Color(0xFF2A2A2A)
        val titleColor = if (imageUrl.isNotBlank() || cardBg.luminance() < 0.55f) Color.White else Color.Black
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1.8f)
                .clip(RoundedCornerShape(cornerRadius))
                .background(cardBg)
        ) {
            if (imageUrl.isNotBlank()) {
                AsyncImage(
                    model = imageUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)))
            }
            Text(
                text = title,
                color = titleColor,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = 12.dp)
            )
        }
        if (subtitle.isNotBlank()) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = subtitle,
                color = Color(0xFFB3B3B3),
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun DetailedListItem(
    song: SearchResult,
    isFavorite: Boolean,
    onClick: () -> Unit,
    onToggleFavorite: () -> Unit,
    onRemoveFromList: (() -> Unit)? = null,
    onMenuClick: () -> Unit
) {
    val nowPlaying = isNowPlaying(song.videoId)
    val accentColor = Color(AppSettings.accentColorHex)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 16.dp)
            .nowPlayingBackground(nowPlaying)
            .clickable { onClick() },
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box {
            AsyncImage(
                model = ytThumb(song.thumbnail, 72),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(72.dp)
                    .clip(RoundedCornerShape(AppSettings.artworkCornerRadiusDp.dp))
                    .background(Color.DarkGray)
            )
            if (nowPlaying) NowPlayingCoverOverlay(AppSettings.artworkCornerRadiusDp.dp)
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = song.title,
                color = if (nowPlaying) NowPlayingGreen else Color.White,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Canción • ${song.artist}",
                color = Color(0xFFB3B3B3),
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        if (onRemoveFromList != null) {
            IconButton(onClick = onRemoveFromList) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Quitar canción",
                    tint = Color.Gray
                )
            }
        }

        IconButton(onClick = onToggleFavorite) {
            Icon(
                imageVector = if (isFavorite) Icons.Rounded.Check else Icons.Rounded.Add,
                contentDescription = if (isFavorite) "Ya en Favoritos" else "Agregar a Favoritos",
                tint = if (isFavorite) accentColor else Color.Gray
            )
        }
        IconButton(onClick = onMenuClick) {
            Icon(Icons.Rounded.MoreVert, contentDescription = "Más opciones", tint = Color.White)
        }
        IconButton(onClick = onClick) {
            Icon(Icons.Rounded.PlayArrow, contentDescription = "Reproducir", tint = Color.White)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HomeSongQuickSheet(
    song: SearchResult,
    onMoreOptions: () -> Unit,
    onRemove: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Color(0xFF212121)
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AsyncImage(
                    model = ytThumb(song.thumbnail, 48),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(AppSettings.artworkCornerRadiusDp.dp))
                        .background(Color.DarkGray)
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = song.title,
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = song.artist.ifBlank { "Canción" },
                        color = Color(0xFFB3B3B3),
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            HorizontalDivider(
                modifier = Modifier.padding(vertical = 4.dp),
                color = Color.White.copy(alpha = 0.08f)
            )
            HomeQuickSheetRow(
                icon = Icons.Rounded.MoreVert,
                label = "Más opciones",
                onClick = onMoreOptions
            )
            HomeQuickSheetRow(
                icon = Icons.Rounded.Close,
                label = "Quitar de Inicio",
                onClick = onRemove
            )
        }
    }
}

@Composable
private fun HomeQuickSheetRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(24.dp)
        )
        Spacer(modifier = Modifier.width(20.dp))
        Text(
            text = label,
            color = Color.White,
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium
        )
    }
}

private object HomeStateCache {
    private const val TTL_MS = 30 * 60 * 1000L
    private var key: String? = null
    private var state: HomeUiState? = null
    private var savedAt = 0L

    fun get(k: String): HomeUiState? {
        val s = state ?: return null
        if (key != k || System.currentTimeMillis() - savedAt > TTL_MS) return null
        return s
    }

    fun put(k: String, s: HomeUiState) {
        key = k
        state = s
        savedAt = System.currentTimeMillis()
    }
}
