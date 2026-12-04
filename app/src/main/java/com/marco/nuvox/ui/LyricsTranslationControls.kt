package com.marco.nuvox.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.marco.nuvox.R
import com.marco.nuvox.player.LyricsDisplayMode
import com.marco.nuvox.player.LyricsResult
import com.marco.nuvox.player.LyricsTranslationResult
import com.marco.nuvox.player.LyricsTranslator
import com.marco.nuvox.player.lyricsLanguageName

@Composable
internal fun rememberLyricsTranslationResult(
    translator: LyricsTranslator,
    trackId: String?,
    lyrics: LyricsResult?,
    source: String?,
    target: String,
    requested: Boolean,
    retry: Int
): LyricsTranslationResult? {
    var result by remember(translator, trackId, lyrics, source, target, requested, retry) {
        mutableStateOf<LyricsTranslationResult?>(null)
    }
    LaunchedEffect(translator, trackId, lyrics, source, target, requested, retry) {
        if (requested && lyrics != null) result = translator.translate(lyrics, source, target)
    }
    return result
}

@Composable
internal fun LyricsTranslationControls(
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
    Surface(color = Color.Black.copy(alpha = 0.75f), contentColor = Color.White) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                LyricsMenu(
                    mode.label, LyricsDisplayMode.entries, onMode,
                    label = { if (it == LyricsDisplayMode.TRANSLATED) "Traducida · Traducir con Google" else it.label }
                )
                LyricsMenu("Destino: " + lyricsLanguageName(target), languages, onTarget, ::lyricsLanguageName)
            }
            if (mode != LyricsDisplayMode.ORIGINAL) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    LyricsMenu(
                        "Idioma original: " + (source?.let(::lyricsLanguageName) ?: "Automático"),
                        listOf(null) + languages, onSource
                    ) { it?.let(::lyricsLanguageName) ?: "Automático" }
                    if (result is LyricsTranslationResult.Unavailable) {
                        TextButton(onClick = onRetry) { Text("Reintentar", color = Color.White) }
                    }
                }
                when (result) {
                    null -> Text("Preparando la traducción…", fontSize = 12.sp, modifier = Modifier.padding(8.dp))
                    is LyricsTranslationResult.Unavailable ->
                        Text(result.message, fontSize = 12.sp, modifier = Modifier.padding(8.dp))
                    is LyricsTranslationResult.Ready -> {
                        val uriHandler = LocalUriHandler.current
                        var showInfo by remember { mutableStateOf(false) }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Image(
                                painterResource(R.drawable.google_translate_attribution),
                                contentDescription = "Traducción automática de Google Translate",
                                modifier = Modifier.padding(start = 8.dp).width(136.dp)
                                    .clickable { uriHandler.openUri("https://translate.google.com/") }
                            )
                            TextButton(onClick = { showInfo = !showInfo }) {
                                Text("Acerca de", color = Color.White, fontSize = 12.sp)
                            }
                        }
                        if (showInfo) {
                            Text(
                                "SpotMusic usa Google Translate para esta traducción automática. Google excluye las garantías expresas e implícitas de exactitud, fiabilidad, comerciabilidad, idoneidad para un fin determinado y no infracción.",
                                fontSize = 12.sp,
                                modifier = Modifier.padding(8.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun <T> LyricsMenu(current: String, choices: List<T>, onSelect: (T) -> Unit, label: (T) -> String) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        TextButton(onClick = { expanded = true }) { Text(current, color = Color.White) }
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
