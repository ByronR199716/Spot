package com.marco.nuvox.player

import com.marco.nuvox.data.SearchResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SmartMixTest {
    private fun song(id: String, title: String = id, artist: String = "Artista") =
        SearchResult(id, title, artist, 0, "", "", "", "")

    @Test
    fun keepsSeedFirstAndFiltersDuplicateIdsAndTrackNamesAcrossSources() {
        val seed = song("seed", "Semilla")
        val related = listOf(song("a", "Uno"), song("a", "Otro título"), song("b", " uno ", "artista"), seed, song(""))
        val fallback = listOf(song("c", "Semilla"), song("d", "Dos"), song("d", "Dos"))
        assertEquals(listOf("seed", "a", "d"), SimilarSongsEngine.smartMixQueue(seed, related, fallback).map { it.videoId })
    }

    @Test
    fun usesFavoritesAndThenRecommendationsWhenHistoryIsEmpty() {
        val favorite = song("favorite")
        val recommendations = listOf(song("first"), song("second"))
        assertEquals(favorite, SimilarSongsEngine.smartMixSeed(emptyList(), listOf(favorite), recommendations))
        val seed = SimilarSongsEngine.smartMixSeed(emptyList(), listOf(song("")), recommendations)!!
        assertEquals(recommendations, SimilarSongsEngine.smartMixQueue(seed, emptyList(), recommendations))
        assertNull(SimilarSongsEngine.smartMixSeed(emptyList(), emptyList(), emptyList()))
        assertEquals(emptyList<SearchResult>(), SimilarSongsEngine.smartMixQueue(seed, emptyList()))
    }
}
