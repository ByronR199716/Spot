package com.marco.nuvox.desktop

import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Comment
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.awt.SwingPanel
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogWindow
import androidx.compose.ui.window.rememberDialogState
import com.marco.nuvox.data.SponsorSegment
import com.marco.nuvox.data.SubtitlePlaybackTrack
import com.marco.nuvox.data.VideoPlaybackCandidate
import com.marco.nuvox.data.YTMusicApi
import com.marco.nuvoxtube.*
import kotlinx.coroutines.*
import java.awt.BorderLayout
import java.awt.Canvas as AwtCanvas
import java.awt.Color
import java.awt.KeyEventDispatcher
import java.awt.KeyboardFocusManager
import java.io.File
import java.awt.Window
import java.awt.event.KeyEvent
import javax.swing.JPanel

internal class TubePlayback {
    var position by mutableLongStateOf(0L)
    var paused by mutableStateOf(false)
    var quality by mutableIntStateOf(DesktopPreferences.maxVideoHeight)
    var appliedHeight by mutableIntStateOf(0)
    var speed by mutableFloatStateOf(1f)
    var volume by mutableFloatStateOf(80f)
    var mute by mutableStateOf(false)
    var recorded = false
}

internal data class ShortStageBounds(val stageWidth: Dp, val stageHeight: Dp, val showSideNav: Boolean)

internal fun calculateShortStageBounds(
    maxWidth: Dp,
    maxHeight: Dp,
    hasNavigation: Boolean
): ShortStageBounds {
    val navReserve = if (hasNavigation && maxWidth >= 260.dp) 128.dp else 0.dp
    val availableWidth = (maxWidth - navReserve).coerceAtLeast(120.dp)
    val stageHeight = minOf(maxHeight, availableWidth * 16f / 9f).coerceAtLeast(120.dp)
    val stageWidth = (stageHeight * 9f / 16f).coerceAtMost(availableWidth)
    return ShortStageBounds(stageWidth, stageHeight, navReserve > 0.dp)
}

