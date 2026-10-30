package com.marco.nuvox.data

import com.marco.nuvox.util.PlatformLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

// Descubrimiento de podcasts para "Agregar podcast" y catálogo inicial.
//
// Vive en su propio archivo (:core) para mantener Kotlin/JVM puro.
// No usa la cookie de sesión: las dos llamadas funcionan sin loguearse.
//
//  - searchPodcasts(): búsqueda FILTRADA a podcasts. Un resultado cuenta
//    como podcast si su browseId empieza con "MPSP".
//  - getPodcastIdeas(): sugerencias para seguir, armadas con búsquedas filtradas a podcasts
//    en español de toda la región (Latinoamérica y España). No se fija ningún país (sin "gl"):
//    el idioma lo asegura hl = "es-419" y la variedad sale de las consultas.
data class PodcastIdeaSection(
    val title: String,
    val podcasts: List<PodcastResult>
)

data class PodcastSearchResults(
    val shows: List<PodcastResult>,
    val episodes: List<SearchResult>
)

object PodcastDiscovery {

    private const val TAG = "NuvoxPodcast"

    private const val SEARCH_URL = "https://music.youtube.com/youtubei/v1/search?prettyPrint=false"
    private const val BROWSE_URL = "https://music.youtube.com/youtubei/v1/browse?prettyPrint=false"

    private const val CLIENT_NAME = "WEB_REMIX"
    private const val CLIENT_VERSION = "1.20240101.01.00"
    private const val HL = "es-419"

    // Filtro "Podcasts" del buscador
    private const val PODCASTS_FILTER_PARAMS = "EgWKAQJQAWoMEAMQBBAJEA4QChAF"

    // Página de Podcasts de YT Music.
    private const val PODCASTS_HOME_BROWSE_ID = "FEmusic_non_music_audio"

    // Los programas (no los episodios) tienen browseId con este prefijo.
    private const val PODCAST_BROWSE_PREFIX = "MPSP"

    private const val CONNECT_TIMEOUT_MS = 8_000
    private const val READ_TIMEOUT_MS = 15_000

    // Textos de tipo que YT Music antepone al subtítulo y no sirven como dato.
    private val TYPE_LABELS = setOf("podcast", "pódcast", "programa", "show", "podcasts")

    // Solo idioma (hl), sin país (gl): un gl fijo recorta el catálogo de podcasts al de ese país.
    private fun buildContext(): JSONObject = JSONObject().put(
        "client",
        JSONObject()
            .put("clientName", CLIENT_NAME)
            .put("clientVersion", CLIENT_VERSION)
            .put("hl", HL)
    )

    private fun postJson(url: String, payload: JSONObject): String? {
        val connection = URL(url).openConnection() as HttpURLConnection
        return try {
            connection.requestMethod = "POST"
            connection.connectTimeout = CONNECT_TIMEOUT_MS
            connection.readTimeout = READ_TIMEOUT_MS
            connection.setRequestProperty("Content-Type", "application/json")
            connection.doOutput = true
            OutputStreamWriter(connection.outputStream, Charsets.UTF_8).use {
                it.write(payload.toString())
            }
            if (connection.responseCode == 200) {
                connection.inputStream.bufferedReader().use { it.readText() }
            } else {
                val body = try {
                    connection.errorStream?.bufferedReader()?.use { it.readText() }
                } catch (e: Exception) {
                    null
                }
                PlatformLog.e(TAG, "Error en servidor ($url): ${connection.responseCode}, body=${body?.take(500)}")
                null
            }
        } finally {
            connection.disconnect()
        }
    }

    // --- Helpers de JSON ---------------------------------------------------

    private fun collectObjects(node: Any?, key: String, out: MutableList<JSONObject>) {
        when (node) {
            is JSONObject -> {
                if (node.has(key)) node.optJSONObject(key)?.let { out.add(it) }
                for (k in node.keys()) collectObjects(node.opt(k), key, out)
            }

            is JSONArray -> {
                for (i in 0 until node.length()) collectObjects(node.opt(i), key, out)
            }
        }
    }

