package com.marco.nuvox.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyHorizontalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.EmojiEmotions
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.NewReleases
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.TrendingUp
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import coil.compose.AsyncImage
import com.marco.nuvox.data.AppSettings
import com.marco.nuvox.data.AppSettings.VideoOpenMode
import com.marco.nuvox.data.ExploreFeed
import com.marco.nuvox.data.ExploreShortcut
import com.marco.nuvox.data.HomeItem
import com.marco.nuvox.data.HomeItemType
import com.marco.nuvox.data.HomeSection
import com.marco.nuvox.data.HomeSectionLayout
import com.marco.nuvox.data.MoodGenreCategory
import com.marco.nuvox.data.MoodGenreSection
import com.marco.nuvox.data.NuvoxLog
import com.marco.nuvox.data.SearchResult
import com.marco.nuvox.data.YTMusicApi
import com.marco.nuvox.player.PlaybackQueue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlin.math.abs

// browseIds CONFIRMADOS con logcat (respuesta real de FEmusic_explore, 19/09).
private const val BROWSE_MOODS = "FEmusic_moods_and_genres"
private const val BROWSE_NEW_RELEASES = "FEmusic_new_releases"

private const val RANKED_ROWS_LIMIT = 10
private const val LIST_ROWS_LIMIT = 8

// Paleta de respaldo idéntica a las franjas laterales de YouTube Music
private val YTMusicStripePalette = listOf(
    0xFFE040FB, // Violeta / Pop
    0xFFFFB300, // Ámbar / Transporte / Para el camino
    0xFF00E5FF, // Cian / Dance y electrónica
    0xFFFF5722, // Naranja / Energía / Hiphop
    0xFF8AB4F8, // Azul suave / Relajación
    0xFFCFD8DC, // Gris claro / Concentración / Clásica
    0xFF1DB954, // Verde
    0xFFFF5252, // Coral
    0xFFD4E157  // Lima
)

private fun resolveMoodStripeColor(title: String, rawColorArgb: Long?): Color {
    if (rawColorArgb != null && rawColorArgb != 0L && rawColorArgb != 0xFF2A2A2A) {
        return Color(rawColorArgb)
    }
    val fallbackHex = when {
        title.contains("Concentración", ignoreCase = true) ||
                title.contains("Clásica", ignoreCase = true) -> 0xFFCFD8DC
        title.contains("Pop", ignoreCase = true) -> 0xFFE040FB
        title.contains("camino", ignoreCase = true) ||
                title.contains("Transporte", ignoreCase = true) -> 0xFFFFB300
        title.contains("Relajación", ignoreCase = true) ||
                title.contains("Relax", ignoreCase = true) -> 0xFF8AB4F8
        title.contains("Hiphop", ignoreCase = true) ||
                title.contains("Energía", ignoreCase = true) -> 0xFFFF5722
        title.contains("Dance", ignoreCase = true) ||
                title.contains("electrón", ignoreCase = true) -> 0xFF00E5FF
        else -> YTMusicStripePalette[abs(title.hashCode()) % YTMusicStripePalette.size]
    }
    return Color(fallbackHex)
}

private fun isMoodOrGenreSection(section: HomeSection): Boolean {
    if (section.items.any { it.id.startsWith("mood:") || it.id.startsWith("mood_browse:") }) {
        return true
    }
    val t = section.title.lowercase()
    return t.contains("ánimo") || t.contains("animo") || t.contains("género") || t.contains("genero") || t.contains("mood")
}

private fun iconForShortcut(iconType: String?, browseId: String = ""): ImageVector = when {
    iconType == "MUSIC_NEW_RELEASE" || browseId == BROWSE_NEW_RELEASES -> Icons.Rounded.NewReleases
    iconType == "TRENDING_UP" || browseId.contains("chart", ignoreCase = true) -> Icons.Rounded.TrendingUp
    iconType == "STICKER_EMOTICON" || browseId == BROWSE_MOODS -> Icons.Rounded.EmojiEmotions
    else -> Icons.Rounded.MusicNote
}

private fun HomeItem.toSearchResult() = SearchResult(
    videoId = id,
    title = title,
    artist = subtitle,
    duration = 0,
    thumbnail = thumbnail,
    views = "",
    durationText = "",
    publishedTime = ""
)

