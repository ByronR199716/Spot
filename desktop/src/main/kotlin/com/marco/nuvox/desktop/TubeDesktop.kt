package com.marco.nuvox.desktop

import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.semantics.Role
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.marco.nuvox.data.KeyValueStores
import com.marco.nuvoxtube.*
import kotlinx.coroutines.*
import java.awt.Toolkit
import java.awt.Window
import java.awt.datatransfer.StringSelection
import java.io.File
import java.io.IOException

internal data class TubeVideoRequest(
    val video: TubeVideo,
    val positionMs: Long,
    val onBack: () -> Unit,
    val onAudio: (Long) -> Unit
)

internal class DesktopTubeState(dir: File, private val scope: CoroutineScope) {
    private val store = KeyValueStores.get(dir, "tube_library")
    val library = TubeLibrary(store::getString) { key, value ->
        store.edit { if (value == null) remove(key) else putString(key, value) }
    }
    var libraryRevision by mutableIntStateOf(0)
        private set
    var revision by mutableIntStateOf(0)
        private set
    var notice by mutableStateOf<String?>(null)
    val pending = mutableStateListOf<String>()
    val queue = mutableStateListOf<TubeVideo>()
    var videoRequest by mutableStateOf<TubeVideoRequest?>(null)

    fun download(video: TubeVideo) {
        if (video.id in pending || library.downloads().any { it.id == video.id && it.isDownloaded }) return
        val downloadDir = DesktopPreferences.videoDownloads
        pending.add(video.id)
        scope.launch {
            try {
                library.saveDownload(saveTubeVideo(video, downloadDir))
                revision++
                notice = "Video guardado para ver sin conexión."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                notice = e.message ?: "Falló la descarga."
            } finally {
                pending.remove(video.id)
            }
        }
    }

    fun delete(video: TubeVideo) {
        val download = library.downloads().find { it.id == video.id } ?: return
        val file = download.localPath?.let(::File) ?: return
        val changed = editLibrary {
            library.forgetDownload(video.id)
            if (file.exists() && !file.delete()) {
                library.saveDownload(download)
                notice = "No se pudo borrar el archivo. Cerrá el video y volvé a intentar."
            }
        }
        if (changed) revision++
    }

    fun editLibrary(action: () -> Unit): Boolean = try {
        try {
            action()
        } finally {
            libraryRevision++
        }
        true
    } catch (e: IOException) {
        notice = "No se pudo guardar el cambio en la biblioteca de Tube."
        false
    }
}

