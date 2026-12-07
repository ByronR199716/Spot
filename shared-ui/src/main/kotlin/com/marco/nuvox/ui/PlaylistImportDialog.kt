package com.marco.nuvox.ui

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.marco.nuvox.data.PlaylistsStore
import com.marco.nuvox.data.SearchResult
import com.marco.nuvox.data.SpotifyPlaylistImporter
import com.marco.nuvox.data.YouTubePlaylistImporter
import com.marco.nuvox.data.YouTubePlaylistLink
import com.marco.nuvox.data.toFavoriteSong
import com.marco.nuvox.util.PlatformLog
import kotlinx.coroutines.CancellationException

private data class PlaylistPreview(
    val title: String,
    val songs: List<SearchResult>,
    val missingCount: Int = 0,
    val pageNotice: String? = null
)

@Composable
fun PlaylistImportDialog(
    context: Any,
    initialLink: String,
    startImmediately: Boolean = false,
    dialogModifier: Modifier = Modifier,
    dialogProperties: DialogProperties = DialogProperties(),
    onDismiss: () -> Unit
) {
    var link by remember(initialLink) { mutableStateOf(initialLink) }
    var importing by remember(initialLink, startImmediately) {
        mutableStateOf(startImmediately && initialLink.isNotBlank())
    }
    var saving by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf<Float?>(null) }
    var status by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var result by remember(initialLink) { mutableStateOf<PlaylistPreview?>(null) }

    LaunchedEffect(importing, initialLink) {
        if (!importing) return@LaunchedEffect
        progress = null
        status = "Cargando playlist…"
        error = null
        val browseId = YouTubePlaylistLink.browseId(link)
        try {
            val imported = if (browseId != null) {
                val youtube = YouTubePlaylistImporter.importPlaylist(browseId)
                PlaylistPreview(
                    title = youtube.title,
                    songs = youtube.songs,
                    pageNotice = if (youtube.paginationIncomplete) {
                        "La playlist se cargó parcialmente. Se guardarán las canciones que aparecen aquí."
                    } else null
                )
            } else {
                check(SpotifyPlaylistImporter.extractPlaylistId(link) != null || SpotifyPlaylistImporter.isShortLink(link)) {
                    "Ingresa un enlace válido a una playlist de Spotify, YouTube o YouTube Music."
                }
                val spotify = SpotifyPlaylistImporter.importPlaylist(link) { completed, total, song ->
                    progress = if (total > 0) completed.toFloat() / total else null
                    status = if (song.isBlank()) "$completed de $total" else "$completed de $total · $song"
                }
                PlaylistPreview(
                    title = spotify.title,
                    songs = spotify.songs,
                    missingCount = spotify.missingCount,
                    pageNotice = "Se revisaron hasta 100 canciones de la playlist.".takeIf { spotify.reachedEmbedLimit }
                )
            }
            if (imported.songs.isEmpty()) {
                error = "No se encontraron canciones para importar."
            } else {
                result = imported
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (browseId != null) {
                PlatformLog.w("NuvoxPlaylistImport", "Falló la importación de la playlist de YouTube", e)
                error = "No se pudo importar la playlist. Verifica que sea pública, que tenga videos disponibles y vuelve a intentar."
            } else {
                error = e.message ?: "No se pudo importar la playlist."
            }
        } finally {
            importing = false
        }
    }

    LaunchedEffect(saving) {
        if (!saving) return@LaunchedEffect
        val playlist = checkNotNull(result)
        error = null
        try {
            PlaylistsStore.saveNewPlaylist(context, playlist.title, playlist.songs.map { it.toFavoriteSong() })
            onDismiss()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            PlatformLog.w("NuvoxPlaylistImport", "Falló el guardado de la playlist importada", e)
            error = "No se pudo guardar la playlist. Vuelve a intentar."
        } finally {
            saving = false
        }
    }

    AlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        modifier = dialogModifier,
        properties = dialogProperties,
        title = { Text("Importar playlist") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                val playlist = result
                if (playlist == null) {
                    OutlinedTextField(
                        value = link,
                        onValueChange = {
                            link = it
                            error = null
                        },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Enlace de Spotify, YouTube o YouTube Music") },
                        singleLine = true,
                        enabled = !importing
                    )
                } else {
                    Text(playlist.title, style = MaterialTheme.typography.titleMedium)
                    Text("Canciones encontradas: ${playlist.songs.size}")
                    if (playlist.missingCount > 0) Text("Canciones sin coincidencia: ${playlist.missingCount}")
                    playlist.pageNotice?.let { Text(it) }
                }
                if (importing) {
                    val fraction = progress
                    if (fraction == null) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    } else {
                        LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
                    }
                    Text(status)
                }
                if (saving) Text("Guardando playlist…")
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !importing && !saving && link.isNotBlank(),
                onClick = { if (result == null) importing = true else saving = true }
            ) {
                Text(if (result == null) "Importar" else "Guardar")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !saving) { Text("Cancelar") }
        }
    )
}
