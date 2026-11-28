package com.marco.nuvox

import android.content.Intent
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.marco.nuvox.ui.EXTRA_SHORTCUT_VIDEO_ID
import com.marco.nuvox.ui.PlaybackShortcut
import com.marco.nuvox.ui.playbackShortcut
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PlaybackShortcutTest {
    @Test fun existingSongShortcutAndNewPlaylistShortcutOpenTheirOwnContent() {
        val song = Intent(Intent.ACTION_VIEW).putExtra(EXTRA_SHORTCUT_VIDEO_ID, "dQw4w9WgXcQ")
        assertEquals("dQw4w9WgXcQ", (playbackShortcut(song) as PlaybackShortcut.Song).track.videoId)

        val playlist = Intent(Intent.ACTION_VIEW)
            .putExtra("com.marco.nuvox.EXTRA_SHORTCUT_PLAYLIST_ID", "VLPL_123")
            .putExtra("com.marco.nuvox.SHORTCUT_TITLE", "Lista local de prueba")
        val decoded = playbackShortcut(playlist) as PlaybackShortcut.Playlist
        assertEquals("VLPL_123", decoded.id)
        assertEquals("Lista local de prueba", decoded.title)
        assertNull(playbackShortcut(song.setAction(Intent.ACTION_SEND)))
        assertNull(playbackShortcut(song.setAction(Intent.ACTION_VIEW).putExtra(EXTRA_SHORTCUT_VIDEO_ID, "../invalid")))
    }
}
