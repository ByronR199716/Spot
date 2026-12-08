package com.marco.nuvox.data

import com.marco.nuvox.data.SearchDiscoveryCatalog.AudiobookLoadResult
import com.marco.nuvoxtube.TubeVideo
import com.marco.nuvoxtube.toSearchResult
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
    fun setUp() {
        SearchDiscoveryCatalog.clearAudiobookCache()
        SearchDiscoveryCatalog.audiobookDiagnosticLogger = null
    }

    @After
    fun tearDown() {
        SearchDiscoveryCatalog.clearAudiobookCache()
        SearchDiscoveryCatalog.audiobookDiagnosticLogger = null
    }

    @Test
    fun fallsBackToSecondarySourceWhenPrimaryIsEmpty() = runBlocking {
        var youtubeCalls = 0
        val r = SearchDiscoveryCatalog.loadAudiobookShelf(
            "q1",
            primary = { emptyList() },
            fallback = { listOf(book("a", 3600)) },
            youtubeFallback = { youtubeCalls++; emptyList() }
        )
        assertEquals(listOf("a"), (r as AudiobookLoadResult.Success).items.map { it.videoId })
        assertEquals(0, youtubeCalls)
    }

    @Test
    fun fallsBackToSecondarySourceWhenPrimaryThrows() = runBlocking {
        var youtubeCalls = 0
        val r = SearchDiscoveryCatalog.loadAudiobookShelf(
            "q2",
            primary = { throw IOException("boom") },
            fallback = { listOf(book("b", 3600)) },
            youtubeFallback = { youtubeCalls++; emptyList() }
        )
        assertTrue(r is AudiobookLoadResult.Success)
        assertEquals(0, youtubeCalls)
    }

    @Test
    fun fallsBackToYouTubeSearchWhenPrimaryAndSongsAreEmpty() = runBlocking {
        val logged = mutableListOf<String>()
        SearchDiscoveryCatalog.audiobookDiagnosticLogger = { logged += it }
        val tubeResults = listOf(
            TubeVideo(
                id = "yt-book-1",
                title = "El Aleph - Audiolibro Completo",
                channel = "Lecturas Clásicas",
                thumbnail = "https://i.ytimg.com/vi/yt-book-1/hqdefault.jpg",
                views = "50 mil vistas",
                published = "hace 2 años",
                durationText = "2:15:00",
                durationSeconds = 8100
            ),
            TubeVideo(
                id = "yt-short-1",
                title = "Resumen breve",
                channel = "Canal",
                thumbnail = "https://i.ytimg.com/vi/yt-short-1/hqdefault.jpg",
                durationSeconds = 180
            )
        )
        val r = SearchDiscoveryCatalog.loadAudiobookShelf(
            "audiolibro borges español",
            primary = { emptyList() },
            fallback = { emptyList() },
            youtubeFallback = { tubeResults.map { v -> v.toSearchResult() } }
        )
        val items = (r as AudiobookLoadResult.Success).items
        assertEquals(listOf("yt-book-1"), items.map { it.videoId })
        assertEquals("El Aleph - Audiolibro Completo", items.first().title)
        assertEquals("Lecturas Clásicas", items.first().artist)
        assertEquals(8100, items.first().duration)
        assertEquals("2:15:00", items.first().durationText)
        assertEquals("50 mil vistas", items.first().views)
        assertEquals("hace 2 años", items.first().publishedTime)
        assertTrue(logged.isEmpty())
    }

    @Test
    fun fallsBackToYouTubeSearchWhenPrimaryAndSongsFail() = runBlocking {
        val logged = mutableListOf<String>()
        SearchDiscoveryCatalog.audiobookDiagnosticLogger = { logged += it }
        val r = SearchDiscoveryCatalog.loadAudiobookShelf(
            "audiolibro completo español",
            primary = { throw IOException("400 Bad Request") },
            fallback = { throw IOException("songs failed") },
            youtubeFallback = {
                listOf(
                    TubeVideo(
                        id = "yt-book-2",
                        title = "Cien años de soledad",
                        channel = "",
                        thumbnail = "https://i.ytimg.com/vi/yt-book-2/hqdefault.jpg",
                        durationSeconds = 5400
                    ).toSearchResult()
                )
            }
        )
        val items = (r as AudiobookLoadResult.Success).items
        assertEquals(listOf("yt-book-2"), items.map { it.videoId })
        assertEquals("YouTube", items.first().artist)
        assertEquals("1:30:00", items.first().durationText)
        assertTrue(logged.isEmpty())
    }

    @Test
    fun returnsErrorWhenAnySourceFailsAndEmptyWhenAllAreEmpty() = runBlocking {
        val errPrimary = SearchDiscoveryCatalog.loadAudiobookShelf(
            "q3",
            primary = { throw IOException("x") },
            fallback = { emptyList() },
            youtubeFallback = { emptyList() }
        )
        assertTrue(errPrimary is AudiobookLoadResult.Error)

        val errYoutube = SearchDiscoveryCatalog.loadAudiobookShelf(
            "q3b",
            primary = { emptyList() },
            fallback = { emptyList() },
            youtubeFallback = { throw IOException("yt down") }
        )
        assertTrue(errYoutube is AudiobookLoadResult.Error)

        val empty = SearchDiscoveryCatalog.loadAudiobookShelf(
            "q4",
            primary = { emptyList() },
            fallback = { emptyList() },
            youtubeFallback = { emptyList() }
        )
        assertEquals(AudiobookLoadResult.Empty, empty)
    }

    @Test
    fun logsDiagnosticWithQuerySourceAndErrorOrRawCountOnEmptyOrError() = runBlocking {
        val logged = mutableListOf<String>()
        SearchDiscoveryCatalog.audiobookDiagnosticLogger = { logged += it }

        val empty = SearchDiscoveryCatalog.loadAudiobookShelf(
            "audiolibro historia español",
            primary = { emptyList() },
            fallback = { emptyList() },
            youtubeFallback = { emptyList() }
        )
        assertEquals(AudiobookLoadResult.Empty, empty)
        assertEquals(1, logged.size)
        val emptyLine = logged.single()
        assertFalse(emptyLine.contains('\n'))
        assertTrue(emptyLine.contains("audiolibro historia español"))
        assertTrue(emptyLine.contains("YTMusicApi.searchAudiobookVideos"))
        assertTrue(emptyLine.contains("YTMusicApi.searchSongs"))
        assertTrue(emptyLine.contains("YouTubeSearchApi.searchVideos"))
        assertTrue(emptyLine.contains("raw=0"))

        logged.clear()
        val blankIdItem = book("", 3600)
        val error = SearchDiscoveryCatalog.loadAudiobookShelf(
            "audiolibro ciencia ficcion",
            primary = { throw IOException("HTTP 400\nbad json") },
            fallback = { listOf(blankIdItem) },
            youtubeFallback = { throw IllegalStateException("extractor unavailable") }
        )
        assertTrue(error is AudiobookLoadResult.Error)
        assertEquals(1, logged.size)
        val errLine = logged.single()
        assertFalse(errLine.contains('\n'))
        assertTrue(errLine.contains("audiolibro ciencia ficcion"))
        assertTrue(errLine.contains("YTMusicApi.searchAudiobookVideos"))
        assertTrue(errLine.contains("IOException: HTTP 400 bad json"))
        assertTrue(errLine.contains("YTMusicApi.searchSongs (raw=1)"))
        assertTrue(errLine.contains("YouTubeSearchApi.searchVideos"))
        assertTrue(errLine.contains("IllegalStateException: extractor unavailable"))
    }

    @Test
    fun durationFilterKeepsEverythingWhenNothingIsLongEnough() = runBlocking {
        val shorts = listOf(book("s1", 0), book("s2", 300))
        assertEquals(shorts, SearchDiscoveryCatalog.preferLongAudiobooks(shorts))
        val mixed = listOf(book("s1", 300), book("l1", 4000))
        assertEquals(listOf("l1"), SearchDiscoveryCatalog.preferLongAudiobooks(mixed).map { it.videoId })
    }

    @Test
    fun primarySuccessSkipsFallbacksAndIsCached() = runBlocking {
        var primaryCalls = 0
        var fallbackCalls = 0
        var youtubeCalls = 0
        val p: suspend (String) -> List<SearchResult> = { primaryCalls++; listOf(book("c", 5000)) }
        val f: suspend (String) -> List<SearchResult> = { fallbackCalls++; emptyList() }
        val yt: suspend (String) -> List<SearchResult> = { youtubeCalls++; emptyList() }
        SearchDiscoveryCatalog.loadAudiobookShelf("q5", primary = p, fallback = f, youtubeFallback = yt)
        SearchDiscoveryCatalog.loadAudiobookShelf("q5", primary = p, fallback = f, youtubeFallback = yt)
        assertEquals(1, primaryCalls)
        assertEquals(0, fallbackCalls)
        assertEquals(0, youtubeCalls)
    }
}
