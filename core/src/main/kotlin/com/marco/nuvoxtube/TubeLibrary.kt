package com.marco.nuvoxtube

import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** Canal al que el usuario se suscribió desde Nuvox Tube. */
@Serializable
data class TubeSubscription(
    val channel: String,
    val channelUrl: String = "",
    val avatar: String = ""
) {
    fun matches(video: TubeVideo): Boolean = matches(video.channelUrl, video.channel)

    internal fun matches(url: String, name: String): Boolean {
        if (channelUrl.isNotBlank() && url.isNotBlank()) {
            return channelUrl.trimEnd('/') == url.trimEnd('/')
        }
        return channel.trim().equals(name.trim(), ignoreCase = true)
    }
}

/**
 * Persistencia local de las acciones que no dependen de una cuenta de Google:
 * suscripciones y "Me gusta". Se guardan como JSON en SharedPreferences para
 * que sobrevivan reinicios y alimenten las pestañas Suscripciones/Biblioteca.
 */
open class TubeLibrary(private val read: (String) -> String?, private val write: (String, String?) -> Unit) {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        isLenient = true
    }

    // --- Suscripciones ---

    fun subscriptions(): List<TubeSubscription> =
        decodeList(KEY_SUBSCRIPTIONS, emptyList<TubeSubscription>())

    fun unsubscribe(subscription: TubeSubscription) {
        writeList(KEY_SUBSCRIPTIONS, subscriptions().filterNot { it.matches(subscription.channelUrl, subscription.channel) })
    }

    fun isSubscribed(channelUrl: String, channel: String): Boolean =
        subscriptions().any { it.matches(channelUrl, channel) }

    /**
     * Alterna la suscripción y devuelve `true` si quedó suscripto.
     * Se compara por URL del canal y, si no hay URL, por nombre.
     */
    fun toggleSubscription(video: TubeVideo): Boolean {
        val current = subscriptions().toMutableList()
        val index = current.indexOfFirst { it.matches(video.channelUrl, video.channel) }
        val subscribed: Boolean
        if (index >= 0) {
            current.removeAt(index)
            subscribed = false
        } else {
            current.add(
                0,
                TubeSubscription(
                    channel = video.channel,
                    channelUrl = video.channelUrl,
                    avatar = video.channelAvatar
                )
            )
            subscribed = true
        }
        writeList(KEY_SUBSCRIPTIONS, current)
        return subscribed
    }

    // --- Me gusta / Biblioteca ---

    fun likedVideos(): List<TubeVideo> = decodeList(KEY_LIKED, emptyList())

    fun isLiked(videoId: String): Boolean = likedVideos().any { it.id == videoId }

    /** Alterna el "Me gusta" y devuelve `true` si quedó marcado. */
    fun toggleLike(video: TubeVideo): Boolean {
        val current = likedVideos().toMutableList()
        val limit = maxOf(MAX_LIBRARY_ITEMS, current.size)
        val index = current.indexOfFirst { it.id == video.id }
        val liked: Boolean
        if (index >= 0) {
            current.removeAt(index)
            liked = false
        } else {
            current.add(0, video)
            liked = true
        }
        writeList(KEY_LIKED, current.take(limit))
        return liked
    }

    fun watchLater(): List<TubeVideo> = decodeList(KEY_WATCH_LATER, emptyList())

    fun toggleWatchLater(video: TubeVideo) {
        val saved = watchLater()
        val updated = if (saved.any { it.id == video.id }) {
            saved.filterNot { it.id == video.id }
        } else {
            listOf(video) + saved
        }
        writeList(KEY_WATCH_LATER, updated.take(maxOf(MAX_LIBRARY_ITEMS, saved.size)))
    }

    // --- Historial ---

    fun history(): List<TubeVideo> = decodeList(KEY_HISTORY, emptyList())

    /** Guarda el video como el más reciente del historial. */
    fun recordHistory(video: TubeVideo) {
        val current = history().toMutableList()
        val limit = maxOf(MAX_HISTORY_ITEMS, current.size)
        current.removeAll { it.id == video.id }
        current.add(0, video)
        writeList(KEY_HISTORY, current.take(limit))
    }

    fun downloads(): List<TubeVideo> = decodeList("desktop_downloads", emptyList())

    fun saveDownload(video: TubeVideo) {
        writeList("desktop_downloads", listOf(video) + downloads().filterNot { it.id == video.id })
    }

    fun forgetDownload(id: String) {
        writeList("desktop_downloads", downloads().filterNot { it.id == id })
    }

    fun clearHistory() {
        write(KEY_HISTORY, null)
    }

    // --- Sincronización con cuenta de YouTube ---

    fun mergeSubscriptions(remote: List<TubeSubscription>) {
        if (remote.isEmpty()) return
        val merged = mutableListOf<TubeSubscription>()
        for (item in remote + subscriptions()) {
            val existingIndex = merged.indexOfFirst { it.matches(item.channelUrl, item.channel) }
            if (existingIndex < 0) {
                merged += item
            } else if (merged[existingIndex].avatar.isBlank() && item.avatar.isNotBlank()) {
                merged[existingIndex] = merged[existingIndex].copy(avatar = item.avatar)
            }
        }
        writeList(KEY_SUBSCRIPTIONS, merged)
    }

    fun mergeLikedVideos(remote: List<TubeVideo>) {
        if (remote.isEmpty()) return
        val merged = (likedVideos() + remote).distinctBy { it.id }
        writeList(KEY_LIKED, merged)
    }

    fun mergeWatchLater(remote: List<TubeVideo>) {
        if (remote.isEmpty()) return
        val merged = (watchLater() + remote).distinctBy { it.id }
        writeList(KEY_WATCH_LATER, merged)
    }

    fun mergeHistory(remote: List<TubeVideo>) {
        if (remote.isEmpty()) return
        val merged = (history() + remote).distinctBy { it.id }
        writeList(KEY_HISTORY, merged)
    }

    private inline fun <reified T> decodeList(key: String, fallback: List<T>): List<T> {
        val raw = read(key) ?: return fallback
        return runCatching { json.decodeFromString<List<T>>(raw) }.getOrDefault(fallback)
    }

    private inline fun <reified T> writeList(key: String, value: List<T>) {
        write(key, json.encodeToString(value))
    }

    private companion object {
        const val KEY_SUBSCRIPTIONS = "subscriptions_v1"
        const val KEY_LIKED = "liked_videos_v1"
        const val KEY_WATCH_LATER = "watch_later_v1"
        const val KEY_HISTORY = "history_v1"
        const val MAX_LIBRARY_ITEMS = 100
        const val MAX_HISTORY_ITEMS = 80
    }
}
