package com.marco.nuvoxtube

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TubeUpNextTest {
    @Test
    fun recommendationsSkipTheCurrentVideoAndSessionHistory() {
        val videos = listOf(video("playing"), video("seen"), video("unseen"), video("later"))
        assertEquals("unseen", nextRecommendation(videos, "playing", setOf("seen"))?.id)
        assertNull(nextRecommendation(videos, "playing", setOf("seen", "unseen", "later")))
    }

    @Test
    fun playlistIndexSelectsTheCorrectOccurrenceOfARepeatedVideo() {
        val videos = listOf(video("repeat"), video("first"), video("repeat"), video("second"))
        assertEquals(2, playlistPosition(videos, "repeat", index = 3))
        assertEquals(0, playlistPosition(videos, "repeat", index = 2))
        assertEquals(-1, playlistPosition(videos, "missing", index = null))
    }

    private fun video(id: String) = TubeVideo(id = id, title = id, channel = "", thumbnail = "")
}
