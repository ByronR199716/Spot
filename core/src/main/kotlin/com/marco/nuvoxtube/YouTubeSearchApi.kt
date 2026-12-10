package com.marco.nuvoxtube

import com.marco.nuvox.data.OkHttpDownloaderImpl
import com.marco.nuvox.data.YouTubePlaylistLink
import com.marco.nuvox.util.PlatformLog as Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull
import org.schabi.newpipe.extractor.Extractor
import org.schabi.newpipe.extractor.ListExtractor
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.Page
import org.schabi.newpipe.extractor.channel.ChannelInfoItem
import org.schabi.newpipe.extractor.channel.tabs.ChannelTabExtractor
import org.schabi.newpipe.extractor.channel.tabs.ChannelTabs
import org.schabi.newpipe.extractor.kiosk.KioskExtractor
import org.schabi.newpipe.extractor.linkhandler.ListLinkHandler
import org.schabi.newpipe.extractor.localization.ContentCountry
import org.schabi.newpipe.extractor.localization.DateWrapper
import org.schabi.newpipe.extractor.localization.Localization
import org.schabi.newpipe.extractor.search.SearchExtractor
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeSearchQueryHandlerFactory
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeTrendingMusicLinkHandlerFactory
import org.schabi.newpipe.extractor.playlist.PlaylistInfoItem
import org.schabi.newpipe.extractor.stream.Description
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.StreamType
import java.io.IOException
import java.util.Locale

data class TubeVideoDetails(
    val description: String = "",
    val views: String = "",
    val published: String = "",
    val channel: String = "",
    val channelUrl: String = "",
    val channelAvatar: String = "",
    val subscriberCount: String = "",
    val likeCount: String = "",
    val related: List<TubeVideo> = emptyList(),
    val isLive: Boolean = false
)

