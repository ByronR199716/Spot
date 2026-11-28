package com.marco.nuvox.player

import com.marco.nuvox.data.FavoriteSong
import com.marco.nuvox.data.RecentSong
import com.marco.nuvox.data.SearchResult
import com.marco.nuvoxtube.TubeVideo
import com.marco.nuvoxtube.rankTubeHome
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class RecommendationsTest {
    private fun song(id: String, artist: String, title: String = id) =
        SearchResult(id, title, artist, 200, "", "", "", "")

    @Test fun favoritesAndRecentArtistsImproveRankingWithoutRepeatingQueueOrArtist() {
        val seed = song("seed", "Solo")
        val favorite = FavoriteSong("f1", "f1", "Known", "", 0)
        val history = listOf(RecentSong("old", "old", "Known", "", 0))
        val alreadyQueued = song("queued", "Known", "Same title")
        val candidates = listOf(song("unknown", "Other"), song("f1", "Known"), song("f2", "Known"),
            song("f3", "Known"), song("f4", "Known"), song("duplicate", "Known", "Same title"),
            seed, song("queued", "Known"))
        val ranked = SimilarSongsEngine.rank(seed, candidates, listOf(favorite), history, listOf(alreadyQueued))
        assertEquals("f1", ranked.first().videoId)
        assertEquals(3, ranked.count { it.artist == "Known" })
        assertFalse(ranked.any { it.videoId in setOf("duplicate", "queued", "seed") })
    }

    @Test fun tubeKeepsFeedOrderWithoutSignalsAndPrefersAChannelTheUserLikes() {
        val first = TubeVideo("one", "First", "Unrelated", "")
        val preferred = TubeVideo("two", "Second", "Preferred", "")
        val watched = preferred.copy(id = "old")
        val feed = listOf(first, preferred, watched)
        assertEquals(feed, rankTubeHome(feed, emptyList(), emptyList()))
        assertEquals(listOf(preferred, first, watched), rankTubeHome(feed, listOf(watched), listOf(watched)))
    }
}
