package com.marco.nuvox.player

import com.marco.nuvox.data.awaitText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.text.Normalizer
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.abs

data class LyricLine(val timeMs: Long, val text: String)

sealed class LyricsResult {
    data class Synced(val lines: List<LyricLine>) : LyricsResult()
    data class PlainOnly(val text: String) : LyricsResult()
    object NotFound : LyricsResult()
    data class Error(val message: String) : LyricsResult()
}

internal data class LyricsKey(val title: String, val artist: String, val album: String, val duration: Int?)

internal class LyricsCache(
    private val nowMs: () -> Long = { System.nanoTime() / 1_000_000 },
    private val maxEntries: Int = 128,
) {
    private data class Entry(val result: LyricsResult, val expiresAt: Long)

    private val entries = object : LinkedHashMap<LyricsKey, Entry>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<LyricsKey, Entry>?): Boolean = size > maxEntries
    }

    @Synchronized fun get(key: LyricsKey): LyricsResult? {
        val entry = entries[key] ?: return null
        if (entry.expiresAt > nowMs()) return entry.result
        entries.remove(key)
        return null
    }

    @Synchronized fun put(key: LyricsKey, result: LyricsResult) {
        if (result is LyricsResult.Error) return
        val ttl = if (result == LyricsResult.NotFound) 10 * 60_000L else 6 * 60 * 60_000L
        entries[key] = Entry(result, nowMs() + ttl)
    }
}

