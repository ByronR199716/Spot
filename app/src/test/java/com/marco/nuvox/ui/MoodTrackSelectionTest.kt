package com.marco.nuvox.ui

import com.marco.nuvox.data.MoodPlaylist
import com.marco.nuvox.data.SearchResult
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class MoodTrackSelectionTest {
    @Test fun categoryKeepsPlaylistOrderAndRemovesDuplicatesEvenIfAPlaylistFails() = runBlocking {
        fun playlist(id: String) = MoodPlaylist(id, id, "", "")
        fun song(id: String) = SearchResult(id, id, "Artista", 200, "", "", "", "")
        val result = loadMoodTracks(listOf(playlist("one"), playlist("broken"), playlist("two"), playlist("one"))) {
            when (it.browseId) {
                "one" -> listOf(song("first"), song("shared"))
                "two" -> listOf(song("shared"), song("last"))
                else -> error("unavailable")
            }
        }
        assertEquals(listOf("first", "shared", "last"), result.tracks.map { it.videoId })
        assertEquals(1, result.unavailable)
    }
}
