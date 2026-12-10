package com.marco.nuvox.desktop

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Podcasts
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.marco.nuvox.data.MixedSearchItem
import com.marco.nuvox.data.MoodGenreCategory
import com.marco.nuvox.data.MoodGenreSection
import com.marco.nuvox.data.PodcastDiscovery
import com.marco.nuvox.data.PodcastEpisode
import com.marco.nuvox.data.PodcastIdeaSection
import com.marco.nuvox.data.PodcastResult
import com.marco.nuvox.data.RecentSong
import com.marco.nuvox.data.SearchDiscoveryCatalog
import com.marco.nuvox.data.SearchDiscoveryCatalog.AudiobookCategoryCatalog
import com.marco.nuvox.data.SearchDiscoveryCatalog.AudiobookCategorySpec
import com.marco.nuvox.data.SearchDiscoveryCatalog.ExploreHubKind
import com.marco.nuvox.data.SearchDiscoveryCatalog.ExploreHubSpec
import com.marco.nuvox.data.SearchDiscoveryCatalog.FeaturedAudiobookPreviewSpec
import com.marco.nuvox.data.SearchDiscoveryCatalog.HashtagDiscoverySpec
import com.marco.nuvox.data.SearchDiscoveryCatalog.LiveConcertEventSpec
import com.marco.nuvox.data.SearchDiscoveryCatalog.LiveSessionPresetSpec
import com.marco.nuvox.data.SearchDiscoveryCatalog.LiveVenueSpec
import com.marco.nuvox.data.SearchDiscoveryCatalog.PodcastCategorySpec
import com.marco.nuvox.data.SearchDiscoveryCatalog.PodcastChartEntry
import com.marco.nuvox.data.SearchDiscoveryCatalog.PodcastRankMovement
import com.marco.nuvox.data.SearchDiscoveryCatalog.SearchFilterCategory
import com.marco.nuvox.data.SearchDiscoveryCatalog.SongQuickFilterKind
import com.marco.nuvox.data.SearchHistoryStore
import com.marco.nuvox.data.SearchKind
import com.marco.nuvox.data.SearchRecentsStore
import com.marco.nuvox.data.SearchResult
import com.marco.nuvox.data.SpotifyLinkResolver
import com.marco.nuvox.data.SpotifyPlaylistImporter
import com.marco.nuvox.data.YTMusicApi
import com.marco.nuvox.data.toFavoriteSong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

internal object DesktopDiscoveryCache {
    private val coverUrls = ConcurrentHashMap<String, String>()
    private val coverLimiter = Semaphore(4)
    private val moodSectionsByCountry = ConcurrentHashMap<String, List<MoodGenreSection>>()
    val audiobookCategories = ConcurrentHashMap<String, AudiobookCategoryCatalog>()

    fun getCover(key: String): String? = coverUrls[key]

    suspend fun loadCover(key: String, fetch: suspend () -> String): String {
        coverUrls[key]?.let { return it }
        val resolved = coverLimiter.withPermit {
            withContext(Dispatchers.IO) { runCatching { fetch() }.getOrDefault("") }
        }
        if (resolved.isNotBlank()) coverUrls[key] = resolved
        return resolved
    }

    suspend fun getMoodSections(country: String = YTMusicApi.currentCatalogCountry()): List<MoodGenreSection> {
        moodSectionsByCountry[country]?.let { if (it.isNotEmpty()) return it }
        val loaded = YTMusicApi.getMoodsAndGenres()
        if (loaded.isNotEmpty()) moodSectionsByCountry[country] = loaded
        return loaded
    }

    fun cachedMoodSections(country: String = YTMusicApi.currentCatalogCountry()): List<MoodGenreSection> =
        moodSectionsByCountry[country].orEmpty()

    fun clear() {
        coverUrls.clear()
        moodSectionsByCountry.clear()
        audiobookCategories.clear()
    }
}

internal fun SearchResult.toDesktopSong(): Song = Song(
    videoId = videoId,
    title = title,
    artist = artist,
    thumbnail = thumbnail,
    durationSec = duration,
    toFav = { toFavoriteSong() },
    durationText = durationText.ifBlank { null },
    publishedText = publishedTime.ifBlank { null }
)

private fun hubIcon(kind: ExploreHubKind): ImageVector = when (kind) {
    ExploreHubKind.MUSIC -> Icons.Filled.MusicNote
    ExploreHubKind.PODCASTS -> Icons.Filled.Mic
    ExploreHubKind.AUDIOBOOKS -> Icons.AutoMirrored.Filled.MenuBook
    ExploreHubKind.LIVE_SESSIONS -> Icons.Rounded.AutoAwesome
}

private fun openPodcastCategoryRoute(cat: PodcastCategorySpec, open: (Route) -> Unit) {
    when {
        cat.isRanking -> open(Route.PodcastRanking)
        cat.isNewReleases -> open(Route.PodcastNew)
        else -> open(Route.PodcastCategory(cat.title, cat.query, cat.colorArgb))
    }
}

private fun openExploreHub(kind: ExploreHubKind, open: (Route) -> Unit, goSection: (Int) -> Unit) {
    when (kind) {
        ExploreHubKind.MUSIC -> goSection(3)
        ExploreHubKind.PODCASTS -> open(Route.PodcastsExplore)
        ExploreHubKind.AUDIOBOOKS -> open(Route.AudiobooksExplore)
        ExploreHubKind.LIVE_SESSIONS -> open(Route.LiveSessions)
    }
}

// ───────────────────────────── Shared Visual Primitives ─────────────────────────────

@Composable
internal fun SpotifyCategoryTile(
    title: String,
    subtitle: String = "",
    colorArgb: Long,
    coverUrl: String = "",
    icon: ImageVector? = null,
    height: Dp = 104.dp,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val reducedMotion = DesktopLayoutPreferences.reduceMotion
    val baseColor = Color(colorArgb or 0xFF000000L)
    val darkStop = lerp(baseColor, Color.Black, 0.34f)
    val borderTarget = if (hovered) Color.White.copy(alpha = 0.50f) else Color.White.copy(alpha = 0.08f)
    val borderColor by animateColorAsState(
        targetValue = borderTarget,
        animationSpec = if (reducedMotion) snap() else tween(140),
        label = "TileBorder"
    )
    val scrimAlpha = if (hovered) 0.09f else 0f
    val shape = RoundedCornerShape(14.dp)

    Box(
        modifier = modifier
            .heightIn(min = height)
            .clip(shape)
            .hoverable(interaction)
            .background(Brush.linearGradient(listOf(baseColor, darkStop)))
            .background(Color.White.copy(alpha = scrimAlpha))
            .border(1.dp, borderColor, shape)
            .clickable(role = Role.Button, onClick = onClick)
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(start = 14.dp, top = 12.dp, bottom = 12.dp, end = 72.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = title,
                color = Color.White,
                fontSize = 15.sp,
                fontWeight = FontWeight.ExtraBold,
                lineHeight = 18.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (subtitle.isNotBlank()) {
                Text(
                    text = subtitle,
                    color = Color.White.copy(alpha = 0.84f),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Box(
            modifier = Modifier
                .size(62.dp)
                .align(Alignment.BottomEnd)
                .offset(x = 12.dp, y = 8.dp)
                .rotate(22f)
                .clip(RoundedCornerShape(10.dp))
                .background(Color.Black.copy(alpha = 0.28f)),
            contentAlignment = Alignment.Center
        ) {
            if (coverUrl.isNotBlank()) {
                RemoteImage(coverUrl, Modifier.fillMaxSize())
                if (icon != null) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(4.dp)
                            .size(20.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.68f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(12.dp))
                    }
                }
            } else if (icon != null) {
                Icon(
                    icon,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.90f),
                    modifier = Modifier.size(28.dp)
                )
            }
        }
    }
}

@Composable
private fun SpotifyHashtagDiscoveryCard(
    spec: HashtagDiscoverySpec,
    coverUrl: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val reducedMotion = DesktopLayoutPreferences.reduceMotion
    val borderTarget = if (hovered) Green.copy(alpha = 0.8f) else Color.White.copy(alpha = 0.08f)
    val borderColor by animateColorAsState(
        targetValue = borderTarget,
        animationSpec = if (reducedMotion) snap() else tween(140),
        label = "HashtagBorder"
    )
    val shape = RoundedCornerShape(14.dp)

    Box(
        modifier = modifier
            .heightIn(min = 188.dp)
            .clip(shape)
            .hoverable(interaction)
            .background(Color(spec.colorArgb or 0xFF000000L))
            .border(1.dp, borderColor, shape)
            .clickable(role = Role.Button, onClick = onClick)
    ) {
        if (coverUrl.isNotBlank()) {
            RemoteImage(coverUrl, Modifier.matchParentSize())
        }
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            Color.Black.copy(alpha = if (hovered) 0.08f else 0.16f),
                            Color.Black.copy(alpha = 0.42f),
                            Color.Black.copy(alpha = 0.88f)
                        )
                    )
                )
        )
        if (hovered) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(10.dp)
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(Green),
                contentAlignment = Alignment.Center
            ) {
                DesktopIcon(Icons.Filled.PlayArrow, contentDescription = null, tint = Color.Black, modifier = Modifier.size(20.dp))
            }
        }
        Text(
            text = spec.hashtag,
            color = Color.White,
            fontSize = 14.sp,
            fontWeight = FontWeight.ExtraBold,
            lineHeight = 18.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(14.dp)
        )
    }
}

@Composable
internal fun DesktopMoodCategoryTile(
    category: MoodGenreCategory,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val coverKey = "mood:${category.params.ifBlank { category.browseId }}"
    var cover by remember(coverKey) { mutableStateOf(DesktopDiscoveryCache.getCover(coverKey).orEmpty()) }
    LaunchedEffect(coverKey) {
        if (cover.isBlank() && category.params.isNotBlank()) {
            cover = DesktopDiscoveryCache.loadCover(coverKey) {
                YTMusicApi.getMoodCategoryPlaylists(category.params, category.browseId)
                    .firstOrNull { it.thumbnail.isNotBlank() }
                    ?.thumbnail
                    .orEmpty()
            }
        }
    }
    SpotifyCategoryTile(
        title = category.title,
        colorArgb = SearchDiscoveryCatalog.resolveMoodAccentColor(category.title, category.colorArgb),
        coverUrl = cover,
        height = 98.dp,
        modifier = modifier,
        onClick = onClick
    )
}

@Composable
private fun DesktopFilterPill(
    label: String,
    selected: Boolean,
    outlined: Boolean = false,
    onClick: () -> Unit
) {
    val bg = when {
        selected && outlined -> Green.copy(alpha = 0.22f)
        selected -> Green
        else -> CardBg
    }
    val fg = when {
        selected && outlined -> Green
        selected -> MaterialTheme.colorScheme.onPrimary
        else -> TextMain
    }
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(bg)
            .then(
                if (outlined) Modifier.border(1.dp, if (selected) Green else MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(50))
                else Modifier
            )
            .clickable(role = Role.Tab, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 7.dp)
    ) {
        Text(
            text = label,
            color = fg,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1
        )
    }
}

