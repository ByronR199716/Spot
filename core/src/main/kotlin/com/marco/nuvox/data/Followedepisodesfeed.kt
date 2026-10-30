package com.marco.nuvox.data

import com.marco.nuvox.util.PlatformLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.util.Calendar
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

// NUEVO (pestaña "Seguiendo" de Podcasts): el último episodio de cada podcast
// seguido, ordenado del más nuevo al más viejo.
//
// Cómo funciona:
//  - Por cada podcast seguido se pide la ficha con
//    YTMusicApi.getPodcastChannelDetails() y se toma el PRIMER episodio (el más
//    reciente que devuelve YT Music).
//  - Se piden de a 4 en paralelo (Semaphore) para no saturar la red.
//  - Caché en memoria de 30 minutos por podcast: volver a la pestaña no
//    repite los pedidos. Si un pedido falla, se usa el último dato guardado.
//  - YT Music no da la fecha como número, solo texto ("hace 3 d", "27 sept",
//    "30 jul 2025"). Para ordenar se la convierte a una fecha aproximada con
//    approxPublishedAtMs(). Lo que no se pueda interpretar queda al final.
//
// NO CONFIRMADO CON LOGCAT: que todos los formatos de fecha reales se
// interpreten. Las fechas que no se entienden se listan en el log (tag
// NuvoxFeed) para poder sumarlas.
data class FeedEpisode(
    val podcastBrowseId: String,
    val podcastTitle: String,
    val podcastThumbnail: String,
    val episode: PodcastEpisode,
    val approxPublishedAtMs: Long?
) {
    // Los episodios se reproducen como cualquier video: se arma el mismo
    // SearchResult que usa PodcastDetailScreen, con el nombre del podcast como
    // "artista".
    fun asSearchResult(): SearchResult = SearchResult(
        videoId = episode.videoId,
        title = episode.title,
        artist = podcastTitle,
        duration = 0,
        thumbnail = episode.thumbnail.ifBlank { podcastThumbnail },
        views = "",
        durationText = episode.durationText ?: "",
        publishedTime = episode.publishedText ?: ""
    )
}

object FollowedEpisodesFeed {

    private const val TAG = "NuvoxFeed"
    private const val CACHE_TTL_MS = 30 * 60 * 1000L
    private const val MAX_PARALLEL = 4
    private const val DAY_MS = 24 * 60 * 60 * 1000L

    private data class CachedLatest(val item: FeedEpisode, val fetchedAtMs: Long)

    private val cache = ConcurrentHashMap<String, CachedLatest>()
    private val semaphore = Semaphore(MAX_PARALLEL)

    // forceRefresh = true ignora la caché (botón "Reintentar").
    suspend fun load(
        podcasts: List<FollowedPodcast>,
        forceRefresh: Boolean = false
    ): List<FeedEpisode> {
        if (podcasts.isEmpty()) return emptyList()

        // Saca de la caché los podcasts que ya no se siguen.
        val ids = podcasts.map { it.browseId }.toSet()
        cache.keys.toList().filter { it !in ids }.forEach { cache.remove(it) }

        val items = coroutineScope {
            podcasts.map { podcast ->
                async {
                    val cached = cache[podcast.browseId]
                    val isFresh = cached != null &&
                            System.currentTimeMillis() - cached.fetchedAtMs < CACHE_TTL_MS
                    if (!forceRefresh && isFresh) {
                        cached?.item
                    } else {
                        semaphore.withPermit { fetchLatest(podcast) } ?: cached?.item
                    }
                }
            }.awaitAll()
        }.filterNotNull()

        // Orden estable: a igual fecha (o sin fecha) se respeta el orden en
        // que se siguen los podcasts.
        val sorted = items.sortedWith(
            compareByDescending<FeedEpisode> { it.approxPublishedAtMs ?: Long.MIN_VALUE }
        )

        val unparsed = sorted.filter { it.approxPublishedAtMs == null }
            .map { it.episode.publishedText }
        PlatformLog.d(
            TAG,
            "Episodios recientes: ${sorted.size} de ${podcasts.size} podcasts con episodio" +
                    if (unparsed.isNotEmpty()) " — fechas sin interpretar: $unparsed" else ""
        )
        return sorted
    }

