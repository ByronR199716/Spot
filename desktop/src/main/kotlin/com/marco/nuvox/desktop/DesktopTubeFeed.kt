package com.marco.nuvox.desktop

import com.marco.nuvoxtube.TubeLibrary
import com.marco.nuvoxtube.TubeVideo
import com.marco.nuvoxtube.YouTubeSearchApi
import com.marco.nuvoxtube.rankTubeHome
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runInterruptible
import java.util.Locale

internal const val TUBE_PAGE_SIZE = 30
private const val FEED_LIMIT = TUBE_PAGE_SIZE * 2
private const val MAX_SHORTS_PER_CHANNEL = 4
private const val MAX_SEEN_SHORTS = 400

private val seenShortIds = LinkedHashSet<String>()
private val seenShortsLock = Any()

private fun discoveryQueries(): List<String> {
    val y = java.time.Year.now().value
    return listOf(
        "noticias tecnología hoy", "videojuegos lanzamientos $y", "ciencia novedades $y", "podcast entrevista $y",
        "resumen fútbol hoy", "cine estrenos $y", "programación $y", "música estrenos $y",
        "tendencias youtube hoy", "actualidad hoy"
    )
}

private val shortsDiscoveryQueries = listOf(
    "curiosidades shorts", "ciencia y tecnología shorts", "humor shorts", "fútbol jugadas shorts",
    "cine datos shorts", "videojuegos shorts", "historia curiosa shorts", "música en vivo shorts",
    "animales graciosos shorts", "trucos programación shorts", "cocina rápida shorts", "tendencias shorts"
)

internal suspend fun tubeFeed(tab: String, query: String, category: String, channel: TubeVideo?, library: TubeLibrary): List<TubeVideo> =
    when (tab) {
        "Inicio" -> if (category == "Todo") mixedHome(library) else runInterruptible(Dispatchers.IO) {
            when (category) {
                "En directo" -> kioskOrSearch("live", "en vivo")
                "Videojuegos" -> kioskOrSearch("trending_gaming", "videojuegos")
                "Podcasts" -> kioskOrSearch("trending_podcasts_episodes", "podcast")
                "Novedades" -> YouTubeSearchApi.searchVideos("noticias de hoy", limit = FEED_LIMIT)
                "Infantil" -> YouTubeSearchApi.searchVideos("videos infantiles", limit = FEED_LIMIT)
                "Programación" -> YouTubeSearchApi.searchVideos("programación tutorial", limit = FEED_LIMIT)
                else -> YouTubeSearchApi.searchVideos(category, limit = FEED_LIMIT)
            }
        }
        "Resultados" -> runInterruptible(Dispatchers.IO) { YouTubeSearchApi.searchVideos(query, limit = FEED_LIMIT) }
        "Shorts" -> mixedShorts(library, query)
        "Me gusta" -> library.likedVideos()
        "Ver más tarde" -> library.watchLater()
        "Historial" -> library.history()
        "Descargas" -> library.downloads()
        "Canal" -> channel?.let { runInterruptible(Dispatchers.IO) { channelVideos(it.channel, it.channelUrl, FEED_LIMIT) } }.orEmpty()
        "Suscripciones" -> coroutineScope {
            library.subscriptions().take(30).chunked(6).flatMap { batch ->
                batch.map { sub ->
                    async { feedSource(sub.channel) { channelVideos(sub.channel, sub.channelUrl, 6) } }
                }.awaitAll().flatten()
            }
        }
        else -> emptyList()
    }.distinctBy { it.id }

private suspend fun mixedShorts(library: TubeLibrary, query: String): List<TubeVideo> = coroutineScope {
    val trimmedQuery = query.trim()
    val rawCandidates = if (trimmedQuery.isNotBlank()) {
        feedSourceSuspend(trimmedQuery) { YouTubeSearchApi.searchShorts(trimmedQuery, limit = FEED_LIMIT) }
    } else {
        val subscriptions = library.subscriptions().shuffled().take(6)
        val interests = (library.history().take(8) + library.likedVideos().take(8))
            .map { it.channel.trim() }
            .filter(String::isNotBlank)
            .distinct()
            .shuffled()
            .take(2)
        val discovery = shortsDiscoveryQueries.shuffled().take(8)

        val sources =
            subscriptions.map { sub ->
                async { feedSourceSuspend(sub.channel) { YouTubeSearchApi.searchShorts(sub.channel, limit = 8) } }
            } +
            interests.map { seed ->
                async { feedSourceSuspend(seed) { YouTubeSearchApi.searchShorts(seed, limit = 8) } }
            } +
            discovery.map { q ->
                async { feedSourceSuspend(q) { YouTubeSearchApi.searchShorts(q, limit = 10) } }
            }

        sources.awaitAll().flatMap { it.shuffled() }
    }

    val unique = rawCandidates
        .distinctBy { it.id }
        .distinctBy { YouTubeSearchApi.normalizedTitle(it.title) }

    val unseen = synchronized(seenShortsLock) {
        val filtered = unique.filterNot { it.id in seenShortIds }
        if (filtered.size >= 10) filtered else {
            seenShortIds.clear()
            unique
        }
    }

    val mixed = interleaveShortsByChannel(unseen, maxPerChannel = MAX_SHORTS_PER_CHANNEL, limit = FEED_LIMIT)

    synchronized(seenShortsLock) {
        mixed.forEach { seenShortIds.add(it.id) }
        while (seenShortIds.size > MAX_SEEN_SHORTS) {
            val first = seenShortIds.firstOrNull() ?: break
            seenShortIds.remove(first)
        }
    }

    mixed
}

