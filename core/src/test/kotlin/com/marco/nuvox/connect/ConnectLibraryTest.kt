package com.marco.nuvox.connect

import com.marco.nuvox.data.FavoriteSong
import com.marco.nuvox.data.FavoritesStore
import com.marco.nuvox.data.Playlist
import com.marco.nuvox.data.PlaylistsStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ConnectLibraryTest {
    @get:Rule val files = TemporaryFolder()

    @Test fun existingLocalDataStoreEntriesSurviveRepeatedSync(): Unit = runBlocking {
        val local = files.newFolder()
        val a = FavoriteSong("AAAAAAAAAAA", "Título local", "", "", 1)
        val b = FavoriteSong("BBBBBBBBBBB", "Tema nuevo", "", "", 3)
        val legacy = FavoriteSong("local:track", "Solo local", "", "", 2)
        FavoritesStore.toggleFavorite(local, a)
        FavoritesStore.toggleFavorite(local, legacy)
        PlaylistsStore.restorePlaylists(local, listOf(Playlist("mix", "Nombre local", listOf(a, legacy), 1)))
        val library = ConnectLibraryStore(local)
        assertEquals(listOf(a.videoId), library.read()?.favorites?.map(FavoriteSong::videoId))
        val incoming = ConnectLibrary(listOf(a.copy(title = "Remoto"), b, b), listOf(
            Playlist("mix", "Nombre remoto", listOf(a.copy(title = "Remoto"), b, b), 3),
            Playlist("other", "Nombre local", emptyList(), 3)
        ))
        repeat(2) { library.merge(incoming) }
        val favorites = FavoritesStore.getFavorites(local).first()
        assertEquals(setOf(a.videoId, b.videoId, legacy.videoId), favorites.map(FavoriteSong::videoId).toSet())
        assertEquals(a, favorites.single { it.videoId == a.videoId })
        val playlists = PlaylistsStore.getPlaylists(local).first()
        assertEquals(listOf("mix", "other"), playlists.map(Playlist::id))
        assertEquals("Nombre local", playlists.first().name)
        assertEquals(listOf(a, legacy), playlists.first().songs.take(2))
        assertEquals(b.videoId, playlists.first().songs.last().videoId)
    }

    @Test fun rejectsOversizedOrMalformedLibraryAndRestrictsArtwork() {
        val track = ConnectTrack("AAAAAAAAAAA", "Tema", "Autor", "https://i.ytimg.com@192.168.0.1/s.png")
        assertEquals("https://i.ytimg.com/vi/AAAAAAAAAAA/hqdefault.jpg", track.safe().artwork)
        assertFalse(ConnectTrack("file:///private/music.mp3", "", "").portable)
        val playlists = List(81) { Playlist("list-$it", "Nombre", emptyList(), 1) }
        assertNull(ConnectLibrary(emptyList(), playlists).validated())
        assertNull(ConnectLibrary(emptyList(), listOf(Playlist("../x", "Nombre", emptyList(), 1))).validated())
    }
}
