package com.marco.nuvox.player

import com.marco.nuvox.util.PlatformLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap

/**
 * Una línea de letra sincronizada: el texto y el instante (en ms, relativo
 * al arranque de la canción) en que debe mostrarse.
 */
data class LyricLine(val timeMs: Long, val text: String)

/** Resultado de buscar letra para una canción. */
sealed class LyricsResult {
    data class Synced(val lines: List<LyricLine>) : LyricsResult()
    data class PlainOnly(val text: String) : LyricsResult()
    object NotFound : LyricsResult()
    data class Error(val message: String) : LyricsResult()
}

/**
 * Trae letras sincronizadas desde LRCLIB (https://lrclib.net) en vez de
 * generarlas con un LLM.
 *
 * No se usa IA para obtener letras: el output sería la letra completa
 * palabra por palabra — un LLM la reconstruye de memoria y con textos largos
 * alucina versos, corta estrofas o inventa líneas que no están en el original,
 * sin ninguna garantía de exactitud. Además la letra es contenido con copyright
 * de terceros. LRCLIB es una base pensada específicamente para reproductores
 * FOSS: es gratis, sin API key, con casi 3 millones de letras (con y sin
 * sincronización) aportadas por la comunidad.
 *
 * Cachea en memoria por "clave de canción" (título+artista normalizados):
 * cada canción se busca una sola vez por sesión.
 */
object LyricsRepository {

    private const val BASE_URL = "https://lrclib.net/api"
    private const val CONNECT_TIMEOUT_MS = 8_000
    private const val READ_TIMEOUT_MS = 10_000

    // LRCLIB es gratuito y público — no requiere key ni Authorization header.
    private val cache = ConcurrentHashMap<String, LyricsResult>()

    fun cached(title: String, artist: String): LyricsResult? = cache[cacheKey(title, artist)]

    /**
     * Busca la letra de una canción.
     *
     * @param durationSeconds duración exacta del tema, si la tenés. LRCLIB
     *   la usa para el endpoint /get (match exacto por título+artista+álbum
     *   +duración, con tolerancia de ±2s). Si no la tenés (tu SearchResult
     *   actual deja durationText vacío, según el comentario en
     *   la tenés, pasá null: se usa /search en su lugar, que no
     *   necesita duración pero devuelve una lista de candidatos en vez de
     *   un match único — acá se toma el primero con letra sincronizada.
     * @param album opcional; mejora la precisión del match en /get pero no
     *   es obligatorio.
     */
    suspend fun fetchLyrics(
        title: String,
        artist: String,
        album: String? = null,
        durationSeconds: Int? = null
    ): LyricsResult = withContext(Dispatchers.IO) {
        // La clave de cache usa el título/artista ORIGINALES, así cached() sigue funcionando
        // igual que antes con lo que muestra la UI.
        val key = cacheKey(title, artist)
        cache[key]?.let { return@withContext it }

        // Solo para la búsqueda: las APIs de letras fallan con títulos "sucios" de YouTube
        // (ej. "Canción (Remix) [Official Video]"). El título que se ve en el reproductor no cambia.
        val queryTitle = title.cleanForLyrics()
        val queryArtist = artist.cleanArtistForLyrics()
        if (queryTitle != title.trim() || queryArtist != artist.trim()) {
            PlatformLog.d(
                "NuvoxLyrics",
                "Query de letras limpia: \"$title\" — $artist  ->  \"$queryTitle\" — $queryArtist"
            )
        }

        val result = try {
            if (durationSeconds != null) {
                fetchExact(queryTitle, queryArtist, album, durationSeconds)
                    ?: fetchBySearch(queryTitle, queryArtist) // fallback si /get no tiene match exacto
            } else {
                fetchBySearch(queryTitle, queryArtist)
            }
        } catch (e: Exception) {
            PlatformLog.e("NuvoxLyrics", "Fallo buscando letra para \"$title\" — $artist: ${e.message}", e)
            LyricsResult.Error(e.message ?: "error desconocido")
        }

        // Solo cachear resultados "definitivos" — un Error de red puntual
        // no debería quedar pegado para toda la sesión: si la primera búsqueda
        // falla por un timeout de red, vale la pena reintentar la próxima vez
        // que suene el tema.
        if (result !is LyricsResult.Error) {
            cache[key] = result
        }
        result
    }

