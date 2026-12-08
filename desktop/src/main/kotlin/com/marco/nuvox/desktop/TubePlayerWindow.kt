package com.marco.nuvox.desktop

import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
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
import java.awt.EventQueue
import java.awt.event.HierarchyEvent
import java.awt.event.HierarchyListener
import com.sun.jna.Native

private data class PreparedTubeMedia(
    val candidates: List<VideoPlaybackCandidate>,
    val subtitles: List<SubtitlePlaybackTrack>
)

internal enum class TubeLoadPhase { LOADING, READY, ENDED, FAILED }

internal class TubePlayback {
    var position by mutableLongStateOf(0L)
    var paused by mutableStateOf(false)
    var quality by mutableIntStateOf(DesktopPreferences.maxVideoHeight)
    var appliedHeight by mutableIntStateOf(0)
    var speed by mutableFloatStateOf(1f)
    var volume by mutableFloatStateOf(80f)
    var mute by mutableStateOf(false)
    var recorded = false
    var duration by mutableLongStateOf(0L)
    var phase by mutableStateOf(TubeLoadPhase.LOADING)
    var buffering by mutableStateOf(false)
    var hasStarted by mutableStateOf(false)
    val loading: Boolean
        get() = phase == TubeLoadPhase.LOADING ||
            (phase == TubeLoadPhase.READY && !paused && buffering && !hasStarted)
    val playing: Boolean get() = phase == TubeLoadPhase.READY && !paused && !loading
    var toggle: (() -> Unit)? = null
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

internal fun createTubeVideoCanvas(): AwtCanvas = object : AwtCanvas() {
    init {
        background = Color.BLACK
    }

    override fun isOpaque(): Boolean = true

    override fun update(g: java.awt.Graphics) {
        paint(g)
    }

    override fun paint(g: java.awt.Graphics) {
        g.color = Color.BLACK
        g.fillRect(0, 0, width, height)
    }
}

internal fun applyDarkSwingHost(panel: JPanel) {
    panel.background = Color.BLACK
    panel.isOpaque = true
    panel.parent?.let { parent ->
        parent.background = Color.BLACK
        (parent as? javax.swing.JComponent)?.isOpaque = true
    }
}

internal fun createTubeVideoHostPanel(canvas: AwtCanvas): JPanel = object : JPanel(BorderLayout()) {
    init {
        background = Color.BLACK
        isOpaque = true
        add(canvas, BorderLayout.CENTER)
    }

    override fun addNotify() {
        super.addNotify()
        applyDarkSwingHost(this)
    }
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
        var dialogFull by remember { mutableStateOf(false) }
        DisposableEffect(window) {
            window.background = Color.BLACK
            window.contentPane.background = Color.BLACK
            onDispose {}
        }
        LaunchedEffect(dialogFull, window) {
            if (dialogFull) {
                val device = window.graphicsConfiguration.device
                val previousWindow = device.fullScreenWindow
                device.fullScreenWindow = window
                try { awaitCancellation() }
                finally { if (device.fullScreenWindow === window) device.fullScreenWindow = previousWindow }
            }
        }
        Surface(
            Modifier.fillMaxSize(),
            color = if (dialogFull) androidx.compose.ui.graphics.Color.Black else MaterialTheme.colorScheme.surface
        ) {
            TubePlaybackView(
                video,
                playback,
                previous,
                next,
                autoNext,
                onStarted,
                window,
                modifier = Modifier.fillMaxSize().padding(if (dialogFull) 0.dp else 12.dp),
                onSeparate = onClose,
                separateLabel = "Volver a la pestaña",
                isFullScreen = dialogFull,
                onFullScreen = { dialogFull = it },
                isShort = isShort,
                actions = actions
            )
        }
    }
}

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
    isFullScreen: Boolean = false,
    onFullScreen: (Boolean) -> Unit = {},
    isShort: Boolean = video.isShortForm,
    theaterMode: Boolean = false,
    onToggleTheater: (() -> Unit)? = null,
    onAutoNextChange: ((Boolean) -> Unit)? = null,
    showMetadata: Boolean = true,
    stageHeight: Dp? = null,
    actions: @Composable RowScope.() -> Unit = {}
) {
    val canvas = remember { createTubeVideoCanvas() }
    val panel = remember { createTubeVideoHostPanel(canvas) }
    val mpvDispatcher = remember { Dispatchers.IO.limitedParallelism(1) }
    val scope = rememberCoroutineScope()
    val currentStart by rememberUpdatedState(onStarted)
    val currentNext by rememberUpdatedState(next)
    val currentAutoNext by rememberUpdatedState(autoNext)
    val currentToggleTheater by rememberUpdatedState(onToggleTheater)
    val currentFullScreen by rememberUpdatedState(isFullScreen)
    val fullScreenChanged by rememberUpdatedState(onFullScreen)
    var player by remember { mutableStateOf<MpvPlayer?>(null) }
    val ready by remember(playback) { derivedStateOf { playback.phase == TubeLoadPhase.READY } }
    val ended by remember(playback) { derivedStateOf { playback.phase == TubeLoadPhase.ENDED } }
    val failed by remember(playback) { derivedStateOf { playback.phase == TubeLoadPhase.FAILED } }
    var retry by remember { mutableIntStateOf(0) }
    var attachedWindowId by remember { mutableStateOf<Long?>(null) }
    var windowId by remember { mutableStateOf<Long?>(null) }
    val duration = playback.duration
    var message by remember { mutableStateOf("Cargando video…") }
    var selector by remember { mutableStateOf<String?>(null) }
    var tooltip by remember { mutableStateOf("") }
    val showTooltip: (String) -> Unit = { tooltip = it }
    var subtitles by remember { mutableStateOf(emptyList<SubtitlePlaybackTrack>()) }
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
        fullScreenChanged(!currentFullScreen)
    }

    val keyboardAction by rememberUpdatedState<(KeyEvent) -> Boolean>({ event ->
        when (event.keyCode) {
            KeyEvent.VK_SPACE -> { togglePlay(); true }
            KeyEvent.VK_LEFT -> { seek(playback.position - 5_000); true }
            KeyEvent.VK_RIGHT -> { seek(playback.position + 5_000); true }
            KeyEvent.VK_UP -> if (isShort) { previous?.invoke(); true } else false
            KeyEvent.VK_DOWN -> if (isShort) { next?.invoke(); true } else false
            KeyEvent.VK_M -> { toggleMute(); true }
            KeyEvent.VK_T -> if (!isShort && !currentFullScreen && currentToggleTheater != null) {
                currentToggleTheater?.invoke()
                true
            } else false
            KeyEvent.VK_F -> { toggleFull(); true }
            KeyEvent.VK_ESCAPE -> if (currentFullScreen) { fullScreenChanged(false); true } else false
            else -> false
        }
    })
    DisposableEffect(owner) {
        val keyboard = KeyboardFocusManager.getCurrentKeyboardFocusManager()
        val dispatcher = KeyEventDispatcher { event ->
            event.id == KeyEvent.KEY_PRESSED &&
                (keyboard.activeWindow == owner || keyboard.focusedWindow == owner) &&
                !event.isControlDown && !event.isAltDown && !event.isMetaDown && !event.isShiftDown && keyboardAction(event)
        }
        keyboard.addKeyEventDispatcher(dispatcher)
        onDispose { keyboard.removeKeyEventDispatcher(dispatcher) }
    }

    val currentToggle by rememberUpdatedState(::togglePlay)
    DisposableEffect(playback) {
        val toggle = { currentToggle() }
        playback.toggle = toggle
        onDispose { if (playback.toggle === toggle) playback.toggle = null }
    }
    DisposableEffect(canvas) {
        // Read the peer after AWT finishes the current attach or fullscreen transition.
        var disposed = false
        fun readPeer() {
            EventQueue.invokeLater {
                if (!disposed && canvas.isDisplayable) {
                    val id = runCatching { Native.getComponentID(canvas) }.getOrNull()
                    if (id != null && id != 0L) windowId = id
                }
            }
        }
        val listener = HierarchyListener { event ->
            if ((event.changeFlags and HierarchyEvent.DISPLAYABILITY_CHANGED.toLong()) != 0L) readPeer()
        }
        canvas.addHierarchyListener(listener)
        readPeer()
        onDispose {
            disposed = true
            canvas.removeHierarchyListener(listener)
        }
    }
    DisposableEffect(panel) {
        onDispose {
            player?.let { engine -> CoroutineScope(mpvDispatcher).launch { engine.close() } }
        }
    }
    val quality = playback.quality
    var preparedMedia by remember(playback, quality, retry) { mutableStateOf<PreparedTubeMedia?>(null) }
    LaunchedEffect(playback, retry, quality, windowId) {
        val targetWindowId = windowId
        if (targetWindowId == null) {
            playback.phase = TubeLoadPhase.LOADING
            message = "Cargando video…"
            delay(10_000)
            playback.phase = TubeLoadPhase.FAILED
            message = "No se pudo abrir la superficie de video."
            return@LaunchedEffect
        }
        try {
            val previousEngine = player
            if (previousEngine != null && attachedWindowId != targetWindowId) {
                val wasReady = ready
                val position = withContext(mpvDispatcher) {
                    previousEngine.positionMs().takeIf { wasReady && it > 0 }
                }
                if (position != null) playback.position = position
                player = null
                withContext(NonCancellable + mpvDispatcher) { previousEngine.close() }
                if (ended) return@LaunchedEffect
            }
            message = "Cargando video…"
            playback.phase = TubeLoadPhase.LOADING
            playback.buffering = false
            playback.hasStarted = false
            selector = null
            playback.appliedHeight = 0
            val engine = player ?: run {
                var created: MpvPlayer? = null
                try {
                    withContext(mpvDispatcher) {
                        MpvPlayer(
                            windowId = targetWindowId,
                            pollDispatcher = mpvDispatcher,
                            hardwareDecoding = DesktopPreferences.hardwareDecoding
                        ).also { created = it }
                    }.also {
                        player = it
                        attachedWindowId = targetWindowId
                    }
                } catch (e: CancellationException) {
                    withContext(NonCancellable + mpvDispatcher) { created?.close() }
                    throw e
                }
            }
            withContext(mpvDispatcher) { engine.stop() }
            val media = preparedMedia ?: withContext(Dispatchers.IO) {
                val local = video.localPath?.takeUnless { video.downloadedAudioOnly == true }
                    ?.let(::File)?.takeIf { it.isFile }
                val maxHeight = quality.takeIf { it != 0 } ?: 1080
                val sources = if (local == null) YTMusicApi.getVideoSources(video.id, maxHeight) else null
                val candidates = if (local != null) listOf(VideoPlaybackCandidate(local.absolutePath, 0))
                    else preferredVideoCandidates(sources?.candidates.orEmpty(), maxHeight)
                PreparedTubeMedia(candidates, sources?.subtitles.orEmpty())
            }.also { preparedMedia = it }
            subtitles = media.subtitles
            val candidates = media.candidates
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
                            playback.phase = TubeLoadPhase.ENDED
                            message = "Reproducción finalizada"
                            if (currentAutoNext) currentNext?.invoke()
                            return@LaunchedEffect
                        }
                        val status = poll.status ?: break
                        status.height?.let {
                            playback.appliedHeight = it
                            measuredHeight = true
                        }
                        playback.buffering = status.buffering && !status.paused
                        if (!status.paused && !status.buffering) playback.hasStarted = true
                        playback.phase = TubeLoadPhase.READY
                        message = ""
                        val time = status.positionMs
                        playback.position = time
                        playback.duration = status.durationMs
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
                    playback.phase = TubeLoadPhase.LOADING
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
            playback.phase = TubeLoadPhase.FAILED
            message = e.message ?: "Error de reproducción."
            com.marco.nuvox.util.PlatformLog.w("TubeDesktop", "Falló la reproducción", e)
        }
    }

    TubeVideoLayout(modifier, isFullScreen, stageHeight.takeUnless { isShort }, stage = { stageContainerModifier ->
        if (isShort) {
            val hasNav = previous != null || next != null
            BoxWithConstraints(
                stageContainerModifier
                    .clip(RoundedCornerShape(if (isFullScreen) 0.dp else 14.dp))
                    .background(androidx.compose.ui.graphics.Color.Black),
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
                            modifier = Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color.Black),
                            background = androidx.compose.ui.graphics.Color.Black,
                            update = { host ->
                                applyDarkSwingHost(host)
                                canvas.background = Color.BLACK
                            }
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
            val stageShape = RoundedCornerShape(if (isFullScreen) 0.dp else 14.dp)
            Box(
                stageContainerModifier
                    .clip(stageShape)
                    .background(androidx.compose.ui.graphics.Color.Black)
                    .then(
                        if (isFullScreen) Modifier
                        else Modifier.border(
                            1.dp,
                            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
                            stageShape
                        )
                    )
            ) {
                SwingPanel(
                    factory = { panel },
                    modifier = Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color.Black),
                    background = androidx.compose.ui.graphics.Color.Black,
                    update = { host ->
                        applyDarkSwingHost(host)
                        canvas.background = Color.BLACK
                    }
                )
            }
        }
    }) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (message.isNotBlank()) Text(message, style = MaterialTheme.typography.bodyMedium)
            val markerColor = if (DesktopSponsorBlock.enabled) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.outline
            val canSeek = ready && duration > 0
            var scrubbing by remember(video.id) { mutableStateOf<Float?>(null) }
            val progress = if (canSeek) scrubbing ?: (playback.position.toFloat() / duration).coerceIn(0f, 1f) else 0f
            val displayedPositionMs = if (canSeek) scrubbing?.let { (it * duration).toLong() } ?: playback.position else playback.position
            SlimSlider(
                value = progress,
                onValueChange = { scrubbing = it },
                onValueChangeFinished = {
                    if (canSeek) scrubbing?.let { seek((it * duration).toLong()) }
                    scrubbing = null
                },
                enabled = canSeek,
                trackHeight = 4.dp,
                thumbRadius = 6.dp,
                inactiveColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.20f),
                showThumbAlways = false,
                trackOverlay = { startX, endX, centerY, trackStroke ->
                    val usable = (endX - startX).coerceAtLeast(0f)
                    if (duration > 0 && usable > 0f && activeSegments.isNotEmpty()) {
                        activeSegments.forEach { segment ->
                            val s = startX + (segment.startMs.toFloat() / duration).coerceIn(0f, 1f) * usable
                            val e = startX + (segment.endMs.toFloat() / duration).coerceIn(0f, 1f) * usable
                            if (e > s) {
                                drawRect(
                                    color = markerColor,
                                    topLeft = Offset(s, centerY - trackStroke / 2f),
                                    size = Size((e - s).coerceAtLeast(1.dp.toPx()), trackStroke)
                                )
                            }
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Posición de reproducción" }
            )
            val leftControls: @Composable () -> Unit = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    if (previous != null) TubeIcon(Icons.Filled.SkipPrevious, "Anterior", showTooltip, onClick = previous)
                    val playing = ready && !playback.paused
                    TubeIcon(
                        if (failed) Icons.Filled.Refresh else if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        if (failed) "Reintentar" else if (playing) "Pausar (Espacio)" else "Reproducir (Espacio)",
                        showTooltip, ready || failed || ended, ::togglePlay
                    )
                    if (next != null) TubeIcon(Icons.Filled.SkipNext, "Siguiente", showTooltip, onClick = next)
                    TubeIcon(
                        if (playback.mute) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                        if (playback.mute) "Activar sonido (M)" else "Silenciar (M)", showTooltip, onClick = ::toggleMute
                    )
                    SlimSlider(
                        value = playback.volume,
                        onValueChange = { volume ->
                            playback.volume = volume
                            controlPlayer { setVolume(volume) }
                        },
                        valueRange = 0f..100f,
                        trackHeight = 3.dp,
                        thumbRadius = 5.dp,
                        scrollStep = 5f,
                        inactiveColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.20f),
                        modifier = Modifier.width(88.dp).semantics { contentDescription = "Volumen" }
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("${tubeTime(displayedPositionMs)} / ${tubeTime(duration)}", style = MaterialTheme.typography.labelMedium)
                }
            }
            val rightControls: @Composable () -> Unit = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    if (!video.isDownloaded || video.downloadedAudioOnly == true) {
                        val applied = playback.appliedHeight.takeIf { it > 0 }?.let { "${it}p" }
                        val requested = playback.quality.takeIf { it > 0 }?.let { "${it}p" } ?: "Auto"
                        TextButton({ selector = if (selector == "quality") null else "quality" }) {
                            Icon(Icons.Filled.HighQuality, "Calidad", Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(applied ?: requested)
                        }
                    }
                    TubeIcon(
                        Icons.Filled.Speed, "Velocidad · ${playback.speed}×", showTooltip,
                        onClick = { selector = if (selector == "speed") null else "speed" }
                    )
                    if (subtitles.isNotEmpty()) TubeIcon(
                        Icons.Filled.ClosedCaption, "Subtítulos", showTooltip, ready,
                        onClick = { selector = if (selector == "subtitles") null else "subtitles" }
                    )
                    if (onAutoNextChange != null) {
                        TubeIcon(
                            Icons.Filled.Autorenew,
                            if (autoNext) "Desactivar reproducción automática" else "Activar reproducción automática",
                            showTooltip,
                            selected = autoNext,
                            onClick = { onAutoNextChange(!autoNext) }
                        )
                    }
                    if (!video.id.startsWith("local:")) {
                        TubeIcon(
                            Icons.Filled.Shield,
                            if (DesktopSponsorBlock.enabled) "Desactivar SponsorBlock" else "Activar SponsorBlock",
                            showTooltip, selected = DesktopSponsorBlock.enabled,
                            onClick = {
                                try {
                                    DesktopSponsorBlock.updateEnabled(!DesktopSponsorBlock.enabled)
                                } catch (_: java.io.IOException) {
                                    message = "No se pudo guardar el ajuste de SponsorBlock."
                                }
                            }
                        )
                    }
                    if (!isFullScreen && !isShort && onToggleTheater != null) {
                        TubeIcon(
                            Icons.Filled.Crop169,
                            if (theaterMode) "Salir de Modo Teatro (T)" else "Modo Teatro (T)",
                            showTooltip,
                            selected = theaterMode,
                            onClick = onToggleTheater
                        )
                    }
                    TubeIcon(
                        if (isFullScreen) Icons.Filled.FullscreenExit else Icons.Filled.Fullscreen,
                        if (isFullScreen) "Salir de pantalla completa (F)" else "Pantalla completa (F)", showTooltip, onClick = ::toggleFull
                    )
                    if (!isFullScreen) TubeIcon(Icons.Filled.PictureInPictureAlt, separateLabel, showTooltip, onClick = onSeparate)
                }
            }
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                if (maxWidth >= 680.dp) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        leftControls()
                        Spacer(Modifier.weight(1f))
                        rightControls()
                    }
                } else {
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
                        leftControls()
                        Spacer(Modifier.width(8.dp))
                        rightControls()
                    }
                }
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
            if (!isFullScreen && showMetadata) {
                Text(video.title, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(video.metaLine, Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                    actions()
                }
            }
            if (tooltip.isNotBlank()) {
                Text(tooltip, Modifier.height(18.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                Spacer(Modifier.height(18.dp))
            }
        }
    }
}

@Composable
internal fun TubeVideoLayout(
    modifier: Modifier,
    fullScreen: Boolean,
    stageHeight: Dp? = null,
    stage: @Composable (Modifier) -> Unit,
    controls: @Composable () -> Unit
) {
    Column(
        modifier.then(if (fullScreen) Modifier.background(androidx.compose.ui.graphics.Color.Black) else Modifier),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        val stageSize = if (stageHeight != null && !fullScreen) Modifier.height(stageHeight) else Modifier.weight(1f)
        stage(stageSize.fillMaxWidth())
        Box(if (fullScreen) Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)
            else Modifier.fillMaxWidth()) {
            controls()
        }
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
