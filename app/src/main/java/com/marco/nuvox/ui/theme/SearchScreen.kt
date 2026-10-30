package com.marco.nuvox.ui

import androidx.compose.ui.focus.focusRequester
import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import com.marco.nuvox.data.AppSettings
import com.marco.nuvox.data.ArtistsStore
import com.marco.nuvox.data.DownloadStatus
import com.marco.nuvox.data.DownloadsStore
import com.marco.nuvox.data.FollowedArtist
import com.marco.nuvox.data.FollowedPodcast
import com.marco.nuvox.data.MAX_PINNED_ITEMS
import com.marco.nuvox.data.MoodGenreCategory
import com.marco.nuvox.data.MoodGenreSection
import com.marco.nuvox.data.PinResult
import com.marco.nuvox.data.PinnedItem
import com.marco.nuvox.data.PinnedItemType
import com.marco.nuvox.data.PinsStore
import com.marco.nuvox.data.PlaylistsStore
import com.marco.nuvox.data.PodcastDiscovery
import com.marco.nuvox.data.PodcastResult
import com.marco.nuvox.data.PodcastsStore
import com.marco.nuvox.data.RecentSong
import com.marco.nuvox.data.RecentsStore
import com.marco.nuvox.data.SearchResult
import com.marco.nuvox.data.YTMusicApi
import com.marco.nuvox.data.deleteDownload
import com.marco.nuvox.data.downloadSong
import com.marco.nuvox.player.PlaybackQueue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class SearchFilterTab(val label: String) {
    ALL("Todo"),
    SONGS("Canciones"),
    PODCASTS("Podcasts")
}

enum class SongQuickFilter(val label: String) {
    ALL("Todas"),
    SHORT("< 4 min"),
    EXTENDED("+4 min"),
    LIVE_REMIX("En vivo / Remix"),
    CLEAN("Sin expl?cito")
}

private data class HashtagDiscoveryItem(
    val hashtag: String,
    val query: String,
    val fallbackColor: Long,
    val thumbnail: String = ""
)

private val INITIAL_HASHTAG_CARDS = listOf(
    HashtagDiscoveryItem("#pop rock latino", "pop rock latino exitos", 0xFF1D4F91L),
    HashtagDiscoveryItem("#spanish-language\nsoft rock", "rock nacional argentino clasicos", 0xFF3A2A1DL),
    HashtagDiscoveryItem("#rock nacional", "rock argentino soda stereo charly", 0xFF2B3A42L)
)

private data class HubTileCovers(
    val musicCover: String = "",
    val podcastCover: String = "",
    val audiobookCover: String = "",
    val liveSessionCover: String = ""
)

private data class GeneratedMixPreview(
    val playlistName: String,
    val seedSong: SearchResult,
    val tracks: List<SearchResult>
)

private data class LiveSessionPreset(
    val label: String,
    val query: String
)

private val LIVE_SESSION_PRESETS = listOf(
    LiveSessionPreset("Destacados en Vivo", "MTV Unplugged Tiny Desk latino completo"),
    LiveSessionPreset("MTV Unplugged", "MTV Unplugged rock latino completo"),
    LiveSessionPreset("Tiny Desk", "Tiny Desk Concert latin"),
    LiveSessionPreset("Vivo en Argentina", "en vivo Luna Park River Plate recital"),
    LiveSessionPreset("Sesiones Acústicas", "sesion acustica en vivo estudio")
)

private enum class SoundRecognizerMode(val label: String, val hint: String) {
    AMBIENT("Música sonando", "Acercá el celular a la canción: se reconoce la letra que se escucha cantada (no identifica instrumentales)"),
    HUMMING("Cantar o tararear", "Cantá el estribillo o decí parte de la letra para buscarla en Nuvox")
}

