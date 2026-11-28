package com.marco.nuvox.desktop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.sp
import com.marco.nuvox.player.LyricsDisplayMode
import com.marco.nuvox.player.LyricsTranslationResult
import com.marco.nuvox.player.lyricsLanguageName

@Composable
internal fun DesktopLyricsControls(
    languages: List<String>,
    mode: LyricsDisplayMode,
    source: String?,
    target: String,
    result: LyricsTranslationResult?,
    onMode: (LyricsDisplayMode) -> Unit,
    onSource: (String?) -> Unit,
    onTarget: (String) -> Unit,
    onRetry: () -> Unit
) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        DesktopLyricsMenu(mode.label, LyricsDisplayMode.entries, onMode, LyricsDisplayMode::label)
        DesktopLyricsMenu("Destino: " + lyricsLanguageName(target), languages, onTarget, ::lyricsLanguageName)
    }
    if (mode == LyricsDisplayMode.ORIGINAL) return
    DesktopLyricsMenu(
        "Idioma original: " + (source?.let(::lyricsLanguageName) ?: "Automático"),
        listOf(null) + languages, onSource
    ) { it?.let(::lyricsLanguageName) ?: "Automático" }
    when (result) {
        null -> Text("Preparando la traducción…", fontSize = 12.sp)
        is LyricsTranslationResult.Ready -> Text("Traducción automática de Apertium", fontSize = 11.sp)
        is LyricsTranslationResult.Unavailable -> {
            Text(result.message, fontSize = 12.sp)
            Row {
                TextButton(onClick = onRetry) { Text("Reintentar") }
                val uriHandler = LocalUriHandler.current
                TextButton(onClick = { uriHandler.openUri("https://wiki.apertium.org/wiki/Installation") }) {
                    Text("Instalación de Apertium")
                }
            }
        }
    }
}

@Composable
private fun <T> DesktopLyricsMenu(current: String, choices: List<T>, onSelect: (T) -> Unit, label: (T) -> String) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        TextButton(onClick = { expanded = true }) { Text(current) }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            choices.forEach { choice ->
                DropdownMenuItem(text = { Text(label(choice)) }, onClick = {
                    expanded = false
                    onSelect(choice)
                })
            }
        }
    }
}