/**
 * Búsqueda general de YouTube usando el mismo motor de extracción que `:core`
 * (NewPipeExtractor), pero sobre el buscador de YouTube y no YouTube Music.
 *
 * `:core` usa YouTube Music, cuyo buscador devuelve casi sólo canciones con
 * carátula estática. Aquí se usa el buscador normal para que las pastillas
 * ("Novedades", "En directo", "Videojuegos", "Infantil"…) muestren videos
 * reales de YouTube.
 *
 * Las funciones no suspendibles son bloqueantes y se llaman desde `Dispatchers.IO`.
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

    /** Prioriza las suscripciones y completa el feed con contenido del catálogo configurado. */
    suspend fun searchShorts(
        query: String = "",
        limit: Int = 30,
        subscriptions: List<TubeSubscription> = emptyList()
    ): List<TubeVideo> = prioritizedShorts(
        subscriptions = subscriptions,
        limit = limit,
        loadSubscription = { subscription ->
            shortsSource("shorts/suscripción ${subscription.channel}") {
                val url = subscription.channelUrl.trim().ifBlank {
                    findSubscribedChannel(subscription.channel).orEmpty()
                }
                channelShorts(url, limit = 8)
            }.orEmpty()
        },
        discover = { remaining, knownIds -> discoverShorts(query.trim(), remaining, knownIds) }
    )

    private suspend fun discoverShorts(
        query: String,
        limit: Int,
        knownIds: Set<String>
    ): List<TubeVideo> = coroutineScope {
        val candidates = if (query.isNotEmpty()) {
            shortsSource("shorts/búsqueda") { shortsSearchCandidates(query) }.orEmpty()
        } else {
            val locale = NewPipe.getPreferredLocalization()
            val country = Locale.forLanguageTag("und-${NewPipe.getPreferredContentCountry().countryCode}")
                .getDisplayCountry(Locale.forLanguageTag(locale.localizationCode))
            val localSearch = async {
                shortsSource("shorts/búsqueda regional") { shortsSearchCandidates(country) }.orEmpty()
            }
            val trending = async {
                shortsSource("shorts/tendencias") {
                    val extractor = service.kioskList
                        .getExtractorById(YoutubeTrendingMusicLinkHandlerFactory.KIOSK_ID, null)
                        .inShortsLocale()
                    extractor.fetchPage()
                    extractor.initialPage.items.filterIsInstance<StreamInfoItem>()
                }.orEmpty()
            }
            val regional = localSearch.await()
            regional.take(4) + trending.await() + regional.drop(4)
        }

        val direct = candidates.asSequence()
            .filter { it.isShortFormContent || it.url.orEmpty().contains("/shorts/") }
            .mapNotNull { it.toTubeVideo() }
            .filter { it.id !in knownIds }
            .distinctBy { it.id }
            .take(limit)
            .toList()
        if (direct.size == limit) return@coroutineScope direct

        val seen = direct.mapTo(knownIds.toMutableSet()) { it.id }
        val channels = candidates.mapNotNull { it.uploaderUrl?.trim()?.trimEnd('/')?.takeIf(String::isNotEmpty) }
            .distinct()
        val expanded = loadShortsChannels(channels, limit - direct.size) { url ->
            shortsSource("shorts/canal") { channelShorts(url, limit = 8) }
                .orEmpty().filter { it.id !in seen }
        }
        direct + expanded
    }

    private fun shortsSearchCandidates(query: String): List<StreamInfoItem> {
        if (query.isBlank()) return emptyList()
        val extractor = service.getSearchExtractor(query).inShortsLocale()
        extractor.fetchPage()
        return extractor.initialPage.items.filterIsInstance<StreamInfoItem>()
    }

    private fun findSubscribedChannel(name: String): String? {
        if (name.isBlank()) return null
        val extractor = service.getSearchExtractor(name, listOf(YoutubeSearchQueryHandlerFactory.CHANNELS), "")
            .inShortsLocale()
        extractor.fetchPage()
        return extractor.initialPage.items.filterIsInstance<ChannelInfoItem>()
            .firstOrNull { it.name?.trim().equals(name.trim(), ignoreCase = true) }?.url
    }

    private suspend fun <T> shortsSource(label: String, load: () -> T): T? =
        withTimeoutOrNull(1_800L) {
            try {
                OkHttpDownloaderImpl.cancellableExtraction(load)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logError(label, e)
                null
            }
        }

    private fun <T : Extractor> T.inShortsLocale(): T = apply {
        forceLocalization(NewPipe.getPreferredLocalization())
        forceContentCountry(NewPipe.getPreferredContentCountry())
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
        val extractor = channelTabExtractor(channelUrl, ChannelTabs.SHORTS).inShortsLocale()
        extractor.fetchPage()
        return extractor.initialPage.items
            .asSequence()
            .filterIsInstance<StreamInfoItem>()
            .mapNotNull { it.toTubeVideo()?.copy(isShortForm = true) }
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

    fun videoDetails(videoId: String, relatedLimit: Int = 20): TubeVideoDetails {
        val extractor = service.getStreamExtractor("https://www.youtube.com/watch?v=$videoId").inTubeLocale()
        extractor.fetchPage()
        val rawDesc = runCatching { extractor.description }.getOrNull()
        val description = rawDesc?.let { desc ->
            val content = desc.content.orEmpty()
            if (desc.type == Description.HTML) YouTubeCommentsApi.htmlToPlainText(content) else content.trim()
        }.orEmpty()
        val uploadDate = runCatching { extractor.uploadDate }.getOrNull()
        val published = relativeSpanishDate(uploadDate)
            ?: runCatching { extractor.textualUploadDate }.getOrNull()?.trim().orEmpty()
        val views = runCatching { extractor.viewCount }.getOrDefault(-1L)
            .let { if (it > 0L) formatViewCount(it) else "" }
        val channel = runCatching { extractor.uploaderName }.getOrNull()
            ?.removeSuffix(" - Topic")?.trim().orEmpty()
        val channelUrl = runCatching { extractor.uploaderUrl }.getOrNull()?.trim().orEmpty()
        val channelAvatar = runCatching { extractor.uploaderAvatars }.getOrNull()
            ?.maxByOrNull { it.height }?.url.orEmpty()
        val subscriberCount = runCatching { extractor.uploaderSubscriberCount }.getOrDefault(-1L)
            .let(::formatSubscriberCount)
        val likeCount = runCatching { extractor.likeCount }.getOrDefault(-1L)
            .let(::formatCompactCount)
        val streamType = runCatching { extractor.streamType }.getOrNull()
        val isLive = streamType == StreamType.LIVE_STREAM || streamType == StreamType.AUDIO_LIVE_STREAM
        val related = runCatching { extractor.relatedItems?.items }.getOrNull().orEmpty().asSequence()
            .filterIsInstance<StreamInfoItem>()
            .mapNotNull { it.toTubeVideo() }
            .filter { it.id != videoId }
            .distinctBy { it.id }
            .take(relatedLimit)
            .toList()
        return TubeVideoDetails(
            description = description,
            views = views,
            published = published,
            channel = channel,
            channelUrl = channelUrl,
            channelAvatar = channelAvatar,
            subscriberCount = subscriberCount,
            likeCount = likeCount,
            related = related,
            isLive = isLive
        )
    }

    fun relatedVideos(videoId: String, limit: Int = 20): List<TubeVideo> =
        videoDetails(videoId, limit).related

    /** Extrae el id de 11 caracteres de cualquier variante de URL de YouTube. */
    fun extractVideoId(url: String?): String? =
        url?.let { videoIdRegex.find(it)?.groupValues?.getOrNull(1) }

    private fun StreamInfoItem.toTubeVideo(): TubeVideo? {
        val videoId = extractVideoId(url) ?: return null
        val title = name?.trim().orEmpty().ifBlank { return null }
        val bestThumb = thumbnails?.maxByOrNull { it.height }?.url
        val thumb = bestThumb?.takeIf { it.isNotBlank() }
            ?: "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"
        val date = runCatching { uploadDate }.getOrNull()
        val live = streamType == StreamType.LIVE_STREAM || streamType == StreamType.AUDIO_LIVE_STREAM

        return TubeVideo(
            id = videoId,
            title = title,
            channel = uploaderName?.removeSuffix(" - Topic")?.trim().orEmpty()
                .ifBlank { "YouTube" },
            thumbnail = thumb,
            views = formatViewCount(viewCount),
            published = relativeSpanishDate(date)
                ?: textualUploadDate?.trim().orEmpty(),
            durationText = if (live) "EN VIVO" else formatDurationSeconds(duration.toInt()),
            durationSeconds = if (live) 0 else duration.toInt().coerceAtLeast(0),
            channelUrl = uploaderUrl.orEmpty().trim(),
            channelAvatar = uploaderAvatars?.maxByOrNull { it.height }?.url.orEmpty(),
            publishedAtMs = runCatching { date?.instant?.toEpochMilli() }.getOrNull(),
            isShortForm = !live && (isShortFormContent || url.orEmpty().contains("/shorts/")),
            isLive = live
        )
    }

    /**
     * NewPipe devuelve la fecha relativa tal como la manda YouTube ("5 years
     * ago"). Acá se calcula en español a partir de la fecha real.
     */
    internal fun relativeSpanishDate(date: DateWrapper?): String? {
        val instant = runCatching { date?.instant }.getOrNull() ?: return null
        val elapsedMs = (System.currentTimeMillis() - instant.toEpochMilli()).coerceAtLeast(0L)
        return formatPublishedAge(elapsedMs / 60_000L)
    }

    internal fun formatPublishedAge(minutes: Long): String {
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

    internal fun formatViewCount(count: Long): String {
        if (count <= 0L) return ""
        return when {
            count >= 999_500_000L -> "${compact(count / 1_000_000_000.0)} mil M de vistas"
            count >= 999_500L -> "${compact(count / 1_000_000.0)} M de vistas"
            count >= 1_000L -> "${compact(count / 1_000.0)} mil vistas"
            count == 1L -> "1 vista"
            else -> "$count vistas"
        }
    }

    internal fun formatSubscriberCount(count: Long): String {
        if (count <= 0L) return ""
        val num = formatCompactCount(count)
        return if (count == 1L) "1 suscriptor" else "$num suscriptores"
    }

    fun formatCompactCount(count: Long): String {
        if (count <= 0L) return ""
        return when {
            count >= 999_500_000L -> "${compact(count / 1_000_000_000.0)} mil M"
            count >= 999_500L -> "${compact(count / 1_000_000.0)} M"
            count >= 1_000L -> "${compact(count / 1_000.0)} mil"
            else -> count.toString()
        }
    }

    private fun compact(value: Double): String =
        if (value >= 10 || value % 1.0 == 0.0) {
            String.format(java.util.Locale.forLanguageTag("es-AR"), "%.0f", value)
        } else {
            String.format(java.util.Locale.forLanguageTag("es-AR"), "%.1f", value)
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