    private suspend fun fetchLatest(podcast: FollowedPodcast): FeedEpisode? {
        return try {
            val details = YTMusicApi.getPodcastChannelDetails(podcast.browseId)
            val episode = details?.episodes?.firstOrNull()
            if (episode == null) {
                PlatformLog.d(TAG, "Sin episodios para \"${podcast.title}\" (${podcast.browseId})")
                null
            } else {
                val now = System.currentTimeMillis()
                val item = FeedEpisode(
                    podcastBrowseId = podcast.browseId,
                    podcastTitle = podcast.title,
                    podcastThumbnail = podcast.thumbnail,
                    episode = episode,
                    approxPublishedAtMs = approxPublishedAtMs(episode.publishedText, now)
                )
                cache[podcast.browseId] = CachedLatest(item, now)
                item
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            PlatformLog.e(TAG, "Fallo cargando el último episodio de \"${podcast.title}\": ${e.message}", e)
            null
        }
    }

    // --- Fecha aproximada a partir del texto de YT Music ---

    private val RELATIVE_DATE = Regex("""hace\s+(\d+)\s*(\p{L}+)""")
    private val ABSOLUTE_DATE = Regex("""^(\d{1,2})\s+(?:de\s+)?(\p{L}+)\.?(?:\s+(?:de\s+)?(\d{4}))?$""")

    // Se compara por las 3 primeras letras: "sept" y "septiembre" -> "sep".
    private val MONTHS = mapOf(
        "ene" to 0, "feb" to 1, "mar" to 2, "abr" to 3, "may" to 4, "jun" to 5,
        "jul" to 6, "ago" to 7, "sep" to 8, "set" to 8, "oct" to 9, "nov" to 10, "dic" to 11
    )

    private fun unitMs(unit: String): Long? = when {
        unit == "s" || unit.startsWith("seg") -> 1_000L
        unit.startsWith("min") -> 60_000L
        unit == "h" || unit.startsWith("hora") -> 3_600_000L
        unit == "d" || unit.startsWith("dia") || unit.startsWith("día") -> DAY_MS
        unit.startsWith("sem") -> 7 * DAY_MS
        unit.startsWith("mes") -> 30 * DAY_MS
        unit == "a" || unit.startsWith("año") || unit.startsWith("ano") -> 365 * DAY_MS
        else -> null
    }

    private fun approxPublishedAtMs(text: String?, nowMs: Long): Long? {
        val raw = text?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotEmpty() } ?: return null

        if (raw == "hoy") return nowMs
        if (raw == "ayer") return nowMs - DAY_MS

        // "hace 10 h", "hace 3 d", "hace 2 sem"...
        RELATIVE_DATE.find(raw)?.let { match ->
            val amount = match.groupValues[1].toLongOrNull() ?: return null
            val unit = unitMs(match.groupValues[2]) ?: return null
            return nowMs - amount * unit
        }

        // "27 sept", "30 jul 2025". Sin año se asume el actual; si así queda
        // en el futuro, es del año pasado.
        ABSOLUTE_DATE.find(raw)?.let { match ->
            val day = match.groupValues[1].toIntOrNull() ?: return null
            val month = MONTHS[match.groupValues[2].take(3)] ?: return null
            val yearText = match.groupValues[3]

            fun build(year: Int): Long {
                val calendar = Calendar.getInstance()
                calendar.clear()
                calendar.set(year, month, day, 12, 0, 0)
                return calendar.timeInMillis
            }

            val currentYear = Calendar.getInstance().apply { timeInMillis = nowMs }.get(Calendar.YEAR)
            return if (yearText.isNotEmpty()) {
                build(yearText.toInt())
            } else {
                val candidate = build(currentYear)
                if (candidate > nowMs + 2 * DAY_MS) build(currentYear - 1) else candidate
            }
        }

        return null
    }
}