package com.marco.nuvoxtube

import java.net.URI
import java.net.URISyntaxException
import java.net.URLDecoder
import java.util.Locale

internal sealed interface TubeLink {
    val music: Boolean

    data class Video(
        val id: String,
        val startMs: Long = 0,
        val shorts: Boolean = false,
        override val music: Boolean = false,
        val playlist: Playlist? = null
    ) : TubeLink

    data class Playlist(
        val id: String,
        val index: Int? = null,
        override val music: Boolean = false
    ) : TubeLink {
        val url get() = "https://www.youtube.com/playlist?list=$id"
    }
}

private val hosts = setOf("youtube.com", "www.youtube.com", "m.youtube.com", "music.youtube.com", "youtu.be")
private val videoId = Regex("[A-Za-z0-9_-]{11}")
private val playlistId = Regex("[A-Za-z0-9_-]{2,128}")
private val sharedUrl = Regex("""(?i)\bhttps?://[^\s<>"']+""")
private val clock = Regex("""(?:(\d{1,9})h)?(?:(\d{1,9})m)?(?:(\d{1,9})s)?""", RegexOption.IGNORE_CASE)

internal const val TUBE_SHARE_TEXT = "text/plain"
internal const val TUBE_SHARE_URI_LIST = "text/uri-list"
internal const val MAX_TUBE_SHARE_LENGTH = 16_384

internal fun sharedTubeLink(text: CharSequence?, mimeType: String = TUBE_SHARE_TEXT): TubeLink? {
    if (text == null || text.length > MAX_TUBE_SHARE_LENGTH) return null
    return when (mimeType) {
        TUBE_SHARE_TEXT -> sharedUrl.findAll(text).firstNotNullOfOrNull { match ->
            parseTubeLink(match.value.trimEnd('.', ',', ')', ']', '}', ';', '!', '?'))
        }
        TUBE_SHARE_URI_LIST -> text.lineSequence()
            .map(String::trim)
            .filterNot { it.startsWith('#') }
            .firstNotNullOfOrNull(::parseTubeLink)
        else -> null
    }
}

internal fun parseTubeLink(value: String?): TubeLink? {
    if (value.isNullOrBlank() || value.length > 4_096) return null
    val uri = try { URI(value) } catch (_: URISyntaxException) { return null }
    val scheme = uri.scheme?.lowercase(Locale.ROOT)
    if (scheme != "https" && scheme != "http") return null
    val host = uri.host?.lowercase(Locale.ROOT) ?: return null
    val standardPort = if (scheme == "https") 443 else 80
    val authority = uri.rawAuthority.lowercase(Locale.ROOT)
    if (host !in hosts || (authority != host && authority != "$host:$standardPort")) return null

    val params = parsePlaybackParameters(uri.rawQuery) ?: return null
    val music = host == "music.youtube.com"
    val index = params["index"]?.let { it.toIntOrNull()?.takeIf { number -> number > 0 } ?: return null }
    val playlist = params["list"]?.let { id ->
        if (!playlistId.matches(id)) return null
        TubeLink.Playlist(id, index, music)
    }
    val path = uri.rawPath.orEmpty().removeSuffix("/")
    val segments = path.removePrefix("/").split('/')
    val prefix = segments.first()
    if (host != "youtu.be" && (path == "/playlist" || path == "/embed/videoseries")) return playlist

    val id = when {
        host == "youtu.be" && segments.size == 1 -> prefix
        host == "youtu.be" -> return null
        path == "/watch" -> params["v"] ?: return playlist
        path.startsWith('/') && segments.size == 2 && prefix in setOf("shorts", "live", "embed") -> segments[1]
        else -> return null
    }
    if (!videoId.matches(id) || params["v"]?.let { it != id } == true) return null
    val fragment = uri.rawFragment?.takeIf { it.startsWith("t=") }?.substringAfter("t=")
    val time = params["t"] ?: params["start"] ?: fragment
    val startMs = if (time == null) 0L else (seconds(time) ?: return null) * 1_000L
    return TubeLink.Video(id, startMs, host != "youtu.be" && prefix == "shorts", music, playlist)
}

private fun parsePlaybackParameters(query: String?): Map<String, String>? {
    val parameters = mutableMapOf<String, String>()
    for (field in query.orEmpty().split('&')) {
        val name = URLDecoder.decode(field.substringBefore('='), "UTF-8")
        if (name !in setOf("v", "list", "index", "t", "start")) continue
        val value = URLDecoder.decode(field.substringAfter('=', ""), "UTF-8")
        if (parameters.put(name, value) != null) return null
    }
    return parameters
}

private fun seconds(value: String): Long? {
    val numeric = value.takeIf { it.isNotEmpty() && it.all { c -> c in '0'..'9' } }?.toLongOrNull()
    if (numeric != null) return numeric.takeIf { it <= Int.MAX_VALUE }
    val (hours, minutes, seconds) = clock.matchEntire(value.takeIf(String::isNotEmpty) ?: return null)
        ?.destructured ?: return null
    return (hours.toLongOrNull().orZero() * 3_600 +
        minutes.toLongOrNull().orZero() * 60 + seconds.toLongOrNull().orZero()).takeIf { it <= Int.MAX_VALUE }
}

private fun Long?.orZero(): Long = this ?: 0L
