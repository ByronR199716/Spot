package com.marco.nuvox.data

import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Test

class YouTubePlaylistImporterTest {
    private val song = SearchResult("video", "Tema", "", 0, "", "", "", "")
    private val imported = YouTubePlaylistImport("Playlist", listOf(song), false)

    @Test
    fun fallsBackToNewPipeWhenBrowseIsEmpty() = runBlocking {
        val result = YouTubePlaylistImporter.importPlaylist(
            "VLPLexample",
            loadBrowse = { id ->
                assertEquals("VLPLexample", id)
                AlbumOrPlaylistDetails(null, emptyList(), paginationIncomplete = true)
            },
            loadNewPipe = { url ->
                assertEquals("https://www.youtube.com/playlist?list=PLexample", url)
                imported
            }
        )
        assertSame(imported, result)
    }

    @Test
    fun fallsBackToNewPipeWhenBrowseThrows() = runBlocking {
        val result = YouTubePlaylistImporter.importPlaylist(
            "VLPLexample",
            loadBrowse = { throw IOException("browse failed") },
            loadNewPipe = { imported }
        )
        assertSame(imported, result)
    }

    @Test
    fun keepsBothCausesWhenTheFallbackAlsoFails() {
        val browseFailure = IOException("browse failed")
        val newPipeFailure = IOException("NewPipe failed")
        val actual = assertThrows(IOException::class.java) {
            runBlocking {
                YouTubePlaylistImporter.importPlaylist(
                    "VLPLexample",
                    loadBrowse = { throw browseFailure },
                    loadNewPipe = { throw newPipeFailure }
                )
            }
        }
        assertSame(newPipeFailure, actual)
        assertEquals(listOf(browseFailure), actual.suppressed.toList())
    }

    @Test
    fun doesNotRunFallbackAfterSuccessfulBrowse() = runBlocking {
        val result = YouTubePlaylistImporter.importPlaylist(
            "VLPLexample",
            loadBrowse = { AlbumOrPlaylistDetails(null, listOf(song)) },
            loadNewPipe = { error("Unexpected NewPipe fallback") }
        )
        assertEquals(listOf(song), result.songs)
    }

    @Test
    fun propagatesCancellationWithoutTryingNewPipe() {
        assertThrows(CancellationException::class.java) {
            runBlocking {
                YouTubePlaylistImporter.importPlaylist(
                    "VLPLexample",
                    loadBrowse = { throw CancellationException("Import cancelled") },
                    loadNewPipe = { error("Unexpected NewPipe fallback") }
                )
            }
        }
    }
}