@Composable
private fun ResponsiveCardGridRows(
    count: Int,
    columns: Int,
    horizontalSpacing: Dp = 14.dp,
    verticalSpacing: Dp = 14.dp,
    cell: @Composable (index: Int, modifier: Modifier) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(verticalSpacing)) {
        (0 until count).chunked(columns).forEach { rowIndices ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(horizontalSpacing)
            ) {
                rowIndices.forEach { idx ->
                    cell(idx, Modifier.weight(1f))
                }
                repeat(columns - rowIndices.size) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

// ───────────────────────────── Desktop Search & Browse Screen ─────────────────────────────

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DesktopSearchScreen(
    player: PlayerController,
    favs: FavoritesController,
    open: (Route) -> Unit,
    goSection: (Int) -> Unit,
    searchState: GlobalSearchState,
    pending: PendingSearch? = null,
    onImportSpotify: (String) -> Unit,
    onPendingConsumed: () -> Unit = {}
) {
    val scope = rememberCoroutineScope()
    val query = searchState.text
    val trimmedQuery = query.trim()

    var selectedFilter by remember { mutableStateOf(SearchFilterCategory.ALL) }
    var quickFilter by remember { mutableStateOf(SongQuickFilterKind.ALL) }
    var searchRetryTick by remember { mutableIntStateOf(0) }
    var immediateTick by remember { mutableIntStateOf(0) }
    var lastImmediateHandled by remember { mutableIntStateOf(0) }

    var mixedItems by remember { mutableStateOf<List<MixedSearchItem>>(emptyList()) }
    var songResults by remember { mutableStateOf<List<Song>>(emptyList()) }
    var podcastShows by remember { mutableStateOf<List<PodcastResult>>(emptyList()) }
    var podcastEpisodes by remember { mutableStateOf<List<Song>>(emptyList()) }
    var audiobookResults by remember { mutableStateOf<List<Song>>(emptyList()) }
    var audiobookShows by remember { mutableStateOf<List<PodcastResult>>(emptyList()) }
    var liveSessionResults by remember { mutableStateOf<List<Song>>(emptyList()) }
    var suggestions by remember { mutableStateOf<List<String>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    val history by remember { SearchHistoryStore.getRecentSearches(dataDir) }.collectAsState(initial = emptyList())
    val tappedRecents by remember { SearchRecentsStore.getRecents(dataDir) }.collectAsState(initial = emptyList())

    // Moods & Genres shared across empty Browse view & GENRES filter
    var moodSections by remember {
        mutableStateOf(DesktopDiscoveryCache.cachedMoodSections())
    }
    var loadingMoods by remember { mutableStateOf(moodSections.isEmpty()) }
    var moodsError by remember { mutableStateOf(false) }

    // Cover state for Hubs and Hashtag cards
    var hubCovers by remember {
        mutableStateOf(
            SearchDiscoveryCatalog.topHubs.associate { hub ->
                hub.kind to DesktopDiscoveryCache.getCover("hub:${hub.kind.name}").orEmpty()
            }
        )
    }
    var hashtagCovers by remember {
        mutableStateOf(
            SearchDiscoveryCatalog.hashtagDiscoveryItems.associate { card ->
                card.query to DesktopDiscoveryCache.getCover("tag:${card.query}").orEmpty()
            }
        )
    }

    LaunchedEffect(Unit) {
        if (moodSections.isEmpty()) {
            loadingMoods = true
            moodsError = false
            try {
                val loaded = DesktopDiscoveryCache.getMoodSections()
                moodSections = loaded
                moodsError = loaded.isEmpty()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                moodsError = true
            } finally {
                loadingMoods = false
            }
        }
    }

    LaunchedEffect(Unit) {
        coroutineScope {
            SearchDiscoveryCatalog.hashtagDiscoveryItems.forEach { card ->
                launch {
                    val url = DesktopDiscoveryCache.loadCover("tag:${card.query}") {
                        YTMusicApi.searchSongs(card.query).firstOrNull { it.thumbnail.isNotBlank() }?.thumbnail.orEmpty()
                    }
                    if (url.isNotBlank()) {
                        hashtagCovers = hashtagCovers + (card.query to url)
                        if (card == SearchDiscoveryCatalog.hashtagDiscoveryItems.first() &&
                            hubCovers[ExploreHubKind.MUSIC].isNullOrBlank()
                        ) {
                            hubCovers = hubCovers + (ExploreHubKind.MUSIC to url)
                        }
                    }
                }
            }
            SearchDiscoveryCatalog.topHubs.forEach { hub ->
                launch {
                    val url = DesktopDiscoveryCache.loadCover("hub:${hub.kind.name}") {
                        if (hub.isPodcastQuery) {
                            PodcastDiscovery.searchPodcasts(hub.coverQuery)
                                .firstOrNull { it.thumbnail.isNotBlank() }
                                ?.thumbnail
                                .orEmpty()
                        } else {
                            YTMusicApi.searchSongs(hub.coverQuery)
                                .firstOrNull { it.thumbnail.isNotBlank() }
                                ?.thumbnail
                                .orEmpty()
                        }
                    }
                    if (url.isNotBlank()) {
                        hubCovers = hubCovers + (hub.kind to url)
                    }
                }
            }
        }
    }

    // Consume pending submission from top GlobalSearchBar (Enter / Suggestion pick)
    LaunchedEffect(pending) {
        val p = pending ?: return@LaunchedEffect
        onPendingConsumed()
        if (p.query.isNotBlank()) {
            searchState.text = p.query
            immediateTick++
            scope.launch {
                runCatching { SearchHistoryStore.addSearch(dataDir, p.query) }
            }
        }
    }

    // Autocomplete query chips while typing
    LaunchedEffect(trimmedQuery, selectedFilter) {
        if (trimmedQuery.length < 2 || selectedFilter == SearchFilterCategory.GENRES) {
            suggestions = emptyList()
            return@LaunchedEffect
        }
        delay(180)
        suggestions = try {
            YTMusicApi.getSearchSuggestions(trimmedQuery).filter { !it.equals(trimmedQuery, ignoreCase = true) }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
    }

    // Main reactive search effect tied to shared searchState.text + selectedFilter
    LaunchedEffect(trimmedQuery, selectedFilter, searchRetryTick, immediateTick) {
        val hadImmediate = immediateTick != lastImmediateHandled
        lastImmediateHandled = immediateTick
        error = null
        if (trimmedQuery.isBlank()) {
            mixedItems = emptyList()
            songResults = emptyList()
            podcastShows = emptyList()
            podcastEpisodes = emptyList()
            audiobookResults = emptyList()
            audiobookShows = emptyList()
            liveSessionResults = emptyList()
            loading = false
            return@LaunchedEffect
        }
        if (selectedFilter == SearchFilterCategory.GENRES) {
            loading = false
            return@LaunchedEffect
        }

        // Wait briefly while user is typing unless triggered immediately via Enter/chip
        if (!hadImmediate) delay(320)

        loading = true
        mixedItems = emptyList()
        songResults = emptyList()
        podcastShows = emptyList()
        podcastEpisodes = emptyList()
        audiobookResults = emptyList()
        audiobookShows = emptyList()
        liveSessionResults = emptyList()

        try {
            val resolvedLink = if (SpotifyPlaylistImporter.isShortLink(trimmedQuery)) {
                SpotifyPlaylistImporter.resolveShortLink(trimmedQuery).orEmpty()
            } else trimmedQuery

            if (SpotifyPlaylistImporter.extractPlaylistId(resolvedLink) != null) {
                loading = false
                return@LaunchedEffect
            }

            when (selectedFilter) {
                SearchFilterCategory.ALL -> {
                    if (SpotifyLinkResolver.looksLikeSpotifyTrack(resolvedLink)) {
                        val resolved = SpotifyLinkResolver.resolve(resolvedLink)
                        if (resolved != null) {
                            mixedItems = listOf(
                                MixedSearchItem(
                                    kind = SearchKind.SONG,
                                    id = resolved.videoId,
                                    title = resolved.title,
                                    subtitle = "Canción • ${resolved.artist}",
                                    thumbnail = resolved.thumbnail,
                                    song = resolved
                                )
                            )
                        }
                    } else {
                        YTMusicApi.searchUniversal(trimmedQuery, null).collect { update ->
                            mixedItems = update.items
                            if (update.complete && update.failedSources > 0) {
                                error = if (update.items.isEmpty()) "La búsqueda no pudo completarse."
                                else "Algunas fuentes no respondieron."
                            }
                        }
                    }
                }
                SearchFilterCategory.SONGS -> {
                    if (SpotifyLinkResolver.looksLikeSpotifyTrack(resolvedLink)) {
                        songResults = listOfNotNull(SpotifyLinkResolver.resolve(resolvedLink)?.toDesktopSong())
                    } else {
                        YTMusicApi.searchUniversal(trimmedQuery, SearchKind.SONG).collect { update ->
                            songResults = update.items.mapNotNull { it.song?.toDesktopSong() }
                            if (update.complete && update.failedSources > 0) {
                                error = if (songResults.isEmpty()) "La búsqueda no pudo completarse."
                                else "Algunas fuentes no respondieron."
                            }
                        }
                    }
                }
                SearchFilterCategory.ALBUMS -> {
                    YTMusicApi.searchUniversal(trimmedQuery, SearchKind.ALBUM).collect { update ->
                        mixedItems = update.items
                    }
                }
                SearchFilterCategory.ARTISTS -> {
                    YTMusicApi.searchUniversal(trimmedQuery, SearchKind.ARTIST).collect { update ->
                        mixedItems = update.items
                    }
                }
                SearchFilterCategory.PLAYLISTS -> {
                    YTMusicApi.searchUniversal(trimmedQuery, SearchKind.PLAYLIST).collect { update ->
                        mixedItems = update.items
                    }
                }
                SearchFilterCategory.PODCASTS -> {
                    val res = PodcastDiscovery.searchPodcastsAndEpisodes(trimmedQuery)
                    podcastShows = res.shows
                    podcastEpisodes = res.episodes.map { ep ->
                        ep.toDesktopSong().copy(isPodcastEpisode = true)
                    }
                }
                SearchFilterCategory.AUDIOBOOKS -> coroutineScope {
                    val tracksDef = async { SearchDiscoveryCatalog.searchAudiobooks(trimmedQuery) }
                    val showsDef = async {
                        runCatching { PodcastDiscovery.searchPodcasts("$trimmedQuery audiolibro") }.getOrDefault(emptyList())
                    }
                    audiobookResults = tracksDef.await().map { it.toDesktopSong() }
                    audiobookShows = showsDef.await()
                }
                SearchFilterCategory.LIVE_SESSIONS -> {
                    liveSessionResults = SearchDiscoveryCatalog.searchLiveSessions(trimmedQuery)
                        .map { it.toDesktopSong() }
                }
                SearchFilterCategory.GENRES -> Unit
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = "No se pudo buscar: ${e.message ?: "error de red"}"
        } finally {
            loading = false
        }
    }

    fun recordAndPlaySong(song: Song) {
        SearchRecentsStore.addRecentInBackground(
            dataDir,
            RecentSong(song.videoId, song.title, song.artist, song.thumbnail, System.currentTimeMillis())
        )
        if (trimmedQuery.length >= 2) {
            scope.launch { runCatching { SearchHistoryStore.addSearch(dataDir, trimmedQuery) } }
        }
        player.playWithRelated(song)
    }

    fun recordSearchQuery(q: String) {
        if (q.trim().length >= 2) {
            scope.launch { runCatching { SearchHistoryStore.addSearch(dataDir, q.trim()) } }
        }
    }

    if (trimmedQuery.isBlank()) {
        // ─── VISTA DE EXPLORACIÓN EN BUSCAR (ESTILO SPOTIFY) ───
        val allMoodCategories = remember(moodSections) { moodSections.flatMap { it.categories } }
        val browsePodcastCategories = remember {
            (SearchDiscoveryCatalog.podcastHomeCategories.take(2) + SearchDiscoveryCatalog.podcastSpotlightCategories)
                .distinctBy { it.title }
        }
        var showAllAudiobookCategories by remember { mutableStateOf(false) }

        BoxWithConstraints(Modifier.fillMaxSize()) {
            val columns = (maxWidth / 225.dp).toInt().coerceIn(1, 4)
            val hubColumns = when {
                maxWidth >= 900.dp -> 4
                maxWidth >= 520.dp -> 2
                else -> 1
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(24.dp)
            ) {
                item(key = "browse_header") {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Buscar y explorar", fontSize = 32.sp, fontWeight = FontWeight.ExtraBold)
                        Text(
                            "Música, podcasts, audiolibros, conciertos en vivo y géneros.",
                            color = Muted,
                            fontSize = 13.sp
                        )
                    }
                }

                if (history.isNotEmpty()) {
                    item(key = "recent_history_chips") {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("Búsquedas recientes", fontSize = 17.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                                TextButton(onClick = {
                                    scope.launch { runCatching { SearchHistoryStore.clearSearches(dataDir) } }
                                }) { Text("Borrar todo", color = Muted, fontSize = 12.sp) }
                            }
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                history.take(10).forEach { term ->
                                    Row(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(50))
                                            .background(CardBg)
                                            .clickable {
                                                searchState.text = term
                                                immediateTick++
                                            }
                                            .padding(start = 12.dp, end = 6.dp, top = 5.dp, bottom = 5.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        DesktopIcon(Icons.Filled.History, contentDescription = null, tint = Muted, modifier = Modifier.size(14.dp))
                                        Text(term, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        IconButton(
                                            onClick = {
                                                scope.launch { runCatching { SearchHistoryStore.removeSearch(dataDir, term) } }
                                            },
                                            modifier = Modifier.size(20.dp)
                                        ) {
                                            DesktopIcon(Icons.Filled.Close, contentDescription = "Quitar", tint = Muted, modifier = Modifier.size(13.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                if (tappedRecents.isNotEmpty()) {
                    item(key = "recent_songs_strip") {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("Escuchado desde Buscar", fontSize = 17.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                                TextButton(onClick = {
                                    scope.launch { runCatching { SearchRecentsStore.clearRecents(dataDir) } }
                                }) { Text("Limpiar", color = Muted, fontSize = 12.sp) }
                            }
                            val recentSongs = remember(tappedRecents) { tappedRecents.take(12).map { it.toSong() } }
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                items(recentSongs, key = { "sr_${it.videoId}" }) { song ->
                                    Row(
                                        modifier = Modifier
                                            .width(248.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(CardBg)
                                            .clickable { player.playWithRelated(song) }
                                            .padding(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        RemoteImage(song.thumbnail, Modifier.size(46.dp).clip(RoundedCornerShape(8.dp)))
                                        Spacer(Modifier.width(10.dp))
                                        Column(Modifier.weight(1f)) {
                                            Text(song.title, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text(song.artist, color = Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                        IconButton(
                                            onClick = { SearchRecentsStore.removeRecentInBackground(dataDir, song.videoId) },
                                            modifier = Modifier.size(26.dp)
                                        ) {
                                            DesktopIcon(Icons.Filled.Close, contentDescription = "Quitar", tint = Muted, modifier = Modifier.size(14.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Top 4 Hubs (Música, Podcasts, Audiolibros, Conciertos y sesiones)
                item(key = "top_hubs") {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("Categorías principales", fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
                        ResponsiveCardGridRows(
                            count = SearchDiscoveryCatalog.topHubs.size,
                            columns = hubColumns,
                            horizontalSpacing = 14.dp,
                            verticalSpacing = 14.dp
                        ) { idx, cellModifier ->
                            val hub: ExploreHubSpec = SearchDiscoveryCatalog.topHubs[idx]
                            SpotifyCategoryTile(
                                title = hub.title,
                                subtitle = hub.subtitle,
                                colorArgb = hub.colorArgb,
                                coverUrl = hubCovers[hub.kind].orEmpty(),
                                icon = hubIcon(hub.kind),
                                height = 98.dp,
                                modifier = cellModifier,
                                onClick = { openExploreHub(hub.kind, open, goSection) }
                            )
                        }
                    }
                }

                // "Descubre algo nuevo para ti" (3 vertical hashtag cards)
                item(key = "discover_hashtags") {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("Descubre algo nuevo para ti", fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
                        ResponsiveCardGridRows(
                            count = SearchDiscoveryCatalog.hashtagDiscoveryItems.size,
                            columns = minOf(3, columns.coerceAtLeast(1)),
                            horizontalSpacing = 14.dp,
                            verticalSpacing = 14.dp
                        ) { idx, cellModifier ->
                            val card = SearchDiscoveryCatalog.hashtagDiscoveryItems[idx]
                            SpotifyHashtagDiscoveryCard(
                                spec = card,
                                coverUrl = hashtagCovers[card.query].orEmpty(),
                                modifier = cellModifier,
                                onClick = {
                                    scope.launch {
                                        val tracks = runCatching { YTMusicApi.searchSongs(card.query) }
                                            .getOrDefault(emptyList())
                                            .map { it.toDesktopSong() }
                                        if (tracks.isNotEmpty()) {
                                            player.playQueue(tracks, 0, PlaySource(card.hashtag.replace('\n', ' '), section = 1))
                                        } else {
                                            searchState.text = card.query
                                            immediateTick++
                                        }
                                    }
                                }
                            )
                        }
                    }
                }

                // "Explorar todo": Acceso rápido + Podcasts + Audiolibros + Moods & Genres
                item(key = "explore_all_quick") {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("Explorar todo", fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
                        ResponsiveCardGridRows(
                            count = 2,
                            columns = minOf(2, columns),
                            horizontalSpacing = 14.dp,
                            verticalSpacing = 14.dp
                        ) { idx, cellModifier ->
                            if (idx == 0) {
                                SpotifyCategoryTile(
                                    title = "Creado para ti",
                                    subtitle = "Mixes y recomendaciones",
                                    colorArgb = 0xFF8D67ABL,
                                    coverUrl = hubCovers[ExploreHubKind.MUSIC].orEmpty(),
                                    icon = Icons.Filled.MusicNote,
                                    height = 98.dp,
                                    modifier = cellModifier,
                                    onClick = { goSection(3) }
                                )
                            } else {
                                SpotifyCategoryTile(
                                    title = "Sesiones Unplugged",
                                    subtitle = "Conciertos y recitales en vivo",
                                    colorArgb = 0xFF148A08L,
                                    coverUrl = hubCovers[ExploreHubKind.LIVE_SESSIONS].orEmpty(),
                                    icon = Icons.Rounded.AutoAwesome,
                                    height = 98.dp,
                                    modifier = cellModifier,
                                    onClick = { open(Route.LiveSessions) }
                                )
                            }
                        }
                    }
                }

                // Podcasts categories grid
                item(key = "podcasts_browse_grid") {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Podcasts", fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f))
                            TextButton(onClick = { open(Route.PodcastsExplore) }) {
                                Text("Ver todas las categorías", color = Green)
                            }
                        }
                        ResponsiveCardGridRows(
                            count = browsePodcastCategories.size,
                            columns = columns,
                            horizontalSpacing = 14.dp,
                            verticalSpacing = 14.dp
                        ) { idx, cellModifier ->
                            val cat = browsePodcastCategories[idx]
                            SpotifyCategoryTile(
                                title = cat.title,
                                colorArgb = cat.colorArgb,
                                icon = Icons.Filled.Mic,
                                height = 92.dp,
                                modifier = cellModifier,
                                onClick = { openPodcastCategoryRoute(cat, open) }
                            )
                        }
                    }
                }

                // Audiobooks categories grid
                item(key = "audiobooks_browse_grid") {
                    val visibleAudiobooks = if (showAllAudiobookCategories) {
                        SearchDiscoveryCatalog.audiobookCategories
                    } else {
                        SearchDiscoveryCatalog.audiobookCategories.take(8)
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Audiolibros", fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f))
                            TextButton(onClick = { showAllAudiobookCategories = !showAllAudiobookCategories }) {
                                Text(if (showAllAudiobookCategories) "Ver menos" else "Ver los 16 géneros", color = Muted)
                            }
                            TextButton(onClick = { open(Route.AudiobooksExplore) }) {
                                Text("Abrir hub", color = Green)
                            }
                        }
                        ResponsiveCardGridRows(
                            count = visibleAudiobooks.size,
                            columns = columns,
                            horizontalSpacing = 14.dp,
                            verticalSpacing = 14.dp
                        ) { idx, cellModifier ->
                            val cat = visibleAudiobooks[idx]
                            SpotifyCategoryTile(
                                title = cat.title,
                                colorArgb = cat.colorArgb,
                                icon = Icons.AutoMirrored.Filled.MenuBook,
                                height = 92.dp,
                                modifier = cellModifier,
                                onClick = { open(Route.AudiobookCategory(cat)) }
                            )
                        }
                    }
                }

                // Moods & Genres from YTMusicApi
                item(key = "moods_genres_grid") {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Estados de ánimo y géneros", fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f))
                            if (moodsError) {
                                TextButton(onClick = {
                                    scope.launch {
                                        loadingMoods = true
                                        moodsError = false
                                        moodSections = runCatching { DesktopDiscoveryCache.getMoodSections() }.getOrDefault(emptyList())
                                        moodsError = moodSections.isEmpty()
                                        loadingMoods = false
                                    }
                                }) { Text("Reintentar", color = Green) }
                            }
                        }
                        when {
                            loadingMoods && allMoodCategories.isEmpty() -> {
                                Box(Modifier.fillMaxWidth().padding(vertical = 24.dp), contentAlignment = Alignment.Center) {
                                    CircularProgressIndicator(color = Green)
                                }
                            }
                            allMoodCategories.isEmpty() -> {
                                Text("No se pudieron cargar los géneros en este momento.", color = Muted)
                            }
                            else -> {
                                ResponsiveCardGridRows(
                                    count = allMoodCategories.size,
                                    columns = columns,
                                    horizontalSpacing = 14.dp,
                                    verticalSpacing = 14.dp
                                ) { idx, cellModifier ->
                                    val cat = allMoodCategories[idx]
                                    DesktopMoodCategoryTile(cat, cellModifier) {
                                        open(Route.Mood(cat))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        return
    }

    // ─── CON BÚSQUEDA ACTIVA ───
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "Resultados para «$trimmedQuery»",
                fontSize = 26.sp,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = {
                searchState.text = ""
                selectedFilter = SearchFilterCategory.ALL
                quickFilter = SongQuickFilterKind.ALL
            }) {
                Text("Explorar categorías", color = Green)
            }
        }

        // Primary Search Filter Chips aligned with Android + Desktop capabilities
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (selectedFilter != SearchFilterCategory.ALL) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(CardBg)
                        .clickable {
                            selectedFilter = SearchFilterCategory.ALL
                            immediateTick++
                        },
                    contentAlignment = Alignment.Center
                ) {
                    DesktopIcon(Icons.Filled.Close, contentDescription = "Quitar filtro", tint = TextMain, modifier = Modifier.size(16.dp))
                }
            }
            SearchFilterCategory.entries.forEach { tab ->
                val isSelected = selectedFilter == tab
                DesktopFilterPill(label = tab.label, selected = isSelected) {
                    if (isSelected) {
                        selectedFilter = SearchFilterCategory.ALL
                    } else {
                        selectedFilter = tab
                    }
                    immediateTick++
                }
            }
        }

        // Secondary Song Quick Filters (same thresholds & logic as Android)
        if (selectedFilter == SearchFilterCategory.SONGS && songResults.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SongQuickFilterKind.entries.forEach { qf ->
                    DesktopFilterPill(label = qf.label, selected = quickFilter == qf, outlined = true) {
                        quickFilter = qf
                    }
                }
            }
        }

        // Inline autocomplete suggestion pills (non-overlapping)
        if (suggestions.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Sugerencias:", color = Muted, fontSize = 12.sp)
                suggestions.take(5).forEach { s ->
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(CardBg.copy(alpha = 0.7f))
                            .clickable {
                                searchState.text = s
                                immediateTick++
                                recordSearchQuery(s)
                            }
                            .padding(horizontal = 12.dp, vertical = 4.dp)
                    ) {
                        Text(s, color = Muted, fontSize = 12.sp, maxLines = 1)
                    }
                }
            }
        }

        // Direct Spotify playlist import action when user pastes/types a Spotify playlist link
        if (SpotifyPlaylistImporter.extractPlaylistId(trimmedQuery) != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Green.copy(alpha = 0.16f))
                    .border(1.dp, Green, RoundedCornerShape(14.dp))
                    .clickable { onImportSpotify(trimmedQuery) }
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                DesktopIcon(Icons.Filled.Add, contentDescription = null, tint = Green, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Enlace de playlist de Spotify detectado", fontWeight = FontWeight.Bold)
                    Text("Haz clic aquí para importarla a tu biblioteca de SpotMusic.", color = Muted, fontSize = 12.sp)
                }
                Button(
                    onClick = { onImportSpotify(trimmedQuery) },
                    colors = ButtonDefaults.buttonColors(containerColor = Green, contentColor = Color.Black)
                ) { Text("Importar", fontWeight = FontWeight.Bold) }
            }
        }

        error?.let { msg ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(msg, color = ErrorRed, modifier = Modifier.weight(1f))
                TextButton(onClick = { searchRetryTick++ }) { Text("Reintentar", color = Green) }
            }
        }

        when (selectedFilter) {
            SearchFilterCategory.GENRES -> {
                val matched = remember(moodSections, trimmedQuery) {
                    SearchDiscoveryCatalog.filterMoodCategories(moodSections, trimmedQuery)
                }
                when {
                    loadingMoods -> CircularProgressIndicator(color = Green)
                    matched.isEmpty() -> Text("No hay géneros ni estados de ánimo para «$trimmedQuery».", color = Muted)
                    else -> LazyVerticalGrid(
                        columns = GridCells.Adaptive(210.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        gridItems(matched, key = { it.params.ifBlank { it.title } }) { cat ->
                            DesktopMoodCategoryTile(cat, Modifier.fillMaxWidth()) {
                                open(Route.Mood(cat))
                            }
                        }
                    }
                }
            }

            SearchFilterCategory.PODCASTS -> {
                when {
                    loading -> CircularProgressIndicator(color = Green)
                    podcastShows.isEmpty() && podcastEpisodes.isEmpty() -> {
                        Text("No se encontraron podcasts ni episodios para «$trimmedQuery».", color = Muted)
                    }
                    else -> LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                        contentPadding = PaddingValues(bottom = 24.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        if (podcastShows.isNotEmpty()) {
                            item { Text("Programas", fontSize = 20.sp, fontWeight = FontWeight.ExtraBold) }
                            item {
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                                    items(podcastShows, key = { it.browseId }) { pod ->
                                        PodcastResultCard(pod) {
                                            recordSearchQuery(trimmedQuery)
                                            open(Route.Podcast(pod.browseId, pod.title, pod.subtitle, pod.thumbnail))
                                        }
                                    }
                                }
                            }
                        }
                        if (podcastEpisodes.isNotEmpty()) {
                            item { Text("Episodios", fontSize = 20.sp, fontWeight = FontWeight.ExtraBold) }
                            val from = PlaySource("Podcasts: $trimmedQuery", section = 1)
                            itemsIndexed(podcastEpisodes, key = { idx, s -> "ep_${idx}_${s.videoId}" }) { idx, epSong ->
                                PodcastEpisodeCard(
                                    episode = PodcastEpisode(
                                        videoId = epSong.videoId,
                                        title = epSong.title,
                                        description = epSong.description,
                                        durationText = epSong.durationText,
                                        publishedText = epSong.publishedText,
                                        thumbnail = epSong.thumbnail
                                    ),
                                    song = epSong,
                                    podcastTitle = epSong.artist,
                                    isCurrent = player.current?.videoId == epSong.videoId,
                                    isPlaying = player.isPlaying && player.current?.videoId == epSong.videoId,
                                    player = player,
                                    favs = favs,
                                    onPlay = {
                                        recordSearchQuery(trimmedQuery)
                                        player.playPodcastEpisode(podcastEpisodes, idx, from, resumeIfAvailable = true)
                                    }
                                )
                            }
                        }
                    }
                }
            }

            SearchFilterCategory.AUDIOBOOKS -> {
                when {
                    loading && audiobookResults.isEmpty() -> CircularProgressIndicator(color = Green)
                    audiobookResults.isEmpty() && audiobookShows.isEmpty() -> {
                        Text("No se encontraron audiolibros para «$trimmedQuery».", color = Muted)
                    }
                    else -> LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(bottom = 24.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        if (audiobookShows.isNotEmpty()) {
                            item { Text("Series y programas de audiolibros", fontSize = 18.sp, fontWeight = FontWeight.Bold) }
                            item {
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                                    items(audiobookShows, key = { "ab_show_${it.browseId}" }) { pod ->
                                        PodcastResultCard(pod) {
                                            recordSearchQuery(trimmedQuery)
                                            open(Route.Podcast(pod.browseId, pod.title, pod.subtitle, pod.thumbnail))
                                        }
                                    }
                                }
                            }
                        }
                        if (audiobookResults.isNotEmpty()) {
                            item {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text("Audiolibros (${audiobookResults.size})", fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f))
                                    PlayButton("Reproducir todo") {
                                        recordSearchQuery(trimmedQuery)
                                        player.playQueue(audiobookResults, 0, PlaySource("Audiolibros: $trimmedQuery", section = 1))
                                    }
                                }
                            }
                            itemsIndexed(audiobookResults, key = { idx, s -> "ab_${idx}_${s.videoId}" }) { idx, book ->
                                SongRow(
                                    song = book,
                                    number = idx + 1,
                                    isCurrent = player.current?.videoId == book.videoId,
                                    isFav = favs.isFav(book.videoId),
                                    onToggleFav = favs.toggleOf(book),
                                    player = player
                                ) {
                                    recordSearchQuery(trimmedQuery)
                                    player.playQueue(audiobookResults, idx, PlaySource("Audiolibros: $trimmedQuery", section = 1))
                                }
                            }
                        }
                    }
                }
            }

            SearchFilterCategory.LIVE_SESSIONS -> {
                when {
                    loading && liveSessionResults.isEmpty() -> CircularProgressIndicator(color = Green)
                    liveSessionResults.isEmpty() -> {
                        Text("No se encontraron conciertos ni sesiones en vivo para «$trimmedQuery».", color = Muted)
                    }
                    else -> Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxSize()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Conciertos y sesiones (${liveSessionResults.size})", fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f))
                            PlayButton("Reproducir todo") {
                                recordSearchQuery(trimmedQuery)
                                player.playQueue(liveSessionResults, 0, PlaySource("En vivo: $trimmedQuery", section = 1))
                            }
                        }
                        SongList(liveSessionResults, player, favs, PlaySource("En vivo: $trimmedQuery", section = 1))
                    }
                }
            }

            SearchFilterCategory.SONGS -> {
                val filteredSongs = remember(songResults, quickFilter) {
                    val raw = songResults.map { it.asSearchResult() }
                    val keptIds = SearchDiscoveryCatalog.filterSongsByQuickFilter(raw, quickFilter).map { it.videoId }.toHashSet()
                    songResults.filter { it.videoId in keptIds }
                }
                when {
                    loading && songResults.isEmpty() -> CircularProgressIndicator(color = Green)
                    filteredSongs.isEmpty() -> Text("No se encontraron canciones para «$trimmedQuery».", color = Muted)
                    else -> Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxSize()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Canciones (${filteredSongs.size})", fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                            PlayButton("Reproducir") {
                                recordSearchQuery(trimmedQuery)
                                player.playQueue(filteredSongs, 0, PlaySource("Búsqueda: $trimmedQuery", section = 1))
                            }
                        }
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxSize()) {
                            itemsIndexed(filteredSongs, key = { idx, s -> "song_${idx}_${s.videoId}" }) { _, song ->
                                SongRow(
                                    song = song,
                                    number = null,
                                    isCurrent = player.current?.videoId == song.videoId,
                                    isFav = favs.isFav(song.videoId),
                                    onToggleFav = favs.toggleOf(song),
                                    player = player
                                ) { recordAndPlaySong(song) }
                            }
                        }
                    }
                }
            }

            SearchFilterCategory.ALBUMS, SearchFilterCategory.PLAYLISTS, SearchFilterCategory.ARTISTS -> {
                when {
                    loading && mixedItems.isEmpty() -> CircularProgressIndicator(color = Green)
                    mixedItems.isEmpty() -> Text("No se encontraron resultados para «$trimmedQuery».", color = Muted)
                    else -> LazyVerticalGrid(
                        columns = GridCells.Adaptive(180.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                        contentPadding = PaddingValues(bottom = 24.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        gridItems(mixedItems, key = { "${it.kind}_${it.id}" }) { item ->
                            MediaCard(
                                title = item.title,
                                subtitle = item.subtitle,
                                thumbnail = item.thumbnail,
                                round = item.kind == SearchKind.ARTIST
                            ) {
                                recordSearchQuery(trimmedQuery)
                                when (item.kind) {
                                    SearchKind.ARTIST -> open(Route.Artist(item.title))
                                    SearchKind.ALBUM, SearchKind.PLAYLIST -> open(Route.Album(item.id, item.title, item.subtitle, item.thumbnail, ""))
                                    else -> Unit
                                }
                            }
                        }
                    }
                }
            }

            SearchFilterCategory.ALL -> {
                when {
                    loading && mixedItems.isEmpty() -> CircularProgressIndicator(color = Green)
                    mixedItems.isEmpty() -> Text("No se encontraron resultados para «$trimmedQuery».", color = Muted)
                    else -> LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        contentPadding = PaddingValues(bottom = 24.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        itemsIndexed(mixedItems, key = { idx, item -> "all_${idx}_${item.kind}_${item.id}" }) { _, item ->
                            DesktopMixedSearchRow(
                                item = item,
                                isCurrent = item.song?.videoId != null && player.current?.videoId == item.song?.videoId,
                                player = player,
                                favs = favs,
                                onClick = {
                                    recordSearchQuery(trimmedQuery)
                                    val rowSong = item.song?.toDesktopSong()
                                    when (item.kind) {
                                        SearchKind.SONG, SearchKind.VIDEO -> if (rowSong != null) recordAndPlaySong(rowSong)
                                        SearchKind.EPISODE -> if (rowSong != null) {
                                            player.playPodcastEpisode(
                                                listOf(rowSong.copy(isPodcastEpisode = true)),
                                                0,
                                                PlaySource("Búsqueda: $trimmedQuery", section = 1),
                                                resumeIfAvailable = true
                                            )
                                        }
                                        SearchKind.ARTIST -> open(Route.Artist(item.title))
                                        SearchKind.PODCAST -> open(Route.Podcast(item.id, item.title, item.subtitle, item.thumbnail))
                                        SearchKind.ALBUM, SearchKind.PLAYLIST ->
                                            open(Route.Album(item.id, item.title, item.subtitle, item.thumbnail, ""))
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DesktopMixedSearchRow(
    item: MixedSearchItem,
    isCurrent: Boolean,
    player: PlayerController,
    favs: FavoritesController,
    onClick: () -> Unit
) {
    val song = remember(item) { item.song?.toDesktopSong()?.copy(isPodcastEpisode = item.kind == SearchKind.EPISODE) }
    val palette = LocalDesktopPalette.current
    val thumbShape = if (item.kind == SearchKind.ARTIST) CircleShape else palette.artworkShape
    var addDialog by remember(item.id) { mutableStateOf(false) }
    if (addDialog && song != null) AddToPlaylistDialog(song) { addDialog = false }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (isCurrent) MaterialTheme.colorScheme.primaryContainer else CardBg)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RemoteImage(item.thumbnail, Modifier.size(48.dp).clip(thumbShape))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = item.title,
                color = if (isCurrent) Green else TextMain,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = item.subtitle,
                color = Muted,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (item.metadataLine.isNotBlank()) {
                Text(
                    text = item.metadataLine,
                    color = Muted.copy(alpha = 0.85f),
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (song != null) {
            if (song.durationSec > 0) {
                Text(fmt(song.durationSec * 1000L), color = Muted, fontSize = 12.sp, modifier = Modifier.padding(end = 6.dp))
            }
            val isFav = favs.isFav(song.videoId)
            favs.toggleOf(song)?.let { toggle ->
                IconButton(onClick = toggle, modifier = Modifier.size(34.dp)) {
                    DesktopIcon(
                        if (isFav) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                        contentDescription = "Favorito",
                        tint = if (isFav) Green else Muted,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            IconButton(onClick = { addDialog = true }, modifier = Modifier.size(34.dp)) {
                DesktopIcon(Icons.AutoMirrored.Filled.PlaylistAdd, contentDescription = "Agregar a playlist", tint = Muted, modifier = Modifier.size(18.dp))
            }
            SongOptionsMenu(song, player) { openMenu ->
                IconButton(onClick = openMenu, modifier = Modifier.size(34.dp)) {
                    DesktopIcon(Icons.Filled.MoreVert, contentDescription = "Opciones", tint = Muted, modifier = Modifier.size(18.dp))
                }
            }
        } else {
            val actionLabel = when (item.kind) {
                SearchKind.ARTIST -> "Ver artista"
                SearchKind.PODCAST -> "Ver podcast"
                SearchKind.ALBUM -> "Abrir álbum"
                SearchKind.PLAYLIST -> "Abrir playlist"
                else -> "Abrir"
            }
            Text(actionLabel, color = Green, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

// ───────────────────────────── Desktop Explore Screen (Section 3) ─────────────────────────────

@Composable
internal fun DesktopExploreScreen(
    player: PlayerController,
    open: (Route) -> Unit
) {
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("Explorar", fontSize = 34.sp, fontWeight = FontWeight.ExtraBold)
        Loader(Unit, { YTMusicApi.getExploreFeedCached() }) { feed ->
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val hubColumns = when {
                    maxWidth >= 900.dp -> 4
                    maxWidth >= 520.dp -> 2
                    else -> 1
                }
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(20.dp),
                    contentPadding = PaddingValues(bottom = 24.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    item(key = "explore_hubs") {
                        val hubs = listOf(
                            ExploreHubSpec(ExploreHubKind.PODCASTS, "Podcasts", "Programas, rankings y categorías", 0xFF006450L, "podcast argentino", true),
                            ExploreHubSpec(ExploreHubKind.AUDIOBOOKS, "Audiolibros", "16 géneros y obras completas", 0xFF1E3264L, "audiolibro completo voz humana"),
                            ExploreHubSpec(ExploreHubKind.LIVE_SESSIONS, "Conciertos y sesiones", "MTV Unplugged, Tiny Desk y cartelera", 0xFF7C3AEDL, "MTV Unplugged Soda Stereo Charly"),
                            ExploreHubSpec(ExploreHubKind.MUSIC, "Estados de ánimo y géneros", "Explora playlists por clima", 0xFFE8115BL, "pop rock latino exitos")
                        )
                        ResponsiveCardGridRows(
                            count = hubs.size,
                            columns = hubColumns,
                            horizontalSpacing = 12.dp,
                            verticalSpacing = 12.dp
                        ) { idx, cellModifier ->
                            val h = hubs[idx]
                            SpotifyCategoryTile(
                                title = h.title,
                                subtitle = h.subtitle,
                                colorArgb = h.colorArgb,
                                coverUrl = DesktopDiscoveryCache.getCover("hub:${h.kind.name}").orEmpty(),
                                icon = hubIcon(h.kind),
                                height = 88.dp,
                                modifier = cellModifier,
                                onClick = {
                                    when (h.kind) {
                                        ExploreHubKind.PODCASTS -> open(Route.PodcastsExplore)
                                        ExploreHubKind.AUDIOBOOKS -> open(Route.AudiobooksExplore)
                                        ExploreHubKind.LIVE_SESSIONS -> open(Route.LiveSessions)
                                        ExploreHubKind.MUSIC -> open(Route.MoodsHome)
                                    }
                                }
                            )
                        }
                    }

                    if (feed.shortcuts.isNotEmpty()) {
                        item(key = "explore_ytm_shortcuts") {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                items(feed.shortcuts) { s ->
                                    Box(
                                        Modifier
                                            .clip(RoundedCornerShape(50))
                                            .background(CardBg)
                                            .clickable {
                                                if (s.browseId.lowercase().contains("mood")) open(Route.MoodsHome)
                                                else open(Route.Chart(s.title, s.browseId, s.params))
                                            }
                                            .padding(horizontal = 18.dp, vertical = 10.dp)
                                    ) { Text(s.title, fontWeight = FontWeight.Bold, fontSize = 13.sp) }
                                }
                            }
                        }
                    }

                    items(feed.sections) { sec ->
                        val ui = sec.toUi()
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(ui.title, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f))
                                TextButton(onClick = { open(Route.Section(ui.title, ui.cards)) }) {
                                    Text("Mostrar todo", color = Muted)
                                }
                            }
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                items(ui.cards) { card ->
                                    val cat = card.moodCategory
                                    if (cat != null) {
                                        DesktopMoodCategoryTile(cat, Modifier.width(200.dp)) {
                                            open(Route.Mood(cat))
                                        }
                                    } else {
                                        FeedCard(card, Modifier.width(190.dp), player) {
                                            openCard(card, player, open)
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

// ───────────────────────────── Podcasts Hub, Ranking & New ─────────────────────────────

@Composable
internal fun DesktopPodcastsExploreScreen(
    player: PlayerController,
    favs: FavoritesController,
    open: (Route) -> Unit,
    onBack: () -> Unit
) {
    var searchText by remember { mutableStateOf("") }
    var searchShows by remember { mutableStateOf<List<PodcastResult>>(emptyList()) }
    var searchEpisodes by remember { mutableStateOf<List<Song>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }
    var showAllGroups by remember { mutableStateOf(false) }
    var ideas by remember { mutableStateOf<List<PodcastIdeaSection>>(emptyList()) }
    var loadingIdeas by remember { mutableStateOf(true) }

    LaunchedEffect(Unit) {
        loadingIdeas = true
        ideas = try {
            val remote = PodcastDiscovery.getPodcastIdeas()
            if (remote.isNotEmpty()) remote else coroutineScope {
                SearchDiscoveryCatalog.podcastLocalCarousels.map { (title, query) ->
                    async(Dispatchers.IO) {
                        PodcastIdeaSection(title, runCatching { PodcastDiscovery.searchPodcasts(query) }.getOrDefault(emptyList()))
                    }
                }.awaitAll().filter { it.podcasts.isNotEmpty() }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        } finally {
            loadingIdeas = false
        }
    }

    LaunchedEffect(searchText) {
        val q = searchText.trim()
        if (q.isBlank()) {
            searchShows = emptyList()
            searchEpisodes = emptyList()
            searching = false
            return@LaunchedEffect
        }
        searching = true
        delay(320)
        try {
            val res = PodcastDiscovery.searchPodcastsAndEpisodes(q)
            searchShows = res.shows
            searchEpisodes = res.episodes.map { it.toDesktopSong().copy(isPodcastEpisode = true) }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            searchShows = emptyList()
            searchEpisodes = emptyList()
        } finally {
            searching = false
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val columns = (maxWidth / 220.dp).toInt().coerceIn(1, 4)

        Box(Modifier.fillMaxSize()) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(180.dp)
                    .background(Brush.verticalGradient(listOf(Color(0xFF147A4B).copy(alpha = 0.35f), Color.Transparent)))
            )

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                item(key = "pod_top") {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        BackBar("Podcasts", onBack)
                        OutlinedTextField(
                            value = searchText,
                            onValueChange = { searchText = it },
                            placeholder = { Text("Buscar un podcast o episodio...") },
                            leadingIcon = { DesktopIcon(Icons.Filled.Search, contentDescription = null) },
                            trailingIcon = {
                                if (searchText.isNotEmpty()) {
                                    IconButton(onClick = { searchText = "" }) {
                                        DesktopIcon(Icons.Filled.Close, contentDescription = "Limpiar")
                                    }
                                }
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(50),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                if (searchText.isNotBlank()) {
                    when {
                        searching -> item { CircularProgressIndicator(color = Green) }
                        searchShows.isEmpty() && searchEpisodes.isEmpty() -> item {
                            Text("No se encontraron podcasts para «${searchText.trim()}».", color = Muted)
                        }
                        else -> {
                            if (searchShows.isNotEmpty()) {
                                item { Text("Programas", fontSize = 20.sp, fontWeight = FontWeight.ExtraBold) }
                                item {
                                    LazyRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                                        items(searchShows, key = { it.browseId }) { pod ->
                                            PodcastResultCard(pod) {
                                                open(Route.Podcast(pod.browseId, pod.title, pod.subtitle, pod.thumbnail))
                                            }
                                        }
                                    }
                                }
                            }
                            if (searchEpisodes.isNotEmpty()) {
                                item { Text("Episodios", fontSize = 20.sp, fontWeight = FontWeight.ExtraBold) }
                                val from = PlaySource("Podcasts: ${searchText.trim()}")
                                itemsIndexed(searchEpisodes) { idx, epSong ->
                                    PodcastEpisodeCard(
                                        episode = PodcastEpisode(
                                            videoId = epSong.videoId,
                                            title = epSong.title,
                                            description = epSong.description,
                                            durationText = epSong.durationText,
                                            publishedText = epSong.publishedText,
                                            thumbnail = epSong.thumbnail
                                        ),
                                        song = epSong,
                                        podcastTitle = epSong.artist,
                                        isCurrent = player.current?.videoId == epSong.videoId,
                                        isPlaying = player.isPlaying && player.current?.videoId == epSong.videoId,
                                        player = player,
                                        favs = favs,
                                        onPlay = { player.playPodcastEpisode(searchEpisodes, idx, from, resumeIfAvailable = true) }
                                    )
                                }
                            }
                        }
                    }
                } else {
                    item(key = "pod_home_cats") {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text("Categorías principales", fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
                            ResponsiveCardGridRows(
                                count = SearchDiscoveryCatalog.podcastHomeCategories.size,
                                columns = columns
                            ) { idx, cellModifier ->
                                val cat = SearchDiscoveryCatalog.podcastHomeCategories[idx]
                                SpotifyCategoryTile(
                                    title = cat.title,
                                    colorArgb = cat.colorArgb,
                                    icon = Icons.Filled.Mic,
                                    height = 92.dp,
                                    modifier = cellModifier,
                                    onClick = { openPodcastCategoryRoute(cat, open) }
                                )
                            }
                        }
                    }

                    item(key = "pod_spotlight_cats") {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("Temas destacados", fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f))
                                TextButton(onClick = { showAllGroups = !showAllGroups }) {
                                    Text(if (showAllGroups) "Ocultar subcategorías" else "Ver todas las categorías", color = Green)
                                }
                            }
                            ResponsiveCardGridRows(
                                count = SearchDiscoveryCatalog.podcastSpotlightCategories.size,
                                columns = columns
                            ) { idx, cellModifier ->
                                val cat = SearchDiscoveryCatalog.podcastSpotlightCategories[idx]
                                SpotifyCategoryTile(
                                    title = cat.title,
                                    colorArgb = cat.colorArgb,
                                    icon = Icons.Filled.Podcasts,
                                    height = 92.dp,
                                    modifier = cellModifier,
                                    onClick = { openPodcastCategoryRoute(cat, open) }
                                )
                            }
                        }
                    }

                    if (showAllGroups) {
                        SearchDiscoveryCatalog.podcastCategoryGroups.forEach { group ->
                            item(key = "pod_group_${group.title}") {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Text(group.title, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Muted)
                                    ResponsiveCardGridRows(
                                        count = group.categories.size,
                                        columns = columns
                                    ) { idx, cellModifier ->
                                        val cat = group.categories[idx]
                                        SpotifyCategoryTile(
                                            title = cat.title,
                                            colorArgb = cat.colorArgb,
                                            icon = Icons.Filled.Mic,
                                            height = 84.dp,
                                            modifier = cellModifier,
                                            onClick = { openPodcastCategoryRoute(cat, open) }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (loadingIdeas && ideas.isEmpty()) {
                        item { CircularProgressIndicator(color = Green) }
                    } else {
                        ideas.forEach { sec ->
                            item(key = "pod_idea_${sec.title}") {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Text(sec.title, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
                                    LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                        items(sec.podcasts, key = { "${sec.title}_${it.browseId}" }) { pod ->
                                            PodcastResultCard(pod) {
                                                open(Route.Podcast(pod.browseId, pod.title, pod.subtitle, pod.thumbnail))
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
}

@Composable
internal fun DesktopPodcastRankingScreen(open: (Route) -> Unit, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    var selectedCountry by remember { mutableStateOf("Argentina") }
    var isTrending by remember { mutableStateOf(false) }
    var countryMenuOpen by remember { mutableStateOf(false) }
    var entries by remember { mutableStateOf<List<PodcastChartEntry>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var resolvingTitle by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(selectedCountry, isTrending) {
        loading = true
        entries = try {
            SearchDiscoveryCatalog.fetchPodcastChart(selectedCountry, isTrending)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        } finally {
            loading = false
        }
    }

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        BackBar("Ranking de podcasts", onBack)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            DesktopFilterPill("Top Podcasts", selected = !isTrending) { isTrending = false }
            DesktopFilterPill("Tendencias", selected = isTrending) { isTrending = true }
            Spacer(Modifier.weight(1f))
            Box {
                OutlinedButton(onClick = { countryMenuOpen = true }) {
                    Text(selectedCountry)
                    Spacer(Modifier.width(4.dp))
                    Icon(Icons.Filled.ArrowDropDown, contentDescription = null)
                }
                DropdownMenu(expanded = countryMenuOpen, onDismissRequest = { countryMenuOpen = false }) {
                    SearchDiscoveryCatalog.podcastChartCountries.forEach { country ->
                        DropdownMenuItem(
                            text = { Text(country) },
                            trailingIcon = if (country == selectedCountry) { { Icon(Icons.Filled.Check, null) } } else null,
                            onClick = {
                                selectedCountry = country
                                countryMenuOpen = false
                            }
                        )
                    }
                }
            }
        }

        when {
            loading -> CircularProgressIndicator(color = Green)
            entries.isEmpty() -> Text("No se pudo cargar el ranking para $selectedCountry.", color = Muted)
            else -> LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 24.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(entries, key = { "${it.rank}_${it.title}" }) { entry ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(CardBg)
                            .clickable(enabled = resolvingTitle == null) {
                                if (entry.resolvedYtBrowseId.isNotBlank()) {
                                    open(Route.Podcast(entry.resolvedYtBrowseId, entry.title, entry.publisher, entry.thumbnailUrl))
                                } else {
                                    resolvingTitle = entry.title
                                    scope.launch {
                                        val match = withContext(Dispatchers.IO) {
                                            runCatching {
                                                PodcastDiscovery.searchPodcasts("${entry.title} ${entry.publisher}")
                                                    .ifEmpty { PodcastDiscovery.searchPodcasts(entry.title) }
                                                    .firstOrNull()
                                            }.getOrNull()
                                        }
                                        resolvingTitle = null
                                        if (match != null) {
                                            open(Route.Podcast(match.browseId, match.title, match.subtitle, match.thumbnail))
                                        }
                                    }
                                }
                            }
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("${entry.rank}", fontWeight = FontWeight.ExtraBold, fontSize = 16.sp, modifier = Modifier.width(34.dp))
                        val moveIcon = when (entry.movement) {
                            PodcastRankMovement.UP -> Icons.Filled.ArrowUpward
                            PodcastRankMovement.DOWN -> Icons.Filled.ArrowDownward
                            PodcastRankMovement.UNCHANGED -> Icons.Filled.Remove
                        }
                        val moveTint = when (entry.movement) {
                            PodcastRankMovement.UP -> Green
                            PodcastRankMovement.DOWN -> ErrorRed
                            PodcastRankMovement.UNCHANGED -> Muted
                        }
                        Icon(moveIcon, contentDescription = null, tint = moveTint, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(10.dp))
                        RemoteImage(entry.thumbnailUrl, Modifier.size(48.dp).clip(RoundedCornerShape(8.dp)))
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(entry.title, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(entry.publisher.ifBlank { "Podcast" }, color = Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        if (resolvingTitle == entry.title) {
                            CircularProgressIndicator(Modifier.size(18.dp), color = Green, strokeWidth = 2.dp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun DesktopPodcastNewScreen(
    player: PlayerController,
    favs: FavoritesController,
    open: (Route) -> Unit,
    onBack: () -> Unit
) {
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        BackBar("Nuevos Podcasts", onBack)
        Loader(Unit, {
            val res = PodcastDiscovery.searchPodcastsAndEpisodes("nuevos podcasts argentina español")
            res.shows to res.episodes.map { it.toDesktopSong().copy(isPodcastEpisode = true) }
        }) { (shows, episodes) ->
            LazyColumn(verticalArrangement = Arrangement.spacedBy(16.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
                if (shows.isNotEmpty()) {
                    item { Text("Programas recientes", fontSize = 20.sp, fontWeight = FontWeight.ExtraBold) }
                    item {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            items(shows, key = { it.browseId }) { pod ->
                                PodcastResultCard(pod) {
                                    open(Route.Podcast(pod.browseId, pod.title, pod.subtitle, pod.thumbnail))
                                }
                            }
                        }
                    }
                }
                if (episodes.isNotEmpty()) {
                    item { Text("Episodios recientes", fontSize = 20.sp, fontWeight = FontWeight.ExtraBold) }
                    val from = PlaySource("Nuevos Podcasts")
                    itemsIndexed(episodes) { idx, epSong ->
                        PodcastEpisodeCard(
                            episode = PodcastEpisode(
                                videoId = epSong.videoId,
                                title = epSong.title,
                                description = epSong.description,
                                durationText = epSong.durationText,
                                publishedText = epSong.publishedText,
                                thumbnail = epSong.thumbnail
                            ),
                            song = epSong,
                            podcastTitle = epSong.artist,
                            isCurrent = player.current?.videoId == epSong.videoId,
                            isPlaying = player.isPlaying && player.current?.videoId == epSong.videoId,
                            player = player,
                            favs = favs,
                            onPlay = { player.playPodcastEpisode(episodes, idx, from, resumeIfAvailable = true) }
                        )
                    }
                }
            }
        }
    }
}

// ───────────────────────────── Audiobooks Hub & Category Detail ─────────────────────────────

@Composable
internal fun DesktopAudiobooksExploreScreen(
    player: PlayerController,
    favs: FavoritesController,
    open: (Route) -> Unit,
    onBack: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var popularBooks by remember { mutableStateOf<List<Song>>(emptyList()) }
    var screenBooks by remember { mutableStateOf<List<Song>>(emptyList()) }
    var bioBooks by remember { mutableStateOf<List<Song>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var showAllGenres by remember { mutableStateOf(false) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var reloadKey by remember { mutableStateOf(0) }

    LaunchedEffect(reloadKey) {
        loading = true
        loadError = null
        try {
            coroutineScope {
                val force = reloadKey > 0
                val popDef = async { SearchDiscoveryCatalog.loadAudiobookShelf(SearchDiscoveryCatalog.AUDIOBOOK_TRENDING_QUERY, force) }
                val scrDef = async { SearchDiscoveryCatalog.loadAudiobookShelf(SearchDiscoveryCatalog.AUDIOBOOK_SCREEN_QUERY, force) }
                val bioDef = async { SearchDiscoveryCatalog.loadAudiobookShelf(SearchDiscoveryCatalog.AUDIOBOOK_BIO_QUERY, force) }
                val pop = popDef.await()
                val scr = scrDef.await()
                val bio = bioDef.await()
                fun SearchDiscoveryCatalog.AudiobookLoadResult.songs() =
                    (this as? SearchDiscoveryCatalog.AudiobookLoadResult.Success)?.items.orEmpty().map { it.toDesktopSong() }
                popularBooks = pop.songs()
                screenBooks = scr.songs()
                bioBooks = bio.songs()
                if (popularBooks.isEmpty() && pop is SearchDiscoveryCatalog.AudiobookLoadResult.Error) {
                    loadError = pop.message
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            loadError = SearchDiscoveryCatalog.AUDIOBOOK_NETWORK_ERROR
        } finally {
            loading = false
        }
    }

    val coverPool = remember(popularBooks, screenBooks, bioBooks) {
        (popularBooks + screenBooks + bioBooks).mapNotNull { it.thumbnail.takeIf(String::isNotBlank) }.distinct()
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val columns = (maxWidth / 225.dp).toInt().coerceIn(1, 4)

        Box(Modifier.fillMaxSize()) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(200.dp)
                    .background(Brush.verticalGradient(listOf(Color(0xFF1E3264).copy(alpha = 0.45f), Color.Transparent)))
            )

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(24.dp)
            ) {
                item(key = "ab_top") { BackBar("Audiolibros", onBack) }

                item(key = "ab_trending") {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("Lanzamientos nuevos y en tendencia", fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
                        if (loading && popularBooks.isEmpty()) {
                            CircularProgressIndicator(color = Green)
                        } else if (popularBooks.isEmpty()) {
                            AudiobookRetryMessage(
                                message = loadError ?: "No se encontraron audiolibros en este momento.",
                                onRetry = { reloadKey++ }
                            )
                        } else {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                                itemsIndexed(popularBooks.take(12), key = { idx, b -> "ab_pop_${idx}_${b.videoId}" }) { idx, book ->
                                    MediaCard(
                                        title = book.title,
                                        subtitle = book.artist.ifBlank { "Audiolibro" },
                                        thumbnail = book.thumbnail,
                                        songForMenu = book,
                                        player = player,
                                        quickPlay = {
                                            player.playQueue(popularBooks, idx, PlaySource("Audiolibros", route = Route.AudiobooksExplore))
                                        }
                                    ) {
                                        player.playQueue(popularBooks, idx, PlaySource("Audiolibros", route = Route.AudiobooksExplore))
                                    }
                                }
                            }
                        }
                    }
                }

                item(key = "ab_categories") {
                    val visibleCategories = if (showAllGenres) {
                        SearchDiscoveryCatalog.audiobookCategories
                    } else {
                        SearchDiscoveryCatalog.audiobookCategories.take(12)
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Explora más géneros", fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f))
                            TextButton(onClick = { showAllGenres = !showAllGenres }) {
                                Text(
                                    if (showAllGenres) "Ver menos géneros" else "Explorar todos los géneros (${SearchDiscoveryCatalog.audiobookCategories.size})",
                                    color = Green
                                )
                            }
                        }
                        ResponsiveCardGridRows(
                            count = visibleCategories.size,
                            columns = columns
                        ) { idx, cellModifier ->
                            val cat = visibleCategories[idx]
                            val thumb = if (coverPool.isNotEmpty()) coverPool[idx % coverPool.size] else ""
                            SpotifyCategoryTile(
                                title = cat.title,
                                colorArgb = cat.colorArgb,
                                coverUrl = thumb,
                                icon = Icons.AutoMirrored.Filled.MenuBook,
                                height = 94.dp,
                                modifier = cellModifier,
                                onClick = { open(Route.AudiobookCategory(cat)) }
                            )
                        }
                    }
                }

                if (screenBooks.isNotEmpty()) {
                    item(key = "ab_screen") {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text("Escúchalo antes de verlo", fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                                itemsIndexed(screenBooks.take(12), key = { idx, b -> "ab_scr_${idx}_${b.videoId}" }) { idx, book ->
                                    MediaCard(
                                        title = book.title,
                                        subtitle = book.artist.ifBlank { "Audiolibro" },
                                        thumbnail = book.thumbnail,
                                        songForMenu = book,
                                        player = player,
                                        quickPlay = {
                                            player.playQueue(screenBooks, idx, PlaySource("Audiolibros", route = Route.AudiobooksExplore))
                                        }
                                    ) {
                                        player.playQueue(screenBooks, idx, PlaySource("Audiolibros", route = Route.AudiobooksExplore))
                                    }
                                }
                            }
                        }
                    }
                }

                item(key = "ab_previews") {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("Obras y avances destacados", fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
                        ResponsiveCardGridRows(
                            count = SearchDiscoveryCatalog.featuredAudiobookPreviews.size,
                            columns = minOf(2, columns),
                            horizontalSpacing = 14.dp,
                            verticalSpacing = 14.dp
                        ) { idx, cellModifier ->
                            val preview = SearchDiscoveryCatalog.featuredAudiobookPreviews[idx]
                            val sampleThumb = if (coverPool.isNotEmpty()) coverPool[idx % coverPool.size] else ""
                            AudiobookPreviewDesktopCard(preview, sampleThumb, cellModifier) {
                                scope.launch {
                                    val tracks = runCatching { YTMusicApi.searchSongs(preview.searchQuery) }
                                        .getOrDefault(emptyList())
                                        .map { it.toDesktopSong() }
                                    if (tracks.isNotEmpty()) {
                                        player.playQueue(tracks, 0, PlaySource(preview.title, route = Route.AudiobooksExplore))
                                    } else if (popularBooks.isNotEmpty()) {
                                        player.playQueue(popularBooks, idx % popularBooks.size, PlaySource("Audiolibros"))
                                    }
                                }
                            }
                        }
                    }
                }

                if (bioBooks.isNotEmpty()) {
                    item(key = "ab_bio") {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text("Detrás de la música", fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                                itemsIndexed(bioBooks.take(12), key = { idx, b -> "ab_bio_${idx}_${b.videoId}" }) { idx, book ->
                                    MediaCard(
                                        title = book.title,
                                        subtitle = book.artist.ifBlank { "Audiolibro" },
                                        thumbnail = book.thumbnail,
                                        songForMenu = book,
                                        player = player,
                                        quickPlay = {
                                            player.playQueue(bioBooks, idx, PlaySource("Detrás de la música", route = Route.AudiobooksExplore))
                                        }
                                    ) {
                                        player.playQueue(bioBooks, idx, PlaySource("Detrás de la música", route = Route.AudiobooksExplore))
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

@Composable
private fun AudiobookPreviewDesktopCard(
    preview: FeaturedAudiobookPreviewSpec,
    coverUrl: String,
    modifier: Modifier = Modifier,
    onPlayClick: () -> Unit
) {
    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier = modifier
            .clip(shape)
            .background(Color(preview.cardColor or 0xFF000000L))
            .clickable(onClick = onPlayClick)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            RemoteImage(coverUrl, Modifier.size(64.dp).clip(RoundedCornerShape(8.dp)))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(preview.title, color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(preview.authorAndMeta, color = Color.White.copy(alpha = 0.78f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Text(preview.synopsis, color = Color.White.copy(alpha = 0.9f), fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color.Black.copy(alpha = 0.28f))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Filled.Headphones, contentDescription = null, tint = Color.White, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(6.dp))
                Text("Avance del audiolibro", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Medium)
            }
            Spacer(Modifier.weight(1f))
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(Color.White)
                    .clickable(onClick = onPlayClick),
                contentAlignment = Alignment.Center
            ) {
                DesktopIcon(Icons.Filled.PlayArrow, contentDescription = "Reproducir", tint = Color.Black, modifier = Modifier.size(22.dp))
            }
        }
    }
}

@Composable
private fun AudiobookRetryMessage(message: String, onRetry: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(message, color = Muted)
        OutlinedButton(onClick = onRetry) { Text("Reintentar", color = Green) }
    }
}

@Composable
internal fun DesktopAudiobookCategoryScreen(
    r: Route.AudiobookCategory,
    player: PlayerController,
    favs: FavoritesController,
    onBack: () -> Unit
) {
    val category: AudiobookCategorySpec = r.category
    var catalog by remember(category.title) {
        mutableStateOf(DesktopDiscoveryCache.audiobookCategories[category.title])
    }
    var loading by remember(category.title) { mutableStateOf(catalog == null) }
    var filterQuery by remember(category.title) { mutableStateOf("") }
    var customResults by remember { mutableStateOf<List<Song>>(emptyList()) }
    var searchingCustom by remember { mutableStateOf(false) }
    var loadError by remember(category.title) { mutableStateOf<String?>(null) }
    var reloadKey by remember(category.title) { mutableStateOf(0) }

    LaunchedEffect(category.title, reloadKey) {
        if (catalog != null && catalog?.all?.isNotEmpty() == true && reloadKey == 0) {
            loading = false
            return@LaunchedEffect
        }
        loading = true
        loadError = null
        try {
            val loaded = SearchDiscoveryCatalog.loadAudiobookCategoryCatalog(category, forceRefresh = reloadKey > 0)
            if (loaded.all.isNotEmpty()) {
                DesktopDiscoveryCache.audiobookCategories[category.title] = loaded
            }
            catalog = loaded
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            catalog = AudiobookCategoryCatalog(emptyList(), emptyList(), emptyList())
            loadError = SearchDiscoveryCatalog.AUDIOBOOK_NETWORK_ERROR
        } finally {
            loading = false
        }
    }

    LaunchedEffect(filterQuery, category.title) {
        val trimmed = filterQuery.trim()
        if (trimmed.isBlank()) {
            customResults = emptyList()
            searchingCustom = false
            return@LaunchedEffect
        }
        searchingCustom = true
        delay(340)
        customResults = try {
            SearchDiscoveryCatalog.searchAudiobooksInCategory(category, trimmed).map { it.toDesktopSong() }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        } finally {
            searchingCustom = false
        }
    }

    val featuredSongs = remember(catalog) { catalog?.featured.orEmpty().map { it.toDesktopSong() } }
    val recommendedSongs = remember(catalog) { catalog?.recommended.orEmpty().map { it.toDesktopSong() } }
    val allSongs = remember(catalog) { catalog?.all.orEmpty().map { it.toDesktopSong() } }
    val source = PlaySource("Audiolibros: ${category.title}", route = r)

    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(210.dp)
                .background(Brush.verticalGradient(listOf(Color(category.colorArgb or 0xFF000000L).copy(alpha = 0.55f), Color.Transparent)))
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item(key = "cat_top") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    BackBar(category.title, onBack)
                    Text("Audiolibros · ${category.title}", color = Muted, fontSize = 13.sp)
                    OutlinedTextField(
                        value = filterQuery,
                        onValueChange = { filterQuery = it },
                        placeholder = { Text("Buscar en ${category.title}...") },
                        leadingIcon = { DesktopIcon(Icons.Filled.Search, contentDescription = null) },
                        trailingIcon = {
                            if (filterQuery.isNotEmpty()) {
                                IconButton(onClick = { filterQuery = "" }) {
                                    DesktopIcon(Icons.Filled.Close, contentDescription = "Limpiar")
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(50),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            if (filterQuery.isNotBlank()) {
                when {
                    searchingCustom -> item { CircularProgressIndicator(color = Green) }
                    customResults.isEmpty() -> item { Text("No se encontraron audiolibros para «${filterQuery.trim()}».", color = Muted) }
                    else -> {
                        item { Text("Resultados en ${category.title}", fontSize = 20.sp, fontWeight = FontWeight.ExtraBold) }
                        itemsIndexed(customResults, key = { idx, s -> "ab_sr_${idx}_${s.videoId}" }) { idx, book ->
                            SongRow(
                                song = book,
                                number = idx + 1,
                                isCurrent = player.current?.videoId == book.videoId,
                                isFav = favs.isFav(book.videoId),
                                onToggleFav = favs.toggleOf(book),
                                player = player
                            ) { player.playQueue(customResults, idx, source) }
                        }
                    }
                }
            } else if (loading) {
                item { CircularProgressIndicator(color = Green) }
            } else if (allSongs.isEmpty()) {
                item(key = "cat_error") {
                    AudiobookRetryMessage(
                        message = loadError ?: "No se encontraron audiolibros en esta categoría.",
                        onRetry = { reloadKey++ }
                    )
                }
            } else {
                if (featuredSongs.isNotEmpty()) {
                    item {
                        Text("Populares en ${category.title}", fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
                        Spacer(Modifier.height(10.dp))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            itemsIndexed(featuredSongs, key = { idx, s -> "ab_f_${idx}_${s.videoId}" }) { idx, book ->
                                MediaCard(
                                    title = book.title,
                                    subtitle = book.artist.ifBlank { "Audiolibro" },
                                    thumbnail = book.thumbnail,
                                    songForMenu = book,
                                    player = player,
                                    quickPlay = { player.playQueue(featuredSongs, idx, source) }
                                ) { player.playQueue(featuredSongs, idx, source) }
                            }
                        }
                    }
                }
                if (recommendedSongs.isNotEmpty()) {
                    item {
                        Text("Obras destacadas y recomendadas", fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
                        Spacer(Modifier.height(10.dp))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            itemsIndexed(recommendedSongs, key = { idx, s -> "ab_r_${idx}_${s.videoId}" }) { idx, book ->
                                MediaCard(
                                    title = book.title,
                                    subtitle = book.artist.ifBlank { "Audiolibro" },
                                    thumbnail = book.thumbnail,
                                    songForMenu = book,
                                    player = player,
                                    quickPlay = { player.playQueue(recommendedSongs, idx, source) }
                                ) { player.playQueue(recommendedSongs, idx, source) }
                            }
                        }
                    }
                }
                if (allSongs.isNotEmpty()) {
                    item {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Todos los audiolibros (${allSongs.size})", fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f))
                            PlayButton("Reproducir todo") { player.playQueue(allSongs, 0, source) }
                        }
                    }
                    itemsIndexed(allSongs, key = { idx, s -> "ab_all_${idx}_${s.videoId}" }) { idx, book ->
                        SongRow(
                            song = book,
                            number = idx + 1,
                            isCurrent = player.current?.videoId == book.videoId,
                            isFav = favs.isFav(book.videoId),
                            onToggleFav = favs.toggleOf(book),
                            player = player
                        ) { player.playQueue(allSongs, idx, source) }
                    }
                }
            }
        }
    }
}

// ───────────────────────────── Conciertos y sesiones en vivo ─────────────────────────────

@Composable
internal fun DesktopLiveSessionsScreen(
    player: PlayerController,
    favs: FavoritesController,
    open: (Route) -> Unit,
    onBack: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var activeTab by remember { mutableIntStateOf(0) } // 0 = Sesiones en vivo, 1 = Cartelera de eventos
    var selectedPreset by remember { mutableStateOf(SearchDiscoveryCatalog.liveSessionPresets.first()) }
    var sessions by remember { mutableStateOf<List<Song>>(emptyList()) }
    var loadingSessions by remember { mutableStateOf(true) }

    var selectedCity by remember { mutableStateOf(SearchDiscoveryCatalog.liveEventCities.first()) }
    var selectedGenre by remember { mutableStateOf("") }
    var cityMenuOpen by remember { mutableStateOf(false) }
    var genreMenuOpen by remember { mutableStateOf(false) }
    var artistThumbs by remember { mutableStateOf<Map<String, String>>(emptyMap()) }

    LaunchedEffect(selectedPreset) {
        loadingSessions = true
        sessions = try {
            SearchDiscoveryCatalog.searchLiveSessionPreset(selectedPreset).map { it.toDesktopSong() }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        } finally {
            loadingSessions = false
        }
    }

    LaunchedEffect(activeTab) {
        if (activeTab == 1 && artistThumbs.isEmpty()) {
            SearchDiscoveryCatalog.initialLiveEvents.forEach { ev ->
                val thumb = DesktopDiscoveryCache.loadCover("live_artist:${ev.artist}") {
                    YTMusicApi.searchSongs(ev.artist).firstOrNull { it.thumbnail.isNotBlank() }?.thumbnail.orEmpty()
                }
                if (thumb.isNotBlank()) {
                    artistThumbs = artistThumbs + (ev.artist to thumb)
                }
            }
        }
    }

    val filteredEvents = remember(selectedGenre) {
        if (selectedGenre.isBlank()) SearchDiscoveryCatalog.initialLiveEvents
        else SearchDiscoveryCatalog.initialLiveEvents
            .filter { it.genre.equals(selectedGenre, ignoreCase = true) }
            .ifEmpty { SearchDiscoveryCatalog.initialLiveEvents }
    }

    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(210.dp)
                .background(Brush.verticalGradient(listOf(Color(0xFF7C3AED).copy(alpha = 0.42f), Color.Transparent)))
        )

        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            BackBar("Conciertos y sesiones", onBack)

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DesktopFilterPill("Sesiones en vivo y Unplugged", selected = activeTab == 0) { activeTab = 0 }
                DesktopFilterPill("Cartelera de eventos", selected = activeTab == 1) { activeTab = 1 }
            }

            if (activeTab == 0) {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SearchDiscoveryCatalog.liveSessionPresets.forEach { preset: LiveSessionPresetSpec ->
                        DesktopFilterPill(label = preset.label, selected = preset == selectedPreset, outlined = true) {
                            selectedPreset = preset
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                    if (sessions.isNotEmpty()) {
                        PlayButton("Reproducir todo") {
                            player.playQueue(sessions, 0, PlaySource(selectedPreset.label, route = Route.LiveSessions))
                        }
                    }
                }

                when {
                    loadingSessions -> CircularProgressIndicator(color = Green)
                    sessions.isEmpty() -> Text("No se pudieron cargar las sesiones en este momento.", color = Muted)
                    else -> SongList(sessions, player, favs, PlaySource(selectedPreset.label, route = Route.LiveSessions))
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box {
                        OutlinedButton(onClick = { cityMenuOpen = true }) {
                            Icon(Icons.Filled.LocationOn, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(selectedCity)
                            Icon(Icons.Filled.ArrowDropDown, contentDescription = null)
                        }
                        DropdownMenu(cityMenuOpen, onDismissRequest = { cityMenuOpen = false }) {
                            SearchDiscoveryCatalog.liveEventCities.forEach { city ->
                                DropdownMenuItem(
                                    text = { Text(city) },
                                    trailingIcon = if (city == selectedCity) { { Icon(Icons.Filled.Check, null) } } else null,
                                    onClick = { selectedCity = city; cityMenuOpen = false }
                                )
                            }
                        }
                    }
                    Box {
                        OutlinedButton(onClick = { genreMenuOpen = true }) {
                            Text(if (selectedGenre.isBlank()) "Todos los géneros" else selectedGenre)
                            Icon(Icons.Filled.ArrowDropDown, contentDescription = null)
                        }
                        DropdownMenu(genreMenuOpen, onDismissRequest = { genreMenuOpen = false }) {
                            DropdownMenuItem(
                                text = { Text("Todos los géneros") },
                                onClick = { selectedGenre = ""; genreMenuOpen = false }
                            )
                            SearchDiscoveryCatalog.liveEventGenres.forEach { genre ->
                                DropdownMenuItem(
                                    text = { Text(genre) },
                                    trailingIcon = if (genre == selectedGenre) { { Icon(Icons.Filled.Check, null) } } else null,
                                    onClick = { selectedGenre = genre; genreMenuOpen = false }
                                )
                            }
                        }
                    }
                }

                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(22.dp),
                    contentPadding = PaddingValues(bottom = 24.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    item(key = "live_events_pop") {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("Populares en $selectedCity", fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                                itemsIndexed(filteredEvents, key = { idx, ev -> "ev_${idx}_${ev.artist}" }) { _, ev ->
                                    LiveConcertDesktopCard(
                                        event = ev,
                                        city = selectedCity,
                                        thumbnail = artistThumbs[ev.artist].orEmpty(),
                                        onClick = { open(Route.Artist(ev.artist)) }
                                    )
                                }
                            }
                        }
                    }

                    item(key = "live_venues") {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("Lugares de eventos recomendados", fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                                itemsIndexed(SearchDiscoveryCatalog.initialLiveVenues, key = { idx, v -> "ven_${idx}_${v.name}" }) { idx, venue ->
                                    val sampleArtist = SearchDiscoveryCatalog.initialLiveEvents.getOrNull(idx)?.artist.orEmpty()
                                    LiveVenueDesktopCard(
                                        venue = venue,
                                        thumbnail = artistThumbs[sampleArtist].orEmpty(),
                                        onClick = {
                                            val firstArtist = venue.artistsSummary.substringBefore(",").trim()
                                            if (firstArtist.isNotBlank()) open(Route.Artist(firstArtist))
                                        }
                                    )
                                }
                            }
                        }
                    }

                    item(key = "live_near_banner") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(CardBg)
                                .clickable {
                                    scope.launch {
                                        val songs = runCatching { YTMusicApi.searchSongs("Alex Ubago Bersuit Vergarabat en vivo") }
                                            .getOrDefault(emptyList())
                                            .map { it.toDesktopSong() }
                                        if (songs.isNotEmpty()) {
                                            player.playQueue(songs, 0, PlaySource("Conciertos cerca de ti", route = Route.LiveSessions))
                                        }
                                    }
                                }
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(64.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Brush.linearGradient(listOf(Color(0xFF00B4DB), Color(0xFF0083B0)))),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Filled.CalendarToday, contentDescription = null, tint = Color.White, modifier = Modifier.size(26.dp))
                            }
                            Spacer(Modifier.width(14.dp))
                            Column(Modifier.weight(1f)) {
                                Text("Conciertos cerca de ti", fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
                                Text("Escucha canciones en vivo de artistas que salen de gira.", color = Muted, fontSize = 13.sp)
                            }
                            Box(
                                modifier = Modifier.size(40.dp).clip(CircleShape).background(Green),
                                contentAlignment = Alignment.Center
                            ) {
                                DesktopIcon(Icons.Filled.PlayArrow, contentDescription = "Reproducir", tint = Color.Black)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LiveConcertDesktopCard(
    event: LiveConcertEventSpec,
    city: String,
    thumbnail: String,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .width(168.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
    ) {
        Box(Modifier.size(168.dp).clip(RoundedCornerShape(12.dp)).background(CardBg)) {
            RemoteImage(thumbnail, Modifier.fillMaxSize())
            Column(
                modifier = Modifier
                    .padding(8.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0xDD121212))
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(event.monthShort, color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Medium)
                Text(event.dayNumber, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(event.artist, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
            event.venue.replace("San Miguel de Tucumán", city),
            color = Muted,
            fontSize = 12.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun LiveVenueDesktopCard(
    venue: LiveVenueSpec,
    thumbnail: String,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .width(168.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier
                .size(168.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(Green)
                .padding(12.dp)
        ) {
            Text("VENUE", color = Color.Black, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
            Box(
                modifier = Modifier
                    .size(96.dp)
                    .clip(CircleShape)
                    .background(Color.White)
                    .align(Alignment.Center),
                contentAlignment = Alignment.Center
            ) {
                if (thumbnail.isNotBlank()) {
                    RemoteImage(thumbnail, Modifier.fillMaxSize())
                } else {
                    Text(venue.name.take(2).uppercase(), color = Color.Black, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(venue.name, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(venue.artistsSummary, color = Muted, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}
