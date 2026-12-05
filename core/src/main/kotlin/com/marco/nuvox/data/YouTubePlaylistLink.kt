package com.marco.nuvox.data

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

object YouTubePlaylistLink {
    private val hosts = setOf("youtube.com", "www.youtube.com", "music.youtube.com", "m.youtube.com", "youtu.be")
    private val playlistId = Regex("[A-Za-z0-9_-]{2,128}")
    private val videoPath = Regex("/(?:shorts|live|embed)/[A-Za-z0-9_-]{11}")
    private val shortVideoPath = Regex("/[A-Za-z0-9_-]{11}")
    private val sharedLink = Regex("""(?i)(?:^|[\s(\[])(https?://[^\s<>"']+)""")

    fun browseId(text: String): String? =
        parse(text.trim()) ?: sharedLink.findAll(text).firstNotNullOfOrNull { match ->
            parse(match.groupValues[1].trimEnd('.', ',', ')', ']', '}', ';', '!', '?'))
        }

    private fun parse(link: String): String? {
        val url = (if ("://" in link) link else "https://$link").toHttpUrlOrNull() ?: return null
        if (url.host !in hosts || url.username.isNotEmpty() || url.password.isNotEmpty()) return null
        val defaultPort = if (url.isHttps) 443 else 80
        if (url.port != defaultPort) return null
        val path = url.encodedPath.removeSuffix("/")
        val supportedPath = if (url.host == "youtu.be") {
            shortVideoPath.matches(path)
        } else {
            path == "/playlist" || path == "/watch" || path == "/embed/videoseries" || videoPath.matches(path)
        }
        if (!supportedPath) return null

        val id = url.queryParameterValues("list").singleOrNull()?.takeIf(playlistId::matches) ?: return null
        return if (id.startsWith("VL")) id else "VL$id"
    }
}