private fun HomeSection.isMusicVideo(item: HomeItem): Boolean {
    val heading = title.lowercase().replace('í', 'i')
    return item.type == HomeItemType.SONG &&
        (item.isWideThumbnail || "videos musicales" in heading || "music videos" in heading)
}

private data class DisplayMoodPill(
    val title: String,
    val params: String,
    val stripeColor: Color
)

private fun buildMoodPills(
    section: HomeSection,
    flatMoodCategories: List<MoodGenreCategory>
): List<DisplayMoodPill> {
    val colorMap = flatMoodCategories.associateBy({ it.title.lowercase() }, { it.colorArgb })
    val paramsMap = flatMoodCategories.associateBy({ it.title.lowercase() }, { it.params })

    val fromSection = section.items.map { item ->
        val rawParams = when {
            item.id.startsWith("mood:") -> item.id.removePrefix("mood:")
            item.id.startsWith("mood_browse:") -> item.id.removePrefix("mood_browse:")
            else -> paramsMap[item.title.lowercase()].orEmpty()
        }
        val matchedColor = item.colorArgb ?: colorMap[item.title.lowercase()]
        DisplayMoodPill(
            title = item.title,
            params = rawParams,
            stripeColor = resolveMoodStripeColor(item.title, matchedColor)
        )
    }
    return if (fromSection.size >= 6) {
        fromSection
    } else if (flatMoodCategories.isNotEmpty()) {
        flatMoodCategories.map { cat ->
            DisplayMoodPill(
                title = cat.title,
                params = cat.params,
                stripeColor = resolveMoodStripeColor(cat.title, cat.colorArgb)
            )
        }
    } else {
        fromSection
    }
}