    private fun fetchExact(
        title: String,
        artist: String,
        album: String?,
        durationSeconds: Int
    ): LyricsResult? {
        val params = buildString {
            append("track_name=").append(encode(title))
            append("&artist_name=").append(encode(artist))
            if (!album.isNullOrBlank()) append("&album_name=").append(encode(album))
            append("&duration=").append(durationSeconds)
        }
        val (code, body) = request("$BASE_URL/get?$params")

        return when (code) {
            200 -> body?.let { parseSingleTrack(JSONObject(it)) }
            404 -> null // sin match exacto — se prueba con /search
            else -> {
                PlatformLog.e("NuvoxLyrics", "LRCLIB /get respondió $code para \"$title\" — $artist")
                null
            }
        }
    }

    private fun fetchBySearch(title: String, artist: String): LyricsResult {
        val params = "q=" + encode("$artist $title")
        val (code, body) = request("$BASE_URL/search?$params")

        if (code != 200 || body.isNullOrBlank()) {
            return LyricsResult.Error("HTTP $code en /search")
        }

        val candidates = JSONArray(body)
        if (candidates.length() == 0) return LyricsResult.NotFound

        // Preferí el primer candidato que tenga letra sincronizada; si
        // ninguno la tiene, quedate con el primero que tenga al menos letra
        // plana; si no hay nada usable, NotFound.
        var fallbackPlain: LyricsResult.PlainOnly? = null
        for (i in 0 until candidates.length()) {
            val entry = candidates.optJSONObject(i) ?: continue
            when (val parsed = parseSingleTrack(entry)) {
                is LyricsResult.Synced -> return parsed
                is LyricsResult.PlainOnly -> if (fallbackPlain == null) fallbackPlain = parsed
                else -> Unit
            }
        }
        return fallbackPlain ?: LyricsResult.NotFound
    }

    private fun parseSingleTrack(entry: JSONObject): LyricsResult {
        val synced = entry.optString("syncedLyrics").takeIf { it.isNotBlank() }
        if (synced != null) {
            val lines = parseLrc(synced)
            if (lines.isNotEmpty()) return LyricsResult.Synced(lines)
        }
        val plain = entry.optString("plainLyrics").takeIf { it.isNotBlank() }
        if (plain != null) return LyricsResult.PlainOnly(plain)

        // instrumental: true en LRCLIB significa "no tiene letra", no es un error
        return if (entry.optBoolean("instrumental", false)) LyricsResult.NotFound else LyricsResult.NotFound
    }

    /**
     * Parsea el formato LRC estándar: líneas "[mm:ss.xx]texto". Puede haber
     * varios tags de tiempo por línea (repetición de un coro) — se genera
     * una LyricLine por cada uno. Líneas sin tag de tiempo válido (metadata
     * como "[ar:Artista]" o líneas vacías) se ignoran.
     */
    fun parseLrc(lrc: String): List<LyricLine> {
        val timeTagRegex = Regex("""\[(\d{2}):(\d{2})(?:\.(\d{1,3}))?]""")
        val result = mutableListOf<LyricLine>()

        lrc.lineSequence().forEach { rawLine ->
            val tags = timeTagRegex.findAll(rawLine).toList()
            if (tags.isEmpty()) return@forEach

            val text = rawLine.substring(tags.last().range.last + 1).trim()
            tags.forEach { match ->
                val minutes = match.groupValues[1].toLong()
                val seconds = match.groupValues[2].toLong()
                val fraction = match.groupValues[3].padEnd(3, '0').take(3).toLongOrNull() ?: 0L
                val timeMs = minutes * 60_000 + seconds * 1_000 + fraction
                result.add(LyricLine(timeMs, text))
            }
        }
        return result.sortedBy { it.timeMs }
    }

    /**
     * Dado el tiempo actual de reproducción, devuelve el índice de la línea
     * que corresponde mostrar (la última cuyo timeMs sea <= positionMs), o
     * -1 si todavía no arrancó la primera línea. Pensado para llamarse en
     * cada tick de progreso del reproductor (ej. cada 200-300ms).
     */
    fun currentLineIndex(lines: List<LyricLine>, positionMs: Long): Int {
        var idx = -1
        for (i in lines.indices) {
            if (lines[i].timeMs <= positionMs) idx = i else break
        }
        return idx
    }

    // --- Limpieza de títulos para la búsqueda de letras ----------------------

