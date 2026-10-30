package com.marco.nuvox.ui

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.view.TextureView
import android.widget.Toast
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Podcasts
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import coil.compose.AsyncImage
import com.marco.nuvox.data.AppSettings
import com.marco.nuvox.data.DownloadStatus
import com.marco.nuvox.data.DownloadsStore
import com.marco.nuvox.data.EpisodeProgress
import com.marco.nuvox.data.EpisodeProgressStore
import com.marco.nuvox.data.FollowedPodcast
import com.marco.nuvox.data.PodcastChannelDetails
import com.marco.nuvox.data.PodcastEpisode
import com.marco.nuvox.data.PodcastsStore
import com.marco.nuvox.data.SearchResult
import com.marco.nuvox.data.YTMusicApi
import com.marco.nuvox.data.downloadSong
import com.marco.nuvox.player.PlaybackQueue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URI
import kotlin.math.abs

private const val PREVIEW_MAX_HEIGHT = 360
private const val PREVIEW_START_MS = 30_000L
private const val PREVIEW_LOOP_MS = 12_000L
private const val FEATURED_CANDIDATES = 3
private const val PODCAST_EXTRAS_PREFS = "nuvox_podcast_ui_extras"

private enum class PodcastDetailTab(val label: String) {
    EPISODES("Episodios"),
    ABOUT("Acerca de"),
    SIMILAR("Similares")
}

private data class SimilarPodcastShow(
    val browseId: String,
    val title: String,
    val creator: String,
    val thumbnail: String,
    val sampleEpisode: SearchResult? = null
)

