package com.marco.nuvoxtube

import com.marco.nuvox.data.YouTubePlaylistLink
import com.marco.nuvox.util.PlatformLog as Log
import org.schabi.newpipe.extractor.Extractor
import org.schabi.newpipe.extractor.ListExtractor
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.Page
import org.schabi.newpipe.extractor.channel.tabs.ChannelTabExtractor
import org.schabi.newpipe.extractor.channel.tabs.ChannelTabs
import org.schabi.newpipe.extractor.kiosk.KioskExtractor
import org.schabi.newpipe.extractor.linkhandler.ListLinkHandler
import org.schabi.newpipe.extractor.localization.ContentCountry
import org.schabi.newpipe.extractor.localization.DateWrapper
import org.schabi.newpipe.extractor.localization.Localization
import org.schabi.newpipe.extractor.search.SearchExtractor
import org.schabi.newpipe.extractor.playlist.PlaylistInfoItem
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import java.io.IOException

/**
 * Búsqueda general de YouTube usando el mismo motor de extracción que `:core`
 * (NewPipeExtractor), pero sobre el buscador de YouTube y no YouTube Music.
 *
 * `:core` usa YouTube Music, cuyo buscador devuelve casi sólo canciones con
 * carátula estática. Aquí se usa el buscador normal para que las pastillas
 * ("Novedades", "En directo", "Videojuegos", "Infantil"…) muestren videos
 * reales de YouTube.
 *
 * Todas las funciones son bloqueantes: hay que llamarlas desde `Dispatchers.IO`.
 */
object YouTubeSearchApi {

    private const val TAG = "NuvoxTubeSearch"

    private val service
        get() = NewPipe.getService(0)

    private val tubeLanguage = Localization("es")
    private val tubeCountry = ContentCountry("AR")

    private fun <T : Extractor> T.inTubeLocale(): T = apply {
        forceLocalization(tubeLanguage)
        forceContentCountry(tubeCountry)
    }

    private val videoIdRegex = Regex(
        """(?:[?&]v=|/shorts/|/embed/|/live/|youtu\.be/)([A-Za-z0-9_-]{11})"""
    )

    private val duplicateSuffixRegex = Regex("""\s*\((?:official\s*)?(?:video|audio|lyric[s]?)[^)]*\)\s*$""", RegexOption.IGNORE_CASE)

    /** Busca videos generales de YouTube. */
    fun searchVideos(
        query: String,
        includeShorts: Boolean = false,
        limit: Int = 40
    ): List<TubeVideo> {
        if (query.isBlank()) return emptyList()
        val extractor: SearchExtractor = service.getSearchExtractor(query).inTubeLocale()
        extractor.fetchPage()
        return videoPages(extractor, limit, includeShorts)
    }

    /**
     * Shorts reales.
     *
     * El buscador de YouTube no marca casi ningún resultado como short (los
     * Shorts aparecen en un "estante" que NewPipe ignora), así que se usan las
     * pestañas de Shorts de los canales que aparecen al buscar. Es contenido
     * real y variado, no una lista inventada.
     */
    fun searchShorts(query: String = "", limit: Int = 30): List<TubeVideo> {
        val seeds = if (query.isBlank()) {
            listOf("humor", "comedia", "curiosidades", "shorts")
        } else {
            listOf(query)
        }

        val found = LinkedHashMap<String, TubeVideo>()
        val channelsBySeed = ArrayList<List<String>>()

        for (seed in seeds) {
            val seedChannels = ArrayList<String>()
            runCatching {
                val extractor: SearchExtractor = service.getSearchExtractor(seed).inTubeLocale()
                extractor.fetchPage()
                extractor.initialPage.items
                    .asSequence()
                    .filterIsInstance<StreamInfoItem>()
                    .forEach { item ->
                        val video = item.toTubeVideo()
                        if (video != null && runCatching { item.isShortFormContent }.getOrDefault(false)) {
                            found.putIfAbsent(video.id, video)
                        }
                        val url = item.uploaderUrl
                        if (!url.isNullOrBlank()) seedChannels.add(url)
                    }
            }.onFailure { logError("shorts/$seed", it) }
            channelsBySeed.add(seedChannels.distinct())

            if (found.size >= limit) return found.values.take(limit)
        }

        // Se alternan canales de cada búsqueda para que el feed no quede
        // monopolizado por un solo canal ni por un solo tema.
        val channels = ArrayList<String>()
        var index = 0
        val maxChannels = (limit / 4).coerceIn(8, 16)
        while (channels.size < maxChannels) {
            var added = false
            for (list in channelsBySeed) {
                if (index < list.size) {
                    val url = list[index]
                    if (url !in channels) channels.add(url)
                    if (channels.size == maxChannels) break
                    added = true
                }
            }
            if (!added) break
            index++
        }

        // La pestaña "Shorts" de cada canal es la fuente fiable. Se limita el
        // número de canales para no encadenar demasiadas peticiones.
        for (channelUrl in channels) {
            if (found.size >= limit) break
            runCatching {
                channelShorts(channelUrl, limit = 6)
                    .forEach { found.putIfAbsent(it.id, it) }
            }.onFailure { logError("shorts tab/$channelUrl", it) }
        }

        return found.values.take(limit)
    }