// El reconocedor de voz solo entiende un idioma por vez: hay que elegir el de la canción.
private enum class SoundLanguage(val label: String, val tag: String, val lyricsWord: String) {
    ES("Español", "es-AR", "letra"),
    EN("English", "en-US", "lyrics")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(
    initialQuery: String = "",
    onQueryConsumed: () -> Unit = {},
    onSongClick: (List<SearchResult>, Int) -> Unit,
    onArtistClick: (String) -> Unit = {},
    onMoodCategoryClick: (String, String) -> Unit = { _, _ -> },
    onPodcastsClick: () -> Unit = {},
    onPodcastClick: (String) -> Unit = {},
    onNavigateSettings: () -> Unit = {},
    onMusicHubClick: () -> Unit = {},
    onAudiobooksClick: () -> Unit = {},
    onLiveEventsClick: () -> Unit = {}
) {
    val context = LocalContext.current
    AppSettings.init(context)
    val coroutineScope = rememberCoroutineScope()

    val baseBgColor = if (AppSettings.pureBlackAmoled) Color.Black else Color(0xFF121212)
    val accentColor = Color(AppSettings.accentColorHex)
    val maxRecents = AppSettings.maxRecentSongsShown
    val gridColumns = AppSettings.gridColumnsMode.coerceIn(2, 3)

    val isOnline by NetworkMonitor.rememberIsOnline()

    val useSearchCache = initialQuery.isBlank()
    var searchQuery by remember {
        mutableStateOf(if (useSearchCache) SearchStateCache.query else initialQuery)
    }
    var searchResults by remember {
        mutableStateOf<List<SearchResult>>(if (useSearchCache) SearchStateCache.results else emptyList())
    }
    var isLoading by remember { mutableStateOf(false) }

    // Offline: la última búsqueda falló por falta de red (se reintenta sola al volver la conexión)
    var searchFailedOffline by remember { mutableStateOf(false) }
    var searchRetryTick by remember { mutableIntStateOf(0) }
    val retrySearch: () -> Unit = {
        if (!NetworkMonitor.hasInternet(context)) {
            Toast.makeText(context, "Sigues sin conexión", Toast.LENGTH_SHORT).show()
        } else {
            searchRetryTick++
        }
    }

    var selectedFilter by remember {
        mutableStateOf(if (useSearchCache) SearchStateCache.filter else SearchFilterTab.ALL)
    }
    var selectedSongQuickFilter by remember {
        mutableStateOf(SongQuickFilter.ALL)
    }
    var podcastShows by remember {
        mutableStateOf<List<PodcastResult>>(if (useSearchCache) SearchStateCache.shows else emptyList())
    }
    var podcastEpisodes by remember {
        mutableStateOf<List<SearchResult>>(if (useSearchCache) SearchStateCache.episodes else emptyList())
    }
    var skipNextSearch by remember {
        mutableStateOf(
            useSearchCache && SearchStateCache.query.isNotBlank() &&
                (SearchStateCache.results.isNotEmpty() || SearchStateCache.shows.isNotEmpty() ||
                    SearchStateCache.episodes.isNotEmpty())
        )
    }
    var isLoadingPodcasts by remember { mutableStateOf(false) }

    var hashtagCards by remember { mutableStateOf(INITIAL_HASHTAG_CARDS) }
    var hubCovers by remember { mutableStateOf(HubTileCovers()) }

    var showLiveSessionsSheet by remember { mutableStateOf(false) }
    var showSoundRecognizerSheet by remember { mutableStateOf(false) }

    var isSearchActive by remember {
        mutableStateOf(useSearchCache && SearchStateCache.active)
    }
    val focusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current

    val recentSongs by RecentsStore.getRecents(context).collectAsState(initial = emptyList())
    val dismissedRecentIds = remember { mutableStateListOf<String>() }

    // Lista de canciones ocultadas/quitadas por el usuario para que no aparezcan
    val hiddenSongIds = remember { mutableStateListOf<String>() }

    val followedPodcasts by PodcastsStore.getFollowedPodcasts(context).collectAsState(initial = emptyList())
    val followedPodcastIds = remember(followedPodcasts) { followedPodcasts.map { it.browseId }.toSet() }

    val followedArtists by ArtistsStore.getFollowedArtists(context).collectAsState(initial = emptyList())
    val followedNames = remember(followedArtists) { followedArtists.map { it.name.lowercase() }.toSet() }

    val downloads by DownloadsStore.getDownloads(context).collectAsState(initial = emptyList())
    val downloadedIds = remember(downloads) { downloads.map { it.videoId }.toSet() }
    val downloadingIds by DownloadStatus.downloading.collectAsState()

    val pinnedItems by PinsStore.getPins(context).collectAsState(initial = emptyList())

    var songForOptionsSheet by remember { mutableStateOf<SearchResult?>(null) }
    var songForPlaylistDialog by remember { mutableStateOf<SearchResult?>(null) }

    var isGeneratingMix by remember { mutableStateOf(false) }
    var generatedMixPreview by remember { mutableStateOf<GeneratedMixPreview?>(null) }

    var moodSections by remember { mutableStateOf<List<MoodGenreSection>>(emptyList()) }
    var isLoadingMoods by remember { mutableStateOf(true) }
    var moodsLoadedCountry by remember { mutableStateOf<String?>(null) }

    val playSongWithSmartMix: (SearchResult) -> Unit = { clickedSong ->
        focusManager.clearFocus()
        if (!AppSettings.incognitoMode && AppSettings.saveSearchHistory && clickedSong.videoId.isNotBlank()) {
            coroutineScope.launch {
                runCatching {
                    RecentsStore.addRecent(
                        context,
                        RecentSong(
                            videoId = clickedSong.videoId,
                            title = clickedSong.title,
                            artist = clickedSong.artist,
                            thumbnail = clickedSong.thumbnail,
                            playedAt = System.currentTimeMillis()
                        )
                    )
                }
            }
        }
        onSongClick(listOf(clickedSong), 0)
        PlaybackQueue.startMix(clickedSong, coroutineScope)
    }

    val removeUnwantedSong: (SearchResult) -> Unit = { song ->
        if (!hiddenSongIds.contains(song.videoId)) {
            hiddenSongIds.add(song.videoId)
        }
        dismissedRecentIds.add(song.videoId)
        PlaybackQueue.queueFlow.value.indexOfFirst { it.videoId == song.videoId }.let { idx ->
            if (idx >= 0 && idx != PlaybackQueue.currentIndexFlow.value) {
                PlaybackQueue.removeAt(idx)
            }
        }
        Toast.makeText(context, "Quitada: \"${song.title}\"", Toast.LENGTH_SHORT).show()
    }

    val generatePlaylistFromSeed: (SearchResult) -> Unit = { seedSong ->
        if (!isGeneratingMix) {
            isGeneratingMix = true
            Toast.makeText(
                context,
                "Generando playlist a partir de \"${seedSong.title}\"...",
                Toast.LENGTH_SHORT
            ).show()
            coroutineScope.launch {
                try {
                    val related = withContext(Dispatchers.IO) {
                        val primary = YTMusicApi.generatePlaylistFromSong(seedSong, targetSize = 22).drop(1)
                        if (primary.size >= 10) {
                            primary
                        } else {
                            val extra = YTMusicApi.searchSongs("${seedSong.artist} exitos")
                                .filter { it.videoId != seedSong.videoId }
                            (primary + extra).distinctBy { it.videoId }.take(22)
                        }
                    }.filter { it.videoId !in hiddenSongIds }

                    val created = PlaylistsStore.createMixPlaylistFromSong(
                        context = context,
                        seedSong = seedSong,
                        relatedSongs = related
                    )
                    val allMixTracks = (listOf(seedSong) + related).distinctBy { it.videoId }
                    generatedMixPreview = GeneratedMixPreview(
                        playlistName = created.name,
                        seedSong = seedSong,
                        tracks = allMixTracks
                    )
                } catch (e: Exception) {
                    Toast.makeText(
                        context,
                        "No se pudo generar el mix en este momento",
                        Toast.LENGTH_SHORT
                    ).show()
                } finally {
                    isGeneratingMix = false
                }
            }
        }
    }

    val speechRecognizerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val data = result.data
            val matches = data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            if (!matches.isNullOrEmpty()) {
                searchQuery = matches[0]
                isSearchActive = true
            }
        }
    }

    val audioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            showSoundRecognizerSheet = true
        } else {
            Toast.makeText(
                context,
                "Se necesita permiso de micrófono para reconocer canciones",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    val openSoundRecognizer: () -> Unit = {
        val hasAudioPermission = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (hasAudioPermission) {
            showSoundRecognizerSheet = true
        } else {
            audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { }

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            try {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    LaunchedEffect(AppSettings.catalogCountry, isOnline) {
        // Sin red: cortamos el spinner al instante y conservamos lo que ya estuviera cargado.
        if (!NetworkMonitor.hasInternet(context)) {
            isLoadingMoods = false
            return@LaunchedEffect
        }
        // Con red: si ya tenemos las categorías de este país, no recargamos en cada cambio de conexión.
        if (moodSections.isNotEmpty() && moodsLoadedCountry == AppSettings.catalogCountry) {
            isLoadingMoods = false
            return@LaunchedEffect
        }
        isLoadingMoods = true
        try {
            val loadedMoods = withContext(Dispatchers.IO) {
                YTMusicApi.getMoodsAndGenres()
            }
            moodSections = loadedMoods
            if (loadedMoods.isNotEmpty()) moodsLoadedCountry = AppSettings.catalogCountry
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            e.printStackTrace()
        } finally {
            isLoadingMoods = false
        }

        try {
            withContext(Dispatchers.IO) {
                val hashtagsDeferred = async {
                    INITIAL_HASHTAG_CARDS.map { item ->
                        val firstCover = runCatching {
                            YTMusicApi.searchSongs(item.query)
                                .firstOrNull { it.thumbnail.isNotBlank() }
                                ?.thumbnail
                                .orEmpty()
                        }.getOrDefault("")
                        item.copy(thumbnail = firstCover)
                    }
                }

                val audiobookCoverDeferred = async {
                    runCatching {
                        YTMusicApi.searchSongs("audiolibro completo voz humana")
                            .firstOrNull { it.thumbnail.isNotBlank() }
                            ?.thumbnail
                            .orEmpty()
                    }.getOrDefault("")
                }

                val liveSessionCoverDeferred = async {
                    runCatching {
                        YTMusicApi.searchSongs("MTV Unplugged Soda Stereo Charly")
                            .firstOrNull { it.thumbnail.isNotBlank() }
                            ?.thumbnail
                            .orEmpty()
                    }.getOrDefault("")
                }

                val podcastCoverDeferred = async {
                    runCatching {
                        ArgentinaPodcastFilter
                            .only(PodcastDiscovery.searchPodcasts("podcast argentino"), "portada-tarjeta")
                            .firstOrNull { it.thumbnail.isNotBlank() }
                            ?.thumbnail
                            .orEmpty()
                    }.getOrDefault("")
                }

                val updatedHashtags = hashtagsDeferred.await()
                hashtagCards = updatedHashtags

                val musicThumb = updatedHashtags.firstOrNull { it.thumbnail.isNotBlank() }?.thumbnail.orEmpty()
                val podcastThumb = podcastCoverDeferred.await().ifBlank {
                    updatedHashtags.getOrNull(1)?.thumbnail.orEmpty()
                }
                val audiobookThumb = audiobookCoverDeferred.await()
                val liveThumb = liveSessionCoverDeferred.await()

                hubCovers = HubTileCovers(
                    musicCover = musicThumb,
                    podcastCover = podcastThumb,
                    audiobookCover = audiobookThumb,
                    liveSessionCover = liveThumb
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    LaunchedEffect(initialQuery) {
        if (initialQuery.isNotEmpty()) {
            searchQuery = initialQuery
            isSearchActive = true
            onQueryConsumed()
        }
    }

    // Al volver la conexión, reintentamos solos la búsqueda que había fallado por falta de red.
    LaunchedEffect(isOnline) {
        if (isOnline && searchFailedOffline && searchQuery.isNotBlank()) searchRetryTick++
    }

    LaunchedEffect(searchQuery, selectedFilter, searchRetryTick) {
        if (skipNextSearch) {
            skipNextSearch = false
            return@LaunchedEffect
        }
        if (searchQuery.isBlank()) {
            searchResults = emptyList()
            podcastShows = emptyList()
            podcastEpisodes = emptyList()
            searchFailedOffline = false
            return@LaunchedEffect
        }

        // Sin red: nada de spinner infinito. Toast rápido (una sola vez) + estado visual en pantalla.
        if (!NetworkMonitor.hasInternet(context)) {
            isLoading = false
            isLoadingPodcasts = false
            searchResults = emptyList()
            podcastShows = emptyList()
            podcastEpisodes = emptyList()
            if (!searchFailedOffline) {
                Toast.makeText(context, "Sin conexión", Toast.LENGTH_SHORT).show()
            }
            searchFailedOffline = true
            return@LaunchedEffect
        }
        searchFailedOffline = false

        if (selectedFilter == SearchFilterTab.PODCASTS) {
            isLoadingPodcasts = true
            delay(350)
            try {
                val res = withContext(Dispatchers.IO) {
                    PodcastDiscovery.searchPodcastsAndEpisodes(searchQuery)
                }
                podcastShows = res.shows
                podcastEpisodes = res.episodes
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                e.printStackTrace()
                podcastShows = emptyList()
                podcastEpisodes = emptyList()
                if (NetworkMonitor.isNetworkError(e)) {
                    searchFailedOffline = true
                    Toast.makeText(context, "Sin conexión", Toast.LENGTH_SHORT).show()
                }
            } finally {
                isLoadingPodcasts = false
            }
        } else {
            isLoading = true
            delay(350)

            try {
                val results = withContext(Dispatchers.IO) {
                    YTMusicApi.searchSongs(searchQuery)
                }
                searchResults = results.distinctBy { it.videoId }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                e.printStackTrace()
                searchResults = emptyList()
                if (NetworkMonitor.isNetworkError(e)) {
                    searchFailedOffline = true
                    Toast.makeText(context, "Sin conexión", Toast.LENGTH_SHORT).show()
                }
            } finally {
                isLoading = false
            }
        }
    }

    BackHandler(enabled = isSearchActive) {
        isSearchActive = false
        searchQuery = ""
        focusManager.clearFocus()
    }

    SideEffect {
        SearchStateCache.query = searchQuery
        SearchStateCache.filter = selectedFilter
        SearchStateCache.results = searchResults
        SearchStateCache.shows = podcastShows
        SearchStateCache.episodes = podcastEpisodes
        SearchStateCache.active = isSearchActive
    }

    val visibleSearchResults = remember(searchResults, hiddenSongIds.size, selectedSongQuickFilter) {
        val base = searchResults.filter { it.videoId !in hiddenSongIds }
        when (selectedSongQuickFilter) {
            SongQuickFilter.ALL -> base
            SongQuickFilter.SHORT -> base.filter { it.duration in 1..239 }
            SongQuickFilter.EXTENDED -> base.filter { it.duration >= 240 }
            SongQuickFilter.LIVE_REMIX -> base.filter {
                Regex("(?i)\\b(live|en vivo|remix|session|ac[u?]stic|unplugged)\\b")
                    .containsMatchIn("${it.title} ${it.artist}")
            }
            SongQuickFilter.CLEAN -> base.filter { !it.isExplicit }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(baseBgColor)
            .statusBarsPadding()
    ) {
        if (!isSearchActive) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(top = 12.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Buscar",
                    color = Color.White,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier.weight(1f)
                )
                AccountMenuButton(onNavigateSettings = onNavigateSettings)
            }
        }

        NuvoxSearchBar(
            query = searchQuery,
            onQueryChange = {
                searchQuery = it
                isSearchActive = true
            },
            isActive = isSearchActive,
            focusRequester = focusRequester,
            onActiveChange = { active ->
                if (active) isSearchActive = true
            },
            onBackClick = {
                isSearchActive = false
                searchQuery = ""
                focusManager.clearFocus()
            },
            onMicClick = {
                try {
                    val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                        val voiceTag = if (AppSettings.voiceLanguageCode == "EN") "en-US" else "es-AR"
                        putExtra(RecognizerIntent.EXTRA_LANGUAGE, voiceTag)
                        putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, voiceTag)
                        putExtra("android.speech.extra.EXTRA_ADDITIONAL_LANGUAGES", arrayOf(voiceTag))
                        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                        putExtra(
                            RecognizerIntent.EXTRA_PROMPT,
                            if (AppSettings.voiceLanguageCode == "EN") "Speak or sing to search music..."
                            else "Hablá para buscar música..."
                        )
                    }
                    speechRecognizerLauncher.launch(intent)
                } catch (e: Exception) {
                    Toast.makeText(context, "Reconocimiento de voz no disponible", Toast.LENGTH_SHORT).show()
                }
            },
            onAudioSearchClick = openSoundRecognizer
        )

        if (isSearchActive || searchQuery.isNotBlank()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SearchFilterTab.entries.forEach { tab ->
                    val selected = selectedFilter == tab
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(if (selected) accentColor else Color(0xFF2A2A2A))
                            .clickable {
                                if (tab == SearchFilterTab.PODCASTS && searchQuery.isBlank()) {
                                    onPodcastsClick()
                                } else {
                                    selectedFilter = tab
                                }
                            }
                            .padding(horizontal = 16.dp, vertical = 7.dp)
                    ) {
                        Text(
                            text = tab.label,
                            color = if (selected) Color.Black else Color.White,
                            fontSize = 13.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                        )
                    }
                }
            }
            if (selectedFilter != SearchFilterTab.PODCASTS && searchQuery.isNotBlank() && searchResults.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SongQuickFilter.entries.forEach { qf ->
                        val active = selectedSongQuickFilter == qf
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(if (active) accentColor.copy(alpha = 0.22f) else Color(0xFF1E1E1E))
                                .border(
                                    width = 1.dp,
                                    color = if (active) accentColor else Color(0xFF333333),
                                    shape = RoundedCornerShape(50)
                                )
                                .clickable { selectedSongQuickFilter = qf }
                                .padding(horizontal = 12.dp, vertical = 5.dp)
                        ) {
                            Text(
                                text = qf.label,
                                color = if (active) accentColor else Color.LightGray,
                                fontSize = 12.sp,
                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal
                            )
                        }
                    }
                }
            }
        }

        if (searchQuery.isBlank()) {
            val uniqueRecentSongs = remember(
                recentSongs,
                dismissedRecentIds.size,
                hiddenSongIds.size,
                maxRecents,
                AppSettings.saveSearchHistory
            ) {
                if (!AppSettings.saveSearchHistory) {
                    emptyList()
                } else {
                    recentSongs
                        .filter {
                            it.videoId.isNotBlank() &&
                                    it.videoId !in dismissedRecentIds &&
                                    it.videoId !in hiddenSongIds
                        }
                        .distinctBy { it.videoId }
                        .take(maxRecents)
                }
            }
            val recentSearchList = remember(uniqueRecentSongs) {
                uniqueRecentSongs.map {
                    SearchResult(
                        videoId = it.videoId,
                        title = it.title,
                        artist = it.artist,
                        duration = 0,
                        thumbnail = it.thumbnail,
                        views = "",
                        durationText = "",
                        publishedTime = ""
                    )
                }
            }

            val allCategoryRows = remember(moodSections, gridColumns) {
                moodSections.flatMap { it.categories }.chunked(gridColumns)
            }

            LazyColumn(
                contentPadding = PaddingValues(bottom = 140.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                item(key = "spotify_top_4_hubs") {
                    Spacer(modifier = Modifier.height(8.dp))
                    SpotifyTopFourHubsGrid(
                        covers = hubCovers,
                        onMusicClick = onMusicHubClick,
                        onPodcastsClick = onPodcastsClick,
                        onAudiobooksClick = onAudiobooksClick,
                        onLiveSessionsClick = { showLiveSessionsSheet = true }
                    )
                }

                item(key = "discover_hashtags_section") {
                    Text(
                        text = "Descubre algo nuevo para ti",
                        color = Color.White,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 22.dp, bottom = 12.dp)
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        hashtagCards.forEach { card ->
                            SpotifyVerticalHashtagCard(
                                item = card,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    coroutineScope.launch {
                                        val tracks = withContext(Dispatchers.IO) {
                                            try { YTMusicApi.searchSongs(card.query) } catch (e: Exception) { emptyList() }
                                        }.filter { it.videoId !in hiddenSongIds }
                                        if (tracks.isNotEmpty()) {
                                            onSongClick(tracks, 0)
                                        } else {
                                            searchQuery = card.query
                                            isSearchActive = true
                                        }
                                    }
                                }
                            )
                        }
                    }
                }

                item(key = "explore_all_header") {
                    Text(
                        text = "Explorar todo",
                        color = Color.White,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 12.dp)
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        SpotifyQuickBrowseTile(
                            title = "Creado\npara ti",
                            subtitle = "Mixes",
                            bgColor = Color(0xFF8D67AB),
                            coverUrl = hubCovers.musicCover,
                            icon = Icons.Rounded.MusicNote,
                            onClick = onMusicHubClick,
                            modifier = Modifier.weight(1f)
                        )
                        SpotifyQuickBrowseTile(
                            title = "Sesiones\nUnplugged",
                            subtitle = "En vivo",
                            bgColor = Color(0xFF148A08),
                            coverUrl = hubCovers.liveSessionCover,
                            icon = Icons.Rounded.AutoAwesome,
                            onClick = { showLiveSessionsSheet = true },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                }

                if (isLoadingMoods) {
                    item(key = "moods_loading") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 32.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(color = accentColor)
                        }
                    }
                } else if (allCategoryRows.isEmpty() && !isOnline) {
                    item(key = "moods_offline") {
                        OfflineSearchState(
                            message = "No podemos cargar los géneros y estados de ánimo sin conexión.",
                            onRetry = {
                                if (!NetworkMonitor.hasInternet(context)) {
                                    Toast.makeText(context, "Sigues sin conexión", Toast.LENGTH_SHORT).show()
                                }
                            }
                        )
                    }
                } else if (allCategoryRows.isNotEmpty()) {
                    itemsIndexed(
                        items = allCategoryRows,
                        key = { rowIndex, _ -> "mood_row_$rowIndex" }
                    ) { _, rowCategories ->
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 6.dp)
                        ) {
                            rowCategories.forEach { category ->
                                Box(modifier = Modifier.weight(1f)) {
                                    MoodGenreCard(
                                        category = category,
                                        onClick = {
                                            onMoodCategoryClick(category.title, category.params)
                                        }
                                    )
                                }
                            }
                            val missing = gridColumns - rowCategories.size
                            repeat(missing) {
                                Box(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }

                if (recentSearchList.isNotEmpty()) {
                    item(key = "recents_header") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Recientes (${recentSearchList.size})",
                                color = Color.White,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                TextButton(onClick = { onSongClick(recentSearchList, 0) }) {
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
                                TextButton(onClick = {
                                    var addedCount = 0
                                    recentSearchList.forEach { if (PlaybackQueue.appendToQueue(it)) addedCount++ }
                                    Toast.makeText(context, "Se agregaron $addedCount canciones a la cola", Toast.LENGTH_SHORT).show()
                                }) {
                                    Icon(
                                        imageVector = Icons.Rounded.QueueMusic,
                                        contentDescription = "A la cola",
                                        tint = Color.LightGray,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = "A la cola",
                                        color = Color.LightGray,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        coroutineScope.launch {
                                            runCatching { RecentsStore.clearRecents(context) }
                                            dismissedRecentIds.clear()
                                            Toast.makeText(context, "Historial reciente limpiado", Toast.LENGTH_SHORT).show()
                                        }
                                    },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Delete,
                                        contentDescription = "Limpiar recientes",
                                        tint = Color.Gray,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                    itemsIndexed(
                        items = recentSearchList,
                        key = { index, s -> "recent_${index}_${s.videoId}" }
                    ) { _, song ->
                        RecentSearchItemRow(
                            song = song,
                            onClick = { playSongWithSmartMix(song) },
                            onAddClick = { songForPlaylistDialog = song },
                            onRemoveClick = { removeUnwantedSong(song) }
                        )
                    }
                }
            }
        } else {
            // --- CON BÚSQUEDA ACTIVA ---
            if (selectedFilter == SearchFilterTab.PODCASTS) {
                val visibleEpisodes = remember(podcastEpisodes, hiddenSongIds.size) {
                    podcastEpisodes.filter { it.videoId !in hiddenSongIds }
                }
                if (isLoadingPodcasts) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = accentColor)
                    }
                } else if (searchFailedOffline && podcastShows.isEmpty() && visibleEpisodes.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        OfflineSearchState(onRetry = retrySearch)
                    }
                } else if (podcastShows.isEmpty() && visibleEpisodes.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 32.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "No se encontraron podcasts ni episodios para \"$searchQuery\"",
                            color = Color.Gray,
                            fontSize = 14.sp
                        )
                    }
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(bottom = 140.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        if (podcastShows.isNotEmpty()) {
                            item(key = "shows_header") {
                                Text(
                                    text = "Programas",
                                    color = Color.White,
                                    fontSize = 19.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 12.dp)
                                )
                            }
                            item(key = "shows_row") {
                                LazyRow(
                                    contentPadding = PaddingValues(horizontal = 16.dp),
                                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                                ) {
                                    itemsIndexed(
                                        items = podcastShows,
                                        key = { idx, show -> "show_${idx}_${show.browseId}" }
                                    ) { _, show ->
                                        val isFollowing = followedPodcastIds.contains(show.browseId)
                                        PodcastSearchShowCard(
                                            show = show,
                                            isFollowing = isFollowing,
                                            onClick = { onPodcastClick(show.browseId) },
                                            onToggleFollow = {
                                                coroutineScope.launch {
                                                    PodcastsStore.toggleFollow(
                                                        context,
                                                        FollowedPodcast(
                                                            browseId = show.browseId,
                                                            title = show.title,
                                                            subtitle = show.subtitle,
                                                            thumbnail = show.thumbnail,
                                                            followedAt = System.currentTimeMillis()
                                                        )
                                                    )
                                                }
                                            }
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.height(16.dp))
                            }
                        }

                        if (visibleEpisodes.isNotEmpty()) {
                            item(key = "episodes_header") {
                                Text(
                                    text = "Episodios",
                                    color = Color.White,
                                    fontSize = 19.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 8.dp)
                                )
                            }
                            itemsIndexed(
                                items = visibleEpisodes,
                                key = { index, ep -> "ep_${index}_${ep.videoId}" }
                            ) { index, ep ->
                                PodcastEpisodeSearchRow(
                                    episode = ep,
                                    onPlayClick = {
                                        focusManager.clearFocus()
                                        onSongClick(visibleEpisodes, index)
                                    },
                                    onRemoveClick = { removeUnwantedSong(ep) },
                                    onMoreClick = { songForOptionsSheet = ep }
                                )
                            }
                        }
                    }
                }
            } else {
                if (isLoading) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = accentColor)
                    }
                } else if (searchFailedOffline && visibleSearchResults.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        OfflineSearchState(onRetry = retrySearch)
                    }
                } else if (visibleSearchResults.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 32.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "No se encontraron canciones para \"$searchQuery\"",
                            color = Color.Gray,
                            fontSize = 14.sp
                        )
                    }
                } else {
                    val topSong = visibleSearchResults.first()
                    val fastListSongs = visibleSearchResults.drop(1).take(6)
                    val remainingPairs = visibleSearchResults.drop(7).chunked(gridColumns)

                    LazyColumn(
                        contentPadding = PaddingValues(bottom = 140.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        item(key = "top_result_card") {
                            Text(
                                text = "Mejor resultado",
                                color = Color.White,
                                fontSize = 19.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 10.dp)
                            )
                            SpotifyTopSongResultCard(
                                song = topSong,
                                isFollowingArtist = followedNames.contains(topSong.artist.lowercase()),
                                onPlayClick = { playSongWithSmartMix(topSong) },
                                onGeneratePlaylistClick = { generatePlaylistFromSeed(topSong) },
                                onToggleFollowArtist = {
                                    coroutineScope.launch {
                                        ArtistsStore.toggleFollow(
                                            context,
                                            FollowedArtist(
                                                name = topSong.artist,
                                                thumbnail = topSong.thumbnail,
                                                followedAt = System.currentTimeMillis()
                                            )
                                        )
                                    }
                                },
                                onArtistClick = { onArtistClick(topSong.artist) },
                                onRemoveClick = { removeUnwantedSong(topSong) },
                                onMoreClick = { songForOptionsSheet = topSong }
                            )
                        }

                        if (fastListSongs.isNotEmpty()) {
                            item(key = "songs_list_header") {
                                Text(
                                    text = "Canciones",
                                    color = Color.White,
                                    fontSize = 19.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 6.dp)
                                )
                            }
                            itemsIndexed(
                                items = fastListSongs,
                                key = { idx, s -> "fast_song_${idx}_${s.videoId}" }
                            ) { _, song ->
                                SpotifyFastSongRow(
                                    song = song,
                                    onClick = { playSongWithSmartMix(song) },
                                    onGenerateMixClick = { generatePlaylistFromSeed(song) },
                                    onAddToPlaylistClick = { songForPlaylistDialog = song },
                                    onRemoveClick = { removeUnwantedSong(song) },
                                    onMoreClick = { songForOptionsSheet = song }
                                )
                            }
                        }

                        if (remainingPairs.isNotEmpty()) {
                            item(key = "more_songs_header") {
                                Text(
                                    text = "Más resultados relacionados",
                                    color = Color.White,
                                    fontSize = 19.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 10.dp)
                                )
                            }
                            itemsIndexed(
                                items = remainingPairs,
                                key = { rIdx, _ -> "grid_pair_$rIdx" }
                            ) { _, pair ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 8.dp),
                                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                                ) {
                                    pair.forEach { song ->
                                        Box(modifier = Modifier.weight(1f)) {
                                            ResponsiveSongCard(
                                                song = song,
                                                isFollowingArtist = followedNames.contains(song.artist.lowercase()),
                                                onClick = { playSongWithSmartMix(song) },
                                                onToggleFollowArtist = {
                                                    coroutineScope.launch {
                                                        ArtistsStore.toggleFollow(
                                                            context,
                                                            FollowedArtist(
                                                                name = song.artist,
                                                                thumbnail = song.thumbnail,
                                                                followedAt = System.currentTimeMillis()
                                                            )
                                                        )
                                                    }
                                                },
                                                onArtistClick = { onArtistClick(song.artist) },
                                                onRemoveClick = { removeUnwantedSong(song) },
                                                onMoreClick = { songForOptionsSheet = song }
                                            )
                                        }
                                    }
                                    val missing = gridColumns - pair.size
                                    repeat(missing) {
                                        Spacer(modifier = Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Hoja del Reconocedor Musical 100% interno (NUNCA abre el navegador ni YouTube Music externo)
    if (showSoundRecognizerSheet) {
        NuvoxSoundRecognizerSheet(
            hiddenSongIds = hiddenSongIds,
            onPlayDetectedSong = { song ->
                showSoundRecognizerSheet = false
                playSongWithSmartMix(song)
            },
            onRemoveSong = { song ->
                removeUnwantedSong(song)
            },
            onApplySearchQuery = { recognizedQuery ->
                showSoundRecognizerSheet = false
                searchQuery = recognizedQuery
                selectedFilter = SearchFilterTab.ALL
                isSearchActive = true
            },
            onSystemSpeechFallback = {
                showSoundRecognizerSheet = false
                runCatching {
                    speechRecognizerLauncher.launch(
                        Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                            val voiceTag = if (AppSettings.voiceLanguageCode == "EN") "en-US" else "es-AR"
                            putExtra(RecognizerIntent.EXTRA_LANGUAGE, voiceTag)
                            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, voiceTag)
                            putExtra("android.speech.extra.EXTRA_ADDITIONAL_LANGUAGES", arrayOf(voiceTag))
                            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                            putExtra(
                                RecognizerIntent.EXTRA_PROMPT,
                                if (AppSettings.voiceLanguageCode == "EN") "Sing or say part of the lyrics"
                                else "Cantá o decí parte de la letra"
                            )
                        }
                    )
                }.onFailure {
                    Toast.makeText(
                        context,
                        "Este celular no tiene reconocimiento de voz instalado",
                        Toast.LENGTH_LONG
                    ).show()
                }
            },
            onDismiss = { showSoundRecognizerSheet = false }
        )
    }

    if (showLiveSessionsSheet) {
        LiveSessionsDiscoverySheet(
            hiddenSongIds = hiddenSongIds,
            onPlaySession = { tracks, idx ->
                showLiveSessionsSheet = false
                onSongClick(tracks, idx)
            },
            onRemoveSession = { session ->
                removeUnwantedSong(session)
            },
            onCreateMixFromSession = { seed ->
                showLiveSessionsSheet = false
                generatePlaylistFromSeed(seed)
            },
            onOpenClassicLiveEvents = {
                showLiveSessionsSheet = false
                onLiveEventsClick()
            },
            onDismiss = { showLiveSessionsSheet = false }
        )
    }

    generatedMixPreview?.let { preview ->
        val filteredTracks = preview.tracks.filter { it.videoId !in hiddenSongIds }
        GeneratedMixPreviewSheet(
            preview = preview.copy(tracks = filteredTracks),
            onPlayAll = {
                generatedMixPreview = null
                focusManager.clearFocus()
                if (filteredTracks.isNotEmpty()) {
                    onSongClick(filteredTracks, 0)
                }
            },
            onTrackClick = { idx ->
                generatedMixPreview = null
                focusManager.clearFocus()
                if (idx in filteredTracks.indices) {
                    onSongClick(filteredTracks, idx)
                }
            },
            onRemoveTrack = { track ->
                removeUnwantedSong(track)
            },
            onDismiss = { generatedMixPreview = null }
        )
    }

    songForOptionsSheet?.let { song ->
        SongOptionsSheet(
            target = OptionsTarget.Song(title = song.title, artist = song.artist, thumbnail = song.thumbnail),
            isDownloaded = downloadedIds.contains(song.videoId),
            isDownloading = downloadingIds.contains(song.videoId),
            isPinned = PinsStore.isPinned(pinnedItems, song.videoId, PinnedItemType.SONG),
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
                        Toast.makeText(
                            context,
                            "Ya tenés $MAX_PINNED_ITEMS elementos pineados. Despiná alguno para agregar otro.",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            },
            onAddToPlaylist = {
                songForOptionsSheet = null
                songForPlaylistDialog = song
            },
            onDownloadToggle = {
                val toDelete = downloads.find { it.videoId == song.videoId }
                coroutineScope.launch {
                    if (toDelete != null) {
                        deleteDownload(context, toDelete)
                    } else {
                        downloadSong(context, song)
                    }
                }
                songForOptionsSheet = null
            },
            onPlayNext = {
                PlaybackQueue.insertNext(song)
                songForOptionsSheet = null
            },
            onAddToQueue = {
                PlaybackQueue.appendToQueue(song)
                songForOptionsSheet = null
            },
            onShare = {
                shareSong(context, song)
                songForOptionsSheet = null
            },
            onStartMix = {
                playSongWithSmartMix(song)
                songForOptionsSheet = null
            },
            onCreatePlaylistFromSong = {
                val targetSong = song
                songForOptionsSheet = null
                generatePlaylistFromSeed(targetSong)
            },
            onPinToShortcut = {
                pinSongShortcut(context, song)
                songForOptionsSheet = null
            },
            onDismiss = { songForOptionsSheet = null }
        )
    }

    songForPlaylistDialog?.let { song ->
        AddToPlaylistDialog(songs = listOf(song), onDismiss = { songForPlaylistDialog = null })
    }
}

