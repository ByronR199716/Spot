package com.marco.nuvox.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.URLEncoder

public data class SponsorSegment(
    val startMs: Long,
    val endMs: Long,
    val category: String
) {
    fun contains(positionMs: Long): Boolean = positionMs in startMs..(endMs - 400L)

    fun skipTarget(positionMs: Long, enabled: Boolean, playing: Boolean): Long? =
        endMs.takeIf { enabled && playing && contains(positionMs) }

    fun spanishLabel(): String = when (category) {
        "music_offtopic" -> "Sección sin música omitida"
        "sponsor" -> "Patrocinador omitido"
        "intro" -> "Intro omitida"
        "outro" -> "Créditos finales omitidos"
        "selfpromo" -> "Autopromoción omitida"
        else -> "Segmento omitido"
    }
}

public val sponsorBlockCategoryIds: List<String> = listOf("music_offtopic", "sponsor", "intro", "outro", "selfpromo")

public suspend fun fetchSponsorBlockSegments(videoId: String): List<SponsorSegment> =
    withContext(Dispatchers.IO) {
        val id = URLEncoder.encode(videoId, Charsets.UTF_8.name())
        val categories = URLEncoder.encode(
            JsonArray(sponsorBlockCategoryIds.map(::JsonPrimitive)).toString(), Charsets.UTF_8.name()
        )
        val url = URI.create("https://sponsor.ajay.app/api/skipSegments?videoID=$id&categories=$categories").toURL()
        val conn = (url.openConnection() as HttpURLConnection).apply {
            connectTimeout = 5_000
            readTimeout = 5_000
            setRequestProperty("User-Agent", "SpotMusicAndroid/1.0")
        }
        try {
            if (conn.responseCode != HttpURLConnection.HTTP_OK) return@withContext emptyList()
            val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val entries = Json.parseToJsonElement(body) as? JsonArray ?: return@withContext emptyList()
            entries.mapNotNull { entry ->
                val obj = entry as? JsonObject ?: return@mapNotNull null
                val times = obj["segment"] as? JsonArray ?: return@mapNotNull null
                val start = (times.getOrNull(0) as? JsonPrimitive)?.doubleOrNull ?: return@mapNotNull null
                val end = (times.getOrNull(1) as? JsonPrimitive)?.doubleOrNull ?: return@mapNotNull null
                if (!start.isFinite() || !end.isFinite() || start < 0) return@mapNotNull null
                val startMs = (start * 1_000).toLong()
                val endMs = (end * 1_000).toLong()
                if (endMs <= startMs) return@mapNotNull null
                val category = (obj["category"] as? JsonPrimitive)?.contentOrNull ?: "music_offtopic"
                SponsorSegment(startMs, endMs, category)
            }
        } catch (_: IOException) {
            emptyList()
        } catch (_: IllegalArgumentException) {
            emptyList()
        } finally {
            conn.disconnect()
        }
    }