@Composable
fun PodcastDetailScreen(
    browseId: String,
    onBackClick: () -> Unit,
    onSongClick: (List<SearchResult>, Int) -> Unit
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val extraPrefs =
        remember { context.getSharedPreferences(PODCAST_EXTRAS_PREFS, Context.MODE_PRIVATE) }

    // Permite navegar entre podcasts similares directamente dentro de la pantalla
    var activeBrowseId by remember(browseId) { mutableStateOf(browseId) }
    val navigationHistory = remember(browseId) { mutableStateListOf<String>() }

    var details by remember { mutableStateOf<PodcastChannelDetails?>(null) }
    var isLoading by remember { mutableStateOf(true) }
    var loadFailed by remember { mutableStateOf(false) }

    var episodes by remember { mutableStateOf<List<PodcastEpisode>>(emptyList()) }
    var continuationToken by remember { mutableStateOf<String?>(null) }
    var isLoadingMore by remember { mutableStateOf(false) }

    var selectedTab by remember { mutableStateOf(PodcastDetailTab.EPISODES) }
    var showNuvoxCodeDialog by remember { mutableStateOf(false) }
    var showRatingDialog by remember { mutableStateOf(false) }

    // Estado para la búsqueda de otros creadores de podcasts similares
    var similarShows by remember(activeBrowseId) {
        mutableStateOf<List<SimilarPodcastShow>>(
            emptyList()
        )
    }
    var similarEpisodesFromOthers by remember(activeBrowseId) {
        mutableStateOf<List<SearchResult>>(
            emptyList()
        )
    }
    var isLoadingSimilar by remember(activeBrowseId) { mutableStateOf(false) }
    var similarLoadedForId by remember { mutableStateOf<String?>(null) }

    var alertsEnabled by remember(activeBrowseId) {
        mutableStateOf(extraPrefs.getBoolean("alerts_$activeBrowseId", false))
    }
    var autoDownloadEnabled by remember(activeBrowseId) {
        mutableStateOf(extraPrefs.getBoolean("autodownload_$activeBrowseId", false))
    }
    var userRating by remember(activeBrowseId) {
        mutableIntStateOf(extraPrefs.getInt("rating_$activeBrowseId", 0))
    }
    val manuallyFinishedIds = remember(activeBrowseId) {
        val saved = extraPrefs.getStringSet("finished_$activeBrowseId", emptySet()).orEmpty()
        mutableStateListOf<String>().apply { addAll(saved) }
    }

    val toggleEpisodeFinished: (String) -> Unit = { videoId ->
        if (manuallyFinishedIds.contains(videoId)) {
            manuallyFinishedIds.remove(videoId)
        } else {
            manuallyFinishedIds.add(videoId)
        }
        extraPrefs.edit().putStringSet("finished_$activeBrowseId", manuallyFinishedIds.toSet())
            .apply()
    }

    val followedPodcasts by PodcastsStore.getFollowedPodcasts(context)
        .collectAsState(initial = emptyList())
    val isFollowing = followedPodcasts.any { it.browseId == activeBrowseId }

    val downloads by DownloadsStore.getDownloads(context).collectAsState(initial = emptyList())
    val downloadedIds = remember(downloads) { downloads.map { it.videoId }.toSet() }
    val downloadingIds by DownloadStatus.downloading.collectAsState()

    val progressFlow = remember { EpisodeProgressStore.progressFlow(context) }
    val progressState = progressFlow.collectAsState()
    val queueState = PlaybackQueue.queueFlow.collectAsState()
    val indexState = PlaybackQueue.currentIndexFlow.collectAsState()
    val currentVideoId by remember {
        derivedStateOf { queueState.value.getOrNull(indexState.value)?.videoId }
    }

    LaunchedEffect(activeBrowseId) {
        isLoading = true
        loadFailed = false
        episodes = emptyList()
        continuationToken = null
        isLoadingMore = false
        selectedTab = PodcastDetailTab.EPISODES
        val result = YTMusicApi.getPodcastChannelDetails(activeBrowseId)
        if (result == null) {
            loadFailed = true
        } else {
            details = result
            episodes = result.episodes
            continuationToken = result.continuationToken
        }
        isLoading = false
    }

    // Busca otros creadores de podcasts con temática similar cuando se abre la pestaña SIMILAR (o en precarga)
    LaunchedEffect(selectedTab, details?.name, activeBrowseId) {
        val currentDetails = details ?: return@LaunchedEffect
        if (selectedTab == PodcastDetailTab.SIMILAR && similarLoadedForId != activeBrowseId && !isLoadingSimilar) {
            isLoadingSimilar = true
            val sampleTitles = episodes.take(3).map { it.title }
            val (foundShows, foundEpisodes) = withContext(Dispatchers.IO) {
                discoverSimilarPodcastCreators(
                    currentBrowseId = activeBrowseId,
                    currentPodcastName = currentDetails.name,
                    sampleEpisodeTitles = sampleTitles
                )
            }
            similarShows = foundShows
            similarEpisodesFromOthers = foundEpisodes
            similarLoadedForId = activeBrowseId
            isLoadingSimilar = false
        }
    }

    LaunchedEffect(autoDownloadEnabled, episodes, details) {
        val podcastName = details?.name ?: return@LaunchedEffect
        val latest = episodes.firstOrNull() ?: return@LaunchedEffect
        if (autoDownloadEnabled && latest.videoId !in downloadedIds && latest.videoId !in downloadingIds) {
            downloadSong(context, latest.toSearchResult(podcastName))
        }
    }

    val candidateIds = episodes.take(FEATURED_CANDIDATES).map { it.videoId }
    var featuredVideoId by remember(candidateIds) { mutableStateOf(candidateIds.firstOrNull()) }
    var skippedIds by remember(candidateIds) { mutableStateOf<Set<String>>(emptySet()) }
    var previewUrl by remember(candidateIds) { mutableStateOf<String?>(null) }

    LaunchedEffect(candidateIds) {
        if (candidateIds.isEmpty() || !AppSettings.podcastVideoPreview || !canUsePreview(context)) {
            return@LaunchedEffect
        }
        val skipped = mutableSetOf<String>()
        var chosenId: String? = null
        var chosenClip: String? = null
        for (id in candidateIds) {
            val sources = YTMusicApi.getVideoSources(id, PREVIEW_MAX_HEIGHT)
            val clip = sources?.videoOnlyUrl ?: sources?.progressiveUrl
            if (clip != null) {
                chosenId = id
                chosenClip = clip
                break
            }
            skipped.add(id)
        }
        if (chosenId != null) {
            featuredVideoId = chosenId
            skippedIds = skipped
            previewUrl = chosenClip
        }
    }

    val displayEpisodes = remember(episodes, featuredVideoId) {
        val featuredIndex = episodes.indexOfFirst { it.videoId == featuredVideoId }
        if (featuredIndex > 0) {
            listOf(episodes[featuredIndex]) + episodes.filterIndexed { i, _ -> i != featuredIndex }
        } else {
            episodes
        }
    }
    val featuredLabel =
        if (displayEpisodes.firstOrNull()?.videoId == episodes.firstOrNull()?.videoId) {
            "Último episodio"
        } else {
            "Último episodio disponible"
        }

    LaunchedEffect(episodes) {
        EpisodeProgressStore.registerPodcastEpisodes(context, episodes.map { it.videoId })
    }
    LaunchedEffect(isFollowing, details?.thumbnail, activeBrowseId) {
        val t = details?.thumbnail
        if (isFollowing && !t.isNullOrBlank()) PodcastsStore.updateThumbnail(
            context,
            activeBrowseId,
            t
        )
    }

    val loadMore: () -> Unit = {
        val token = continuationToken
        if (token != null && !isLoadingMore) {
            isLoadingMore = true
            coroutineScope.launch {
                val page = YTMusicApi.getPodcastEpisodesPage(token)
                if (page == null) {
                    continuationToken = null
                } else {
                    val known = episodes.map { it.videoId }.toSet()
                    val newOnes = page.episodes.filter { it.videoId !in known }
                    episodes = episodes + newOnes
                    continuationToken = if (newOnes.isEmpty()) null else page.continuationToken
                }
                isLoadingMore = false
            }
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
                .padding(horizontal = 4.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = {
                        if (navigationHistory.isNotEmpty()) {
                            activeBrowseId = navigationHistory.removeAt(navigationHistory.lastIndex)
                        } else {
                            onBackClick()
                        }
                    }
                ) {
                    Icon(
                        Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Volver",
                        tint = Color.White
                    )
                }
                Text(
                    text = "Podcast",
                    color = Color.White,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            if (details != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { showNuvoxCodeDialog = true }) {
                        Icon(
                            imageVector = Icons.Rounded.QrCode2,
                            contentDescription = "Código Nuvox",
                            tint = Color(0xFF1ED760)
                        )
                    }
                    IconButton(
                        onClick = {
                            val name = details?.name ?: "Podcast en Nuvox"
                            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(
                                    Intent.EXTRA_TEXT,
                                    "Escuchá \"$name\" en Nuvox:\nhttps://music.youtube.com/browse/$activeBrowseId"
                                )
                            }
                            context.startActivity(
                                Intent.createChooser(
                                    shareIntent,
                                    "Compartir podcast"
                                )
                            )
                        }
                    ) {
                        Icon(
                            Icons.Rounded.Share,
                            contentDescription = "Compartir",
                            tint = Color.White
                        )
                    }
                }
            }
        }

        when {
            isLoading -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = Color(0xFF1DB954))
                }
            }

            loadFailed || details == null -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "No se pudo cargar este podcast. Puede que YT Music esté devolviendo " +
                                "esta página en otro formato — revisar logcat (tag \"NuvoxPodcast\").",
                        color = Color.Gray,
                        fontSize = 14.sp
                    )
                }
            }

            else -> {
                val podcastDetails = details!!
                val episodesAsSearchResults = remember(displayEpisodes, podcastDetails.name) {
                    displayEpisodes.map { episode -> episode.toSearchResult(podcastDetails.name) }
                }

                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 120.dp)
                ) {
                    item(key = "podcast_header") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 8.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(104.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(Color(0xFF2A2A2A)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (podcastDetails.thumbnail.isNotBlank()) {
                                        val imageRequest =
                                            remember(activeBrowseId, podcastDetails.thumbnail) {
                                                podcastCoverRequest(
                                                    context,
                                                    activeBrowseId,
                                                    podcastDetails.thumbnail
                                                )
                                            }
                                        AsyncImage(
                                            model = imageRequest,
                                            contentDescription = "Portada de ${podcastDetails.name}",
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    } else {
                                        Icon(
                                            Icons.Rounded.MusicNote,
                                            contentDescription = null,
                                            tint = Color.Gray,
                                            modifier = Modifier.size(36.dp)
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.width(16.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = podcastDetails.name,
                                        color = Color.White,
                                        fontSize = 20.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = if (continuationToken != null) {
                                            "${episodes.size}+ episodios disponibles"
                                        } else {
                                            "${episodes.size} episodios"
                                        },
                                        color = Color(0xFFB3B3B3),
                                        fontSize = 13.sp
                                    )
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Row(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(50))
                                            .background(Color(0xFF1F1F1F))
                                            .clickable { showRatingDialog = true }
                                            .padding(horizontal = 10.dp, vertical = 5.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Star,
                                            contentDescription = null,
                                            tint = Color(0xFFF59E0B),
                                            modifier = Modifier.size(15.dp)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(
                                            text = if (userRating > 0) "$userRating.0 ★ (Tu nota)" else "4.9 ★ • Calificar",
                                            color = Color.White,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(14.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .background(if (isFollowing) Color(0xFF1ED760).copy(alpha = 0.18f) else Color.Transparent)
                                        .border(
                                            width = 1.dp,
                                            color = if (isFollowing) Color(0xFF1ED760) else Color.Gray,
                                            shape = RoundedCornerShape(50)
                                        )
                                        .clickable {
                                            coroutineScope.launch {
                                                PodcastsStore.toggleFollow(
                                                    context,
                                                    FollowedPodcast(
                                                        browseId = activeBrowseId,
                                                        title = podcastDetails.name,
                                                        subtitle = "",
                                                        thumbnail = podcastDetails.thumbnail,
                                                        followedAt = System.currentTimeMillis()
                                                    )
                                                )
                                            }
                                        }
                                        .padding(horizontal = 16.dp, vertical = 8.dp)
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            imageVector = if (isFollowing) Icons.Rounded.Check else Icons.Rounded.Add,
                                            contentDescription = null,
                                            tint = if (isFollowing) Color(0xFF1ED760) else Color.White,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = if (isFollowing) "Siguiendo" else "Seguir",
                                            color = if (isFollowing) Color(0xFF1ED760) else Color.White,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }

                                IconButton(
                                    onClick = {
                                        alertsEnabled = !alertsEnabled
                                        extraPrefs.edit()
                                            .putBoolean("alerts_$activeBrowseId", alertsEnabled)
                                            .apply()
                                        Toast.makeText(
                                            context,
                                            if (alertsEnabled) "Alertas de nuevos episodios activadas" else "Alertas desactivadas",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    },
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (alertsEnabled) Color(0xFF1ED760).copy(alpha = 0.2f) else Color(
                                                0xFF222222
                                            )
                                        )
                                ) {
                                    Icon(
                                        imageVector = if (alertsEnabled) Icons.Rounded.NotificationsActive else Icons.Rounded.Notifications,
                                        contentDescription = "Alertas",
                                        tint = if (alertsEnabled) Color(0xFF1ED760) else Color.White,
                                        modifier = Modifier.size(19.dp)
                                    )
                                }

                                IconButton(
                                    onClick = {
                                        autoDownloadEnabled = !autoDownloadEnabled
                                        extraPrefs.edit().putBoolean(
                                            "autodownload_$activeBrowseId",
                                            autoDownloadEnabled
                                        ).apply()
                                        Toast.makeText(
                                            context,
                                            if (autoDownloadEnabled) "Descarga automática de nuevos episodios activada" else "Descarga automática desactivada",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    },
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (autoDownloadEnabled) Color(0xFF1ED760).copy(
                                                alpha = 0.2f
                                            ) else Color(0xFF222222)
                                        )
                                ) {
                                    Icon(
                                        imageVector = if (autoDownloadEnabled) Icons.Rounded.DownloadDone else Icons.Rounded.Download,
                                        contentDescription = "Auto-descarga",
                                        tint = if (autoDownloadEnabled) Color(0xFF1ED760) else Color.White,
                                        modifier = Modifier.size(19.dp)
                                    )
                                }

                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .background(Color(0xFF222222))
                                        .clickable { showNuvoxCodeDialog = true }
                                        .padding(horizontal = 12.dp, vertical = 8.dp)
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            imageVector = Icons.Rounded.GraphicEq,
                                            contentDescription = null,
                                            tint = Color(0xFF1ED760),
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(
                                            text = "Código",
                                            color = Color.White,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(16.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                PodcastDetailTab.entries.forEach { tab ->
                                    val isSelected = selectedTab == tab
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(50))
                                            .background(
                                                if (isSelected) Color(0xFF1ED760) else Color(
                                                    0xFF242424
                                                )
                                            )
                                            .clickable { selectedTab = tab }
                                            .padding(horizontal = 16.dp, vertical = 8.dp)
                                    ) {
                                        Text(
                                            text = tab.label,
                                            color = if (isSelected) Color.Black else Color.White,
                                            fontSize = 13.sp,
                                            fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.Medium
                                        )
                                    }
                                }
                            }
                        }
                    }

                    when (selectedTab) {
                        PodcastDetailTab.EPISODES -> {
                            if (episodes.isEmpty()) {
                                item(key = "empty_episodes") {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(32.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            "Este podcast no tiene episodios visibles todavía.",
                                            color = Color.Gray,
                                            fontSize = 14.sp
                                        )
                                    }
                                }
                            } else {
                                items(
                                    count = displayEpisodes.size,
                                    key = { index -> displayEpisodes[index].videoId }
                                ) { index ->
                                    val episode = displayEpisodes[index]
                                    val progress by remember(episode.videoId) {
                                        derivedStateOf { progressState.value[episode.videoId] }
                                    }
                                    val isFinished =
                                        (progress?.isFinished == true) || (episode.videoId in manuallyFinishedIds)
                                    val isDownloaded = episode.videoId in downloadedIds
                                    val isCurrent = currentVideoId == episode.videoId

                                    if (index == 0) {
                                        FeaturedEpisodeCard(
                                            episode = episode,
                                            label = featuredLabel,
                                            previewUrl = previewUrl,
                                            isCurrent = isCurrent,
                                            isFinished = isFinished,
                                            isDownloaded = isDownloaded,
                                            progress = progress,
                                            onClick = {
                                                onSongClick(
                                                    episodesAsSearchResults,
                                                    index
                                                )
                                            },
                                            onToggleFinished = { toggleEpisodeFinished(episode.videoId) },
                                            onDownloadClick = {
                                                coroutineScope.launch {
                                                    downloadSong(
                                                        context,
                                                        episode.toSearchResult(podcastDetails.name)
                                                    )
                                                    Toast.makeText(
                                                        context,
                                                        "Descargando episodio...",
                                                        Toast.LENGTH_SHORT
                                                    ).show()
                                                }
                                            }
                                        )
                                    } else {
                                        PodcastEpisodeRow(
                                            episode = episode,
                                            isCurrent = isCurrent,
                                            isUpcoming = episode.videoId in skippedIds,
                                            isFinished = isFinished,
                                            isDownloaded = isDownloaded,
                                            progress = progress,
                                            onClick = {
                                                onSongClick(
                                                    episodesAsSearchResults,
                                                    index
                                                )
                                            },
                                            onToggleFinished = { toggleEpisodeFinished(episode.videoId) },
                                            onDownloadClick = {
                                                coroutineScope.launch {
                                                    downloadSong(
                                                        context,
                                                        episode.toSearchResult(podcastDetails.name)
                                                    )
                                                    Toast.makeText(
                                                        context,
                                                        "Descargando episodio...",
                                                        Toast.LENGTH_SHORT
                                                    ).show()
                                                }
                                            }
                                        )
                                    }

                                    if (index >= displayEpisodes.size - 3) {
                                        LaunchedEffect(episodes.size, continuationToken) {
                                            loadMore()
                                        }
                                    }
                                }

                                if (isLoadingMore) {
                                    item(key = "loading_more") {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(16.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            CircularProgressIndicator(
                                                color = Color(0xFF1DB954),
                                                modifier = Modifier.size(24.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        PodcastDetailTab.ABOUT -> {
                            item(key = "about_section") {
                                val aboutDescription = remember(episodes, podcastDetails.name) {
                                    episodes.firstOrNull { !it.description.isNullOrBlank() }?.description
                                        ?: "Programa de podcast disponible en Nuvox. Seguí a ${podcastDetails.name} para recibir los últimos episodios, activar descargas automáticas y retomar cada entrega desde el minuto exacto donde la dejaste."
                                }
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(16.dp)
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(Color(0xFF1B1B1B))
                                        .padding(18.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Text(
                                        text = "Acerca de ${podcastDetails.name}",
                                        color = Color.White,
                                        fontSize = 18.sp,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                    Text(
                                        text = aboutDescription,
                                        color = Color(0xFFD1D5DB),
                                        fontSize = 14.sp,
                                        lineHeight = 20.sp
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Column(
                                            modifier = Modifier
                                                .weight(1f)
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(Color(0xFF262626))
                                                .padding(12.dp)
                                        ) {
                                            Text(
                                                "Episodios cargados",
                                                color = Color.Gray,
                                                fontSize = 11.sp
                                            )
                                            Text(
                                                "${episodes.size}",
                                                color = Color.White,
                                                fontSize = 16.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                        Column(
                                            modifier = Modifier
                                                .weight(1f)
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(Color(0xFF262626))
                                                .padding(12.dp)
                                        ) {
                                            Text(
                                                "Finalizados",
                                                color = Color.Gray,
                                                fontSize = 11.sp
                                            )
                                            Text(
                                                "${manuallyFinishedIds.size}",
                                                color = Color(0xFF1ED760),
                                                fontSize = 16.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        PodcastDetailTab.SIMILAR -> {
                            item(key = "similar_creators_section") {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 12.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Text(
                                        text = "Otros creadores de podcasts similares",
                                        color = Color.White,
                                        fontSize = 17.sp,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                    Text(
                                        text = "Programas y canales recomendados según la temática de ${podcastDetails.name}",
                                        color = Color(0xFFA7A7A7),
                                        fontSize = 12.sp
                                    )

                                    if (isLoadingSimilar) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(vertical = 36.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                                CircularProgressIndicator(
                                                    color = Color(0xFF1ED760),
                                                    modifier = Modifier.size(28.dp)
                                                )
                                                Spacer(modifier = Modifier.height(10.dp))
                                                Text(
                                                    text = "Buscando otros creadores de podcasts similares...",
                                                    color = Color.Gray,
                                                    fontSize = 13.sp
                                                )
                                            }
                                        }
                                    } else {
                                        if (similarShows.isNotEmpty()) {
                                            similarShows.forEach { show ->
                                                val isShowFollowed =
                                                    followedPodcasts.any { it.browseId == show.browseId }
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .clip(RoundedCornerShape(14.dp))
                                                        .background(Color(0xFF1C1C1C))
                                                        .border(
                                                            width = 1.dp,
                                                            color = Color.White.copy(alpha = 0.06f),
                                                            shape = RoundedCornerShape(14.dp)
                                                        )
                                                        .clickable {
                                                            if (show.browseId.isNotBlank() && show.browseId != activeBrowseId) {
                                                                navigationHistory.add(activeBrowseId)
                                                                activeBrowseId = show.browseId
                                                            } else if (show.sampleEpisode != null) {
                                                                onSongClick(
                                                                    listOf(show.sampleEpisode),
                                                                    0
                                                                )
                                                            }
                                                        }
                                                        .padding(12.dp),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Box(
                                                        modifier = Modifier
                                                            .size(60.dp)
                                                            .clip(RoundedCornerShape(10.dp))
                                                            .background(Color(0xFF2A2A2A)),
                                                        contentAlignment = Alignment.Center
                                                    ) {
                                                        if (show.thumbnail.isNotBlank()) {
                                                            AsyncImage(
                                                                model = show.thumbnail.upscaledCover(),
                                                                contentDescription = show.title,
                                                                contentScale = ContentScale.Crop,
                                                                modifier = Modifier.fillMaxSize()
                                                            )
                                                        } else {
                                                            Icon(
                                                                imageVector = Icons.Rounded.Podcasts,
                                                                contentDescription = null,
                                                                tint = Color(0xFF1ED760),
                                                                modifier = Modifier.size(26.dp)
                                                            )
                                                        }
                                                    }
                                                    Spacer(modifier = Modifier.width(12.dp))
                                                    Column(modifier = Modifier.weight(1f)) {
                                                        Text(
                                                            text = show.title,
                                                            color = Color.White,
                                                            fontWeight = FontWeight.Bold,
                                                            fontSize = 15.sp,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                        Spacer(modifier = Modifier.height(2.dp))
                                                        Text(
                                                            text = show.creator.ifBlank { "Creador de Podcast" },
                                                            color = Color(0xFF1ED760),
                                                            fontSize = 12.sp,
                                                            fontWeight = FontWeight.SemiBold,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                        Spacer(modifier = Modifier.height(2.dp))
                                                        Text(
                                                            text = if (show.browseId.isNotBlank()) "Tocar para ver episodios del canal" else "Tocar para escuchar episodio destacado",
                                                            color = Color.Gray,
                                                            fontSize = 11.sp,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                    }
                                                    if (show.browseId.isNotBlank()) {
                                                        IconButton(
                                                            onClick = {
                                                                coroutineScope.launch {
                                                                    PodcastsStore.toggleFollow(
                                                                        context,
                                                                        FollowedPodcast(
                                                                            browseId = show.browseId,
                                                                            title = show.title,
                                                                            subtitle = show.creator,
                                                                            thumbnail = show.thumbnail,
                                                                            followedAt = System.currentTimeMillis()
                                                                        )
                                                                    )
                                                                }
                                                            }
                                                        ) {
                                                            Icon(
                                                                imageVector = if (isShowFollowed) Icons.Rounded.Check else Icons.Rounded.Add,
                                                                contentDescription = if (isShowFollowed) "Siguiendo" else "Seguir podcast",
                                                                tint = if (isShowFollowed) Color(
                                                                    0xFF1ED760
                                                                ) else Color.White
                                                            )
                                                        }
                                                    } else if (show.sampleEpisode != null) {
                                                        IconButton(
                                                            onClick = {
                                                                onSongClick(
                                                                    listOf(show.sampleEpisode),
                                                                    0
                                                                )
                                                            }
                                                        ) {
                                                            Icon(
                                                                imageVector = Icons.Rounded.PlayArrow,
                                                                contentDescription = "Escuchar",
                                                                tint = Color(0xFF1ED760)
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }

                                        if (similarEpisodesFromOthers.isNotEmpty()) {
                                            Spacer(modifier = Modifier.height(8.dp))
                                            Text(
                                                text = "Episodios de otros creadores sobre temas afines",
                                                color = Color.White,
                                                fontSize = 16.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                            similarEpisodesFromOthers.forEachIndexed { idx, ep ->
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .clip(RoundedCornerShape(12.dp))
                                                        .background(Color(0xFF1C1C1C))
                                                        .clickable {
                                                            onSongClick(
                                                                similarEpisodesFromOthers,
                                                                idx
                                                            )
                                                        }
                                                        .padding(12.dp),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    AsyncImage(
                                                        model = ep.thumbnail,
                                                        contentDescription = ep.title,
                                                        contentScale = ContentScale.Crop,
                                                        modifier = Modifier
                                                            .size(54.dp)
                                                            .clip(RoundedCornerShape(8.dp))
                                                            .background(Color.DarkGray)
                                                    )
                                                    Spacer(modifier = Modifier.width(12.dp))
                                                    Column(modifier = Modifier.weight(1f)) {
                                                        Text(
                                                            text = ep.title,
                                                            color = Color.White,
                                                            fontWeight = FontWeight.SemiBold,
                                                            fontSize = 14.sp,
                                                            maxLines = 2,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                        Spacer(modifier = Modifier.height(2.dp))
                                                        Text(
                                                            text = listOfNotNull(
                                                                ep.artist.takeIf { it.isNotBlank() },
                                                                ep.durationText.takeIf { it.isNotBlank() }
                                                            ).joinToString(" • "),
                                                            color = Color(0xFF1ED760),
                                                            fontSize = 12.sp,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                    }
                                                    Icon(
                                                        imageVector = Icons.Rounded.PlayArrow,
                                                        contentDescription = "Reproducir",
                                                        tint = Color(0xFF1ED760)
                                                    )
                                                }
                                            }
                                        }

                                        if (similarShows.isEmpty() && similarEpisodesFromOthers.isEmpty()) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(vertical = 32.dp),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    text = "No se encontraron otros creadores similares en este momento.",
                                                    color = Color.Gray,
                                                    fontSize = 14.sp,
                                                    textAlign = TextAlign.Center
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
    }

    if (showRatingDialog && details != null) {
        var tempRating by remember { mutableIntStateOf(if (userRating > 0) userRating else 5) }
        AlertDialog(
            onDismissRequest = { showRatingDialog = false },
            containerColor = Color(0xFF1B1B1B),
            title = {
                Text("Calificar podcast", color = Color.White, fontWeight = FontWeight.ExtraBold)
            },
            text = {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = details!!.name,
                        color = Color(0xFFB3B3B3),
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (star in 1..5) {
                            IconButton(onClick = { tempRating = star }) {
                                Icon(
                                    imageVector = if (star <= tempRating) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                                    contentDescription = "$star estrellas",
                                    tint = Color(0xFFF59E0B),
                                    modifier = Modifier.size(36.dp)
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        userRating = tempRating
                        extraPrefs.edit().putInt("rating_$activeBrowseId", tempRating).apply()
                        showRatingDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFF1ED760),
                        contentColor = Color.Black
                    )
                ) {
                    Text("Guardar", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showRatingDialog = false }) {
                    Text("Cancelar", color = Color.Gray)
                }
            }
        )
    }

    if (showNuvoxCodeDialog && details != null) {
        val podcastDetails = details!!
        AlertDialog(
            onDismissRequest = { showNuvoxCodeDialog = false },
            containerColor = Color(0xFF161616),
            shape = RoundedCornerShape(24.dp),
            title = {
                Text(
                    text = "Código Nuvox",
                    color = Color.White,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 18.sp
                )
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color(0xFF1D3B2A), Color(0xFF121212))
                            )
                        )
                        .border(
                            1.dp,
                            Color(0xFF1ED760).copy(alpha = 0.45f),
                            RoundedCornerShape(20.dp)
                        )
                        .padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    AsyncImage(
                        model = podcastDetails.thumbnail.upscaledCover(),
                        contentDescription = podcastDetails.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(130.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(0xFF2A2A2A))
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    Text(
                        text = podcastDetails.name,
                        color = Color.White,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.ExtraBold,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(50))
                            .background(Color(0xFF1ED760))
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.GraphicEq,
                            contentDescription = null,
                            tint = Color.Black,
                            modifier = Modifier.size(20.dp)
                        )
                        for (i in 0 until 18) {
                            val h = 8 + (abs((activeBrowseId.hashCode() + i * 31)) % 18)
                            Box(
                                modifier = Modifier
                                    .width(3.dp)
                                    .height(h.dp)
                                    .clip(CircleShape)
                                    .background(Color.Black)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "NUVOX • ${activeBrowseId.take(10).uppercase()}",
                        color = Color(0xFFA7A7A7),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showNuvoxCodeDialog = false
                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(
                                Intent.EXTRA_TEXT,
                                "🎙️ Escuchá \"${podcastDetails.name}\" en Nuvox [Código: ${
                                    activeBrowseId.take(
                                        10
                                    ).uppercase()
                                }]\nhttps://music.youtube.com/browse/$activeBrowseId"
                            )
                        }
                        context.startActivity(
                            Intent.createChooser(
                                shareIntent,
                                "Compartir Código Nuvox"
                            )
                        )
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFF1ED760),
                        contentColor = Color.Black
                    )
                ) {
                    Icon(
                        Icons.Rounded.Share,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Compartir tarjeta", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { showNuvoxCodeDialog = false }) {
                    Text("Cerrar", color = Color.White)
                }
            }
        )
    }
}

/**
 * Extrae palabras clave del nombre del podcast y de sus episodios recientes para buscar
 * otros programas y creadores de podcasts similares en YouTube Music, excluyendo el actual.
 */
private fun discoverSimilarPodcastCreators(
    currentBrowseId: String,
    currentPodcastName: String,
    sampleEpisodeTitles: List<String>
): Pair<List<SimilarPodcastShow>, List<SearchResult>> {
    val cleanCurrentName = currentPodcastName.trim()
    val stopWords = setOf(
        "podcast", "podcasts", "episodio", "capitulo", "capítulo", "programa",
        "oficial", "official", "con", "del", "las", "los", "una", "por", "para",
        "the", "and", "with", "show", "radio", "en", "de", "la", "el", "y"
    )

    val topicKeywords = (cleanCurrentName.split(Regex("[^\\p{L}\\p{N}]+")) +
            sampleEpisodeTitles.flatMap { it.split(Regex("[^\\p{L}\\p{N}]+")) })
        .map { it.trim() }
        .filter { it.length >= 4 && it.lowercase() !in stopWords }
        .distinctBy { it.lowercase() }
        .take(4)

    val queries = buildList {
        add("$cleanCurrentName podcast similares")
        if (topicKeywords.isNotEmpty()) {
            add("podcast ${topicKeywords.take(2).joinToString(" ")}")
        }
        if (topicKeywords.size >= 3) {
            add("podcast en español ${topicKeywords.drop(1).take(2).joinToString(" ")}")
        } else {
            add("podcasts recomendados $cleanCurrentName")
        }
    }.distinct()

    val showsMap = LinkedHashMap<String, SimilarPodcastShow>()
    val episodesList = mutableListOf<SearchResult>()

    // 1. Consulta directa de programas (MPSP...) a la API de YouTube Music (filtros de Podcasts y General)
    for (q in queries) {
        val fetchedShows = fetchYtMusicPodcastShows(q)
        for (show in fetchedShows) {
            val isSameShow = show.browseId == currentBrowseId ||
                    show.title.equals(cleanCurrentName, ignoreCase = true) ||
                    show.creator.equals(cleanCurrentName, ignoreCase = true)
            if (!isSameShow && !showsMap.containsKey(show.browseId)) {
                showsMap[show.browseId] = show
            }
        }
        if (showsMap.size >= 10) break
    }

    // 2. Fallback / complemento: si el método searchPodcasts existe en YTMusicApi por reflexión, también lo suma
    runCatching {
        val apiClass = YTMusicApi::class.java
        val instance = apiClass.getDeclaredField("INSTANCE").apply { isAccessible = true }.get(null)
        val method = apiClass.methods.firstOrNull {
            it.name.contains("Podcast", ignoreCase = true) &&
                    it.name.contains("search", ignoreCase = true) &&
                    it.parameterTypes.size == 1 &&
                    it.parameterTypes[0] == String::class.java
        }
        if (method != null) {
            for (q in queries.take(2)) {
                val res = method.invoke(instance, q) as? Iterable<*> ?: continue
                for (item in res) {
                    if (item == null) continue
                    val itemClass = item.javaClass
                    val bId = runCatching {
                        itemClass.getMethod("getBrowseId").invoke(item) as? String
                    }.getOrNull().orEmpty()
                    val title = runCatching {
                        itemClass.getMethod("getTitle").invoke(item) as? String
                    }.getOrNull().orEmpty()
                    val subtitle = runCatching {
                        itemClass.getMethod("getSubtitle").invoke(item) as? String
                    }.getOrNull().orEmpty()
                    val thumb = runCatching {
                        itemClass.getMethod("getThumbnail").invoke(item) as? String
                    }.getOrNull().orEmpty()
                    val isSame =
                        bId == currentBrowseId || title.equals(cleanCurrentName, ignoreCase = true)
                    if (bId.isNotBlank() && title.isNotBlank() && !isSame && !showsMap.containsKey(
                            bId
                        )
                    ) {
                        showsMap[bId] = SimilarPodcastShow(
                            browseId = bId,
                            title = title,
                            creator = subtitle,
                            thumbnail = thumb
                        )
                    }
                }
            }
        }
    }

    // 3. Busca episodios de otros creadores sobre la misma temática para agrupar creadores y episodios
    val seenCreators = mutableSetOf(cleanCurrentName.lowercase())
    showsMap.values.forEach { seenCreators.add(it.title.lowercase()) }

    for (q in queries.take(2)) {
        val searchResults = runCatching { fetchYtMusicPodcastEpisodes(q) }.getOrDefault(emptyList())
        for (sr in searchResults) {
            val creator = sr.artist.trim()
            val isCurrentCreator = creator.equals(cleanCurrentName, ignoreCase = true) ||
                    creator.contains(cleanCurrentName, ignoreCase = true) ||
                    cleanCurrentName.contains(creator, ignoreCase = true)
            if (isCurrentCreator || creator.isBlank()) continue

            if (episodesList.none { it.videoId == sr.videoId } && episodesList.size < 8) {
                episodesList.add(sr)
            }

            val creatorKey = "creator_${creator.lowercase()}"
            if (creator.lowercase() !in seenCreators && showsMap.size < 10) {
                seenCreators.add(creator.lowercase())
                showsMap[creatorKey] = SimilarPodcastShow(
                    browseId = "",
                    title = creator,
                    creator = "Creador relacionado • ${sr.title}",
                    thumbnail = sr.thumbnail,
                    sampleEpisode = sr
                )
            }
        }
    }

    return showsMap.values.toList() to episodesList
}

/**
 * Consulta la API interna de YouTube Music buscando programas de Podcast (MPSP / VL)
 * relacionados con la consulta.
 */
private fun fetchYtMusicPodcastShows(query: String): List<SimilarPodcastShow> {
    val results = mutableListOf<SimilarPodcastShow>()
    try {
        val url =
            URI.create("https://music.youtube.com/youtubei/v1/search?prettyPrint=false").toURL()
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = 7_000
            readTimeout = 7_000
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64)")
        }

        val payload = JSONObject().apply {
            put("context", JSONObject().apply {
                put("client", JSONObject().apply {
                    put("clientName", "WEB_REMIX")
                    put("clientVersion", "1.20240501.01.00")
                    put("hl", "es")
                    put("gl", AppSettings.catalogCountry.ifBlank { "AR" })
                })
            })
            put("query", query)
        }

        conn.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
        if (conn.responseCode in 200..299) {
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            val root = JSONObject(body)
            collectPodcastRenderers(root, results)
        }
        conn.disconnect()
    } catch (_: Exception) {
    }
    return results.distinctBy { it.browseId }
}

private fun collectPodcastRenderers(node: Any?, out: MutableList<SimilarPodcastShow>) {
    when (node) {
        is JSONObject -> {
            if (node.has("musicResponsiveListItemRenderer")) {
                parseResponsiveItemForPodcastShow(
                    node.optJSONObject("musicResponsiveListItemRenderer"),
                    out
                )
            }
            if (node.has("musicTwoRowItemRenderer")) {
                parseTwoRowItemForPodcastShow(node.optJSONObject("musicTwoRowItemRenderer"), out)
            }
            val keys = node.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                collectPodcastRenderers(node.opt(k), out)
            }
        }

        is JSONArray -> {
            for (i in 0 until node.length()) {
                collectPodcastRenderers(node.opt(i), out)
            }
        }
    }
}

private fun parseTwoRowItemForPodcastShow(
    renderer: JSONObject?,
    out: MutableList<SimilarPodcastShow>
) {
    if (renderer == null) return
    val browseId = renderer.optJSONObject("navigationEndpoint")
        ?.optJSONObject("browseEndpoint")
        ?.optString("browseId")
        .orEmpty()

    if (!browseId.startsWith("MPSP") && !browseId.startsWith("VL")) return

    val title = extractRunsText(renderer.optJSONObject("title"))
    val subtitle = extractRunsText(renderer.optJSONObject("subtitle"))
    val thumb = extractBestThumbnail(
        renderer.optJSONObject("thumbnailRenderer")
            ?.optJSONObject("musicThumbnailRenderer")
            ?.optJSONObject("thumbnail")
    )
    if (title.isNotBlank()) {
        out.add(
            SimilarPodcastShow(
                browseId = browseId,
                title = title,
                creator = subtitle.replace("Podcast • ", "").trim(),
                thumbnail = thumb
            )
        )
    }
}

private fun parseResponsiveItemForPodcastShow(
    renderer: JSONObject?,
    out: MutableList<SimilarPodcastShow>
) {
    if (renderer == null) return
    val directBrowseId = renderer.optJSONObject("navigationEndpoint")
        ?.optJSONObject("browseEndpoint")
        ?.optString("browseId")
        .orEmpty()

    val flexColumns = renderer.optJSONArray("flexColumns") ?: return
    val titleObj = flexColumns.optJSONObject(0)
        ?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")
        ?.optJSONObject("text")
    val subtitleObj = flexColumns.optJSONObject(1)
        ?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")
        ?.optJSONObject("text")

    val title = extractRunsText(titleObj)
    val subtitle = extractRunsText(subtitleObj)

    var browseId = directBrowseId
    if (browseId.isBlank()) {
        browseId =
            findPodcastBrowseIdInRuns(titleObj) ?: findPodcastBrowseIdInRuns(subtitleObj) ?: ""
    }

    if (!browseId.startsWith("MPSP") && !browseId.startsWith("VL") && !subtitle.contains(
            "Podcast",
            ignoreCase = true
        )
    ) {
        return
    }
    if (browseId.isBlank()) return

    val thumb = extractBestThumbnail(
        renderer.optJSONObject("thumbnail")
            ?.optJSONObject("musicThumbnailRenderer")
            ?.optJSONObject("thumbnail")
    )

    if (title.isNotBlank()) {
        out.add(
            SimilarPodcastShow(
                browseId = browseId,
                title = title,
                creator = subtitle.replace("Podcast • ", "").replace("Episodio • ", "").trim(),
                thumbnail = thumb
            )
        )
    }
}

private fun fetchYtMusicPodcastEpisodes(query: String): List<SearchResult> {
    val episodes = mutableListOf<SearchResult>()
    try {
        val url =
            URI.create("https://music.youtube.com/youtubei/v1/search?prettyPrint=false").toURL()
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = 7_000
            readTimeout = 7_000
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64)")
        }

        val payload = JSONObject().apply {
            put("context", JSONObject().apply {
                put("client", JSONObject().apply {
                    put("clientName", "WEB_REMIX")
                    put("clientVersion", "1.20240501.01.00")
                    put("hl", "es")
                    put("gl", AppSettings.catalogCountry.ifBlank { "AR" })
                })
            })
            put("query", query)
        }

        conn.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
        if (conn.responseCode in 200..299) {
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            val root = JSONObject(body)
            collectEpisodeItems(root, episodes)
        }
        conn.disconnect()
    } catch (_: Exception) {
    }
    return episodes.distinctBy { it.videoId }
}

private fun collectEpisodeItems(node: Any?, out: MutableList<SearchResult>) {
    when (node) {
        is JSONObject -> {
            if (node.has("musicResponsiveListItemRenderer")) {
                val renderer = node.optJSONObject("musicResponsiveListItemRenderer")
                val videoId = renderer?.optJSONObject("playlistItemData")?.optString("videoId")
                    ?: renderer?.optJSONObject("navigationEndpoint")?.optJSONObject("watchEndpoint")
                        ?.optString("videoId")
                    ?: ""
                if (videoId.isNotBlank()) {
                    val flexColumns = renderer?.optJSONArray("flexColumns")
                    val title = extractRunsText(
                        flexColumns?.optJSONObject(0)
                            ?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")
                            ?.optJSONObject("text")
                    )
                    val subtitle = extractRunsText(
                        flexColumns?.optJSONObject(1)
                            ?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")
                            ?.optJSONObject("text")
                    )
                    val thumb = extractBestThumbnail(
                        renderer?.optJSONObject("thumbnail")
                            ?.optJSONObject("musicThumbnailRenderer")
                            ?.optJSONObject("thumbnail")
                    )
                    val parts = subtitle.split("•").map { it.trim() }.filter { it.isNotBlank() }
                    val creator = parts.firstOrNull {
                        !it.equals("Episodio", ignoreCase = true) &&
                                !it.equals("Podcast", ignoreCase = true) &&
                                !it.equals("Video", ignoreCase = true)
                    } ?: parts.firstOrNull().orEmpty()
                    val durationText =
                        parts.lastOrNull { it.contains(":") || it.contains("min") }.orEmpty()

                    if (title.isNotBlank() && creator.isNotBlank()) {
                        out.add(
                            SearchResult(
                                videoId = videoId,
                                title = title,
                                artist = creator,
                                duration = 0,
                                thumbnail = thumb,
                                views = "",
                                durationText = durationText,
                                publishedTime = ""
                            )
                        )
                    }
                }
            }
            val keys = node.keys()
            while (keys.hasNext()) {
                collectEpisodeItems(node.opt(keys.next()), out)
            }
        }

        is JSONArray -> {
            for (i in 0 until node.length()) {
                collectEpisodeItems(node.opt(i), out)
            }
        }
    }
}

private fun findPodcastBrowseIdInRuns(textObj: JSONObject?): String? {
    val runs = textObj?.optJSONArray("runs") ?: return null
    for (i in 0 until runs.length()) {
        val bId = runs.optJSONObject(i)
            ?.optJSONObject("navigationEndpoint")
            ?.optJSONObject("browseEndpoint")
            ?.optString("browseId")
            .orEmpty()
        if (bId.startsWith("MPSP") || bId.startsWith("VL")) return bId
    }
    return null
}

private fun extractRunsText(textObj: JSONObject?): String {
    val runs = textObj?.optJSONArray("runs") ?: return ""
    val sb = StringBuilder()
    for (i in 0 until runs.length()) {
        sb.append(runs.optJSONObject(i)?.optString("text").orEmpty())
    }
    return sb.toString().trim()
}

private fun extractBestThumbnail(thumbnailObj: JSONObject?): String {
    val arr = thumbnailObj?.optJSONArray("thumbnails") ?: return ""
    if (arr.length() == 0) return ""
    return arr.optJSONObject(arr.length() - 1)?.optString("url").orEmpty()
}

private fun PodcastEpisode.toSearchResult(channelName: String): SearchResult = SearchResult(
    videoId = videoId,
    title = title,
    artist = channelName,
    duration = 0,
    thumbnail = thumbnail,
    views = "",
    durationText = durationText ?: "",
    publishedTime = publishedText ?: ""
)

private fun canUsePreview(context: Context): Boolean {
    if (AppSettings.podcastPreviewOnMetered) return true
    return try {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val metered = cm?.isActiveNetworkMetered ?: false
        !metered
    } catch (e: Exception) {
        true
    }
}

@Composable
private fun FeaturedEpisodeCard(
    episode: PodcastEpisode,
    label: String,
    previewUrl: String?,
    isCurrent: Boolean,
    isFinished: Boolean,
    isDownloaded: Boolean,
    progress: EpisodeProgress?,
    onClick: () -> Unit,
    onToggleFinished: () -> Unit,
    onDownloadClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0xFF2A2A2A))
        ) {
            if (episode.thumbnail.isNotBlank()) {
                AsyncImage(
                    model = episode.thumbnail.upscaledCover(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
            if (previewUrl != null) {
                EpisodePreviewVideo(url = previewUrl, modifier = Modifier.matchParentSize())
            }
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Transparent, Color(0xCC000000))
                        )
                    )
            )
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(12.dp)
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF1DB954)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Rounded.PlayArrow,
                    contentDescription = "Reproducir",
                    tint = Color.Black,
                    modifier = Modifier.size(30.dp)
                )
            }
            val duration = episode.durationText?.takeIf { it.isNotBlank() }
            if (duration != null) {
                Text(
                    text = duration,
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(12.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color(0xB3000000))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
            if (progress != null && !isFinished) {
                EpisodeProgressBar(
                    fraction = progress.fraction,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                )
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            val titleColor by animateColorAsState(
                targetValue = if (isCurrent) Color(0xFF1DB954) else Color.White,
                label = "featuredTitleColor"
            )
            Text(
                text = episode.title,
                color = titleColor,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = onToggleFinished, modifier = Modifier.size(34.dp)) {
                Icon(
                    imageVector = if (isFinished) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                    contentDescription = "Marcar como finalizado",
                    tint = if (isFinished) Color(0xFF1ED760) else Color.Gray,
                    modifier = Modifier.size(20.dp)
                )
            }
            IconButton(onClick = onDownloadClick, modifier = Modifier.size(34.dp)) {
                Icon(
                    imageVector = if (isDownloaded) Icons.Rounded.DownloadDone else Icons.Rounded.Download,
                    contentDescription = "Descargar episodio",
                    tint = if (isDownloaded) Color(0xFF1ED760) else Color.Gray,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
        val metaParts = listOfNotNull(
            label,
            episode.publishedText?.takeIf { it.isNotBlank() },
            if (isFinished) "Finalizado ✓" else progressLabel(progress)
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = metaParts.joinToString(" • "),
            color = if (isFinished) Color(0xFF1ED760) else Color.Gray,
            fontSize = 12.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        val description = episode.description?.takeIf { it.isNotBlank() }
        if (description != null) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = description,
                color = Color(0xFFB3B3B3),
                fontSize = 13.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun EpisodePreviewVideo(url: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current

    var firstFrameShown by remember(url) { mutableStateOf(false) }
    val videoAlpha by animateFloatAsState(
        targetValue = if (firstFrameShown) 1f else 0f,
        animationSpec = tween(durationMillis = 400),
        label = "previewAlpha"
    )

    val startMs = remember(url) { longArrayOf(PREVIEW_START_MS) }

    val player = remember(url) {
        ExoPlayer.Builder(context).build().apply {
            volume = 0f
            trackSelectionParameters = trackSelectionParameters.buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true)
                .build()
            setMediaItem(MediaItem.fromUri(url), PREVIEW_START_MS)
            prepare()
            playWhenReady = true
        }
    }

    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onRenderedFirstFrame() {
                firstFrameShown = true
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_ENDED) {
                    startMs[0] = 0L
                    player.seekTo(0L)
                    player.play()
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                firstFrameShown = false
            }
        }
        player.addListener(listener)
        onDispose {
            player.removeListener(listener)
            player.release()
        }
    }

    LaunchedEffect(player) {
        while (true) {
            delay(500)
            if (player.currentPosition >= startMs[0] + PREVIEW_LOOP_MS) {
                player.seekTo(startMs[0])
            }
        }
    }

    val lifecycleOwner = context as? LifecycleOwner
    DisposableEffect(lifecycleOwner, player) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> player.pause()
                Lifecycle.Event.ON_RESUME -> player.play()
                else -> Unit
            }
        }
        lifecycleOwner?.lifecycle?.addObserver(observer)
        onDispose { lifecycleOwner?.lifecycle?.removeObserver(observer) }
    }

    AndroidView(
        modifier = modifier.alpha(videoAlpha),
        factory = { ctx -> TextureView(ctx).also { player.setVideoTextureView(it) } }
    )
}

@Composable
private fun EpisodeProgressBar(fraction: Float, modifier: Modifier = Modifier) {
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

private fun progressLabel(progress: EpisodeProgress?): String? = when {
    progress == null -> null
    progress.isFinished -> "Escuchado"
    else -> "Quedan ${formatRemaining(progress.remainingMs)}"
}

private fun formatRemaining(ms: Long): String {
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

@Composable
private fun PodcastEpisodeRow(
    episode: PodcastEpisode,
    isCurrent: Boolean,
    isUpcoming: Boolean,
    isFinished: Boolean,
    isDownloaded: Boolean,
    progress: EpisodeProgress?,
    onClick: () -> Unit,
    onToggleFinished: () -> Unit,
    onDownloadClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(Color(0xFF2A2A2A)),
            contentAlignment = Alignment.Center
        ) {
            if (episode.thumbnail.isNotBlank()) {
                AsyncImage(
                    model = episode.thumbnail,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Icon(
                    Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    tint = Color.Gray,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            val titleColor by animateColorAsState(
                targetValue = when {
                    isCurrent -> Color(0xFF1DB954)
                    isFinished -> Color(0xFF9CA3AF)
                    else -> Color.White
                },
                label = "rowTitleColor"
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
                when {
                    isUpcoming -> "Aún no disponible"
                    isFinished -> "Finalizado ✓"
                    else -> progressLabel(progress)
                        ?: episode.durationText?.takeIf { it.isNotBlank() }
                }
            )
            if (metaParts.isNotEmpty()) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = metaParts.joinToString(" • "),
                    color = if (isFinished) Color(0xFF1ED760) else Color.Gray,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (progress != null && !isFinished) {
                Spacer(modifier = Modifier.height(6.dp))
                EpisodeProgressBar(
                    fraction = progress.fraction,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(2.dp))
                )
            }
        }
        IconButton(onClick = onToggleFinished, modifier = Modifier.size(32.dp)) {
            Icon(
                imageVector = if (isFinished) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                contentDescription = if (isFinished) "Desmarcar finalizado" else "Marcar como finalizado",
                tint = if (isFinished) Color(0xFF1ED760) else Color.Gray,
                modifier = Modifier.size(18.dp)
            )
        }
        IconButton(onClick = onDownloadClick, modifier = Modifier.size(32.dp)) {
            Icon(
                imageVector = if (isDownloaded) Icons.Rounded.DownloadDone else Icons.Rounded.Download,
                contentDescription = "Descargar",
                tint = if (isDownloaded) Color(0xFF1ED760) else Color.Gray,
                modifier = Modifier.size(18.dp)
            )
        }
        Spacer(modifier = Modifier.width(2.dp))
        Icon(
            Icons.Rounded.PlayArrow,
            contentDescription = "Reproducir",
            tint = if (isUpcoming) Color.Gray else Color(0xFF1DB954),
            modifier = Modifier
                .size(26.dp)
                .clip(CircleShape)
        )
    }
}