@Composable
fun ExploreScreen(
    controller: Player? = null,
    onSongClick: (List<SearchResult>, Int) -> Unit = { _, _ -> },
    onAddToPlaylist: (SearchResult) -> Unit = {},
    onMoodCategoryClick: (String, String) -> Unit = { _, _ -> },
    onNavigateSettings: () -> Unit = {},
    onArtistClick: (String) -> Unit = {},
    onCatalogAlbumClick: (HomeItem) -> Unit = {},
    onCatalogPlaylistClick: (HomeItem) -> Unit = {},
    onSearchClick: () -> Unit = {},
    onChartsClick: (ExploreShortcut) -> Unit = {}
) {
    var feed by remember { mutableStateOf<ExploreFeed?>(null) }
    var isLoadingFeed by remember { mutableStateOf(true) }
    var reloadCounter by remember { mutableIntStateOf(0) }

    var moodSections by remember { mutableStateOf<List<MoodGenreSection>>(emptyList()) }
    var isLoadingMoods by remember { mutableStateOf(true) }
    var showAllMoodsModal by remember { mutableStateOf(false) }

    // Video pendiente de elegir entre "Ver video" / "Solo audio", y
    // video que se está reproduciendo en pantalla completa.
    var pendingVideoChoice by remember { mutableStateOf<Pair<HomeSection, HomeItem>?>(null) }
    var showVideo by remember { mutableStateOf(false) }

    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    LaunchedEffect(reloadCounter, AppSettings.catalogCountry) {
        isLoadingFeed = true
        try {
            feed = YTMusicApi.getExploreFeedCached(forceRefresh = reloadCounter > 0)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            e.printStackTrace()
        } finally {
            isLoadingFeed = false
        }
    }

    LaunchedEffect(Unit) {
        isLoadingMoods = true
        try {
            moodSections = YTMusicApi.getMoodsAndGenres()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            e.printStackTrace()
        } finally {
            isLoadingMoods = false
        }
    }

    val shortcuts = feed?.shortcuts.orEmpty()
    val sections = feed?.sections.orEmpty()
    val flatMoodCategories = remember(moodSections) { moodSections.flatMap { it.categories } }

    // Verificamos si el feed de Explorar ya trajo una sección "Ánimo y géneros"
    val feedMoodSectionIndex = remember(sections) {
        sections.indexOfFirst { isMoodOrGenreSection(it) }
    }

    val onShortcutClick: (ExploreShortcut) -> Unit = { shortcut ->
        when (shortcut.browseId) {
            BROWSE_MOODS -> {
                if (flatMoodCategories.isNotEmpty()) {
                    showAllMoodsModal = true
                } else if (feedMoodSectionIndex >= 0) {
                    scope.launch { listState.animateScrollToItem(2 + feedMoodSectionIndex * 2) }
                }
            }
            BROWSE_NEW_RELEASES ->
                if (sections.isNotEmpty()) scope.launch { listState.animateScrollToItem(2) }
            else -> onChartsClick(shortcut)
        }
    }

    fun playSection(section: HomeSection, item: HomeItem, video: Boolean = false) {
        val songs = section.items.filter { it.type == HomeItemType.SONG }
        val index = songs.indexOfFirst { it.id == item.id }
        if (index < 0) return
        val queue = songs.map { it.toSearchResult() }
        if (video) {
            val player = controller ?: return
            PlaybackQueue.playFrom(queue, index, player, scope, asVideo = true)
            showVideo = true
        } else {
            onSongClick(queue, index)
        }
    }

    val handleItemClick: (HomeSection, HomeItem) -> Unit = { section, item ->
        NuvoxLog.d(
            "NuvoxExplore",
            "Tap en \"${item.title}\": type=${item.type}, id=${item.id}, wide=${item.isWideThumbnail}"
        )
        if (item.id.startsWith("mood:") || item.id.startsWith("mood_browse:")) {
            val params = when {
                item.id.startsWith("mood:") -> item.id.removePrefix("mood:")
                item.id.startsWith("mood_browse:") -> item.id.removePrefix("mood_browse:")
                else -> ""
            }
            onMoodCategoryClick(item.title, params)
        } else {
            when (item.type) {
                HomeItemType.SONG -> {
                    if (section.isMusicVideo(item)) {
                        when (AppSettings.videoOpenMode) {
                            VideoOpenMode.ASK -> pendingVideoChoice = section to item
                            VideoOpenMode.AUDIO -> playSection(section, item)
                            VideoOpenMode.VIDEO -> playSection(section, item, video = true)
                        }
                    } else {
                        playSection(section, item)
                    }
                }
                HomeItemType.ALBUM -> onCatalogAlbumClick(item)
                HomeItemType.PLAYLIST -> onCatalogPlaylistClick(item)
                HomeItemType.ARTIST -> onArtistClick(item.title)
            }
        }
    }

    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF121212))
            .statusBarsPadding(),
        contentPadding = PaddingValues(bottom = 140.dp)
    ) {
        // 0 — Encabezado
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 8.dp)
                    .padding(vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Explorar",
                    color = Color.White,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = onSearchClick) {
                    Icon(Icons.Rounded.Search, contentDescription = "Buscar", tint = Color.White)
                }
                AccountMenuButton(onNavigateSettings = onNavigateSettings)
            }
        }

        // 1 — Accesos rápidos estilo YouTube Music (ícono arriba a la izquierda + título abajo)
        item {
            if (shortcuts.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .padding(top = 4.dp, bottom = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    shortcuts.forEach { shortcut ->
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .height(92.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(0xFF1E1E1E))
                                .clickable { onShortcutClick(shortcut) }
                                .padding(12.dp),
                            verticalArrangement = Arrangement.SpaceBetween,
                            horizontalAlignment = Alignment.Start
                        ) {
                            Icon(
                                imageVector = iconForShortcut(shortcut.iconType, shortcut.browseId),
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(22.dp)
                            )
                            Text(
                                text = shortcut.title,
                                color = Color.White,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 2,
                                lineHeight = 16.sp,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        // Feed real de Explorar
        when {
            isLoadingFeed -> item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = Color(0xFF1ED760))
                }
            }
            sections.isEmpty() -> item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text("No se pudo cargar Explorar", color = Color(0xFFB3B3B3), fontSize = 14.sp)
                    TextButton(onClick = { reloadCounter++ }) {
                        Text("Reintentar", color = Color(0xFF1ED760))
                    }
                }
            }
            else -> sections.forEach { section ->
                if (isMoodOrGenreSection(section)) {
                    item {
                        ExploreSectionHeader(
                            title = "Estados de ánimo y géneros",
                            showChevron = true,
                            onShowAll = if (flatMoodCategories.isNotEmpty()) {
                                { showAllMoodsModal = true }
                            } else null
                        )
                    }
                    item {
                        val moodPills = remember(section, flatMoodCategories) {
                            buildMoodPills(section, flatMoodCategories)
                        }
                        YTMusicMoodsHorizontalGrid(
                            pills = moodPills,
                            onPillClick = { pill -> onMoodCategoryClick(pill.title, pill.params) }
                        )
                    }
                } else {
                    val playlistMoreId = section.moreBrowseId?.takeIf { it.startsWith("VL") }
                    item {
                        ExploreSectionHeader(
                            title = section.title,
                            onShowAll = playlistMoreId?.let { moreId ->
                                {
                                    onCatalogPlaylistClick(
                                        HomeItem(
                                            type = HomeItemType.PLAYLIST,
                                            id = moreId,
                                            title = section.title,
                                            subtitle = "",
                                            thumbnail = section.items.firstOrNull()?.thumbnail ?: ""
                                        )
                                    )
                                }
                            }
                        )
                    }
                    item {
                        ExploreSectionContent(
                            section = section,
                            onItemClick = { item -> handleItemClick(section, item) },
                            onAddToPlaylist = { onAddToPlaylist(it.toSearchResult()) }
                        )
                    }
                }
            }
        }

        // Si el feed NO trajo una sección de Ánimo y géneros por su cuenta, la mostramos aquí abajo con el mismo diseño YT Music
        if (feedMoodSectionIndex == -1 && (isLoadingMoods || flatMoodCategories.isNotEmpty())) {
            item { Spacer(modifier = Modifier.height(16.dp)) }
            item {
                ExploreSectionHeader(
                    title = "Estados de ánimo y géneros",
                    showChevron = true,
                    onShowAll = if (flatMoodCategories.isNotEmpty()) {
                        { showAllMoodsModal = true }
                    } else null
                )
            }
            if (isLoadingMoods) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(color = Color(0xFF1ED760))
                    }
                }
            } else {
                item {
                    val fallbackPills = remember(flatMoodCategories) {
                        flatMoodCategories.map { cat ->
                            DisplayMoodPill(
                                title = cat.title,
                                params = cat.params,
                                stripeColor = resolveMoodStripeColor(cat.title, cat.colorArgb)
                            )
                        }
                    }
                    YTMusicMoodsHorizontalGrid(
                        pills = fallbackPills,
                        onPillClick = { pill -> onMoodCategoryClick(pill.title, pill.params) }
                    )
                }
            }
        }
    }

    // Modal con todas las categorías de Estados de ánimo y géneros cuando el usuario toca ">" o el acceso rápido superior
    if (showAllMoodsModal && moodSections.isNotEmpty()) {
        AllMoodsAndGenresSheet(
            sections = moodSections,
            onCategoryClick = { cat ->
                showAllMoodsModal = false
                onMoodCategoryClick(cat.title, cat.params)
            },
            onDismiss = { showAllMoodsModal = false }
        )
    }

    // Menú "Ver video" / "Solo audio" al tocar un video musical
    pendingVideoChoice?.let { (section, item) ->
        VideoChoiceSheet(
            title = item.title,
            subtitle = item.subtitle,
            onWatchVideo = {
                pendingVideoChoice = null
                playSection(section, item, video = true)
            },
            onListenAudio = {
                pendingVideoChoice = null
                playSection(section, item)
            },
            onDismiss = { pendingVideoChoice = null }
        )
    }

    // Video en pantalla completa
    if (showVideo && controller != null) {
        val queue by PlaybackQueue.queueFlow.collectAsState()
        val index by PlaybackQueue.currentIndexFlow.collectAsState()
        queue.getOrNull(index)?.let { video ->
            VideoPlayerDialog(
                video = video,
                sessionPlayer = controller,
                onDismiss = { showVideo = false },
                onPlayAudioInstead = {
                    showVideo = false
                    PlaybackQueue.playExploreQueueAsAudio(controller)
                },
                onNextTrack = { PlaybackQueue.playNext(controller, scope) },
                onPreviousTrack = { PlaybackQueue.playPrevious(controller, scope) },
                queueSongs = queue,
                queueCurrentIndex = index,
                onQueueItemClick = { PlaybackQueue.playAt(it, controller, scope) }
            )
        }
    }
}

