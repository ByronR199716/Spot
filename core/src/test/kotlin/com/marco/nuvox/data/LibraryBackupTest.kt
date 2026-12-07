package com.marco.nuvox.data

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.ClassRule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class LibraryBackupTest {
    companion object {
        @ClassRule @JvmField val files = TemporaryFolder()
    }

    private val legacyFavorite = FavoriteSong("legacy-favorite", "Tema", "Artista", "", 10)
    private val legacyPlaylist = Playlist("legacy-list", "Lista", listOf(legacyFavorite), 15)
    private val podcast = FollowedPodcast("legacy-podcast", "Programa", "", "", 15)

    @Test fun localEditsPreserveImportedPlaylistsAndUseIdsForIdenticalNames() = runBlocking {
        val folder = files.root
        val name = java.util.UUID.randomUUID().toString()
        val importedSong = FavoriteSong("imported-track", "Tema importado", "Artista", "", 10)
        PlaylistsStore.saveNewPlaylist(folder, name, listOf(importedSong, importedSong))
        val imported = PlaylistsStore.getPlaylists(folder).first().first()
        PlaylistsStore.createPlaylist(folder, "  $name  ")
        val created = PlaylistsStore.getPlaylists(folder).first().first()
        try {
            assertEquals(name, created.name)
            assertTrue(created.songs.isEmpty())
            assertEquals(1, PlaylistsStore.addSongsToPlaylist(folder, created.id, listOf(legacyFavorite, legacyFavorite)))
            assertEquals(0, PlaylistsStore.addSongsToPlaylist(folder, created.id, listOf(legacyFavorite)))
            PlaylistsStore.renamePlaylist(folder, created.id, "  Renombrada  ")
            val renamed = PlaylistsStore.getPlaylists(folder).first().first()
            assertEquals(created.copy(name = "Renombrada", songs = listOf(legacyFavorite)), renamed)
            assertTrue(runCatching { PlaylistsStore.renamePlaylist(folder, created.id, "   ") }.exceptionOrNull() is IllegalArgumentException)
            assertTrue(runCatching { PlaylistsStore.createPlaylist(folder, "   ") }.exceptionOrNull() is IllegalArgumentException)
            PlaylistsStore.removeSongFromPlaylist(folder, created.id, legacyFavorite.videoId)
            assertTrue(PlaylistsStore.getPlaylists(folder).first().first().songs.isEmpty())
            PlaylistsStore.deletePlaylist(folder, created.id)
            assertEquals(imported, PlaylistsStore.getPlaylists(folder).first().first())
            assertEquals(listOf(importedSong, importedSong), imported.songs)
        } finally {
            PlaylistsStore.deletePlaylist(folder, created.id)
            PlaylistsStore.deletePlaylist(folder, imported.id)
        }
    }

    private fun androidBackup(favorites: String = Json.encodeToString(listOf(legacyFavorite))): String =
        JsonObject(mapOf(
            "app" to JsonPrimitive("Nuvox"),
            "version" to JsonPrimitive(1),
            "exportedAt" to JsonPrimitive(20),
            "artists_raw" to JsonPrimitive("[]"),
            "favorites_raw" to JsonPrimitive(favorites),
            "playlists_raw" to JsonPrimitive(Json.encodeToString(listOf(legacyPlaylist, legacyPlaylist))),
            "recents_raw" to JsonPrimitive("[]"),
            "podcasts_raw" to JsonPrimitive(Json.encodeToString(listOf(podcast)))
        )).toString()

    @Test fun bothLegacyFormatsImportAndTheSharedExportPreservesPodcasts() = runBlocking {
        val folder = files.root
        val downloads = File(folder, "downloads").apply { mkdirs() }
        val desktopFavorite = FavoriteSong("desktop-favorite", "Otro tema", "Artista", "", 20)
        val desktopFavorites = Json.encodeToString(listOf(desktopFavorite))
        val oldDesktop = """{"exportedAt":20,"followedArtists":[],"favorites":$desktopFavorites,"playlists":[],"recents":[],"downloads":[]}"""
        assertEquals(1, LibraryBackup.decodeBackup(oldDesktop).exportVersion)
        val fromDesktop = LibraryBackup.importLibrary(folder, oldDesktop, downloads) as LibraryImportResult.Success
        assertEquals(1, fromDesktop.favoritesImported)
        val first = LibraryBackup.importLibrary(folder, androidBackup(), downloads) as LibraryImportResult.Success
        assertEquals(1, first.favoritesImported)
        assertEquals(1, first.playlistsImported)
        assertEquals(1, first.podcastsImported)
        assertTrue(first.failedSections.isEmpty())

        val exported = LibraryBackup.exportLibrary(folder)
        val copied = LibraryBackup.decodeBackup(exported)
        assertEquals(2, copied.exportVersion)
        assertEquals(listOf(podcast), copied.podcasts)
        assertTrue(copied.favorites.contains(legacyFavorite))
        assertTrue(copied.favorites.contains(desktopFavorite))
        assertTrue(copied.playlists.contains(legacyPlaylist))
        val repeated = LibraryBackup.importLibrary(folder, exported, downloads) as LibraryImportResult.Success
        assertEquals(0, repeated.favoritesImported)
        assertEquals(0, repeated.playlistsImported)
        assertEquals(0, repeated.podcastsImported)
    }

    @Test fun malformedLegacySectionRejectsTheWholeBackupBeforeWriting() = runBlocking {
        val folder = files.root
        val before = PlaylistsStore.getPlaylists(folder).first()
        val invalid = LibraryBackup.importLibrary(folder, androidBackup("{}"), folder)
        assertTrue(invalid is LibraryImportResult.Error)
        assertEquals(before, PlaylistsStore.getPlaylists(folder).first())
    }

    @Test fun variantsCoexistAndAnImportedPathCannotEscapeTheDownloadsDirectory() = runBlocking {
        val folder = files.root
        val downloads = files.newFolder()
        val audio = File(downloads, "track.m4a").apply { writeText("audio") }
        val video = File(downloads, "track.mp4").apply { writeText("video") }
        val external = files.newFile().apply { writeText("outside") }
        val oldRecord = DownloadedSong("variant-track", "Tema", "Artista", "", audio.path, 10)
        val videoRecord = oldRecord.copy(localPath = video.path, isVideo = true)
        DownloadsStore.addDownload(folder, oldRecord)
        DownloadsStore.addDownload(folder, videoRecord)
        val records = DownloadsStore.getDownloads(folder).first().filter { it.videoId == oldRecord.videoId }
        assertEquals(setOf(audio.path, video.path), records.map { it.localPath }.toSet())

        val escaped = oldRecord.copy(videoId = "outside", localPath = external.path)
        val export = LibraryExport(2, 20, emptyList(), emptyList(), emptyList(), emptyList(), listOf(escaped))
        val result = LibraryBackup.importLibrary(folder, Json.encodeToString(export), downloads) as LibraryImportResult.Success
        assertEquals(1, result.downloadsSkipped)
        assertFalse(DownloadsStore.getDownloads(folder).first().any { it.videoId == escaped.videoId })
        assertTrue(external.isFile)

        assertTrue(DownloadsStore.deleteDownloadedFile(folder, videoRecord))
        assertTrue(audio.isFile)
        assertEquals(listOf(oldRecord), DownloadsStore.getDownloads(folder).first().filter { it.videoId == oldRecord.videoId })
    }
}
