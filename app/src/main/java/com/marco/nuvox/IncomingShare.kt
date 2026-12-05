package com.marco.nuvox

import android.content.Intent
import com.marco.nuvox.data.SpotifyLinkResolver
import com.marco.nuvox.data.SpotifyPlaylistImporter
import com.marco.nuvox.data.YouTubePlaylistLink

internal sealed interface IncomingShare {
    data class Playlist(val link: String) : IncomingShare
    data class SpotifyLink(val link: String) : IncomingShare
    data class Song(val text: String?) : IncomingShare
}

internal fun isPlaylistShare(text: String): Boolean =
    YouTubePlaylistLink.browseId(text) != null || SpotifyPlaylistImporter.extractPlaylistId(text) != null

internal fun classifyIncomingShare(action: String?, vararg payloads: CharSequence?): IncomingShare? {
    if (action != Intent.ACTION_SEND && action != Intent.ACTION_VIEW && action != Intent.ACTION_PROCESS_TEXT) return null
    val candidates = payloads.mapNotNull { it?.take(8192)?.toString()?.takeIf(String::isNotBlank) }
    candidates.firstOrNull(::isPlaylistShare)?.let { return IncomingShare.Playlist(it) }
    candidates.firstOrNull {
        SpotifyPlaylistImporter.isShortLink(it) || SpotifyLinkResolver.looksLikeSpotifyTrack(it)
    }?.let { return IncomingShare.SpotifyLink(it) }
    return if (action == Intent.ACTION_VIEW) null else IncomingShare.Song(candidates.firstOrNull())
}
