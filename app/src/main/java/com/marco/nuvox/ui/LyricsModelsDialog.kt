package com.marco.nuvox.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.marco.nuvox.player.AndroidLyricsModels
import com.marco.nuvox.player.lyricsLanguageName
import kotlinx.coroutines.CancellationException

@Composable
internal fun LyricsModelsDialog(onDismiss: () -> Unit) {
    var models by remember { mutableStateOf<List<String>?>(null) }
    var selected by remember { mutableStateOf<String?>(null) }
    var pending by remember { mutableStateOf<String?>(null) }
    var refresh by remember { mutableStateOf(0) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(true) }

    LaunchedEffect(refresh) {
        busy = true
        error = null
        val removing = pending
        try {
            if (removing != null) AndroidLyricsModels.delete(removing)
            models = AndroidLyricsModels.downloaded()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            error = if (removing == null) "No se pudo consultar el almacenamiento de modelos."
            else "No se pudo completar la eliminación. Actualiza la lista y reintenta."
        } finally {
            pending = null
            busy = false
        }
    }

    AlertDialog(
        onDismissRequest = { if (pending == null) onDismiss() },
        title = { Text("Modelos de traducción") },
        text = {
            Column(
                Modifier.heightIn(max = 300.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text("SpotMusic descarga cada modelo por Wi‑Fi cuando lo necesitas para traducir.")
                if (busy) Text(if (pending == null) "Consultando modelos…" else "Eliminando modelo…")
                error?.let { Text(it) }
                if (!busy && error == null && models?.isEmpty() == true) Text("Todavía no hay modelos descargados.")
                models.orEmpty().forEach { code ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(lyricsLanguageName(code), Modifier.weight(1f))
                        TextButton(enabled = !busy, onClick = { selected = code }) { Text("Eliminar") }
                    }
                }
            }
        },
        confirmButton = { TextButton(enabled = pending == null, onClick = onDismiss) { Text("Cerrar") } },
        dismissButton = {
            TextButton(enabled = !busy, onClick = { refresh++ }) { Text("Actualizar") }
        }
    )

    selected?.let { code ->
        AlertDialog(
            onDismissRequest = { selected = null },
            title = { Text("Eliminar el modelo de " + lyricsLanguageName(code)) },
            text = {
                Text("Las traducciones en caché seguirán disponibles. Si necesitas crear otra, SpotMusic descargará el modelo de nuevo por Wi‑Fi.")
            },
            confirmButton = {
                TextButton(onClick = {
                    pending = code
                    selected = null
                    busy = true
                    refresh++
                }) { Text("Eliminar") }
            },
            dismissButton = { TextButton(onClick = { selected = null }) { Text("Cancelar") } }
        )
    }
}
