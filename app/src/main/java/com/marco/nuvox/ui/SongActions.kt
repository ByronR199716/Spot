package com.marco.nuvox.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.marco.nuvox.MainActivity
import com.marco.nuvox.R
import com.marco.nuvox.data.SearchResult
import com.marco.nuvox.data.MoodPlaylist

const val EXTRA_SHORTCUT_VIDEO_ID = "com.marco.nuvox.EXTRA_SHORTCUT_VIDEO_ID"
private const val EXTRA_SHORTCUT_PLAYLIST_ID = "com.marco.nuvox.EXTRA_SHORTCUT_PLAYLIST_ID"
private const val SHORTCUT_TITLE = "com.marco.nuvox.SHORTCUT_TITLE"
private const val SHORTCUT_SUBTITLE = "com.marco.nuvox.SHORTCUT_SUBTITLE"
private const val SHORTCUT_THUMBNAIL = "com.marco.nuvox.SHORTCUT_THUMBNAIL"

sealed interface PlaybackShortcut {
    data class Song(val track: SearchResult) : PlaybackShortcut
    data class Playlist(val id: String, val title: String, val subtitle: String, val thumbnail: String) : PlaybackShortcut
}

private val shortcutId = Regex("[A-Za-z0-9_-]+")

fun playbackShortcut(intent: Intent?): PlaybackShortcut? {
    if (intent?.action != Intent.ACTION_VIEW) return null
    val title = intent.getStringExtra(SHORTCUT_TITLE).orEmpty().take(250)
    val subtitle = intent.getStringExtra(SHORTCUT_SUBTITLE).orEmpty().take(250)
    val thumbnail = intent.getStringExtra(SHORTCUT_THUMBNAIL).orEmpty().take(2_048)
    val video = intent.getStringExtra(EXTRA_SHORTCUT_VIDEO_ID)
    if (video != null && video.length == 11 && shortcutId.matches(video)) {
        return PlaybackShortcut.Song(SearchResult(video, title.ifBlank { "Canción" }, subtitle,
            0, thumbnail, "", "", ""))
    }
    val playlist = intent.getStringExtra(EXTRA_SHORTCUT_PLAYLIST_ID)
    return playlist?.takeIf { it.length in 2..150 && shortcutId.matches(it) }?.let {
        PlaybackShortcut.Playlist(it, title.ifBlank { "Playlist" }, subtitle, thumbnail)
    }
}

fun shareSong(context: Context, song: SearchResult) {
    val shareText = "${song.title} - ${song.artist}\nhttps://music.youtube.com/watch?v=${song.videoId}"
    shareMedia(context, shareText, "Compartir canción")
}

fun shareCatalogPlaylist(context: Context, playlist: MoodPlaylist) {
    val link = Uri.parse("https://music.youtube.com/playlist").buildUpon()
        .appendQueryParameter("list", playlist.browseId.removePrefix("VL")).build()
    shareMedia(context, "${playlist.title}\n$link", "Compartir playlist")
}

private fun shareMedia(context: Context, shareText: String, chooserTitle: String) {
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, shareText)
    }
    context.startActivity(Intent.createChooser(intent, chooserTitle))
}

fun pinSongShortcut(context: Context, song: SearchResult): Boolean =
    pinPlaybackShortcut(context, "song_${song.videoId}", EXTRA_SHORTCUT_VIDEO_ID, song.videoId,
        song.title, song.artist, song.thumbnail)

fun pinPlaylistShortcut(context: Context, playlist: MoodPlaylist): Boolean =
    pinPlaybackShortcut(context, "playlist_${playlist.browseId}", EXTRA_SHORTCUT_PLAYLIST_ID, playlist.browseId,
        playlist.title, playlist.subtitle, playlist.thumbnail)

private fun pinPlaybackShortcut(context: Context, shortcutKey: String, extra: String, id: String,
    title: String, subtitle: String, thumbnail: String): Boolean {
    if (!ShortcutManagerCompat.isRequestPinShortcutSupported(context)) return false
    val launchIntent = Intent(context, MainActivity::class.java).apply {
        action = Intent.ACTION_VIEW
        putExtra(extra, id)
        putExtra(SHORTCUT_TITLE, title.take(250))
        putExtra(SHORTCUT_SUBTITLE, subtitle.take(250))
        putExtra(SHORTCUT_THUMBNAIL, thumbnail.take(2_048))
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
    }

    val shortcut = ShortcutInfoCompat.Builder(context, shortcutKey)
        .setShortLabel(title.ifBlank { "Nuvox" }.take(40))
        .setLongLabel(listOf(title, subtitle).filter { it.isNotBlank() }.joinToString(" - ").take(100))
        .setIcon(IconCompat.createWithResource(context, R.mipmap.ic_launcher_ondas))
        .setIntent(launchIntent)
        .build()

    return ShortcutManagerCompat.requestPinShortcut(context, shortcut, null)
}
