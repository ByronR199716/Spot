package com.marco.nuvoxtube

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TubeLibraryWatchLaterTest {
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