@Composable
internal fun TubeDesktop(
    state: DesktopTubeState,
    owner: Window,
    onWatching: (Boolean) -> Unit,
    onVideo: () -> Unit,
    resumePosition: (String) -> Long,
    onAudio: (TubeVideo, Long, Boolean) -> Unit,
    onDownloadAudio: (TubeVideo) -> Unit,
    sidebar: DesktopSidebarState,
    pendingSearch: PendingSearch?,
    onSearchConsumed: () -> Unit,
    onQueryCleared: () -> Unit
) {
    val library = state.library
    var tab by remember { mutableStateOf("Inicio") }
    var query by remember { mutableStateOf("") }
    var channel by remember { mutableStateOf<TubeVideo?>(null) }
    var category by remember { mutableStateOf("Todo") }
    var reload by remember { mutableIntStateOf(0) }
    val sidebarInteraction = remember { MutableInteractionSource() }
    val sidebarHovered by sidebarInteraction.collectIsHoveredAsState()
    SideEffect { sidebar.hovered = sidebarHovered }
    DisposableEffect(sidebar) { onDispose { sidebar.hovered = false } }
    val sidebarOpen = sidebar.isExpanded(sidebarHovered)
    var libraryTab by remember { mutableStateOf("Ver más tarde") }
    var videos by remember { mutableStateOf(emptyList<TubeVideo>()) }
    var playing by remember { mutableStateOf<TubeVideo?>(null) }
    var playback by remember { mutableStateOf(TubePlayback()) }
    var podcastRequest by remember { mutableStateOf<TubeVideoRequest?>(null) }
    var podcastPlayback by remember { mutableStateOf(false) }
    var separate by remember { mutableStateOf(false) }
    var full by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }
    var visibleCount by remember { mutableIntStateOf(TUBE_PAGE_SIZE) }
    val grid = rememberLazyGridState()
    val libraryRevision = when (tab) {
        "Suscripciones", "Me gusta", "Ver más tarde", "Historial" -> state.libraryRevision
        "Descargas" -> state.revision
        else -> 0
    }
    val subscriptions = remember(state.libraryRevision) { library.subscriptions() }
    val subscriptionFeed by produceState<List<TubeVideo>?>(null, subscriptions) {
        value = null
        value = orderSubscriptionFeed(
            tubeFeed("Suscripciones", "", "Todo", null, library),
            System.currentTimeMillis()
        )
    }
    val recentUploads = remember(subscriptionFeed) {
        filterSubscriptionFeed(subscriptionFeed.orEmpty(), null, SubscriptionFeedFilter.TODAY, System.currentTimeMillis())
    }
    val savedIds = remember(state.libraryRevision) { library.watchLater().mapTo(hashSetOf()) { it.id } }
    val watching = playing != null
    SideEffect { onWatching(watching) }
    val watchingChanged by rememberUpdatedState(onWatching)
    DisposableEffect(Unit) { onDispose { watchingChanged(false) } }

    fun navigate(destination: String) {
        tab = destination
        query = ""
        onQueryCleared()
    }
    fun openChannel(video: TubeVideo) {
        playing = null
        separate = false
        podcastRequest = null
        channel = video
        tab = "Canal"
        query = ""
        onQueryCleared()
        reload++
    }
    fun play(video: TubeVideo, positionMs: Long = resumePosition(video.id), request: TubeVideoRequest? = null) {
        onVideo()
        podcastRequest = request
        podcastPlayback = request != null || (tab == "Inicio" && category == "Podcasts")
        playback = TubePlayback().apply { position = positionMs.coerceAtLeast(0) }
        state.queue.removeAll { it.id == video.id }
        val shortForm = tab == "Shorts" || video.isShortForm
        val resolved = library.downloads().firstOrNull { it.id == video.id && it.isDownloaded }
            ?: video.takeIf { it.isDownloaded } ?: video.copy(localPath = null)
        playing = if (shortForm && !resolved.isShortForm) resolved.copy(isShortForm = true) else resolved
    }
    fun leaveVideo() {
        playing = null
        separate = false
        val request = podcastRequest
        podcastRequest = null
        request?.onBack?.invoke()
    }

    LaunchedEffect(state.videoRequest) {
        val request = state.videoRequest ?: return@LaunchedEffect
        play(request.video, request.positionMs, request)
        state.videoRequest = null
    }
    LaunchedEffect(pendingSearch) {
        val search = pendingSearch ?: return@LaunchedEffect
        query = search.query
        if (tab != "Shorts") tab = if (query.isBlank()) "Inicio" else "Resultados"
        reload++
        onSearchConsumed()
    }

    fun like(video: TubeVideo) {
        state.editLibrary { library.toggleLike(video) }
    }
    fun watchLater(video: TubeVideo) {
        state.editLibrary { library.toggleWatchLater(video) }
    }
    fun enqueue(video: TubeVideo) {
        if (playing?.id != video.id && state.queue.none { it.id == video.id }) {
            state.queue.add(video)
            state.notice = "Video agregado a la cola."
        }
    }
    fun copy(video: TubeVideo) {
        state.notice = try {
            Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(video.watchUrl), null)
            "Enlace copiado."
        } catch (_: IllegalStateException) {
            "No se pudo copiar el enlace."
        }
    }

    LaunchedEffect(tab, query, category, channel?.channelUrl, reload) {
        visibleCount = TUBE_PAGE_SIZE
        grid.scrollToItem(0)
    }
    val activeSubscriptionFeed = subscriptionFeed.takeIf { tab == "Suscripciones" }
    LaunchedEffect(tab, query, category, channel?.channelUrl, reload, libraryRevision, activeSubscriptionFeed) {
        loading = true
        error = null
        try {
            videos = if (tab == "Suscripciones") activeSubscriptionFeed.orEmpty()
                else tubeFeed(tab, query, category, channel, library)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            videos = emptyList()
            error = "No se pudo cargar el contenido. Revisá la conexión o volvé a intentar."
        } finally {
            loading = false
        }
    }

    val video = playing
    if (video != null) {
        key(video.id) {
            var related by remember { mutableStateOf(emptyList<TubeVideo>()) }
            var relatedLoading by remember { mutableStateOf(false) }
            var relatedFailed by remember { mutableStateOf(false) }
            var segments by remember { mutableStateOf(emptyList<com.marco.nuvox.data.SponsorSegment>()) }
            LaunchedEffect(video.id) { segments = DesktopSponsorBlock.segments(video.id) }
            LaunchedEffect(video.id) {
                if (!video.id.startsWith("local:")) {
                    relatedLoading = true
                    try {
                        related = runInterruptible(Dispatchers.IO) { YouTubeSearchApi.relatedVideos(video.id) }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        relatedFailed = true
                    } finally {
                        relatedLoading = false
                    }
                }
            }
            val isShort = tab == "Shorts" || video.isShortForm
            val index = videos.indexOfFirst { it.id == video.id }
            val previous = videos.getOrNull(index - 1)?.let { { play(it) } }
            val upcoming = state.queue.firstOrNull() ?: videos.getOrNull(index + 1)?.takeIf { index >= 0 }
                ?: if (isShort) related.firstOrNull { it.isShortForm } ?: related.firstOrNull() else related.firstOrNull()
            val next = upcoming?.let { { play(it) } }
            val autoNext = tab == "Shorts" || state.queue.isNotEmpty()
            val onStarted: () -> Unit = {
                if (!video.id.startsWith("local:")) state.editLibrary { library.recordHistory(video) }
            }
            val switchToAudio: () -> Unit = {
                val position = playback.position
                val request = podcastRequest
                leaveVideo()
                if (request != null) request.onAudio(position) else onAudio(video, position, podcastPlayback)
            }
            val isLocal = video.id.startsWith("local:")
            val audioAction: @Composable RowScope.() -> Unit = {
                if (!isLocal) WatchAction(Icons.Filled.Headphones, "Solo audio", action = switchToAudio)
            }
            if (separate) {
                TubePlayerWindow(video, previous, next, autoNext, { separate = false }, onStarted, playback, isShort, audioAction)
            }
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!full) Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(::leaveVideo) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Volver")
                    }
                    Spacer(Modifier.weight(1f))
                    TubeNotice(state)
                }
                if (separate) {
                    TextButton({ separate = false }) { Text("Volver a reproducir en la pestaña") }
                } else {
                    BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                        val sideWidth = (maxWidth * .30f).coerceIn(165.dp, 350.dp)
                    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        val liked = remember(video.id, state.libraryRevision) { library.isLiked(video.id) }
                        TubePlaybackView(video, playback, previous, next, autoNext, onStarted, owner,
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                            segments = segments,
                            onSeparate = { separate = true },
                            onFullScreen = { full = it },
                            isShort = isShort
                        ) {
                            audioAction()
                            if (!isLocal) {
                                val icon = if (liked) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder
                                WatchAction(icon, if (liked) "Quitar Me gusta" else "Me gusta", selected = liked) { like(video) }
                                WatchAction(Icons.Filled.Download, "Descargar", !video.isDownloaded && video.id !in state.pending) {
                                    state.download(video)
                                }
                                WatchAction(Icons.Filled.Share, "Copiar enlace") { copy(video) }
                            }
                        }
                        if (!full) TubeUpNext(
                            queue = state.queue,
                            upcoming = upcoming,
                            related = related,
                            loading = relatedLoading,
                            failed = relatedFailed,
                            onSelect = { play(it) },
                            onRemove = { state.queue.remove(it) },
                            onQueue = ::enqueue,
                            modifier = Modifier.width(sideWidth).fillMaxHeight()
                        )
                    }
                }
            }
        }
    }
    return
}

