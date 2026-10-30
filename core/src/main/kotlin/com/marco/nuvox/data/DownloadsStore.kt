package com.marco.nuvox.data

import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class DownloadedSong(
    val videoId: String,
    val title: String,
    val artist: String,
    val thumbnail: String,
    val localPath: String,
    val downloadedAt: Long,
    val isVideo: Boolean = false
)

object DownloadsStore {
    private val DOWNLOADED_SONGS_KEY = stringPreferencesKey("downloaded_songs")

    private val jsonParser = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private fun ds(context: Any) = NuvoxDataStores.get(context, "downloads_prefs")

    fun getDownloads(context: Any): Flow<List<DownloadedSong>> {
        return ds(context).data.map { preferences ->
            val jsonString = preferences[DOWNLOADED_SONGS_KEY] ?: "[]"
            try {
                jsonParser.decodeFromString<List<DownloadedSong>>(jsonString)
            } catch (e: Exception) {
                emptyList()
            }
        }
    }

    suspend fun addDownload(context: Any, song: DownloadedSong) {
        ds(context).edit { preferences ->
            val jsonString = preferences[DOWNLOADED_SONGS_KEY] ?: "[]"
            val currentList = try {
                jsonParser.decodeFromString<List<DownloadedSong>>(jsonString).toMutableList()
            } catch (e: Exception) {
                mutableListOf()
            }

            currentList.removeAll { it.videoId == song.videoId }
            currentList.add(0, song)

            preferences[DOWNLOADED_SONGS_KEY] = jsonParser.encodeToString(currentList)
        }
    }

    suspend fun removeDownload(context: Any, videoId: String) {
        ds(context).edit { preferences ->
            val jsonString = preferences[DOWNLOADED_SONGS_KEY] ?: "[]"
            val currentList = try {
                jsonParser.decodeFromString<List<DownloadedSong>>(jsonString).toMutableList()
            } catch (e: Exception) {
                mutableListOf()
            }

            currentList.removeAll { it.videoId == videoId }
            preferences[DOWNLOADED_SONGS_KEY] = jsonParser.encodeToString(currentList)
        }
    }
}