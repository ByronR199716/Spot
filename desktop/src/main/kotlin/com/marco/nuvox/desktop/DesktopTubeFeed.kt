package com.marco.nuvox.desktop

import com.marco.nuvoxtube.TubeLibrary
import com.marco.nuvoxtube.TubeVideo
import com.marco.nuvoxtube.YouTubeSearchApi
import com.marco.nuvoxtube.rankTubeHome
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runInterruptible

internal const val TUBE_PAGE_SIZE = 30
private const val FEED_LIMIT = TUBE_PAGE_SIZE * 2

private val discoveryQueries = listOf(
    "documental completo", "ciencia y tecnología", "curiosidades del mundo", "entrevistas podcast",
    "resumen partidos fútbol", "historia documental", "cine análisis", "videojuegos novedades",
    "música en vivo", "programación y tecnología"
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
        "Shorts" -> YouTubeSearchApi.searchShorts(query, limit = FEED_LIMIT)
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

private suspend fun mixedHome(library: TubeLibrary): List<TubeVideo> = coroutineScope {
    val liked = library.likedVideos()
    val history = library.history()
    val subscriptions = library.subscriptions().shuffled().take(2)
    val interests = (history.take(8) + liked.take(8)).map { it.channel.trim() }
        .filter(String::isNotBlank).distinct().shuffled().take(2)
    val sources = subscriptions.map { sub -> async { feedSource(sub.channel) { channelVideos(sub.channel, sub.channelUrl, 6) } } } +
        interests.map { seed -> async { feedSource(seed) { YouTubeSearchApi.searchVideos(seed, limit = 8) } } } +
        async { feedSource("Tendencias") { kioskOrSearch("Trending", "tendencias hoy", 14) } } +
        discoveryQueries.shuffled().take(5).map { query ->
            async { feedSource(query) { YouTubeSearchApi.searchVideos(query, limit = 12) } }
        }
    val lists = sources.awaitAll().map { it.shuffled() }.shuffled()
    val mixed = (0 until (lists.maxOfOrNull { it.size } ?: 0)).flatMap { index -> lists.mapNotNull { it.getOrNull(index) } }
        .distinctBy { it.id }.distinctBy { YouTubeSearchApi.normalizedTitle(it.title) }.take(FEED_LIMIT)
    if (mixed.isEmpty()) error("No se pudo cargar Inicio.")
    rankTubeHome(mixed, liked, history)
}

private suspend fun feedSource(label: String, load: () -> List<TubeVideo>): List<TubeVideo> =
    try {
        runInterruptible(Dispatchers.IO) { load() }
    } catch (e: kotlinx.coroutines.CancellationException) {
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