@Composable
internal fun TubePlayerWindow(
    video: TubeVideo, previous: (() -> Unit)?, next: (() -> Unit)?, autoNext: Boolean,
    onClose: () -> Unit, onStarted: () -> Unit,
    playback: TubePlayback = remember(video.id) { TubePlayback() },
    isShort: Boolean = video.isShortForm,
    actions: @Composable RowScope.() -> Unit = {}
) {
    DialogWindow(onCloseRequest = onClose, title = video.title, alwaysOnTop = true,
        state = rememberDialogState(width = 860.dp, height = 640.dp)) {
        Surface(Modifier.fillMaxSize()) {
            TubePlaybackView(video, playback, previous, next, autoNext, onStarted, window,
                modifier = Modifier.fillMaxSize().padding(12.dp),
                onSeparate = onClose, separateLabel = "Volver a la pestaña", isShort = isShort, actions = actions)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TubePlaybackView(
    video: TubeVideo,
    playback: TubePlayback,
    previous: (() -> Unit)?,
    next: (() -> Unit)?,
    autoNext: Boolean,
    onStarted: () -> Unit,
    owner: Window,
    modifier: Modifier = Modifier,
    segments: List<SponsorSegment>? = null,
    onSeparate: () -> Unit,
    separateLabel: String = "Mini / Ventana aparte",
    onFullScreen: (Boolean) -> Unit = {},
    isShort: Boolean = video.isShortForm,
    actions: @Composable RowScope.() -> Unit = {}
) {
    val canvas = remember { AwtCanvas().apply { background = Color.BLACK } }
    val panel = remember { JPanel(BorderLayout()).apply { add(canvas, BorderLayout.CENTER) } }
    val mpvDispatcher = remember { Dispatchers.IO.limitedParallelism(1) }
    val scope = rememberCoroutineScope()
    val currentStart by rememberUpdatedState(onStarted)
    val currentNext by rememberUpdatedState(next)
    val currentAutoNext by rememberUpdatedState(autoNext)
    val fullScreenChanged by rememberUpdatedState(onFullScreen)
    var player by remember { mutableStateOf<MpvPlayer?>(null) }
    var ready by remember { mutableStateOf(false) }
    var ended by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var retry by remember { mutableIntStateOf(0) }
    var duration by remember { mutableLongStateOf(0L) }
    var message by remember { mutableStateOf("Cargando video…") }
    var selector by remember { mutableStateOf<String?>(null) }
    var tooltip by remember { mutableStateOf("") }
    val showTooltip: (String) -> Unit = { tooltip = it }
    var subtitles by remember { mutableStateOf(emptyList<SubtitlePlaybackTrack>()) }
    var showComments by remember { mutableStateOf(false) }
    var full by remember { mutableStateOf(false) }
    var loadedSegments by remember(video.id) { mutableStateOf(emptyList<SponsorSegment>()) }
    LaunchedEffect(video.id, segments == null) {
        if (segments == null) loadedSegments = DesktopSponsorBlock.segments(video.id)
    }
    val activeSegments by rememberUpdatedState(DesktopSponsorBlock.selectedSegments(segments ?: loadedSegments))

    fun controlPlayer(action: MpvPlayer.() -> Unit) {
        val engine = player ?: return
        scope.launch(mpvDispatcher) { engine.action() }
    }

    fun seek(position: Long) {
        if (!ready) return
        val engine = player ?: return
        val target = position.coerceIn(0L, duration.coerceAtLeast(0L))
        scope.launch {
            if (withContext(mpvDispatcher) { engine.seek(target) }) playback.position = target
        }
    }

    fun togglePlay() {
        if (failed || ended) {
            if (ended) playback.position = 0L
            playback.paused = false
            retry++
        } else if (ready) {
            val paused = !playback.paused
            playback.paused = paused
            controlPlayer { setPaused(paused) }
        }
    }

    fun toggleMute() {
        val muted = !playback.mute
        playback.mute = muted
        controlPlayer { setMute(muted) }
    }

    fun toggleFull() {
        full = !full
        fullScreenChanged(full)
    }

    val keyboardAction by rememberUpdatedState<(KeyEvent) -> Boolean>({ event ->
        when (event.keyCode) {
            KeyEvent.VK_SPACE -> { togglePlay(); true }
            KeyEvent.VK_LEFT -> { seek(playback.position - 5_000); true }
            KeyEvent.VK_RIGHT -> { seek(playback.position + 5_000); true }
            KeyEvent.VK_UP -> if (isShort) { previous?.invoke(); true } else false
            KeyEvent.VK_DOWN -> if (isShort) { next?.invoke(); true } else false
            KeyEvent.VK_M -> { toggleMute(); true }
            KeyEvent.VK_F -> { toggleFull(); true }
            KeyEvent.VK_ESCAPE -> if (full) { toggleFull(); true } else false
            else -> false
        }
    })
    DisposableEffect(owner) {
        val keyboard = KeyboardFocusManager.getCurrentKeyboardFocusManager()
        val dispatcher = KeyEventDispatcher { event ->
            event.id == KeyEvent.KEY_PRESSED && keyboard.activeWindow == owner &&
                !event.isControlDown && !event.isAltDown && !event.isMetaDown && !event.isShiftDown && keyboardAction(event)
        }
        keyboard.addKeyEventDispatcher(dispatcher)
        onDispose { keyboard.removeKeyEventDispatcher(dispatcher) }
    }
    LaunchedEffect(full, owner) {
        if (full) {
            val device = owner.graphicsConfiguration.device
            val previousWindow = device.fullScreenWindow
            device.fullScreenWindow = owner
            try { awaitCancellation() }
            finally { if (device.fullScreenWindow === owner) device.fullScreenWindow = previousWindow }
        }
    }

    DisposableEffect(panel) {
        onDispose {
            player?.let { engine -> CoroutineScope(mpvDispatcher).launch { engine.close() } }
            if (full) fullScreenChanged(false)
        }
    }
    LaunchedEffect(retry, playback.quality) {
        try {
            message = "Cargando video…"
            ready = false
            failed = false
            ended = false
            selector = null
            playback.appliedHeight = 0
            if (withTimeoutOrNull(10_000) {
                    while (!canvas.isDisplayable) delay(25)
                    true
                } != true) error("No se pudo abrir la superficie de video.")
            val engine = player ?: run {
                var created: MpvPlayer? = null
                try {
                    withContext(mpvDispatcher) {
                        MpvPlayer(
                            canvas,
                            pollDispatcher = mpvDispatcher,
                            hardwareDecoding = DesktopPreferences.hardwareDecoding
                        ).also { created = it }
                    }.also { player = it }
                } catch (e: CancellationException) {
                    withContext(NonCancellable + mpvDispatcher) { created?.close() }
                    throw e
                }
            }
            withContext(mpvDispatcher) { engine.stop() }
            val local = video.localPath?.takeUnless { video.downloadedAudioOnly == true }?.let(::File)?.takeIf { it.isFile }
            val maxHeight = playback.quality.takeIf { it != 0 } ?: 1080
            val sources = if (local == null) YTMusicApi.getVideoSources(video.id, maxHeight) else null
            subtitles = sources?.subtitles.orEmpty()
            val candidates = if (local != null) listOf(VideoPlaybackCandidate(local.absolutePath, 0))
                else preferredVideoCandidates(sources?.candidates.orEmpty(), maxHeight)
            if (candidates.isEmpty()) error("Este episodio o video no tiene una pista de video reproducible.")
            val volume = playback.volume
            val speed = playback.speed
            val muted = playback.mute
            withContext(mpvDispatcher) {
                engine.setVolume(volume)
                engine.setSpeed(speed)
                engine.setMute(muted)
            }
            for ((index, candidate) in candidates.withIndex()) {
                try {
                    val startMs = playback.position
                    val paused = playback.paused
                    withContext(mpvDispatcher) {
                        engine.load(candidate.url, candidate.audioUrl, startMs = startMs, paused = paused)
                    }
                    val loaded = withTimeoutOrNull(12_000) {
                        while (isActive) {
                            when (engine.pollPlayback().event) {
                                MpvPlayer.Event.READY -> return@withTimeoutOrNull true
                                MpvPlayer.Event.FINISHED -> return@withTimeoutOrNull false
                                null -> delay(MPV_POLL_INTERVAL_MS)
                            }
                        }
                        false
                    }
                    check(loaded == true) { "La pista de video no pudo iniciarse." }
                    ready = true
                    message = ""
                    playback.appliedHeight = candidate.height.coerceAtLeast(0)
                    var measuredHeight = false
                    while (isActive) {
                        val poll = engine.pollPlayback(
                            ready = true,
                            segments = activeSegments,
                            sponsorBlockEnabled = DesktopSponsorBlock.enabled,
                            measureHeight = !measuredHeight
                        )
                        if (poll.event == MpvPlayer.Event.FINISHED) {
                            ready = false
                            ended = true
                            message = "Reproducción finalizada"
                            if (currentAutoNext) currentNext?.invoke()
                            return@LaunchedEffect
                        }
                        val status = poll.status ?: break
                        status.height?.let {
                            playback.appliedHeight = it
                            measuredHeight = true
                        }
                        val time = status.positionMs
                        playback.position = time
                        duration = status.durationMs
                        if (!status.paused && !status.buffering && time > 0 && !playback.recorded) {
                            playback.recorded = true
                            currentStart()
                        }
                        delay(MPV_POLL_INTERVAL_MS)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    if (index == candidates.lastIndex) throw e
                    ready = false
                    message = "Probando otra pista de video…"
                    playback.appliedHeight = 0
                    com.marco.nuvox.util.PlatformLog.w("TubeDesktop", "Falló la pista de ${candidate.height}p", e)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val engine = player
            withContext(mpvDispatcher) { engine?.stop() }
            ready = false
            failed = true
            message = e.message ?: "Error de reproducción."
            com.marco.nuvox.util.PlatformLog.w("TubeDesktop", "Falló la reproducción", e)
        }
    }

    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.weight(1f).fillMaxWidth()) {
            if (isShort) {
                val hasNav = previous != null || next != null
                BoxWithConstraints(
                    Modifier.weight(1f).fillMaxHeight()
                        .clip(RoundedCornerShape(12.dp))
                        .background(androidx.compose.ui.graphics.Color(0xFF0A0B0E)),
                    contentAlignment = Alignment.Center
                ) {
                    val bounds = calculateShortStageBounds(maxWidth, maxHeight, hasNav)
                    Row(
                        Modifier.fillMaxSize(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (bounds.showSideNav) Spacer(Modifier.width(64.dp))
                        Box(
                            Modifier.size(bounds.stageWidth, bounds.stageHeight)
                                .background(androidx.compose.ui.graphics.Color.Black)
                        ) {
                            SwingPanel(
                                factory = { panel },
                                modifier = Modifier.fillMaxSize(),
                                background = androidx.compose.ui.graphics.Color.Black
                            )
                        }
                        if (bounds.showSideNav) {
                            Spacer(Modifier.width(16.dp))
                            Column(
                                Modifier.width(48.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                ShortNavButton(
                                    icon = Icons.Filled.KeyboardArrowUp,
                                    label = "Short anterior (↑)",
                                    enabled = previous != null,
                                    tooltip = showTooltip,
                                    onClick = { previous?.invoke() }
                                )
                                ShortNavButton(
                                    icon = Icons.Filled.KeyboardArrowDown,
                                    label = "Siguiente Short (↓)",
                                    enabled = next != null,
                                    tooltip = showTooltip,
                                    onClick = { next?.invoke() }
                                )
                            }
                        }
                    }
                }
            } else {
                SwingPanel(factory = { panel }, modifier = Modifier.weight(1f).fillMaxHeight(), background = androidx.compose.ui.graphics.Color.Black)
            }
            if (showComments && !full) {
                CommentsPanel(video.id, Modifier.width(240.dp).fillMaxHeight().padding(start = 12.dp))
            }
        }
        if (message.isNotBlank()) Text(message, style = MaterialTheme.typography.bodyMedium)
        val markerColor = if (DesktopSponsorBlock.enabled) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.outline
        val progress = if (duration > 0) (playback.position.toFloat() / duration).coerceIn(0f, 1f) else 0f
        Slider(progress, { seek((it * duration).toLong()) }, enabled = ready && duration > 0,
            track = { state ->
                Box(contentAlignment = Alignment.Center) {
                    SliderDefaults.Track(sliderState = state, enabled = ready && duration > 0)
                    if (duration > 0 && activeSegments.isNotEmpty()) {
                        Canvas(Modifier.fillMaxWidth().height(4.dp)) {
                            activeSegments.forEach { segment ->
                                val start = (segment.startMs.toFloat() / duration).coerceIn(0f, 1f) * size.width
                                val end = (segment.endMs.toFloat() / duration).coerceIn(0f, 1f) * size.width
                                if (end > start) drawRect(markerColor, Offset(start, 0f), Size((end - start).coerceAtLeast(1.dp.toPx()), size.height))
                            }
                        }
                    }
                }
            })
        Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
            if (previous != null) TubeIcon(Icons.Filled.SkipPrevious, "Anterior", showTooltip, onClick = previous)
            val playing = ready && !playback.paused
            TubeIcon(
                if (failed) Icons.Filled.Refresh else if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                if (failed) "Reintentar" else if (playing) "Pausar (Espacio)" else "Reproducir (Espacio)",
                showTooltip, ready || failed || ended, ::togglePlay
            )
            if (next != null) TubeIcon(Icons.Filled.SkipNext, "Siguiente", showTooltip, onClick = next)
            TubeIcon(if (playback.mute) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                if (playback.mute) "Activar sonido (M)" else "Silenciar (M)", showTooltip, onClick = ::toggleMute)
            Slider(playback.volume, { volume ->
                playback.volume = volume
                controlPlayer { setVolume(volume) }
            },
                Modifier.width(90.dp), valueRange = 0f..100f)
            Text("${tubeTime(playback.position)} / ${tubeTime(duration)}", style = MaterialTheme.typography.labelMedium)
            if (!video.isDownloaded || video.downloadedAudioOnly == true) {
                val applied = playback.appliedHeight.takeIf { it > 0 }?.let { "${it}p" }
                val requested = playback.quality.takeIf { it > 0 }?.let { "${it}p" } ?: "Auto"
                TextButton({ selector = if (selector == "quality") null else "quality" }) {
                    Icon(Icons.Filled.HighQuality, "Calidad")
                    Spacer(Modifier.width(4.dp))
                    Text(applied ?: requested)
                }
            }
            TubeIcon(Icons.Filled.Speed, "Velocidad · ${playback.speed}×", showTooltip,
                onClick = { selector = if (selector == "speed") null else "speed" })
            if (subtitles.isNotEmpty()) TubeIcon(Icons.Filled.ClosedCaption, "Subtítulos", showTooltip, ready,
                onClick = { selector = if (selector == "subtitles") null else "subtitles" })
            if (!video.id.startsWith("local:")) {
                TubeIcon(Icons.Filled.SkipNext,
                    if (DesktopSponsorBlock.enabled) "Desactivar SponsorBlock" else "Activar SponsorBlock",
                    showTooltip, selected = DesktopSponsorBlock.enabled, onClick = {
                        try {
                            DesktopSponsorBlock.updateEnabled(!DesktopSponsorBlock.enabled)
                        } catch (_: java.io.IOException) {
                            message = "No se pudo guardar el ajuste de SponsorBlock."
                        }
                    })
                if (!full) TubeIcon(Icons.AutoMirrored.Filled.Comment, "Comentarios", showTooltip,
                    selected = showComments, onClick = { showComments = !showComments })
            }
            TubeIcon(if (full) Icons.Filled.FullscreenExit else Icons.Filled.Fullscreen,
                if (full) "Salir de pantalla completa (F)" else "Pantalla completa (F)", showTooltip, onClick = ::toggleFull)
            if (!full) TubeIcon(Icons.Filled.PictureInPictureAlt, separateLabel, showTooltip, onClick = onSeparate)
        }
        when (selector) {
            "quality" -> Column {
                if (playback.appliedHeight > 0) {
                    Text("Resolución actual · ${playback.appliedHeight}p", style = MaterialTheme.typography.labelSmall)
                }
                TubeChoices(DesktopPreferences.videoHeights, playback.quality,
                    { if (it == 0) "Auto" else "${it}p" }) {
                    playback.quality = it
                    selector = null
                }
            }
            "speed" -> TubeChoices(listOf(.5f, .75f, 1f, 1.25f, 1.5f, 1.75f, 2f), playback.speed, { "${it}×" }) {
                playback.speed = it
                controlPlayer { setSpeed(it) }
                selector = null
            }
            "subtitles" -> Row(Modifier.horizontalScroll(rememberScrollState())) {
                TextButton({ controlPlayer { disableSubtitles() }; selector = null }) { Text("Desactivar") }
                subtitles.forEach { track ->
                    TextButton({ controlPlayer { addSubtitles(track.url) }; selector = null }) { Text(track.label) }
                }
            }
        }
        if (!full) {
            Text(video.title, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(video.metaLine, Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                actions()
            }
        }
        Text(tooltip, Modifier.height(18.dp), style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun ShortNavButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    enabled: Boolean,
    tooltip: (String) -> Unit,
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val currentTooltip by rememberUpdatedState(tooltip)
    DisposableEffect(hovered, label) {
        if (hovered) currentTooltip(label)
        onDispose { if (hovered) currentTooltip("") }
    }
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier
            .size(44.dp)
            .clip(CircleShape)
            .hoverable(interaction)
            .background(
                MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = if (enabled) 0.92f else 0.45f)
            )
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
    ) {
        Icon(
            icon,
            contentDescription = label,
            tint = LocalContentColor.current.copy(alpha = if (enabled) 1f else 0.34f)
        )
    }
}

@Composable
private fun TubeIcon(
    icon: androidx.compose.ui.graphics.vector.ImageVector, label: String,
    tooltip: (String) -> Unit, enabled: Boolean = true, onClick: () -> Unit, selected: Boolean = false
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val currentTooltip by rememberUpdatedState(tooltip)
    DisposableEffect(hovered, label) {
        if (hovered) currentTooltip(label)
        onDispose { if (hovered) currentTooltip("") }
    }
    IconButton(onClick, Modifier.hoverable(interaction), enabled = enabled) {
        Icon(icon, label, tint = if (selected) MaterialTheme.colorScheme.primary else LocalContentColor.current)
    }
}

@Composable
private fun <T> TubeChoices(options: List<T>, selected: T, label: (T) -> String, select: (T) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        options.forEach { value -> FilterChip(value == selected, { select(value) }, label = { Text(label(value)) }) }
    }
}

private fun tubeTime(ms: Long): String {
    val seconds = ms / 1_000
    val hours = seconds / 3_600
    val minutes = (seconds / 60) % 60
    val rest = (seconds % 60).toString().padStart(2, '0')
    return if (hours > 0) "$hours:${minutes.toString().padStart(2, '0')}:$rest" else "$minutes:$rest"
}
@Composable
private fun CommentsPanel(id: String, modifier: Modifier) {
    var comments by remember(id) { mutableStateOf(emptyList<TubeComment>()) }
    var page by remember(id) { mutableIntStateOf(0) }
    var more by remember(id) { mutableStateOf(false) }
    var loading by remember(id) { mutableStateOf(false) }
    var message by remember(id) { mutableStateOf("") }
    var retry by remember { mutableIntStateOf(0) }
    LaunchedEffect(id, page, retry) {
        loading = true
        message = ""
        try {
            val data = withContext(Dispatchers.IO) {
                if (page == 0) YouTubeCommentsApi.fetchComments(id) else YouTubeCommentsApi.fetchMoreComments(id)
            }
            comments = (comments + data?.comments.orEmpty()).distinctBy { it.id }
            more = data?.hasMore == true
            if (comments.isEmpty()) message = if (data?.disabled == true) "Comentarios desactivados" else "Sin comentarios"
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { message = "No se pudieron cargar los comentarios." }
        finally { loading = false }
    }
    LazyColumn(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { Text("Comentarios", style = MaterialTheme.typography.titleMedium) }
        items(comments) { Column { Text(it.author, style = MaterialTheme.typography.labelLarge); Text(it.text) } }
        if (message.isNotBlank()) item { Text(message) }
        if (loading) item { CircularProgressIndicator() }
        else if (message.startsWith("No se pudieron")) item { TextButton({ retry++ }) { Text("Reintentar") } }
        else if (more) item { TextButton({ page++ }) { Text("Ver más") } }
    }
}