    // Paréntesis/corchetes: se quitan de adentro hacia afuera para que los anidados
    // (ej. "(feat. X [Remix])") se eliminen completos.
    private val INNER_PARENS = Regex("""\([^()]*\)""")
    private val INNER_SQUARE = Regex("""\[[^\[\]]*\]""")
    private val STRAY_BRACKETS = Regex("""[()\[\]]""")

    // "feat." / "ft." / "featuring" y todo lo que sigue (los invitados), para que el nombre
    // del invitado no quede pegado al título en la query.
    private val FEATURING = Regex("""\s+(?:feat|ft|featuring)(?:\.|\b).*$""", RegexOption.IGNORE_CASE)

    // Etiquetas de video/audio que agrega YouTube. Las frases largas van primero para que
    // "Official Audio" se quite entera y no solo "Audio".
    private val NOISE_TERMS = Regex(
        """\b(?:official\s+(?:music\s+)?(?:video|audio|lyric\s+video|visualizer)""" +
                """|(?:v[i\u00ED]deo|audio)\s+oficial|lyrics?\s+video|videoclip|remix|audio)\b""",
        RegexOption.IGNORE_CASE
    )

    // Sufijos típicos de canales de artista en YouTube Music.
    private val ARTIST_CHANNEL_SUFFIX = Regex("""\s*-\s*topic$|\s*vevo$""", RegexOption.IGNORE_CASE)

    // Separadores sueltos que quedan al borrar etiquetas (ej. "Canción - " o "| Canción").
    private val EDGE_SEPARATORS =
        Regex("""^[\s\-\u2013\u2014|:,\u00B7\u2022]+|[\s\-\u2013\u2014|:,\u00B7\u2022]+$""")
    private val MULTI_SPACE = Regex("""\s{2,}""")

    private fun String.stripBracketedGroups(): String {
        var current = this
        repeat(5) {
            val next = current.replace(INNER_PARENS, "").replace(INNER_SQUARE, "")
            if (next == current) return@repeat
            current = next
        }
        return current.replace(STRAY_BRACKETS, "")
    }

    private fun String.tidyForLyrics(): String =
        replace(MULTI_SPACE, " ").replace(EDGE_SEPARATORS, "").trim()

    /**
     * Deja el título listo para buscar letras: sin (...) ni [...], sin "feat./ft." (ni los
     * invitados), y sin "Remix", "Audio", "Official Video" y variantes. Si al limpiar no queda
     * nada (ej. una canción que se llama "Audio"), devuelve el original.
     */
    private fun String.cleanForLyrics(): String =
        stripBracketedGroups()
            .replace(FEATURING, "")
            .replace(NOISE_TERMS, " ")
            .tidyForLyrics()
            .ifBlank { trim() }

    /**
     * Igual que [cleanForLyrics] pero para el artista: se queda con el primero de una lista
     * separada por comas, quita " - Topic" / "VEVO" y NO borra palabras como "Audio" o
     * "Remix" (podrían ser parte del nombre real, ej. "Audio Adrenaline").
     */
    private fun String.cleanArtistForLyrics(): String =
        substringBefore(',')
            .stripBracketedGroups()
            .replace(ARTIST_CHANNEL_SUFFIX, "")
            .replace(FEATURING, "")
            .tidyForLyrics()
            .ifBlank { trim() }

    private fun cacheKey(title: String, artist: String) =
        "${title.trim().lowercase()}|${artist.trim().lowercase()}"

    private fun encode(value: String) = URLEncoder.encode(value, "UTF-8")

    /** GET simple; devuelve (código HTTP, body). No hay retries: a diferencia
     * de Groq, un 404/error acá es "no encontrado", no un problema transitorio. */
    private fun request(urlString: String): Pair<Int, String?> {
        val connection = URL(urlString).openConnection() as HttpURLConnection
        connection.requestMethod = "GET"
        connection.connectTimeout = CONNECT_TIMEOUT_MS
        connection.readTimeout = READ_TIMEOUT_MS
        // LRCLIB pide identificar la app en el User-Agent (buena práctica
        // para un servicio gratuito y comunitario, no es obligatorio pero
        // ayuda a que no te bloqueen si escala el uso).
        connection.setRequestProperty("User-Agent", "Nuvox/1.0")

        val code = connection.responseCode
        val body = try {
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            stream?.bufferedReader()?.use { it.readText() }
        } catch (e: Exception) {
            null
        }
        return code to body
    }
}