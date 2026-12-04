package com.marco.nuvox.data

import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json


// Mismo patrón que FollowedArtist (ver ArtistsStore.kt): browseId es el
// identificador único del programa (show) en YT Music, análogo a lo que
// "name" cumple para FollowedArtist — pero aquí sí hay un id estable, así que
// se usa ese en vez de comparar por texto.
@Serializable
data class FollowedPodcast(
    val browseId: String,
    val title: String,
    val subtitle: String,
    val thumbnail: String,
    val followedAt: Long
)

object PodcastsStore {
    private fun ds(context: Any) = NuvoxDataStores.get(context, "nuvox_followed_podcasts")

    private val PODCASTS_KEY = stringPreferencesKey("followed_podcasts_json")
    private val json = Json { ignoreUnknownKeys = true }

    fun getFollowedPodcasts(context: Any): Flow<List<FollowedPodcast>> {
        return ds(context).data.map { prefs ->
            val raw = prefs[PODCASTS_KEY] ?: return@map emptyList()
            try {
                json.decodeFromString<List<FollowedPodcast>>(raw)
            } catch (e: Exception) {
                emptyList()
            }
        }
    }

    fun upscaledCover(url: String): String =
        if (url.contains("googleusercontent.com") || url.contains("ggpht.com")) {
            url.replace(Regex("w\\d+-h\\d+"), "w544-h544")
        } else url

    internal suspend fun restorePodcasts(context: Any, podcasts: List<FollowedPodcast>): Int {
        if (podcasts.isEmpty()) return 0
        var added = 0
        ds(context).edit { prefs ->
            val current = json.decodeFromString<List<FollowedPodcast>>(prefs[PODCASTS_KEY] ?: "[]")
            val ids = current.mapTo(HashSet()) { it.browseId }
            val newPodcasts = podcasts.filter { ids.add(it.browseId) }
                .map { it.copy(thumbnail = upscaledCover(it.thumbnail)) }
            added = newPodcasts.size
            if (added > 0) prefs[PODCASTS_KEY] = json.encodeToString(current + newPodcasts)
        }
        return added
    }

    /** Sigue un podcast. No hace nada si ya se estaba siguiendo (comparado por browseId). */
    suspend fun follow(context: Any, podcast: FollowedPodcast) {
        val upscaled = podcast.copy(thumbnail = upscaledCover(podcast.thumbnail))
        ds(context).edit { prefs ->
            val raw = prefs[PODCASTS_KEY]
            val current = if (raw != null) {
                try { json.decodeFromString<List<FollowedPodcast>>(raw) } catch (e: Exception) { emptyList() }
            } else emptyList()

            if (current.any { it.browseId == upscaled.browseId }) return@edit
            prefs[PODCASTS_KEY] = json.encodeToString(current + upscaled)
        }
    }

    /** Sigue o deja de seguir un podcast, según si ya estaba en la lista (mismo criterio que ArtistsStore.toggleFollow). */
    suspend fun toggleFollow(context: Any, podcast: FollowedPodcast) {
        val upscaled = podcast.copy(thumbnail = upscaledCover(podcast.thumbnail))
        ds(context).edit { prefs ->
            val raw = prefs[PODCASTS_KEY]
            val current = if (raw != null) {
                try { json.decodeFromString<List<FollowedPodcast>>(raw) } catch (e: Exception) { emptyList() }
            } else emptyList()

            val alreadyFollowing = current.any { it.browseId == upscaled.browseId }
            val updated = if (alreadyFollowing) {
                current.filterNot { it.browseId == upscaled.browseId }
            } else {
                current + upscaled
            }
            prefs[PODCASTS_KEY] = json.encodeToString(updated)
        }
    }

    suspend fun unfollow(context: Any, browseId: String) {
        ds(context).edit { prefs ->
            val raw = prefs[PODCASTS_KEY] ?: return@edit
            val current = try {
                json.decodeFromString<List<FollowedPodcast>>(raw)
            } catch (e: Exception) {
                return@edit
            }
            val updated = current.filterNot { it.browseId == browseId }
            prefs[PODCASTS_KEY] = json.encodeToString(updated)
        }
    }

    /** Cambia solo la portada de un podcast seguido. No hace nada si está vacía o no cambió. */
    suspend fun updateThumbnail(context: Any, browseId: String, thumbnail: String) {
        val upscaled = upscaledCover(thumbnail)
        if (upscaled.isBlank()) return
        ds(context).edit { prefs ->
            val raw = prefs[PODCASTS_KEY] ?: return@edit
            val current = try {
                json.decodeFromString<List<FollowedPodcast>>(raw)
            } catch (e: Exception) {
                return@edit
            }
            if (current.none { it.browseId == browseId && it.thumbnail != upscaled }) return@edit
            prefs[PODCASTS_KEY] = json.encodeToString(
                current.map { if (it.browseId == browseId) it.copy(thumbnail = upscaled) else it }
            )
        }
    }
}