@Composable
private fun YTMusicMoodsHorizontalGrid(
    pills: List<DisplayMoodPill>,
    onPillClick: (DisplayMoodPill) -> Unit
) {
    if (pills.isEmpty()) return
    val rowCount = minOf(3, pills.size)
    val gridHeight = (rowCount * 50 + (rowCount - 1) * 10).dp

    LazyHorizontalGrid(
        rows = GridCells.Fixed(rowCount),
        modifier = Modifier
            .fillMaxWidth()
            .height(gridHeight)
            .padding(bottom = 8.dp),
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        items(pills) { pill ->
            YTMusicMoodStripeButton(
                title = pill.title,
                stripeColor = pill.stripeColor,
                onClick = { onPillClick(pill) }
            )
        }
    }
}

@Composable
private fun YTMusicMoodStripeButton(
    title: String,
    stripeColor: Color,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .width(172.dp)
            .height(48.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(Color(0xFF1E1E1E))
            .clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Franja vertical izquierda completa al estilo YouTube Music
        Box(
            modifier = Modifier
                .width(6.dp)
                .fillMaxHeight()
                .background(stripeColor)
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = title,
            color = Color.White,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(end = 12.dp)
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AllMoodsAndGenresSheet(
    sections: List<MoodGenreSection>,
    onCategoryClick: (MoodGenreCategory) -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF121212)
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding(),
            contentPadding = PaddingValues(bottom = 32.dp)
        ) {
            item {
                Text(
                    text = "Estados de ánimo y géneros",
                    color = Color.White,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                )
            }
            sections.forEach { section ->
                if (section.title.isNotBlank()) {
                    item {
                        Text(
                            text = section.title,
                            color = Color(0xFFB3B3B3),
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                        )
                    }
                }
                val rows = section.categories.chunked(2)
                items(rows) { row ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 5.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        row.forEach { cat ->
                            Box(modifier = Modifier.weight(1f)) {
                                YTMusicMoodStripeButton(
                                    title = cat.title,
                                    stripeColor = resolveMoodStripeColor(cat.title, cat.colorArgb),
                                    onClick = { onCategoryClick(cat) }
                                )
                            }
                        }
                        if (row.size == 1) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VideoChoiceSheet(
    title: String,
    subtitle: String,
    onWatchVideo: () -> Unit,
    onListenAudio: () -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF1E1E1E)
    ) {
        Column(modifier = Modifier.navigationBarsPadding().padding(bottom = 16.dp)) {
            Column(modifier = Modifier.padding(horizontal = 24.dp).padding(bottom = 12.dp)) {
                Text(
                    title,
                    color = Color.White,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (subtitle.isNotBlank()) {
                    Text(
                        subtitle,
                        color = Color(0xFFB3B3B3),
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            VideoChoiceRow(icon = Icons.Rounded.Videocam, label = "Ver video", onClick = onWatchVideo)
            VideoChoiceRow(icon = Icons.Rounded.Headphones, label = "Solo audio", onClick = onListenAudio)
        }
    }
}

@Composable
private fun VideoChoiceRow(icon: ImageVector, label: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 24.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = Color.White)
        Spacer(modifier = Modifier.width(16.dp))
        Text(label, color = Color.White, fontSize = 15.sp)
    }
}

@Composable
private fun ExploreSectionHeader(
    title: String,
    onShowAll: (() -> Unit)? = null,
    showAllLabel: String = "Ver todo",
    showChevron: Boolean = false
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .let { if (onShowAll != null && showChevron) it.clickable { onShowAll() } else it }
            .padding(start = 16.dp, end = 8.dp, top = 16.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            color = Color.White,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.weight(1f)
        )
        if (onShowAll != null) {
            if (showChevron) {
                IconButton(onClick = onShowAll) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = showAllLabel,
                        tint = Color.White
                    )
                }
            } else {
                TextButton(onClick = onShowAll) {
                    Text(showAllLabel, color = Color(0xFFB3B3B3), fontSize = 13.sp)
                }
            }
        }
    }
}

@Composable
private fun ExploreSectionContent(
    section: HomeSection,
    onItemClick: (HomeItem) -> Unit,
    onAddToPlaylist: (HomeItem) -> Unit
) {
    val sectionItems = section.items
    val isRanked = sectionItems.firstOrNull()?.rank != null

    when {
        isRanked -> Column {
            sectionItems.sortedBy { it.rank ?: Int.MAX_VALUE }
                .take(RANKED_ROWS_LIMIT)
                .forEach { item ->
                    ExploreRow(item, section.isMusicVideo(item), { onItemClick(item) }, { onAddToPlaylist(item) })
                }
        }
        section.layout == HomeSectionLayout.CAROUSEL -> LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            items(sectionItems) { item ->
                ExploreCard(item, section.isMusicVideo(item), { onItemClick(item) }, { onAddToPlaylist(item) })
            }
        }
        else -> Column {
            sectionItems.take(LIST_ROWS_LIMIT).forEach { item ->
                ExploreRow(item, section.isMusicVideo(item), { onItemClick(item) }, { onAddToPlaylist(item) })
            }
        }
    }
}

@Composable
private fun ExploreCard(item: HomeItem, isVideo: Boolean, onClick: () -> Unit, onAddToPlaylist: () -> Unit) {
    val wide = item.isWideThumbnail
    val nowPlaying = item.type == HomeItemType.SONG && isNowPlaying(item.id)
    val shape: Shape = if (item.type == HomeItemType.ARTIST) CircleShape else RoundedCornerShape(8.dp)
    Column(modifier = Modifier.width(if (wide) 220.dp else 140.dp).clickable(onClick = onClick)) {
        Box {
            ExploreThumbnail(
                url = item.thumbnail,
                contentDescription = item.title,
                modifier = if (wide) {
                    Modifier.fillMaxWidth().aspectRatio(16f / 9f)
                } else {
                    Modifier.size(140.dp)
                },
                shape = shape,
                nowPlaying = nowPlaying
            )
            if (isVideo) {
                ExploreVideoOptions(onAddToPlaylist, Modifier.align(Alignment.TopEnd))
            }
        }
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            item.title,
            color = if (nowPlaying) NowPlayingGreen else Color.White,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (item.subtitle.isNotBlank()) {
            Text(
                item.subtitle,
                color = Color(0xFFB3B3B3),
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun ExploreRow(item: HomeItem, isVideo: Boolean, onClick: () -> Unit, onAddToPlaylist: () -> Unit) {
    val nowPlaying = item.type == HomeItemType.SONG && isNowPlaying(item.id)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .nowPlayingBackground(nowPlaying)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (item.rank != null) {
            Text(
                text = "${item.rank}",
                color = Color(0xFFB3B3B3),
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.width(28.dp)
            )
        }
        ExploreThumbnail(
            url = item.thumbnail,
            contentDescription = null,
            modifier = if (item.isWideThumbnail) {
                Modifier.width(80.dp).height(45.dp)
            } else {
                Modifier.size(48.dp)
            },
            shape = RoundedCornerShape(4.dp),
            nowPlaying = nowPlaying
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                item.title,
                color = if (nowPlaying) NowPlayingGreen else Color.White,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (item.subtitle.isNotBlank()) {
                Text(
                    item.subtitle,
                    color = Color(0xFFB3B3B3),
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (isVideo) ExploreVideoOptions(onAddToPlaylist)
    }
}

@Composable
private fun ExploreVideoOptions(onAddToPlaylist: () -> Unit, modifier: Modifier = Modifier) {
    var expanded by remember { mutableStateOf(false) }
    Box(modifier) {
        IconButton(
            onClick = { expanded = true },
            modifier = Modifier.size(48.dp)
        ) {
            Box(
                Modifier.size(28.dp).background(Color.Black.copy(alpha = 0.65f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.MoreVert, contentDescription = "Opciones del video", tint = Color.White)
            }
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(
                text = { Text("Agregar a playlist") },
                onClick = {
                    expanded = false
                    onAddToPlaylist()
                }
            )
        }
    }
}

@Composable
private fun ExploreThumbnail(
    url: String,
    contentDescription: String?,
    modifier: Modifier,
    shape: Shape,
    nowPlaying: Boolean = false
) {
    Box(
        modifier = modifier.clip(shape).background(Color(0xFF2A2A2A)),
        contentAlignment = Alignment.Center
    ) {
        if (url.isNotBlank()) {
            AsyncImage(
                model = url,
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Icon(Icons.Rounded.MusicNote, contentDescription = null, tint = Color(0xFF5A5A5A))
        }
        if (nowPlaying) NowPlayingCoverOverlay(0.dp)
    }
}
