package com.marco.nuvox.data

import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID

// Modelo de una playlist propia del usuario.
@Serializable
data class Playlist(
    val id: String,
    val name: String,
    val songs: List<FavoriteSong> = emptyList(),
    val createdAt: Long
)

object PlaylistsStore {
    private fun ds(context: Any) = NuvoxDataStores.get(context, "nuvox_playlists")

    private val PLAYLISTS_KEY = stringPreferencesKey("playlists_list")

    // Escucha todas las playlists en tiempo real
    fun getPlaylists(context: Any): Flow<List<Playlist>> {
        return ds(context).data.map { preferences ->
            val jsonString = preferences[PLAYLISTS_KEY] ?: "[]"
            try {
                Json.decodeFromString<List<Playlist>>(jsonString)
            } catch (e: Exception) {
                emptyList()
            }
        }
    }

    // Crea una playlist nueva vacía con el nombre indicado
    suspend fun createPlaylist(context: Any, name: String) {
        saveNewPlaylist(context, name, emptyList())
    }

    suspend fun saveNewPlaylist(context: Any, name: String, songs: List<FavoriteSong>) {
        ds(context).edit { preferences ->
            val currentJson = preferences[PLAYLISTS_KEY] ?: "[]"
            val currentList = try {
                Json.decodeFromString<List<Playlist>>(currentJson).toMutableList()
            } catch (e: Exception) {
                mutableListOf()
            }

            val newPlaylist = Playlist(
                id = UUID.randomUUID().toString(),
                name = name,
                songs = songs,
                createdAt = System.currentTimeMillis()
            )
            currentList.add(0, newPlaylist)

            preferences[PLAYLISTS_KEY] = Json.encodeToString(currentList)
        }
    }

    // Crea y guarda en Tu Biblioteca una playlist completa generada a partir de una canción semilla
    suspend fun createMixPlaylistFromSong(
        context: Any,
        seedSong: SearchResult,
        relatedSongs: List<SearchResult>,
        customName: String? = null
    ): Playlist {
        val playlistName = customName?.takeIf { it.isNotBlank() } ?: "Mix: ${seedSong.title}"
        val allTracks = (listOf(seedSong) + relatedSongs)
            .filter { it.videoId.isNotBlank() }
            .distinctBy { it.videoId }
            .map { it.toFavoriteSong() }

        val createdPlaylist = Playlist(
            id = UUID.randomUUID().toString(),
            name = playlistName,
            songs = allTracks,
            createdAt = System.currentTimeMillis()
        )

        ds(context).edit { preferences ->
            val currentJson = preferences[PLAYLISTS_KEY] ?: "[]"
            val currentList = try {
                Json.decodeFromString<List<Playlist>>(currentJson).toMutableList()
            } catch (e: Exception) {
                mutableListOf()
            }
            currentList.add(0, createdPlaylist)
            preferences[PLAYLISTS_KEY] = Json.encodeToString(currentList)
        }

        return createdPlaylist
    }

    // Alias para evitar cualquier error de referencia desde la UI
    suspend fun generatePlaylistFromSong(
        context: Any,
        seedSong: SearchResult,
        relatedSongs: List<SearchResult>,
        customName: String? = null
    ): Playlist {
        return createMixPlaylistFromSong(context, seedSong, relatedSongs, customName)
    }

    // Agrega una canción a una playlist existente
    suspend fun addSongToPlaylist(context: Any, playlistId: String, song: FavoriteSong, allowDuplicate: Boolean = false) {
        ds(context).edit { preferences ->
            val currentJson = preferences[PLAYLISTS_KEY] ?: "[]"
            val currentList = try {
                Json.decodeFromString<List<Playlist>>(currentJson).toMutableList()
            } catch (e: Exception) {
                mutableListOf()
            }

            val index = currentList.indexOfFirst { it.id == playlistId }
            if (index != -1) {
                val playlist = currentList[index]
                val alreadyExists = playlist.songs.any { it.videoId == song.videoId }
                if (!alreadyExists || allowDuplicate) {
                    currentList[index] = playlist.copy(songs = playlist.songs + song)
                }
            }

            preferences[PLAYLISTS_KEY] = Json.encodeToString(currentList)
        }
    }

    // Quita una canción de una playlist
    suspend fun removeSongFromPlaylist(context: Any, playlistId: String, videoId: String) {
        ds(context).edit { preferences ->
            val currentJson = preferences[PLAYLISTS_KEY] ?: "[]"
            val currentList = try {
                Json.decodeFromString<List<Playlist>>(currentJson).toMutableList()
            } catch (e: Exception) {
                mutableListOf()
            }

            val index = currentList.indexOfFirst { it.id == playlistId }
            if (index != -1) {
                val playlist = currentList[index]
                currentList[index] = playlist.copy(songs = playlist.songs.filterNot { it.videoId == videoId })
            }

            preferences[PLAYLISTS_KEY] = Json.encodeToString(currentList)
        }
    }

    // Quita varias canciones de una playlist en una sola operación
    suspend fun removeSongsFromPlaylist(context: Any, playlistId: String, videoIds: Set<String>) {
        if (videoIds.isEmpty()) return
        ds(context).edit { preferences ->
            val currentJson = preferences[PLAYLISTS_KEY] ?: "[]"
            val currentList = try {
                Json.decodeFromString<List<Playlist>>(currentJson).toMutableList()
            } catch (e: Exception) {
                mutableListOf()
            }

            val index = currentList.indexOfFirst { it.id == playlistId }
            if (index != -1) {
                val playlist = currentList[index]
                currentList[index] = playlist.copy(songs = playlist.songs.filterNot { it.videoId in videoIds })
            }

            preferences[PLAYLISTS_KEY] = Json.encodeToString(currentList)
        }
    }

    // Elimina una playlist completa
    suspend fun deletePlaylist(context: Any, playlistId: String) {
        ds(context).edit { preferences ->
            val currentJson = preferences[PLAYLISTS_KEY] ?: "[]"
            val currentList = try {
                Json.decodeFromString<List<Playlist>>(currentJson).toMutableList()
            } catch (e: Exception) {
                mutableListOf()
            }

            currentList.removeAll { it.id == playlistId }

            preferences[PLAYLISTS_KEY] = Json.encodeToString(currentList)
        }
    }

    internal suspend fun mergeConnectPlaylists(context: Any, playlists: List<Playlist>) {
        if (playlists.isEmpty()) return
        ds(context).edit { preferences ->
            val current = Json.decodeFromString<List<Playlist>>(preferences[PLAYLISTS_KEY] ?: "[]")
            val merged = com.marco.nuvox.connect.mergeConnectPlaylists(current, playlists)
            if (merged != current) preferences[PLAYLISTS_KEY] = Json.encodeToString(merged)
        }
    }

    // Restaura playlists desde un backup
    suspend fun restorePlaylists(context: Any, playlists: List<Playlist>): Int {
        if (playlists.isEmpty()) return 0
        var imported = 0
        ds(context).edit { preferences ->
            val currentJson = preferences[PLAYLISTS_KEY] ?: "[]"
            val currentList = Json.decodeFromString<List<Playlist>>(currentJson)
            val existingIds = currentList.mapTo(HashSet()) { it.id }
            val newOnes = playlists.filter { existingIds.add(it.id) }
            imported = newOnes.size
            if (imported > 0) preferences[PLAYLISTS_KEY] = Json.encodeToString(newOnes + currentList)
        }
        return imported
    }
}
