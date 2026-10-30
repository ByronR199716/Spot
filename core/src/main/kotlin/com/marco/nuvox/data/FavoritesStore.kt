package com.marco.nuvox.data

import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

// 1. El modelo de datos para tu biblioteca
@Serializable
data class FavoriteSong(
    val videoId: String,
    val title: String,
    val artist: String,
    val thumbnail: String,
    val addedAt: Long
)

// Función para transformarlo y poder reproducirlo
fun FavoriteSong.toSearchResult() = SearchResult(
    videoId = videoId,
    title = title,
    artist = artist,
    thumbnail = thumbnail,
    duration = 0,
    durationText = "",
    publishedTime = "",
    views = ""
)

// Convierte un resultado de búsqueda en FavoriteSong para poder guardarlo
fun SearchResult.toFavoriteSong() = FavoriteSong(
    videoId = videoId,
    title = title,
    artist = artist,
    thumbnail = thumbnail,
    addedAt = System.currentTimeMillis()
)

// 2. Creación del archivo físico de DataStore

// 3. El gestor que lee y guarda las canciones
object FavoritesStore {
    private fun ds(context: Any) = NuvoxDataStores.get(context, "nuvox_favorites")

    private val FAVORITES_KEY = stringPreferencesKey("favorites_list")

    fun getFavorites(context: Any): Flow<List<FavoriteSong>> {
        return ds(context).data.map { preferences ->
            val jsonString = preferences[FAVORITES_KEY] ?: "[]"
            try {
                Json.decodeFromString<List<FavoriteSong>>(jsonString)
            } catch (e: Exception) {
                emptyList()
            }
        }
    }

    suspend fun toggleFavorite(context: Any, song: FavoriteSong) {
        ds(context).edit { preferences ->
            val currentJson = preferences[FAVORITES_KEY] ?: "[]"
            val currentList = try {
                Json.decodeFromString<List<FavoriteSong>>(currentJson).toMutableList()
            } catch (e: Exception) {
                mutableListOf()
            }
            val exists = currentList.any { it.videoId == song.videoId }
            if (exists) {
                currentList.removeAll { it.videoId == song.videoId }
            } else {
                currentList.add(0, song)
            }
            preferences[FAVORITES_KEY] = Json.encodeToString(currentList)
        }
    }

    suspend fun removeFavorites(context: Any, videoIds: Set<String>) {
        if (videoIds.isEmpty()) return
        ds(context).edit { preferences ->
            val currentJson = preferences[FAVORITES_KEY] ?: "[]"
            val currentList = try {
                Json.decodeFromString<List<FavoriteSong>>(currentJson).toMutableList()
            } catch (e: Exception) {
                mutableListOf()
            }
            currentList.removeAll { it.videoId in videoIds }
            preferences[FAVORITES_KEY] = Json.encodeToString(currentList)
        }
    }
}

