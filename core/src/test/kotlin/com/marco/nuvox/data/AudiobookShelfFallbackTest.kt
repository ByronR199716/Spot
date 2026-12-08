package com.marco.nuvox.data

import com.marco.nuvox.data.SearchDiscoveryCatalog.AudiobookLoadResult
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.IOException

class AudiobookShelfFallbackTest {

    private fun book(id: String, seconds: Int) = SearchResult(
        videoId = id, title = "t$id", artist = "a", duration = seconds,
        thumbnail = "", views = "", durationText = "", publishedTime = ""
    )

    @Before
    fun setUp() = SearchDiscoveryCatalog.clearAudiobookCache()

    @Test
    fun fallsBackToSecondarySourceWhenPrimaryIsEmpty() = runBlocking {
        val r = SearchDiscoveryCatalog.loadAudiobookShelf(
            "q1",
            primary = { emptyList() },
            fallback = { listOf(book("a", 3600)) }
        )
        assertEquals(listOf("a"), (r as AudiobookLoadResult.Success).items.map { it.videoId })
    }

    @Test
    fun fallsBackToSecondarySourceWhenPrimaryThrows() = runBlocking {
        val r = SearchDiscoveryCatalog.loadAudiobookShelf(
            "q2",
            primary = { throw IOException("boom") },
            fallback = { listOf(book("b", 3600)) }
        )
        assertTrue(r is AudiobookLoadResult.Success)
    }

    @Test
    fun returnsErrorWhenBothSourcesFailAndEmptyWhenBothAreEmpty() = runBlocking {
        val err = SearchDiscoveryCatalog.loadAudiobookShelf(
            "q3", primary = { throw IOException("x") }, fallback = { emptyList() }
        )
        assertTrue(err is AudiobookLoadResult.Error)
        val empty = SearchDiscoveryCatalog.loadAudiobookShelf(
            "q4", primary = { emptyList() }, fallback = { emptyList() }
        )
        assertEquals(AudiobookLoadResult.Empty, empty)
    }

    @Test
    fun durationFilterKeepsEverythingWhenNothingIsLongEnough() = runBlocking {
        val shorts = listOf(book("s1", 0), book("s2", 300))
        assertEquals(shorts, SearchDiscoveryCatalog.preferLongAudiobooks(shorts))
        val mixed = listOf(book("s1", 300), book("l1", 4000))
        assertEquals(listOf("l1"), SearchDiscoveryCatalog.preferLongAudiobooks(mixed).map { it.videoId })
    }

    @Test
    fun primarySuccessSkipsFallbackAndIsCached() = runBlocking {
        var primaryCalls = 0
        var fallbackCalls = 0
        val p: suspend (String) -> List<SearchResult> = { primaryCalls++; listOf(book("c", 5000)) }
        val f: suspend (String) -> List<SearchResult> = { fallbackCalls++; emptyList() }
        SearchDiscoveryCatalog.loadAudiobookShelf("q5", primary = p, fallback = f)
        SearchDiscoveryCatalog.loadAudiobookShelf("q5", primary = p, fallback = f)
        assertEquals(1, primaryCalls)
        assertEquals(0, fallbackCalls)
    }
}