    private fun runTexts(runs: JSONArray?): List<String> {
        if (runs == null) return emptyList()
        val list = mutableListOf<String>()
        for (i in 0 until runs.length()) {
            val t = runs.optJSONObject(i)?.optString("text")?.trim().orEmpty()
            if (t.isNotBlank()) list.add(t)
        }
        return list
    }

    private fun cleanSubtitle(runs: List<String>): String {
        val nonBullet = runs.filter { it != "•" && it != "·" && it != "|" }
        val filtered = nonBullet.filter { it.lowercase() !in TYPE_LABELS }
        val chosen = filtered.ifEmpty { nonBullet }
        return chosen.firstOrNull().orEmpty()
    }

    private fun thumbnailOf(renderer: JSONObject?): String {
        val thumbnails = renderer
            ?.optJSONObject("musicThumbnailRenderer")
            ?.optJSONObject("thumbnail")
            ?.optJSONArray("thumbnails")
            ?: renderer
                ?.optJSONObject("thumbnail")
                ?.optJSONArray("thumbnails")
            ?: renderer
                ?.optJSONArray("thumbnails") ?: return ""
        if (thumbnails.length() == 0) return ""
        val last = thumbnails.optJSONObject(thumbnails.length() - 1) ?: return ""
        return last.optString("url").orEmpty()
    }

    private fun podcastBrowseId(item: JSONObject): String? =
        item.optJSONObject("navigationEndpoint")
            ?.optJSONObject("browseEndpoint")
            ?.optString("browseId")
            ?.takeIf { it.startsWith(PODCAST_BROWSE_PREFIX) }

    // Fila de resultado de búsqueda (o lista vertical).
    private fun parseResponsive(item: JSONObject): PodcastResult? {
        val browseId = podcastBrowseId(item) ?: return null
        val flexColumns = item.optJSONArray("flexColumns")
        val title = flexColumns?.optJSONObject(0)
            ?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")
            ?.optJSONObject("text")
            ?.optJSONArray("runs")?.optJSONObject(0)?.optString("text")
            ?.takeIf { it.isNotBlank() } ?: return null
        val subtitleTexts = runTexts(
            flexColumns.optJSONObject(1)
                ?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")
                ?.optJSONObject("text")
                ?.optJSONArray("runs")
        )
        return PodcastResult(
            browseId = browseId,
            title = title,
            subtitle = cleanSubtitle(subtitleTexts),
            thumbnail = thumbnailOf(item.optJSONObject("thumbnail"))
        )
    }

    // Tarjeta de carrusel (página de Podcasts).
    private fun parseTwoRow(item: JSONObject): PodcastResult? {
        val browseId = podcastBrowseId(item) ?: return null
        val title = item.optJSONObject("title")
            ?.optJSONArray("runs")?.optJSONObject(0)?.optString("text")
            ?.takeIf { it.isNotBlank() } ?: return null
        val subtitleTexts = runTexts(item.optJSONObject("subtitle")?.optJSONArray("runs"))
        val thumbnail = thumbnailOf(item.optJSONObject("thumbnailRenderer")).ifBlank {
            thumbnailOf(item.optJSONObject("thumbnail"))
        }
        return PodcastResult(
            browseId = browseId,
            title = title,
            subtitle = cleanSubtitle(subtitleTexts),
            thumbnail = thumbnail
        )
    }

    private fun parseAnyPodcastEntry(entry: JSONObject): PodcastResult? =
        entry.optJSONObject("musicTwoRowItemRenderer")?.let { parseTwoRow(it) }
            ?: entry.optJSONObject("musicResponsiveListItemRenderer")?.let { parseResponsive(it) }

    // --- Búsqueda de podcasts ---------------------------------------------

