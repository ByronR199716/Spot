package com.marco.nuvox

import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.marco.nuvox.player.PlaybackQueue
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LocalAudioPlaybackTest {
    @Test fun newAndPreviouslySavedDeviceTracksUseTheirMediaStoreUri() {
        for (volume in listOf("external", "external_primary", "0123-4567")) {
            val id = "content://media/$volume/audio/media/42"
            assertEquals(Uri.parse(id), PlaybackQueue.playbackUri(id))
            assertEquals(Uri.parse(id), PlaybackQueue.resolveStreamUri(id))
        }
        assertEquals("nuvox://resolve/abcdefghijk", PlaybackQueue.playbackUri("abcdefghijk").toString())
    }
}
