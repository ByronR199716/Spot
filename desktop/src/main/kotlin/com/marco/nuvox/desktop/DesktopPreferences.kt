package com.marco.nuvox.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.marco.nuvox.data.KeyValueStores
import com.marco.nuvox.player.AudioQuality
import java.io.File
import java.io.IOException

internal object DesktopPreferences {
    private val store by lazy { KeyValueStores.get(dataDir, "desktop_playback") }

    val videoHeights = listOf(0, 1080, 720, 480, 360)
    val lyricsOffsets = listOf(-1000L, -500L, 0L, 350L, 500L, 1000L)
    val defaultAudioDownloads: File get() = File(dataDir.parentFile, "downloads")

    var audioQuality by mutableStateOf(
        AudioQuality.entries.firstOrNull { it.name == store.getString("audioQuality") } ?: AudioQuality.HIGH
    )
        private set
    var maxVideoHeight by mutableStateOf(store.getString("videoHeight")?.toIntOrNull()?.takeIf { it in videoHeights } ?: 0)
        private set
    var hardwareDecoding by mutableStateOf(store.getBoolean("hardwareDecoding", true))
        private set
    var miniPlayerOnMinimize by mutableStateOf(store.getBoolean("miniPlayerOnMinimize", true))
        private set
    var lyricsOffsetMs by mutableStateOf(store.getString("lyricsOffsetMs")?.toLongOrNull()?.takeIf { it in lyricsOffsets } ?: 0L)
        private set
    private var downloadFolder by mutableStateOf(store.getString("downloadFolder")?.takeIf(String::isNotBlank)?.let(::File))

    val audioDownloads: File get() = downloadFolder ?: defaultAudioDownloads
    val videoDownloads: File get() = File(downloadFolder ?: dataDir.parentFile, "Tube")

    fun updateAudioQuality(value: AudioQuality) {
        store.edit { putString("audioQuality", value.name) }
        audioQuality = value
    }

    fun updateVideoHeight(value: Int) {
        store.edit { putString("videoHeight", value.toString()) }
        maxVideoHeight = value
    }

    fun updateHardwareDecoding(value: Boolean) {
        store.edit { putBoolean("hardwareDecoding", value) }
        hardwareDecoding = value
    }

    fun updateMiniPlayerOnMinimize(value: Boolean) {
        store.edit { putBoolean("miniPlayerOnMinimize", value) }
        miniPlayerOnMinimize = value
    }

    fun updateLyricsOffset(value: Long) {
        store.edit { putString("lyricsOffsetMs", value.toString()) }
        lyricsOffsetMs = value
    }

    fun updateDownloadFolder(folder: File?) {
        val selected = folder?.canonicalFile
        if (selected != null && (!selected.isDirectory || !selected.canWrite())) {
            throw IOException("Elige una carpeta con permiso de escritura.")
        }
        store.edit {
            if (selected == null) remove("downloadFolder") else putString("downloadFolder", selected.path)
        }
        downloadFolder = selected
    }
}
