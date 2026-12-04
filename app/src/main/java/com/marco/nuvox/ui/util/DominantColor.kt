package com.marco.nuvox.ui.util

import android.content.Context
import android.graphics.drawable.BitmapDrawable
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.palette.graphics.Palette
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import coil.size.Size
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * REEMPLAZA a la versión actual de `rememberDominantColorFromArtwork` en ui/util.
 * Mantiene la firma original (`artworkUrl`) y agrega parámetros opcionales, así que los
 * otros llamadores (mini player, etc.) siguen compilando sin cambios.
 *
 * Si tu versión anterior elegía otro swatch (vibrant, darkMuted…) o oscurecía el color,
 * cambiá SOLO la línea marcada con "SWATCH" para conservar el look actual.
 */

// Poné aquí el mismo color de respaldo que usaba tu implementación anterior.
private val DefaultFallback = Color(0xFF2A2A2A)

/** Caché en memoria por URL: cambiar de canción y volver no recalcula nada. LruCache es thread-safe. */
private object ArtworkColorCache {
    private val cache = LruCache<String, Int>(64)
    fun get(url: String): Color? = cache.get(url)?.let { Color(it) }
    fun put(url: String, color: Color) {
        cache.put(url, color.toArgb())
    }
}

/**
 * Descarga una miniatura de 64x64 (barato) y corre Palette en Dispatchers.Default.
 * Palette necesita un Bitmap por software, por eso allowHardware(false).
 */
private suspend fun extractDominantColor(context: Context, url: String, fallback: Color): Color? {
    return try {
        val request = ImageRequest.Builder(context)
            .data(url)
            .size(Size(64, 64))
            .allowHardware(false)
            .build()
        val result = context.imageLoader.execute(request) as? SuccessResult ?: return null
        val bitmap = (result.drawable as? BitmapDrawable)?.bitmap ?: return null

        withContext(Dispatchers.Default) {
            val palette = Palette.from(bitmap).maximumColorCount(16).generate()
            Color(palette.getDominantColor(fallback.toArgb())) // SWATCH
        }
    } catch (e: CancellationException) {
        throw e // nunca tragarse la cancelación de la corrutina
    } catch (e: Exception) {
        null
    }
}

@Composable
fun rememberDominantColorFromArtwork(
    artworkUrl: String?,
    enabled: Boolean = true,
    fallback: Color = DefaultFallback
): Color {
    val appContext = LocalContext.current.applicationContext
    val key = artworkUrl?.takeIf { enabled && it.isNotBlank() }

    // El color vive en un state recordado: las recomposiciones NO recalculan nada.
    var current by remember { mutableStateOf(key?.let(ArtworkColorCache::get) ?: fallback) }

    // Solo se relanza cuando cambia la URL (o el ajuste). Si falla, conserva el color anterior
    // (sin parpadeos) en lugar de volver al fallback.
    LaunchedEffect(key, fallback) {
        current = when {
            key == null -> fallback
            else -> ArtworkColorCache.get(key)
                ?: extractDominantColor(appContext, key, fallback)?.also { ArtworkColorCache.put(key, it) }
                ?: return@LaunchedEffect
        }
    }
    return current
}