val colors = MaterialTheme.colorScheme
val inLibrary = tab in tubeLibraryTabs
val onChannel: (TubeSubscription) -> Unit = { sub ->
    openChannel(TubeVideo("", "", sub.channel, "", channelUrl = sub.channelUrl))
}
    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(if (sidebarOpen) 24.dp else 16.dp)) {
        TubeSidebar(
            tab, sidebarOpen, subscriptions, recentUploads, channel,
            interaction = sidebarInteraction,
            onToggle = sidebar::toggle,
            onSelect = { navigate(if (it == "Biblioteca") libraryTab else it) },
            onChannel = onChannel
        )
        Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (inLibrary) {
                TubeHeading("Biblioteca")
                TubeChips(tubeLibraryTabs, tab) {
                    libraryTab = it
                    navigate(it)
                }
            } else {
                TubeHeading(if (tab == "Canal") channel?.channel.orEmpty() else tab)
            }
            if (tab == "Inicio") {
                TubeChips(
                    listOf("Todo", "Música", "Novedades", "En directo", "Videojuegos", "Infantil", "Programación", "Podcasts"),
                    category
                ) { category = it }
            }
            if (tab == "Descargas") OutlinedButton(onClick = {
                val picker = java.awt.FileDialog(owner as? java.awt.Frame, "Abrir audio o video de la PC", java.awt.FileDialog.LOAD)
                val file = try { picker.isVisible = true; picker.files.firstOrNull() } finally { picker.dispose() }
                if (file != null && file.isFile) play(TubeVideo("local:" + file.absolutePath, file.name, "Archivo local", "", localPath = file.absolutePath))
            }) { Text("Abrir archivo de la PC") }
            TubeNotice(state)
            if (state.pending.isNotEmpty()) Text("Descargas en curso: ${state.pending.size}")
            if (tab == "Historial" && videos.isNotEmpty()) TextButton(onClick = {
                state.editLibrary { library.clearHistory() }
            }) { Text("Borrar historial") }
            when {
                loading || (tab == "Suscripciones" && activeSubscriptionFeed == null) -> CircularProgressIndicator()
                error != null -> { Text(error.orEmpty()); TextButton(onClick = { reload++ }) { Text("Reintentar") } }
                else -> BoxWithConstraints(Modifier.fillMaxSize()) {
                    val isShortsTab = tab == "Shorts"
                    val columns = if (isShortsTab) {
                        shortsGridColumns(maxWidth)
                    } else {
                        ((maxWidth + 20.dp) / 244.dp).toInt().coerceIn(1, 4)
                    }
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(columns), state = grid,
                        contentPadding = PaddingValues(top = 4.dp, bottom = 24.dp),
                        horizontalArrangement = Arrangement.spacedBy(if (isShortsTab) 16.dp else 20.dp),
                        verticalArrangement = Arrangement.spacedBy(if (isShortsTab) 22.dp else 24.dp)
                    ) {
                        if (subscriptions.isNotEmpty() && (tab == "Suscripciones" || tab == "Inicio" && category == "Todo")) {
                            item(span = { GridItemSpan(maxLineSpan) }) {
                                TubeChannelShelf(subscriptions, onChannel)
                            }
                        }
                        if (videos.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                            Text(when (tab) {
                                "Suscripciones" -> if (subscriptions.isEmpty()) "Seguí un canal desde el menú de un video para ver sus novedades."
                                    else "No hay videos disponibles de tus suscripciones."
                                "Descargas" -> "Los videos que descargues aparecerán acá."
                                "Historial" -> "Los videos que reproduzcas aparecerán acá."
                                "Me gusta" -> "Marcá videos con Me gusta para guardarlos acá."
                                "Ver más tarde" -> "Guardá videos desde el marcador de cada tarjeta."
                                else -> "No se encontraron videos."
                            }, color = colors.onSurfaceVariant)
                        }
                        items(videos.take(visibleCount), key = { if (isShortsTab) "short:${it.id}" else it.id }) { item ->
                            val offline = remember(item.id, state.revision) { library.downloads().any { it.id == item.id && it.isDownloaded } }
                            val savedForLater = item.id in savedIds
                            val listen = {
                                onAudio(item, resumePosition(item.id), tab == "Inicio" && category == "Podcasts")
                            }
                            val download = { state.download(item) }
                            val canDownload = !offline && item.id !in state.pending
                            val laterLabel = if (savedForLater) "Quitar de Ver más tarde" else "Ver más tarde"
                            val availableActions = buildList {
                                add(ContextMenuItem("Reproducir") { play(item) })
                                add(ContextMenuItem(laterLabel) { watchLater(item) })
                                add(ContextMenuItem("Escuchar solo audio", listen))
                                add(ContextMenuItem("Agregar a la cola") { enqueue(item) })
                                add(ContextMenuItem(if (library.isLiked(item.id)) "Quitar Me gusta" else "Me gusta") { like(item) })
                                if (canDownload) add(ContextMenuItem("Descargar video", download))
                                add(ContextMenuItem("Ir al canal") { openChannel(item) })
                                add(ContextMenuItem("Copiar enlace") { copy(item) })
                                add(ContextMenuItem(if (library.isSubscribed(item.channelUrl, item.channel)) "Dejar de seguir" else "Seguir canal") {
                                    state.editLibrary { library.toggleSubscription(item) }
                                })
                                add(ContextMenuItem("Descargar audio") { onDownloadAudio(item) })
                                if (offline || tab == "Descargas") add(ContextMenuItem("Borrar descarga de video") { state.delete(item) })
                            }
                            if (isShortsTab) {
                                TubeShortCard(item, availableActions, onPlay = { play(item) }, onChannel = { openChannel(item) }) {
                                    TubeQuickAction(if (savedForLater) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder, laterLabel, compact = true) {
                                        watchLater(item)
                                    }
                                    TubeQuickAction(Icons.Filled.Headphones, "Reproducir solo audio", compact = true, action = listen)
                                    if (canDownload) TubeQuickAction(Icons.Filled.Download, "Descargar video", compact = true, action = download)
                                }
                            } else {
                                TubeCard(item, availableActions, onPlay = { play(item) }, onChannel = { openChannel(item) }) {
                                    TubeQuickAction(if (savedForLater) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder, laterLabel) {
                                        watchLater(item)
                                    }
                                    TubeQuickAction(Icons.Filled.Headphones, "Reproducir solo audio", action = listen)
                                    if (canDownload) TubeQuickAction(Icons.Filled.Download, "Descargar video", action = download)
                                }
                            }
                        }
                        if (visibleCount < videos.size) item(span = { GridItemSpan(maxLineSpan) }) {
                            Box(Modifier.fillMaxWidth().padding(8.dp), contentAlignment = Alignment.Center) {
                                OutlinedButton({ visibleCount += TUBE_PAGE_SIZE }) { Text("Cargar más") }
                            }
                        }
                    }
                }
            }
        }
    }
}