    /** Últimos videos subidos por un canal (usado por la pestaña Suscripciones). */
    fun channelVideos(channelUrl: String, limit: Int = 8): List<TubeVideo> {
        if (channelUrl.isBlank()) return emptyList()
        // ChannelExtractor ya no es un listado: los videos viven en la pestaña
        // "videos" del canal (ChannelTabExtractor).
        val extractor = channelTabExtractor(channelUrl, ChannelTabs.VIDEOS)
        extractor.fetchPage()
        return videoPages(extractor, limit)
    }

    /** Shorts públicos de un canal (pestaña "Shorts" del canal). */
    fun channelShorts(channelUrl: String, limit: Int = 12): List<TubeVideo> {
        if (channelUrl.isBlank()) return emptyList()
        val extractor = channelTabExtractor(channelUrl, ChannelTabs.SHORTS)
        extractor.fetchPage()
        return extractor.initialPage.items
            .asSequence()
            .filterIsInstance<StreamInfoItem>()
            .mapNotNull { it.toTubeVideo() }
            .take(limit)
            .toList()
    }

    private fun channelTabExtractor(channelUrl: String, tab: String): ChannelTabExtractor {
        val channelId = service.channelLHFactory.getId(channelUrl)
        return service.getChannelTabExtractorFromId(channelId, tab).inTubeLocale()
    }

    fun channelTabs(channelUrl: String): Map<TubeChannelTab, ListLinkHandler> {
        if (channelUrl.isBlank()) return emptyMap()
        val extractor = service.getChannelExtractor(channelUrl).inTubeLocale()
        extractor.fetchPage()
        return mapChannelTabs(extractor.tabs)
    }

    fun channelTabPage(tab: TubeChannelTab, handler: ListLinkHandler, cursor: Page? = null): TubeChannelPage {
        val extractor = service.getChannelTabExtractor(handler).inTubeLocale()
        val page = if (cursor == null) {
            extractor.fetchPage()
            extractor.initialPage
        } else {
            extractor.getPage(cursor)
        }
        val nextPage = page.nextPage.takeIf { Page.isValid(it) }
        if (page.items.isEmpty() && nextPage == null) {
            page.errors.firstOrNull()?.let { throw IOException("No se pudo leer la página del canal", it) }
        }
        val items = if (tab == TubeChannelTab.PLAYLISTS) {
            page.items.filterIsInstance<PlaylistInfoItem>().mapNotNull { item ->
                val id = YouTubePlaylistLink.browseId(item.url.orEmpty())?.removePrefix("VL") ?: return@mapNotNull null
                TubeChannelItem.Playlist(
                    id, item.name.orEmpty().ifBlank { "Playlist de YouTube" },
                    item.thumbnails.orEmpty().maxByOrNull { it.height }?.url.orEmpty(), item.streamCount
                )
            }
        } else {
            page.items.filterIsInstance<StreamInfoItem>().mapNotNull { item ->
                item.toTubeVideo()?.let { TubeChannelItem.Video(it) }
            }
        }
        return TubeChannelPage(items, nextPage)
    }

    /**
     * Feed temático oficial de YouTube. Los ids válidos en NewPipeExtractor son
     * "live", "trending_gaming", "trending_podcasts_episodes", etc. Si YouTube
     * los rompe o no están disponibles para el país, el llamador cae a
     * [searchVideos].
     */
    fun kioskVideos(kioskId: String, limit: Int = 40): List<TubeVideo> {
        val extractor: KioskExtractor<*> = service.kioskList.getExtractorById(kioskId, null).inTubeLocale()
        extractor.fetchPage()
        return videoPages(extractor, limit)
    }

