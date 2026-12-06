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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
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
                notice = "No se pudo borrar el archivo. Cierra el video y vuelve a intentar."
            }
        }
        if (changed) revision++
    }

    fun editLibrary(action: () -> Unit): Boolean = try {
        action()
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
    onDownloadAudio: (TubeVideo) -> Unit
) {
    val library = state.library
    var tab by remember { mutableStateOf("Inicio") }
    var text by remember { mutableStateOf("") }
    var query by remember { mutableStateOf("") }
    var channel by remember { mutableStateOf<TubeVideo?>(null) }
    var category by remember { mutableStateOf("Todo") }
    var reload by remember { mutableIntStateOf(0) }
    var localVersion by remember { mutableIntStateOf(0) }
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
    val tabs = listOf("Inicio", "Shorts", "Suscripciones", "Me gusta", "Historial", "Descargas")
    val libraryRevision = when (tab) {
        "Suscripciones", "Me gusta", "Historial" -> localVersion
        "Descargas" -> state.revision
        else -> 0
    }
    val watching = playing != null
    SideEffect { onWatching(watching) }
    val watchingChanged by rememberUpdatedState(onWatching)
    DisposableEffect(Unit) { onDispose { watchingChanged(false) } }

    fun search() {
        query = text.trim()
        if (tab != "Shorts") tab = if (query.isBlank()) "Inicio" else "Resultados"
        reload++
    }
    fun openChannel(video: TubeVideo) {
        playing = null
        separate = false
        podcastRequest = null
        channel = video
        tab = "Canal"
        reload++
    }
    fun play(video: TubeVideo, positionMs: Long = resumePosition(video.id), request: TubeVideoRequest? = null) {
        onVideo()
        podcastRequest = request
        podcastPlayback = request != null || (tab == "Inicio" && category == "Podcasts")
        playback = TubePlayback().apply { position = positionMs.coerceAtLeast(0) }
        state.queue.removeAll { it.id == video.id }
        playing = library.downloads().firstOrNull { it.id == video.id && it.isDownloaded }
            ?: video.takeIf { it.isDownloaded } ?: video.copy(localPath = null)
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

    fun like(video: TubeVideo) {
        if (state.editLibrary { library.toggleLike(video) }) localVersion++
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
    LaunchedEffect(tab, query, category, channel?.channelUrl, reload, libraryRevision) {
        loading = true
        error = null
        try {
            videos = tubeFeed(tab, query, category, channel, library)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            videos = emptyList()
            error = "No se pudo cargar el contenido. Revisa la conexión o vuelve a intentar."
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
            val index = videos.indexOfFirst { it.id == video.id }
            val previous = videos.getOrNull(index - 1)?.let { { play(it) } }
            val upcoming = state.queue.firstOrNull() ?: videos.getOrNull(index + 1)?.takeIf { index >= 0 }
                ?: related.firstOrNull()
            val next = upcoming?.let { { play(it) } }
            val autoNext = tab == "Shorts" || state.queue.isNotEmpty()
            val onStarted: () -> Unit = {
                if (!video.id.startsWith("local:") && state.editLibrary { library.recordHistory(video) }) localVersion++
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
                TubePlayerWindow(video, previous, next, autoNext, { separate = false }, onStarted, playback, audioAction)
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
                            val liked = remember(video.id, localVersion) { library.isLiked(video.id) }
                            TubePlaybackView(video, playback, previous, next, autoNext, onStarted, owner,
                                modifier = Modifier.weight(1f).fillMaxHeight(),
                                segments = segments,
                                onSeparate = { separate = true },
                                onFullScreen = { full = it }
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

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("SpotTube", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            OutlinedTextField(value = text, onValueChange = { text = it }, singleLine = true,
                modifier = Modifier.weight(1f), placeholder = { Text(if (tab == "Shorts") "Buscar Shorts" else "Buscar videos o canales") },
                keyboardActions = KeyboardActions(onDone = { search() }),
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Done))
            Button(onClick = { search() }) { Text("Buscar") }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            tabs.forEach { label ->
                FilterChip(selected = tab == label, onClick = { tab = label; query = ""; text = "" }, label = { Text(label) })
            }
        }
        if (tab == "Inicio") Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf("Todo", "Música", "Novedades", "En directo", "Videojuegos", "Infantil", "Programación", "Podcasts").forEach {
                FilterChip(category == it, { category = it }, label = { Text(it) })
            }
        }
        if (tab == "Descargas") OutlinedButton(onClick = {
            val picker = java.awt.FileDialog(owner as? java.awt.Frame, "Abrir audio o video de la PC", java.awt.FileDialog.LOAD)
            val file = try { picker.isVisible = true; picker.files.firstOrNull() } finally { picker.dispose() }
            if (file != null && file.isFile) play(TubeVideo("local:" + file.absolutePath, file.name, "Archivo local", "", localPath = file.absolutePath))
        }) { Text("Abrir archivo de la PC") }
        TubeNotice(state)
        if (state.pending.isNotEmpty()) Text("Descargas en curso: ${state.pending.size}")
        if (tab == "Canal") Text(channel?.channel.orEmpty(), style = MaterialTheme.typography.titleLarge)
        if (tab == "Historial" && videos.isNotEmpty()) TextButton(onClick = {
            if (state.editLibrary { library.clearHistory() }) localVersion++
        }) { Text("Borrar historial") }
        when {
            loading -> CircularProgressIndicator()
            error != null -> { Text(error.orEmpty()); TextButton(onClick = { reload++ }) { Text("Reintentar") } }
            videos.isEmpty() -> Text(when (tab) {
                "Suscripciones" -> "Sigue un canal desde el menú de un video para ver sus novedades."
                "Descargas" -> "Los videos que descargues aparecerán aquí."
                "Historial" -> "Los videos que reproduzcas aparecerán aquí."
                "Me gusta" -> "Marca videos con Me gusta para guardarlos aquí."
                else -> "No se encontraron videos."
            })
            else -> LazyVerticalGrid(
                columns = GridCells.Adaptive(225.dp), state = grid,
                horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                items(videos.take(visibleCount), key = { it.id }) { item ->
                    val offline = remember(item.id, state.revision) { library.downloads().any { it.id == item.id && it.isDownloaded } }
                    val availableActions = buildList {
                        add(ContextMenuItem("Reproducir") { play(item) })
                        add(ContextMenuItem("Escuchar solo audio") {
                            onAudio(item, resumePosition(item.id), tab == "Inicio" && category == "Podcasts")
                        })
                        add(ContextMenuItem("Agregar a la cola") { enqueue(item) })
                        add(ContextMenuItem(if (library.isLiked(item.id)) "Quitar Me gusta" else "Me gusta") { like(item) })
                        if (!offline && item.id !in state.pending) add(ContextMenuItem("Descargar video") { state.download(item) })
                        add(ContextMenuItem("Ir al canal") { openChannel(item) })
                        add(ContextMenuItem("Copiar enlace") { copy(item) })
                        add(ContextMenuItem(if (library.isSubscribed(item.channelUrl, item.channel)) "Dejar de seguir" else "Seguir canal") {
                            if (state.editLibrary { library.toggleSubscription(item) }) localVersion++
                        })
                        add(ContextMenuItem("Descargar audio") { onDownloadAudio(item) })
                        if (offline || tab == "Descargas") add(ContextMenuItem("Borrar descarga de video") { state.delete(item) })
                    }
                    TubeCard(item, availableActions, onPlay = { play(item) }, onChannel = { openChannel(item) })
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

@Composable
private fun TubeNotice(state: DesktopTubeState) {
    state.notice?.let { message ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(message, style = MaterialTheme.typography.bodySmall)
            IconButton({ state.notice = null }) { Icon(Icons.Filled.Close, "Cerrar aviso") }
        }
    }
}

@Composable
private fun TubeCard(video: TubeVideo, actions: List<ContextMenuItem>, onPlay: () -> Unit, onChannel: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val color by androidx.compose.animation.animateColorAsState(
        if (hovered) MaterialTheme.colorScheme.surfaceVariant else Color.Transparent, label = "Fondo de video"
    )
    ContextMenuArea(items = { actions }) {
        Column(Modifier.clip(MaterialTheme.shapes.medium).background(color).hoverable(interaction).padding(6.dp)) {
            Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(MaterialTheme.shapes.medium)
                .background(MaterialTheme.colorScheme.surfaceVariant).clickable(onClick = onPlay)) {
                RemoteImage(video.thumbnail, Modifier.fillMaxSize())
                val badge = video.durationText.ifBlank { formatDurationSeconds(video.durationSeconds) }
                if (badge.isNotBlank()) Text(badge, Modifier.align(Alignment.BottomEnd).padding(6.dp)
                    .clip(RoundedCornerShape(4.dp)).background(Color.Black.copy(alpha = .78f)).padding(horizontal = 6.dp, vertical = 2.dp),
                    color = Color.White, style = MaterialTheme.typography.labelMedium)
            }
            Row(verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f).padding(top = 8.dp)) {
                    Text(video.title, Modifier.clickable(onClick = onPlay), maxLines = 2, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
                    Text(video.channel, Modifier.clickable(onClick = onChannel), maxLines = 1, overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    val details = listOf(video.views, video.published).filter(String::isNotBlank).joinToString(" • ")
                    if (details.isNotBlank()) Text(details, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                }
                Box {
                    IconButton({ menu = true }) { Icon(Icons.Filled.MoreVert, "Más acciones") }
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