private fun interleaveShortsByChannel(
    candidates: List<TubeVideo>,
    maxPerChannel: Int,
    limit: Int
): List<TubeVideo> {
    if (candidates.isEmpty()) return emptyList()

    val buckets = LinkedHashMap<String, ArrayDeque<TubeVideo>>()
    for (video in candidates.shuffled()) {
        val key = video.channel.trim().lowercase(Locale.ROOT).ifBlank { video.id }
        val deque = buckets.getOrPut(key) { ArrayDeque() }
        if (deque.size < maxPerChannel) {
            deque.addLast(video)
        }
    }

    val result = ArrayList<TubeVideo>(minOf(limit, candidates.size))
    var lastChannelKey: String? = null

    while (result.size < limit && buckets.isNotEmpty()) {
        val nextKey = buckets.keys.firstOrNull { it != lastChannelKey } ?: buckets.keys.first()
        val deque = buckets[nextKey] ?: break
        val item = deque.removeFirstOrNull()
        if (item != null) {
            result.add(item)
            lastChannelKey = nextKey
        }
        if (deque.isEmpty()) {
            buckets.remove(nextKey)
        }
    }

    return result
}

private suspend fun mixedHome(library: TubeLibrary): List<TubeVideo> = coroutineScope {
    val liked = library.likedVideos()
    val history = library.history()
    val subscriptions = library.subscriptions().shuffled().take(8)
    val interests = (history.take(8) + liked.take(8)).map { it.channel.trim() }
        .filter(String::isNotBlank).distinct().shuffled().take(2)
    val sources = subscriptions.map { sub -> async { feedSource(sub.channel) { channelVideos(sub.channel, sub.channelUrl, 4) } } } +
        async { feedSource("Tendencias") { kioskOrSearch("Trending", "tendencias hoy", 16) } } +
        interests.map { seed -> async { feedSource(seed) { YouTubeSearchApi.searchVideos("$seed ${java.time.Year.now().value}", limit = 6) } } } +
        discoveryQueries().shuffled().take(3).map { query ->
            async { feedSource(query) { YouTubeSearchApi.searchVideos(query, limit = 6) } }
        }
    val lists = sources.awaitAll().shuffled()
    val mixed = (0 until (lists.maxOfOrNull { it.size } ?: 0)).flatMap { index -> lists.mapNotNull { it.getOrNull(index) } }
        .distinctBy { it.id }.distinctBy { YouTubeSearchApi.normalizedTitle(it.title) }.take(FEED_LIMIT)
    if (mixed.isEmpty()) error("No se pudo cargar Inicio.")
    rankTubeHome(mixed, liked, history)
}

private suspend fun feedSource(label: String, load: () -> List<TubeVideo>): List<TubeVideo> =
    try {
        runInterruptible(Dispatchers.IO) { load() }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        YouTubeSearchApi.logError(label, e)
        emptyList()
    }

private suspend fun feedSourceSuspend(label: String, load: suspend () -> List<TubeVideo>): List<TubeVideo> =
    try {
        load()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        YouTubeSearchApi.logError(label, e)
        emptyList()
    }

private fun channelVideos(channel: String, url: String, limit: Int): List<TubeVideo> =
    if (url.isBlank()) YouTubeSearchApi.searchVideos(channel, limit = limit)
    else YouTubeSearchApi.channelVideos(url, limit)

private fun kioskOrSearch(id: String, query: String, limit: Int = FEED_LIMIT): List<TubeVideo> {
    val kiosk = runCatching { YouTubeSearchApi.kioskVideos(id, limit) }
        .onFailure { YouTubeSearchApi.logError(id, it) }.getOrDefault(emptyList())
    if (kiosk.size >= limit) return kiosk
    val search = try {
        YouTubeSearchApi.searchVideos(query, limit = limit)
    } catch (e: Exception) {
        if (kiosk.isEmpty()) throw e
        emptyList()
    }
    return (kiosk + search).distinctBy { it.id }.take(limit)
}