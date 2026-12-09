package com.marco.nuvoxtube

import com.marco.nuvox.data.DownloadedSong
import com.marco.nuvox.data.HomeItem
import com.marco.nuvox.data.HomeItemType
import com.marco.nuvox.data.MixedSearchItem
import com.marco.nuvox.data.SearchResult
import kotlinx.serialization.Serializable

/**
 * Modelo único que consume la UI de Nuvox Tube.
 *
 * Los campos salen de la búsqueda general de YouTube (`YouTubeSearchApi`) o,
 * como respaldo, de `:core` (`SearchResult`, `MixedSearchItem` o `HomeItem`).
 * La miniatura es una URL real que carga Coil.
 */
@Serializable
data class TubeVideo(
    val id: String,
    val title: String,
    val channel: String,
    val thumbnail: String,
    val views: String = "",
    val published: String = "",
    val durationText: String = "",
    val durationSeconds: Int = 0,
    /** URL del canal, necesaria para traer sus últimos videos en Suscripciones. */
    val channelUrl: String = "",
    /** Avatar real del canal cuando YouTube lo entrega. */
    val channelAvatar: String = "",
    /** Descripción completa del video (disponible vía StreamInfo, vacío en búsquedas). */
    val description: String = "",
    /** Ruta del archivo local en el almacenamiento si está descargado. */
    val localPath: String? = null,
    val downloadedAudioOnly: Boolean? = null,
    val publishedAtMs: Long? = null,
    val isShortForm: Boolean = false,
    val isLive: Boolean = false
) {
    /** Indica si el video corresponde a una transmisión en vivo activa. */
    val isLiveStream: Boolean
        get() = isLive || durationText.trim().let { text ->
            text.equals("EN VIVO", ignoreCase = true) ||
                text.equals("EN DIRECTO", ignoreCase = true) ||
                text.equals("LIVE", ignoreCase = true)
        }

    /** Indica si el video ya está disponible sin conexión. */
    val isDownloaded: Boolean
        get() = !localPath.isNullOrBlank() && java.io.File(localPath).exists()

    /** "Canal • 1.4 M de vistas • hace 3 semanas", sin separadores colgando. */
    val metaLine: String
        get() = listOf(channel, views, published)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .joinToString(" • ")

    /** URL canónica del video, para compartir o abrir en YouTube. */
    val watchUrl: String
        get() = "https://www.youtube.com/watch?v=$id"
}

fun DownloadedSong.toTubeVideo(): TubeVideo = TubeVideo(
    id = videoId,
    title = title,
    channel = artist.ifBlank { "YouTube" },
    thumbnail = thumbnail,
    views = if (isVideo) "Video descargado" else "Audio descargado",
    published = "Descargado",
    localPath = localPath,
    downloadedAudioOnly = !isVideo
)

fun SearchResult.toTubeVideo(): TubeVideo = TubeVideo(
    id = videoId,
    title = title,
    channel = artist.ifBlank { "YouTube Music" },
    thumbnail = thumbnail,
    views = views,
    published = publishedTime,
    durationText = durationText.ifBlank { formatDurationSeconds(duration) },
    durationSeconds = duration
)

fun TubeVideo.toSearchResult(): SearchResult = SearchResult(
    videoId = id,
    title = title,
    artist = channel.ifBlank { "YouTube" },
    duration = durationSeconds,
    thumbnail = thumbnail,
    views = views,
    durationText = durationText.ifBlank { formatDurationSeconds(durationSeconds) },
    publishedTime = published
)

fun MixedSearchItem.toTubeVideo(): TubeVideo? {
    val searchResult = song ?: return null
    return searchResult.toTubeVideo().copy(
        title = title.ifBlank { searchResult.title },
        thumbnail = thumbnail.ifBlank { searchResult.thumbnail }
    )
}

/** Solo las canciones del Home son reproducibles con un `videoId`. */
fun HomeItem.toTubeVideo(): TubeVideo? {
    if (type != HomeItemType.SONG || id.isBlank()) return null
    return TubeVideo(
        id = id,
        title = title,
        channel = subtitle.ifBlank { "YouTube Music" },
        thumbnail = thumbnail
    )
}

fun formatDurationSeconds(totalSeconds: Int): String {
    if (totalSeconds <= 0) return ""
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) {
        "%d:%02d:%02d".format(hours, minutes, seconds)
    } else {
        "%d:%02d".format(minutes, seconds)
    }
}