/** Letras de LRCLIB, con caché por edición y validación de las coincidencias. */
object LyricsRepository {
    private val base = "https://lrclib.net/api/".toHttpUrl()
    private val http = OkHttpClient.Builder().connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS).callTimeout(12, TimeUnit.SECONDS).build()
    private val cache = LyricsCache()
    private val requests = Array(16) { Mutex() }

    fun cached(title: String, artist: String, album: String? = null, durationSeconds: Int? = null): LyricsResult? =
        cache.get(key(title, artist, album, durationSeconds))

    suspend fun fetchLyrics(
        title: String,
        artist: String,
        album: String? = null,
        durationSeconds: Int? = null,
    ): LyricsResult = withContext(Dispatchers.IO) {
        if (title.isBlank()) return@withContext LyricsResult.NotFound
        val key = key(title, artist, album, durationSeconds)
        cache.get(key)?.let { return@withContext it }
        requests[(key.hashCode() and Int.MAX_VALUE) % requests.size].withLock {
            cache.get(key)?.let { return@withLock it }
            val result = try {
                fetch(title.cleanTitle(), artist.cleanArtist(), album, key.duration)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                LyricsResult.Error("No se pudo consultar LRCLIB. Probá de nuevo.")
            }
            cache.put(key, result)
            result
        }
    }

    private suspend fun fetch(title: String, artist: String, album: String?, duration: Int?): LyricsResult {
        if (duration != null && artist.isNotBlank() && !album.isNullOrBlank()) {
            val exact = mapOf("track_name" to title, "artist_name" to artist,
                "album_name" to album, "duration" to duration.toString())
            val (code, body) = request("get", exact)
            if (code == 200) {
                val entry = JSONObject(body)
                if (candidateScore(entry, title, artist, album, duration) != null) {
                    parseTrack(entry)?.let { return it }
                }
            } else if (code != 404 && code != 400) {
                return serviceError(code)
            }
        }
        val (code, body) = request("search", mapOf("q" to "$artist $title".trim()))
        if (code == 404) return LyricsResult.NotFound
        if (code != 200) return serviceError(code)
        return chooseCandidate(JSONArray(body), title, artist, album, duration)
    }

    internal fun chooseCandidate(
        candidates: JSONArray,
        title: String,
        artist: String,
        album: String? = null,
        duration: Int? = null,
    ): LyricsResult =
        (0 until candidates.length()).asSequence()
            .mapNotNull { candidates.optJSONObject(it) }
            .mapNotNull { entry ->
                candidateScore(entry, title, artist, album, duration)?.let { it to entry }
            }.sortedByDescending { it.first }
            .firstNotNullOfOrNull { (_, entry) -> parseTrack(entry) }
            ?: LyricsResult.NotFound

    private fun candidateScore(
        entry: JSONObject, title: String, artist: String, album: String?, duration: Int?,
    ): Int? {
        val candidateTitle = entry.optString("trackName").cleanTitle()
        if (normalize(candidateTitle) != normalize(title.cleanTitle())) return null
        val candidateArtist = normalize(entry.optString("artistName").cleanArtist())
        val expectedArtist = normalize(artist.cleanArtist())
        if (expectedArtist.isNotEmpty() && candidateArtist != expectedArtist) return null
        val candidateDuration = entry.optDouble("duration").takeIf { it.isFinite() && it > 0 }
        val difference = duration?.let { expected -> candidateDuration?.let { abs(it - expected) } }
        if (difference != null && difference > 5.0) return null
        if (expectedArtist.isEmpty() && difference == null) return null

        val durationScore = difference?.let { (15 - it * 2).toInt() } ?: 0
        val albumScore = if (!album.isNullOrBlank() && normalize(album) == normalize(entry.optString("albumName"))) 6 else 0
        val syncScore = if (entry.nonBlankText("syncedLyrics") != null) 1 else 0
        return durationScore + albumScore + syncScore
    }

    private fun parseTrack(entry: JSONObject): LyricsResult? {
        if (entry.optBoolean("instrumental")) return LyricsResult.NotFound
        entry.nonBlankText("syncedLyrics")?.let { lrc ->
            parseLrc(lrc).takeIf { it.isNotEmpty() }?.let { return LyricsResult.Synced(it) }
        }
        return entry.nonBlankText("plainLyrics")?.let { LyricsResult.PlainOnly(it) }
    }

    private fun JSONObject.nonBlankText(name: String): String? =
        if (isNull(name)) null else optString(name).takeIf { it.isNotBlank() }

    private val timestamp = Regex("""\[(\d{1,3}):([0-5]\d)(?:[.:](\d{1,3}))?]""")
    private val offsetTag = Regex("""(?im)^\s*\[offset:\s*([+-]?\d+)\s*]""")

    fun parseLrc(lrc: String): List<LyricLine> {
        val offset = offsetTag.find(lrc)?.groupValues?.get(1)?.toLongOrNull()
            ?.coerceIn(-86_400_000, 86_400_000) ?: 0
        val result = mutableListOf<LyricLine>()
        for (line in lrc.lineSequence()) {
            val times = mutableListOf<Long>()
            var textStart = 0
            while (true) {
                while (textStart < line.length && line[textStart].isWhitespace()) textStart++
                val match = timestamp.matchAt(line, textStart) ?: break
                val minutes = match.groupValues[1].toLong()
                val seconds = match.groupValues[2].toLong()
                val fraction = match.groupValues[3].padEnd(3, '0').toLong()
                times += (minutes * 60_000 + seconds * 1_000 + fraction - offset).coerceAtLeast(0)
                textStart = match.range.last + 1
            }
            if (times.isNotEmpty()) {
                val text = line.substring(textStart).trim()
                times.forEach { result += LyricLine(it, text) }
            }
        }
        return result.sortedBy { it.timeMs }
    }

    fun currentLineIndex(lines: List<LyricLine>, positionMs: Long): Int {
        var low = 0
        var high = lines.size
        while (low < high) {
            val mid = (low + high) ushr 1
            if (lines[mid].timeMs <= positionMs) low = mid + 1 else high = mid
        }
        return low - 1
    }

    private val releaseNoise = Regex(
        """(?i)\b(?:official\s+(?:music\s+)?(?:video|audio|lyrics? video|visualizer)|(?:video|audio)\s+oficial|lyrics? video|videoclip)\b"""
    )
    private val guest = Regex("""(?i)(?:\s*[\[(]\s*|\s+)(?:feat|ft|featuring)\.?\s+.*$""")
    private val channelSuffix = Regex("""(?i)\s+-\s+topic$|(?<=[a-z0-9])vevo$""")
    private val accents = Regex("\\p{M}+")
    private val separators = Regex("[^\\p{L}\\p{N}]+")

    private fun String.cleanTitle(): String =
        replace(guest, "").replace(releaseNoise, " ").trim(' ', '-', '|', '(', ')', '[', ']')
            .ifBlank { trim() }

    private fun String.cleanArtist(): String = replace(channelSuffix, "").replace(guest, "").trim()

    private fun normalize(value: String): String =
        Normalizer.normalize(value.lowercase(Locale.ROOT), Normalizer.Form.NFD)
            .replace(accents, "").replace(separators, " ").trim()

    private fun key(title: String, artist: String, album: String?, duration: Int?) =
        LyricsKey(title.trim().lowercase(Locale.ROOT), artist.trim().lowercase(Locale.ROOT),
            album.orEmpty().trim().lowercase(Locale.ROOT), duration?.takeIf { it > 0 })

    private suspend fun request(endpoint: String, parameters: Map<String, String>): Pair<Int, String> {
        val url = base.newBuilder().addPathSegment(endpoint)
        parameters.forEach { (key, value) -> url.addQueryParameter(key, value) }
        return http.newCall(Request.Builder().url(url.build())
            .header("User-Agent", "Nuvox/3.0.1 (https://github.com/musicnuvox-bot/nuvoxmusic)")
            .build()).awaitText()
    }

    private fun serviceError(code: Int): LyricsResult.Error =
        LyricsResult.Error(if (code == 429) "LRCLIB está recibiendo demasiadas consultas. Reintentá más tarde."
            else "No se pudo consultar LRCLIB (HTTP $code).")
}
