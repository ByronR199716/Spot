package com.marco.nuvox.ui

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
import com.marco.nuvox.data.PlaylistsStore
import com.marco.nuvox.data.SpotifyPlaylistImport
import com.marco.nuvox.data.SpotifyPlaylistImporter
import com.marco.nuvox.data.toFavoriteSong
import kotlinx.coroutines.CancellationException

@Composable
fun SpotifyPlaylistImportDialog(
    context: Any,
    initialLink: String,
    startImmediately: Boolean = false,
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
    var result by remember(initialLink) { mutableStateOf<SpotifyPlaylistImport?>(null) }

    LaunchedEffect(importing, initialLink) {
        if (!importing) return@LaunchedEffect
        progress = null
        status = "Cargando playlist…"
        error = null
        try {
            val imported = SpotifyPlaylistImporter.importPlaylist(link) { completed, total, song ->
                progress = if (total > 0) completed.toFloat() / total else null
                status = if (song.isBlank()) "$completed de $total" else "$completed de $total · $song"
            }
            if (imported.songs.isEmpty()) {
                error = "No se encontraron canciones para importar."
            } else {
                result = imported
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = e.message ?: "No se pudo importar la playlist."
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
            error = "No se pudo guardar la playlist. Volvé a intentar."
        } finally {
            saving = false
        }
    }

    AlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        title = { Text("Importar playlist de Spotify") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                val playlist = result
                if (playlist == null) {
                    OutlinedTextField(
                        value = link,
                        onValueChange = {
                            link = it
                            error = null
                        },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Enlace a una playlist pública") },
                        singleLine = true,
                        enabled = !importing
                    )
                } else {
                    Text(playlist.title, style = MaterialTheme.typography.titleMedium)
                    Text("Canciones encontradas: ${playlist.songs.size}")
                    if (playlist.missingCount > 0) Text("Canciones sin coincidencia: ${playlist.missingCount}")
                    if (playlist.reachedEmbedLimit) Text("Se revisaron hasta 100 canciones de la playlist.")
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