    suspend fun searchPodcasts(query: String): List<PodcastResult> = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.isBlank()) return@withContext emptyList()

        val filtered = runSearch(trimmed, PODCASTS_FILTER_PARAMS)
        if (filtered.isNotEmpty()) return@withContext filtered

        PlatformLog.d(TAG, "Búsqueda filtrada sin podcasts para \"$trimmed\" -> se reintenta sin filtro")
        runSearch(trimmed, null)
    }

    private fun runSearch(query: String, params: String?): List<PodcastResult> {
        return try {
            val payload = JSONObject()
                .put("context", buildContext())
                .put("query", query)
            if (params != null) payload.put("params", params)

            val response = postJson(SEARCH_URL, payload) ?: return emptyList()
            val root = JSONObject(response)

            val rows = mutableListOf<JSONObject>()
            collectObjects(root, "musicResponsiveListItemRenderer", rows)
            val results = rows.mapNotNull { parseResponsive(it) }.distinctBy { it.browseId }

            PlatformLog.d(
                TAG,
                "Búsqueda de podcasts \"$query\" (filtro=${params != null}): " +
                        "${rows.size} filas, ${results.size} podcasts"
            )
            if (results.isEmpty() && params != null) {
                PlatformLog.d(
                    TAG,
                    "Filtro de podcasts sin resultados -> root.keys=${root.keys().asSequence().toList()}, " +
                            "crudo (primeros 1500 chars): ${response.take(1500)}"
                )
            }
            results
        } catch (e: Exception) {
            PlatformLog.e(TAG, "Fallo buscando podcasts: ${e.message}", e)
            emptyList()
        }
    }

    suspend fun searchPodcastsAndEpisodes(query: String): PodcastSearchResults = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.isBlank()) return@withContext PodcastSearchResults(emptyList(), emptyList())

        val filtered = runSearchExtended(trimmed, PODCASTS_FILTER_PARAMS)
        val shows = filtered.first.toMutableList()
        val episodes = filtered.second.toMutableList()

        if (shows.isEmpty() || episodes.isEmpty()) {
            val unfiltered = runSearchExtended(trimmed, null)
            if (shows.isEmpty()) shows.addAll(unfiltered.first)
            if (episodes.isEmpty()) episodes.addAll(unfiltered.second)
        }

        if (episodes.isEmpty() && shows.isNotEmpty()) {
            for (show in shows.take(2)) {
                try {
                    val details = YTMusicApi.getPodcastChannelDetails(show.browseId)
                    val showEpisodes = details?.episodes?.map { ep ->
                        SearchResult(
                            videoId = ep.videoId,
                            title = ep.title,
                            artist = show.title,
                            duration = 0,
                            thumbnail = ep.thumbnail.ifBlank { show.thumbnail },
                            views = "",
                            durationText = ep.durationText ?: "",
                            publishedTime = ep.publishedText ?: ""
                        )
                    }
                    if (!showEpisodes.isNullOrEmpty()) {
                        episodes.addAll(showEpisodes)
                    }
                } catch (e: Exception) {
                    // Ignorar error al traer episodios de respaldo
                }
            }
        }

        PodcastSearchResults(
            shows = shows.distinctBy { it.browseId },
            episodes = episodes.distinctBy { it.videoId }
        )
    }

    private fun parseEpisode(item: JSONObject): SearchResult? {
        val videoId = item.optJSONObject("playlistItemData")?.optString("videoId")
            ?.takeIf { it.isNotBlank() }
            ?: item.optJSONObject("overlay")
                ?.optJSONObject("musicItemThumbnailOverlayRenderer")
                ?.optJSONObject("content")
                ?.optJSONObject("musicPlayButtonRenderer")
                ?.optJSONObject("playNavigationEndpoint")
                ?.optJSONObject("watchEndpoint")
                ?.optString("videoId")?.takeIf { it.isNotBlank() }
            ?: item.optJSONObject("navigationEndpoint")
                ?.optJSONObject("watchEndpoint")
                ?.optString("videoId")?.takeIf { it.isNotBlank() }
            ?: return null

        val flexColumns = item.optJSONArray("flexColumns")
        val title = flexColumns?.optJSONObject(0)
            ?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")
            ?.optJSONObject("text")
            ?.optJSONArray("runs")?.optJSONObject(0)?.optString("text")
            ?.takeIf { it.isNotBlank() } ?: "Episodio"

        val subtitleRuns = runTexts(
            flexColumns?.optJSONObject(1)
                ?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")
                ?.optJSONObject("text")
                ?.optJSONArray("runs")
        )
        val author = cleanSubtitle(subtitleRuns)

        var durationText = ""
        var publishedTime = ""
        for (run in subtitleRuns) {
            val t = run.trim()
            if (Regex("""\d+:\d{2}""").containsMatchIn(t) || t.contains("min") || t.contains("hora")) {
                durationText = t
            } else if (t.startsWith("hace") || t.contains("ayer") || t.contains("hoy") || Regex("""\d{1,2}\s+\w+""").containsMatchIn(t)) {
                publishedTime = t
            }
        }

        val thumb = thumbnailOf(item.optJSONObject("thumbnailRenderer")).ifBlank {
            thumbnailOf(item.optJSONObject("thumbnail"))
        }

        return SearchResult(
            videoId = videoId,
            title = title,
            artist = author,
            duration = 0,
            thumbnail = thumb,
            views = "",
            durationText = durationText,
            publishedTime = publishedTime
        )
    }

    private fun parseMultiRowEpisode(item: JSONObject): SearchResult? {
        val videoId = item.optJSONObject("onTap")
            ?.optJSONObject("watchEndpoint")?.optString("videoId")?.takeIf { it.isNotBlank() }
            ?: item.optJSONObject("playbackEndpoint")
                ?.optJSONObject("watchEndpoint")?.optString("videoId")?.takeIf { it.isNotBlank() }
            ?: return null

        val title = item.optJSONObject("title")
            ?.optJSONArray("runs")?.optJSONObject(0)?.optString("text")
            ?.takeIf { it.isNotBlank() } ?: "Episodio"

        val subtitleRuns = runTexts(item.optJSONObject("subtitle")?.optJSONArray("runs"))
        val channel = subtitleRuns.firstOrNull() ?: "Podcast"
        val secondRuns = runTexts(item.optJSONObject("secondSubtitle")?.optJSONArray("runs"))

        var durationText = ""
        var publishedTime = ""
        for (run in (subtitleRuns + secondRuns)) {
            val t = run.trim()
            if (Regex("""\d+:\d{2}""").containsMatchIn(t) || t.contains("min") || t.contains("hora")) {
                durationText = t
            } else if (t.startsWith("hace") || t.contains("ayer") || t.contains("hoy") || Regex("""\d{1,2}\s+\w+""").containsMatchIn(t)) {
                publishedTime = t
            }
        }

        val thumb = thumbnailOf(item.optJSONObject("thumbnail"))

        return SearchResult(
            videoId = videoId,
            title = title,
            artist = channel,
            duration = 0,
            thumbnail = thumb,
            views = "",
            durationText = durationText,
            publishedTime = publishedTime
        )
    }

    private fun runSearchExtended(query: String, params: String?): Pair<List<PodcastResult>, List<SearchResult>> {
        return try {
            val payload = JSONObject()
                .put("context", buildContext())
                .put("query", query)
            if (params != null) payload.put("params", params)

            val response = postJson(SEARCH_URL, payload) ?: return emptyList<PodcastResult>() to emptyList<SearchResult>()
            val root = JSONObject(response)

            val shows = mutableListOf<PodcastResult>()
            val episodes = mutableListOf<SearchResult>()

            val rows = mutableListOf<JSONObject>()
            collectObjects(root, "musicResponsiveListItemRenderer", rows)
            for (row in rows) {
                val show = parseResponsive(row)
                if (show != null) {
                    shows.add(show)
                } else {
                    val ep = parseEpisode(row)
                    if (ep != null) episodes.add(ep)
                }
            }

            val twoRows = mutableListOf<JSONObject>()
            collectObjects(root, "musicTwoRowItemRenderer", twoRows)
            for (tr in twoRows) {
                parseTwoRow(tr)?.let { shows.add(it) }
            }

            val multiRows = mutableListOf<JSONObject>()
            collectObjects(root, "musicMultiRowListItemRenderer", multiRows)
            for (mr in multiRows) {
                parseMultiRowEpisode(mr)?.let { episodes.add(it) }
            }

            shows.distinctBy { it.browseId } to episodes.distinctBy { it.videoId }
        } catch (e: Exception) {
            PlatformLog.e(TAG, "Fallo en runSearchExtended: ${e.message}", e)
            emptyList<PodcastResult>() to emptyList<SearchResult>()
        }
    }

    // --- Ideas para seguir (podcasts en español de toda la región) ---

    private const val IDEAS_TTL_MS = 4 * 60 * 60 * 1000L

    private data class CachedIdeas(val sections: List<PodcastIdeaSection>, val fetchedAtMs: Long)

    @Volatile
    private var cachedIdeas: CachedIdeas? = null

    private const val IDEAS_EMPTY_RETRY_MS = 10 * 60 * 1000L

    @Volatile
    private var lastEmptyIdeasAtMs = 0L

    suspend fun getPodcastIdeas(forceRefresh: Boolean = false): List<PodcastIdeaSection> =
        withContext(Dispatchers.IO) {
            val cached = cachedIdeas
            val now = System.currentTimeMillis()
            if (!forceRefresh && cached != null && now - cached.fetchedAtMs < IDEAS_TTL_MS) {
                return@withContext cached.sections
            }
            if (!forceRefresh && cached == null &&
                lastEmptyIdeasAtMs != 0L && now - lastEmptyIdeasAtMs < IDEAS_EMPTY_RETRY_MS
            ) {
                return@withContext emptyList()
            }
            val fresh = fetchIdeas()
            if (fresh.isNotEmpty()) {
                cachedIdeas = CachedIdeas(fresh, now)
                lastEmptyIdeasAtMs = 0L
            } else {
                lastEmptyIdeasAtMs = now
            }
            fresh
        }

    // Consultas curadas en español para toda la región. Cada par es (título de la sección, consulta).
    // La región va en el texto de la consulta, no en un filtro de país.
    private val curatedSpanishQueries = listOf(
        "Podcasts populares en español" to "podcasts populares en español",
        "Lo más escuchado en Latinoamérica" to "podcasts más escuchados latinoamérica",
        "Humor y entretenimiento" to "podcast comedia humor español",
        "Noticias y actualidad" to "podcast noticias actualidad español",
        "Historias y sociedad" to "podcast historias sociedad español",
        "Desde México" to "podcast méxico",
        "Desde España" to "podcast españa",
        "Desde Argentina" to "podcast argentina"
    )

    private suspend fun fetchIdeas(): List<PodcastIdeaSection> {
        // Las consultas son independientes: se lanzan en paralelo y se conserva el orden de la lista.
        val results = coroutineScope {
            curatedSpanishQueries.map { (secTitle, q) ->
                async(Dispatchers.IO) { secTitle to runSearch(q, PODCASTS_FILTER_PARAMS) }
            }.awaitAll()
        }

        // Un mismo programa no se repite entre secciones.
        val seen = mutableSetOf<String>()
        val curatedSections = mutableListOf<PodcastIdeaSection>()
        for ((secTitle, shows) in results) {
            val fresh = shows.filter { it.browseId !in seen }.take(10)
            seen.addAll(fresh.map { it.browseId })
            if (fresh.isNotEmpty()) {
                curatedSections.add(PodcastIdeaSection(secTitle, fresh))
            }
        }
        if (curatedSections.isNotEmpty()) {
            return curatedSections
        }
        return try {
            val payload = JSONObject()
                .put("context", buildContext())
                .put("browseId", PODCASTS_HOME_BROWSE_ID)
            val response = postJson(BROWSE_URL, payload) ?: return emptyList()
            val root = JSONObject(response)

            val sections = mutableListOf<PodcastIdeaSection>()

            // Carruseles con título ("Populares", "Nuevos episodios", etc.).
            val carousels = mutableListOf<JSONObject>()
            collectObjects(root, "musicCarouselShelfRenderer", carousels)
            for (carousel in carousels) {
                val title = carousel.optJSONObject("header")
                    ?.optJSONObject("musicCarouselShelfBasicHeaderRenderer")
                    ?.optJSONObject("title")
                    ?.optJSONArray("runs")?.optJSONObject(0)?.optString("text")
                    ?.takeIf { it.isNotBlank() } ?: "Para explorar"
                val contents = carousel.optJSONArray("contents") ?: continue
                val podcasts = mutableListOf<PodcastResult>()
                for (i in 0 until contents.length()) {
                    contents.optJSONObject(i)?.let { parseAnyPodcastEntry(it) }?.let { podcasts.add(it) }
                }
                val distinct = podcasts.distinctBy { it.browseId }
                if (distinct.isNotEmpty()) sections.add(PodcastIdeaSection(title, distinct))
            }

            // Listas verticales con título.
            val shelves = mutableListOf<JSONObject>()
            collectObjects(root, "musicShelfRenderer", shelves)
            for (shelf in shelves) {
                val title = shelf.optJSONObject("title")
                    ?.optJSONArray("runs")?.optJSONObject(0)?.optString("text")
                    ?.takeIf { it.isNotBlank() } ?: "Para explorar"
                val contents = shelf.optJSONArray("contents") ?: continue
                val podcasts = mutableListOf<PodcastResult>()
                for (i in 0 until contents.length()) {
                    contents.optJSONObject(i)?.let { parseAnyPodcastEntry(it) }?.let { podcasts.add(it) }
                }
                val distinct = podcasts.distinctBy { it.browseId }
                if (distinct.isNotEmpty()) sections.add(PodcastIdeaSection(title, distinct))
            }

            // Respaldo: si ninguna sección con título aportó programas, se juntan
            // todos los que haya en cualquier parte de la respuesta.
            if (sections.isEmpty()) {
                val all = mutableListOf<PodcastResult>()
                val twoRows = mutableListOf<JSONObject>()
                collectObjects(root, "musicTwoRowItemRenderer", twoRows)
                twoRows.mapNotNullTo(all) { parseTwoRow(it) }
                val rows = mutableListOf<JSONObject>()
                collectObjects(root, "musicResponsiveListItemRenderer", rows)
                rows.mapNotNullTo(all) { parseResponsive(it) }
                val distinct = all.distinctBy { it.browseId }
                if (distinct.isNotEmpty()) {
                    sections.add(PodcastIdeaSection("Podcasts populares", distinct))
                }
            }

            PlatformLog.d(
                TAG,
                "Ideas de podcasts (hl=$HL): ${sections.size} secciones " +
                        sections.map { "\"${it.title}\" (${it.podcasts.size})" }
            )
            if (sections.isEmpty()) {
                PlatformLog.d(
                    TAG,
                    "Página de Podcasts sin programas parseados -> root.keys=${root.keys().asSequence().toList()}, crudo: ${response.take(1500)}"
                )
            }
            sections
        } catch (e: Exception) {
            PlatformLog.e(TAG, "Fallo obteniendo ideas de podcasts: ${e.message}", e)
            emptyList()
        }
    }
}