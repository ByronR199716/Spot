package com.marco.nuvox.data

import org.jsoup.parser.Parser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

internal suspend fun findSharedSpotifySong(title: String, artist: String): SearchResult? {
    val results = YTMusicApi.searchSongs("$title $artist".trim())
        .filter { it.videoId.isNotBlank() }
    return results.firstOrNull { artist.isNotBlank() && it.artist.contains(artist, ignoreCase = true) }
        ?: results.firstOrNull()
}

/**
 * Convierte un link de canción de Spotify en una canción reproducible de YouTube Music.
 *
 * Acepta: https://open.spotify.com/track/ID?si=..., https://open.spotify.com/intl-es/track/ID,
 * spotify:track:ID, y (best effort) links cortos spotify.link/xxxx.
 * Sin API key: lee título y artista de la página pública y busca con YTMusicApi.searchSongs.
 */
object SpotifyLinkResolver {

    private val TRACK_URL = Regex("""open\.spotify\.com/(?:intl-[A-Za-z-]+/)?track/([A-Za-z0-9]{22})""")
    private val TRACK_URI = Regex("""spotify:track:([A-Za-z0-9]{22})""")
    private val SHORT_LINK = Regex("""https?://(?:spotify\.link|spotify\.app\.link)/[A-Za-z0-9]+""")
    private const val UA = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/124.0 Mobile Safari/537.36"
    private const val MAX_HTML_CHARS = 512 * 1024

    fun extractTrackId(text: String): String? =
        TRACK_URL.find(text)?.groupValues?.get(1) ?: TRACK_URI.find(text)?.groupValues?.get(1)

    /** Barato y sin red: sirve para decidir si vale la pena intentar resolver el texto recibido. */
    fun looksLikeSpotifyTrack(text: String?): Boolean =
        !text.isNullOrBlank() && (extractTrackId(text) != null || SHORT_LINK.containsMatchIn(text))

    suspend fun resolve(text: String): SearchResult? = withContext(Dispatchers.IO) {
        try {
            val trackId = extractTrackId(text)
                ?: SHORT_LINK.find(text)?.value?.let { extractTrackId(followRedirects(it)) }
                ?: return@withContext null

            val html = httpGet("https://open.spotify.com/track/$trackId") ?: return@withContext null
            val title = metaContent(html, "og:title") ?: return@withContext null
            // og:description arranca con el artista: "Artista · Álbum/Canción · 2020"
            val artist = metaContent(html, "og:description")
                ?.split("·", "•")?.firstOrNull()?.trim().orEmpty()

            findSharedSpotifySong(title, artist)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    private fun httpGet(url: String): String? {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 8_000
            readTimeout = 8_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", UA)
            setRequestProperty("Accept-Language", "es,en;q=0.8")
        }
        return try {
            if (conn.responseCode !in 200..299) return null
            // Tope de lectura: una página de Spotify pesa mucho menos que esto.
            // Sin límite, una respuesta enorme puede agotar la memoria (S-10).
            val declared = conn.contentLengthLong
            if (declared > MAX_HTML_CHARS) return null
            conn.inputStream.bufferedReader().use { reader ->
                val out = StringBuilder()
                val buf = CharArray(8192)
                while (true) {
                    val n = reader.read(buf)
                    if (n == -1) break
                    if (out.length + n > MAX_HTML_CHARS) return null
                    out.append(buf, 0, n)
                }
                out.toString()
            }
        } finally {
            conn.disconnect()
        }
    }

    private fun followRedirects(url: String): String {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 8_000
            readTimeout = 8_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", UA)
        }
        return try {
            conn.responseCode
            conn.url.toString()
        } finally {
            conn.disconnect()
        }
    }

    private fun metaContent(html: String, property: String): String? {
        val p = Regex.escape(property)
        val a = Regex("""<meta[^>]+property=["']$p["'][^>]+content=["']([^"']*)["']""", RegexOption.IGNORE_CASE)
        val b = Regex("""<meta[^>]+content=["']([^"']*)["'][^>]+property=["']$p["']""", RegexOption.IGNORE_CASE)
        val raw = a.find(html)?.groupValues?.get(1) ?: b.find(html)?.groupValues?.get(1) ?: return null
        return Parser.unescapeEntities(raw, true).trim().ifBlank { null }
    }
}