package com.marco.nuvox.desktop

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.awt.SwingPanel
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogWindow
import androidx.compose.ui.window.rememberDialogState
import com.marco.nuvox.data.YTMusicApi
import com.marco.nuvoxtube.*
import kotlinx.coroutines.*
import uk.co.caprica.vlcj.media.MediaSlaveType
import uk.co.caprica.vlcj.player.base.State
import uk.co.caprica.vlcj.player.component.EmbeddedMediaPlayerComponent
import java.io.File

@Composable
internal fun TubePlayerWindow(video: TubeVideo, previous: (() -> Unit)?, next: (() -> Unit)?, autoNext: Boolean,
                              onClose: () -> Unit, onStarted: () -> Unit) {
    val dialogState = rememberDialogState(width = 940.dp, height = 680.dp)
    var mini by remember { mutableStateOf(false) }
    DialogWindow(onCloseRequest = onClose, title = video.title,
        state = dialogState, alwaysOnTop = mini) {
        val surface = remember {
            try { EmbeddedMediaPlayerComponent("--quiet") }
            catch (e: Exception) { com.marco.nuvox.util.PlatformLog.w("TubeDesktop", "No se pudo iniciar VLC", e); null }
            catch (e: LinkageError) { com.marco.nuvox.util.PlatformLog.w("TubeDesktop", "No se pudo cargar la biblioteca de VLC", e); null }
        }
        if (surface == null) {
            Surface(Modifier.fillMaxSize()) { Box(contentAlignment = Alignment.Center) { Text("Instalá VLC de 64 bits y volvé a abrir Nuvox para reproducir videos.") } }
            return@DialogWindow
        }
        val player = surface.mediaPlayer()
        val started by rememberUpdatedState(onStarted)
        val advance by rememberUpdatedState(next)
        var message by remember { mutableStateOf("Cargando video…") }
        var position by remember { mutableFloatStateOf(0f) }
        var duration by remember { mutableLongStateOf(0) }
        var running by remember { mutableStateOf(false) }
        var retry by remember { mutableIntStateOf(0) }
        var failed by remember { mutableStateOf(false) }
        var showComments by remember { mutableStateOf(false) }
        var full by remember { mutableStateOf(false) }
        var quality by remember { mutableIntStateOf(0) }
        var qualityMenu by remember { mutableStateOf(false) }
        var resumeAt by remember { mutableLongStateOf(0) }
        var recorded by remember { mutableStateOf(false) }
        var volume by remember { mutableFloatStateOf(80f) }
        var subtitles by remember { mutableStateOf(emptyList<com.marco.nuvox.data.SubtitlePlaybackTrack>()) }
        var subtitleMenu by remember { mutableStateOf(false) }
        DisposableEffect(surface) { onDispose { surface.release() } }
        LaunchedEffect(retry, quality) {
            try {
                message = "Cargando video…"
                failed = false
                val local = video.localPath?.let(::File)?.takeIf { it.isFile }
                val sources = if (local == null) YTMusicApi.getVideoSources(video.id, if (quality == 0) 1080 else quality) else null
                subtitles = sources?.subtitles.orEmpty()
                val separate = sources?.videoOnlyUrl != null && sources.audioUrl != null &&
                    (quality != 0 || sources.progressiveUrl == null)
                val url = local?.absolutePath ?: (if (separate) sources?.videoOnlyUrl else sources?.progressiveUrl)
                    ?: error("No se encontró una pista de video.")
                val options = mutableListOf(":http-referrer=https://www.youtube.com/", ":network-caching=1500")
                if (local == null && separate) {
                    options.add(":input-slave=" + (sources?.audioUrl ?: error("Falta la pista de audio.")))
                }
                // VLC necesita el peer nativo del Canvas, que SwingPanel crea después de componer el diálogo.
                if (withTimeoutOrNull(10_000) {
                        while (!surface.videoSurfaceComponent().isDisplayable) delay(25)
                        true
                    } != true) error("No se pudo abrir la superficie de video.")
                if (!player.media().play(url, *options.toTypedArray())) error("VLC no pudo abrir el video.")
                player.audio().setVolume(volume.toInt())
                while (isActive) {
                    val status = player.status()
                    running = status.isPlaying
                    if (running && resumeAt > 0 && status.isSeekable) {
                        player.controls().setTime(resumeAt)
                        resumeAt = 0
                    }
                    if (running && !recorded) { recorded = true; started() }
                    if (running) message = ""
                    if (status.state() == State.ERROR) error("VLC no pudo reproducir el video.")
                    if (status.state() == State.ENDED) {
                        running = false
                        message = "Reproducción finalizada"
                        if (autoNext) advance?.invoke()
                        break
                    }
                    position = status.position().coerceIn(0f, 1f)
                    duration = status.length()
                    delay(400)
                }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                com.marco.nuvox.util.PlatformLog.w("TubeDesktop", "Falló la reproducción", e)
                message = e.message ?: "Error de reproducción"
                failed = true
            }
        }
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().padding(12.dp)) {
                Row(Modifier.weight(1f)) {
                    SwingPanel(factory = { surface }, modifier = Modifier.fillMaxHeight().weight(1f))
                    if (showComments && !mini) CommentsPanel(video.id, Modifier.fillMaxHeight().width(270.dp).padding(start = 12.dp))
                }
                if (message.isNotBlank()) Text(message)
                Slider(value = position, onValueChange = { player.controls().setPosition(it); position = it }, enabled = duration > 0)
                Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
                    if (!mini && previous != null) TextButton(previous) { Text("Anterior") }
                    TextButton(onClick = {
                        if (failed || player.status().state() == State.ENDED) retry++ else player.controls().pause()
                    }) { Text(if (failed) "Reintentar" else if (running) "Pausar" else "Reproducir") }
                    if (!mini && next != null) TextButton(next) { Text("Siguiente") }
                    TextButton(onClick = {
                        mini = !mini
                        dialogState.size = if (mini) androidx.compose.ui.unit.DpSize(460.dp, 310.dp) else androidx.compose.ui.unit.DpSize(940.dp, 680.dp)
                    }, enabled = !full) { Text(if (mini) "Ampliar" else "Mini") }
                    if (!mini) {
                    Text("Volumen")
                    Slider(volume, { volume = it; player.audio().setVolume(it.toInt()) }, Modifier.width(100.dp), valueRange = 0f..100f)
                    if (!video.id.startsWith("local:")) TextButton(onClick = { showComments = !showComments }) { Text("Comentarios") }
                    if (!video.isDownloaded) Box {
                        TextButton(onClick = { qualityMenu = true }) { Text(if (quality == 0) "Auto" else "${quality}p") }
                        DropdownMenu(qualityMenu, { qualityMenu = false }) {
                            listOf(0, 360, 720, 1080).forEach { height ->
                                DropdownMenuItem({ Text(if (height == 0) "Automática" else "Hasta ${height}p") }, {
                                    qualityMenu = false
                                    if (height != quality) {
                                        resumeAt = player.status().time().coerceAtLeast(0)
                                        player.controls().stop()
                                        quality = height
                                    }
                                })
                            }
                        }
                    }
                    if (subtitles.isNotEmpty()) Box {
                        TextButton(onClick = { subtitleMenu = true }) { Text("Subtítulos") }
                        DropdownMenu(subtitleMenu, { subtitleMenu = false }) {
                            DropdownMenuItem({ Text("Desactivar") }, { player.subpictures().setTrack(-1); subtitleMenu = false })
                            subtitles.forEach { track -> DropdownMenuItem({ Text(track.label) }, {
                                player.media().addSlave(MediaSlaveType.SUBTITLE, track.url, true); subtitleMenu = false
                            }) }
                        }
                    }
                    TextButton(onClick = {
                        full = !full
                        window.graphicsConfiguration.device.fullScreenWindow = if (full) window else null
                    }) { Text(if (full) "Salir de pantalla completa" else "Pantalla completa") }
                    }
                }
            }
        }
    }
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
