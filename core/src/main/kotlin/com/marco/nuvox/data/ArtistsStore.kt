package com.marco.nuvox.data

import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class FollowedArtist(
    val name: String,
    val thumbnail: String,
    val followedAt: Long
)

object ArtistsStore {
    private val ARTISTS_KEY = stringPreferencesKey("followed_artists_json")
    private val json = Json { ignoreUnknownKeys = true }

    private fun ds(context: Any) = NuvoxDataStores.get(context, "nuvox_followed_artists")

    fun getFollowedArtists(context: Any): Flow<List<FollowedArtist>> {
        return ds(context).data.map { prefs ->
            val raw = prefs[ARTISTS_KEY] ?: return@map emptyList()
            try {
                json.decodeFromString<List<FollowedArtist>>(raw)
            } catch (e: Exception) {
                emptyList()
            }
        }
    }

    /** Sigue o deja de seguir a un artista, según si ya estaba en la lista (comparación sin importar mayúsculas). */
    suspend fun toggleFollow(context: Any, artist: FollowedArtist) {
        ds(context).edit { prefs ->
            val raw = prefs[ARTISTS_KEY]
            val current = if (raw != null) {
                try { json.decodeFromString<List<FollowedArtist>>(raw) } catch (e: Exception) { emptyList() }
            } else emptyList()

            val alreadyFollowing = current.any { it.name.equals(artist.name, ignoreCase = true) }
            val updated = if (alreadyFollowing) {
                current.filterNot { it.name.equals(artist.name, ignoreCase = true) }
            } else {
                current + artist
            }
            prefs[ARTISTS_KEY] = json.encodeToString(updated)
        }
    }

    suspend fun unfollow(context: Any, artistName: String) {
        ds(context).edit { prefs ->
            val raw = prefs[ARTISTS_KEY] ?: return@edit
            val current = try {
                json.decodeFromString<List<FollowedArtist>>(raw)
            } catch (e: Exception) {
                return@edit
            }
            val updated = current.filterNot { it.name.equals(artistName, ignoreCase = true) }
            prefs[ARTISTS_KEY] = json.encodeToString(updated)
        }
    }

    internal suspend fun restoreArtists(context: Any, artists: List<FollowedArtist>): Int {
        if (artists.isEmpty()) return 0
        var added = 0
        ds(context).edit { prefs ->
            val current = json.decodeFromString<List<FollowedArtist>>(prefs[ARTISTS_KEY] ?: "[]")
            val names = current.mapTo(HashSet()) { it.name.lowercase() }
            val newArtists = artists.filter { names.add(it.name.lowercase()) }
            added = newArtists.size
            if (added > 0) prefs[ARTISTS_KEY] = json.encodeToString(current + newArtists)
        }
        return added
    }
}
