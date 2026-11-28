package com.marco.nuvox.data

import com.marco.nuvox.util.PlatformLog
import com.marco.nuvox.util.SynchronizedCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URI
import java.net.URLEncoder
import java.util.TimeZone
import java.util.concurrent.ConcurrentHashMap
import org.schabi.newpipe.extractor.MediaFormat
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.AudioTrackType
import org.schabi.newpipe.extractor.stream.StreamInfoItem

// --- Modelos para la pantalla de artista estilo Spotify ---

data class ArtistAlbum(
    val browseId: String,
    val title: String,
    val subtitle: String,
    val thumbnail: String
)

data class ArtistDetails(
    val name: String,
    val thumbnail: String,
    val bio: String?,
    val listenersText: String?,
    val subscriberCount: String?,
    val topSongs: List<SearchResult>,
    val albums: List<ArtistAlbum>,
    val singles: List<ArtistAlbum>
)

// --- Modelos para "Moods & Genres" (grilla de "Explorar" en Buscar) ---

data class MoodGenreCategory(
    val title: String,
    val params: String,
    val colorArgb: Long
)

data class MoodGenreSection(
    val title: String,
    val categories: List<MoodGenreCategory>
)

data class MoodPlaylist(
    val browseId: String,
    val title: String,
    val subtitle: String,
    val thumbnail: String
)

// --- Modelos para el header rico de detalle de álbum/playlist de catálogo ---
data class PlaylistHeader(
    val title: String,
    val subtitleText: String,
    val viewsText: String?,
    val trackCountText: String?,
    val durationText: String?,
    val creatorName: String?,
    val creatorBrowseId: String?,
    val thumbnail: String
)

data class AlbumOrPlaylistDetails(
    val header: PlaylistHeader?,
    val tracks: List<SearchResult>
)

data class SongAlbumInfo(
    val browseId: String,
    val title: String,
    val artist: String,
    val thumbnail: String
)

data class SongCreditRole(
    val role: String,
    val names: String
)

data class SongCredits(
    val videoId: String,
    val title: String,
    val artists: String,
    val album: SongAlbumInfo?,
    val releaseDate: String?,
    val durationText: String?,
    val viewsText: String?,
    val distributorOrLabel: String?,
    val copyright: String?,
    val roles: List<SongCreditRole>,
    val rawDescription: String?
)

// --- Modelos para el catálogo real de Inicio (Home feed), estilo YT Music ---

enum class HomeItemType { SONG, PLAYLIST, ALBUM, ARTIST }

enum class HomeSectionLayout { GRID, LIST, CAROUSEL }

data class HomeItem(
    val type: HomeItemType,
    val id: String,
    val title: String,
    val subtitle: String,
    val thumbnail: String,
    val rank: Int? = null,
    val isWideThumbnail: Boolean = false,
    val colorArgb: Long? = null
)

data class HomeSection(
    val title: String,
    val layout: HomeSectionLayout,
    val items: List<HomeItem>,
    val moreBrowseId: String? = null
)

data class HomeFilterChip(
    val title: String,
    val params: String
)

// --- Modelos para la pantalla Explorar (FEmusic_explore) ---

data class ExploreShortcut(
    val title: String,
    val browseId: String,
    val params: String?,
    val iconType: String?
)

data class ExploreFeed(
    val shortcuts: List<ExploreShortcut>,
    val sections: List<HomeSection>
)

// --- Modelo para reproducción de video (Vídeos musicales de Explorar) ---

/** Pista de subtítulos externa lista para que Media3 la descargue. */
data class SubtitlePlaybackTrack(
    val url: String,
    val languageTag: String,
    val label: String,
    val mimeType: String
)

data class VideoPlaybackSources(
    val progressiveUrl: String?,
    val videoOnlyUrl: String?,
    val videoOnlyHeight: Int?,
    val audioUrl: String?,
    val subtitles: List<SubtitlePlaybackTrack> = emptyList()
)

// --- Modelos para Podcasts ---

data class PodcastResult(
    val browseId: String,
    val title: String,
    val subtitle: String,
    val thumbnail: String
)

data class PodcastEpisode(
    val videoId: String,
    val title: String,
    val description: String?,
    val durationText: String?,
    val publishedText: String?,
    val thumbnail: String
)

data class PodcastChannelDetails(
    val channelId: String,
    val name: String,
    val thumbnail: String,
    val episodes: List<PodcastEpisode>,
    val continuationToken: String? = null
)

data class PodcastEpisodesPage(
    val episodes: List<PodcastEpisode>,
    val continuationToken: String?
)

// --- Búsqueda mezclada estilo Spotify ("Todo" + filtros por tipo) ---

enum class SearchKind { SONG, VIDEO, ALBUM, PLAYLIST, ARTIST, PODCAST, EPISODE }

/**
 * Una fila de resultado de búsqueda de cualquier tipo.
 * - [id]: videoId para SONG/VIDEO/EPISODE; browseId para ALBUM/PLAYLIST/ARTIST/PODCAST.
 * - [subtitle]: ya viene armado como "Canción • Artista", "Playlist", "Álbum • Artista"...
 * - [song]: solo para lo reproducible (SONG/VIDEO/EPISODE).
 */
data class MixedSearchItem(
    val kind: SearchKind,
    val id: String,
    val title: String,
    val subtitle: String,
    val thumbnail: String,
    val song: SearchResult? = null,
    val metadataLine: String = ""
)

object YTMusicApi {

    private const val SEARCH_URL = "https://music.youtube.com/youtubei/v1/search?prettyPrint=false"
    private const val BROWSE_URL = "https://music.youtube.com/youtubei/v1/browse?prettyPrint=false"
    private const val NEXT_URL = "https://music.youtube.com/youtubei/v1/next?prettyPrint=false"

    private const val CLIENT_NAME = "WEB_REMIX"
    private const val CLIENT_VERSION = "1.20250310.01.00"

    private const val HL = "es"
    private const val GL = "AR"

    @Volatile
    private var currentVisitorData: String? = null

    @Volatile
    private var cachedHomeChips: List<HomeFilterChip> = emptyList()

    private fun buildContext(visitorDataOverride: String? = currentVisitorData): String {
        val utcOffsetMinutes = TimeZone.getDefault().getOffset(System.currentTimeMillis()) / 60000
        val vdField = if (!visitorDataOverride.isNullOrBlank()) {
            """,
                "visitorData": "${visitorDataOverride.replace("\"", "\\\"")}""""
        } else {
            ""
        }
        return """
            {
                "client": {
                    "clientName": "$CLIENT_NAME",
                    "clientVersion": "$CLIENT_VERSION",
                    "hl": "$HL",
                    "gl": "$GL",
                    "platform": "DESKTOP",
                    "utcOffsetMinutes": $utcOffsetMinutes$vdField
                }
            }
        """.trimIndent()
    }

    private const val ORIGIN = "https://music.youtube.com"
    private const val YOUTUBE_WEB_ORIGIN = "https://www.youtube.com"

    const val PREFS_NAME = "nuvox_session"
    private const val PREF_KEY_COOKIE = "cookie"
    private const val PREF_KEY_ACCOUNTS_COOKIE = "accounts_cookie"
    private const val PREF_KEY_ACCOUNTS_HOST = "accounts_host"
    private const val PREF_KEY_PHOTO_URL = "photo_url"

