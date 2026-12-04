package com.marco.nuvox.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import com.marco.nuvox.data.SharedSongSearch
import com.marco.nuvox.data.resolveSharedGoogleSong

@Composable
internal fun ContinueSharedSong(song: SharedSongSearch, onSearch: (String) -> Unit, onCancel: () -> Unit) {
    var resolving by remember { mutableStateOf(song.googleLink != null) }
    var title by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(song) {
        val query = song.query ?: song.googleLink?.let { resolveSharedGoogleSong(it) }
        if (query != null) onSearch(query) else resolving = false
    }
    if (song.query != null) return
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text("Continuar en SpotMusic") },
        text = {
            if (resolving) Text("Buscando el título en el enlace de Google…")
            else Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Falta el nombre de la canción en lo que se compartió.")
                OutlinedTextField(
                    value = title, onValueChange = { title = it.take(250) },
                    label = { Text("Título o artista") }, singleLine = true
                )
            }
        },
        confirmButton = {
            if (!resolving) {
                TextButton(enabled = title.isNotBlank(), onClick = { onSearch(title.trim()) }) { Text("Buscar") }
            }
        },
        dismissButton = { TextButton(onClick = onCancel) { Text("Cancelar") } }
    )
}
