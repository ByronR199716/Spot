package com.marco.nuvox.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * SpotMusic: atajos de navegación desde cualquier pantalla (menú de canción, reproductor,
 * minirreproductor). MainScreen los conecta con su navController.
 */
object SpotNav {
    /**
     * Abre el álbum de la canción y la resalta dentro de la lista.
     * [fallbackToArtist]: si la canción no tiene álbum, abre el artista (menús); si es false no hace nada
     * (reproductor en grande: el usuario se queda donde está).
     */
    var openAlbumForSong: ((videoId: String, title: String, artist: String, fallbackToArtist: Boolean) -> Unit)? = null

    /** true mientras se busca el álbum (el reproductor muestra un circulito junto al título). */
    var albumLookupBusy by mutableStateOf(false)

    /** Abre la página de un artista por su nombre. */
    var openArtist: ((name: String) -> Unit)? = null

    /** Canción a resaltar en la próxima pantalla de álbum que se abra (se consume una vez). */
    var pendingHighlightVideoId: String? = null
    var pendingHighlightTitle: String? = null

    /** Artistas pendientes de elegir cuando una canción tiene varios. */
    var artistChoices by mutableStateOf<List<String>>(emptyList())

    /** "A, B & C feat. D" → [A, B, C, D]. Un solo nombre si no hay separadores. */
    fun splitArtists(raw: String): List<String> =
        raw.split(Regex("""\s*(?:,|&|\sy\s|\sx\s|\sfeat\.?\s|\sft\.?\s|\sfeaturing\s)\s*""", RegexOption.IGNORE_CASE))
            .map { it.trim() }
            .filter { it.isNotBlank() && !it.equals("Artista desconocido", ignoreCase = true) }
            .distinct()

    /** Si hay un solo artista lo abre; si hay varios, muestra la lista para elegir. */
    fun goToArtists(raw: String) {
        val names = splitArtists(raw)
        when {
            names.isEmpty() -> {}
            names.size == 1 -> openArtist?.invoke(names.first())
            else -> artistChoices = names
        }
    }
}

/** Lista para elegir artista cuando la canción tiene varios. Va una sola vez en MainScreen. */
@Composable
fun SpotArtistChooser() {
    val names = SpotNav.artistChoices
    if (names.isEmpty()) return
    AlertDialog(
        onDismissRequest = { SpotNav.artistChoices = emptyList() },
        containerColor = Color(0xFF1A1A1A),
        title = { Text("Ir al artista", color = Color.White) },
        text = {
            androidx.compose.foundation.layout.Column {
                names.forEach { name ->
                    Text(
                        text = name,
                        color = Color.White,
                        fontSize = 17.sp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                SpotNav.artistChoices = emptyList()
                                SpotNav.openArtist?.invoke(name)
                            }
                            .padding(vertical = 12.dp)
                    )
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = { SpotNav.artistChoices = emptyList() }) { Text("Cancelar", color = Color.Gray) }
        }
    )
}

/**
 * Texto tocable que se subraya mientras se presiona (título → álbum, artista → artista).
 */
@Composable
fun SpotLinkText(
    text: String,
    color: Color,
    fontSize: androidx.compose.ui.unit.TextUnit,
    fontWeight: androidx.compose.ui.text.font.FontWeight? = null,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    val interaction = androidx.compose.runtime.remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    Text(
        text = text,
        color = color,
        fontSize = fontSize,
        fontWeight = fontWeight,
        maxLines = 1,
        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
        textDecoration = if (pressed && enabled) androidx.compose.ui.text.style.TextDecoration.Underline else null,
        modifier = modifier.clickable(
            enabled = enabled,
            interactionSource = interaction,
            indication = null,
            onClick = onClick
        )
    )
}