@SuppressLint("MissingPermission")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NuvoxSoundRecognizerSheet(
    hiddenSongIds: List<String>,
    onPlayDetectedSong: (SearchResult) -> Unit,
    onRemoveSong: (SearchResult) -> Unit,
    onApplySearchQuery: (String) -> Unit,
    onSystemSpeechFallback: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val accentColor = Color(AppSettings.accentColorHex)

    var mode by remember { mutableStateOf(SoundRecognizerMode.AMBIENT) }
    var language by remember { mutableStateOf(if (AppSettings.voiceLanguageCode == "EN") SoundLanguage.EN else SoundLanguage.ES) }
    LaunchedEffect(language) { AppSettings.updateVoiceLanguageCode(language.name) }
    var isListening by remember { mutableStateOf(true) }
    var isSearchingMatches by remember { mutableStateOf(false) }
    var statusText by remember { mutableStateOf("Escuchando...") }
    var liveTranscript by remember { mutableStateOf("") }
    var manualHint by remember { mutableStateOf("") }
    var estimatedBpm by remember { mutableIntStateOf(0) }
    var matchedSongs by remember { mutableStateOf<List<SearchResult>>(emptyList()) }

    val waveBars = remember { mutableStateListOf(0.25f, 0.45f, 0.7f, 0.35f, 0.85f, 0.55f, 0.4f, 0.75f, 0.3f) }

    val visibleMatchedSongs = remember(matchedSongs, hiddenSongIds.size) {
        matchedSongs.filter { it.videoId !in hiddenSongIds }
    }

    val runMatchQuery: (String) -> Unit = { rawQuery ->
        val cleaned = rawQuery.trim()
        if (cleaned.isNotBlank()) {
            isListening = false
            isSearchingMatches = true
            statusText = "Buscando en Nuvox: \"$cleaned\"..."
            coroutineScope.launch {
                val found = withContext(Dispatchers.IO) {
                    runCatching {
                        val plain = YTMusicApi.searchSongs(cleaned)
                        val withLyrics = YTMusicApi.searchSongs("$cleaned ${language.lyricsWord}")
                        (plain + withLyrics)
                            .distinctBy { it.videoId }
                            .filter { it.videoId !in hiddenSongIds }
                            .take(6)
                    }.getOrDefault(emptyList())
                }
                matchedSongs = found
                isSearchingMatches = false
                statusText = if (found.isNotEmpty()) {
                    "¡Canción encontrada en Nuvox! Tocá para reproducir"
                } else {
                    "No encontramos esa letra exacta. Probá cantando otra frase o escribí una pista abajo."
                }
            }
        }
    }

    // SpeechRecognizer 100% interno en Nuvox (sin abrir actividades ni navegadores externos)
    DisposableEffect(isListening, mode, language) {
        var speechRecognizer: SpeechRecognizer? = null
        if (isListening && !SpeechRecognizer.isRecognitionAvailable(context)) {
            isListening = false
            statusText = "El reconocedor interno no está disponible. Abriendo el de voz del sistema..."
            onSystemSpeechFallback()
        }
        if (isListening && SpeechRecognizer.isRecognitionAvailable(context)) {
            runCatching {
                speechRecognizer = SpeechRecognizer.createSpeechRecognizer(context).apply {
                    setRecognitionListener(object : RecognitionListener {
                        override fun onReadyForSpeech(params: Bundle?) {
                            statusText = if (mode == SoundRecognizerMode.AMBIENT) {
                                if (language == SoundLanguage.EN) "Listening for English lyrics..."
                                else "Escuchando música o letra cercana..."
                            } else {
                                if (language == SoundLanguage.EN) "Sing or say part of the song in English..."
                                else "Cantá, tarareá o decí una parte de la canción..."
                            }
                        }

                        override fun onBeginningOfSpeech() {}

                        override fun onRmsChanged(rmsdB: Float) {
                            val normalized = ((rmsdB + 2f) / 12f).coerceIn(0.15f, 1f)
                            for (i in waveBars.indices) {
                                val factor = ((i * 37 + System.currentTimeMillis() / 90) % 10) / 10f
                                waveBars[i] = (normalized * 0.65f + factor * 0.35f).coerceIn(0.15f, 1f)
                            }
                        }

                        override fun onBufferReceived(buffer: ByteArray?) {}

                        override fun onEndOfSpeech() {
                            statusText = "Procesando..."
                        }

                        override fun onError(error: Int) {
                            if (liveTranscript.isNotBlank()) {
                                runMatchQuery(liveTranscript)
                                return
                            }
                            isListening = false
                            statusText = when (error) {
                                SpeechRecognizer.ERROR_NO_MATCH,
                                SpeechRecognizer.ERROR_SPEECH_TIMEOUT ->
                                    "No se detectó letra clara. Acercá el celular o cantá más fuerte y tocá el círculo para reintentar."
                                SpeechRecognizer.ERROR_NETWORK,
                                SpeechRecognizer.ERROR_NETWORK_TIMEOUT,
                                SpeechRecognizer.ERROR_SERVER ->
                                    "Sin conexión con el reconocedor de voz de Google. Revisá internet y reintentá."
                                SpeechRecognizer.ERROR_RECOGNIZER_BUSY ->
                                    "El reconocedor de voz está ocupado. Esperá un segundo y reintentá."
                                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ->
                                    "Falta el permiso de micrófono."
                                SpeechRecognizer.ERROR_AUDIO ->
                                    "No se pudo usar el micrófono. Cerrá otras apps que lo usen y reintentá."
                                else ->
                                    "No se pudo reconocer (código $error). Tocá el círculo para reintentar o escribí una pista."
                            }
                        }

                        override fun onResults(results: Bundle?) {
                            val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            val best = matches?.firstOrNull { it.isNotBlank() }.orEmpty()
                            if (best.isNotBlank()) {
                                liveTranscript = best
                                runMatchQuery(best)
                            } else {
                                isListening = false
                                statusText = "No se entendió nada. Tocá el círculo para reintentar."
                            }
                        }

                        override fun onPartialResults(partialResults: Bundle?) {
                            val partial = partialResults
                                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                                ?.firstOrNull()
                                .orEmpty()
                            if (partial.isNotBlank()) {
                                liveTranscript = partial
                                statusText = "Procesando..."
                            }
                        }

                        override fun onEvent(eventType: Int, params: Bundle?) {}
                    })

                    val recognizerIntent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                        putExtra(RecognizerIntent.EXTRA_LANGUAGE, language.tag)
                        putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, language.tag)
                        putExtra("android.speech.extra.EXTRA_ADDITIONAL_LANGUAGES", arrayOf(language.tag))
                        putExtra(RecognizerIntent.EXTRA_ONLY_RETURN_LANGUAGE_PREFERENCE, true)
                        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                        putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                        putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
                        putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1200L)
                        putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1000L)
                    }
                    startListening(recognizerIntent)
                }
            }
        }

        onDispose {
            runCatching {
                speechRecognizer?.stopListening()
                speechRecognizer?.destroy()
            }
        }
    }

    // Atajo de velocidad: si ya hay texto detectado y no cambia durante un instante,
    // se busca de una vez en lugar de esperar a que el reconocedor cierre solo.
    LaunchedEffect(liveTranscript, isListening) {
        if (!isListening) return@LaunchedEffect
        val words = liveTranscript.trim().split(Regex("\\s+")).count { it.isNotBlank() }
        val minWords = if (language == SoundLanguage.EN) 6 else 8
        if (words >= minWords) {
            delay(if (words >= 11) 500L else 1300L)
            runMatchQuery(liveTranscript)
        }
    }

    val pulseTransition = rememberInfiniteTransition(label = "shazam_pulse")
    val ringScale by pulseTransition.animateFloat(
        initialValue = 0.92f,
        targetValue = 1.18f,
        animationSpec = infiniteRepeatable(
            animation = tween(900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "ring_scale"
    )

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF151515)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 26.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(50))
                    .background(Color(0xFF242424))
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                SoundRecognizerMode.entries.forEach { item ->
                    val selected = mode == item
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(50))
                            .background(if (selected) accentColor else Color.Transparent)
                            .clickable {
                                mode = item
                                matchedSongs = emptyList()
                                liveTranscript = ""
                                isListening = true
                            }
                            .padding(vertical = 9.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = item.label,
                            color = if (selected) Color.Black else Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Idioma de la canción:", color = Color(0xFFA7A7A7), fontSize = 12.sp)
                SoundLanguage.entries.forEach { lang ->
                    val selected = language == lang
                    Text(
                        text = lang.label,
                        color = if (selected) Color.Black else Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(if (selected) accentColor else Color(0xFF242424))
                            .clickable {
                                language = lang
                                matchedSongs = emptyList()
                                liveTranscript = ""
                                isListening = true
                            }
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(136.dp)
            ) {
                if (isListening) {
                    Box(
                        modifier = Modifier
                            .size(132.dp)
                            .scale(ringScale)
                            .clip(CircleShape)
                            .background(accentColor.copy(alpha = 0.16f))
                            .border(2.dp, accentColor.copy(alpha = 0.45f), CircleShape)
                    )
                }

                Box(
                    modifier = Modifier
                        .size(96.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.linearGradient(
                                colors = listOf(accentColor, accentColor.copy(alpha = 0.75f))
                            )
                        )
                        .clickable {
                            if (isListening) {
                                if (liveTranscript.isNotBlank()) {
                                    runMatchQuery(liveTranscript)
                                } else {
                                    isListening = false
                                    statusText = "Escucha en pausa. Tocá para volver a escuchar."
                                }
                            } else {
                                matchedSongs = emptyList()
                                liveTranscript = ""
                                isListening = true
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isListening) Icons.Rounded.GraphicEq else Icons.Rounded.Refresh,
                        contentDescription = "Reconocer",
                        tint = Color.Black,
                        modifier = Modifier.size(44.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            if (isListening) {
                Row(
                    modifier = Modifier
                        .height(34.dp)
                        .fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    waveBars.forEach { level ->
                        Box(
                            modifier = Modifier
                                .padding(horizontal = 3.dp)
                                .width(6.dp)
                                .fillMaxHeight(level.coerceIn(0.18f, 1f))
                                .clip(RoundedCornerShape(50))
                                .background(accentColor)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
            }

            Text(
                text = statusText,
                color = Color.White,
                fontSize = 17.sp,
                fontWeight = FontWeight.ExtraBold,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(4.dp))

            Text(
                text = if (liveTranscript.isNotBlank()) {
                    "Detectado: \"$liveTranscript\""
                } else if (estimatedBpm > 0 && mode == SoundRecognizerMode.HUMMING) {
                    "${mode.hint} • Pulso estimado: ~$estimatedBpm BPM"
                } else {
                    mode.hint
                },
                color = if (liveTranscript.isNotBlank()) accentColor else Color(0xFFA7A7A7),
                fontSize = 13.sp,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(14.dp))

            // Buscador interno asistido: NUNCA abre navegador ni sale de Nuvox
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = manualHint,
                    onValueChange = { manualHint = it },
                    placeholder = {
                        Text(
                            text = if (language == SoundLanguage.EN) "Type a phrase or chorus in English..."
                            else "Escribí una frase o coro que recuerdes...",
                            color = Color.Gray,
                            fontSize = 13.sp
                        )
                    },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = accentColor,
                        unfocusedBorderColor = Color(0xFF333333),
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        cursorColor = accentColor
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f)
                )

                Button(
                    onClick = {
                        val queryToUse = manualHint.trim().ifBlank { liveTranscript.trim() }
                        if (queryToUse.isNotBlank()) {
                            runMatchQuery(queryToUse)
                        } else {
                            isListening = true
                            statusText = "Escuchando... Cantá una frase o escribí una palabra clave."
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = accentColor,
                        contentColor = Color.Black
                    ),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("Buscar", fontWeight = FontWeight.ExtraBold, fontSize = 13.sp)
                }
            }

            if (isSearchingMatches || (isListening && liveTranscript.isNotBlank())) {
                Spacer(modifier = Modifier.height(18.dp))
                CircularProgressIndicator(color = accentColor, modifier = Modifier.size(32.dp))
            }

            if (visibleMatchedSongs.isNotEmpty()) {
                val topMatch = visibleMatchedSongs.first()
                Spacer(modifier = Modifier.height(18.dp))

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color(0xFF202020))
                        .border(1.dp, accentColor.copy(alpha = 0.5f), RoundedCornerShape(16.dp))
                        .clickable { onPlayDetectedSong(topMatch) }
                        .padding(14.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AsyncImage(
                            model = topMatch.thumbnail,
                            contentDescription = topMatch.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(64.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color.DarkGray)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "MEJOR COINCIDENCIA EN NUVOX",
                                color = accentColor,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                            Text(
                                text = topMatch.title,
                                color = Color.White,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = topMatch.artist,
                                color = Color(0xFFB3B3B3),
                                fontSize = 13.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(onClick = { onRemoveSong(topMatch) }) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Quitar canción",
                                tint = Color.Gray
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { onPlayDetectedSong(topMatch) },
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = accentColor,
                                contentColor = Color.Black
                            ),
                            shape = RoundedCornerShape(50)
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Reproducir en Nuvox", fontWeight = FontWeight.ExtraBold, fontSize = 13.sp)
                        }

                        OutlinedButton(
                            onClick = {
                                onApplySearchQuery("${topMatch.title} ${topMatch.artist}")
                            },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(50),
                            border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF3E3E3E))
                        ) {
                            Text("Ver más resultados", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                        }
                    }
                }

                if (visibleMatchedSongs.size > 1) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = "Otras coincidencias (tocá para reproducir en Nuvox):",
                        color = Color(0xFFA7A7A7),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.align(Alignment.Start)
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    visibleMatchedSongs.drop(1).take(3).forEach { alt ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onPlayDetectedSong(alt) }
                                .padding(vertical = 6.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AsyncImage(
                                model = alt.thumbnail,
                                contentDescription = alt.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(Color.DarkGray)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = alt.title,
                                    color = Color.White,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = alt.artist,
                                    color = Color.Gray,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(
                                onClick = { onRemoveSong(alt) },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Quitar esta canción",
                                    tint = Color.Gray,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            IconButton(
                                onClick = { onPlayDetectedSong(alt) },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PlayArrow,
                                    contentDescription = "Reproducir",
                                    tint = accentColor
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LiveSessionsDiscoverySheet(
    hiddenSongIds: List<String>,
    onPlaySession: (List<SearchResult>, Int) -> Unit,
    onRemoveSession: (SearchResult) -> Unit,
    onCreateMixFromSession: (SearchResult) -> Unit,
    onOpenClassicLiveEvents: () -> Unit,
    onDismiss: () -> Unit
) {
    var selectedPreset by remember { mutableStateOf(LIVE_SESSION_PRESETS.first()) }
    var sessions by remember { mutableStateOf<List<SearchResult>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    val accentColor = Color(AppSettings.accentColorHex)

    LaunchedEffect(selectedPreset) {
        loading = true
        try {
            val loaded = withContext(Dispatchers.IO) {
                YTMusicApi.searchSongs(selectedPreset.query).distinctBy { it.videoId }
            }
            sessions = loaded
        } catch (_: Exception) {
            sessions = emptyList()
        } finally {
            loading = false
        }
    }

    val visibleSessions = remember(sessions, hiddenSongIds.size) {
        sessions.filter { it.videoId !in hiddenSongIds }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF161616)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(bottom = 24.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "CONCIERTOS Y SESIONES EN VIVO",
                        color = accentColor,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = "Recitales, Unplugged y Tiny Desk",
                        color = Color.White,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
                TextButton(onClick = onOpenClassicLiveEvents) {
                    Text("Ver cartelera", color = accentColor, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                LIVE_SESSION_PRESETS.forEach { preset ->
                    val isSelected = preset == selectedPreset
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(if (isSelected) accentColor else Color(0xFF282828))
                            .clickable { selectedPreset = preset }
                            .padding(horizontal = 14.dp, vertical = 7.dp)
                    ) {
                        Text(
                            text = preset.label,
                            color = if (isSelected) Color.Black else Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            if (loading) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(260.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = accentColor)
                }
            } else if (visibleSessions.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(220.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("No se pudieron cargar las sesiones en este momento", color = Color.Gray, fontSize = 13.sp)
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp)
                ) {
                    itemsIndexed(
                        items = visibleSessions,
                        key = { idx, item -> "live_sess_${idx}_${item.videoId}" }
                    ) { idx, session ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onPlaySession(visibleSessions, idx) }
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AsyncImage(
                                model = session.thumbnail,
                                contentDescription = session.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(56.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color.DarkGray)
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = session.title,
                                    color = Color.White,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = session.artist,
                                    color = Color(0xFFB3B3B3),
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(onClick = { onCreateMixFromSession(session) }) {
                                Icon(
                                    imageVector = Icons.Rounded.AutoAwesome,
                                    contentDescription = "Armar mix de esta sesión",
                                    tint = accentColor
                                )
                            }
                            IconButton(onClick = { onRemoveSession(session) }) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Quitar canción",
                                    tint = Color.Gray
                                )
                            }
                            IconButton(onClick = { onPlaySession(visibleSessions, idx) }) {
                                Icon(
                                    imageVector = Icons.Rounded.PlayArrow,
                                    contentDescription = "Reproducir",
                                    tint = Color.White
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SpotifyTopSongResultCard(
    song: SearchResult,
    isFollowingArtist: Boolean,
    onPlayClick: () -> Unit,
    onGeneratePlaylistClick: () -> Unit,
    onToggleFollowArtist: () -> Unit,
    onArtistClick: () -> Unit,
    onRemoveClick: () -> Unit,
    onMoreClick: () -> Unit
) {
    val nowPlaying = isNowPlaying(song.videoId)
    val accentColor = Color(AppSettings.accentColorHex)
    val cornerRadius = AppSettings.artworkCornerRadiusDp.dp
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF1E1E1E))
            .clickable { onPlayClick() }
            .padding(16.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Box {
                    AsyncImage(
                        model = song.thumbnail,
                        contentDescription = song.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(88.dp)
                            .clip(RoundedCornerShape(cornerRadius))
                            .background(Color.DarkGray)
                    )
                    if (nowPlaying) NowPlayingCoverOverlay(cornerRadius)
                }

                Spacer(modifier = Modifier.width(14.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = song.title,
                        color = if (nowPlaying) NowPlayingGreen else Color.White,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Canción • ${song.artist}",
                        color = Color(0xFFB3B3B3),
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.clickable { onArtistClick() }
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(if (isFollowingArtist) accentColor else Color(0xFF2E2E2E))
                                .clickable { onToggleFollowArtist() }
                                .padding(horizontal = 12.dp, vertical = 5.dp)
                        ) {
                            Text(
                                text = if (isFollowingArtist) "Siguiendo" else "Seguir",
                                color = if (isFollowingArtist) Color.Black else Color.White,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .border(1.dp, accentColor, RoundedCornerShape(50))
                                .clickable { onGeneratePlaylistClick() }
                                .padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                tint = accentColor,
                                modifier = Modifier.size(13.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "Crear Playlist Mix",
                                color = accentColor,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    IconButton(onClick = onRemoveClick, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Rounded.Close, contentDescription = "Quitar canción", tint = Color.Gray)
                    }
                    IconButton(onClick = onMoreClick, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Rounded.MoreVert, contentDescription = "Más opciones", tint = Color.LightGray)
                    }
                }
            }
        }

        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .size(44.dp)
                .clip(CircleShape)
                .background(accentColor)
                .clickable { onPlayClick() },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.PlayArrow,
                contentDescription = "Reproducir con Mix",
                tint = Color.Black,
                modifier = Modifier.size(26.dp)
            )
        }
    }
}

@Composable
private fun SpotifyFastSongRow(
    song: SearchResult,
    onClick: () -> Unit,
    onGenerateMixClick: () -> Unit,
    onAddToPlaylistClick: () -> Unit,
    onRemoveClick: () -> Unit,
    onMoreClick: () -> Unit
) {
    val nowPlaying = isNowPlaying(song.videoId)
    val accentColor = Color(AppSettings.accentColorHex)
    val cornerRadius = (AppSettings.artworkCornerRadiusDp / 2).coerceAtLeast(4).dp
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
                contentDescription = song.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(52.dp)
                    .clip(RoundedCornerShape(cornerRadius))
                    .background(Color.DarkGray)
            )
            if (nowPlaying) NowPlayingCoverOverlay(cornerRadius)
        }

        Spacer(modifier = Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = song.title,
                color = if (nowPlaying) NowPlayingGreen else Color.White,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = song.artist,
                color = Color(0xFFB3B3B3),
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        IconButton(onClick = onGenerateMixClick, modifier = Modifier.size(32.dp)) {
            Icon(
                imageVector = Icons.Rounded.AutoAwesome,
                contentDescription = "Crear playlist desde esta canción",
                tint = accentColor,
                modifier = Modifier.size(18.dp)
            )
        }

        IconButton(onClick = onAddToPlaylistClick, modifier = Modifier.size(32.dp)) {
            Icon(
                imageVector = Icons.Rounded.Add,
                contentDescription = "Guardar en playlist",
                tint = Color.LightGray,
                modifier = Modifier.size(19.dp)
            )
        }

        IconButton(onClick = onRemoveClick, modifier = Modifier.size(32.dp)) {
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = "Quitar canción",
                tint = Color.Gray,
                modifier = Modifier.size(18.dp)
            )
        }

        IconButton(onClick = onMoreClick, modifier = Modifier.size(32.dp)) {
            Icon(
                imageVector = Icons.Rounded.MoreVert,
                contentDescription = "Más opciones",
                tint = Color.Gray,
                modifier = Modifier.size(19.dp)
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GeneratedMixPreviewSheet(
    preview: GeneratedMixPreview,
    onPlayAll: () -> Unit,
    onTrackClick: (Int) -> Unit,
    onRemoveTrack: (SearchResult) -> Unit,
    onDismiss: () -> Unit
) {
    val accentColor = Color(AppSettings.accentColorHex)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF161616)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(bottom = 24.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AsyncImage(
                    model = preview.seedSong.thumbnail,
                    contentDescription = preview.playlistName,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(64.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color.DarkGray)
                )
                Spacer(modifier = Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "GUARDADA EN TU BIBLIOTECA",
                        color = accentColor,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = preview.playlistName,
                        color = Color.White,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${preview.tracks.size} canciones similares seleccionadas",
                        color = Color(0xFFB3B3B3),
                        fontSize = 12.sp
                    )
                }
                Button(
                    onClick = onPlayAll,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = accentColor,
                        contentColor = Color.Black
                    ),
                    shape = RoundedCornerShape(50)
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Reproducir", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 380.dp)
            ) {
                itemsIndexed(
                    items = preview.tracks,
                    key = { idx, t -> "mix_prev_${idx}_${t.videoId}" }
                ) { idx, track ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onTrackClick(idx) }
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${idx + 1}",
                            color = Color.Gray,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.width(26.dp)
                        )
                        AsyncImage(
                            model = track.thumbnail,
                            contentDescription = track.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(Color.DarkGray)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = track.title,
                                color = Color.White,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = track.artist,
                                color = Color(0xFFB3B3B3),
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(
                            onClick = { onRemoveTrack(track) },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Quitar canción del mix",
                                tint = Color.Gray,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SpotifyTopFourHubsGrid(
    covers: HubTileCovers,
    onMusicClick: () -> Unit,
    onPodcastsClick: () -> Unit,
    onAudiobooksClick: () -> Unit,
    onLiveSessionsClick: () -> Unit
) {
    Column(
        modifier = Modifier.padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SpotifyQuickBrowseTile(
                title = "Música",
                subtitle = "Rankings y géneros",
                bgColor = Color(0xFFE8115B),
                coverUrl = covers.musicCover,
                icon = Icons.Rounded.MusicNote,
                onClick = onMusicClick,
                modifier = Modifier.weight(1f),
                heightDp = 68
            )
            SpotifyQuickBrowseTile(
                title = "Podcasts",
                subtitle = "Programas y episodios",
                bgColor = Color(0xFF006450),
                coverUrl = covers.podcastCover,
                icon = Icons.Rounded.Mic,
                onClick = onPodcastsClick,
                modifier = Modifier.weight(1f),
                heightDp = 68
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SpotifyQuickBrowseTile(
                title = "Audiolibros",
                subtitle = "Relatos y lecturas",
                bgColor = Color(0xFF1E3264),
                coverUrl = covers.audiobookCover,
                icon = Icons.Rounded.MenuBook,
                onClick = onAudiobooksClick,
                modifier = Modifier.weight(1f),
                heightDp = 68
            )
            SpotifyQuickBrowseTile(
                title = "Conciertos y\nSesiones",
                subtitle = "Unplugged • En vivo",
                bgColor = Color(0xFF7C3AED),
                coverUrl = covers.liveSessionCover,
                icon = Icons.Rounded.AutoAwesome,
                onClick = onLiveSessionsClick,
                modifier = Modifier.weight(1f),
                heightDp = 68
            )
        }
    }
}

@Composable
private fun SpotifyQuickBrowseTile(
    title: String,
    subtitle: String = "",
    bgColor: Color,
    coverUrl: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    heightDp: Int = 88
) {
    Box(
        modifier = modifier
            .height(heightDp.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(
                Brush.linearGradient(
                    colors = listOf(bgColor, bgColor.copy(alpha = 0.78f))
                )
            )
            .clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(start = 12.dp, top = 10.dp, end = 58.dp)
        ) {
            Text(
                text = title,
                color = Color.White,
                fontSize = 14.sp,
                fontWeight = FontWeight.ExtraBold,
                lineHeight = 16.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (subtitle.isNotBlank()) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    color = Color.White.copy(alpha = 0.8f),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Box(
            modifier = Modifier
                .size(56.dp)
                .align(Alignment.BottomEnd)
                .offset(x = 10.dp, y = 6.dp)
                .rotate(20f)
                .clip(RoundedCornerShape(8.dp))
                .background(Color.Black.copy(alpha = 0.28f)),
            contentAlignment = Alignment.Center
        ) {
            if (coverUrl.isNotBlank()) {
                AsyncImage(
                    model = coverUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(3.dp)
                        .size(18.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.65f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(11.dp)
                    )
                }
            } else {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(28.dp)
                )
            }
        }
    }
}

@Composable
private fun SpotifyVerticalHashtagCard(
    item: HashtagDiscoveryItem,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val cornerRadius = AppSettings.artworkCornerRadiusDp.dp
    Box(
        modifier = modifier
            .height(196.dp)
            .clip(RoundedCornerShape(cornerRadius))
            .background(Color(item.fallbackColor))
            .clickable(onClick = onClick)
    ) {
        if (item.thumbnail.isNotBlank()) {
            AsyncImage(
                model = item.thumbnail,
                contentDescription = item.hashtag,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color.Transparent,
                            Color.Black.copy(alpha = 0.35f),
                            Color.Black.copy(alpha = 0.85f)
                        )
                    )
                )
        )
        Text(
            text = item.hashtag,
            color = Color.White,
            fontSize = 13.sp,
            fontWeight = FontWeight.ExtraBold,
            lineHeight = 16.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(10.dp)
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NuvoxSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    isActive: Boolean,
    focusRequester: FocusRequester,
    onActiveChange: (Boolean) -> Unit,
    onBackClick: () -> Unit,
    onMicClick: () -> Unit,
    onAudioSearchClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val accentColor = Color(AppSettings.accentColorHex)

    LaunchedEffect(isFocused) {
        if (isFocused) {
            onActiveChange(true)
        }
    }

    val containerBg = if (isActive) Color(0xFF2A2A2A) else Color.White
    val contentFg = if (isActive) Color.White else Color(0xFF121212)
    val placeholderFg = if (isActive) Color.Gray else Color(0xFF535353)

    TextField(
        value = query,
        onValueChange = onQueryChange,
        interactionSource = interactionSource,
        placeholder = {
            Text(
                text = "¿Qué quieres escuchar?",
                color = placeholderFg,
                fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp
            )
        },
        leadingIcon = {
            if (isActive) {
                IconButton(onClick = onBackClick) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Volver", tint = contentFg)
                }
            } else {
                Icon(Icons.Rounded.Search, contentDescription = "Buscar", tint = contentFg)
            }
        },
        trailingIcon = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (isActive && query.isNotEmpty()) {
                    IconButton(onClick = { onQueryChange("") }) {
                        Icon(Icons.Rounded.Clear, contentDescription = "Limpiar", tint = Color.White)
                    }
                }
                IconButton(onClick = onMicClick) {
                    Icon(
                        imageVector = Icons.Rounded.Mic,
                        contentDescription = "Micrófono",
                        tint = if (isActive) Color.White else Color(0xFF535353)
                    )
                }
                IconButton(onClick = onAudioSearchClick) {
                    Icon(
                        imageVector = Icons.Rounded.GraphicEq,
                        contentDescription = "Reconocer canción o tarareo",
                        tint = if (isActive) accentColor else Color(0xFF15883E)
                    )
                }
            }
        },
        colors = TextFieldDefaults.colors(
            focusedContainerColor = containerBg,
            unfocusedContainerColor = containerBg,
            focusedTextColor = contentFg,
            unfocusedTextColor = contentFg,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
            cursorColor = accentColor
        ),
        shape = RoundedCornerShape(8.dp),
        singleLine = true,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .focusRequester(focusRequester)
    )
}

@Composable
fun RecentSearchItemRow(
    song: SearchResult,
    onClick: () -> Unit,
    onAddClick: () -> Unit,
    onRemoveClick: () -> Unit
) {
    val cornerRadius = (AppSettings.artworkCornerRadiusDp / 2).coerceAtLeast(4).dp
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AsyncImage(
            model = song.thumbnail,
            contentDescription = "Portada",
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(54.dp)
                .clip(RoundedCornerShape(cornerRadius))
                .background(Color.DarkGray)
        )

        Spacer(modifier = Modifier.width(14.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = song.title,
                color = Color.White,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val subtitle = buildString {
                append(song.artist.ifBlank { "Canción" })
                if (song.durationText.isNotBlank()) {
                    append(" • ")
                    append(song.durationText)
                } else if (song.duration > 0) {
                    append(" • ")
                    val m = song.duration / 60
                    val s = song.duration % 60
                    append(String.format(java.util.Locale.ROOT, "%02d:%02d", m, s))
                }
            }
            Text(
                text = subtitle,
                color = Color(0xFFA7A7A7),
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        IconButton(onClick = onAddClick, modifier = Modifier.size(36.dp)) {
            Icon(
                imageVector = Icons.Rounded.Add,
                contentDescription = "Agregar a playlist",
                tint = Color(0xFFA7A7A7)
            )
        }

        IconButton(onClick = onRemoveClick, modifier = Modifier.size(36.dp)) {
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = "Quitar de recientes",
                tint = Color(0xFF888888)
            )
        }
    }
}

@Composable
fun MoodGenreGrid(
    categories: List<MoodGenreCategory>,
    onCategoryClick: (MoodGenreCategory) -> Unit
) {
    val gridColumns = AppSettings.gridColumnsMode.coerceIn(2, 3)
    Column(
        modifier = Modifier.padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        categories.chunked(gridColumns).forEach { rowCategories ->
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                rowCategories.forEach { category ->
                    Box(modifier = Modifier.weight(1f)) {
                        MoodGenreCard(
                            category = category,
                            onClick = { onCategoryClick(category) }
                        )
                    }
                }
                val missing = gridColumns - rowCategories.size
                repeat(missing) {
                    Box(modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
fun MoodGenreCard(category: MoodGenreCategory, onClick: () -> Unit) {
    var thumbnail by remember(category.params) { mutableStateOf<String?>(null) }
    val cornerRadius = AppSettings.artworkCornerRadiusDp.dp

    LaunchedEffect(category.params) {
        try {
            val loadedThumb = withContext(Dispatchers.IO) {
                YTMusicApi.getMoodCategoryPlaylists(category.params)
                    .firstOrNull { it.thumbnail.isNotBlank() }
                    ?.thumbnail
            }
            thumbnail = loadedThumb
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(92.dp)
            .clip(RoundedCornerShape(cornerRadius))
            .background(Color(category.colorArgb))
            .clickable { onClick() }
    ) {
        Text(
            text = category.title,
            color = Color.White,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 12.dp, start = 12.dp, end = 52.dp)
        )

        thumbnail?.takeIf { it.isNotBlank() }?.let { url ->
            AsyncImage(
                model = url,
                contentDescription = category.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(64.dp)
                    .align(Alignment.BottomEnd)
                    .offset(x = 16.dp, y = 8.dp)
                    .rotate(24f)
                    .clip(RoundedCornerShape(6.dp))
            )
        }
    }
}

@Composable
fun ResponsiveSongCard(
    song: SearchResult,
    isFollowingArtist: Boolean,
    onClick: () -> Unit,
    onToggleFollowArtist: () -> Unit,
    onArtistClick: () -> Unit = {},
    onRemoveClick: () -> Unit = {},
    onMoreClick: () -> Unit = {}
) {
    val nowPlaying = isNowPlaying(song.videoId)
    val accentColor = Color(AppSettings.accentColorHex)
    val cornerRadius = AppSettings.artworkCornerRadiusDp.dp
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
    ) {
        Box {
            AsyncImage(
                model = song.thumbnail,
                contentDescription = "Portada de ${song.title}",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .clip(RoundedCornerShape(cornerRadius))
                    .background(Color.DarkGray)
            )
            if (nowPlaying) NowPlayingCoverOverlay(cornerRadius)

            Row(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.65f))
                        .clickable { onMoreClick() }
                        .padding(5.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MoreVert,
                        contentDescription = "Más opciones",
                        tint = Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                }

                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.65f))
                        .clickable { onRemoveClick() }
                        .padding(5.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Quitar canción",
                        tint = Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
                    .clip(RoundedCornerShape(50))
                    .background(if (isFollowingArtist) accentColor else Color.Black.copy(alpha = 0.6f))
                    .clickable { onToggleFollowArtist() }
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            ) {
                Text(
                    text = if (isFollowingArtist) "Siguiendo" else "Seguir",
                    color = if (isFollowingArtist) Color.Black else Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = song.title,
            color = if (nowPlaying) NowPlayingGreen else Color.White,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = song.artist,
            color = Color(0xFFB3B3B3),
            fontSize = 13.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.clickable { onArtistClick() }
        )
    }
}

@Composable
fun SpotifyPodcastsFeatureCard(onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .height(104.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(Color(0xFF006450))
            .clickable { onClick() }
    ) {
        Column(
            modifier = Modifier
                .padding(start = 16.dp, top = 16.dp, end = 100.dp)
                .align(Alignment.TopStart)
        ) {
            Text(
                text = "Podcasts",
                color = Color.White,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Rankings, programas y episodios nuevos",
                color = Color.White.copy(alpha = 0.9f),
                fontSize = 13.sp,
                lineHeight = 16.sp
            )
        }

        Box(
            modifier = Modifier
                .size(76.dp)
                .align(Alignment.BottomEnd)
                .offset(x = 12.dp, y = 12.dp)
                .rotate(25f)
                .clip(RoundedCornerShape(8.dp))
                .background(Color.Black.copy(alpha = 0.25f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Rounded.Mic,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(42.dp)
            )
        }
    }
}

@Composable
fun PodcastSearchShowCard(
    show: PodcastResult,
    isFollowing: Boolean,
    onClick: () -> Unit,
    onToggleFollow: () -> Unit
) {
    val context = LocalContext.current
    val accentColor = Color(AppSettings.accentColorHex)
    val cornerRadius = AppSettings.artworkCornerRadiusDp.dp
    val imageRequest = remember(show.browseId, show.thumbnail) {
        podcastCoverRequest(context, show.browseId, show.thumbnail)
    }

    Column(
        modifier = Modifier
            .width(148.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable { onClick() }
    ) {
        AsyncImage(
            model = imageRequest,
            contentDescription = show.title,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(148.dp)
                .clip(RoundedCornerShape(cornerRadius))
                .background(Color(0xFF282828))
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = show.title,
            color = Color.White,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = show.subtitle,
            color = Color(0xFFB3B3B3),
            fontSize = 12.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.height(8.dp))
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(if (isFollowing) accentColor else Color.Transparent)
                .then(
                    if (!isFollowing) Modifier.border(1.dp, Color(0xFF727272), RoundedCornerShape(50))
                    else Modifier
                )
                .clickable { onToggleFollow() }
                .padding(horizontal = 14.dp, vertical = 6.dp)
        ) {
            Text(
                text = if (isFollowing) "Siguiendo" else "Seguir",
                color = if (isFollowing) Color.Black else Color.White,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
fun PodcastEpisodeSearchRow(
    episode: SearchResult,
    onPlayClick: () -> Unit,
    onRemoveClick: () -> Unit = {},
    onMoreClick: () -> Unit
) {
    val context = LocalContext.current
    val accentColor = Color(AppSettings.accentColorHex)
    val cornerRadius = (AppSettings.artworkCornerRadiusDp / 2).coerceAtLeast(6).dp
    val imageRequest = remember(episode.videoId, episode.thumbnail) {
        podcastCoverRequest(context, episode.videoId, episode.thumbnail)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onPlayClick() }
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AsyncImage(
            model = imageRequest,
            contentDescription = episode.title,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(64.dp)
                .clip(RoundedCornerShape(cornerRadius))
                .background(Color(0xFF282828))
        )

        Spacer(modifier = Modifier.width(14.dp))

        Column(modifier = Modifier.weight(1f)) {
            if (episode.artist.isNotBlank()) {
                Text(
                    text = episode.artist,
                    color = accentColor,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
            }
            Text(
                text = episode.title,
                color = Color.White,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            val meta = listOfNotNull(
                episode.publishedTime.takeIf { it.isNotBlank() },
                episode.durationText.takeIf { it.isNotBlank() }
            ).joinToString(" • ")
            if (meta.isNotBlank()) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = meta,
                    color = Color(0xFFB3B3B3),
                    fontSize = 12.sp,
                    maxLines = 1
                )
            }
        }

        IconButton(onClick = onPlayClick) {
            Icon(
                Icons.Rounded.PlayArrow,
                contentDescription = "Reproducir",
                tint = accentColor,
                modifier = Modifier.size(28.dp)
            )
        }

        IconButton(onClick = onRemoveClick, modifier = Modifier.size(34.dp)) {
            Icon(
                Icons.Rounded.Close,
                contentDescription = "Quitar episodio",
                tint = Color.Gray,
                modifier = Modifier.size(18.dp)
            )
        }

        IconButton(onClick = onMoreClick, modifier = Modifier.size(36.dp)) {
            Icon(
                Icons.Rounded.MoreVert,
                contentDescription = "Más opciones",
                tint = Color.Gray,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

// Estado de la ultima busqueda, en memoria. Permite volver desde una playlist/artista
// y encontrar la busqueda como se dejo, sin recargar ni mostrar spinner.
private object SearchStateCache {
    var query: String = ""
    var filter: SearchFilterTab = SearchFilterTab.ALL
    var results: List<SearchResult> = emptyList()
    var shows: List<PodcastResult> = emptyList()
    var episodes: List<SearchResult> = emptyList()
    var active: Boolean = false
}
