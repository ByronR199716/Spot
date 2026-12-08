package com.marco.nuvox.desktop

import com.marco.nuvox.data.JsonFileKeyValueStore
import java.nio.file.Files
import java.nio.file.Path
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DesktopFactoryResetTest {
    @get:Rule val temp = TemporaryFolder()

    private fun write(path: Path, text: String = "fixture"): Path {
        Files.createDirectories(path.parent)
        return Files.writeString(path, text)
    }

    @Test
    fun resetClearsProfileAndCacheButKeepsMediaAndItsIndexesByDefault() {
        val root = temp.newFolder("profile").toPath()
        val cache = temp.newFolder("cache").toPath()
        val removed = listOf("session.json", "session.json.tmp", "cookies.txt", "desktop_theme.txt", "play_stats.json",
            "datastore/desktop_layout.json", "datastore/desktop_audio.json", "datastore/audio_history.preferences_pb",
            "logs/desktop.log").map { write(root.resolve(it)) }
        write(cache.resolve("translation.json"))
        val media = write(root.resolve("downloads/video.m4a"))
        val audioIndex = write(root.resolve("datastore/downloads_prefs.preferences_pb"))
        val tubeIndex = root.resolve("datastore/tube_library.json")
        JsonFileKeyValueStore(tubeIndex.toFile()).edit {
            putString("desktop_downloads", "saved")
            putString("history", "old")
            putString("watch_later", "old")
        }
        val userExport = write(root.resolve("mi-biblioteca.json"))

        val result = resetDesktopData(root, cache, includeDownloads = false)

        assertEquals(DesktopResetResult(0, true), result)
        assertTrue(removed.all { Files.notExists(it) })
        assertTrue(Files.notExists(cache))
        assertTrue(Files.exists(media))
        assertTrue(Files.exists(audioIndex))
        assertTrue(Files.exists(userExport))
        assertEquals(mapOf("desktop_downloads" to "saved"), JsonFileKeyValueStore(tubeIndex.toFile()).getAllStrings())
    }

    @Test
    fun optionalCleanupDeletesOnlyRegisteredMediaInManagedFolders() {
        val root = temp.newFolder("profile").toPath()
        val cache = temp.newFolder("cache").toPath()
        val custom = temp.newFolder("custom").toPath()
        val audio = write(root.resolve("downloads/audio.m4a"))
        val video = write(custom.resolve("Tube/video.mp4"))
        val unrelated = write(custom.resolve("manual.mp4"))
        val audioIndex = write(root.resolve("datastore/downloads_prefs.preferences_pb"))
        val tubeIndex = write(root.resolve("datastore/tube_library.json"))
        val prefs = root.resolve("datastore/desktop_playback.json")
        JsonFileKeyValueStore(prefs.toFile()).edit { putString("downloadFolder", custom.toString()) }

        val result = resetDesktopData(root, cache, true,
            listOf(DesktopResetDownload("audio", audio.toString()), DesktopResetDownload("video", video.toString())))

        assertEquals(DesktopResetResult(0, false), result)
        assertTrue(listOf(audio, video, audioIndex, tubeIndex, prefs).all { Files.notExists(it) })
        assertTrue(Files.exists(unrelated))
    }

    @Test
    fun rejectsOutOfScopeAndMismatchedDownloadsAndKeepsTheirIndex() {
        val root = temp.newFolder("profile").toPath()
        val cache = temp.newFolder("cache").toPath()
        val outside = write(temp.root.toPath().resolve("outside/other.m4a"))
        val mismatched = write(root.resolve("downloads/personal.mp4"))
        val index = write(root.resolve("datastore/downloads_prefs.preferences_pb"))
        val session = write(root.resolve("session.json"))

        val result = resetDesktopData(root, cache, true,
            listOf(DesktopResetDownload("other", outside.toString()), DesktopResetDownload("video", mismatched.toString())))

        assertEquals(DesktopResetResult(2, true), result)
        assertTrue(listOf(outside, mismatched, index).all { Files.exists(it) })
        assertTrue(Files.notExists(session))
    }
}
