package com.marco.nuvox.data

import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

// Mismo patrón que FollowedPodcast/FollowedArtist. channelId es el
// channelId real de YT Music ("UC..."), único y estable, así que se usa
// como clave en vez de comparar por texto (a diferencia de FollowedArtist,
// que no tiene un id propio y compara por name).
@Serializable
data class FollowedChannel(
    val channelId: String,
    val name: String,
    val thumbnail: String,
    val followedAt: Long
)

object ChannelsStore {
    private val CHANNELS_KEY = stringPreferencesKey("followed_channels_json")
    private val json = Json { ignoreUnknownKeys = true }

    private fun ds(context: Any) = NuvoxDataStores.get(context, "nuvox_followed_channels")

    fun getFollowedChannels(context: Any): Flow<List<FollowedChannel>> {
        return ds(context).data.map { prefs ->
            val raw = prefs[CHANNELS_KEY] ?: return@map emptyList()
            try {
                json.decodeFromString<List<FollowedChannel>>(raw)
            } catch (e: Exception) {
                emptyList()
            }
        }
    }

    /** Sigue un canal de podcast. No hace nada si ya se estaba siguiendo (comparado por channelId). */
    suspend fun follow(context: Any, channel: FollowedChannel) {
        ds(context).edit { prefs ->
            val raw = prefs[CHANNELS_KEY]
            val current = if (raw != null) {
                try { json.decodeFromString<List<FollowedChannel>>(raw) } catch (e: Exception) { emptyList() }
            } else emptyList()

            if (current.any { it.channelId == channel.channelId }) return@edit
            prefs[CHANNELS_KEY] = json.encodeToString(current + channel)
        }
    }

    /** Sigue o deja de seguir un canal, según si ya estaba en la lista (mismo criterio que ArtistsStore.toggleFollow). */
    suspend fun toggleFollow(context: Any, channel: FollowedChannel) {
        ds(context).edit { prefs ->
            val raw = prefs[CHANNELS_KEY]
            val current = if (raw != null) {
                try { json.decodeFromString<List<FollowedChannel>>(raw) } catch (e: Exception) { emptyList() }
            } else emptyList()

            val alreadyFollowing = current.any { it.channelId == channel.channelId }
            val updated = if (alreadyFollowing) {
                current.filterNot { it.channelId == channel.channelId }
            } else {
                current + channel
            }
            prefs[CHANNELS_KEY] = json.encodeToString(updated)
        }
    }

    suspend fun unfollow(context: Any, channelId: String) {
        ds(context).edit { prefs ->
            val raw = prefs[CHANNELS_KEY] ?: return@edit
            val current = try {
                json.decodeFromString<List<FollowedChannel>>(raw)
            } catch (e: Exception) {
                return@edit
            }
            val updated = current.filterNot { it.channelId == channelId }
            prefs[CHANNELS_KEY] = json.encodeToString(updated)
        }
    }
}
