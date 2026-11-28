package com.marco.nuvox.desktop

import androidx.compose.foundation.*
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
import java.io.File
import java.io.IOException

internal class DesktopTubeState(dir: File, private val scope: CoroutineScope) {
    private val store = KeyValueStores.get(dir, "tube_library")
    val library = TubeLibrary(store::getString) { key, value ->
        store.edit { if (value == null) remove(key) else putString(key, value) }
    }
    private val downloadDir = File(dir.parentFile, "Tube")
    var revision by mutableIntStateOf(0)
        private set
    var notice by mutableStateOf<String?>(null)
    val pending = mutableStateListOf<String>()

    fun download(video: TubeVideo) {
        if (video.id in pending || library.downloads().any { it.id == video.id && it.isDownloaded }) return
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
        action()
        true
    } catch (e: IOException) {
        notice = "No se pudo guardar el cambio en la biblioteca de Tube."
        false
    }
}

@Composable
internal fun TubeDesktop(state: DesktopTubeState, onVideo: () -> Unit, onAudio: (TubeVideo) -> Unit,
                        onDownloadAudio: (TubeVideo) -> Unit) {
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
    var error by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }
    val tabs = listOf("Inicio", "Shorts", "Suscripciones", "Me gusta", "Historial", "Descargas")
    val local = tab in listOf("Suscripciones", "Me gusta", "Historial", "Descargas")
    fun search() {
        query = text.trim()
        if (tab != "Shorts") tab = if (query.isBlank()) "Inicio" else "Resultados"
        reload++
    }
    LaunchedEffect(tab, query, category, channel?.channelUrl, reload, if (local) localVersion else 0,
        if (tab == "Descargas") state.revision else 0) {
        videos = emptyList()
        loading = true
        error = null
        try {
            videos = withContext(Dispatchers.IO) {
                when (tab) {
                    "Resultados" -> runInterruptible { YouTubeSearchApi.searchVideos(query) }
                    "Shorts" -> runInterruptible { YouTubeSearchApi.searchShorts(query) }
                    "Me gusta" -> library.likedVideos()
                    "Historial" -> library.history()
                    "Descargas" -> library.downloads()
                    "Canal" -> channel?.let {
                        if (it.channelUrl.isBlank()) YouTubeSearchApi.searchVideos(it.channel)
                        else YouTubeSearchApi.channelVideos(it.channelUrl, 40)
                    }.orEmpty()
                    "Suscripciones" -> library.subscriptions().flatMap {
                        if (it.channelUrl.isBlank()) YouTubeSearchApi.searchVideos(it.channel, limit = 5)
                        else YouTubeSearchApi.channelVideos(it.channelUrl, 5)
                    }
                    else -> when (category) {
                        "En directo" -> YouTubeSearchApi.searchVideos("en vivo Argentina")
                        "Música" -> YouTubeSearchApi.searchVideos("música")
                        "Novedades" -> YouTubeSearchApi.searchVideos("noticias de hoy Argentina")
                        "Infantil" -> YouTubeSearchApi.searchVideos("videos infantiles")
                        "Videojuegos" -> YouTubeSearchApi.searchVideos("videojuegos")
                        "Programación" -> YouTubeSearchApi.searchVideos("programación tutorial")
                        "Podcasts" -> YouTubeSearchApi.searchVideos("podcast")
                        else -> rankTubeHome(YouTubeSearchApi.searchVideos("tendencias música ciencia tecnología Argentina"),
                            library.likedVideos(), library.history())
                    }
                }.distinctBy { it.id }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = "No se pudo cargar el contenido. Revisá la conexión o volvé a intentar."
        } finally {
            loading = false
        }
    }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Nuvox Tube", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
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
            val picker = java.awt.FileDialog(null as java.awt.Frame?, "Abrir audio o video de la PC", java.awt.FileDialog.LOAD)
            val file = try { picker.isVisible = true; picker.files.firstOrNull() } finally { picker.dispose() }
            if (file != null && file.isFile) {
                onVideo()
                playing = TubeVideo("local:" + file.absolutePath, file.name, "Archivo local", "", localPath = file.absolutePath)
            }
        }) { Text("Abrir archivo de la PC") }
        state.notice?.let { Row(verticalAlignment = Alignment.CenterVertically) {
            Text(it, Modifier.weight(1f)); TextButton(onClick = { state.notice = null }) { Text("Cerrar") }
        } }
        if (state.pending.isNotEmpty()) Text("Descargas en curso: ${state.pending.size}")
        if (tab == "Canal") Text(channel?.channel.orEmpty(), style = MaterialTheme.typography.titleLarge)
        if (tab == "Historial" && videos.isNotEmpty()) TextButton(onClick = {
            if (state.editLibrary { library.clearHistory() }) localVersion++
        }) { Text("Borrar historial") }
        when {
            loading -> CircularProgressIndicator()
            error != null -> { Text(error.orEmpty()); TextButton(onClick = { reload++ }) { Text("Reintentar") } }
            videos.isEmpty() -> Text(when (tab) {
                "Suscripciones" -> "Seguí un canal desde el menú de un video para ver sus novedades."
                "Descargas" -> "Los videos que descargues aparecerán acá."
                "Historial" -> "Los videos que reproduzcas aparecerán acá."
                "Me gusta" -> "Marcá videos con Me gusta para guardarlos acá."
                else -> "No se encontraron videos."
            })
            else -> LazyVerticalGrid(GridCells.Adaptive(210.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)) {
                items(videos, key = { it.id }) { v ->
                    var menu by remember { mutableStateOf(false) }
                    val offline = remember(v.id, state.revision) { library.downloads().find { it.id == v.id && it.isDownloaded } }
                    Column {
                        Column(Modifier.clickable { onVideo(); playing = offline ?: v.copy(localPath = null) }) {
                            RemoteImage(v.thumbnail, Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(MaterialTheme.shapes.small))
                            Text(v.title, maxLines = 2, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(v.channel, Modifier.weight(1f).clickable { channel = v; tab = "Canal"; reload++ },
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Box {
                                TextButton(onClick = { menu = true }) { Text("Más") }
                                DropdownMenu(menu, { menu = false }) {
                                    fun action(block: () -> Unit) { menu = false; block() }
                                    DropdownMenuItem({ Text("Escuchar en Música") }, { action { onAudio(v) } })
                                    DropdownMenuItem({ Text(if (library.isLiked(v.id)) "Quitar Me gusta" else "Me gusta") },
                                        { action { if (state.editLibrary { library.toggleLike(v) }) localVersion++ } })
                                    DropdownMenuItem({ Text(if (library.isSubscribed(v.channelUrl, v.channel)) "Dejar de seguir" else "Seguir canal") },
                                        { action { if (state.editLibrary { library.toggleSubscription(v) }) localVersion++ } })
                                    DropdownMenuItem({ Text("Descargar audio") }, { action { onDownloadAudio(v) } })
                                    if (offline != null || tab == "Descargas") {
                                        DropdownMenuItem({ Text("Borrar descarga de video") }, { action { state.delete(v) } })
                                    } else DropdownMenuItem({ Text("Descargar video") }, { action { state.download(v) } }, enabled = v.id !in state.pending)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    playing?.let { video -> key(video.id) {
        val index = videos.indexOfFirst { it.id == video.id }
        fun select(item: TubeVideo) {
            playing = library.downloads().firstOrNull { it.id == item.id && it.isDownloaded } ?: item.copy(localPath = null)
        }
        val previous = videos.getOrNull(index - 1)
        val next = if (index >= 0) videos.getOrNull(index + 1) else null
        TubePlayerWindow(
            video,
            previous = previous?.let { { select(it) } },
            next = next?.let { { select(it) } },
            autoNext = tab == "Shorts",
            onClose = { playing = null },
            onStarted = {
                if (!video.id.startsWith("local:") && state.editLibrary { library.recordHistory(video) }) localVersion++
            }
        )
    } }
}
