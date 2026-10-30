package com.marco.nuvox.ui

import android.content.Context
import android.content.Intent
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.marco.nuvox.MainActivity
import com.marco.nuvox.R
import com.marco.nuvox.data.SearchResult

const val EXTRA_SHORTCUT_VIDEO_ID = "com.marco.nuvox.EXTRA_SHORTCUT_VIDEO_ID"

fun shareSong(context: Context, song: SearchResult) {
    val shareText = "${song.title} - ${song.artist}\nhttps://music.youtube.com/watch?v=${song.videoId}"
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, shareText)
    }
    context.startActivity(Intent.createChooser(intent, "Compartir canción"))
}

fun pinSongShortcut(context: Context, song: SearchResult) {
    if (!ShortcutManagerCompat.isRequestPinShortcutSupported(context)) return

    val launchIntent = Intent(context, MainActivity::class.java).apply {
        action = Intent.ACTION_VIEW
        putExtra(EXTRA_SHORTCUT_VIDEO_ID, song.videoId)
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
    }

    val shortcut = ShortcutInfoCompat.Builder(context, "song_${song.videoId}")
        .setShortLabel(song.title)
        .setLongLabel("${song.title} - ${song.artist}")
        .setIcon(IconCompat.createWithResource(context, R.mipmap.ic_launcher))
        .setIntent(launchIntent)
        .build()

    ShortcutManagerCompat.requestPinShortcut(context, shortcut, null)
}