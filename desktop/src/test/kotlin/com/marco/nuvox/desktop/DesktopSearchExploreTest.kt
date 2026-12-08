package com.marco.nuvox.desktop

import com.marco.nuvox.data.JsonFileKeyValueStore
import com.marco.nuvox.data.SearchDiscoveryCatalog
import com.marco.nuvox.data.SearchResult
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.awt.event.KeyEvent.VK_SPACE
import java.io.IOException
import java.nio.file.Files

class DesktopSearchExploreTest {
    @get:Rule val temp = TemporaryFolder()

    @After
    fun cleanCache() {
        DesktopDiscoveryCache.clear()
        SearchDiscoveryCatalog.clearAudiobookCache()
        SearchDiscoveryCatalog.audiobookDiagnosticLogger = null
    }

    @Test
    fun searchResultMapsCompletelyToDesktopSong() {
        val populated = SearchResult(
            videoId = "vid-001",
            title = "Música Ligera",
            artist = "Soda Stereo",
            duration = 212,
            thumbnail = "https://img.example/cover.jpg",
            views = "1.2M",
            durationText = "3:32",
            publishedTime = "1990"
        )
        val song = populated.toDesktopSong()
        assertEquals("vid-001", song.videoId)
        assertEquals("Música Ligera", song.title)
        assertEquals("Soda Stereo", song.artist)
        assertEquals("https://img.example/cover.jpg", song.thumbnail)
        assertEquals(212, song.durationSec)
        assertEquals("3:32", song.durationText)
        assertEquals("1990", song.publishedText)

        val fav = song.toFav?.invoke()
        assertNotNull(fav)
        assertEquals("vid-001", fav!!.videoId)
        assertEquals("Música Ligera", fav.title)
        assertEquals("Soda Stereo", fav.artist)
        assertEquals("https://img.example/cover.jpg", fav.thumbnail)

        val minimal = SearchResult(
            videoId = "vid-002",
            title = "Tiny Desk Session",
            artist = "Nathy Peluso",
            duration = 945,
            thumbnail = "",
            views = "",
            durationText = "",
            publishedTime = ""
        ).toDesktopSong()
        assertNull(minimal.durationText)
        assertNull(minimal.publishedText)
    }

    @Test
    fun discoveryCacheLoadsStoresAndClearsState() = runBlocking {
        val cover = DesktopDiscoveryCache.loadCover("hub:podcasts") { "https://img.example/pod.png" }
        assertEquals("https://img.example/pod.png", cover)
        assertEquals("https://img.example/pod.png", DesktopDiscoveryCache.getCover("hub:podcasts"))

        DesktopDiscoveryCache.audiobookCategories["ficcion"] = SearchDiscoveryCatalog.AudiobookCategoryCatalog(
            featured = emptyList(),
            recommended = emptyList(),
            all = emptyList()
        )
        assertTrue(DesktopDiscoveryCache.audiobookCategories.containsKey("ficcion"))

        DesktopDiscoveryCache.clear()
        assertNull(DesktopDiscoveryCache.getCover("hub:podcasts"))
        assertTrue(DesktopDiscoveryCache.audiobookCategories.isEmpty())
        assertTrue(DesktopDiscoveryCache.cachedMoodSections().isEmpty())
    }

    @Test
    fun shortcutsAndFactoryResetRemainIntactAfterSearchExplorePort() {
        assertEquals(14, DesktopShortcut.entries.size)
        val searchChord = DesktopShortcut.SEARCH.default
        assertEquals(DesktopKeyChord(VK_SPACE, ctrl = true), searchChord)

        val bindings = DesktopShortcutBindings(JsonFileKeyValueStore(temp.root.resolve("shortcuts.json")))
        assertEquals(DesktopShortcut.SEARCH, bindings.actionFor(searchChord))

        val profile = temp.newFolder("profile").toPath()
        val cache = temp.newFolder("cache").toPath()
        val layoutStore = profile.resolve("datastore/desktop_layout.json")
        Files.createDirectories(layoutStore.parent)
        Files.writeString(layoutStore, """{"uiScale":125}""")

        val reset = resetDesktopData(profile, cache, includeDownloads = false)
        assertEquals(DesktopResetResult(0, true), reset)
        assertTrue(Files.notExists(layoutStore))
    }

    @Test
    fun audiobookShelfEmptyOrErrorWritesSingleUtf8LineToDesktopDiagnosticLog() = runBlocking {
        val logFile = temp.newFolder("logs").toPath().resolve("desktop.log").toFile()
        SearchDiscoveryCatalog.audiobookDiagnosticLogger = { message ->
            recordDesktopDiagnostic(message, file = logFile)
        }

        val result = SearchDiscoveryCatalog.loadAudiobookShelf(
            query = "audiolibro completo español voz humana",
            forceRefresh = true,
            primary = { throw IOException("falló conexión") },
            fallback = { emptyList() },
            youtubeFallback = { emptyList() }
        )

        assertTrue(result is SearchDiscoveryCatalog.AudiobookLoadResult.Error)
        val lines = logFile.readLines(Charsets.UTF_8)
        assertEquals(1, lines.size)
        assertTrue(lines.single().contains("audiolibro completo español voz humana"))
        assertTrue(lines.single().contains("YTMusicApi.searchAudiobookVideos"))
        assertTrue(lines.single().contains("falló conexión"))
    }
}
