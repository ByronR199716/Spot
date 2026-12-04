package com.marco.nuvox.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

private const val GOOGLE_APP = "com.google.android.googlequicksearchbox"

@Composable
internal fun GoogleSongSearchButton(tint: Color) {
    val context = LocalContext.current
    var showHelp by rememberSaveable { mutableStateOf(false) }

    IconButton(onClick = {
        val songSearch = Intent("$GOOGLE_APP.MUSIC_SEARCH").setPackage(GOOGLE_APP)
        showHelp = !context.tryOpenGoogleActivity(songSearch)
    }) {
        Icon(Icons.Rounded.Mic, contentDescription = "Identificar una canción con Google", tint = tint)
    }

    if (showHelp) {
        // Algunas versiones de Google solo ofrecen la búsqueda de canciones desde su micrófono.
        var googleLauncher by remember(context) {
            mutableStateOf(context.packageManager.getLaunchIntentForPackage(GOOGLE_APP))
        }
        val launcher = googleLauncher
        AlertDialog(
            onDismissRequest = { showHelp = false },
            title = { Text("Buscar una canción con Google") },
            text = {
                Text(
                    if (launcher != null) "En Google, toca el micrófono y elige «Buscar una canción»."
                    else "Para identificar música por sonido, instala o habilita la app de Google. En SpotMusic puedes buscar por título, artista o letra."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    if (launcher == null || context.tryOpenGoogleActivity(launcher)) {
                        showHelp = false
                    } else {
                        googleLauncher = null
                    }
                }) {
                    Text(if (launcher != null) "Abrir Google" else "Entendido")
                }
            },
            dismissButton = {
                if (launcher != null) {
                    TextButton(onClick = { showHelp = false }) { Text("Cancelar") }
                }
            }
        )
    }
}

private fun Context.tryOpenGoogleActivity(intent: Intent): Boolean = try {
    startActivity(intent)
    true
} catch (_: ActivityNotFoundException) {
    false
} catch (_: SecurityException) {
    false
}
