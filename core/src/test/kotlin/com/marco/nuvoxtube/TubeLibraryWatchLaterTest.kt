package com.marco.nuvoxtube

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TubeLibraryWatchLaterTest {
    @Test
    fun accountMergesRetainFullLocalListsAndDeduplicateRepeatedSyncs() {
        val stored = mutableMapOf<String, String?>()
        val library = TubeLibrary(stored::get) { key, value -> stored[key] = value }
        val local = (1..100).map { TubeVideo("local-$it", "Local", "Canal", "") }
        val remote = TubeVideo("remote", "Remoto", "Otro canal", "")
        local.forEach {
            library.toggleLike(it)
            library.toggleWatchLater(it)
            library.recordHistory(it)
        }
        val expectedLikes = library.likedVideos() + remote
        val expectedLater = library.watchLater() + remote
        val expectedHistory = library.history() + remote
        repeat(2) {
            val imported = listOf(local.last(), remote, remote)
            library.mergeLikedVideos(imported)
            library.mergeWatchLater(imported)
            library.mergeHistory(imported)
        }
        assertEquals(expectedLikes, library.likedVideos())
        assertEquals(expectedLater, library.watchLater())
        assertEquals(expectedHistory, library.history())
    }

    @Test
    fun savesAcrossInstancesAndRemovesByIdWithoutChangingLikes() {
        val stored = mutableMapOf<String, String?>()
        fun library() = TubeLibrary(stored::get) { key, value -> stored[key] = value }
        val short = TubeVideo("short-id", "Título", "Canal", "")

        library().toggleLike(short)
        assertTrue(library().watchLater().isEmpty())
        library().toggleWatchLater(short)
        assertEquals(listOf(short), library().watchLater())
        library().toggleWatchLater(short.copy(title = "Nuevo título"))
        assertTrue(library().watchLater().isEmpty())
        assertEquals(listOf(short), library().likedVideos())
    }
}