    private fun videoPages(extractor: ListExtractor<*>, limit: Int, includeShorts: Boolean = false): List<TubeVideo> {
        if (limit <= 0) return emptyList()
        val videos = LinkedHashMap<String, TubeVideo>()
        var page = extractor.initialPage
        repeat(5) { index ->
            for (item in page.items.filterIsInstance<StreamInfoItem>()) {
                if (!includeShorts && item.isShortFormContent) continue
                val video = item.toTubeVideo() ?: continue
                videos.putIfAbsent(video.id, video)
                if (videos.size >= limit) return videos.values.toList()
            }
            if (index == 4 || !page.hasNextPage() || Thread.currentThread().isInterrupted) return videos.values.toList()
            page = try {
                extractor.getPage(page.nextPage)
            } catch (e: InterruptedException) {
                throw e
            } catch (e: Exception) {
                logError("videos/continuación", e)
                return videos.values.toList()
            }
        }
        return videos.values.toList()
    }

    fun relatedVideos(videoId: String, limit: Int = 20): List<TubeVideo> {
        val extractor = service.getStreamExtractor("https://www.youtube.com/watch?v=$videoId").inTubeLocale()
        extractor.fetchPage()
        return extractor.relatedItems?.items.orEmpty().asSequence()
            .filterIsInstance<StreamInfoItem>()
            .mapNotNull { it.toTubeVideo() }
            .filter { it.id != videoId }
            .distinctBy { it.id }
            .take(limit)
            .toList()
    }

    /** Extrae el id de 11 caracteres de cualquier variante de URL de YouTube. */
    fun extractVideoId(url: String?): String? =
        url?.let { videoIdRegex.find(it)?.groupValues?.getOrNull(1) }

    private fun StreamInfoItem.toTubeVideo(): TubeVideo? {
        val videoId = extractVideoId(url) ?: return null
        val title = name?.trim().orEmpty().ifBlank { return null }
        val bestThumb = thumbnails?.maxByOrNull { it.height }?.url
        val thumb = bestThumb?.takeIf { it.isNotBlank() }
            ?: "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"

        return TubeVideo(
            id = videoId,
            title = title,
            channel = uploaderName?.removeSuffix(" - Topic")?.trim().orEmpty()
                .ifBlank { "YouTube" },
            thumbnail = thumb,
            views = formatViewCount(viewCount),
            published = relativeSpanishDate(runCatching { uploadDate }.getOrNull())
                ?: textualUploadDate?.trim().orEmpty(),
            durationText = formatDurationSeconds(duration.toInt()),
            durationSeconds = duration.toInt().coerceAtLeast(0),
            channelUrl = uploaderUrl.orEmpty().trim(),
            channelAvatar = uploaderAvatars?.maxByOrNull { it.height }?.url.orEmpty()
        )
    }

    /**
     * NewPipe devuelve la fecha relativa tal como la manda YouTube ("5 years
     * ago"). Acá se calcula en español a partir de la fecha real.
     */
    internal fun relativeSpanishDate(date: DateWrapper?): String? {
        val instant = runCatching { date?.instant }.getOrNull() ?: return null
        val elapsedMs = (System.currentTimeMillis() - instant.toEpochMilli()).coerceAtLeast(0L)
        val minutes = elapsedMs / 60_000L
        val hours = minutes / 60L
        val days = hours / 24L
        val weeks = days / 7L
        val months = days / 30L
        val years = days / 365L
        return when {
            minutes < 1L -> "hace un momento"
            hours < 1L -> "hace $minutes ${plural(minutes, "minuto", "minutos")}"
            days < 1L -> "hace $hours ${plural(hours, "hora", "horas")}"
            weeks < 1L -> "hace $days ${plural(days, "día", "días")}"
            months < 1L -> "hace $weeks ${plural(weeks, "semana", "semanas")}"
            years < 1L -> "hace $months ${plural(months, "mes", "meses")}"
            else -> "hace $years ${plural(years, "año", "años")}"
        }
    }

    private fun plural(value: Long, singular: String, plural: String): String =
        if (value == 1L) singular else plural

    private fun formatViewCount(count: Long): String {
        if (count <= 0L) return ""
        return when {
            count >= 1_000_000_000L -> "${compact(count / 1_000_000_000.0)} mil M de vistas"
            count >= 1_000_000L -> "${compact(count / 1_000_000.0)} M de vistas"
            count >= 1_000L -> "${compact(count / 1_000.0)} mil vistas"
            count == 1L -> "1 vista"
            else -> "$count vistas"
        }
    }

    private fun compact(value: Double): String =
        if (value >= 10 || value % 1.0 == 0.0) {
            "%.0f".format(value)
        } else {
            "%.1f".format(value)
        }

    /** Normaliza títulos para detectar duplicados entre búsquedas distintas. */
    fun normalizedTitle(title: String): String =
        title.lowercase()
            .replace(duplicateSuffixRegex, "")
            .replace(Regex("""[^a-z0-9áéíóúüñ]+"""), " ")
            .trim()

    fun logError(where: String, error: Throwable) {
        Log.w(TAG, "$where falló: ${error.message}", error)
    }
}