    private val _profilePhotoUrl = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)
    val profilePhotoUrl: kotlinx.coroutines.flow.StateFlow<String?> = _profilePhotoUrl

    private val _isLoggedIn = kotlinx.coroutines.flow.MutableStateFlow(false)
    val isLoggedInFlow: kotlinx.coroutines.flow.StateFlow<Boolean> = _isLoggedIn

    fun getProfilePhotoUrl(): String? = _profilePhotoUrl.value

    fun getHomeFilterChips(): List<HomeFilterChip> = cachedHomeChips

    @Volatile
    var sessionStorageFactory: ((Any) -> SessionStorage)? = null

    private fun storageFor(context: Any): SessionStorage =
        (context as? SessionStorage)
            ?: sessionStorageFactory?.invoke(context)
            ?: error("YTMusicApi: falta configurar sessionStorageFactory")

    fun cacheProfilePhotoUrl(context: Any, photoUrl: String) {
        _profilePhotoUrl.value = photoUrl
        storageFor(context).putString(PREF_KEY_PHOTO_URL, photoUrl)
    }

    private var sessionCookie: String? = null
    private var accountsGoogleCookie: String? = null
    private var accountsHost: String = "accounts.google.com"

    private const val CONNECT_TIMEOUT_MS = 8_000
    private const val READ_TIMEOUT_MS = 15_000

    private fun httpGet(
        url: String,
        cookie: String?,
        extraHeaders: Map<String, String> = emptyMap()
    ): String? {
        val connection = URI.create(url).toURL().openConnection() as HttpURLConnection
        connection.requestMethod = "GET"
        connection.connectTimeout = CONNECT_TIMEOUT_MS
        connection.readTimeout = READ_TIMEOUT_MS
        connection.setRequestProperty(
            "User-Agent",
            "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36"
        )
        cookie?.let { connection.setRequestProperty("Cookie", it) }
        extraHeaders.forEach { (key, value) -> connection.setRequestProperty(key, value) }
        return if (connection.responseCode == 200) {
            connection.inputStream.bufferedReader().use { it.readText() }
        } else {
            val errorBody = try {
                connection.errorStream?.bufferedReader()?.use { it.readText() }
            } catch (e: Exception) {
                null
            }
            PlatformLog.e(
                "NuvoxAuth",
                "Error en servidor (GET $url): ${connection.responseCode}, body=${errorBody?.take(3000)}"
            )
            null
        }
    }

    fun restoreSession(context: Any) {
        val prefs = storageFor(context)
        val previousCookie = sessionCookie
        sessionCookie = prefs.getString(PREF_KEY_COOKIE)
        accountsGoogleCookie = prefs.getString(PREF_KEY_ACCOUNTS_COOKIE)
        accountsHost = prefs.getString(PREF_KEY_ACCOUNTS_HOST) ?: "accounts.google.com"
        _profilePhotoUrl.value = prefs.getString(PREF_KEY_PHOTO_URL)
        _isLoggedIn.value = sessionCookie != null
        if (previousCookie != sessionCookie) {
            cachedHomeFeed = null
            currentVisitorData = null
        }
        // Fix #2: no se loguea presencia/ausencia de cookie — dato útil en análisis forense.
        PlatformLog.d("NuvoxAuth", "Sesión restaurada: accounts=$accountsHost, foto guardada: ${_profilePhotoUrl.value != null}")
    }

    fun loginWithCookie(context: Any, cookie: String) {
        loginWithCookies(context, musicCookie = cookie, accountsCookie = null)
    }

    fun loginWithCookies(
        context: Any,
        musicCookie: String,
        accountsCookie: String?,
        accountsHost: String = "accounts.google.com"
    ) {
        sessionCookie = musicCookie
        accountsGoogleCookie = accountsCookie
        this.accountsHost = accountsHost
        _isLoggedIn.value = true
        cachedHomeFeed = null
        currentVisitorData = null
        val storage = storageFor(context)
        storage.putString(PREF_KEY_COOKIE, musicCookie)
        storage.putString(PREF_KEY_ACCOUNTS_HOST, accountsHost)
        if (accountsCookie != null) {
            storage.putString(PREF_KEY_ACCOUNTS_COOKIE, accountsCookie)
        }
    }

    fun logout(context: Any) {
        sessionCookie = null
        accountsGoogleCookie = null
        accountsHost = "accounts.google.com"
        _profilePhotoUrl.value = null
        _isLoggedIn.value = false
        cachedHomeFeed = null
        currentVisitorData = null
        cachedHomeChips = emptyList()
        val storage = storageFor(context)
        storage.remove(PREF_KEY_COOKIE)
        storage.remove(PREF_KEY_ACCOUNTS_COOKIE)
        storage.remove(PREF_KEY_ACCOUNTS_HOST)
        storage.remove(PREF_KEY_PHOTO_URL)
    }

    fun isLoggedIn(): Boolean = _isLoggedIn.value

    private val POST_MESSAGE_PAYLOAD_REGEX = Regex("""postMessage\('(.*?)',\s*'https""")

    private fun unescapeJsPostMessagePayload(escaped: String): String {
        val hexUnescaped = Regex("""\\x([0-9a-fA-F]{2})""").replace(escaped) { match ->
            match.groupValues[1].toInt(16).toChar().toString()
        }
        return hexUnescaped.replace("\\/", "/")
    }

    suspend fun tryFetchProfilePhotoViaListAccounts(): String? = withContext(Dispatchers.IO) {
        val cookie = accountsGoogleCookie
        if (cookie == null) {
            PlatformLog.d(
                "NuvoxAccountList",
                "Sin accountsGoogleCookie guardada, no se puede intentar ListAccounts"
            )
            return@withContext null
        }

        try {
            val url = "https://$accountsHost/ListAccounts?json=standard&pid=1&pli=1" +
                    "&continue=$YOUTUBE_WEB_ORIGIN/"

            val raw = httpGet(
                url = url,
                cookie = cookie,
                extraHeaders = mapOf(
                    "Referer" to "$YOUTUBE_WEB_ORIGIN/",
                    "Origin" to YOUTUBE_WEB_ORIGIN
                )
            )

            if (raw == null) {
                PlatformLog.e(
                    "NuvoxAccountList",
                    "ListAccounts devolvió null"
                )
                return@withContext null
            }

            val match = POST_MESSAGE_PAYLOAD_REGEX.find(raw) ?: return@withContext null
            val payloadJson = unescapeJsPostMessagePayload(match.groupValues[1])
            val outer = JSONArray(payloadJson)
            val accounts = outer.optJSONArray(1)
            if (accounts == null || accounts.length() == 0) return@withContext null

            val firstAccount = accounts.optJSONArray(0)
            var photoUrl = firstAccount?.optString(4)?.takeIf { it.isNotBlank() && it != "null" }
            photoUrl = photoUrl?.replace(Regex("""/s\d+-c/"""), "/s256-c/")
            photoUrl
        } catch (e: Exception) {
            PlatformLog.e("NuvoxAccountList", "Fallo en ListAccounts: ${e.message}", e)
            null
        }
    }

    private fun extractSapisid(cookie: String): String? {
        val pattern = Regex("""(?:^|;\s*)(?:__Secure-3PAPISID|SAPISID)=([^;]+)""")
        return pattern.find(cookie)?.groupValues?.get(1)
    }

    private fun buildAuthHeader(cookie: String): String? {
        val sapisid = extractSapisid(cookie) ?: return null
        val timestamp = System.currentTimeMillis() / 1000
        val raw = "$timestamp $sapisid $ORIGIN"
        val digest = java.security.MessageDigest.getInstance("SHA-1").digest(raw.toByteArray())
        val hash = digest.joinToString("") { "%02x".format(it) }
        return "SAPISIDHASH ${timestamp}_$hash"
    }

    private fun postJson(
        url: String,
        jsonPayload: String,
        tag: String = "NuvoxApi",
        visitorDataHeader: String? = currentVisitorData
    ): String? {
        val connection = URI.create(url).toURL().openConnection() as HttpURLConnection
        connection.requestMethod = "POST"
        connection.connectTimeout = CONNECT_TIMEOUT_MS
        connection.readTimeout = READ_TIMEOUT_MS
        connection.setRequestProperty("Content-Type", "application/json")
        connection.setRequestProperty("X-Origin", ORIGIN)
        connection.setRequestProperty("Referer", "$ORIGIN/")
        connection.setRequestProperty("X-Youtube-Client-Name", "67")
        connection.setRequestProperty("X-Youtube-Client-Version", CLIENT_VERSION)

        if (!visitorDataHeader.isNullOrBlank()) {
            connection.setRequestProperty("X-Goog-Visitor-Id", visitorDataHeader)
        }

        sessionCookie?.let { cookie ->
            connection.setRequestProperty("Cookie", cookie)
            connection.setRequestProperty("X-Goog-AuthUser", "0")
            buildAuthHeader(cookie)?.let { auth ->
                connection.setRequestProperty("Authorization", auth)
            }
        }

        connection.doOutput = true
        OutputStreamWriter(connection.outputStream).use { it.write(jsonPayload) }

        return if (connection.responseCode == 200) {
            connection.inputStream.bufferedReader().use { it.readText() }
        } else {
            val errorBody = try {
                connection.errorStream?.bufferedReader()?.use { it.readText() }
            } catch (e: Exception) {
                null
            }
            PlatformLog.e(
                tag,
                "Error en servidor ($url): ${connection.responseCode}, body=${errorBody?.take(3000)}"
            )
            null
        }
    }

    // 1. EL BUSCADOR OFICIAL DE YOUTUBE MUSIC
    suspend fun searchSongs(query: String): List<SearchResult> = withContext(Dispatchers.IO) {
        val results = mutableListOf<SearchResult>()
        try {
            val safeQuery = query.replace("\"", "\\\"")
            val jsonPayload = """
                {
                    "context": ${buildContext()},
                    "query": "$safeQuery",
                    "params": "EgWKAQIIAWoMEAMQBBAJEA4QChAF"
                }
            """.trimIndent()

            val jsonResponse = postJson(SEARCH_URL, jsonPayload, tag = "NuvoxSearch")
                ?: return@withContext emptyList()
            val jsonObject = JSONObject(jsonResponse)
            val contents = jsonObject.optJSONObject("contents")
                ?.optJSONObject("tabbedSearchResultsRenderer")
                ?.optJSONArray("tabs")
                ?.optJSONObject(0)
                ?.optJSONObject("tabRenderer")
                ?.optJSONObject("content")
                ?.optJSONObject("sectionListRenderer")
                ?.optJSONArray("contents")
                ?.optJSONObject(0)
                ?.optJSONObject("musicShelfRenderer")
                ?.optJSONArray("contents") ?: return@withContext emptyList()

            for (i in 0 until contents.length()) {
                val item = contents.optJSONObject(i)?.optJSONObject("musicResponsiveListItemRenderer")
                    ?: continue
                val videoId = item.optJSONObject("playlistItemData")?.optString("videoId") ?: continue

                val flexColumns = item.optJSONArray("flexColumns")
                val title = flexColumns?.optJSONObject(0)
                    ?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")
                    ?.optJSONObject("text")
                    ?.optJSONArray("runs")?.optJSONObject(0)?.optString("text") ?: "Desconocido"

                val artist = extractArtistFromFlexColumns(flexColumns)
                    ?: flexColumns?.optJSONObject(1)
                        ?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")
                        ?.optJSONObject("text")
                        ?.optJSONArray("runs")?.optJSONObject(0)?.optString("text")
                    ?: "Artista"

                val thumbnails = item.optJSONObject("thumbnail")
                    ?.optJSONObject("musicThumbnailRenderer")
                    ?.optJSONObject("thumbnail")
                    ?.optJSONArray("thumbnails")

                val thumbnailUrl =
                    thumbnails?.optJSONObject(thumbnails.length() - 1)?.optString("url") ?: ""

                val isExplicit = isExplicitItem(item)

                results.add(
                    SearchResult(
                        videoId = videoId,
                        title = title,
                        artist = artist,
                        duration = 0,
                        thumbnail = thumbnailUrl.replace(Regex("w\\d+-h\\d+"), "w800-h800"),
                        views = "",
                        durationText = extractDurationFromListItem(item),
                        publishedTime = "",
                        isExplicit = isExplicit
                    )
                )
            }
        } catch (e: Exception) {
            PlatformLog.e("ERROR_NUVOX", "Fallo la conexión: ${e.message}")
        }
        return@withContext results
    }

    suspend fun searchPlaylists(query: String): List<MoodPlaylist> = withContext(Dispatchers.IO) {
        val results = mutableListOf<MoodPlaylist>()
        try {
            val safeQuery = query.replace("\"", "\\\"")
            val jsonPayload = """
                {
                    "context": ${buildContext()},
                    "query": "$safeQuery"
                }
            """.trimIndent()

            val jsonResponse = postJson(SEARCH_URL, jsonPayload, tag = "NuvoxPlaylistSearch")
                ?: return@withContext emptyList()
            val root = JSONObject(jsonResponse)

            val listItems = mutableListOf<JSONObject>()
            findAllObjectsByKey(root, "musicResponsiveListItemRenderer", listItems)
            for (item in listItems) {
                val browseEndpoint = item.optJSONObject("navigationEndpoint")?.optJSONObject("browseEndpoint")
                val browseId = browseEndpoint?.optString("browseId").orEmpty()
                val pageType = pageTypeOf(browseEndpoint)
                if (browseId.isBlank() || (pageType != "MUSIC_PAGE_TYPE_PLAYLIST" && !browseId.startsWith("VL") && !browseId.startsWith("PL"))) continue

                val flexColumns = item.optJSONArray("flexColumns")
                val title = flexColumns?.optJSONObject(0)
                    ?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")
                    ?.optJSONObject("text")?.optJSONArray("runs")?.optJSONObject(0)?.optString("text")
                    ?: continue
                val subtitle = extractMeaningfulSubtitle(
                    flexColumns.optJSONObject(1)
                        ?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")
                        ?.optJSONObject("text")
                ).ifBlank { "YouTube Music" }
                val thumb = extractThumbnailUrl(item.optJSONObject("thumbnail"))
                results.add(MoodPlaylist(browseId = browseId, title = title, subtitle = subtitle, thumbnail = thumb))
            }

            val twoRowItems = mutableListOf<JSONObject>()
            findAllObjectsByKey(root, "musicTwoRowItemRenderer", twoRowItems)
            for (item in twoRowItems) {
                val browseEndpoint = item.optJSONObject("navigationEndpoint")?.optJSONObject("browseEndpoint")
                val browseId = browseEndpoint?.optString("browseId").orEmpty()
                val pageType = pageTypeOf(browseEndpoint)
                if (browseId.isBlank() || (pageType != "MUSIC_PAGE_TYPE_PLAYLIST" && !browseId.startsWith("VL") && !browseId.startsWith("PL"))) continue

                val title = item.optJSONObject("title")?.optJSONArray("runs")?.optJSONObject(0)?.optString("text") ?: continue
                val subtitle = extractMeaningfulSubtitle(item.optJSONObject("subtitle")).ifBlank { "YouTube Music" }
                val thumb = extractThumbnailUrl(item.optJSONObject("thumbnailRenderer")).ifBlank {
                    extractThumbnailUrl(item.optJSONObject("thumbnail"))
                }
                results.add(MoodPlaylist(browseId = browseId, title = title, subtitle = subtitle, thumbnail = thumb))
            }
        } catch (e: Exception) {
            PlatformLog.e("NuvoxPlaylistSearch", "Fallo buscando playlists: ${e.message}")
        }
        results.distinctBy { it.browseId }.take(10)
    }

    private fun isExplicitItem(item: JSONObject): Boolean {
        val badges = item.optJSONArray("badges") ?: item.optJSONArray("subtitleBadges") ?: return false
        return (0 until badges.length()).any { bi ->
            val iconType = badges.optJSONObject(bi)
                ?.optJSONObject("musicInlineBadgeRenderer")
                ?.optJSONObject("icon")
                ?.optString("iconType")
            iconType == "MUSIC_EXPLICIT_BADGE"
        }
    }

    private data class CachedAudioUrl(val url: String, val expiresAtEpochSec: Long)

    private val audioUrlCache = SynchronizedCache<String, CachedAudioUrl>()

    private fun extractExpireEpoch(url: String): Long? {
        return try {
            val query = URI(url).query ?: return null
            query.split("&")
                .map { it.split("=") }
                .firstOrNull { it.size == 2 && it[0] == "expire" }
                ?.get(1)
                ?.toLongOrNull()
        } catch (e: Exception) {
            null
        }
    }

    private fun preferOriginalAudio(streams: List<AudioStream>): List<AudioStream> {
        if (streams.isEmpty()) return streams

        val original = streams.filter { it.audioTrackType == AudioTrackType.ORIGINAL }
        if (original.isNotEmpty()) return original

        val notDubbed = streams.filter {
            it.audioTrackType != AudioTrackType.DUBBED &&
                    it.audioTrackType != AudioTrackType.DESCRIPTIVE
        }
        return notDubbed.ifEmpty { streams }
    }

    private data class AlternativeAudioUrl(
        val url: String,
        val expiresAtEpochSec: Long,
        val attempt: Int
    )

    private val rejectedAudioAttempts = ConcurrentHashMap<String, Int>()
    private val alternativeAudioUrls = ConcurrentHashMap<String, AlternativeAudioUrl>()

    fun reportAudioUrlRejected(videoId: String): Int {
        val rechazos = rejectedAudioAttempts.merge(videoId, 1) { a, b -> a + b } ?: 1
        alternativeAudioUrls.remove(videoId)
        PlatformLog.w(
            "NuvoxAudio",
            "URL rechazada para videoId=$videoId (rechazos=$rechazos): la próxima extracción elige otro stream"
        )
        return rechazos
    }

    private fun urlParam(url: String?, name: String): String? =
        url?.let { Regex("[?&]$name=([^&]+)").find(it)?.groupValues?.get(1) }

    private fun pickAudioStream(sorted: List<AudioStream>, skip: Int): AudioStream? {
        val first = sorted.firstOrNull() ?: return null
        if (skip <= 0) return first
        val firstClient = urlParam(first.content, "c")
        val otroCliente = sorted.filter { it !== first && urlParam(it.content, "c") != firstClient }
        val resto = sorted.filter { it !== first && it !in otroCliente }
        val pool = otroCliente + resto
        return pool.getOrNull(skip - 1) ?: pool.lastOrNull() ?: first
    }

    suspend fun getAudioUrl(videoId: String): String? = withContext(Dispatchers.IO) {
        val nowSec = System.currentTimeMillis() / 1000

        val rechazos = rejectedAudioAttempts[videoId] ?: 0
        if (rechazos > 0) {
            val alt = alternativeAudioUrls[videoId]
            if (alt != null && alt.attempt == rechazos && alt.expiresAtEpochSec - 60 > nowSec) {
                return@withContext alt.url
            }
            val url = extractAudioUrlFromNewPipe(videoId, rechazos) ?: return@withContext null
            val expire = extractExpireEpoch(url) ?: (nowSec + 600)
            alternativeAudioUrls[videoId] = AlternativeAudioUrl(url, expire, rechazos)
            return@withContext url
        }

        val cached = audioUrlCache.getCached(videoId)
        if (cached != null && cached.expiresAtEpochSec - 60 > nowSec) {
            PlatformLog.d("NuvoxAudio", "Cache HIT para videoId=$videoId, se evita extracción")
            return@withContext cached.url
        }

        val entry = audioUrlCache.getOrPut(videoId) {
            extractAudioUrlFromNewPipe(videoId)?.let { url ->
                val expireEpoch = extractExpireEpoch(url)
                if (expireEpoch != null) CachedAudioUrl(url, expireEpoch) else null
            }
        }
        entry?.url
    }

    private fun extractAudioUrlFromNewPipe(videoId: String, skip: Int = 0): String? {
        return try {
            val tInicio = System.currentTimeMillis()

            val youtube = NewPipe.getService(0)
            val extractor = youtube.getStreamExtractor("https://www.youtube.com/watch?v=$videoId")
            extractor.fetchPage()

            val allAudio = extractor.audioStreams
            val candidatos = preferOriginalAudio(allAudio).sortedByDescending { it.averageBitrate }
            val mejorAudio = pickAudioStream(candidatos, skip)

            val tAudioStreams = System.currentTimeMillis()
            PlatformLog.d(
                "NuvoxAudio",
                "Extracción local OK (${tAudioStreams - tInicio} ms), bitrate=${mejorAudio?.averageBitrate}"
            )
            mejorAudio?.content
        } catch (e: Exception) {
            PlatformLog.e("NuvoxAudio", "Fallo extracción local: ${e.message}", e)
            null
        }
    }

    suspend fun getVideoSources(videoId: String, maxHeight: Int = 720): VideoPlaybackSources? =
        withContext(Dispatchers.IO) { extractVideoSourcesFromNewPipe(videoId, maxHeight) }

    private fun extractVideoSourcesFromNewPipe(
        videoId: String,
        maxHeight: Int
    ): VideoPlaybackSources? {
        return try {
            val youtube = NewPipe.getService(0)
            val extractor = youtube.getStreamExtractor("https://www.youtube.com/watch?v=$videoId")
            extractor.fetchPage()

            val progressive = extractor.videoStreams
                .filter { it.isUrl }
                .maxByOrNull { it.height }

            val videoOnly = extractor.videoOnlyStreams
                .filter { it.isUrl && it.height <= maxHeight }
                .maxWithOrNull(
                    compareBy({ it.height }, { if (it.format == MediaFormat.MPEG_4) 1 else 0 })
                )

            val audioCandidates = preferOriginalAudio(extractor.audioStreams.filter { it.isUrl })
            val m4aCandidates = audioCandidates.filter { it.format == MediaFormat.M4A }
            val audio = (if (videoOnly?.format == MediaFormat.MPEG_4 && m4aCandidates.isNotEmpty())
                m4aCandidates else audioCandidates
                    ).maxByOrNull { it.averageBitrate }

            if (progressive == null && videoOnly == null) return null

            // Subtítulos WebVTT: Media3 los descarga y los muestra al activarlos
            // desde el botón de subtítulos.
            val subtitles = runCatching {
                extractor.getSubtitles(MediaFormat.VTT).orEmpty().mapNotNull { subtitle ->
                    val content = subtitle.content?.takeIf { it.isNotBlank() }
                        ?: return@mapNotNull null
                    SubtitlePlaybackTrack(
                        url = content,
                        languageTag = subtitle.languageTag?.takeIf { it.isNotBlank() } ?: "und",
                        label = subtitle.displayLanguageName?.takeIf { it.isNotBlank() }
                            ?: "Subtítulos",
                        mimeType = subtitle.format?.mimeType ?: "text/vtt"
                    )
                }.distinctBy { it.languageTag }
            }.getOrDefault(emptyList())

            VideoPlaybackSources(
                progressiveUrl = progressive?.content,
                videoOnlyUrl = videoOnly?.content,
                videoOnlyHeight = videoOnly?.height,
                audioUrl = audio?.content,
                subtitles = subtitles
            )
        } catch (e: Exception) {
            PlatformLog.e("NuvoxVideo", "Fallo extrayendo video: ${e.message}", e)
            null
        }
    }

    // --- DETALLES DE ARTISTA ESTILO SPOTIFY ---

    suspend fun getArtistDetails(artistName: String): ArtistDetails? = withContext(Dispatchers.IO) {
        try {
            val browseId = findArtistBrowseId(artistName) ?: return@withContext null

            val jsonPayload = """
                {
                    "context": ${buildContext()},
                    "browseId": "$browseId"
                }
            """.trimIndent()

            val jsonResponse = postJson(BROWSE_URL, jsonPayload) ?: return@withContext null
            parseArtistDetails(JSONObject(jsonResponse), fallbackName = artistName)
        } catch (e: Exception) {
            PlatformLog.e(
                "NuvoxArtist",
                "Fallo obteniendo detalles del artista: ${e.message}",
                e
            )
            null
        }
    }

    suspend fun getLatestReleasesForArtists(artistNames: List<String>): List<NewRelease> =
        withContext(Dispatchers.IO) {
            val allReleases = mutableListOf<NewRelease>()
            val now = System.currentTimeMillis()

            for (artistName in artistNames.distinct()) {
                try {
                    val details = getArtistDetails(artistName) ?: continue

                    details.albums.forEach { album ->
                        allReleases.add(
                            NewRelease(
                                browseId = album.browseId,
                                artistName = details.name,
                                title = album.title,
                                subtitle = album.subtitle,
                                thumbnail = album.thumbnail,
                                isAlbum = true,
                                detectedAtEpochMs = now
                            )
                        )
                    }
                    details.singles.forEach { single ->
                        allReleases.add(
                            NewRelease(
                                browseId = single.browseId,
                                artistName = details.name,
                                title = single.title,
                                subtitle = single.subtitle,
                                thumbnail = single.thumbnail,
                                isAlbum = false,
                                detectedAtEpochMs = now
                            )
                        )
                    }
                } catch (e: Exception) {
                    PlatformLog.e(
                        "NuvoxNewReleases",
                        "Fallo obteniendo lanzamientos de \"$artistName\": ${e.message}", e
                    )
                }
            }
            allReleases
        }

    suspend fun debugLogPlaylistBrowse(browseId: String) = withContext(Dispatchers.IO) {
        try {
            val jsonPayload = """
                {
                    "context": ${buildContext()},
                    "browseId": "$browseId"
                }
            """.trimIndent()

            val jsonResponse = postJson(BROWSE_URL, jsonPayload, tag = "NuvoxBrowsePlaylist") ?: return@withContext
            jsonResponse.chunked(3500).forEachIndexed { i, chunk ->
                PlatformLog.d("NuvoxBrowsePlaylist", "[chunk $i] $chunk")
            }
        } catch (e: Exception) {
            PlatformLog.e("NuvoxBrowsePlaylist", "Fallo: ${e.message}", e)
        }
    }

    suspend fun getAlbumTracks(browseId: String, fallbackArtist: String): List<SearchResult> =
        getAlbumOrPlaylistDetails(browseId, fallbackArtist).tracks

    /**
     * Obtiene el encabezado y las canciones de un Álbum, Playlist o Mix personalizado.
     * Soporta tanto browseIds clásicos (`MPREb_...`, `VLPL...`) como Mixes dinámicos
     * de cuentas logueadas (`RDTMAK...`, `RDAMPL...`, `RDCLAK...`) mediante fallback a `NEXT_URL`.
     */
    suspend fun getAlbumOrPlaylistDetails(
        browseId: String,
        fallbackArtist: String
    ): AlbumOrPlaylistDetails =
        withContext(Dispatchers.IO) {
            val tracks = mutableListOf<SearchResult>()
            var header: PlaylistHeader? = null
            try {
                val normalizedBrowseId = when {
                    browseId.startsWith("VL") ||
                            browseId.startsWith("MPRE") ||
                            browseId.startsWith("UC") ||
                            browseId.startsWith("FEmusic") -> browseId
                    browseId.startsWith("PL") ||
                            browseId.startsWith("OLAK") ||
                            browseId.startsWith("RD") -> "VL$browseId"
                    else -> browseId
                }

                val jsonPayload = """
                    {
                        "context": ${buildContext()},
                        "browseId": "$normalizedBrowseId"
                    }
                """.trimIndent()

                val jsonResponse = postJson(BROWSE_URL, jsonPayload, tag = "NuvoxAlbum")
                if (jsonResponse != null) {
                    val root = JSONObject(jsonResponse)
                    header = parsePlaylistHeader(root, normalizedBrowseId)
                    val fallbackThumbnail = header?.thumbnail.orEmpty()
                    val cleanFallbackArtist = sanitizeFallbackArtist(fallbackArtist, header?.creatorName)

                    val shelves = mutableListOf<JSONObject>()
                    findAllObjectsByKey(root, "musicPlaylistShelfRenderer", shelves)
                    findAllObjectsByKey(root, "musicShelfRenderer", shelves)

                    val shelfContents = shelves
                        .mapNotNull { it.optJSONArray("contents") }
                        .firstOrNull { it.length() > 0 }

                    if (shelfContents != null) {
                        for (i in 0 until shelfContents.length()) {
                            val item = shelfContents.optJSONObject(i)
                                ?.optJSONObject("musicResponsiveListItemRenderer") ?: continue
                            val videoId =
                                item.optJSONObject("playlistItemData")?.optString("videoId")
                                    ?.takeIf { it.isNotBlank() }
                                    ?: findFirstObjectByKey(item, "watchEndpoint")
                                        ?.optString("videoId")
                                        ?.takeIf { it.isNotBlank() }
                                    ?: continue

                            val flexColumns = item.optJSONArray("flexColumns")
                            val title = flexColumns?.optJSONObject(0)
                                ?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")
                                ?.optJSONObject("text")
                                ?.optJSONArray("runs")?.optJSONObject(0)?.optString("text") ?: "Desconocido"

                            val artistFromColumn = extractArtistFromFlexColumns(flexColumns)

                            val durationText = extractDurationFromListItem(item)
                            val rawThumbnail = extractThumbnailUrl(item.optJSONObject("thumbnail"))
                            val thumbnail = rawThumbnail.ifBlank { fallbackThumbnail }

                            tracks.add(
                                SearchResult(
                                    videoId = videoId,
                                    title = title,
                                    artist = artistFromColumn?.takeIf { it.isNotBlank() }
                                        ?: cleanFallbackArtist.ifBlank { "Artista" },
                                    duration = 0,
                                    thumbnail = thumbnail,
                                    views = "",
                                    durationText = durationText,
                                    publishedTime = "",
                                    isExplicit = isExplicitItem(item)
                                )
                            )
                        }
                    }
                }

                // Fallback automático a NEXT_URL para Mixes personalizados (Supermix, My Mix, Radios RD...)
                if (tracks.isEmpty()) {
                    val rawPlaylistId = browseId.removePrefix("VL")
                    val nextPayload = """
                        {
                            "context": ${buildContext()},
                            "playlistId": "$rawPlaylistId",
                            "isAudioOnly": true,
                            "enablePersistentPlaylistPanel": true
                        }
                    """.trimIndent()

                    val nextResponse = postJson(NEXT_URL, nextPayload, tag = "NuvoxMixNext")
                    if (nextResponse != null) {
                        val nextRoot = JSONObject(nextResponse)
                        val panelRenderer = findFirstObjectByKey(nextRoot, "playlistPanelRenderer")
                        val panelTitle = panelRenderer?.optString("title")
                            ?.takeIf { it.isNotBlank() }
                            ?: header?.title
                            ?: "Mix personalizado"

                        val panelVideos = mutableListOf<JSONObject>()
                        findAllObjectsByKey(nextRoot, "playlistPanelVideoRenderer", panelVideos)

                        for (panelItem in panelVideos) {
                            val videoId = panelItem.optString("videoId").takeIf { it.isNotBlank() } ?: continue
                            val title = panelItem.optJSONObject("title")
                                ?.optJSONArray("runs")?.optJSONObject(0)?.optString("text")
                                ?.takeIf { it.isNotBlank() } ?: continue

                            val artist = panelItem.optJSONObject("shortBylineText")
                                ?.optJSONArray("runs")?.optJSONObject(0)?.optString("text")
                                ?.takeIf { it.isNotBlank() }
                                ?: panelItem.optJSONObject("longBylineText")
                                    ?.optJSONArray("runs")?.optJSONObject(0)?.optString("text")
                                ?: "Artista"

                            val durationText = panelItem.optJSONObject("lengthText")
                                ?.optJSONArray("runs")?.optJSONObject(0)?.optString("text")
                                .orEmpty()

                            val thumbs = panelItem.optJSONObject("thumbnail")?.optJSONArray("thumbnails")
                            val thumbUrl = thumbs?.optJSONObject(thumbs.length() - 1)
                                ?.optString("url")
                                ?.replace(Regex("w\\d+-h\\d+"), "w800-h800")
                                .orEmpty()

                            tracks.add(
                                SearchResult(
                                    videoId = videoId,
                                    title = title,
                                    artist = artist,
                                    duration = 0,
                                    thumbnail = thumbUrl,
                                    views = "",
                                    durationText = durationText,
                                    publishedTime = "",
                                    isExplicit = isExplicitItem(panelItem)
                                )
                            )
                        }

                        if (header == null && tracks.isNotEmpty()) {
                            header = PlaylistHeader(
                                title = panelTitle,
                                subtitleText = "Mix personalizado de YouTube Music",
                                viewsText = null,
                                trackCountText = "${tracks.size} canciones",
                                durationText = null,
                                creatorName = "YouTube Music",
                                creatorBrowseId = null,
                                thumbnail = tracks.first().thumbnail
                            )
                        }
                    }
                }
            } catch (e: Exception) {
                PlatformLog.e(
                    "NuvoxAlbum",
                    "Fallo obteniendo canciones del álbum/playlist: ${e.message}",
                    e
                )
            }
            return@withContext AlbumOrPlaylistDetails(header = header, tracks = tracks)
        }

    private fun sanitizeFallbackArtist(rawFallback: String, headerCreator: String?): String {
        val candidate = rawFallback.trim()
        val isInvalidFallback = candidate.isBlank() ||
                looksLikePlayCountOrViews(candidate) ||
                HOME_ITEM_TYPE_LABELS.contains(candidate.lowercase()) ||
                candidate.equals("YouTube Music", ignoreCase = true) ||
                candidate.equals("Lista de reproducción", ignoreCase = true) ||
                candidate.equals("Playlist", ignoreCase = true) ||
                candidate.equals(" Ánimo y géneros", ignoreCase = true) ||
                candidate.equals("Ánimo y géneros", ignoreCase = true)

        if (!isInvalidFallback) return candidate

        val creator = headerCreator?.trim().orEmpty()
        if (creator.isNotBlank() &&
            !creator.equals("YouTube Music", ignoreCase = true) &&
            !looksLikePlayCountOrViews(creator)
        ) {
            return creator
        }
        return ""
    }

    private fun extractDurationFromListItem(item: JSONObject): String {
        val fixedColumns = item.optJSONArray("fixedColumns")
        if (fixedColumns != null) {
            for (i in 0 until fixedColumns.length()) {
                val text = fixedColumns.optJSONObject(i)
                    ?.optJSONObject("musicResponsiveListItemFixedColumnRenderer")
                    ?.optJSONObject("text")
                    ?.optJSONArray("runs")
                    ?.optJSONObject(0)
                    ?.optString("text")
                    ?.trim()
                if (!text.isNullOrBlank() && Regex("^\\d+:\\d{2}(:\\d{2})?$").matches(text)) {
                    return text
                }
            }
        }
        return ""
    }

    private fun looksLikePlayCountOrViews(text: String): Boolean {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return false
        val lower = trimmed.lowercase()
        if (lower.contains("reproducc") ||
            lower.contains("visualizac") ||
            lower.contains("vista") ||
            lower.contains("view") ||
            lower.contains("oyente") ||
            lower.contains("listener") ||
            lower.contains("suscriptor") ||
            lower.contains("subscriber") ||
            lower.endsWith(" plays") ||
            lower.endsWith(" play")
        ) {
            return true
        }
        return Regex("^[\\d.,]+\\s*([kKmMbB]|mil|millones|mill\\.?|M)?\\+?$").matches(trimmed)
    }

    private fun isArtistPageType(pageType: String?): Boolean =
        pageType == "MUSIC_PAGE_TYPE_ARTIST" || pageType == "MUSIC_PAGE_TYPE_USER_CHANNEL"

    private fun extractArtistFromFlexColumns(flexColumns: JSONArray?): String? {
        if (flexColumns == null || flexColumns.length() <= 1) return null

        for (colIndex in 1 until flexColumns.length()) {
            val runs = flexColumns.optJSONObject(colIndex)
                ?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")
                ?.optJSONObject("text")
                ?.optJSONArray("runs") ?: continue

            val linkedArtists = mutableListOf<String>()
            for (runIndex in 0 until runs.length()) {
                val run = runs.optJSONObject(runIndex) ?: continue
                val pageType = run.optJSONObject("navigationEndpoint")
                    ?.optJSONObject("browseEndpoint")
                    ?.optJSONObject("browseEndpointContextSupportedConfigs")
                    ?.optJSONObject("browseEndpointContextMusicConfig")
                    ?.optString("pageType")
                if (isArtistPageType(pageType)) {
                    val text = run.optString("text").trim()
                    if (text.isNotBlank() && !looksLikePlayCountOrViews(text)) {
                        linkedArtists.add(text)
                    }
                }
            }
            if (linkedArtists.isNotEmpty()) {
                return linkedArtists.distinct().joinToString(", ")
            }
        }

        for (colIndex in 1 until flexColumns.length()) {
            val runs = flexColumns.optJSONObject(colIndex)
                ?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")
                ?.optJSONObject("text")
                ?.optJSONArray("runs") ?: continue

            val segments = mutableListOf<String>()
            val currentSegment = StringBuilder()
            var currentSegmentIsAlbumOrNonArtist = false

            fun flushSegment() {
                val built = currentSegment.toString().replace(Regex("\\s+"), " ").trim()
                currentSegment.clear()
                if (!currentSegmentIsAlbumOrNonArtist && built.isNotBlank()) {
                    segments.add(built)
                }
                currentSegmentIsAlbumOrNonArtist = false
            }

            for (runIndex in 0 until runs.length()) {
                val run = runs.optJSONObject(runIndex) ?: continue
                val rawText = run.optString("text")
                if (rawText.trim() == "•") {
                    flushSegment()
                    continue
                }
                val pageType = run.optJSONObject("navigationEndpoint")
                    ?.optJSONObject("browseEndpoint")
                    ?.optJSONObject("browseEndpointContextSupportedConfigs")
                    ?.optJSONObject("browseEndpointContextMusicConfig")
                    ?.optString("pageType")
                if (pageType == "MUSIC_PAGE_TYPE_ALBUM" || pageType == "MUSIC_PAGE_TYPE_PLAYLIST") {
                    currentSegmentIsAlbumOrNonArtist = true
                }
                currentSegment.append(rawText)
            }
            flushSegment()

            val validArtistSegment = segments.firstOrNull { seg ->
                val lower = seg.lowercase()
                !HOME_ITEM_TYPE_LABELS.contains(lower) &&
                        !looksLikePlayCountOrViews(seg) &&
                        !Regex("^\\d+:\\d{2}(:\\d{2})?$").matches(seg) &&
                        !Regex("^(19|20)\\d{2}$").matches(seg)
            }

            if (!validArtistSegment.isNullOrBlank()) {
                return validArtistSegment
            }
        }

        return null
    }

    private fun parsePlaylistHeader(root: JSONObject, browseId: String): PlaylistHeader? {
        val header = findFirstObjectByKey(root, "musicResponsiveHeaderRenderer")
            ?: findFirstObjectByKey(root, "musicDetailHeaderRenderer")
            ?: return null

        val title = header.optJSONObject("title")
            ?.optJSONArray("runs")?.optJSONObject(0)?.optString("text")
            ?.takeIf { it.isNotBlank() } ?: return null

        val subtitleParts = extractRunTexts(header, "subtitle")
        val subtitleText = subtitleParts.joinToString(" • ")

        val secondSubtitleParts = extractRunTexts(header, "secondSubtitle")

        var viewsText: String? = null
        var trackCountText: String? = null
        var durationText: String? = null
        for (part in secondSubtitleParts) {
            val lower = part.lowercase()
            when {
                lower.contains("vista") || lower.contains("visualizacion") || lower.contains("reproduccion") ->
                    viewsText = part

                lower.contains("pista") || lower.contains("cancion") || lower.contains("canción") ||
                        lower.contains("track") || lower.contains("song") ->
                    trackCountText = part

                lower.contains("hora") || lower.contains("minuto") || lower.contains("hour") ||
                        lower.contains("minute") || Regex("^\\d+:\\d{2}").containsMatchIn(part) ->
                    durationText = part
            }
        }

        val thumbnail = extractThumbnailUrl(header.optJSONObject("thumbnail"))

        val facepile = header.optJSONObject("facepile")?.optJSONObject("avatarStackViewModel")
        var creatorName =
            facepile?.optJSONObject("text")?.optString("content")?.takeIf { it.isNotBlank() }
        var creatorBrowseId = facepile
            ?.optJSONObject("rendererContext")
            ?.optJSONObject("commandContext")
            ?.optJSONObject("onTap")
            ?.optJSONObject("innertubeCommand")
            ?.optJSONObject("browseEndpoint")
            ?.optString("browseId")
            ?.takeIf { it.isNotBlank() }

        if (creatorName.isNullOrBlank()) {
            val straplineRuns = header.optJSONObject("straplineTextOne")?.optJSONArray("runs")
            if (straplineRuns != null) {
                for (i in 0 until straplineRuns.length()) {
                    val run = straplineRuns.optJSONObject(i) ?: continue
                    val text = run.optString("text").trim()
                    if (text.isBlank() || text == "•") continue
                    val browse = run.optJSONObject("navigationEndpoint")?.optJSONObject("browseEndpoint")
                    if (creatorName.isNullOrBlank()) {
                        creatorName = text
                        creatorBrowseId = browse?.optString("browseId")?.takeIf { it.isNotBlank() }
                    }
                }
            }
        }

        if (creatorName.isNullOrBlank()) {
            val subRuns = header.optJSONObject("subtitle")?.optJSONArray("runs")
            if (subRuns != null) {
                for (i in 0 until subRuns.length()) {
                    val run = subRuns.optJSONObject(i) ?: continue
                    val browse = run.optJSONObject("navigationEndpoint")?.optJSONObject("browseEndpoint")
                    if (isArtistPageType(pageTypeOf(browse))) {
                        creatorName = run.optString("text").trim().takeIf { it.isNotBlank() }
                        creatorBrowseId = browse?.optString("browseId")?.takeIf { it.isNotBlank() }
                        if (!creatorName.isNullOrBlank()) break
                    }
                }
            }
        }

        return PlaylistHeader(
            title = title,
            subtitleText = subtitleText,
            viewsText = viewsText,
            trackCountText = trackCountText,
            durationText = durationText,
            creatorName = creatorName,
            creatorBrowseId = creatorBrowseId,
            thumbnail = thumbnail
        )
    }

    private fun extractRunTexts(container: JSONObject?, key: String): List<String> {
        val runs = container?.optJSONObject(key)?.optJSONArray("runs") ?: return emptyList()
        val texts = mutableListOf<String>()
        for (i in 0 until runs.length()) {
            val text = runs.optJSONObject(i)?.optString("text") ?: continue
            if (text.isBlank() || text.trim() == "•") continue
            texts.add(text)
        }
        return texts
    }

    private fun browseIdIfArtist(browseEndpoint: JSONObject?): String? {
        val pageType = browseEndpoint?.optJSONObject("browseEndpointContextSupportedConfigs")
            ?.optJSONObject("browseEndpointContextMusicConfig")
            ?.optString("pageType")
        if (!isArtistPageType(pageType)) return null
        return browseEndpoint?.optString("browseId")?.takeIf { it.isNotBlank() }
    }

    private fun findArtistBrowseId(artistName: String): String? {
        val safeName = artistName.replace("\"", "\\\"")
        val jsonPayload = """
            {
                "context": ${buildContext()},
                "query": "$safeName"
            }
        """.trimIndent()

        val jsonResponse = postJson(SEARCH_URL, jsonPayload) ?: return null
        val root = JSONObject(jsonResponse)

        val sectionContents = root.optJSONObject("contents")
            ?.optJSONObject("tabbedSearchResultsRenderer")
            ?.optJSONArray("tabs")
            ?.optJSONObject(0)
            ?.optJSONObject("tabRenderer")
            ?.optJSONObject("content")
            ?.optJSONObject("sectionListRenderer")
            ?.optJSONArray("contents") ?: return null

        for (i in 0 until sectionContents.length()) {
            val section = sectionContents.optJSONObject(i) ?: continue

            val topResultBrowseEndpoint = section.optJSONObject("musicCardShelfRenderer")
                ?.optJSONObject("title")
                ?.optJSONArray("runs")?.optJSONObject(0)
                ?.optJSONObject("navigationEndpoint")
                ?.optJSONObject("browseEndpoint")
            browseIdIfArtist(topResultBrowseEndpoint)?.let { return it }

            val shelfContents = section.optJSONObject("musicShelfRenderer")
                ?.optJSONArray("contents") ?: continue

            for (j in 0 until shelfContents.length()) {
                val item = shelfContents.optJSONObject(j)
                    ?.optJSONObject("musicResponsiveListItemRenderer") ?: continue

                val browseEndpoint = item.optJSONObject("navigationEndpoint")
                    ?.optJSONObject("browseEndpoint") ?: continue

                browseIdIfArtist(browseEndpoint)?.let { return it }
            }
        }
        return null
    }

    private fun extractThumbnailUrl(thumbnailContainer: JSONObject?): String {
        if (thumbnailContainer == null) return ""
        val thumbnails = thumbnailContainer
            .optJSONObject("musicThumbnailRenderer")
            ?.optJSONObject("thumbnail")
            ?.optJSONArray("thumbnails")
            ?: thumbnailContainer
                .optJSONObject("musicCroppedSquareThumbnailRenderer")
                ?.optJSONObject("thumbnail")
                ?.optJSONArray("thumbnails")
            ?: thumbnailContainer
                .optJSONObject("thumbnail")
                ?.optJSONArray("thumbnails")
            ?: thumbnailContainer
                .optJSONArray("thumbnails")
            ?: return ""
        val raw = thumbnails.optJSONObject(thumbnails.length() - 1)?.optString("url") ?: return ""
        return raw.replace(Regex("w\\d+-h\\d+"), "w800-h800")
    }

    private fun isWideThumbnail(thumbnailContainer: JSONObject?): Boolean {
        val thumbnails = thumbnailContainer
            ?.optJSONObject("musicThumbnailRenderer")
            ?.optJSONObject("thumbnail")
            ?.optJSONArray("thumbnails") ?: return false
        val last = thumbnails.optJSONObject(thumbnails.length() - 1) ?: return false
        val width = last.optInt("width")
        val height = last.optInt("height")
        return height > 0 && width.toFloat() / height > 1.3f
    }

    private fun findFirstObjectByKey(node: Any?, key: String): JSONObject? {
        when (node) {
            is JSONObject -> {
                if (node.has(key)) return node.optJSONObject(key)
                for (k in node.keys()) {
                    val found = findFirstObjectByKey(node.opt(k), key)
                    if (found != null) return found
                }
            }

            is JSONArray -> {
                for (i in 0 until node.length()) {
                    val found = findFirstObjectByKey(node.opt(i), key)
                    if (found != null) return found
                }
            }
        }
        return null
    }

    private fun findAllObjectsByKey(node: Any?, key: String, out: MutableList<JSONObject>) {
        when (node) {
            is JSONObject -> {
                if (node.has(key)) node.optJSONObject(key)?.let { out.add(it) }
                for (k in node.keys()) {
                    findAllObjectsByKey(node.opt(k), key, out)
                }
            }

            is JSONArray -> {
                for (i in 0 until node.length()) {
                    findAllObjectsByKey(node.opt(i), key, out)
                }
            }
        }
    }

    private fun parseArtistDetails(root: JSONObject, fallbackName: String): ArtistDetails? {
        val header = root.optJSONObject("header")?.optJSONObject("musicImmersiveHeaderRenderer")

        val name = header?.optJSONObject("title")
            ?.optJSONArray("runs")?.optJSONObject(0)?.optString("text")
            ?: fallbackName

        val thumbnail = extractThumbnailUrl(header?.optJSONObject("thumbnail"))

        val subscriptionButton = header?.optJSONObject("subscriptionButton")
            ?.optJSONObject("subscribeButtonRenderer")
        val subscriberCount = subscriptionButton?.optJSONObject("subscriberCountText")
            ?.optJSONArray("runs")?.optJSONObject(0)?.optString("text")

        val descriptionShelf = findFirstObjectByKey(root, "musicDescriptionShelfRenderer")
        val bio = descriptionShelf?.optJSONObject("description")
            ?.optJSONArray("runs")?.optJSONObject(0)?.optString("text")
        val listenersText = descriptionShelf?.optJSONObject("subheader")
            ?.optJSONArray("runs")?.optJSONObject(0)?.optString("text")

        val topSongs = mutableListOf<SearchResult>()
        val musicShelves = mutableListOf<JSONObject>()
        findAllObjectsByKey(root, "musicShelfRenderer", musicShelves)
        val songsShelf = musicShelves.firstOrNull()
        songsShelf?.optJSONArray("contents")?.let { contents ->
            for (i in 0 until contents.length()) {
                val item = contents.optJSONObject(i)
                    ?.optJSONObject("musicResponsiveListItemRenderer") ?: continue
                val videoId = item.optJSONObject("playlistItemData")?.optString("videoId")
                    ?: continue

                val flexColumns = item.optJSONArray("flexColumns")
                val title = flexColumns?.optJSONObject(0)
                    ?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")
                    ?.optJSONObject("text")
                    ?.optJSONArray("runs")?.optJSONObject(0)?.optString("text") ?: "Desconocido"

                topSongs.add(
                    SearchResult(
                        videoId = videoId,
                        title = title,
                        artist = name,
                        duration = 0,
                        thumbnail = extractThumbnailUrl(item.optJSONObject("thumbnail")),
                        views = "",
                        durationText = "",
                        publishedTime = "",
                        isExplicit = isExplicitItem(item)
                    )
                )
            }
        }

        val carouselShelves = mutableListOf<JSONObject>()
        findAllObjectsByKey(root, "musicCarouselShelfRenderer", carouselShelves)

        val albums = mutableListOf<ArtistAlbum>()
        val singles = mutableListOf<ArtistAlbum>()

        for (carousel in carouselShelves) {
            val headerTitle = carousel.optJSONObject("header")
                ?.optJSONObject("musicCarouselShelfBasicHeaderRenderer")
                ?.optJSONObject("title")
                ?.optJSONArray("runs")?.optJSONObject(0)?.optString("text") ?: ""

            val targetList = when {
                headerTitle.contains("Single", ignoreCase = true) -> singles
                headerTitle.contains("Álbum", ignoreCase = true) ||
                        headerTitle.contains("Album", ignoreCase = true) -> albums

                else -> null
            } ?: continue

            val contents = carousel.optJSONArray("contents") ?: continue
            for (i in 0 until contents.length()) {
                val item = contents.optJSONObject(i)
                    ?.optJSONObject("musicTwoRowItemRenderer") ?: continue

                val browseId = item.optJSONObject("navigationEndpoint")
                    ?.optJSONObject("browseEndpoint")
                    ?.optString("browseId") ?: continue

                val title = item.optJSONObject("title")
                    ?.optJSONArray("runs")?.optJSONObject(0)?.optString("text") ?: "Desconocido"

                val subtitle = item.optJSONObject("subtitle")
                    ?.optJSONArray("runs")?.optJSONObject(0)?.optString("text") ?: ""

                targetList.add(
                    ArtistAlbum(
                        browseId = browseId,
                        title = title,
                        subtitle = subtitle,
                        thumbnail = extractThumbnailUrl(item.optJSONObject("thumbnailRenderer"))
                    )
                )
            }
        }

        return ArtistDetails(
            name = name,
            thumbnail = thumbnail,
            bio = bio,
            listenersText = listenersText,
            subscriberCount = subscriberCount,
            topSongs = topSongs,
            albums = albums,
            singles = singles
        )
    }

    private val songAlbumCache = ConcurrentHashMap<String, SongAlbumInfo>()
    private val songCreditsCache = ConcurrentHashMap<String, SongCredits>()

    private fun pageTypeOf(browseEndpoint: JSONObject?): String? =
        browseEndpoint?.optJSONObject("browseEndpointContextSupportedConfigs")
            ?.optJSONObject("browseEndpointContextMusicConfig")
            ?.optString("pageType")

    suspend fun getSongAlbum(videoId: String): SongAlbumInfo? = withContext(Dispatchers.IO) {
        songAlbumCache[videoId]?.let { return@withContext it }
        try {
            val jsonPayload = """
                {
                    "context": ${buildContext()},
                    "videoId": "$videoId",
                    "isAudioOnly": true,
                    "enablePersistentPlaylistPanel": true
                }
            """.trimIndent()

            val jsonResponse = postJson(NEXT_URL, jsonPayload, tag = "NuvoxSongAlbum")
                ?: return@withContext null
            val root = JSONObject(jsonResponse)
            val panelItem = findFirstObjectByKey(root, "playlistPanelVideoRenderer")
                ?: return@withContext null

            var albumId: String? = null
            var albumTitle = ""
            var artistName = ""

            val runs = panelItem.optJSONObject("longBylineText")?.optJSONArray("runs")
            if (runs != null) {
                for (i in 0 until runs.length()) {
                    val run = runs.optJSONObject(i) ?: continue
                    val browse = run.optJSONObject("navigationEndpoint")?.optJSONObject("browseEndpoint")
                    val pageType = pageTypeOf(browse)
                    when {
                        pageType == "MUSIC_PAGE_TYPE_ALBUM" -> if (albumId == null) {
                            albumId = browse?.optString("browseId")?.takeIf { it.isNotBlank() }
                            albumTitle = run.optString("text")
                        }
                        isArtistPageType(pageType) -> if (artistName.isBlank()) {
                            artistName = run.optString("text")
                        }
                    }
                }
            }

            if (albumId == null) {
                val endpoints = mutableListOf<JSONObject>()
                findAllObjectsByKey(panelItem.optJSONObject("menu"), "browseEndpoint", endpoints)
                findAllObjectsByKey(root, "browseEndpoint", endpoints)
                albumId = endpoints
                    .firstOrNull { pageTypeOf(it) == "MUSIC_PAGE_TYPE_ALBUM" }
                    ?.optString("browseId")
                    ?.takeIf { it.isNotBlank() }
            }

            if (albumId == null) return@withContext null

            if (artistName.isBlank()) {
                artistName = panelItem.optJSONObject("shortBylineText")
                    ?.optJSONArray("runs")?.optJSONObject(0)?.optString("text").orEmpty()
            }

            val thumbs = panelItem.optJSONObject("thumbnail")?.optJSONArray("thumbnails")
            var thumbnail = thumbs
                ?.optJSONObject(thumbs.length() - 1)
                ?.optString("url")
                ?.replace(Regex("w\\d+-h\\d+"), "w800-h800")
                .orEmpty()

            if (albumTitle.isBlank()) {
                val albumDetails = try {
                    getAlbumOrPlaylistDetails(albumId, artistName)
                } catch (e: Exception) {
                    null
                }
                albumTitle = albumDetails?.header?.title?.takeIf { it.isNotBlank() } ?: "Álbum"
                if (thumbnail.isBlank()) {
                    thumbnail = albumDetails?.header?.thumbnail.orEmpty()
                }
            }

            val info = SongAlbumInfo(
                browseId = albumId,
                title = albumTitle,
                artist = artistName,
                thumbnail = thumbnail
            )
            songAlbumCache[videoId] = info
            info
        } catch (e: Exception) {
            PlatformLog.e("NuvoxSongAlbum", "Fallo buscando álbum de $videoId: ${e.message}", e)
            null
        }
    }

    suspend fun getSongCredits(
        videoId: String,
        fallbackTitle: String = "",
        fallbackArtist: String = ""
    ): SongCredits = withContext(Dispatchers.IO) {
        songCreditsCache[videoId]?.let { return@withContext it }

        var title = fallbackTitle
        val artistNames = mutableListOf<String>()
        var albumInfo: SongAlbumInfo? = songAlbumCache[videoId]
        var releaseYearOrDate: String? = null
        var durationText: String? = null
        var viewsText: String? = null
        var distributorOrLabel: String? = null
        var copyright: String? = null
        val roles = mutableListOf<SongCreditRole>()
        var rawDescription: String? = null

        try {
            val jsonPayload = """
                {
                    "context": ${buildContext()},
                    "videoId": "$videoId",
                    "isAudioOnly": true,
                    "enablePersistentPlaylistPanel": true
                }
            """.trimIndent()

            val jsonResponse = postJson(NEXT_URL, jsonPayload, tag = "NuvoxCredits")
            if (jsonResponse != null) {
                val root = JSONObject(jsonResponse)
                val panelItem = findFirstObjectByKey(root, "playlistPanelVideoRenderer")
                if (panelItem != null) {
                    val panelTitle = panelItem.optJSONObject("title")
                        ?.optJSONArray("runs")?.optJSONObject(0)?.optString("text")
                        ?.takeIf { it.isNotBlank() }
                    if (panelTitle != null) title = panelTitle

                    durationText = panelItem.optJSONObject("lengthText")
                        ?.optJSONArray("runs")?.optJSONObject(0)?.optString("text")
                        ?.takeIf { it.isNotBlank() }

                    val thumbs = panelItem.optJSONObject("thumbnail")?.optJSONArray("thumbnails")
                    val thumbUrl = thumbs?.optJSONObject(thumbs.length() - 1)
                        ?.optString("url")
                        ?.replace(Regex("w\\d+-h\\d+"), "w800-h800")
                        .orEmpty()

                    val runs = panelItem.optJSONObject("longBylineText")?.optJSONArray("runs")
                    if (runs != null) {
                        for (i in 0 until runs.length()) {
                            val run = runs.optJSONObject(i) ?: continue
                            val text = run.optString("text").trim()
                            if (text.isBlank() || text == "•") continue
                            val browse = run.optJSONObject("navigationEndpoint")?.optJSONObject("browseEndpoint")
                            val pType = pageTypeOf(browse)
                            when {
                                isArtistPageType(pType) -> {
                                    if (text !in artistNames) artistNames.add(text)
                                }
                                pType == "MUSIC_PAGE_TYPE_ALBUM" -> {
                                    val bId = browse?.optString("browseId")?.takeIf { it.isNotBlank() }
                                    if (bId != null && albumInfo == null) {
                                        albumInfo = SongAlbumInfo(
                                            browseId = bId,
                                            title = text,
                                            artist = artistNames.firstOrNull() ?: fallbackArtist,
                                            thumbnail = thumbUrl
                                        )
                                        songAlbumCache[videoId] = albumInfo!!
                                    }
                                }
                                Regex("^(19|20)\\d{2}$").matches(text) -> {
                                    if (releaseYearOrDate == null) releaseYearOrDate = text
                                }
                                looksLikePlayCountOrViews(text) -> {
                                    if (viewsText == null) viewsText = text
                                }
                            }
                        }
                    }

                    if (artistNames.isEmpty()) {
                        panelItem.optJSONObject("shortBylineText")
                            ?.optJSONArray("runs")?.optJSONObject(0)?.optString("text")
                            ?.takeIf { it.isNotBlank() }
                            ?.let { artistNames.add(it) }
                    }
                }
            }
        } catch (e: Exception) {
            PlatformLog.e("NuvoxCredits", "Fallo en next de getSongCredits: ${e.message}")
        }

        try {
            val youtube = NewPipe.getService(0)
            val extractor = youtube.getStreamExtractor("https://www.youtube.com/watch?v=$videoId")
            extractor.fetchPage()

            if (title.isBlank()) {
                title = extractor.name.orEmpty()
            }
            if (artistNames.isEmpty()) {
                val uploader = extractor.uploaderName?.removeSuffix(" - Topic")?.trim().orEmpty()
                if (uploader.isNotBlank()) artistNames.add(uploader)
            }
            if (viewsText == null && extractor.viewCount > 0) {
                viewsText = formatViewCount(extractor.viewCount)
            }
            if (releaseYearOrDate == null) {
                releaseYearOrDate = extractor.textualUploadDate?.takeIf { it.isNotBlank() }
            }

            val desc = extractor.description?.content
                ?.replace(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE), "\n")
                ?.replace(Regex("<[^>]+>"), "")
                ?.trim()

            if (!desc.isNullOrBlank()) {
                rawDescription = desc
                parseDescriptionCredits(
                    description = desc,
                    onDistributor = { if (distributorOrLabel == null) distributorOrLabel = it },
                    onCopyright = { if (copyright == null) copyright = it },
                    onReleaseDate = { releaseYearOrDate = it },
                    onRole = { role, names ->
                        val existingIdx = roles.indexOfFirst { it.role.equals(role, ignoreCase = true) }
                        if (existingIdx >= 0) {
                            val current = roles[existingIdx]
                            if (!current.names.contains(names, ignoreCase = true)) {
                                roles[existingIdx] = current.copy(names = "${current.names}, $names")
                            }
                        } else {
                            roles.add(SongCreditRole(role, names))
                        }
                    }
                )
            }
        } catch (e: Exception) {
            PlatformLog.e("NuvoxCredits", "Fallo en NewPipe de getSongCredits: ${e.message}")
        }

        val finalArtists = artistNames.takeIf { it.isNotEmpty() }?.joinToString(", ")
            ?: fallbackArtist.ifBlank { "Artista desconocido" }

        if (roles.none { it.role.equals("Intérpretes", ignoreCase = true) || it.role.equals("Artista principal", ignoreCase = true) }) {
            roles.add(0, SongCreditRole("Intérpretes", finalArtists))
        }

        val credits = SongCredits(
            videoId = videoId,
            title = title.ifBlank { fallbackTitle.ifBlank { "Canción" } },
            artists = finalArtists,
            album = albumInfo,
            releaseDate = releaseYearOrDate,
            durationText = durationText,
            viewsText = viewsText,
            distributorOrLabel = distributorOrLabel,
            copyright = copyright,
            roles = roles,
            rawDescription = rawDescription
        )
        songCreditsCache[videoId] = credits
        credits
    }

    private fun formatViewCount(views: Long): String {
        return when {
            views >= 1_000_000_000L -> String.format("%.1f B reproducciones", views / 1_000_000_000.0)
            views >= 1_000_000L -> String.format("%.1f M reproducciones", views / 1_000_000.0)
            views >= 1_000L -> String.format("%.1f K reproducciones", views / 1_000.0)
            else -> "$views reproducciones"
        }
    }

    private val ROLE_TRANSLATIONS = mapOf(
        "composer" to "Compositor",
        "lyricist" to "Letrista",
        "writer" to "Autor / Compositor",
        "songwriter" to "Autor / Compositor",
        "author" to "Autor",
        "producer" to "Productor",
        "music producer" to "Productor musical",
        "executive producer" to "Productor ejecutivo",
        "associated performer" to "Intérprete asociado",
        "main artist" to "Artista principal",
        "featured artist" to "Artista invitado",
        "vocals" to "Voz",
        "lead vocals" to "Voz principal",
        "background vocalist" to "Coros",
        "guitar" to "Guitarra",
        "acoustic guitar" to "Guitarra acústica",
        "electric guitar" to "Guitarra eléctrica",
        "bass" to "Bajo",
        "bass guitar" to "Bajo",
        "drums" to "Batería",
        "keyboards" to "Teclados",
        "piano" to "Piano",
        "synthesizer" to "Sintetizador",
        "percussion" to "Percusión",
        "strings" to "Cuerdas",
        "arranger" to "Arreglista",
        "mixer" to "Mezcla",
        "mixing engineer" to "Ingeniero de mezcla",
        "mastering engineer" to "Ingeniero de masterización",
        "recording engineer" to "Ingeniero de grabación",
        "engineer" to "Ingeniero de sonido",
        "studio personnel" to "Personal de estudio",
        "programmer" to "Programación",
        "director" to "Director",
        "produced by" to "Producido por",
        "written by" to "Escrito por",
        "mixed by" to "Mezclado por",
        "mastered by" to "Masterizado por",
        "directed by" to "Dirigido por"
    )

    private fun parseDescriptionCredits(
        description: String,
        onDistributor: (String) -> Unit,
        onCopyright: (String) -> Unit,
        onReleaseDate: (String) -> Unit,
        onRole: (String, String) -> Unit
    ) {
        val lines = description.lines().map { it.trim() }.filter { it.isNotBlank() }
        for (line in lines) {
            val lower = line.lowercase()
            when {
                lower.startsWith("provided to youtube by ") -> {
                    val dist = line.substring("Provided to YouTube by ".length).trim()
                    if (dist.isNotBlank()) onDistributor(dist)
                }
                line.startsWith("℗") || line.startsWith("©") || lower.startsWith("(p)") || lower.startsWith("(c)") -> {
                    onCopyright(line)
                }
                lower.startsWith("released on:") -> {
                    val date = line.substringAfter(":").trim()
                    if (date.isNotBlank()) onReleaseDate(date)
                }
                line.contains(":") && !lower.startsWith("http") && !lower.contains("http://") && !lower.contains("https://") -> {
                    val rawKey = line.substringBefore(":").trim()
                    val rawVal = line.substringAfter(":").trim()
                    if (rawKey.length in 2..36 && rawVal.length in 2..120) {
                        val translatedRole = ROLE_TRANSLATIONS[rawKey.lowercase()]
                        if (translatedRole != null) {
                            onRole(translatedRole, rawVal)
                        }
                    }
                }
            }
        }
    }

    suspend fun getRelatedSongs(videoId: String, maxPerArtist: Int = 2): List<SearchResult> =
        withContext(Dispatchers.IO) {
            val rawResults = mutableListOf<SearchResult>()

            try {
                val jsonPayload = """
                    {
                        "context": ${buildContext()},
                        "videoId": "$videoId",
                        "playlistId": "RDAMVM$videoId",
                        "isAudioOnly": true,
                        "enablePersistentPlaylistPanel": true
                    }
                """.trimIndent()

                val jsonResponse = postJson(NEXT_URL, jsonPayload, tag = "NuvoxRelated")
                if (jsonResponse != null) {
                    val root = JSONObject(jsonResponse)
                    val panelVideos = mutableListOf<JSONObject>()
                    findAllObjectsByKey(root, "playlistPanelVideoRenderer", panelVideos)

                    for (panelItem in panelVideos) {
                        val relVideoId = panelItem.optString("videoId").takeIf { it.isNotBlank() } ?: continue
                        if (relVideoId == videoId) continue

                        val title = panelItem.optJSONObject("title")
                            ?.optJSONArray("runs")?.optJSONObject(0)?.optString("text")
                            ?.takeIf { it.isNotBlank() } ?: continue

                        val artist = panelItem.optJSONObject("shortBylineText")
                            ?.optJSONArray("runs")?.optJSONObject(0)?.optString("text")
                            ?.takeIf { it.isNotBlank() }
                            ?: panelItem.optJSONObject("longBylineText")
                                ?.optJSONArray("runs")?.optJSONObject(0)?.optString("text")
                            ?: "Artista"

                        val durationText = panelItem.optJSONObject("lengthText")
                            ?.optJSONArray("runs")?.optJSONObject(0)?.optString("text")
                            .orEmpty()

                        val thumbs = panelItem.optJSONObject("thumbnail")?.optJSONArray("thumbnails")
                        val thumbUrl = thumbs?.optJSONObject(thumbs.length() - 1)
                            ?.optString("url")
                            ?.replace(Regex("w\\d+-h\\d+"), "w800-h800")
                            .orEmpty()

                        rawResults.add(
                            SearchResult(
                                videoId = relVideoId,
                                title = title,
                                artist = artist,
                                duration = 0,
                                thumbnail = thumbUrl,
                                views = "",
                                durationText = durationText,
                                publishedTime = ""
                            )
                        )
                    }
                }
            } catch (e: Exception) {
                PlatformLog.e("NuvoxRelated", "Fallo en radio RDAMVM: ${e.message}")
            }

            if (rawResults.size < 8) {
                try {
                    val youtube = NewPipe.getService(0)
                    val extractor =
                        youtube.getStreamExtractor("https://www.youtube.com/watch?v=$videoId")
                    extractor.fetchPage()

                    val relatedItems = extractor.relatedItems?.items.orEmpty()

                    for (item in relatedItems) {
                        val related = item as? StreamInfoItem ?: continue
                        val relatedVideoId = extractVideoId(related.url) ?: continue
                        if (relatedVideoId == videoId) continue

                        val thumbnailUrl = related.thumbnails
                            ?.maxByOrNull { it.height }
                            ?.url ?: ""

                        rawResults.add(
                            SearchResult(
                                videoId = relatedVideoId,
                                title = related.name ?: "Desconocido",
                                artist = related.uploaderName ?: "Artista",
                                duration = 0,
                                thumbnail = thumbnailUrl,
                                views = "",
                                durationText = "",
                                publishedTime = ""
                            )
                        )
                    }
                } catch (e: Exception) {
                    PlatformLog.e("NuvoxRelated", "Fallo al obtener relacionados NewPipe: ${e.message}", e)
                }
            }

            val diversified = diversify(rawResults, maxPerArtist)
            PlatformLog.d(
                "NuvoxRelated",
                "Relacionados crudos: ${rawResults.size}, diversificados: ${diversified.size}"
            )
            return@withContext diversified
        }

    suspend fun generatePlaylistFromSong(
        seed: SearchResult,
        targetSize: Int = 22
    ): List<SearchResult> = withContext(Dispatchers.IO) {
        val related = try {
            getRelatedSongs(seed.videoId, maxPerArtist = 3)
        } catch (e: Exception) {
            PlatformLog.e("NuvoxRelated", "Fallo generatePlaylistFromSong: ${e.message}", e)
            emptyList()
        }
        val tracks = related
            .filter { it.videoId.isNotBlank() && it.videoId != seed.videoId }
            .distinctBy { it.videoId }
            .take((targetSize - 1).coerceAtLeast(0))
        listOf(seed) + tracks
    }

    private fun diversify(songs: List<SearchResult>, maxPerArtist: Int): List<SearchResult> {
        val seenTitleKeys = mutableSetOf<String>()
        val countPerArtist = mutableMapOf<String, Int>()
        val result = mutableListOf<SearchResult>()

        for (song in songs) {
            val titleKey = normalizeTitle(song.title)
            val artistKey = song.artist.trim().lowercase()
            val dedupeKey = "$titleKey|$artistKey"

            if (seenTitleKeys.contains(dedupeKey)) continue

            val currentCount = countPerArtist.getOrDefault(artistKey, 0)
            if (currentCount >= maxPerArtist) continue

            seenTitleKeys.add(dedupeKey)
            countPerArtist[artistKey] = currentCount + 1
            result.add(song)
        }

        return result
    }

    private fun normalizeTitle(title: String): String {
        return title
            .lowercase()
            .replace(Regex("\\(.*?\\)"), " ")
            .replace(Regex("\\[.*?\\]"), " ")
            .replace(
                Regex(
                    "(?i)\\b(official video|official audio|official music video|video oficial|" +
                            "audio oficial|lyrics|lyric video|en vivo|live|en directo|remix|cover|" +
                            "acustico|acústico|hd|4k|videoclip)\\b"
                ),
                " "
            )
            .replace(Regex("[^a-z0-9ñáéíóúü ]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun extractVideoId(url: String): String? {
        return try {
            val query = URI(url).query ?: return null
            query.split("&")
                .map { it.split("=") }
                .firstOrNull { it.size == 2 && it[0] == "v" }
                ?.get(1)
        } catch (e: Exception) {
            null
        }
    }

    private const val MOODS_AND_GENRES_BROWSE_ID = "FEmusic_moods_and_genres"
    private const val MOODS_AND_GENRES_CATEGORY_BROWSE_ID = "FEmusic_moods_and_genres_category"
    private const val HOME_BROWSE_ID = "FEmusic_home"
    private const val CHARTS_BROWSE_ID = "FEmusic_charts"
    private const val HISTORY_BROWSE_ID = "FEmusic_history"
    private const val LIKED_VIDEOS_BROWSE_ID = "FEmusic_liked_videos"
    private const val LIKED_PLAYLISTS_BROWSE_ID = "FEmusic_liked_playlists"
    private const val MAX_HOME_CONTINUATION_PAGES = 8

    private val CATEGORY_COLOR_PALETTE = listOf(
        0xFFE91E63L, 0xFF9C27B0L, 0xFF3F51B5L, 0xFF00BCD4L,
        0xFF009688L, 0xFF795548L, 0xFF607D8BL, 0xFFF44336L,
        0xFFFF9800L, 0xFF673AB7L
    )

    private fun colorForCategory(title: String, rawColorArgb: Long?): Long {
        if (rawColorArgb != null) return rawColorArgb
        val index = kotlin.math.abs(title.hashCode()) % CATEGORY_COLOR_PALETTE.size
        return CATEGORY_COLOR_PALETTE[index]
    }

    private fun findAllLongColorValues(node: Any?, out: MutableList<Long>) {
        when (node) {
            is JSONObject -> {
                for (k in node.keys()) {
                    if (k.contains("color", ignoreCase = true)) {
                        val value = node.opt(k)
                        if (value is Number) out.add(value.toLong() and 0xFFFFFFFFL)
                    }
                    findAllLongColorValues(node.opt(k), out)
                }
            }

            is JSONArray -> {
                for (i in 0 until node.length()) {
                    findAllLongColorValues(node.opt(i), out)
                }
            }
        }
    }

    suspend fun getMoodsAndGenres(): List<MoodGenreSection> = withContext(Dispatchers.IO) {
        val sections = mutableListOf<MoodGenreSection>()
        try {
            val jsonPayload = """
                {
                    "context": ${buildContext()},
                    "browseId": "$MOODS_AND_GENRES_BROWSE_ID"
                }
            """.trimIndent()

            val jsonResponse = postJson(BROWSE_URL, jsonPayload, tag = "NuvoxMoods")
                ?: return@withContext emptyList()
            val root = JSONObject(jsonResponse)

            val sectionContents = root.optJSONObject("contents")
                ?.optJSONObject("singleColumnBrowseResultsRenderer")
                ?.optJSONArray("tabs")
                ?.optJSONObject(0)
                ?.optJSONObject("tabRenderer")
                ?.optJSONObject("content")
                ?.optJSONObject("sectionListRenderer")
                ?.optJSONArray("contents")
                ?: return@withContext emptyList()

            for (i in 0 until sectionContents.length()) {
                val rawSection = sectionContents.optJSONObject(i) ?: continue
                val grid = rawSection.optJSONObject("gridRenderer")
                    ?: rawSection.optJSONObject("itemSectionRenderer")?.optJSONArray("contents")?.optJSONObject(0)?.optJSONObject("gridRenderer")
                    ?: continue

                val sectionTitle = grid.optJSONObject("header")
                    ?.optJSONObject("gridHeaderRenderer")
                    ?.optJSONObject("title")
                    ?.optJSONArray("runs")?.optJSONObject(0)?.optString("text")
                    ?: grid.optJSONObject("header")?.optJSONObject("gridHeaderRenderer")?.optJSONObject("title")?.optString("text")
                    ?: "Categorías"

                val items = grid.optJSONArray("items") ?: continue
                val categories = mutableListOf<MoodGenreCategory>()

                for (j in 0 until items.length()) {
                    val itemObj = items.optJSONObject(j) ?: continue
                    val button = itemObj.optJSONObject("musicNavigationButtonRenderer")
                        ?: itemObj.optJSONObject("buttonRenderer")
                        ?: continue

                    val title = button.optJSONObject("buttonText")
                        ?.optJSONArray("runs")?.optJSONObject(0)?.optString("text")
                        ?: button.optJSONObject("title")?.optJSONArray("runs")?.optJSONObject(0)?.optString("text")
                        ?: button.optJSONObject("buttonText")?.optString("text")
                        ?: button.optJSONObject("text")?.optString("text")
                        ?: continue

                    val clickCommand = button.optJSONObject("clickCommand")
                        ?: button.optJSONObject("navigationEndpoint")
                    val browseEndpoint = clickCommand?.optJSONObject("browseEndpoint")
                    val params = browseEndpoint?.optString("params")
                        ?.takeIf { it.isNotBlank() }
                        ?: browseEndpoint?.optString("browseId")
                        ?: ""

                    if (params.isBlank()) continue

                    val rawColors = mutableListOf<Long>()
                    findAllLongColorValues(button, rawColors)

                    categories.add(
                        MoodGenreCategory(
                            title = title,
                            params = params,
                            colorArgb = colorForCategory(title, rawColors.firstOrNull())
                        )
                    )
                }

                if (categories.isNotEmpty()) {
                    sections.add(MoodGenreSection(sectionTitle, categories))
                }
            }
        } catch (e: Exception) {
            PlatformLog.e("NuvoxMoods", "Fallo obteniendo moods & genres: ${e.message}", e)
        }
        return@withContext sections
    }

    private val moodPlaylistsCache = SynchronizedCache<String, List<MoodPlaylist>>()

    suspend fun getMoodCategoryPlaylists(params: String): List<MoodPlaylist> =
        withContext(Dispatchers.IO) {
            moodPlaylistsCache.getOrPut(params) { fetchMoodCategoryPlaylistsFromNetwork(params) }
                ?: emptyList()
        }

    private fun fetchMoodCategoryPlaylistsFromNetwork(params: String): List<MoodPlaylist>? {
        val playlists = mutableListOf<MoodPlaylist>()
        try {
            val jsonPayload = """
                {
                    "context": ${buildContext()},
                    "browseId": "$MOODS_AND_GENRES_CATEGORY_BROWSE_ID",
                    "params": "$params"
                }
            """.trimIndent()

            val jsonResponse = postJson(BROWSE_URL, jsonPayload, tag = "NuvoxMoods") ?: return null
            val root = JSONObject(jsonResponse)

            val sectionContents = root.optJSONObject("contents")
                ?.optJSONObject("singleColumnBrowseResultsRenderer")
                ?.optJSONArray("tabs")
                ?.optJSONObject(0)
                ?.optJSONObject("tabRenderer")
                ?.optJSONObject("content")
                ?.optJSONObject("sectionListRenderer")
                ?.optJSONArray("contents")
                ?: return null

            for (i in 0 until sectionContents.length()) {
                val section = sectionContents.optJSONObject(i) ?: continue

                val items = when {
                    section.has("gridRenderer") ->
                        section.optJSONObject("gridRenderer")?.optJSONArray("items")

                    section.has("musicCarouselShelfRenderer") ->
                        section.optJSONObject("musicCarouselShelfRenderer")
                            ?.optJSONArray("contents")

                    section.has("musicImmersiveCarouselShelfRenderer") ->
                        section.optJSONObject("musicImmersiveCarouselShelfRenderer")
                            ?.optJSONArray("contents")

                    else -> null
                } ?: continue

                for (j in 0 until items.length()) {
                    val item = items.optJSONObject(j)
                        ?.optJSONObject("musicTwoRowItemRenderer") ?: continue

                    val browseId = item.optJSONObject("navigationEndpoint")
                        ?.optJSONObject("browseEndpoint")
                        ?.optString("browseId") ?: continue

                    val title = item.optJSONObject("title")
                        ?.optJSONArray("runs")?.optJSONObject(0)?.optString("text") ?: "Playlist"

                    val subtitle = item.optJSONObject("subtitle")
                        ?.optJSONArray("runs")?.optJSONObject(0)?.optString("text") ?: ""

                    playlists.add(
                        MoodPlaylist(
                            browseId = browseId,
                            title = title,
                            subtitle = subtitle,
                            thumbnail = extractThumbnailUrl(item.optJSONObject("thumbnailRenderer"))
                                .ifBlank { extractThumbnailUrl(item.optJSONObject("thumbnail")) }
                        )
                    )
                }
            }

            if (playlists.isEmpty()) return null
        } catch (e: Exception) {
            PlatformLog.e("NuvoxMoods", "Fallo obteniendo playlists de la categoría: ${e.message}", e)
            return null
        }
        return playlists
    }

    /**
     * Permite cargar la portada filtrada por un chip de estado de ánimo (ej. Relax, Energía, Entrenar).
     */
    suspend fun getHomeFeedByChip(chipParams: String): List<HomeSection> = withContext(Dispatchers.IO) {
        val sections = mutableListOf<HomeSection>()
        var pageNumber = 1
        try {
            val firstPage = fetchHomeSectionsPage(continuation = null, filterParams = chipParams)
                ?: return@withContext emptyList()
            sections.addAll(parseHomeSectionContents(firstPage.sectionContents))

            var continuationToken = firstPage.continuationToken
            while (continuationToken != null && pageNumber < 4) {
                pageNumber++
                val nextPage = fetchHomeSectionsPage(
                    continuation = continuationToken,
                    visitorData = firstPage.visitorData
                ) ?: break
                val newSections = parseHomeSectionContents(nextPage.sectionContents)
                if (newSections.isEmpty() && nextPage.continuationToken == null) break
                sections.addAll(newSections)
                continuationToken = nextPage.continuationToken
            }
        } catch (e: Exception) {
            PlatformLog.e("NuvoxHome", "Fallo obteniendo Home por chip: ${e.message}", e)
        }
        deduplicateHomeSections(sections)
    }

    /**
     * Obtiene el Home Feed principal:
     * - Con cuenta de Google: extrae todas las páginas de `FEmusic_home` (incluyendo Mixes personalizados,
     *   Supermix, Radios, tarjetas destacadas y podcasts) y las combina en paralelo con el Historial
     *   reciente de la cuenta (`FEmusic_history`), "Tus Me Gusta" (`FEmusic_liked_videos`),
     *   "Tus Playlists guardadas" (`FEmusic_liked_playlists`) y Tendencias/Lanzamientos.
     * - Sin cuenta de Google (Invitado): activa `enrichGuestHomeFeed`.
     */
    suspend fun getHomeFeed(): List<HomeSection> = withContext(Dispatchers.IO) {
        val baseSections = mutableListOf<HomeSection>()
        var pageNumber = 1
        try {
            val firstPage = fetchHomeSectionsPage(continuation = null)
            if (firstPage != null) {
                if (firstPage.chips.isNotEmpty()) {
                    cachedHomeChips = firstPage.chips
                }
                baseSections.addAll(parseHomeSectionContents(firstPage.sectionContents))

                var continuationToken = firstPage.continuationToken
                while (continuationToken != null && pageNumber < MAX_HOME_CONTINUATION_PAGES) {
                    pageNumber++
                    val nextPage = fetchHomeSectionsPage(
                        continuation = continuationToken,
                        visitorData = firstPage.visitorData
                    ) ?: break
                    val newSections = parseHomeSectionContents(nextPage.sectionContents)
                    if (newSections.isEmpty() && nextPage.continuationToken == null) break
                    baseSections.addAll(newSections)
                    continuationToken = nextPage.continuationToken
                }
            }
        } catch (e: Exception) {
            PlatformLog.e("NuvoxHome", "Fallo obteniendo Home feed base: ${e.message}", e)
        }

        val finalSections = if (isLoggedIn()) {
            enrichAuthenticatedHomeFeed(baseSections)
        } else {
            enrichGuestHomeFeed(baseSections)
        }

        return@withContext deduplicateHomeSections(finalSections)
    }

    /**
     * Enriquecedor en paralelo exclusivo para cuando el usuario TIENE su cuenta de Google iniciada.
     * Suma sus "Me gusta", su Historial real sincronizado, sus Playlists guardadas,
     * secciones de su primer chip de estado de ánimo y Rankings/Novedades.
     */
    private suspend fun enrichAuthenticatedHomeFeed(baseSections: List<HomeSection>): List<HomeSection> =
        coroutineScope {
            val historyDeferred = async {
                runCatching { fetchPersonalLibrarySection(HISTORY_BROWSE_ID, "Escuchado recientemente en tu cuenta", HomeSectionLayout.LIST) }
                    .getOrNull()
            }
            val likedSongsDeferred = async {
                runCatching { fetchPersonalLibrarySection(LIKED_VIDEOS_BROWSE_ID, "Tus canciones que te gustan", HomeSectionLayout.CAROUSEL) }
                    .getOrNull()
            }
            val likedPlaylistsDeferred = async {
                runCatching { fetchPersonalLibrarySection(LIKED_PLAYLISTS_BROWSE_ID, "Tus playlists y mixes guardados", HomeSectionLayout.CAROUSEL) }
                    .getOrNull()
            }
            val exploreDeferred = async {
                runCatching { getExploreFeed() }.getOrNull()
            }
            val chartsDeferred = async {
                runCatching { getChartsFeed(CHARTS_BROWSE_ID, null) }.getOrDefault(emptyList())
            }

            // Si la portada devolvió chips personalizados (ej. Relax, Energía), traemos 1 página del primer chip
            val firstChip = cachedHomeChips.firstOrNull()
            val chipSectionDeferred = if (firstChip != null) {
                async {
                    runCatching {
                        val page = fetchHomeSectionsPage(continuation = null, filterParams = firstChip.params)
                        page?.let { parseHomeSectionContents(it.sectionContents).firstOrNull() }
                            ?.let { sec -> sec.copy(title = "Para tu momento: ${firstChip.title}") }
                    }.getOrNull()
                }
            } else null

            val historySection = historyDeferred.await()
            val likedSongsSection = likedSongsDeferred.await()
            val likedPlaylistsSection = likedPlaylistsDeferred.await()
            val exploreFeed = exploreDeferred.await()
            val chartsSections = chartsDeferred.await()
            val chipSection = chipSectionDeferred?.await()

            val result = mutableListOf<HomeSection>()

            // 1. Primera sección de Inicio (suele ser Selección rápida / Speed Dial / Supermix)
            if (baseSections.isNotEmpty()) {
                result.add(baseSections.first())
            }

            // 2. Insertar "Escuchado recientemente" y "Tus canciones que te gustan" bien arriba
            historySection?.takeIf { it.items.isNotEmpty() }?.let { result.add(it) }
            likedSongsSection?.takeIf { it.items.isNotEmpty() }?.let { result.add(it) }

            // 3. Insertar el segundo bloque de secciones nativas personalizadas (Mixes, Similares a...)
            if (baseSections.size > 1) {
                result.addAll(baseSections.drop(1).take(4))
            }

            // 4. Insertar las Playlists y Mixes guardados del usuario + sección del chip de ánimo
            likedPlaylistsSection?.takeIf { it.items.isNotEmpty() }?.let { result.add(it) }
            chipSection?.takeIf { it.items.isNotEmpty() }?.let { result.add(it) }

            // 5. Resto de secciones personalizadas de FEmusic_home
            if (baseSections.size > 5) {
                result.addAll(baseSections.drop(5))
            }

            // 6. Complementar al final con Novedades y Charts de Argentina para que nunca quede corto
            exploreFeed?.sections?.forEach { sec ->
                if (sec.items.isNotEmpty()) result.add(sec)
            }
            chartsSections.forEach { sec ->
                if (sec.items.isNotEmpty()) result.add(sec)
            }

            // Si por alguna razón la cuenta es nueva y aún no tiene historial, respaldar con catálogo
            if (result.size < 6) {
                return@coroutineScope enrichGuestHomeFeed(result)
            }

            result
        }

    /**
     * Consulta un endpoint privado de la biblioteca del usuario logueado
     * (`FEmusic_history`, `FEmusic_liked_videos`, `FEmusic_liked_playlists`) y lo transforma en un `HomeSection`.
     */
    private fun fetchPersonalLibrarySection(
        browseId: String,
        sectionTitle: String,
        preferredLayout: HomeSectionLayout
    ): HomeSection? {
        if (!isLoggedIn()) return null
        val jsonPayload = """
            {
                "context": ${buildContext()},
                "browseId": "$browseId"
            }
        """.trimIndent()

        val jsonResponse = postJson(BROWSE_URL, jsonPayload, tag = "NuvoxPersonalLib") ?: return null
        val root = JSONObject(jsonResponse)

        val items = mutableListOf<HomeItem>()

        // Buscar tanto en grillas (playlists/álbumes) como en estanterías de listas (canciones)
        val twoRowNodes = mutableListOf<JSONObject>()
        findAllObjectsByKey(root, "musicTwoRowItemRenderer", twoRowNodes)
        for (node in twoRowNodes) {
            val wrapper = JSONObject().put("musicTwoRowItemRenderer", node)
            parseHomeItem(wrapper)?.let { item ->
                // Evitar el botón "Nueva playlist" vacía
                if (!item.id.startsWith("FEmusic_") && item.title.isNotBlank()) {
                    items.add(item)
                }
            }
            if (items.size >= 16) break
        }

        if (items.isEmpty()) {
            val listNodes = mutableListOf<JSONObject>()
            findAllObjectsByKey(root, "musicResponsiveListItemRenderer", listNodes)
            for (node in listNodes) {
                val wrapper = JSONObject().put("musicResponsiveListItemRenderer", node)
                parseHomeItem(wrapper)?.let { items.add(it) }
                if (items.size >= 16) break
            }
        }

        val distinctItems = items.distinctBy { "${it.type}:${it.id}" }
        if (distinctItems.isEmpty()) return null

        return HomeSection(
            title = sectionTitle,
            layout = preferredLayout,
            items = distinctItems,
            moreBrowseId = browseId
        )
    }

    /**
     * Enriquecedor en paralelo para que la portada sin cuenta de Google tenga
     * tanto o más contenido que una sesión autenticada.
     */
    private suspend fun enrichGuestHomeFeed(baseSections: List<HomeSection>): List<HomeSection> =
        coroutineScope {
            val combined = mutableListOf<HomeSection>()
            combined.addAll(baseSections)

            val exploreDeferred = async {
                runCatching { getExploreFeed() }.getOrNull()
            }
            val chartsDeferred = async {
                runCatching { getChartsFeed(CHARTS_BROWSE_ID, null) }.getOrDefault(emptyList())
            }
            val moodsDeferred = async {
                runCatching { getMoodsAndGenres() }.getOrDefault(emptyList())
            }

            val hasSongSection = baseSections.any { sec ->
                sec.items.any { it.type == HomeItemType.SONG }
            }

            val curatedSongSeeds = listOf(
                Triple("Selección rápida: Éxitos en Argentina", "exitos argentina top hits oficial", HomeSectionLayout.LIST),
                Triple("Clásicos del Rock Nacional", "rock nacional argentino clasicos soda charly redondo", HomeSectionLayout.CAROUSEL),
                Triple("Tendencias Globales", "global hits 2025 2026 official audio", HomeSectionLayout.LIST),
                Triple("Pop y Urbano para hoy", "pop latino urbano hits canciones", HomeSectionLayout.CAROUSEL)
            )

            val songSectionsDeferred = if (!hasSongSection || baseSections.size < 5) {
                curatedSongSeeds.map { (sectionTitle, query, layout) ->
                    async {
                        val tracks = runCatching { searchSongs(query) }.getOrDefault(emptyList())
                        if (tracks.isNotEmpty()) {
                            HomeSection(
                                title = sectionTitle,
                                layout = layout,
                                items = tracks.take(12).mapIndexed { idx, track ->
                                    HomeItem(
                                        type = HomeItemType.SONG,
                                        id = track.videoId,
                                        title = track.title,
                                        subtitle = track.artist,
                                        thumbnail = track.thumbnail,
                                        rank = if (layout == HomeSectionLayout.LIST) idx + 1 else null
                                    )
                                }
                            )
                        } else null
                    }
                }
            } else {
                emptyList()
            }

            val exploreFeed = exploreDeferred.await()
            val chartsSections = chartsDeferred.await()
            val moodGroups = moodsDeferred.await()
            val curatedSongSections = songSectionsDeferred.awaitAll().filterNotNull()

            if (curatedSongSections.isNotEmpty()) {
                val firstSongShelf = curatedSongSections.first()
                if (combined.isEmpty()) {
                    combined.add(firstSongShelf)
                } else {
                    combined.add(1.coerceAtMost(combined.size), firstSongShelf)
                }
            }

            exploreFeed?.sections?.forEach { sec ->
                if (sec.items.isNotEmpty()) {
                    combined.add(sec)
                }
            }

            chartsSections.forEach { sec ->
                if (sec.items.isNotEmpty()) {
                    combined.add(sec)
                }
            }

            if (curatedSongSections.size > 1) {
                combined.addAll(curatedSongSections.drop(1))
            }

            val topCategories = moodGroups
                .flatMap { it.categories }
                .filter { it.params.isNotBlank() }
                .take(4)

            if (topCategories.isNotEmpty()) {
                val categorySections = topCategories.map { category ->
                    async {
                        val playlists = runCatching {
                            getMoodCategoryPlaylists(category.params)
                        }.getOrDefault(emptyList())

                        if (playlists.isNotEmpty()) {
                            HomeSection(
                                title = "Playlists: ${category.title}",
                                layout = HomeSectionLayout.CAROUSEL,
                                items = playlists.take(12).map { pl ->
                                    HomeItem(
                                        type = HomeItemType.PLAYLIST,
                                        id = pl.browseId,
                                        title = pl.title,
                                        subtitle = pl.subtitle.ifBlank { category.title },
                                        thumbnail = pl.thumbnail
                                    )
                                }
                            )
                        } else null
                    }
                }.awaitAll().filterNotNull()

                combined.addAll(categorySections)

                val allCategories = moodGroups.flatMap { it.categories }.take(12)
                if (allCategories.isNotEmpty()) {
                    combined.add(
                        HomeSection(
                            title = "Explorar por estado de ánimo y género",
                            layout = HomeSectionLayout.GRID,
                            items = allCategories.map { cat ->
                                HomeItem(
                                    type = HomeItemType.PLAYLIST,
                                    id = "mood:${cat.params}",
                                    title = cat.title,
                                    subtitle = "Ánimo y géneros",
                                    thumbnail = "",
                                    colorArgb = cat.colorArgb
                                )
                            }
                        )
                    )
                }
            }

            combined
        }

    private fun deduplicateHomeSections(sections: List<HomeSection>): List<HomeSection> {
        val result = mutableListOf<HomeSection>()
        val seenTitles = mutableSetOf<String>()
        val seenItemSignatures = mutableSetOf<String>()

        for (sec in sections) {
            val distinctItems = sec.items.distinctBy { "${it.type}:${it.id}" }
            if (distinctItems.isEmpty()) continue

            val cleanedSec = sec.copy(items = distinctItems)
            val normTitle = cleanedSec.title.trim().lowercase()
            val itemSig = distinctItems.take(5).joinToString("|") { "${it.type}:${it.id}" }

            if (itemSig.isNotBlank() && !seenItemSignatures.add(itemSig)) continue

            if (normTitle in seenTitles && normTitle in setOf("destacado", "accesos directos", "selección rápida")) {
                result.add(cleanedSec)
            } else if (seenTitles.add(normTitle)) {
                result.add(cleanedSec)
            } else {
                // Si el título ya apareció pero sus canciones/mixes son distintos, lo conservamos
                result.add(cleanedSec)
            }
        }
        return result
    }

    private const val HOME_FEED_TTL_MS = 4 * 60 * 60 * 1000L

    private data class CachedHomeFeed(
        val sections: List<HomeSection>,
        val fetchedAtEpochMs: Long,
        val wasLoggedIn: Boolean,
        val cookieHash: Int
    )

    @Volatile
    private var cachedHomeFeed: CachedHomeFeed? = null

    suspend fun getHomeFeedCached(forceRefresh: Boolean = false): List<HomeSection> {
        val cached = cachedHomeFeed
        val now = System.currentTimeMillis()
        val currentLoggedIn = isLoggedIn()
        val currentCookieHash = sessionCookie?.hashCode() ?: 0

        if (!forceRefresh &&
            cached != null &&
            cached.wasLoggedIn == currentLoggedIn &&
            cached.cookieHash == currentCookieHash &&
            now - cached.fetchedAtEpochMs < HOME_FEED_TTL_MS
        ) {
            return cached.sections
        }

        val fresh = getHomeFeed()
        if (fresh.isNotEmpty()) {
            cachedHomeFeed = CachedHomeFeed(
                sections = fresh,
                fetchedAtEpochMs = now,
                wasLoggedIn = currentLoggedIn,
                cookieHash = currentCookieHash
            )
        }
        return fresh
    }

    private data class HomeFeedPage(
        val sectionContents: JSONArray?,
        val continuationToken: String?,
        val visitorData: String?,
        val chips: List<HomeFilterChip>
    )

    private fun fetchHomeSectionsPage(
        continuation: String?,
        visitorData: String? = currentVisitorData,
        filterParams: String? = null
    ): HomeFeedPage? {
        val jsonResponse = if (continuation == null) {
            val paramsField = if (!filterParams.isNullOrBlank()) {
                """,
                    "params": "${filterParams.replace("\"", "\\\"")}""""
            } else ""
            val jsonPayload = """
                {
                    "context": ${buildContext(visitorData)},
                    "browseId": "$HOME_BROWSE_ID"$paramsField
                }
            """.trimIndent()
            postJson(
                url = BROWSE_URL,
                jsonPayload = jsonPayload,
                tag = "NuvoxHome",
                visitorDataHeader = visitorData
            )
        } else {
            val safeContinuation = continuation.replace("\"", "\\\"")
            val jsonPayload = """
                {
                    "context": ${buildContext(visitorData)},
                    "continuation": "$safeContinuation"
                }
            """.trimIndent()
            val encodedToken = URLEncoder.encode(continuation, "UTF-8")
            postJson(
                url = "$BROWSE_URL&ctoken=$encodedToken&continuation=$encodedToken&type=next",
                jsonPayload = jsonPayload,
                tag = "NuvoxHome",
                visitorDataHeader = visitorData
            )
        } ?: return null

        val root = JSONObject(jsonResponse)

        val extractedVisitorData = root.optJSONObject("responseContext")
            ?.optString("visitorData")
            ?.takeIf { it.isNotBlank() }
            ?: visitorData

        if (!extractedVisitorData.isNullOrBlank()) {
            currentVisitorData = extractedVisitorData
        }

        val chips = if (continuation == null) parseHomeChips(root) else emptyList()

        val sectionListContainer: JSONObject? = if (continuation == null) {
            root.optJSONObject("contents")
                ?.optJSONObject("singleColumnBrowseResultsRenderer")
                ?.optJSONArray("tabs")
                ?.optJSONObject(0)
                ?.optJSONObject("tabRenderer")
                ?.optJSONObject("content")
                ?.optJSONObject("sectionListRenderer")
        } else {
            root.optJSONObject("continuationContents")
                ?.optJSONObject("sectionListContinuation")
                ?: findFirstObjectByKey(root, "sectionListContinuation")
        }

        if (sectionListContainer == null) return null

        val contents = sectionListContainer.optJSONArray("contents")
            ?: findFirstObjectByKey(root, "appendContinuationItemsAction")?.optJSONArray("continuationItems")
        val token = extractContinuationToken(sectionListContainer)
            ?: extractContinuationToken(root)

        return HomeFeedPage(
            sectionContents = contents,
            continuationToken = token,
            visitorData = extractedVisitorData,
            chips = chips
        )
    }

    private fun parseHomeChips(root: JSONObject): List<HomeFilterChip> {
        val chips = mutableListOf<HomeFilterChip>()
        val chipCloud = findFirstObjectByKey(root, "chipCloudRenderer") ?: return chips
        val chipArray = chipCloud.optJSONArray("chips") ?: return chips
        for (i in 0 until chipArray.length()) {
            val chipRenderer = chipArray.optJSONObject(i)
                ?.optJSONObject("chipCloudChipRenderer") ?: continue
            val text = chipRenderer.optJSONObject("text")
                ?.optJSONArray("runs")?.optJSONObject(0)?.optString("text")
                ?.takeIf { it.isNotBlank() } ?: continue
            val browseEndpoint = chipRenderer.optJSONObject("navigationEndpoint")
                ?.optJSONObject("browseEndpoint")
            val params = browseEndpoint?.optString("params")?.takeIf { it.isNotBlank() } ?: continue
            chips.add(HomeFilterChip(title = text, params = params))
        }
        return chips
    }

    private fun extractContinuationToken(container: JSONObject): String? {
        val classic = container.optJSONArray("continuations")
            ?.optJSONObject(0)
            ?.optJSONObject("nextContinuationData")
            ?.optString("continuation")
            ?.takeIf { it.isNotBlank() }
        if (classic != null) return classic

        val commandToken = findFirstObjectByKey(container, "continuationCommand")
            ?.optString("token")
            ?.takeIf { it.isNotBlank() }
        if (commandToken != null) return commandToken

        val flat = container.optString("continuation").takeIf { it.isNotBlank() }
        if (flat != null) return flat

        val genericMatches = mutableListOf<String>()
        findAllExactStringKeys(container, "continuation", genericMatches)
        return genericMatches.firstOrNull()
    }

    private fun findAllExactStringKeys(node: Any?, exactKey: String, out: MutableList<String>) {
        when (node) {
            is JSONObject -> {
                for (k in node.keys()) {
                    val value = node.opt(k)
                    if (k == exactKey && value is String && value.isNotBlank()) out.add(value)
                    findAllExactStringKeys(value, exactKey, out)
                }
            }

            is JSONArray -> {
                for (i in 0 until node.length()) {
                    findAllExactStringKeys(node.opt(i), exactKey, out)
                }
            }
        }
    }

    private fun parseHomeSectionContents(sectionContents: JSONArray?): List<HomeSection> {
        val sections = mutableListOf<HomeSection>()
        if (sectionContents == null) return sections

        for (i in 0 until sectionContents.length()) {
            val section = sectionContents.optJSONObject(i) ?: continue

            val carousel = section.optJSONObject("musicCarouselShelfRenderer")
                ?: section.optJSONObject("musicImmersiveCarouselShelfRenderer")
            if (carousel != null) {
                parseHomeCarouselSection(carousel)?.let { sections.add(it) }
                continue
            }

            val shelf = section.optJSONObject("musicShelfRenderer")
                ?: section.optJSONObject("musicPlaylistShelfRenderer")
            if (shelf != null) {
                parseHomeShelfSection(shelf)?.let { sections.add(it) }
                continue
            }

            val cardShelf = section.optJSONObject("musicCardShelfRenderer")
            if (cardShelf != null) {
                parseHomeCardShelfSection(cardShelf)?.let { sections.add(it) }
                continue
            }

            val grid = section.optJSONObject("gridRenderer")
            if (grid != null) {
                parseHomeGridSection(grid)?.let { sections.add(it) }
                continue
            }

            val itemSectionContents = section.optJSONObject("itemSectionRenderer")?.optJSONArray("contents")
            if (itemSectionContents != null) {
                for (j in 0 until itemSectionContents.length()) {
                    val inner = itemSectionContents.optJSONObject(j) ?: continue
                    inner.optJSONObject("gridRenderer")?.let {
                        parseHomeGridSection(it)?.let { sec -> sections.add(sec) }
                    }
                    inner.optJSONObject("musicCarouselShelfRenderer")?.let {
                        parseHomeCarouselSection(it)?.let { sec -> sections.add(sec) }
                    }
                    inner.optJSONObject("musicShelfRenderer")?.let {
                        parseHomeShelfSection(it)?.let { sec -> sections.add(sec) }
                    }
                    inner.optJSONObject("musicCardShelfRenderer")?.let {
                        parseHomeCardShelfSection(it)?.let { sec -> sections.add(sec) }
                    }
                }
            }
        }
        return sections
    }

    private fun extractSectionHeaderTitle(headerRenderer: JSONObject?): String? {
        if (headerRenderer == null) return null
        val strapline = headerRenderer.optJSONObject("strapline")
            ?.optJSONArray("runs")
            ?.let { runs ->
                (0 until runs.length()).mapNotNull { runs.optJSONObject(it)?.optString("text") }
                    .joinToString("")
                    .trim()
            }
            ?.takeIf { it.isNotBlank() }

        val mainTitle = headerRenderer.optJSONObject("title")
            ?.optJSONArray("runs")
            ?.let { runs ->
                (0 until runs.length()).mapNotNull { runs.optJSONObject(it)?.optString("text") }
                    .joinToString("")
                    .trim()
            }
            ?.takeIf { it.isNotBlank() }
            ?: headerRenderer.optJSONObject("title")?.optString("text")?.takeIf { it.isNotBlank() }

        return when {
            !strapline.isNullOrBlank() && !mainTitle.isNullOrBlank() &&
                    !strapline.equals(mainTitle, ignoreCase = true) -> {
                val cleanStrap = strapline.lowercase().replaceFirstChar { it.uppercase() }
                "$cleanStrap: $mainTitle"
            }
            !mainTitle.isNullOrBlank() -> mainTitle
            !strapline.isNullOrBlank() -> strapline
            else -> null
        }
    }

    private fun parseHomeCarouselSection(carousel: JSONObject): HomeSection? {
        val header = carousel.optJSONObject("header")
        val basicHeader = header?.optJSONObject("musicCarouselShelfBasicHeaderRenderer")
            ?: header?.optJSONObject("musicImmersiveCarouselShelfBasicHeaderRenderer")
            ?: header?.optJSONObject("musicHeaderRenderer")

        val title = extractSectionHeaderTitle(basicHeader)
            ?: carousel.optJSONObject("title")?.optJSONArray("runs")?.optJSONObject(0)?.optString("text")
            ?: "Para vos"

        val contents = carousel.optJSONArray("contents") ?: return null
        if (contents.length() == 0) return null

        val items = mutableListOf<HomeItem>()
        for (i in 0 until contents.length()) {
            val entry = contents.optJSONObject(i) ?: continue
            parseHomeItem(entry)?.let { items.add(it) }
        }

        if (items.isEmpty()) return null

        val moreBrowseId = basicHeader
            ?.optJSONObject("moreContentButton")
            ?.optJSONObject("buttonRenderer")
            ?.optJSONObject("navigationEndpoint")
            ?.optJSONObject("browseEndpoint")
            ?.optString("browseId")
            ?.takeIf { it.isNotBlank() }

        return HomeSection(title, HomeSectionLayout.CAROUSEL, items, moreBrowseId)
    }

    private fun parseHomeShelfSection(shelf: JSONObject): HomeSection? {
        val basicHeader = shelf.optJSONObject("header")
            ?.optJSONObject("musicCarouselShelfBasicHeaderRenderer")
            ?: shelf.optJSONObject("header")?.optJSONObject("musicHeaderRenderer")

        val title = extractSectionHeaderTitle(basicHeader)
            ?: shelf.optJSONObject("title")?.optJSONArray("runs")?.optJSONObject(0)?.optString("text")
            ?: "Selección rápida"

        val contents = shelf.optJSONArray("contents") ?: return null
        if (contents.length() == 0) return null

        val items = mutableListOf<HomeItem>()
        for (i in 0 until contents.length()) {
            val entry = contents.optJSONObject(i) ?: continue
            parseHomeItem(entry)?.let { items.add(it) }
        }

        if (items.isEmpty()) return null

        val bottomBrowseId = shelf.optJSONObject("bottomEndpoint")
            ?.optJSONObject("browseEndpoint")
            ?.optString("browseId")
            ?.takeIf { it.isNotBlank() }

        return HomeSection(title, HomeSectionLayout.LIST, items, bottomBrowseId)
    }

    /**
     * Parsea `musicCardShelfRenderer` (tarjeta destacada personalizada en cuentas logueadas).
     */
    private fun parseHomeCardShelfSection(cardShelf: JSONObject): HomeSection? {
        val headerTitle = cardShelf.optJSONObject("header")
            ?.optJSONObject("musicCardShelfHeaderBasicRenderer")
            ?.optJSONObject("title")
            ?.optJSONArray("runs")?.optJSONObject(0)?.optString("text")
            ?: "Destacado para vos"

        val items = mutableListOf<HomeItem>()

        val mainTitle = cardShelf.optJSONObject("title")
            ?.optJSONArray("runs")?.optJSONObject(0)?.optString("text")
        val mainSubtitle = extractMeaningfulSubtitle(cardShelf.optJSONObject("subtitle"))
        val mainThumb = extractThumbnailUrl(cardShelf.optJSONObject("thumbnail"))
        val onTap = cardShelf.optJSONObject("onTap")
            ?: cardShelf.optJSONObject("title")?.optJSONArray("runs")?.optJSONObject(0)?.optJSONObject("navigationEndpoint")

        if (!mainTitle.isNullOrBlank() && onTap != null) {
            val watchVideoId = onTap.optJSONObject("watchEndpoint")?.optString("videoId")
                ?.takeIf { it.isNotBlank() }
            val browseEndpoint = onTap.optJSONObject("browseEndpoint")
            val browseId = browseEndpoint?.optString("browseId")?.takeIf { it.isNotBlank() }

            when {
                watchVideoId != null -> items.add(
                    HomeItem(
                        type = HomeItemType.SONG,
                        id = watchVideoId,
                        title = mainTitle,
                        subtitle = mainSubtitle,
                        thumbnail = mainThumb
                    )
                )
                browseId != null -> {
                    val pageType = pageTypeOf(browseEndpoint)
                    val itemType = when (pageType) {
                        "MUSIC_PAGE_TYPE_ALBUM" -> HomeItemType.ALBUM
                        "MUSIC_PAGE_TYPE_ARTIST", "MUSIC_PAGE_TYPE_USER_CHANNEL" -> HomeItemType.ARTIST
                        else -> HomeItemType.PLAYLIST
                    }
                    items.add(
                        HomeItem(
                            type = itemType,
                            id = browseId,
                            title = mainTitle,
                            subtitle = mainSubtitle,
                            thumbnail = mainThumb
                        )
                    )
                }
            }
        }

        val contents = cardShelf.optJSONArray("contents")
        if (contents != null) {
            for (i in 0 until contents.length()) {
                val entry = contents.optJSONObject(i) ?: continue
                parseHomeItem(entry)?.let { items.add(it) }
            }
        }

        if (items.isEmpty()) return null
        return HomeSection(headerTitle, HomeSectionLayout.LIST, items)
    }

    private fun parseHomeGridSection(grid: JSONObject): HomeSection? {
        val title = grid.optJSONObject("header")
            ?.optJSONObject("gridHeaderRenderer")
            ?.optJSONObject("title")
            ?.optJSONArray("runs")?.optJSONObject(0)?.optString("text")
            ?: "Accesos directos"

        val items = grid.optJSONArray("items") ?: return null
        if (items.length() == 0) return null

        val parsedItems = mutableListOf<HomeItem>()
        for (i in 0 until items.length()) {
            val entry = items.optJSONObject(i) ?: continue
            parseHomeItem(entry)?.let { parsedItems.add(it) }
        }

        if (parsedItems.isEmpty()) return null
        return HomeSection(title, HomeSectionLayout.GRID, parsedItems)
    }

    private val HOME_ITEM_TYPE_LABELS = setOf(
        "cancion", "canción", "song", "album", "álbum", "single", "ep",
        "video musical", "video", "podcast", "pódcast"
    )

    private val SUBTITLE_CONNECTORS = setOf("y", "&", "e", "and", ",")

    private fun isSubtitleConnector(text: String): Boolean =
        text != text.trim() && text.trim() in SUBTITLE_CONNECTORS

    private fun joinSubtitleTexts(texts: List<String>): String {
        val sb = StringBuilder()
        texts.forEachIndexed { index, text ->
            val connector = isSubtitleConnector(text)
            val previousWasConnector = index > 0 && isSubtitleConnector(texts[index - 1])
            if (index > 0 && !connector && !previousWasConnector) sb.append(" • ")
            sb.append(text)
        }
        return sb.toString().replace(Regex("\\s+"), " ").trim()
    }

    private fun extractMeaningfulSubtitle(textContainer: JSONObject?): String {
        val runs = textContainer?.optJSONArray("runs") ?: return ""

        for (i in 0 until runs.length()) {
            val run = runs.optJSONObject(i) ?: continue
            val pageType = run.optJSONObject("navigationEndpoint")
                ?.optJSONObject("browseEndpoint")
                ?.optJSONObject("browseEndpointContextSupportedConfigs")
                ?.optJSONObject("browseEndpointContextMusicConfig")
                ?.optString("pageType")
            if (isArtistPageType(pageType)) {
                val text = run.optString("text")
                if (text.isNotBlank()) return text
            }
        }

        val texts = mutableListOf<String>()
        for (i in 0 until runs.length()) {
            val text = runs.optJSONObject(i)?.optString("text") ?: continue
            if (text.isBlank() || text.trim() == "•") continue
            texts.add(text)
        }

        val firstLooksLikeTypeLabel = texts.size > 1 &&
                HOME_ITEM_TYPE_LABELS.contains(texts.first().trim().lowercase())
        val withoutTypeLabel = if (firstLooksLikeTypeLabel) texts.drop(1) else texts

        val filtered = withoutTypeLabel.filterNot { looksLikePlayCountOrViews(it) }
        val finalTexts = filtered.ifEmpty { withoutTypeLabel }

        return joinSubtitleTexts(finalTexts)
    }

    private fun parseHomeItem(entry: JSONObject): HomeItem? {
        // 1. Filas tipo lista (Canciones, pero también Álbumes/Playlists/Artistas en Selecciones rápidas)
        val listItem = entry.optJSONObject("musicResponsiveListItemRenderer")
        if (listItem != null) {
            val flexColumns = listItem.optJSONArray("flexColumns")
            val title = flexColumns?.optJSONObject(0)
                ?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")
                ?.optJSONObject("text")
                ?.optJSONArray("runs")?.optJSONObject(0)?.optString("text") ?: "Desconocido"
            val subtitle = extractMeaningfulSubtitle(
                flexColumns?.optJSONObject(1)
                    ?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")
                    ?.optJSONObject("text")
            )
            val thumbnail = extractThumbnailUrl(listItem.optJSONObject("thumbnail"))
            val wide = isWideThumbnail(listItem.optJSONObject("thumbnail"))

            val rank = listItem.optJSONObject("customIndexColumn")
                ?.optJSONObject("musicCustomIndexColumnRenderer")
                ?.optJSONObject("text")
                ?.optJSONArray("runs")?.optJSONObject(0)?.optString("text")
                ?.trim()?.toIntOrNull()

            val videoId = listItem.optJSONObject("playlistItemData")?.optString("videoId")
                ?.takeIf { it.isNotBlank() }
                ?: listItem.optJSONObject("navigationEndpoint")
                    ?.optJSONObject("watchEndpoint")
                    ?.optString("videoId")
                    ?.takeIf { it.isNotBlank() }
                ?: findFirstObjectByKey(listItem.optJSONObject("overlay"), "watchEndpoint")
                    ?.optString("videoId")
                    ?.takeIf { it.isNotBlank() }

            if (!videoId.isNullOrBlank()) {
                return HomeItem(
                    type = HomeItemType.SONG,
                    id = videoId,
                    title = title,
                    subtitle = subtitle,
                    thumbnail = thumbnail,
                    rank = rank,
                    isWideThumbnail = wide
                )
            }

            // Si no es canción, puede ser Playlist, Álbum o Artista dentro de una lista
            val browseEndpoint = listItem.optJSONObject("navigationEndpoint")
                ?.optJSONObject("browseEndpoint")
            val browseId = browseEndpoint?.optString("browseId")?.takeIf { it.isNotBlank() }
                ?: findFirstObjectByKey(listItem, "watchPlaylistEndpoint")
                    ?.optString("playlistId")?.takeIf { it.isNotBlank() }

            if (!browseId.isNullOrBlank()) {
                val pageType = pageTypeOf(browseEndpoint)
                val itemType = when (pageType) {
                    "MUSIC_PAGE_TYPE_ALBUM" -> HomeItemType.ALBUM
                    "MUSIC_PAGE_TYPE_ARTIST", "MUSIC_PAGE_TYPE_USER_CHANNEL" -> HomeItemType.ARTIST
                    else -> HomeItemType.PLAYLIST
                }
                return HomeItem(
                    type = itemType,
                    id = browseId,
                    title = title,
                    subtitle = subtitle,
                    thumbnail = thumbnail,
                    rank = rank,
                    isWideThumbnail = wide
                )
            }
            return null
        }

        // 2. Tarjetas de dos líneas (Carruseles de Álbumes, Playlists, Mixes personalizados, Radios y Videos)
        val twoRowItem = entry.optJSONObject("musicTwoRowItemRenderer")
        if (twoRowItem != null) {
            val navEndpoint = twoRowItem.optJSONObject("navigationEndpoint")
            val browseEndpoint = navEndpoint?.optJSONObject("browseEndpoint")
            val watchEndpoint = navEndpoint?.optJSONObject("watchEndpoint")
            val watchPlaylistEndpoint = navEndpoint?.optJSONObject("watchPlaylistEndpoint")
                ?: findFirstObjectByKey(twoRowItem.optJSONObject("thumbnailOverlay"), "watchPlaylistEndpoint")

            val title = twoRowItem.optJSONObject("title")
                ?.optJSONArray("runs")?.optJSONObject(0)?.optString("text") ?: "Desconocido"
            val subtitle = extractMeaningfulSubtitle(twoRowItem.optJSONObject("subtitle"))

            var thumbnail = extractThumbnailUrl(twoRowItem.optJSONObject("thumbnailRenderer"))
            if (thumbnail.isBlank()) {
                thumbnail = extractThumbnailUrl(twoRowItem.optJSONObject("thumbnail"))
            }
            val wide = isWideThumbnail(
                twoRowItem.optJSONObject("thumbnailRenderer")
                    ?: twoRowItem.optJSONObject("thumbnail")
            )

            // Caso A: Canción o Video directo (watchEndpoint con videoId)
            if (browseEndpoint == null && watchEndpoint != null) {
                val videoId = watchEndpoint.optString("videoId")
                if (videoId.isNotBlank()) {
                    return HomeItem(
                        type = HomeItemType.SONG,
                        id = videoId,
                        title = title,
                        subtitle = subtitle,
                        thumbnail = thumbnail,
                        isWideThumbnail = wide
                    )
                }
                // Si el watchEndpoint no trae videoId pero sí playlistId (Mixes personalizados)
                val mixPlaylistId = watchEndpoint.optString("playlistId")
                if (mixPlaylistId.isNotBlank()) {
                    return HomeItem(
                        type = HomeItemType.PLAYLIST,
                        id = mixPlaylistId,
                        title = title,
                        subtitle = subtitle.ifBlank { "Mix personalizado" },
                        thumbnail = thumbnail,
                        isWideThumbnail = wide
                    )
                }
            }

            // Caso B: Mixes personalizados de cuentas logueadas (Supermix, My Mix 1-7, Discover Mix)
            if (browseEndpoint == null && watchPlaylistEndpoint != null) {
                val mixPlaylistId = watchPlaylistEndpoint.optString("playlistId")
                if (mixPlaylistId.isNotBlank()) {
                    return HomeItem(
                        type = HomeItemType.PLAYLIST,
                        id = mixPlaylistId,
                        title = title,
                        subtitle = subtitle.ifBlank { "Mix para vos" },
                        thumbnail = thumbnail,
                        isWideThumbnail = wide
                    )
                }
            }

            // Caso C: Episodios de podcast MPED
            val rawBrowseId = browseEndpoint?.optString("browseId")
            if (!rawBrowseId.isNullOrBlank() && rawBrowseId.startsWith("MPED")) {
                val videoIdFromBrowseId =
                    rawBrowseId.removePrefix("MPED").takeIf { it.length == 11 }
                val videoIdFromOverlay = if (videoIdFromBrowseId == null) {
                    findFirstObjectByKey(twoRowItem, "watchEndpoint")
                        ?.optString("videoId")?.takeIf { it.isNotBlank() }
                } else null
                val resolvedVideoId = videoIdFromBrowseId ?: videoIdFromOverlay
                if (resolvedVideoId != null) {
                    return HomeItem(
                        type = HomeItemType.SONG,
                        id = resolvedVideoId,
                        title = title,
                        subtitle = subtitle,
                        thumbnail = thumbnail,
                        isWideThumbnail = wide
                    )
                }
            }

            // Caso D: Álbum, Playlist o Artista con browseId
            val browseId = rawBrowseId?.takeIf { it.isNotBlank() }
                ?: watchPlaylistEndpoint?.optString("playlistId")?.takeIf { it.isNotBlank() }
            if (browseId.isNullOrBlank()) return null

            val pageType = browseEndpoint?.optJSONObject("browseEndpointContextSupportedConfigs")
                ?.optJSONObject("browseEndpointContextMusicConfig")
                ?.optString("pageType")

            val itemType = when (pageType) {
                "MUSIC_PAGE_TYPE_ALBUM" -> HomeItemType.ALBUM
                "MUSIC_PAGE_TYPE_ARTIST" -> HomeItemType.ARTIST
                "MUSIC_PAGE_TYPE_USER_CHANNEL" -> HomeItemType.ARTIST
                else -> HomeItemType.PLAYLIST
            }

            return HomeItem(
                type = itemType,
                id = browseId,
                title = title,
                subtitle = subtitle,
                thumbnail = thumbnail,
                isWideThumbnail = wide
            )
        }

        // 3. Filas multi-línea de episodios/recomendaciones en la portada
        val multiRow = entry.optJSONObject("musicMultiRowListItemRenderer")
        if (multiRow != null) {
            val episode = parsePodcastEpisodeMultiRow(multiRow)
            if (episode != null) {
                return HomeItem(
                    type = HomeItemType.SONG,
                    id = episode.videoId,
                    title = episode.title,
                    subtitle = listOfNotNull(episode.publishedText, episode.durationText)
                        .joinToString(" • ")
                        .ifBlank { "Episodio recomendado" },
                    thumbnail = episode.thumbnail
                )
            }
        }

        // 4. Botones de navegación / Categorías de estado de ánimo
        val navButton = entry.optJSONObject("musicNavigationButtonRenderer")
            ?: entry.optJSONObject("buttonRenderer")
        if (navButton != null) {
            val title = navButton.optJSONObject("buttonText")
                ?.optJSONArray("runs")?.optJSONObject(0)?.optString("text")
                ?: navButton.optJSONObject("title")?.optJSONArray("runs")?.optJSONObject(0)?.optString("text")
                ?: navButton.optJSONObject("buttonText")?.optString("text")
                ?: "Desconocido"

            val clickCommand = navButton.optJSONObject("clickCommand")
                ?: navButton.optJSONObject("navigationEndpoint")
            val browseEndpoint = clickCommand?.optJSONObject("browseEndpoint")
            val browseId = browseEndpoint?.optString("browseId") ?: ""
            val params = browseEndpoint?.optString("params") ?: ""

            val thumbnail = extractThumbnailUrl(navButton.optJSONObject("thumbnailRenderer"))
                .ifBlank { extractThumbnailUrl(navButton.optJSONObject("thumbnail")) }

            val rawColors = mutableListOf<Long>()
            findAllLongColorValues(navButton, rawColors)
            val colorArgb = colorForCategory(title, rawColors.firstOrNull())

            val id = when {
                params.isNotBlank() -> "mood:$params"
                browseId.isNotBlank() -> browseId
                else -> ""
            }

            if (id.isNotBlank()) {
                return HomeItem(
                    type = HomeItemType.PLAYLIST,
                    id = id,
                    title = title,
                    subtitle = "Ánimo y géneros",
                    thumbnail = thumbnail,
                    colorArgb = colorArgb
                )
            }
        }

        return null
    }

    private const val EXPLORE_BROWSE_ID = "FEmusic_explore"

    suspend fun getExploreFeed(): ExploreFeed = withContext(Dispatchers.IO) {
        val empty = ExploreFeed(shortcuts = emptyList(), sections = emptyList())
        try {
            val jsonPayload = """
                {
                    "context": ${buildContext()},
                    "browseId": "$EXPLORE_BROWSE_ID"
                }
            """.trimIndent()

            val jsonResponse = postJson(BROWSE_URL, jsonPayload, tag = "NuvoxExplore")
                ?: return@withContext empty
            val root = JSONObject(jsonResponse)

            val sectionContents = root.optJSONObject("contents")
                ?.optJSONObject("singleColumnBrowseResultsRenderer")
                ?.optJSONArray("tabs")
                ?.optJSONObject(0)
                ?.optJSONObject("tabRenderer")
                ?.optJSONObject("content")
                ?.optJSONObject("sectionListRenderer")
                ?.optJSONArray("contents")
                ?: return@withContext empty

            val shortcuts = mutableListOf<ExploreShortcut>()
            val feedSections = JSONArray()

            for (i in 0 until sectionContents.length()) {
                val section = sectionContents.optJSONObject(i) ?: continue

                val gridItems = section.optJSONObject("gridRenderer")?.optJSONArray("items")
                val firstButton = gridItems?.optJSONObject(0)
                val isNavButtonGrid = firstButton != null && (
                        firstButton.has("musicNavigationButtonRenderer") ||
                                firstButton.has("buttonRenderer")
                        )
                if (gridItems != null && isNavButtonGrid) {
                    for (j in 0 until gridItems.length()) {
                        val itemObj = gridItems.optJSONObject(j) ?: continue
                        val button = itemObj.optJSONObject("musicNavigationButtonRenderer")
                            ?: itemObj.optJSONObject("buttonRenderer")
                            ?: continue

                        val title = button.optJSONObject("buttonText")
                            ?.optJSONArray("runs")?.optJSONObject(0)?.optString("text")
                            ?: button.optJSONObject("title")?.optJSONArray("runs")?.optJSONObject(0)?.optString("text")
                            ?: button.optJSONObject("buttonText")?.optString("text")
                            ?: button.optJSONObject("text")?.optString("text")

                        val clickCommand = button.optJSONObject("clickCommand")
                            ?: button.optJSONObject("navigationEndpoint")
                        val browseEndpoint = clickCommand?.optJSONObject("browseEndpoint")
                        val browseId = browseEndpoint?.optString("browseId")

                        if (title.isNullOrBlank() || browseId.isNullOrBlank()) continue

                        shortcuts.add(
                            ExploreShortcut(
                                title = title,
                                browseId = browseId,
                                params = browseEndpoint.optString("params")
                                    .takeIf { it.isNotBlank() },
                                iconType = button.optJSONObject("iconStyle")
                                    ?.optJSONObject("icon")
                                    ?.optString("iconType")
                                    ?.takeIf { it.isNotBlank() }
                            )
                        )
                    }
                    continue
                }

                feedSections.put(section)
            }

            val sections = parseHomeSectionContents(feedSections)
            ExploreFeed(shortcuts = shortcuts, sections = sections)
        } catch (e: Exception) {
            PlatformLog.e("NuvoxExplore", "Fallo obteniendo Explorar: ${e.message}", e)
            empty
        }
    }

    private data class CachedExploreFeed(val feed: ExploreFeed, val fetchedAtEpochMs: Long)

    @Volatile
    private var cachedExploreFeed: CachedExploreFeed? = null

    suspend fun getExploreFeedCached(forceRefresh: Boolean = false): ExploreFeed {
        val cached = cachedExploreFeed
        val now = System.currentTimeMillis()

        if (!forceRefresh && cached != null && now - cached.fetchedAtEpochMs < HOME_FEED_TTL_MS) {
            return cached.feed
        }

        val fresh = getExploreFeed()
        if (fresh.sections.isNotEmpty() || fresh.shortcuts.isNotEmpty()) {
            cachedExploreFeed = CachedExploreFeed(fresh, now)
        }
        return fresh
    }

    suspend fun getChartsFeed(browseId: String, params: String?): List<HomeSection> =
        withContext(Dispatchers.IO) {
            try {
                val jsonPayload = if (params.isNullOrBlank()) {
                    """
                        {
                            "context": ${buildContext()},
                            "browseId": "$browseId"
                        }
                    """.trimIndent()
                } else {
                    """
                        {
                            "context": ${buildContext()},
                            "browseId": "$browseId",
                            "params": "$params"
                        }
                    """.trimIndent()
                }

                val jsonResponse = postJson(BROWSE_URL, jsonPayload, tag = "NuvoxCharts")
                    ?: return@withContext emptyList()
                val root = JSONObject(jsonResponse)

                val sectionContents = root.optJSONObject("contents")
                    ?.optJSONObject("singleColumnBrowseResultsRenderer")
                    ?.optJSONArray("tabs")
                    ?.optJSONObject(0)
                    ?.optJSONObject("tabRenderer")
                    ?.optJSONObject("content")
                    ?.optJSONObject("sectionListRenderer")
                    ?.optJSONArray("contents")
                    ?: return@withContext emptyList()

                parseHomeSectionContents(sectionContents)
            } catch (e: Exception) {
                PlatformLog.e("NuvoxCharts", "Fallo obteniendo Charts: ${e.message}", e)
                emptyList()
            }
        }

    private val PODCAST_DURATION_REGEX = Regex(
        """^\d+\s*(h|min|s|seg)\b.*|^\d+:\d{2}(:\d{2})?$""",
        RegexOption.IGNORE_CASE
    )

    private fun parsePodcastEpisodeMultiRow(item: JSONObject): PodcastEpisode? {
        val videoId = item.optJSONObject("onTap")
            ?.optJSONObject("watchEndpoint")
            ?.optString("videoId")
            ?.takeIf { it.isNotBlank() }
            ?: findFirstObjectByKey(item, "watchEndpoint")
                ?.optString("videoId")
                ?.takeIf { it.isNotBlank() }
            ?: return null

        val title = item.optJSONObject("title")
            ?.optJSONArray("runs")?.optJSONObject(0)?.optString("text")
            ?.takeIf { it.isNotBlank() }
            ?: "Sin título"

        val descriptionRuns = item.optJSONObject("description")?.optJSONArray("runs")
        val description = if (descriptionRuns != null) {
            val sb = StringBuilder()
            for (i in 0 until descriptionRuns.length()) {
                sb.append(descriptionRuns.optJSONObject(i)?.optString("text").orEmpty())
            }
            sb.toString().trim().takeIf { it.isNotBlank() }
        } else null

        var publishedText: String? = item.optJSONObject("publishedTimeText")
            ?.optJSONArray("runs")?.optJSONObject(0)?.optString("text")
            ?.takeIf { it.isNotBlank() }

        var durationText: String? = null
        val durationRuns = item.optJSONObject("playbackProgress")
            ?.optJSONObject("musicPlaybackProgressRenderer")
            ?.optJSONObject("durationText")
            ?.optJSONArray("runs")
        if (durationRuns != null) {
            for (i in durationRuns.length() - 1 downTo 0) {
                val text = durationRuns.optJSONObject(i)?.optString("text")
                if (!text.isNullOrBlank()) {
                    durationText = text.trim()
                    break
                }
            }
        }

        var viewsText: String? = null
        if (publishedText == null || durationText == null) {
            val subtitleParts = extractRunTexts(item, "subtitle")
            for (part in subtitleParts) {
                val trimmed = part.trim()
                when {
                    PODCAST_DURATION_REGEX.containsMatchIn(trimmed) -> {
                        if (durationText == null) durationText = trimmed
                    }
                    looksLikePlayCountOrViews(trimmed) -> {
                        if (viewsText == null) viewsText = trimmed
                    }
                    publishedText == null -> publishedText = trimmed
                }
            }
        }
        if (publishedText == null) publishedText = viewsText

        return PodcastEpisode(
            videoId = videoId,
            title = title,
            description = description,
            durationText = durationText,
            publishedText = publishedText,
            thumbnail = extractThumbnailUrl(item.optJSONObject("thumbnail"))
        )
    }

    private fun parsePodcastEpisodeResponsive(item: JSONObject): PodcastEpisode? {
        val videoId = item.optJSONObject("playlistItemData")?.optString("videoId")
            ?.takeIf { it.isNotBlank() } ?: return null

        val flexColumns = item.optJSONArray("flexColumns")
        val title = flexColumns?.optJSONObject(0)
            ?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")
            ?.optJSONObject("text")
            ?.optJSONArray("runs")?.optJSONObject(0)?.optString("text") ?: "Desconocido"

        val secondColumnText = flexColumns?.optJSONObject(1)
            ?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")
            ?.optJSONObject("text")
            ?.optJSONArray("runs")?.optJSONObject(0)?.optString("text")

        return PodcastEpisode(
            videoId = videoId,
            title = title,
            description = null,
            durationText = secondColumnText,
            publishedText = null,
            thumbnail = extractThumbnailUrl(item.optJSONObject("thumbnail"))
        )
    }

    private fun extractShelfContinuationToken(node: JSONObject): String? {
        findFirstObjectByKey(node, "nextContinuationData")
            ?.optString("continuation")
            ?.takeIf { it.isNotBlank() }
            ?.let { return it }

        return findFirstObjectByKey(node, "continuationCommand")
            ?.optString("token")
            ?.takeIf { it.isNotBlank() }
    }

    suspend fun getPodcastChannelDetails(channelId: String): PodcastChannelDetails? = withContext(Dispatchers.IO) {
        try {
            val jsonPayload = """
                {
                    "context": ${buildContext()},
                    "browseId": "$channelId"
                }
            """.trimIndent()

            val jsonResponse = postJson(BROWSE_URL, jsonPayload, tag = "NuvoxPodcast") ?: return@withContext null
            val root = JSONObject(jsonResponse)

            val immersiveHeader = root.optJSONObject("header")?.optJSONObject("musicImmersiveHeaderRenderer")
            val responsiveHeader = findFirstObjectByKey(root, "musicResponsiveHeaderRenderer")

            val name = immersiveHeader?.optJSONObject("title")
                ?.optJSONArray("runs")?.optJSONObject(0)?.optString("text")
                ?: responsiveHeader?.optJSONObject("title")
                    ?.optJSONArray("runs")?.optJSONObject(0)?.optString("text")

            val thumbnail = extractThumbnailUrl(
                (immersiveHeader ?: responsiveHeader)?.optJSONObject("thumbnail")
            )

            if (name.isNullOrBlank()) return@withContext null

            val shelves = mutableListOf<JSONObject>()
            findAllObjectsByKey(root, "musicShelfRenderer", shelves)
            findAllObjectsByKey(root, "musicPlaylistShelfRenderer", shelves)

            val parsedEpisodes = mutableListOf<PodcastEpisode>()
            var continuationToken: String? = null
            for (shelf in shelves) {
                val contents = shelf.optJSONArray("contents") ?: continue
                val countBefore = parsedEpisodes.size
                for (i in 0 until contents.length()) {
                    val entry = contents.optJSONObject(i) ?: continue
                    val parsed = entry.optJSONObject("musicMultiRowListItemRenderer")
                        ?.let { parsePodcastEpisodeMultiRow(it) }
                        ?: entry.optJSONObject("musicResponsiveListItemRenderer")
                            ?.let { parsePodcastEpisodeResponsive(it) }
                    if (parsed != null) parsedEpisodes.add(parsed)
                }
                if (parsedEpisodes.size > countBefore && continuationToken == null) {
                    continuationToken = extractShelfContinuationToken(shelf)
                }
            }

            if (parsedEpisodes.isEmpty()) {
                val multiRows = mutableListOf<JSONObject>()
                findAllObjectsByKey(root, "musicMultiRowListItemRenderer", multiRows)
                multiRows.mapNotNullTo(parsedEpisodes) { parsePodcastEpisodeMultiRow(it) }
            }

            val episodes = parsedEpisodes.distinctBy { it.videoId }

            PodcastChannelDetails(
                channelId = channelId,
                name = name,
                thumbnail = thumbnail,
                episodes = episodes,
                continuationToken = continuationToken
            )
        } catch (e: Exception) {
            PlatformLog.e("NuvoxPodcast", "Fallo obteniendo canal de podcast: ${e.message}", e)
            null
        }
    }

    suspend fun getPodcastEpisodesPage(continuationToken: String): PodcastEpisodesPage? =
        withContext(Dispatchers.IO) {
            try {
                val jsonPayload = """
                    {
                        "context": ${buildContext()}
                    }
                """.trimIndent()

                val encodedToken = URLEncoder.encode(continuationToken, "UTF-8")
                val url = "$BROWSE_URL&ctoken=$encodedToken&continuation=$encodedToken&type=next"
                val jsonResponse = postJson(url, jsonPayload, tag = "NuvoxPodcast")
                    ?: return@withContext null
                val root = JSONObject(jsonResponse)

                val multiRows = mutableListOf<JSONObject>()
                findAllObjectsByKey(root, "musicMultiRowListItemRenderer", multiRows)
                val parsed = multiRows.mapNotNull { parsePodcastEpisodeMultiRow(it) }.toMutableList()

                if (parsed.isEmpty()) {
                    val responsiveRows = mutableListOf<JSONObject>()
                    findAllObjectsByKey(root, "musicResponsiveListItemRenderer", responsiveRows)
                    responsiveRows.mapNotNullTo(parsed) { parsePodcastEpisodeResponsive(it) }
                }

                val episodes = parsed.distinctBy { it.videoId }
                val nextToken = if (episodes.isEmpty()) null else extractShelfContinuationToken(root)

                PodcastEpisodesPage(episodes = episodes, continuationToken = nextToken)
            } catch (e: Exception) {
                PlatformLog.e(
                    "NuvoxPodcast",
                    "Fallo obteniendo la página siguiente de episodios: ${e.message}",
                    e
                )
                null
            }
        }
}