private val tubeDestinations = listOf(
    "Inicio" to Icons.Filled.Home,
    "Shorts" to Icons.Filled.Bolt,
    "Suscripciones" to Icons.Filled.Subscriptions,
    "Biblioteca" to Icons.Filled.VideoLibrary
)
private val tubeLibraryTabs = listOf("Ver más tarde", "Me gusta", "Historial", "Descargas")

@Composable
private fun TubeHeading(title: String, modifier: Modifier = Modifier) {
    Text(title, modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall,
        fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

@Composable
private fun TubeChips(labels: List<String>, selected: String, onSelect: (String) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        labels.forEach { label ->
            FilterChip(
                selected = label == selected, onClick = { onSelect(label) }, label = { Text(label) },
                shape = CircleShape, border = null,
                colors = FilterChipDefaults.filterChipColors(
                    containerColor = colors.surfaceContainer,
                    selectedContainerColor = colors.primaryContainer,
                    selectedLabelColor = colors.primary
                )
            )
        }
    }
}

@Composable
private fun TubeChannelShelf(subscriptions: List<TubeSubscription>, onChannel: (TubeSubscription) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Tus canales", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            items(subscriptions) { subscription ->
                Column(
                    Modifier.width(96.dp).clip(RoundedCornerShape(12.dp))
                        .clickable { onChannel(subscription) }.padding(vertical = 6.dp, horizontal = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AccountAvatar(subscription.avatar, subscription.channel.firstOrNull()?.uppercase(), Modifier.size(56.dp))
                    Text(subscription.channel, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}

@Composable
private fun TubeSidebar(
    tab: String,
    expanded: Boolean,
    subscriptions: List<TubeSubscription>,
    recentUploads: List<TubeVideo>,
    channel: TubeVideo?,
    interaction: MutableInteractionSource,
    onToggle: () -> Unit,
    onSelect: (String) -> Unit,
    onChannel: (TubeSubscription) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    LazyColumn(
        Modifier.width(if (expanded) 160.dp else 44.dp).fillMaxHeight()
            .hoverable(interaction)
            .background(lerp(colors.surfaceContainerLow, colors.surface, .55f), RoundedCornerShape(12.dp)),
        contentPadding = PaddingValues(horizontal = if (expanded) 6.dp else 2.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        item {
            IconButton(onToggle, Modifier.size(40.dp)) {
                Icon(Icons.Filled.Menu, if (expanded) "Contraer navegación de Tube" else "Expandir navegación de Tube",
                    Modifier.size(20.dp), tint = colors.onSurfaceVariant)
            }
        }
        items(tubeDestinations) { (label, icon) ->
            val selected = tab == label || (label == "Biblioteca" && tab in tubeLibraryTabs)
            val contentColor = if (selected) colors.primary else colors.onSurfaceVariant
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                    .background(if (selected) colors.surfaceContainer else Color.Transparent)
                    .selectable(selected, role = Role.Tab, onClick = { onSelect(label) })
                    .heightIn(min = 42.dp).padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(icon, if (expanded) null else label, Modifier.size(20.dp), tint = contentColor)
                if (expanded) Text(label, style = MaterialTheme.typography.labelLarge, color = contentColor)
            }
        }
        if (expanded && subscriptions.isNotEmpty()) {
            item {
                Text("Tus canales", Modifier.padding(start = 10.dp, top = 18.dp, bottom = 6.dp)
                    .semantics { heading() }, color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
            }
            items(subscriptions) { subscription ->
                val recent = recentUploads.any(subscription::matches)
                val selected = tab == "Canal" && channel?.let(subscription::matches) == true
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                        .selectable(selected, onClick = { onChannel(subscription) })
                        .heightIn(min = 38.dp).padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    AccountAvatar(subscription.avatar, subscription.channel.firstOrNull()?.uppercase(), Modifier.size(24.dp))
                    Text(subscription.channel, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                        color = if (selected) colors.primary else colors.onSurfaceVariant,
                        style = MaterialTheme.typography.labelMedium)
                    if (recent) Icon(Icons.Filled.FiberManualRecord, "Publicó en las últimas 24 horas",
                        Modifier.size(8.dp), tint = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
}

@Composable
private fun TubeNotice(state: DesktopTubeState) {
    state.notice?.let { message ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(message, style = MaterialTheme.typography.bodySmall)
            IconButton({ state.notice = null }) { Icon(Icons.Filled.Close, "Cerrar aviso") }
        }
    }
}

internal fun shortsGridColumns(maxWidth: Dp): Int =
    ((maxWidth + 16.dp) / 184.dp).toInt().coerceIn(5, 6)

@Composable
private fun TubeShortCard(
    video: TubeVideo,
    actions: List<ContextMenuItem>,
    onPlay: () -> Unit,
    onChannel: () -> Unit,
    quickActions: @Composable RowScope.() -> Unit
) {
    var menu by remember { mutableStateOf(false) }
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    var focused by remember { mutableStateOf(false) }
    val showActions = hovered || focused || menu
    val shape = RoundedCornerShape(14.dp)
    val colors = MaterialTheme.colorScheme
    ContextMenuArea(items = { actions }) {
        Column(Modifier.hoverable(interaction).onFocusChanged { focused = it.hasFocus }.focusGroup()) {
            Box(
                Modifier.fillMaxWidth().aspectRatio(9f / 16f).clip(shape)
                    .background(colors.surfaceVariant).clickable(onClick = onPlay)
            ) {
                RemoteImage(video.thumbnail, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                Box(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth().fillMaxHeight(0.36f)
                        .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.56f))))
                )
                if (showActions) Row(
                    Modifier.align(Alignment.TopEnd).padding(6.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    content = quickActions
                )
                if (video.isShortForm) {
                    ShortsBadge(Modifier.align(Alignment.BottomStart).padding(8.dp))
                }
                val durationBadge = video.durationText.ifBlank { formatDurationSeconds(video.durationSeconds) }
                if (durationBadge.isNotBlank()) {
                    Text(
                        durationBadge,
                        Modifier.align(Alignment.BottomEnd).padding(8.dp)
                            .clip(RoundedCornerShape(6.dp)).background(Color.Black.copy(alpha = .72f))
                            .padding(horizontal = 5.dp, vertical = 2.dp),
                        color = Color.White,
                        style = MaterialTheme.typography.labelSmall
                    )
                }
            }
            Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        video.title,
                        Modifier.clickable(onClick = onPlay),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Row(
                        Modifier.padding(top = 2.dp).clickable(onClick = onChannel),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        if (video.channelAvatar.isNotBlank()) {
                            AccountAvatar(
                                video.channelAvatar,
                                video.channel.firstOrNull()?.uppercase(),
                                Modifier.size(16.dp).clip(CircleShape)
                            )
                        }
                        Text(
                            video.channel,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            color = colors.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    val viewsText = video.views.ifBlank { video.published }
                    if (viewsText.isNotBlank()) {
                        Text(
                            viewsText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            color = colors.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
                Box(Modifier.size(28.dp)) {
                    if (showActions) {
                        IconButton({ menu = true }, Modifier.fillMaxSize()) {
                            Icon(Icons.Filled.MoreVert, "Más acciones", Modifier.size(16.dp))
                        }
                        DropdownMenu(menu, { menu = false }) {
                            actions.forEach { action ->
                                DropdownMenuItem({ Text(action.label) }, { menu = false; action.onClick() })
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ShortsBadge(modifier: Modifier = Modifier) {
    Row(
        modifier
            .clip(RoundedCornerShape(6.dp))
            .background(Color.Black.copy(alpha = 0.72f))
            .padding(horizontal = 6.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Icon(Icons.Filled.Bolt, null, Modifier.size(12.dp), tint = MaterialTheme.colorScheme.primary)
        Text("Shorts", color = Color.White, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun TubeCard(
    video: TubeVideo,
    actions: List<ContextMenuItem>,
    onPlay: () -> Unit,
    onChannel: () -> Unit,
    quickActions: @Composable RowScope.() -> Unit
) {
    var menu by remember { mutableStateOf(false) }
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    var focused by remember { mutableStateOf(false) }
    val showActions = hovered || focused || menu
    val shape = RoundedCornerShape(12.dp)
    ContextMenuArea(items = { actions }) {
        Column(Modifier.hoverable(interaction).onFocusChanged { focused = it.hasFocus }.focusGroup()) {
            Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(shape)
                .background(MaterialTheme.colorScheme.surfaceVariant).clickable(onClick = onPlay)) {
                RemoteImage(video.thumbnail, Modifier.fillMaxSize())
                if (showActions) Row(
                    Modifier.align(Alignment.TopEnd).padding(8.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp), content = quickActions
                )
                if (video.isShortForm) {
                    ShortsBadge(Modifier.align(Alignment.BottomStart).padding(6.dp))
                }
                val badge = video.durationText.ifBlank { formatDurationSeconds(video.durationSeconds) }
                if (badge.isNotBlank()) Text(badge, Modifier.align(Alignment.BottomEnd).padding(6.dp)
                    .clip(RoundedCornerShape(4.dp)).background(Color.Black.copy(alpha = .72f)).padding(horizontal = 5.dp, vertical = 2.dp),
                    color = Color.White, style = MaterialTheme.typography.labelSmall)
            }
            Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.Top) {
                if (video.channelAvatar.isNotBlank()) {
                    AccountAvatar(video.channelAvatar, video.channel.firstOrNull()?.uppercase(),
                        Modifier.padding(end = 8.dp).size(26.dp).clip(CircleShape).clickable(onClick = onChannel))
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(video.title, Modifier.clickable(onClick = onPlay), maxLines = 2, overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text(video.channel, Modifier.clickable(onClick = onChannel), maxLines = 1, overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    val details = listOf(video.views, video.published).filter(String::isNotBlank).joinToString(" • ")
                    if (details.isNotBlank()) Text(details, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                }
                Box(Modifier.size(32.dp)) {
                    if (showActions) {
                        IconButton({ menu = true }, Modifier.fillMaxSize()) {
                            Icon(Icons.Filled.MoreVert, "Más acciones", Modifier.size(18.dp))
                        }
                        DropdownMenu(menu, { menu = false }) {
                            actions.forEach { action ->
                                DropdownMenuItem({ Text(action.label) }, { menu = false; action.onClick() })
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TubeQuickAction(icon: ImageVector, label: String, compact: Boolean = false, action: () -> Unit) {
    val size = if (compact) 30.dp else 36.dp
    val iconSize = if (compact) 16.dp else 18.dp
    IconButton(
        action,
        Modifier.size(size).clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.84f))
            .border(1.dp, Color.White.copy(alpha = 0.20f), CircleShape)
    ) {
        Icon(icon, label, Modifier.size(iconSize), tint = Color.White)
    }
}

@Composable
private fun WatchAction(icon: ImageVector, label: String, enabled: Boolean = true, selected: Boolean = false, action: () -> Unit) {
    TextButton(action, enabled = enabled) {
        Icon(icon, null, Modifier.size(17.dp), tint = if (selected) MaterialTheme.colorScheme.tertiary else LocalContentColor.current)
        Spacer(Modifier.width(4.dp))
        Text(label)
    }
}

@Composable
private fun TubeUpNext(
    queue: List<TubeVideo>, upcoming: TubeVideo?, related: List<TubeVideo>, loading: Boolean, failed: Boolean,
    onSelect: (TubeVideo) -> Unit, onRemove: (TubeVideo) -> Unit, onQueue: (TubeVideo) -> Unit,
    modifier: Modifier = Modifier
) {
    val queuedIds = queue.map { it.id }.toSet()
    LazyColumn(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { Text("A continuación", style = MaterialTheme.typography.titleMedium) }
        if (queue.isEmpty()) {
            if (upcoming == null) item { Text("La cola está vacía.", style = MaterialTheme.typography.bodySmall) }
            else item {
                TubeSideItem(upcoming, { onSelect(upcoming) }, Icons.AutoMirrored.Filled.PlaylistAdd, "Agregar a la cola") {
                    onQueue(upcoming)
                }
            }
        }
        items(queue, key = { "queue:${it.id}" }) { video ->
            TubeSideItem(video, { onSelect(video) }, Icons.Filled.Close, "Quitar de la cola") { onRemove(video) }
        }
        item {
            HorizontalDivider(Modifier.padding(vertical = 6.dp))
            Text("Relacionados", style = MaterialTheme.typography.titleMedium)
        }
        when {
            loading -> item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            failed -> item { Text("No se pudieron cargar los videos relacionados.", style = MaterialTheme.typography.bodySmall) }
            related.isEmpty() -> item { Text("No hay videos relacionados.", style = MaterialTheme.typography.bodySmall) }
            else -> items(related, key = { "related:${it.id}" }) { video ->
                TubeSideItem(video, { onSelect(video) }, Icons.AutoMirrored.Filled.PlaylistAdd, "Agregar a la cola",
                    enabled = video.id !in queuedIds) { onQueue(video) }
            }
        }
    }
}

@Composable
private fun TubeSideItem(
    video: TubeVideo, onSelect: () -> Unit, icon: ImageVector, label: String,
    enabled: Boolean = true, action: () -> Unit
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).clip(MaterialTheme.shapes.small).clickable(onClick = onSelect),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            RemoteImage(video.thumbnail, Modifier.width(78.dp).height(45.dp).clip(MaterialTheme.shapes.small))
            Column(Modifier.weight(1f)) {
                Text(video.title, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelLarge)
                Text(video.channel, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
            }
        }
        IconButton(action, modifier = Modifier.size(36.dp), enabled = enabled) { Icon(icon, label) }
    }
}
