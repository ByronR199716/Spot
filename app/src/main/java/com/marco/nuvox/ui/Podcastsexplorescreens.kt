package com.marco.nuvox.ui

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.ArrowDropUp
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.DateRange
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.marco.nuvox.data.FeedEpisode
import com.marco.nuvox.data.FollowedEpisodesFeed
import com.marco.nuvox.data.PodcastDiscovery
import com.marco.nuvox.data.PodcastIdeaSection
import com.marco.nuvox.data.PodcastResult
import com.marco.nuvox.data.PodcastsStore
import com.marco.nuvox.data.SearchResult
import com.marco.nuvox.data.YTMusicApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

data class PodcastTopic(
    val title: String,
    val query: String,
    val colorArgb: Long
)

data class PodcastTopicGroup(val title: String, val categories: List<PodcastTopic>)

private const val PODCAST_DEFAULT_COLOR = 0xFF1E8E5AL

private fun localCountryName(): String {
    // Contenido regional fijado a Argentina, alineado con Ranking y Tendencias
    return "Argentina"
}

private fun local(term: String): String = "$term ${localCountryName()}"

private fun categoryGroup(title: String, color: Long, vararg names: String) =
    PodcastTopicGroup(title, names.map { PodcastTopic(it, local(it), color) })

val PODCAST_HOME_CATEGORIES: List<PodcastTopic> = listOf(
    PodcastTopic("Ranking de podcasts", "ranking", 0xFF283EA3L),
    PodcastTopic("Nuevos Podcasts", "nuevos", 0xFF7D4B94L),
    PodcastTopic("Historias", local("historias relatos"), 0xFF8C675AL),
    PodcastTopic("Cuidado personal", local("cuidado personal bienestar"), 0xFF006450L),
    PodcastTopic("Podcasts populares sobre salud", local("salud mente psicologia"), 0xFF7C6A46L),
    PodcastTopic("Comedia", local("comedia humor"), 0xFFAF2896L),
    PodcastTopic("Videopodcasts", local("videopodcast"), 0xFFE13300L),
    PodcastTopic("Educación", local("educación"), 0xFF006450L),
    PodcastTopic("Arte y entretenimiento", local("arte entretenimiento"), 0xFF8C675AL),
    PodcastTopic("Podcasts de meditación", local("meditación"), 0xFF9E5B40L),
    PodcastTopic("Relaciones y pareja", local("relaciones pareja psicología"), 0xFF8C675AL),
    PodcastTopic("Crímenes reales", local("crímenes reales"), 0xFF283EA3L),
    PodcastTopic("Noticias y política", local("noticias política"), 0xFF503750L),
    PodcastTopic("Deportes", local("deportes"), 0xFF006450L),
    PodcastTopic("Podcasts de negocios", local("negocios emprendedores"), 0xFF7D4B94L)
)

val PODCAST_CATEGORY_GROUPS: List<PodcastTopicGroup> = listOf(
    categoryGroup(
        "Destacados", 0xFF283EA3L,
        "Ranking de podcasts", "Nuevos Podcasts"
    ),
    categoryGroup(
        "Actualidad y política", 0xFF503750L,
        "Noticias y política", "Noticias diarias"
    ),
    categoryGroup(
        "Arte y entretenimiento", 0xFF5B6FD6L,
        "Arte y entretenimiento", "Anime", "Celebridades", "Comedia", "Ficción",
        "Películas y TV", "Música", "Cultura pop"
    ),
    categoryGroup(
        "Deportes", 0xFF006450L,
        "Boxeo", "Golf", "Hockey", "Artes marciales mixtas", "Rugby", "Fútbol",
        "Tenis", "Lucha libre"
    ),
    categoryGroup(
        "Negocios y tecnología", 0xFF7D4B94L,
        "Economía", "Espíritu emprendedor", "Finanzas", "Inversiones", "Tecnología"
    ),
    categoryGroup(
        "Salud y estilo de vida", 0xFF006450L,
        "Estilo de vida", "Fitness y nutrición", "Alimentación", "Meditación",
        "Crianza", "Religión y espiritualidad", "Cuidado personal"
    ),
    categoryGroup(
        "Educación", 0xFF2E8B57L,
        "Educación", "Historia", "Idiomas", "Filosofía", "Ciencia"
    )
)

private val PODCAST_COUNTRIES_MAP = linkedMapOf(
    "Alemania" to "de",
    "Argentina" to "ar",
    "Australia" to "au",
    "Austria" to "at",
    "Brasil" to "br",
    "Canadá" to "ca",
    "Chile" to "cl",
    "Colombia" to "co",
    "Dinamarca" to "dk",
    "EE. UU." to "us",
    "España" to "es",
    "Filipinas" to "ph",
    "Finlandia" to "fi",
    "Francia" to "fr",
    "India" to "in",
    "Indonesia" to "id",
    "Irlanda" to "ie",
    "Italia" to "it",
    "Japón" to "jp",
    "México" to "mx",
    "Noruega" to "no",
    "Nueva Zelanda" to "nz",
    "Países Bajos" to "nl",
    "Polonia" to "pl",
    "Reino Unido" to "gb",
    "Suecia" to "se"
)

private val PODCAST_COUNTRIES = PODCAST_COUNTRIES_MAP.keys.toList()

private fun podcastCategoryColor(title: String): Long =
    PODCAST_HOME_CATEGORIES.firstOrNull { it.title.equals(title, ignoreCase = true) }?.colorArgb
        ?: PODCAST_CATEGORY_GROUPS.flatMap { it.categories }
            .firstOrNull { it.title.equals(title, ignoreCase = true) }?.colorArgb
        ?: PODCAST_DEFAULT_COLOR

private object PodcastSearchCache {
    private const val TTL_MS = 30 * 60 * 1000L
    private val entries = ConcurrentHashMap<String, Pair<Long, List<PodcastResult>>>()

    suspend fun search(query: String): List<PodcastResult> {
        val now = System.currentTimeMillis()
        entries[query]?.let { (at, list) -> if (now - at < TTL_MS) return list }
        val fresh = PodcastDiscovery.searchPodcasts(query)
        if (fresh.isNotEmpty()) entries[query] = now to fresh
        return fresh
    }

    /** Igual que [search], pero deja solo podcasts argentinos (ver [ArgentinaPodcastFilter]). */
    suspend fun searchArgentina(query: String, tag: String = "busqueda"): List<PodcastResult> =
        ArgentinaPodcastFilter.only(search(query), tag)
}

enum class SpotifyRankMovement {
    UP, DOWN, UNCHANGED
}

data class SpotifyChartEntry(
    val rank: Int,
    val title: String,
    val publisher: String,
    val thumbnailUrl: String,
    val movement: SpotifyRankMovement,
    val spotifyUri: String,
    val resolvedYtBrowseId: String = ""
)

private val ARGENTINA_SPOTIFY_TOP_FALLBACK = listOf(
    Triple("La Fórmula Podcast", "Mili Hadad", SpotifyRankMovement.UNCHANGED),
    Triple("Salud Mental✨ con Alan Disavia", "Alan Disavia", SpotifyRankMovement.UNCHANGED),
    Triple("Aislados El Podcast", "Aislados El Podcast", SpotifyRankMovement.UP),
    Triple("BARBANO EN HECHOS REALES", "Resumido Info", SpotifyRankMovement.UP),
    Triple("Anécdotas - Nicolás De Tracy", "Nicolás de Tracy", SpotifyRankMovement.DOWN),
    Triple("La Venganza Será Terrible (Oficial)", "Alejandro Dolina", SpotifyRankMovement.DOWN),
    Triple("Psicologia Al Desnudo | @psi.mammoliti", "Psi Mammoliti", SpotifyRankMovement.UP),
    Triple("La Fábrica Podcast", "La Fábrica del Podcast", SpotifyRankMovement.UP),
    Triple("Tengo un Plan", "Sergio Beguería y Juan Domínguez", SpotifyRankMovement.UP),
    Triple("Historia en Podcast", "Lucas Botta", SpotifyRankMovement.DOWN),
    Triple("ROCA PROJECT", "Carlos Roca", SpotifyRankMovement.UP),
    Triple("El Método Bryan Tracy - Superate", "DG Podcast", SpotifyRankMovement.DOWN),
    Triple("SoundEffectPodcast", "Mr.Sound", SpotifyRankMovement.UP),
    Triple("Comedia", "Adrián Lakerman", SpotifyRankMovement.DOWN),
    Triple("La Cruda", "Spotify Studios", SpotifyRankMovement.DOWN),
    Triple("Clank!", "Clank!", SpotifyRankMovement.UP),
    Triple("Farid Dieck | Relatos y Reflexiones", "Farid Dieck", SpotifyRankMovement.UP),
    Triple("Perros de la Calle", "Perros de la Calle", SpotifyRankMovement.DOWN),
    Triple("LAS MEMORIAS DEL ALMA", "Memorias del Alma", SpotifyRankMovement.UP),
    Triple("Financiero, Monetario e Irreverente", "Leandro Ziccarelli", SpotifyRankMovement.DOWN),
    Triple("Sabiduría Del Ser", "Sabiduría Del Ser", SpotifyRankMovement.DOWN),
    Triple("La Sesión de Sofi Calvo", "HISPA", SpotifyRankMovement.UP),
    Triple("Santiago Bilinkis - Futuro en Construcción", "Santiago Bilinkis", SpotifyRankMovement.DOWN),
    Triple("la sillita podcast", "la sillita", SpotifyRankMovement.UP),
    Triple("Sensible x Yoyi Francella", "Resumido Info", SpotifyRankMovement.UP),
    Triple("Meditaciones Guiadas canal Mente Consciente", "Mente Consciente", SpotifyRankMovement.DOWN),
    Triple("Dante Gebel Live", "Dante Gebel", SpotifyRankMovement.UP),
    Triple("JOURNEY with JOHNNY", "JOHNNY", SpotifyRankMovement.UP),
    Triple("Relatos de la Noche", "Sonoro", SpotifyRankMovement.DOWN),
    Triple("WORLDCAST", "Pedro Buerbaum", SpotifyRankMovement.DOWN),
    Triple("Mauro Szeta", "Mauro Szeta", SpotifyRankMovement.DOWN),
    Triple("Estoicismo Filosofía", "Estoicismo Filosofía", SpotifyRankMovement.UP),
    Triple("The Wild Project", "Jordi Wild", SpotifyRankMovement.UP),
    Triple("Carlos Pagni en Odisea Argentina", "LA NACION", SpotifyRankMovement.DOWN),
    Triple("Se Regalan Dudas", "Dudas Media", SpotifyRankMovement.UP),
    Triple("TENGO BOCHA PARA DECIR", "Cande Zambrana", SpotifyRankMovement.UP),
    Triple("Filo.música", "FiloNewsOk", SpotifyRankMovement.UP),
    Triple("Código 54 Podcast", "Uki Deane", SpotifyRankMovement.DOWN),
    Triple("Hoy Trasnoche", "Hoy Trasnoche", SpotifyRankMovement.DOWN),
    Triple("Detrás del Crimen", "Clarín", SpotifyRankMovement.UP)
)

private val ARGENTINA_SPOTIFY_TRENDING_FALLBACK = listOf(
    Triple("La Fórmula Podcast", "Mili Hadad", SpotifyRankMovement.UNCHANGED),
    Triple("ROCA PROJECT", "Carlos Roca", SpotifyRankMovement.UNCHANGED),
    Triple("Se Regalan Dudas", "Dudas Media", SpotifyRankMovement.UP),
    Triple("la sillita podcast", "la sillita", SpotifyRankMovement.DOWN),
    Triple("Psicologia Al Desnudo | @psi.mammoliti", "Psi Mammoliti", SpotifyRankMovement.UP),
    Triple("Farid Dieck | Relatos y Reflexiones", "Farid Dieck", SpotifyRankMovement.UP),
    Triple("Código 54 Podcast", "Uki Deane", SpotifyRankMovement.DOWN),
    Triple("Historia en Podcast", "Lucas Botta", SpotifyRankMovement.DOWN),
    Triple("WORLDCAST", "Pedro Buerbaum", SpotifyRankMovement.DOWN),
    Triple("La Venganza Será Terrible (Oficial)", "Alejandro Dolina", SpotifyRankMovement.DOWN),
    Triple("Deforme Semanal Ideal Total", "Deforme Semanal", SpotifyRankMovement.UP),
    Triple("La Fábrica Podcast", "La Fábrica del Podcast", SpotifyRankMovement.DOWN),
    Triple("BARBANO EN HECHOS REALES", "Resumido Info", SpotifyRankMovement.UP),
    Triple("Aislados El Podcast", "Aislados El Podcast", SpotifyRankMovement.DOWN),
    Triple("La Sesión de Sofi Calvo", "HISPA", SpotifyRankMovement.UP),
    Triple("Santiago Bilinkis - Futuro en Construcción", "Santiago Bilinkis", SpotifyRankMovement.DOWN),
    Triple("Tengo un Plan", "Sergio Beguería y Juan Domínguez", SpotifyRankMovement.UP),
    Triple("El Método Bryan Tracy - Superate", "DG Podcast", SpotifyRankMovement.DOWN),
    Triple("Sensible x Yoyi Francella", "Resumido Info", SpotifyRankMovement.UP),
    Triple("Detrás del Crimen", "Clarín", SpotifyRankMovement.DOWN),
    Triple("Estrelladas en Data", "Almen | Jachu | Buera", SpotifyRankMovement.UP),
    Triple("La Cruda", "Spotify Studios", SpotifyRankMovement.DOWN),
    Triple("En Teoría", "Almendra Veiga y Celeste Giardinelli", SpotifyRankMovement.UP),
    Triple("TENGO BOCHA PARA DECIR", "Cande Zambrana", SpotifyRankMovement.UP),
    Triple("Sabiduría Del Ser", "Sabiduría Del Ser", SpotifyRankMovement.DOWN),
    Triple("Dr. Mario Alonso Puig", "Mario Alonso Puig", SpotifyRankMovement.UP),
    Triple("The Wild Project", "Jordi Wild", SpotifyRankMovement.UP),
    Triple("Relatos de la Noche", "Sonoro", SpotifyRankMovement.UP),
    Triple("Salud Mental✨ con Alan Disavia", "Alan Disavia", SpotifyRankMovement.UP),
    Triple("Perros de la Calle", "Perros de la Calle", SpotifyRankMovement.UP),
    Triple("Mauro Szeta", "Mauro Szeta", SpotifyRankMovement.DOWN),
    Triple("Paren La Mano", "Vorterix", SpotifyRankMovement.UP),
    Triple("Caso 63", "Spotify Studios", SpotifyRankMovement.UP),
    Triple("Clank!", "Clank!", SpotifyRankMovement.UP),
    Triple("Palabra Plena, con Gabriel Rolón", "Infobae", SpotifyRankMovement.UP)
)

private object SpotifyPodcastChartsApi {
    private val cache = ConcurrentHashMap<String, List<SpotifyChartEntry>>()
    private val resolvedYtIds = ConcurrentHashMap<String, String>()
    private val resolvedThumbs = ConcurrentHashMap<String, String>()

    suspend fun fetchChart(countryName: String, isTrending: Boolean): List<SpotifyChartEntry> =
        withContext(Dispatchers.IO) {
            val regionCode = PODCAST_COUNTRIES_MAP[countryName] ?: "ar"
            val chartType = if (isTrending) "trending" else "top"
            val cacheKey = "${regionCode}_$chartType"

            cache[cacheKey]?.let { if (it.isNotEmpty()) return@withContext it }

            val fromSpotifyApi = tryFetchFromSpotifyEndpoint(regionCode, chartType)
            if (fromSpotifyApi.isNotEmpty()) {
                cache[cacheKey] = fromSpotifyApi
                return@withContext fromSpotifyApi
            }

            if (regionCode == "ar") {
                val source = if (isTrending) ARGENTINA_SPOTIFY_TRENDING_FALLBACK else ARGENTINA_SPOTIFY_TOP_FALLBACK
                val entries = source.mapIndexed { idx, (title, publisher, move) ->
                    val key = title.lowercase()
                    SpotifyChartEntry(
                        rank = idx + 1,
                        title = title,
                        publisher = publisher,
                        thumbnailUrl = resolvedThumbs[key].orEmpty(),
                        movement = move,
                        spotifyUri = "spotify:ar:$chartType:$idx",
                        resolvedYtBrowseId = resolvedYtIds[key].orEmpty()
                    )
                }
                cache[cacheKey] = entries
                return@withContext entries
            }

            val query = if (isTrending) "podcasts tendencia $countryName" else "top podcasts $countryName"
            val searched = PodcastSearchCache.search(query).ifEmpty {
                PodcastSearchCache.search("podcast $countryName")
            }
            val mapped = searched.mapIndexed { idx, p ->
                SpotifyChartEntry(
                    rank = idx + 1,
                    title = p.title,
                    publisher = p.subtitle.ifBlank { "Podcast" },
                    thumbnailUrl = p.thumbnail,
                    movement = when (idx % 3) {
                        0 -> SpotifyRankMovement.UP
                        2 -> SpotifyRankMovement.DOWN
                        else -> SpotifyRankMovement.UNCHANGED
                    },
                    spotifyUri = p.browseId,
                    resolvedYtBrowseId = p.browseId
                )
            }
            if (mapped.isNotEmpty()) cache[cacheKey] = mapped
            mapped
        }

    private fun tryFetchFromSpotifyEndpoint(regionCode: String, chartType: String): List<SpotifyChartEntry> {
        val urlsToTry = listOf(
            "https://podcastcharts.byspotify.com/api/charts/$chartType?region=$regionCode",
            "https://podcastcharts.byspotify.com/api/charts/${if (chartType == "top") "top-podcasts" else "trending-podcasts"}?region=$regionCode"
        )
        for (endpoint in urlsToTry) {
            try {
                val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 6000
                    readTimeout = 6000
                    setRequestProperty(
                        "User-Agent",
                        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"
                    )
                    setRequestProperty("Accept", "application/json")
                }
                val code = conn.responseCode
                if (code in 200..299) {
                    val body = conn.inputStream.bufferedReader().use { it.readText() }.trim()
                    conn.disconnect()
                    val parsed = parseSpotifyChartJson(body)
                    if (parsed.isNotEmpty()) return parsed
                } else {
                    conn.disconnect()
                }
            } catch (e: Exception) {
                // Continuar al siguiente intento
            }
        }
        return emptyList()
    }

    private fun parseSpotifyChartJson(rawJson: String): List<SpotifyChartEntry> {
        return try {
            val array: JSONArray = when {
                rawJson.startsWith("[") -> JSONArray(rawJson)
                rawJson.startsWith("{") -> {
                    val obj = JSONObject(rawJson)
                    obj.optJSONArray("items")
                        ?: obj.optJSONArray("entries")
                        ?: obj.optJSONArray("shows")
                        ?: obj.optJSONArray("data")
                        ?: JSONArray()
                }
                else -> JSONArray()
            }

            val result = mutableListOf<SpotifyChartEntry>()
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                val showName = item.optString("showName")
                    .ifBlank { item.optString("name") }
                    .ifBlank { item.optJSONObject("show")?.optString("name").orEmpty() }
                if (showName.isBlank()) continue

                val publisher = item.optString("showPublisher")
                    .ifBlank { item.optString("publisher") }
                    .ifBlank { item.optJSONObject("show")?.optString("publisher").orEmpty() }

                val imageUrl = item.optString("showImageUrl")
                    .ifBlank { item.optString("artworkUrl") }
                    .ifBlank { item.optString("imageUrl") }
                    .ifBlank {
                        item.optJSONObject("show")
                            ?.optJSONArray("images")
                            ?.optJSONObject(0)
                            ?.optString("url").orEmpty()
                    }

                val moveRaw = item.optString("chartRankMove")
                    .ifBlank { item.optString("movement") }
                    .uppercase()
                val move = when {
                    moveRaw.contains("UP") -> SpotifyRankMovement.UP
                    moveRaw.contains("DOWN") -> SpotifyRankMovement.DOWN
                    else -> SpotifyRankMovement.UNCHANGED
                }

                val uri = item.optString("showUri").ifBlank { "spotify:chart:$i" }
                result.add(
                    SpotifyChartEntry(
                        rank = i + 1,
                        title = showName,
                        publisher = publisher,
                        thumbnailUrl = imageUrl,
                        movement = move,
                        spotifyUri = uri
                    )
                )
            }
            result
        } catch (e: Exception) {
            emptyList()
        }
    }

    suspend fun resolveCoverAndBrowseId(entry: SpotifyChartEntry): Pair<String, String> =
        withContext(Dispatchers.IO) {
            val key = entry.title.lowercase()
            val cachedId = resolvedYtIds[key]
            val cachedThumb = resolvedThumbs[key]
            if (!cachedId.isNullOrBlank() && !cachedThumb.isNullOrBlank()) {
                return@withContext cachedId to cachedThumb
            }
            try {
                val shows = PodcastDiscovery.searchPodcasts("${entry.title} ${entry.publisher}")
                    .ifEmpty { PodcastDiscovery.searchPodcasts(entry.title) }
                val match = shows.firstOrNull()
                if (match != null) {
                    resolvedYtIds[key] = match.browseId
                    if (match.thumbnail.isNotBlank()) {
                        resolvedThumbs[key] = match.thumbnail
                    }
                    return@withContext match.browseId to match.thumbnail.ifBlank { entry.thumbnailUrl }
                }
            } catch (e: Exception) { }
            "" to entry.thumbnailUrl
        }
}

// ============================================================================
// FILTRO "SOLO ARGENTINA" PARA PODCASTS
// ============================================================================
// YT Music no informa el país de un podcast, así que "argentino" se define aquí:
//  1) figura en las listas de Argentina de esta pantalla (Top / Tendencias) o en EXTRA_TITLES;
//  2) su autor es uno de esas listas o un medio argentino conocido (AR_OUTLETS); o
//  3) su título o autor menciona Argentina, Buenos Aires o Tucumán.
// Todo lo demás se descarta. Los títulos descartados quedan en logcat (tag NuvoxPodcastAR):
// si alguno es argentino de verdad, agregalo a EXTRA_TITLES.
internal object ArgentinaPodcastFilter {

    // Programas argentinos que no están en las listas de Top / Tendencias. Editá a mano.
    private val EXTRA_TITLES = listOf(
        "La Cruda", "Migue Granados", "Paren La Mano", "Clank", "Nadie Dice Nada",
        "Luzu TV", "El Método Rebord", "Relatos policiales", "Historias de Argentina",
        "Basta Chicos", "Gabriel Rolón", "Sabiduría Del Ser"
    )

    // Medios y productoras argentinas conocidas (se comparan contra el autor/subtítulo).
    private val AR_OUTLETS = listOf(
        "Infobae", "Clarín", "LA NACION", "Vorterix", "Luzu TV", "Página 12", "Radio Mitre",
        "Cadena 3", "La 100", "Urbana Play", "C5N", "Telefe", "eltrece", "Todo Noticias",
        "Radio con Vos", "Radio Nacional"
    )

    private val SIGNALS = listOf("argentin", "buenos aires", "tucuman")

    private val ACCENTS = Regex("\\p{M}+")
    private val NON_ALNUM = Regex("[^a-z0-9]+")

    private fun norm(text: String): String =
        java.text.Normalizer.normalize(text.lowercase(Locale.ROOT), java.text.Normalizer.Form.NFD)
            .replace(ACCENTS, "")
            .replace(NON_ALNUM, " ")
            .trim()

    private val knownTitles: Set<String> by lazy {
        val raw = (ARGENTINA_SPOTIFY_TOP_FALLBACK + ARGENTINA_SPOTIFY_TRENDING_FALLBACK).map { it.first } +
                EXTRA_TITLES
        val out = mutableSetOf<String>()
        for (t in raw) {
            out.add(norm(t))
            for (part in t.split(" - ", " | ", " – ", ":")) out.add(norm(part))
        }
        out.filter { it.isNotBlank() }.toSet()
    }

    private val knownAuthors: Set<String> by lazy {
        val fromLists = (ARGENTINA_SPOTIFY_TOP_FALLBACK + ARGENTINA_SPOTIFY_TRENDING_FALLBACK)
            .map { it.second }
            .filter { !it.equals("Spotify Studios", ignoreCase = true) }
        (fromLists + AR_OUTLETS).map { norm(it) }.filter { it.length >= 6 }.toSet()
    }

    fun isArgentine(p: PodcastResult): Boolean {
        val title = norm(p.title)
        val author = norm(p.subtitle)
        if (title.isBlank()) return false
        if (title in knownTitles) return true
        // Variantes del mismo programa ("La Fórmula" vs "La Fórmula Podcast").
        if (knownTitles.any { it.length >= 8 && (title.startsWith(it) || (title.length >= 8 && it.startsWith(title))) }) {
            return true
        }
        val haystack = " $title $author "
        if (SIGNALS.any { haystack.contains(it) }) return true
        if (author.isNotBlank() && knownAuthors.any { " $author ".contains(" $it ") }) return true
        return false
    }

    /** Deja solo los argentinos y registra en logcat los que descartó. */
    fun only(list: List<PodcastResult>, tag: String = ""): List<PodcastResult> {
        val keep = ArrayList<PodcastResult>(list.size)
        val dropped = ArrayList<String>()
        for (p in list) {
            if (isArgentine(p)) keep.add(p) else dropped.add(p.title)
        }
        if (dropped.isNotEmpty()) {
            android.util.Log.d(
                "NuvoxPodcastAR",
                "[$tag] ${keep.size} argentinos, ${dropped.size} descartados: ${dropped.take(15).joinToString(" | ")}"
            )
        }
        return keep
    }
}

private fun localCarousels(): List<Pair<String, String>> {
    return listOf(
        "Tendencias en Argentina" to "La Cruda Migue Granados Paren La Mano Clank Vorterix",
        "Podcasts populares de Argentina" to "La Fórmula Podcast Psicologia Al Desnudo El Método Rebord",
        "Humor y entretenimiento argentino" to "Aislados El Podcast Nadie Dice Nada Luzu TV",
        "Historia y relatos de Argentina" to "Relatos policiales Mauro Szeta Historias de Argentina Basta Chicos",
        "Salud, mente y bienestar" to "Psicologia Al Desnudo Gabriel Rolon Sabiduria Del Ser"
    )
}

@Composable
fun PodcastsEntryCard(onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(
                Brush.horizontalGradient(listOf(Color(0xFF1ED760), Color(0xFF145C3A)))
            )
            .clickable(onClick = onClick)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(Color.Black.copy(alpha = 0.25f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Rounded.Mic, contentDescription = null, tint = Color.White)
        }
        Spacer(modifier = Modifier.width(16.dp))
        Column {
            Text(
                text = "Podcasts",
                color = Color.White,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "Explora rankings, nuevos lanzamientos y categorías",
                color = Color.White.copy(alpha = 0.9f),
                fontSize = 13.sp
            )
        }
    }
}

@Composable
fun PodcastsHomeScreen(
    onBackClick: () -> Unit,
    onPodcastClick: (String) -> Unit,
    onCategoryClick: (String, String) -> Unit,
    onAllCategoriesClick: () -> Unit,
    onSongClick: (List<SearchResult>, Int) -> Unit = { _, _ -> }
) {
    val context = LocalContext.current
    var ideas by remember { mutableStateOf<List<PodcastIdeaSection>>(emptyList()) }
    var localSections by remember { mutableStateOf<List<PodcastIdeaSection>>(emptyList()) }
    var isLoadingIdeas by remember { mutableStateOf(true) }
    var searchText by remember { mutableStateOf("") }
    val focusManager = LocalFocusManager.current

    val followedPodcasts by PodcastsStore.getFollowedPodcasts(context).collectAsState(initial = emptyList())
    var feedEpisodes by remember { mutableStateOf<List<FeedEpisode>>(emptyList()) }
    var isLoadingEpisodes by remember { mutableStateOf(true) }

    LaunchedEffect(followedPodcasts) {
        isLoadingEpisodes = true
        if (followedPodcasts.isNotEmpty()) {
            feedEpisodes = FollowedEpisodesFeed.load(followedPodcasts)
        }
        if (feedEpisodes.isEmpty()) {
            val trending = PodcastSearchCache.searchArgentina("podcasts argentina tendencias paren la mano la cruda", "home-episodios")
            val sampleEpisodes = mutableListOf<FeedEpisode>()
            for (p in trending.take(6)) {
                try {
                    val details = YTMusicApi.getPodcastChannelDetails(p.browseId)
                    val ep = details?.episodes?.firstOrNull()
                    if (ep != null) {
                        sampleEpisodes.add(
                            FeedEpisode(
                                podcastBrowseId = p.browseId,
                                podcastTitle = p.title,
                                podcastThumbnail = p.thumbnail,
                                episode = ep,
                                approxPublishedAtMs = null
                            )
                        )
                    }
                } catch (e: Exception) { }
            }
            if (sampleEpisodes.isNotEmpty()) {
                feedEpisodes = sampleEpisodes
            }
        }
        isLoadingEpisodes = false
    }

    LaunchedEffect(Unit) {
        isLoadingIdeas = true
        val remoteIdeas = PodcastDiscovery.getPodcastIdeas()
            .map { it.copy(podcasts = ArgentinaPodcastFilter.only(it.podcasts, "ideas:${it.title}")) }
            .filter { it.podcasts.isNotEmpty() }
        val builtLocal = coroutineScope {
            localCarousels()
                .map { (title, query) ->
                    async { PodcastIdeaSection(title, PodcastSearchCache.searchArgentina(query, "home:$title")) }
                }
                .awaitAll()
        }.filter { it.podcasts.isNotEmpty() }

        ideas = remoteIdeas
        localSections = builtLocal
        isLoadingIdeas = false
    }

    val sections = remember(ideas, localSections) {
        if (localSections.isNotEmpty()) localSections else ideas
    }

    val sampleCoversPool = remember(sections, feedEpisodes) {
        val fromSections = sections.flatMap { it.podcasts }.mapNotNull { it.thumbnail.takeIf { u -> u.isNotBlank() } }
        val fromEpisodes = feedEpisodes.mapNotNull { it.podcastThumbnail.takeIf { u -> u.isNotBlank() } }
        (fromSections + fromEpisodes).distinct()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF121212))
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(280.dp)
                .background(
                    Brush.verticalGradient(listOf(Color(0xFF147A4B), Color(0xFF121212)))
                )
        )

        LazyColumn(
            contentPadding = PaddingValues(bottom = 140.dp),
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
        ) {
            item(key = "top_bar") {
                PodcastTopBar(title = "Podcasts", onBackClick = onBackClick, showShare = true)
            }

            item(key = "search_field") {
                OutlinedTextField(
                    value = searchText,
                    onValueChange = { searchText = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    placeholder = { Text("Buscar un podcast o un tema", color = Color.Gray) },
                    singleLine = true,
                    leadingIcon = {
                        Icon(Icons.Rounded.Search, contentDescription = null, tint = Color.Gray)
                    },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = {
                        val q = searchText.trim()
                        if (q.isNotEmpty()) {
                            focusManager.clearFocus()
                            searchText = ""
                            onCategoryClick(q, q)
                        }
                    }),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        focusedBorderColor = Color(0xFF1DB954),
                        unfocusedBorderColor = Color(0xFF3A3A3A),
                        cursorColor = Color.White
                    )
                )
            }

            sections.take(2).forEachIndexed { index, section ->
                item(key = "top_editorial_header_$index") {
                    Text(
                        text = section.title,
                        color = Color.White,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(
                            start = 16.dp, end = 16.dp, top = 16.dp, bottom = 10.dp
                        )
                    )
                }
                item(key = "top_editorial_row_$index") {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        itemsIndexed(
                            items = section.podcasts,
                            key = { pIdx, p -> "ed_${index}_${pIdx}_${p.browseId}" }
                        ) { _, podcast ->
                            PodcastEditorialSquareCard(
                                podcast = podcast,
                                categoryLabel = if (index == 0) "Health & Fitness" else "Música",
                                onClick = { onPodcastClick(podcast.browseId) }
                            )
                        }
                    }
                }
            }

            item(key = "categories_header") {
                Text(
                    text = "Categorías",
                    color = Color.White,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 22.dp, bottom = 8.dp)
                )
            }

            val rows = PODCAST_HOME_CATEGORIES.chunked(2)
            itemsIndexed(rows, key = { rowIndex, _ -> "cat_row_$rowIndex" }) { rowIndex, pair ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    pair.forEachIndexed { colIndex, category ->
                        val flatIdx = rowIndex * 2 + colIndex
                        val coverUrl = if (sampleCoversPool.isNotEmpty()) {
                            sampleCoversPool[flatIdx % sampleCoversPool.size]
                        } else ""
                        PodcastCategoryTile(
                            category = category,
                            coverUrl = coverUrl,
                            onClick = { onCategoryClick(category.title, category.query) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (pair.size == 1) Spacer(modifier = Modifier.weight(1f))
                }
            }

            item(key = "all_categories") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 18.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .border(1.dp, Color(0xFF727272), RoundedCornerShape(50))
                            .clickable(onClick = onAllCategoriesClick)
                            .padding(horizontal = 24.dp, vertical = 10.dp)
                    ) {
                        Text(
                            text = "Ver todas las categorías",
                            color = Color.White,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            if (feedEpisodes.isNotEmpty() || isLoadingEpisodes) {
                item(key = "new_episodes_header") {
                    Text(
                        text = "Nuevos episodios",
                        color = Color.White,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 8.dp)
                    )
                }
                item(key = "new_episodes_row") {
                    if (isLoadingEpisodes && feedEpisodes.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(160.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(color = Color(0xFF1ED760))
                        }
                    } else {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            itemsIndexed(
                                items = feedEpisodes,
                                key = { epIdx, item -> "feed_${epIdx}_${item.podcastBrowseId}_${item.episode.videoId}" }
                            ) { _, item ->
                                LargeEpisodeCard(
                                    feedEpisode = item,
                                    onPlay = { onSongClick(listOf(item.asSearchResult()), 0) },
                                    onOpenPodcast = { onPodcastClick(item.podcastBrowseId) }
                                )
                            }
                        }
                    }
                }
            }

            sections.drop(2).forEachIndexed { index, section ->
                item(key = "idea_header_$index") {
                    Text(
                        text = section.title,
                        color = Color.White,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(
                            start = 16.dp, end = 16.dp, top = 18.dp, bottom = 8.dp
                        )
                    )
                }
                item(key = "idea_row_$index") {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        itemsIndexed(
                            items = section.podcasts,
                            key = { pIdx, p -> "idea_${index}_${pIdx}_${p.browseId}" }
                        ) { _, podcast ->
                            PodcastCarouselCard(
                                podcast = podcast,
                                onClick = { onPodcastClick(podcast.browseId) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PodcastEditorialSquareCard(
    podcast: PodcastResult,
    categoryLabel: String,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .width(164.dp)
            .clickable(onClick = onClick)
    ) {
        PodcastCover(
            url = podcast.thumbnail,
            title = podcast.title,
            modifier = Modifier.size(164.dp),
            browseId = podcast.browseId
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = categoryLabel,
            color = Color(0xFF1ED760),
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = podcast.title,
            color = Color.White,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = podcast.subtitle.ifBlank { "Podcast" },
            color = Color(0xFFB3B3B3),
            fontSize = 13.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun PodcastRankingScreen(
    onBackClick: () -> Unit,
    onPodcastClick: (String) -> Unit,
    onSongClick: (List<SearchResult>, Int) -> Unit = { _, _ -> }
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var selectedCountry by rememberSaveable { mutableStateOf("Argentina") }
    var viewModeOrd by rememberSaveable { mutableIntStateOf(0) }

    var topEntries by remember { mutableStateOf<List<SpotifyChartEntry>>(emptyList()) }
    var trendingEntries by remember { mutableStateOf<List<SpotifyChartEntry>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }

    BackHandler(enabled = viewModeOrd != 0) {
        viewModeOrd = 0
    }

    LaunchedEffect(selectedCountry) {
        isLoading = true
        coroutineScope {
            val topDef = async { SpotifyPodcastChartsApi.fetchChart(selectedCountry, isTrending = false) }
            val trendDef = async { SpotifyPodcastChartsApi.fetchChart(selectedCountry, isTrending = true) }
            topEntries = topDef.await()
            trendingEntries = trendDef.await()
        }
        isLoading = false

        launch {
            val updatedTop = topEntries.toMutableList()
            for (i in 0 until minOf(25, updatedTop.size)) {
                val entry = updatedTop[i]
                if (entry.thumbnailUrl.isBlank() || entry.resolvedYtBrowseId.isBlank()) {
                    val (ytId, thumb) = SpotifyPodcastChartsApi.resolveCoverAndBrowseId(entry)
                    if (thumb.isNotBlank() || ytId.isNotBlank()) {
                        updatedTop[i] = entry.copy(
                            thumbnailUrl = thumb.ifBlank { entry.thumbnailUrl },
                            resolvedYtBrowseId = ytId
                        )
                        topEntries = updatedTop.toList()
                    }
                }
            }
        }
        launch {
            val updatedTrend = trendingEntries.toMutableList()
            for (i in 0 until minOf(25, updatedTrend.size)) {
                val entry = updatedTrend[i]
                if (entry.thumbnailUrl.isBlank() || entry.resolvedYtBrowseId.isBlank()) {
                    val (ytId, thumb) = SpotifyPodcastChartsApi.resolveCoverAndBrowseId(entry)
                    if (thumb.isNotBlank() || ytId.isNotBlank()) {
                        updatedTrend[i] = entry.copy(
                            thumbnailUrl = thumb.ifBlank { entry.thumbnailUrl },
                            resolvedYtBrowseId = ytId
                        )
                        trendingEntries = updatedTrend.toList()
                    }
                }
            }
        }
    }

    val handleChartEntryClick: (SpotifyChartEntry) -> Unit = { entry ->
        if (entry.resolvedYtBrowseId.isNotBlank() && !entry.resolvedYtBrowseId.startsWith("spotify:")) {
            onPodcastClick(entry.resolvedYtBrowseId)
        } else {
            scope.launch {
                val (ytId, _) = SpotifyPodcastChartsApi.resolveCoverAndBrowseId(entry)
                if (ytId.isNotBlank()) {
                    onPodcastClick(ytId)
                } else {
                    val episodes = withContext(Dispatchers.IO) {
                        try {
                            PodcastDiscovery.searchPodcastsAndEpisodes("${entry.title} ${entry.publisher}").episodes
                                .ifEmpty { YTMusicApi.searchSongs("${entry.title} ${entry.publisher} podcast") }
                        } catch (e: Exception) {
                            emptyList()
                        }
                    }
                    if (episodes.isNotEmpty()) {
                        onSongClick(episodes, 0)
                    } else {
                        Toast.makeText(
                            context,
                            "Buscando episodios de ${entry.title}...",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            }
        }
    }

    when (viewModeOrd) {
        0 -> {
            PodcastChartsHubView(
                country = selectedCountry,
                onBackClick = onBackClick,
                onOpenTopChart = { viewModeOrd = 1 },
                onOpenTrendingChart = { viewModeOrd = 2 },
                onOpenCountryPicker = { viewModeOrd = 3 }
            )
        }
        3 -> {
            PodcastCountryPickerView(
                selectedCountry = selectedCountry,
                onBackClick = { viewModeOrd = 0 },
                onSelectCountry = { country ->
                    selectedCountry = country
                    viewModeOrd = 0
                }
            )
        }
        1 -> {
            PodcastChartDetailView(
                isTrending = false,
                country = selectedCountry,
                entries = topEntries,
                isLoading = isLoading,
                context = context,
                onBackClick = { viewModeOrd = 0 },
                onEntryClick = handleChartEntryClick
            )
        }
        else -> {
            PodcastChartDetailView(
                isTrending = true,
                country = selectedCountry,
                entries = trendingEntries,
                isLoading = isLoading,
                context = context,
                onBackClick = { viewModeOrd = 0 },
                onEntryClick = handleChartEntryClick
            )
        }
    }
}

@Composable
private fun PodcastChartsHubView(
    country: String,
    onBackClick: () -> Unit,
    onOpenTopChart: () -> Unit,
    onOpenTrendingChart: () -> Unit,
    onOpenCountryPicker: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF121212))
            .statusBarsPadding()
    ) {
        IconButton(
            onClick = onBackClick,
            modifier = Modifier.padding(start = 4.dp, top = 4.dp)
        ) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Volver", tint = Color.White)
        }

        Column(modifier = Modifier.padding(horizontal = 16.dp)) {
            Text(
                text = country,
                color = Color.White,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = "Éxitos en pódcasts",
                color = Color.White,
                fontSize = 26.sp,
                fontWeight = FontWeight.ExtraBold
            )

            Spacer(modifier = Modifier.height(20.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                SpotifyChartSquareTile(
                    title = "Pódcasts\nmás destacados",
                    badgeText = "Éxitos en pódcasts\n$country",
                    caption = "Pódcasts Top $country",
                    backgroundColor = Color(0xFF283EA3),
                    onClick = onOpenTopChart,
                    modifier = Modifier.weight(1f)
                )
                SpotifyChartSquareTile(
                    title = "Pódcasts\ntendencia",
                    badgeText = "Éxitos en pódcasts\n$country",
                    caption = "Pódcasts tendencia\n$country",
                    backgroundColor = Color(0xFFAF2896),
                    onClick = onOpenTrendingChart,
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(modifier = Modifier.height(28.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onOpenCountryPicker)
                    .padding(vertical = 14.dp, horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "⚑",
                    color = Color(0xFFB3B3B3),
                    fontSize = 20.sp,
                    modifier = Modifier.width(32.dp)
                )
                Text(
                    text = "Éxitos en pódcasts por país",
                    color = Color.White,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = null,
                    tint = Color(0xFFB3B3B3)
                )
            }
        }
    }
}

@Composable
private fun SpotifyChartSquareTile(
    title: String,
    badgeText: String,
    caption: String,
    backgroundColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.clickable(onClick = onClick)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(10.dp))
                .background(backgroundColor)
                .padding(14.dp)
        ) {
            Text(
                text = title,
                color = Color.White,
                fontSize = 20.sp,
                fontWeight = FontWeight.ExtraBold,
                lineHeight = 23.sp,
                modifier = Modifier.align(Alignment.TopStart)
            )

            Row(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color.White)
                    .padding(horizontal = 8.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "↗",
                    color = backgroundColor,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = badgeText,
                    color = backgroundColor,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    lineHeight = 11.sp
                )
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = caption,
            color = Color.White,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            lineHeight = 16.sp
        )
    }
}

@Composable
private fun PodcastCountryPickerView(
    selectedCountry: String,
    onBackClick: () -> Unit,
    onSelectCountry: (String) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF121212))
            .statusBarsPadding()
    ) {
        IconButton(
            onClick = onBackClick,
            modifier = Modifier.padding(start = 4.dp, top = 4.dp)
        ) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Volver", tint = Color.White)
        }

        LazyColumn(
            contentPadding = PaddingValues(bottom = 140.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            item(key = "country_header") {
                Text(
                    text = "Éxitos en pódcasts por país",
                    color = Color.White,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                )
            }
            itemsIndexed(PODCAST_COUNTRIES, key = { idx, c -> "country_${idx}_$c" }) { _, country ->
                val isSelected = country.equals(selectedCountry, ignoreCase = true)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelectCountry(country) }
                        .padding(horizontal = 16.dp, vertical = 15.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = country,
                        color = if (isSelected) Color(0xFF1ED760) else Color.White,
                        fontSize = 16.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        modifier = Modifier.weight(1f)
                    )
                    if (isSelected) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = "Seleccionado",
                            tint = Color(0xFF1ED760)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PodcastChartDetailView(
    isTrending: Boolean,
    country: String,
    entries: List<SpotifyChartEntry>,
    isLoading: Boolean,
    context: android.content.Context,
    onBackClick: () -> Unit,
    onEntryClick: (SpotifyChartEntry) -> Unit
) {
    val accentColor = if (isTrending) Color(0xFFAF2896) else Color(0xFF283EA3)
    val chartTitle = if (isTrending) "Pódcasts tendencia" else "Top pódcasts"
    val tileTitle = if (isTrending) "Pódcasts\ntendencia" else "Pódcasts\nmás\ndestacados"
    val chartSubtitle = if (isTrending) {
        "Pódcasts tendencia, actualizados a diario."
    } else {
        "Pódcasts más destacados, actualizados a diario."
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF121212))
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(260.dp)
                .background(
                    Brush.verticalGradient(listOf(accentColor, Color(0xFF121212)))
                )
        )

        LazyColumn(
            contentPadding = PaddingValues(bottom = 140.dp),
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
        ) {
            item(key = "back_bar") {
                IconButton(
                    onClick = onBackClick,
                    modifier = Modifier.padding(start = 4.dp, top = 4.dp)
                ) {
                    Icon(
                        Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Volver",
                        tint = Color.White
                    )
                }
            }

            item(key = "chart_hero") {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(92.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(accentColor)
                                .border(1.dp, Color.White.copy(alpha = 0.15f), RoundedCornerShape(8.dp))
                                .padding(8.dp)
                        ) {
                            Text(
                                text = tileTitle,
                                color = Color.White,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.ExtraBold,
                                lineHeight = 13.sp,
                                modifier = Modifier.align(Alignment.TopStart)
                            )
                            Row(
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(Color.White)
                                    .padding(horizontal = 4.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("↗", color = accentColor, fontSize = 8.sp, fontWeight = FontWeight.Bold)
                                Spacer(modifier = Modifier.width(2.dp))
                                Text(
                                    text = "Éxitos en pódcasts",
                                    color = accentColor,
                                    fontSize = 6.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }

                        Spacer(modifier = Modifier.width(16.dp))

                        Column {
                            Text(
                                text = country,
                                color = Color.White,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = chartTitle,
                                color = Color.White,
                                fontSize = 26.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))
                    Text(
                        text = chartSubtitle,
                        color = Color(0xFFB3B3B3),
                        fontSize = 13.sp
                    )
                }
            }

            if (isLoading) {
                item(key = "loading") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 48.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(color = Color(0xFF1ED760))
                    }
                }
            } else {
                itemsIndexed(entries, key = { index, item -> "chart_${index}_${item.spotifyUri}" }) { _, entry ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onEntryClick(entry) }
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier.width(34.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = "${entry.rank}",
                                color = Color.White,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold
                            )
                            when (entry.movement) {
                                SpotifyRankMovement.UP -> Icon(
                                    Icons.Rounded.ArrowDropUp,
                                    contentDescription = "Sube",
                                    tint = Color(0xFF1ED760),
                                    modifier = Modifier.size(16.dp)
                                )
                                SpotifyRankMovement.DOWN -> Icon(
                                    Icons.Rounded.ArrowDropDown,
                                    contentDescription = "Baja",
                                    tint = Color(0xFFE91E63),
                                    modifier = Modifier.size(16.dp)
                                )
                                SpotifyRankMovement.UNCHANGED -> Text(
                                    text = "•",
                                    color = Color.Gray,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }

                        Spacer(modifier = Modifier.width(8.dp))

                        val cacheId = entry.resolvedYtBrowseId.ifBlank { entry.spotifyUri }
                        val imageRequest = remember(cacheId, entry.thumbnailUrl) {
                            podcastCoverRequest(context, cacheId, entry.thumbnailUrl)
                        }
                        Box(
                            modifier = Modifier
                                .size(54.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(Color(0xFF2A2A2A)),
                            contentAlignment = Alignment.Center
                        ) {
                            if (entry.thumbnailUrl.isNotBlank()) {
                                AsyncImage(
                                    model = imageRequest,
                                    contentDescription = entry.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Icon(Icons.Rounded.Mic, contentDescription = null, tint = Color.Gray)
                            }
                        }

                        Spacer(modifier = Modifier.width(14.dp))

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = entry.title,
                                color = Color.White,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = entry.publisher.ifBlank { "Podcast" },
                                color = Color(0xFFB3B3B3),
                                fontSize = 13.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun PodcastNewScreen(
    onBackClick: () -> Unit,
    onPodcastClick: (String) -> Unit,
    onSongClick: (List<SearchResult>, Int) -> Unit = { _, _ -> }
) {
    val context = LocalContext.current
    var freshPodcasts by remember { mutableStateOf<List<PodcastResult>>(emptyList()) }
    var newEpisodes by remember { mutableStateOf<List<FeedEpisode>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }

    LaunchedEffect(Unit) {
        isLoading = true
        coroutineScope {
            val freshDef = async { PodcastSearchCache.searchArgentina("nuevos podcasts lanzamientos argentina", "nuevos") }
            val epsQueryDef = async { PodcastSearchCache.searchArgentina("estrenos podcast argentina", "estrenos") }
            var fresh = freshDef.await()
            val epsList = epsQueryDef.await()
            if (fresh.isEmpty()) fresh = epsList
            freshPodcasts = fresh

            val eps = mutableListOf<FeedEpisode>()
            for (p in (fresh + epsList).distinctBy { it.browseId }.take(8)) {
                try {
                    val details = YTMusicApi.getPodcastChannelDetails(p.browseId)
                    val ep = details?.episodes?.firstOrNull()
                    if (ep != null) {
                        eps.add(
                            FeedEpisode(
                                podcastBrowseId = p.browseId,
                                podcastTitle = p.title,
                                podcastThumbnail = p.thumbnail,
                                episode = ep,
                                approxPublishedAtMs = null
                            )
                        )
                    }
                } catch (e: Exception) { }
            }
            newEpisodes = eps
        }
        isLoading = false
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF121212))
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(240.dp)
                .background(
                    Brush.verticalGradient(listOf(Color(0xFF00796B), Color(0xFF121212)))
                )
        )

        LazyColumn(
            contentPadding = PaddingValues(bottom = 140.dp),
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
        ) {
            item(key = "top_bar") {
                PodcastTopBar(title = "Nuevos Podcasts", onBackClick = onBackClick)
            }

            item(key = "header_title") {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    Text(
                        text = "Nuevos Podcasts",
                        color = Color.White,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Lanzamientos recientes y programas frescos para ti",
                        color = Color(0xFFB3B3B3),
                        fontSize = 13.sp
                    )
                }
            }

            item(key = "frescos_header") {
                Text(
                    text = "Frescos: podcasts para descubrir",
                    color = Color.White,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 8.dp)
                )
            }

            item(key = "frescos_row") {
                if (isLoading && freshPodcasts.isEmpty()) {
                    Box(modifier = Modifier.fillMaxWidth().height(140.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = Color(0xFF1ED760))
                    }
                } else {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        itemsIndexed(
                            items = freshPodcasts,
                            key = { idx, p -> "fresh_${idx}_${p.browseId}" }
                        ) { _, podcast ->
                            PodcastCarouselCard(podcast = podcast, onClick = { onPodcastClick(podcast.browseId) })
                        }
                    }
                }
            }

            item(key = "new_eps_header") {
                Text(
                    text = "Nuevos episodios",
                    color = Color.White,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 8.dp)
                )
            }

            if (isLoading && newEpisodes.isEmpty()) {
                item(key = "eps_loading") {
                    Box(modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = Color(0xFF1ED760))
                    }
                }
            } else {
                itemsIndexed(
                    items = newEpisodes,
                    key = { idx, item -> "new_ep_${idx}_${item.podcastBrowseId}_${item.episode.videoId}" }
                ) { _, item ->
                    val ep = item.episode
                    val thumb = ep.thumbnail.ifBlank { item.podcastThumbnail }
                    val imageRequest = remember(item.podcastBrowseId, thumb) {
                        podcastCoverRequest(context, item.podcastBrowseId, thumb)
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSongClick(listOf(item.asSearchResult()), 0) }
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(60.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color(0xFF2A2A2A)),
                            contentAlignment = Alignment.Center
                        ) {
                            if (thumb.isNotBlank()) {
                                AsyncImage(
                                    model = imageRequest,
                                    contentDescription = ep.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Icon(Icons.Rounded.Mic, contentDescription = null, tint = Color.Gray)
                            }
                        }

                        Spacer(modifier = Modifier.width(12.dp))

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = item.podcastTitle,
                                color = Color(0xFF1ED760),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.clickable { onPodcastClick(item.podcastBrowseId) }
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = ep.title,
                                color = Color.White,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            val durDate = listOfNotNull(
                                ep.publishedText?.takeIf { it.isNotBlank() },
                                ep.durationText?.takeIf { it.isNotBlank() }
                            ).joinToString(" • ")
                            if (durDate.isNotBlank()) {
                                Text(
                                    text = durDate,
                                    color = Color(0xFFB3B3B3),
                                    fontSize = 11.sp,
                                    maxLines = 1
                                )
                            }
                        }

                        IconButton(onClick = { onSongClick(listOf(item.asSearchResult()), 0) }) {
                            Icon(
                                Icons.Rounded.PlayArrow,
                                contentDescription = "Reproducir",
                                tint = Color(0xFF1ED760),
                                modifier = Modifier.size(28.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun PodcastCategoriesScreen(
    onBackClick: () -> Unit,
    onCategoryClick: (String, String) -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF121212))
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(220.dp)
                .background(
                    Brush.verticalGradient(listOf(Color(0xFF5B3A8C), Color(0xFF121212)))
                )
        )

        LazyColumn(
            contentPadding = PaddingValues(bottom = 140.dp),
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
        ) {
            item(key = "top_bar") { PodcastTopBar(title = "", onBackClick = onBackClick) }

            item(key = "title") {
                Text(
                    text = "Ver todas las categorías",
                    color = Color.White,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                )
            }

            PODCAST_CATEGORY_GROUPS.forEach { group ->
                item(key = "group_${group.title}") {
                    Text(
                        text = group.title,
                        color = Color.White,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(
                            start = 16.dp, end = 16.dp, top = 20.dp, bottom = 4.dp
                        )
                    )
                }
                itemsIndexed(
                    items = group.categories,
                    key = { idx, cat -> "grp_${group.title}_${idx}_${cat.title}" }
                ) { _, category ->
                    Text(
                        text = category.title,
                        color = Color.White,
                        fontSize = 16.sp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onCategoryClick(category.title, category.query) }
                            .padding(horizontal = 16.dp, vertical = 14.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun PodcastTopicScreen(
    title: String,
    query: String,
    onBackClick: () -> Unit,
    onPodcastClick: (String) -> Unit
) {
    var results by remember(query) { mutableStateOf<List<PodcastResult>>(emptyList()) }
    var isLoading by remember(query) { mutableStateOf(true) }
    val categoryColor = remember(title) { Color(podcastCategoryColor(title)) }

    // Las categorías (título distinto de la consulta) muestran solo podcasts argentinos.
    // Una búsqueda escrita a mano por la persona (título == consulta) sigue siendo global.
    val argentinaOnly = remember(title, query) { !title.equals(query, ignoreCase = true) }

    LaunchedEffect(query) {
        isLoading = true
        var found = PodcastSearchCache.search(query)
        if (argentinaOnly) {
            found = ArgentinaPodcastFilter.only(found, "tema:$title")
            if (found.size < 8) {
                val extra = PodcastSearchCache.searchArgentina("$title Argentina", "tema-extra:$title")
                found = (found + extra).distinctBy { it.browseId }
            }
        }
        results = found
        isLoading = false
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF121212))
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(260.dp)
                .background(
                    Brush.verticalGradient(listOf(categoryColor, Color(0xFF121212)))
                )
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
        ) {
            PodcastTopBar(title = title, onBackClick = onBackClick)

            when {
                isLoading -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = Color(0xFF1ED760))
                    }
                }

                results.isEmpty() -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 32.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (argentinaOnly) {
                                "Todavía no encontramos podcasts argentinos para \"$title\". Prueba con otro tema."
                            } else {
                                "No se encontraron podcasts para \"$title\". Prueba con otro tema."
                            },
                            color = Color.Gray,
                            fontSize = 14.sp
                        )
                    }
                }

                else -> {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(3),
                        contentPadding = PaddingValues(
                            start = 16.dp, end = 16.dp, top = 16.dp, bottom = 140.dp
                        ),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        itemsIndexed(
                            items = results,
                            key = { idx, p -> "topic_${idx}_${p.browseId}" }
                        ) { _, podcast ->
                            PodcastGridCard(
                                podcast = podcast,
                                onClick = { onPodcastClick(podcast.browseId) }
                            )
                        }
                    }
                }
            }
        }
    }
}

// ============================================================================
// 7. HUB DE "AUDIOLIBROS" ESTILO SPOTIFY CON CARPETAS NAVEGABLES
// ============================================================================

private data class AudiobookCategoryTileData(
    val title: String,
    val query: String,
    val secondaryQuery: String,
    val colorArgb: Long
)

private val AUDIOBOOK_CATEGORIES = listOf(
    AudiobookCategoryTileData(
        "Biografía y memoria",
        "audiolibro biografia memorias historia real español",
        "biografias famosas audiolibro completo español",
        0xFF006450L
    ),
    AudiobookCategoryTileData(
        "Ficción y literatura",
        "audiolibro ficcion literatura clasica novela español",
        "novelas literarias audiolibro completo voz humana",
        0xFF283EA3L
    ),
    AudiobookCategoryTileData(
        "Niños y familia",
        "audiolibro cuentos infantiles clasicos español",
        "historias para niños audiolibro completo español",
        0xFF7D4B94L
    ),
    AudiobookCategoryTileData(
        "LGBTQ+",
        "audiolibro novela contemporanea diversidad español",
        "literatura moderna audiolibro español",
        0xFF148A08L
    ),
    AudiobookCategoryTileData(
        "Misterio y thriller",
        "audiolibro misterio thriller policial suspenso español",
        "novela negra detectives audiolibro completo español",
        0xFFE13300L
    ),
    AudiobookCategoryTileData(
        "No ficción",
        "audiolibro no ficcion ensayo divulgacion español",
        "libros historia ciencia sociedad audiolibro español",
        0xFF1E8E5AL
    ),
    AudiobookCategoryTileData(
        "Relaciones y crianza",
        "audiolibro psicologia relaciones familia crianza español",
        "inteligencia emocional pareja audiolibro español",
        0xFF7358FFL
    ),
    AudiobookCategoryTileData(
        "Romance",
        "audiolibro romance novela romantica español",
        "historias de amor audiolibro completo español",
        0xFFE8115BL
    ),
    AudiobookCategoryTileData(
        "Ciencia ficción y fantasía",
        "audiolibro ciencia ficcion fantasia epica español",
        "mundos fantasticos futuro audiolibro completo español",
        0xFF1E3264L
    ),
    AudiobookCategoryTileData(
        "Autoayuda",
        "audiolibro desarrollo personal autoayuda superacion español",
        "habitos exito crecimiento personal audiolibro español",
        0xFF0D73ECL
    ),
    AudiobookCategoryTileData(
        "Adolescentes y adultos jóvenes",
        "audiolibro juvenil fantasia aventura español",
        "novelas juveniles exitos audiolibro español",
        0xFF503750L
    ),
    AudiobookCategoryTileData(
        "Historia",
        "audiolibro historia universal argentina latinoamerica español",
        "grandes civilizaciones biografias historicas audiolibro",
        0xFF27856AL
    ),
    AudiobookCategoryTileData(
        "Negocios y finanzas",
        "audiolibro finanzas personales negocios emprendimiento español",
        "economia inversiones liderazgo audiolibro completo",
        0xFF8F3FBFL
    ),
    AudiobookCategoryTileData(
        "Terror y suspenso",
        "audiolibro terror horror relatos nocturnos español",
        "cuentos de terror clasicos audiolibro voz humana",
        0xFF8C1D40L
    ),
    AudiobookCategoryTileData(
        "Filosofía y psicología",
        "audiolibro filosofia estoicismo psicologia mente español",
        "pensadores clasicos psicologia profunda audiolibro",
        0xFF3E50B4L
    ),
    AudiobookCategoryTileData(
        "Clásicos universales",
        "audiolibro clasicos literatura universal español",
        "borges cortazar garcia marquez cervantes audiolibro",
        0xFF6D4C41L
    )
)

private data class FeaturedAudiobookPreview(
    val title: String,
    val authorAndMeta: String,
    val synopsis: String,
    val cardColor: Long,
    val searchQuery: String
)

private val FEATURED_AUDIOBOOK_PREVIEWS = listOf(
    FeaturedAudiobookPreview(
        title = "Protocolo rebelde: Los diarios de Matabot",
        authorAndMeta = "Martha Wells • 11 may • 3 h 48 min",
        synopsis = "Protocolo rebelde es el tercer libro de la saga de Martha Wells que se ha convertido en superventas.",
        cardColor = 0xFF332940L,
        searchQuery = "audiolibro ciencia ficcion completo español"
    ),
    FeaturedAudiobookPreview(
        title = "La casa de los espíritus",
        authorAndMeta = "Isabel Allende • 29 oct • 17 h 7 min",
        synopsis = "La primera novela de Isabel Allende narra la saga de una poderosa familia de terratenientes latinoamericanos.",
        cardColor = 0xFF2A3B4CL,
        searchQuery = "la casa de los espiritus isabel allende audiolibro"
    ),
    FeaturedAudiobookPreview(
        title = "El Monje Que Vendió Su Ferrari",
        authorAndMeta = "Robin S. Sharma • 8 h 15 min",
        synopsis = "Una fábula espiritual sobre alcanzar tus sueños y descubrir tu destino con sabiduría y equilibrio.",
        cardColor = 0xFF4A2535L,
        searchQuery = "el monje que vendio su ferrari audiolibro completo"
    ),
    FeaturedAudiobookPreview(
        title = "Messi Es un Perro: Y Otros Cuentos de Fútbol",
        authorAndMeta = "Hernán Casciari • 4 h 12 min",
        synopsis = "Relatos inolvidables narrados por Hernán Casciari sobre la pasión, la infancia y la épica del fútbol argentino.",
        cardColor = 0xFF1E3F35L,
        searchQuery = "hernan casciari messi es un perro cuentos"
    )
)

private object AudiobookCatalogCache {
    val map = ConcurrentHashMap<String, List<SearchResult>>()
}

@Composable
fun AudiobooksHomeScreen(
    onBackClick: () -> Unit,
    onSongClick: (List<SearchResult>, Int) -> Unit,
    onCategoryClick: (String, String) -> Unit = { _, _ -> }
) {
    var popularBooks by remember { mutableStateOf<List<SearchResult>>(emptyList()) }
    var screenBooks by remember { mutableStateOf<List<SearchResult>>(emptyList()) }
    var musicBioBooks by remember { mutableStateOf<List<SearchResult>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }
    var showAllGenres by rememberSaveable { mutableStateOf(false) }

    // Categoría abierta actualmente (-1 = pantalla principal de Audiolibros)
    var selectedCategoryIndex by rememberSaveable { mutableIntStateOf(-1) }
    val selectedCategory = AUDIOBOOK_CATEGORIES.getOrNull(selectedCategoryIndex)

    val scope = rememberCoroutineScope()

    BackHandler(enabled = selectedCategory != null) {
        selectedCategoryIndex = -1
    }

    LaunchedEffect(Unit) {
        isLoading = true
        coroutineScope {
            val popDef = async(Dispatchers.IO) {
                try { YTMusicApi.searchSongs("audiolibro completo español voz humana") } catch (e: Exception) { emptyList() }
            }
            val scrDef = async(Dispatchers.IO) {
                try { YTMusicApi.searchSongs("audiolibro novelas famosas español") } catch (e: Exception) { emptyList() }
            }
            val bioDef = async(Dispatchers.IO) {
                try { YTMusicApi.searchSongs("audiolibro biografia musica historia español") } catch (e: Exception) { emptyList() }
            }
            popularBooks = popDef.await()
            screenBooks = scrDef.await()
            musicBioBooks = bioDef.await()
        }
        isLoading = false
    }

    // Si el usuario tocó una carpeta (ej. "Biografía y memoria"), abrimos la pantalla de esa categoría
    // con toda la variedad de audiolibros para explorar y elegir.
    if (selectedCategory != null) {
        AudiobookCategoryDetailView(
            category = selectedCategory,
            onBackClick = { selectedCategoryIndex = -1 },
            onSongClick = onSongClick
        )
        return
    }

    val coverPool = remember(popularBooks, screenBooks, musicBioBooks) {
        (popularBooks + screenBooks + musicBioBooks).mapNotNull { it.thumbnail.takeIf { u -> u.isNotBlank() } }.distinct()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF121212))
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(280.dp)
                .background(
                    Brush.verticalGradient(listOf(Color(0xFF1E3264), Color(0xFF121212)))
                )
        )

        LazyColumn(
            contentPadding = PaddingValues(bottom = 140.dp),
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
        ) {
            item(key = "ab_top_bar") {
                PodcastTopBar(title = "Audiolibros", onBackClick = onBackClick, showShare = true)
            }

            item(key = "ab_trending_header") {
                Text(
                    text = "Lanzamientos nuevos y en tendencia",
                    color = Color.White,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 10.dp)
                )
            }

            item(key = "ab_trending_row") {
                if (isLoading && popularBooks.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(170.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(color = Color(0xFF1ED760))
                    }
                } else {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        itemsIndexed(
                            items = popularBooks.take(10),
                            key = { idx, b -> "ab_pop_${idx}_${b.videoId}" }
                        ) { index, book ->
                            AudiobookSquareCard(
                                book = book,
                                onClick = { onSongClick(popularBooks, index) }
                            )
                        }
                    }
                }
            }

            item(key = "ab_explore_header") {
                Text(
                    text = "Explora más",
                    color = Color.White,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 8.dp)
                )
            }

            val visibleCategories = if (showAllGenres) AUDIOBOOK_CATEGORIES else AUDIOBOOK_CATEGORIES.take(12)
            val catRows = visibleCategories.chunked(2)
            itemsIndexed(catRows, key = { rIdx, _ -> "ab_cat_row_$rIdx" }) { rIdx, pair ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    pair.forEachIndexed { cIdx, cat ->
                        val flatIdx = rIdx * 2 + cIdx
                        val thumb = if (coverPool.isNotEmpty()) coverPool[flatIdx % coverPool.size] else ""
                        PodcastCategoryTile(
                            category = PodcastTopic(cat.title, cat.query, cat.colorArgb),
                            coverUrl = thumb,
                            onClick = {
                                // Abre la carpeta de la categoría para ver toda la variedad disponible
                                selectedCategoryIndex = AUDIOBOOK_CATEGORIES.indexOf(cat)
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (pair.size == 1) Spacer(modifier = Modifier.weight(1f))
                }
            }

            item(key = "ab_all_genres_btn") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .border(1.dp, Color(0xFF727272), RoundedCornerShape(50))
                            .clickable { showAllGenres = !showAllGenres }
                            .padding(horizontal = 24.dp, vertical = 10.dp)
                    ) {
                        Text(
                            text = if (showAllGenres) "Ver menos géneros" else "Explorar todos los géneros",
                            color = Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            if (screenBooks.isNotEmpty()) {
                item(key = "ab_screen_header") {
                    Text(
                        text = "Escúchalo antes de verlo",
                        color = Color.White,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 10.dp)
                    )
                }
                item(key = "ab_screen_row") {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        itemsIndexed(
                            items = screenBooks.take(10),
                            key = { idx, b -> "ab_scr_${idx}_${b.videoId}" }
                        ) { index, book ->
                            AudiobookSquareCard(
                                book = book,
                                onClick = { onSongClick(screenBooks, index) }
                            )
                        }
                    }
                }
            }

            FEATURED_AUDIOBOOK_PREVIEWS.forEachIndexed { idx, preview ->
                val sampleThumb = if (coverPool.isNotEmpty()) coverPool[idx % coverPool.size] else ""
                item(key = "ab_preview_card_$idx") {
                    AudiobookPreviewFeatureCard(
                        preview = preview,
                        coverUrl = sampleThumb,
                        onPlayClick = {
                            scope.launch {
                                val tracks = withContext(Dispatchers.IO) {
                                    try { YTMusicApi.searchSongs(preview.searchQuery) } catch (e: Exception) { emptyList() }
                                }
                                if (tracks.isNotEmpty()) {
                                    onSongClick(tracks, 0)
                                } else if (popularBooks.isNotEmpty()) {
                                    onSongClick(popularBooks, idx % popularBooks.size)
                                }
                            }
                        }
                    )
                }
            }

            if (musicBioBooks.isNotEmpty()) {
                item(key = "ab_bio_header") {
                    Text(
                        text = "Detrás de la música",
                        color = Color.White,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 10.dp)
                    )
                }
                item(key = "ab_bio_row") {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        itemsIndexed(
                            items = musicBioBooks.take(10),
                            key = { idx, b -> "ab_bio_${idx}_${b.videoId}" }
                        ) { index, book ->
                            AudiobookSquareCard(
                                book = book,
                                onClick = { onSongClick(musicBioBooks, index) }
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Pantalla interna de una categoría de Audiolibros (ej. "Biografía y memoria",
 * "Ficción y literatura", "Misterio y thriller"). Muestra carruseles destacados,
 * buscador dentro del género y la grilla/lista completa de audiolibros para elegir.
 */
@Composable
private fun AudiobookCategoryDetailView(
    category: AudiobookCategoryTileData,
    onBackClick: () -> Unit,
    onSongClick: (List<SearchResult>, Int) -> Unit
) {
    val accentColor = Color(category.colorArgb)
    var featuredList by remember(category.title) {
        mutableStateOf(AudiobookCatalogCache.map["${category.title}_featured"].orEmpty())
    }
    var recommendedList by remember(category.title) {
        mutableStateOf(AudiobookCatalogCache.map["${category.title}_recommended"].orEmpty())
    }
    var fullCatalog by remember(category.title) {
        mutableStateOf(AudiobookCatalogCache.map["${category.title}_all"].orEmpty())
    }
    var isLoading by remember(category.title) { mutableStateOf(fullCatalog.isEmpty()) }

    var filterQuery by rememberSaveable(category.title) { mutableStateOf("") }
    var customSearchResults by remember { mutableStateOf<List<SearchResult>>(emptyList()) }
    var isSearchingCustom by remember { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current

    LaunchedEffect(category.title) {
        if (fullCatalog.isNotEmpty()) {
            isLoading = false
            return@LaunchedEffect
        }
        isLoading = true
        try {
            coroutineScope {
                val q1Def = async(Dispatchers.IO) {
                    try { YTMusicApi.searchSongs(category.query) } catch (e: Exception) { emptyList() }
                }
                val q2Def = async(Dispatchers.IO) {
                    try { YTMusicApi.searchSongs(category.secondaryQuery) } catch (e: Exception) { emptyList() }
                }
                val q3Def = async(Dispatchers.IO) {
                    try { YTMusicApi.searchSongs("audiolibros ${category.title} español completo") } catch (e: Exception) { emptyList() }
                }
                val r1 = q1Def.await()
                val r2 = q2Def.await()
                val r3 = q3Def.await()

                val combined = (r1 + r2 + r3)
                    .filter { it.videoId.isNotBlank() }
                    .distinctBy { it.videoId }

                featuredList = r1.ifEmpty { combined.take(10) }
                recommendedList = r2.filter { item -> featuredList.none { it.videoId == item.videoId } }
                    .ifEmpty { combined.drop(6).take(10) }
                fullCatalog = combined

                if (combined.isNotEmpty()) {
                    AudiobookCatalogCache.map["${category.title}_featured"] = featuredList
                    AudiobookCatalogCache.map["${category.title}_recommended"] = recommendedList
                    AudiobookCatalogCache.map["${category.title}_all"] = fullCatalog
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            e.printStackTrace()
        } finally {
            isLoading = false
        }
    }

    LaunchedEffect(filterQuery, category.title) {
        val trimmed = filterQuery.trim()
        if (trimmed.isBlank()) {
            customSearchResults = emptyList()
            isSearchingCustom = false
            return@LaunchedEffect
        }
        isSearchingCustom = true
        delay(350)
        try {
            val found = withContext(Dispatchers.IO) {
                YTMusicApi.searchSongs("audiolibro $trimmed ${category.title} español")
                    .ifEmpty { YTMusicApi.searchSongs("audiolibro $trimmed español") }
            }
            customSearchResults = found.distinctBy { it.videoId }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            customSearchResults = emptyList()
        } finally {
            isSearchingCustom = false
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF121212))
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(260.dp)
                .background(
                    Brush.verticalGradient(listOf(accentColor, Color(0xFF121212)))
                )
        )

        LazyColumn(
            contentPadding = PaddingValues(bottom = 140.dp),
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
        ) {
            // Barra superior con botón volver
            item(key = "cat_top_bar") {
                PodcastTopBar(
                    title = category.title,
                    onBackClick = onBackClick,
                    showShare = true
                )
            }

            // Cabecera de la categoría
            item(key = "cat_hero_header") {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    Text(
                        text = "Audiolibros",
                        color = Color.White.copy(alpha = 0.85f),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = category.title,
                        color = Color.White,
                        fontSize = 28.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Explora toda la colección de ${category.title.lowercase()} y elige cuál escuchar",
                        color = Color(0xFFD0D0D0),
                        fontSize = 13.sp
                    )
                }
            }

            // Buscador interno dentro de la categoría
            item(key = "cat_search_bar") {
                OutlinedTextField(
                    value = filterQuery,
                    onValueChange = { filterQuery = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    placeholder = {
                        Text(
                            text = "Buscar en ${category.title}...",
                            color = Color.Gray,
                            fontSize = 14.sp
                        )
                    },
                    singleLine = true,
                    leadingIcon = {
                        Icon(Icons.Rounded.Search, contentDescription = null, tint = Color.White)
                    },
                    trailingIcon = {
                        if (filterQuery.isNotEmpty()) {
                            IconButton(onClick = { filterQuery = "" }) {
                                Icon(Icons.Rounded.Clear, contentDescription = "Limpiar", tint = Color.White)
                            }
                        }
                    },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        focusedContainerColor = Color(0xFF1E1E1E),
                        unfocusedContainerColor = Color(0xFF1E1E1E),
                        focusedBorderColor = Color(0xFF1ED760),
                        unfocusedBorderColor = Color(0xFF3A3A3A),
                        cursorColor = Color(0xFF1ED760)
                    ),
                    shape = RoundedCornerShape(50)
                )
            }

            if (filterQuery.isNotBlank()) {
                if (isSearchingCustom) {
                    item(key = "cat_search_loading") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 48.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(color = Color(0xFF1ED760))
                        }
                    }
                } else if (customSearchResults.isEmpty()) {
                    item(key = "cat_search_empty") {
                        Text(
                            text = "No se encontraron audiolibros para \"$filterQuery\".",
                            color = Color.Gray,
                            fontSize = 14.sp,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 32.dp)
                        )
                    }
                } else {
                    item(key = "cat_search_results_title") {
                        Text(
                            text = "Resultados en ${category.title}",
                            color = Color.White,
                            fontSize = 19.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                        )
                    }
                    itemsIndexed(
                        items = customSearchResults,
                        key = { idx, b -> "cat_sr_${idx}_${b.videoId}" }
                    ) { idx, book ->
                        AudiobookCatalogRow(
                            book = book,
                            onClick = { onSongClick(customSearchResults, idx) }
                        )
                    }
                }
            } else if (isLoading) {
                item(key = "cat_loading") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 56.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(color = Color(0xFF1ED760))
                    }
                }
            } else {
                // 1. Carrusel: Más populares en la categoría
                if (featuredList.isNotEmpty()) {
                    item(key = "cat_feat_header") {
                        Text(
                            text = "Populares en ${category.title}",
                            color = Color.White,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 10.dp)
                        )
                    }
                    item(key = "cat_feat_row") {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            itemsIndexed(
                                items = featuredList,
                                key = { idx, b -> "cat_feat_${idx}_${b.videoId}" }
                            ) { idx, book ->
                                AudiobookSquareCard(
                                    book = book,
                                    onClick = { onSongClick(featuredList, idx) }
                                )
                            }
                        }
                    }
                }

                // 2. Carrusel: Recomendados y obras completas
                if (recommendedList.isNotEmpty()) {
                    item(key = "cat_rec_header") {
                        Text(
                            text = "Obras destacadas y recomendadas",
                            color = Color.White,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 22.dp, bottom = 10.dp)
                        )
                    }
                    item(key = "cat_rec_row") {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            itemsIndexed(
                                items = recommendedList,
                                key = { idx, b -> "cat_rec_${idx}_${b.videoId}" }
                            ) { idx, book ->
                                AudiobookSquareCard(
                                    book = book,
                                    onClick = { onSongClick(recommendedList, idx) }
                                )
                            }
                        }
                    }
                }

                // 3. Grilla de 2 columnas + catálogo completo para explorar toda la variedad
                if (fullCatalog.isNotEmpty()) {
                    item(key = "cat_all_header") {
                        Text(
                            text = "Todos los audiolibros (${fullCatalog.size})",
                            color = Color.White,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 8.dp)
                        )
                    }

                    itemsIndexed(
                        items = fullCatalog,
                        key = { idx, b -> "cat_all_${idx}_${b.videoId}" }
                    ) { idx, book ->
                        AudiobookCatalogRow(
                            book = book,
                            onClick = { onSongClick(fullCatalog, idx) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AudiobookCatalogRow(
    book: SearchResult,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(68.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(Color(0xFF282828)),
            contentAlignment = Alignment.Center
        ) {
            if (book.thumbnail.isNotBlank()) {
                AsyncImage(
                    model = book.thumbnail,
                    contentDescription = book.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Icon(
                    Icons.Rounded.Headphones,
                    contentDescription = null,
                    tint = Color.Gray,
                    modifier = Modifier.size(30.dp)
                )
            }
        }

        Spacer(modifier = Modifier.width(14.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = book.title,
                color = Color.White,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = book.artist.ifBlank { "Audiolibro en español" },
                color = Color(0xFFB3B3B3),
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (book.durationText.isNotBlank()) {
                Spacer(modifier = Modifier.height(2.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Rounded.Headphones,
                        contentDescription = null,
                        tint = Color(0xFF1ED760),
                        modifier = Modifier.size(13.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = book.durationText,
                        color = Color(0xFF1ED760),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        Spacer(modifier = Modifier.width(8.dp))

        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(Color(0xFF1ED760))
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Rounded.PlayArrow,
                contentDescription = "Escuchar audiolibro",
                tint = Color.Black,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

@Composable
private fun AudiobookSquareCard(
    book: SearchResult,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .width(156.dp)
            .clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier
                .size(156.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(Color(0xFF282828)),
            contentAlignment = Alignment.Center
        ) {
            if (book.thumbnail.isNotBlank()) {
                AsyncImage(
                    model = book.thumbnail,
                    contentDescription = book.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Icon(
                    Icons.Rounded.Headphones,
                    contentDescription = null,
                    tint = Color.Gray,
                    modifier = Modifier.size(48.dp)
                )
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = book.title,
            color = Color.White,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = book.artist.ifBlank { "Audiolibro" },
            color = Color(0xFFB3B3B3),
            fontSize = 12.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun AudiobookPreviewFeatureCard(
    preview: FeaturedAudiobookPreview,
    coverUrl: String,
    onPlayClick: () -> Unit
) {
    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
        Text(
            text = "Lanzamientos nuevos y en tendencia",
            color = Color.White,
            fontSize = 19.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(bottom = 10.dp)
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(Color(preview.cardColor))
                .clickable(onClick = onPlayClick)
                .padding(16.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(76.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0xFF1E1E1E)),
                    contentAlignment = Alignment.Center
                ) {
                    if (coverUrl.isNotBlank()) {
                        AsyncImage(
                            model = coverUrl,
                            contentDescription = preview.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Icon(Icons.Rounded.Headphones, contentDescription = null, tint = Color.White)
                    }
                }
                Spacer(modifier = Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = preview.title,
                        color = Color.White,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = preview.authorAndMeta,
                        color = Color(0xFFD0D0D0),
                        fontSize = 12.sp,
                        maxLines = 2
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = preview.synopsis,
                color = Color(0xFFE0E0E0),
                fontSize = 13.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.height(14.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color.Black.copy(alpha = 0.28f))
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Rounded.Headphones,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Avance del audiolibro",
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                }

                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(Color.White)
                        .clickable(onClick = onPlayClick),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Rounded.PlayArrow,
                        contentDescription = "Reproducir",
                        tint = Color.Black,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
        }
    }
}

private data class LiveConcertEvent(
    val artist: String,
    val venue: String,
    val monthShort: String,
    val dayNumber: String,
    val genre: String,
    val imageUrl: String = ""
)

private data class LiveVenueData(
    val name: String,
    val artistsSummary: String,
    val city: String,
    val imageUrl: String = ""
)

private val INITIAL_TUCUMAN_EVENTS = listOf(
    LiveConcertEvent("Alex Ubago", "Mercedes Sosa Theater, San Miguel de Tucumán", "nov", "10", "pop"),
    LiveConcertEvent("Bersuit Vergarabat", "Mercedes Sosa Theater, San Miguel de Tucumán", "nov", "27", "rock"),
    LiveConcertEvent("Eugenia Quevedo", "Bella Vista, San Miguel de Tucumán", "oct", "31", "latina"),
    LiveConcertEvent("Sergio Dalma", "Mercedes Sosa Theater, San Miguel de Tucumán", "nov", "6", "pop"),
    LiveConcertEvent("Pequeño Pez", "Teatro Juan Bautista Alberdi, San Miguel de Tucumán", "nov", "8", "folklore"),
    LiveConcertEvent("Silvestre y La Naranja", "Club All Boys, San Miguel de Tucumán", "nov", "14", "indie"),
    LiveConcertEvent("ACRU", "La Gesta Cultural, San Miguel de Tucumán", "oct", "31", "hip hop"),
    LiveConcertEvent("Grupo Grace", "Tucumán, Argentina, San Miguel de Tucumán", "oct", "26", "música cristiana"),
    LiveConcertEvent("Q' Lokura", "Club Central Córdoba, San Miguel de Tucumán", "oct", "23", "latina")
)

private val INITIAL_VENUES = listOf(
    LiveVenueData("Mercedes Sosa Theater", "Alex Ubago, Bersuit Vergarabat, Sergio Dalma y más", "San Miguel de Tucumán"),
    LiveVenueData("Diva Night Club", "enzocerobulto, DJ sets en vivo", "San Miguel de Tucumán"),
    LiveVenueData("Teatro Juan Bautista Alberdi", "Pequeño Pez, Conciertos sinfónicos y acústicos", "San Miguel de Tucumán"),
    LiveVenueData("La Gesta Cultural", "ACRU, Ciclos indie y cultura urbana", "San Miguel de Tucumán"),
    LiveVenueData("Club All Boys", "Silvestre y La Naranja, Festivales en vivo", "San Miguel de Tucumán")
)

private val LIVE_EVENT_GENRES = listOf(
    "banda sonora", "blues", "humor", "country", "edm",
    "electrónica", "folk", "hip hop", "indie", "jazz",
    "metal", "clásica", "música cristiana", "latina",
    "spoken word", "pop", "punk", "r&b", "reggae",
    "rock", "soul"
)

private val ARGENTINA_CITIES = listOf(
    "San Miguel de Tucumán",
    "Buenos Aires",
    "Córdoba",
    "Rosario",
    "Mendoza",
    "Salta",
    "San Salvador de Jujuy",
    "La Plata",
    "Mar del Plata"
)

@Composable
fun LiveEventsHomeScreen(
    onBackClick: () -> Unit,
    onArtistClick: (String) -> Unit,
    onSongClick: (List<SearchResult>, Int) -> Unit
) {
    var selectedCity by rememberSaveable { mutableStateOf("San Miguel de Tucumán") }
    var selectedDateLabel by rememberSaveable { mutableStateOf("Todas las fechas") }
    var selectedGenre by rememberSaveable { mutableStateOf("") }

    var showCitySheet by remember { mutableStateOf(false) }
    var showDateSheet by remember { mutableStateOf(false) }
    var showGenreSheet by remember { mutableStateOf(false) }
    var showAllVenuesScreen by rememberSaveable { mutableStateOf(false) }

    var artistThumbs by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    val scope = rememberCoroutineScope()

    BackHandler(enabled = showAllVenuesScreen) {
        showAllVenuesScreen = false
    }

    LaunchedEffect(Unit) {
        val map = mutableMapOf<String, String>()
        for (ev in INITIAL_TUCUMAN_EVENTS) {
            val thumb = withContext(Dispatchers.IO) {
                try {
                    YTMusicApi.searchSongs(ev.artist).firstOrNull { it.thumbnail.isNotBlank() }?.thumbnail
                } catch (e: Exception) {
                    null
                }
            }
            if (!thumb.isNullOrBlank()) {
                map[ev.artist] = thumb
                artistThumbs = map.toMap()
            }
        }
    }

    val filteredEvents = remember(selectedGenre) {
        if (selectedGenre.isBlank()) INITIAL_TUCUMAN_EVENTS
        else INITIAL_TUCUMAN_EVENTS.filter { it.genre.equals(selectedGenre, ignoreCase = true) }
            .ifEmpty { INITIAL_TUCUMAN_EVENTS }
    }

    if (showAllVenuesScreen) {
        LiveVenuesFullScreen(
            venues = INITIAL_VENUES,
            artistThumbs = artistThumbs,
            onBackClick = { showAllVenuesScreen = false },
            onVenueClick = { venue ->
                val firstArtist = venue.artistsSummary.substringBefore(",").trim()
                onArtistClick(firstArtist)
            }
        )
        return
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF121212))
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(270.dp)
                .background(
                    Brush.verticalGradient(listOf(Color(0xFF533369), Color(0xFF121212)))
                )
        )

        LazyColumn(
            contentPadding = PaddingValues(bottom = 140.dp),
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
        ) {
            item(key = "le_top_bar") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onBackClick) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Volver", tint = Color.White)
                    }
                    Spacer(modifier = Modifier.weight(1f))
                    IconButton(onClick = { }) {
                        Icon(Icons.Rounded.DateRange, contentDescription = "Guardados", tint = Color.White)
                    }
                    IconButton(onClick = { }) {
                        Icon(Icons.Rounded.Notifications, contentDescription = "Alertas", tint = Color.White)
                    }
                }
            }

            item(key = "le_header_and_filters") {
                Column(modifier = Modifier.padding(top = 8.dp)) {
                    Text(
                        text = "Eventos en vivo",
                        color = Color.White,
                        fontSize = 28.sp,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        item(key = "pill_city") {
                            LiveFilterPill(
                                text = selectedCity,
                                leadingLocationIcon = true,
                                isActive = true,
                                onClick = { showCitySheet = true }
                            )
                        }
                        item(key = "pill_date") {
                            LiveFilterPill(
                                text = selectedDateLabel,
                                leadingLocationIcon = false,
                                isActive = selectedDateLabel != "Todas las fechas",
                                onClick = { showDateSheet = true }
                            )
                        }
                        item(key = "pill_genre") {
                            LiveFilterPill(
                                text = if (selectedGenre.isBlank()) "Todos los géneros" else selectedGenre,
                                leadingLocationIcon = false,
                                isActive = selectedGenre.isNotBlank(),
                                onClick = { showGenreSheet = true }
                            )
                        }
                    }
                }
            }

            item(key = "le_popular_header") {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 16.dp)) {
                    Text(
                        text = "Lo que es tendencia ahora mismo",
                        color = Color(0xFFB3B3B3),
                        fontSize = 12.sp
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Populares en $selectedCity",
                            color = Color.White,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = "Mostrar todo",
                            color = Color(0xFFB3B3B3),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            item(key = "le_popular_row") {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    itemsIndexed(
                        items = filteredEvents,
                        key = { idx, ev -> "pop_ev_${idx}_${ev.artist}" }
                    ) { _, ev ->
                        LiveConcertCard(
                            event = ev.copy(imageUrl = artistThumbs[ev.artist].orEmpty()),
                            city = selectedCity,
                            onClick = { onArtistClick(ev.artist) }
                        )
                    }
                }
            }

            item(key = "le_venues_header") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, top = 26.dp, bottom = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Lugares de eventos que\ncreemos que te gustarán",
                        color = Color.White,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        lineHeight = 24.sp,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = "Mostrar todo",
                        color = Color(0xFFB3B3B3),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.clickable { showAllVenuesScreen = true }
                    )
                }
            }

            item(key = "le_venues_row") {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    itemsIndexed(
                        items = INITIAL_VENUES,
                        key = { idx, v -> "venue_${idx}_${v.name}" }
                    ) { idx, venue ->
                        val sampleArtist = INITIAL_TUCUMAN_EVENTS.getOrNull(idx)?.artist.orEmpty()
                        val venueThumb = artistThumbs[sampleArtist].orEmpty()
                        VenueGreenCard(
                            venue = venue.copy(imageUrl = venueThumb),
                            onClick = { showAllVenuesScreen = true }
                        )
                    }
                }
            }

            item(key = "le_listen_banner") {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 24.dp)) {
                    Text(
                        text = "Actualizaciones personalizadas para ti todos los mi...",
                        color = Color(0xFFB3B3B3),
                        fontSize = 12.sp
                    )
                    Text(
                        text = "Escúchalo ahora y disfrútalo en vivo",
                        color = Color.White,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFF1E1E1E))
                            .clickable {
                                scope.launch {
                                    val songs = withContext(Dispatchers.IO) {
                                        try { YTMusicApi.searchSongs("Alex Ubago Bersuit Vergarabat en vivo") } catch (e: Exception) { emptyList() }
                                    }
                                    if (songs.isNotEmpty()) onSongClick(songs, 0)
                                }
                            }
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(68.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(
                                    Brush.linearGradient(listOf(Color(0xFF00B4DB), Color(0xFF0083B0)))
                                )
                                .padding(8.dp),
                            contentAlignment = Alignment.BottomStart
                        ) {
                            Text(
                                text = "Concerts\nNear You",
                                color = Color.White,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.ExtraBold,
                                lineHeight = 13.sp
                            )
                        }
                        Spacer(modifier = Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Conciertos cerca de ti",
                                color = Color.White,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "Encuentra artistas que están de gira cerca de ti, para ti.",
                                color = Color(0xFFB3B3B3),
                                fontSize = 12.sp,
                                maxLines = 2
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(Color.White),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = "Play", tint = Color.Black)
                        }
                    }
                }
            }

            item(key = "le_all_events_header") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Todos los eventos",
                        color = Color.White,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Mostrar todo",
                        color = Color(0xFFB3B3B3),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            item(key = "le_all_events_row") {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    itemsIndexed(
                        items = filteredEvents.reversed(),
                        key = { idx, ev -> "all_ev_${idx}_${ev.artist}" }
                    ) { _, ev ->
                        LiveConcertCard(
                            event = ev.copy(imageUrl = artistThumbs[ev.artist].orEmpty()),
                            city = selectedCity,
                            onClick = { onArtistClick(ev.artist) }
                        )
                    }
                }
            }
        }
    }

    if (showCitySheet) {
        CityPickerBottomSheet(
            selectedCity = selectedCity,
            onSelectCity = {
                selectedCity = it
                showCitySheet = false
            },
            onDismiss = { showCitySheet = false }
        )
    }

    if (showDateSheet) {
        DatesCalendarBottomSheet(
            currentSelection = selectedDateLabel,
            onApplyDate = { label ->
                selectedDateLabel = label
                showDateSheet = false
            },
            onClear = {
                selectedDateLabel = "Todas las fechas"
                showDateSheet = false
            },
            onDismiss = { showDateSheet = false }
        )
    }

    if (showGenreSheet) {
        GenresFilterBottomSheet(
            selectedGenre = selectedGenre,
            onApplyGenre = { genre ->
                selectedGenre = genre
                showGenreSheet = false
            },
            onClear = {
                selectedGenre = ""
                showGenreSheet = false
            },
            onDismiss = { showGenreSheet = false }
        )
    }
}

@Composable
private fun LiveFilterPill(
    text: String,
    leadingLocationIcon: Boolean,
    isActive: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .border(
                width = 1.dp,
                color = if (isActive) Color.White else Color(0xFF727272),
                shape = RoundedCornerShape(50)
            )
            .background(Color.Black.copy(alpha = 0.25f))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (leadingLocationIcon) {
            Icon(
                imageVector = Icons.Rounded.LocationOn,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(15.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
        }
        Text(
            text = text,
            color = Color.White,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun LiveConcertCard(
    event: LiveConcertEvent,
    city: String,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .width(152.dp)
            .clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier
                .size(152.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(Color(0xFF282828))
        ) {
            if (event.imageUrl.isNotBlank()) {
                AsyncImage(
                    model = event.imageUrl,
                    contentDescription = event.artist,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.MusicNote,
                    contentDescription = null,
                    tint = Color.Gray,
                    modifier = Modifier
                        .size(48.dp)
                        .align(Alignment.Center)
                )
            }

            Column(
                modifier = Modifier
                    .padding(8.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(0xDD121212))
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = event.monthShort,
                    color = Color.White,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = event.dayNumber,
                    color = Color.White,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = event.artist,
            color = Color.White,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = event.venue.replace("San Miguel de Tucumán", city),
            color = Color(0xFFB3B3B3),
            fontSize = 12.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun VenueGreenCard(
    venue: LiveVenueData,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .width(152.dp)
            .clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(8.dp))
                .background(Color(0xFF1ED760))
                .padding(10.dp)
        ) {
            Text(
                text = "VENUE",
                color = Color.Black,
                fontSize = 11.sp,
                fontWeight = FontWeight.ExtraBold,
                modifier = Modifier.align(Alignment.TopStart)
            )

            Box(
                modifier = Modifier
                    .size(92.dp)
                    .clip(CircleShape)
                    .background(Color.White)
                    .align(Alignment.Center),
                contentAlignment = Alignment.Center
            ) {
                if (venue.imageUrl.isNotBlank()) {
                    AsyncImage(
                        model = venue.imageUrl,
                        contentDescription = venue.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Text(
                        text = venue.name.take(2).uppercase(),
                        color = Color.Black,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = venue.name,
            color = Color.White,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = venue.artistsSummary,
            color = Color(0xFFB3B3B3),
            fontSize = 12.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun LiveVenuesFullScreen(
    venues: List<LiveVenueData>,
    artistThumbs: Map<String, String>,
    onBackClick: () -> Unit,
    onVenueClick: (LiveVenueData) -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF121212))
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(240.dp)
                .background(
                    Brush.verticalGradient(listOf(Color(0xFF8C3B5A), Color(0xFF121212)))
                )
        )

        LazyColumn(
            contentPadding = PaddingValues(bottom = 140.dp),
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
        ) {
            item(key = "lv_back") {
                IconButton(
                    onClick = onBackClick,
                    modifier = Modifier.padding(start = 4.dp, top = 4.dp)
                ) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Volver", tint = Color.White)
                }
            }
            item(key = "lv_header") {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    Text(
                        text = "Lugares de eventos",
                        color = Color.White,
                        fontSize = 28.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Sigue tus lugares favoritos para descubrir y explorar eventos cerca de ti",
                        color = Color(0xFFD0D0D0),
                        fontSize = 13.sp
                    )
                    Spacer(modifier = Modifier.height(20.dp))
                    Text(
                        text = "Lugares sugeridos",
                        color = Color.White,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            val rows = venues.chunked(2)
            itemsIndexed(rows, key = { rIdx, _ -> "lv_row_$rIdx" }) { rIdx, pair ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    pair.forEachIndexed { cIdx, v ->
                        val flatIdx = rIdx * 2 + cIdx
                        val sampleArtist = INITIAL_TUCUMAN_EVENTS.getOrNull(flatIdx)?.artist.orEmpty()
                        VenueGreenCard(
                            venue = v.copy(imageUrl = artistThumbs[sampleArtist].orEmpty()),
                            onClick = { onVenueClick(v) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (pair.size == 1) Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DatesCalendarBottomSheet(
    currentSelection: String,
    onApplyDate: (String) -> Unit,
    onClear: () -> Unit,
    onDismiss: () -> Unit
) {
    var tempSelection by remember { mutableStateOf(currentSelection) }
    var selectedDay by remember { mutableIntStateOf(17) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF1E1E1E)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            Box(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "Borrar todo",
                    color = Color(0xFF1ED760),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .clickable { onClear() }
                )
                Text(
                    text = "Fechas",
                    color = Color.White,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.align(Alignment.Center)
                )
            }

            Spacer(modifier = Modifier.height(18.dp))

            val quickDates = listOf("Hoy", "Esta semana", "Este fin de semana", "Este mes")
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(quickDates, key = { it }) { label ->
                    val active = tempSelection == label
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(if (active) Color(0xFF1ED760) else Color(0xFF2E2E2E))
                            .clickable { tempSelection = label }
                            .padding(horizontal = 14.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = label,
                            color = if (active) Color.Black else Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("‹", color = Color.Gray, fontSize = 22.sp, modifier = Modifier.padding(horizontal = 8.dp))
                Text("octubre 2026", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                Text("›", color = Color.White, fontSize = 22.sp, modifier = Modifier.padding(horizontal = 8.dp))
            }

            Spacer(modifier = Modifier.height(12.dp))

            val weekDays = listOf("d", "l", "m", "m", "j", "v", "s")
            Row(modifier = Modifier.fillMaxWidth()) {
                weekDays.forEach { d ->
                    Text(
                        text = d,
                        color = Color.Gray,
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            val cells = listOf(0, 0, 0, 0) + (1..31).toList()
            cells.chunked(7).forEach { week ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 6.dp)
                ) {
                    for (i in 0 until 7) {
                        val day = week.getOrNull(i) ?: 0
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(34.dp)
                                .let {
                                    if (day > 0) it.clickable {
                                        selectedDay = day
                                        tempSelection = "$day oct 2026"
                                    } else it
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            if (day > 0) {
                                val isSelected = selectedDay == day
                                Text(
                                    text = "$day",
                                    color = if (day < 17) Color.Gray else Color.White,
                                    fontSize = 14.sp,
                                    fontWeight = if (day >= 17) FontWeight.Bold else FontWeight.Normal,
                                    textDecoration = if (isSelected) TextDecoration.Underline else TextDecoration.None
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                Button(
                    onClick = { onApplyDate(tempSelection) },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFF1ED760),
                        contentColor = Color.Black
                    ),
                    shape = RoundedCornerShape(50),
                    modifier = Modifier.padding(bottom = 16.dp)
                ) {
                    Text(
                        text = "Mostrar resultados",
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GenresFilterBottomSheet(
    selectedGenre: String,
    onApplyGenre: (String) -> Unit,
    onClear: () -> Unit,
    onDismiss: () -> Unit
) {
    var tempGenre by remember { mutableStateOf(selectedGenre) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF1E1E1E)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            Box(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "Borrar todo",
                    color = Color(0xFF1ED760),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .clickable { onClear() }
                )
                Text(
                    text = "Géneros",
                    color = Color.White,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.align(Alignment.Center)
                )
            }

            Spacer(modifier = Modifier.height(18.dp))
            Text(
                text = "Todos los géneros",
                color = Color.White,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(14.dp))

            LIVE_EVENT_GENRES.chunked(4).forEach { rowGenres ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    rowGenres.forEach { g ->
                        val active = tempGenre.equals(g, ignoreCase = true)
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(if (active) Color(0xFF1ED760) else Color(0xFF2E2E2E))
                                .clickable { tempGenre = if (active) "" else g }
                                .padding(horizontal = 14.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = g,
                                color = if (active) Color.Black else Color.White,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(24.dp))

            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                Button(
                    onClick = { onApplyGenre(tempGenre) },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFF1ED760),
                        contentColor = Color.Black
                    ),
                    shape = RoundedCornerShape(50),
                    modifier = Modifier.padding(bottom = 16.dp)
                ) {
                    Text(
                        text = "Mostrar resultados",
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CityPickerBottomSheet(
    selectedCity: String,
    onSelectCity: (String) -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF1E1E1E)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(bottom = 24.dp)
        ) {
            Text(
                text = "Elegir ubicación",
                color = Color.White,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
            )
            ARGENTINA_CITIES.forEach { city ->
                val active = city == selectedCity
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelectCity(city) }
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.LocationOn,
                        contentDescription = null,
                        tint = if (active) Color(0xFF1ED760) else Color.Gray,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = city,
                        color = if (active) Color(0xFF1ED760) else Color.White,
                        fontSize = 15.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                        modifier = Modifier.weight(1f)
                    )
                    if (active) {
                        Icon(Icons.Rounded.Check, contentDescription = null, tint = Color(0xFF1ED760))
                    }
                }
            }
        }
    }
}

@Composable
fun LargeEpisodeCard(
    feedEpisode: FeedEpisode,
    onPlay: () -> Unit,
    onOpenPodcast: () -> Unit
) {
    val ep = feedEpisode.episode
    val thumb = ep.thumbnail.ifBlank { feedEpisode.podcastThumbnail }
    val context = LocalContext.current
    val imageRequest = remember(feedEpisode.podcastBrowseId, thumb) {
        podcastCoverRequest(context, feedEpisode.podcastBrowseId, thumb)
    }

    Column(
        modifier = Modifier
            .width(200.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF1E1E1E))
            .clickable { onPlay() }
            .padding(10.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(8.dp))
                .background(Color(0xFF2A2A2A))
        ) {
            if (thumb.isNotBlank()) {
                AsyncImage(
                    model = imageRequest,
                    contentDescription = ep.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Mic, contentDescription = null, tint = Color.Gray)
                }
            }
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(8.dp)
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF1ED760))
                    .clickable { onPlay() },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Rounded.PlayArrow,
                    contentDescription = "Reproducir",
                    tint = Color.Black,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        val dateDuration = listOfNotNull(
            ep.publishedText?.takeIf { it.isNotBlank() },
            ep.durationText?.takeIf { it.isNotBlank() }
        ).joinToString(" • ")
        if (dateDuration.isNotBlank()) {
            Text(
                text = dateDuration,
                color = Color(0xFFB3B3B3),
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
        }
        Text(
            text = ep.title,
            color = Color.White,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = feedEpisode.podcastTitle,
            color = Color(0xFF1ED760),
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.clickable { onOpenPodcast() }
        )
    }
}

@Composable
private fun PodcastTopBar(
    title: String,
    onBackClick: () -> Unit,
    showShare: Boolean = false
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onBackClick) {
            Icon(
                Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = "Volver",
                tint = Color.White
            )
        }
        Text(
            text = title,
            color = Color.White,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (showShare) {
            IconButton(onClick = { }) {
                Icon(Icons.Rounded.Share, contentDescription = "Compartir", tint = Color.White)
            }
        }
    }
}

@Composable
private fun PodcastCategoryTile(
    category: PodcastTopic,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    coverUrl: String = ""
) {
    Box(
        modifier = modifier
            .height(92.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(Color(category.colorArgb))
            .clickable(onClick = onClick)
    ) {
        Text(
            text = category.title,
            color = Color.White,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 3,
            lineHeight = 18.sp,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(top = 12.dp, start = 12.dp, end = 64.dp)
        )

        if (coverUrl.isNotBlank()) {
            AsyncImage(
                model = coverUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(64.dp)
                    .align(Alignment.BottomEnd)
                    .offset(x = 14.dp, y = 8.dp)
                    .rotate(22f)
                    .clip(RoundedCornerShape(6.dp))
            )
        } else {
            Box(
                modifier = Modifier
                    .size(62.dp)
                    .align(Alignment.BottomEnd)
                    .offset(x = 14.dp, y = 8.dp)
                    .rotate(22f)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color.White.copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Mic,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.85f),
                    modifier = Modifier.size(28.dp)
                )
            }
        }
    }
}

@Composable
private fun PodcastCover(url: String, title: String, modifier: Modifier, browseId: String = "") {
    val context = LocalContext.current
    val imageRequest = remember(browseId, url) {
        if (browseId.isNotBlank()) podcastCoverRequest(context, browseId, url)
        else url.upscaledCover()
    }
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(Color(0xFF2A2A2A)),
        contentAlignment = Alignment.Center
    ) {
        if (url.isNotBlank()) {
            AsyncImage(
                model = imageRequest,
                contentDescription = "Portada de $title",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Icon(Icons.Rounded.Mic, contentDescription = null, tint = Color.Gray)
        }
    }
}

@Composable
fun PodcastCarouselCard(podcast: PodcastResult, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .width(140.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
    ) {
        PodcastCover(
            url = podcast.thumbnail,
            title = podcast.title,
            modifier = Modifier.size(140.dp),
            browseId = podcast.browseId
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = podcast.title,
            color = Color.White,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = podcast.subtitle,
            color = Color(0xFFB3B3B3),
            fontSize = 12.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun PodcastGridCard(podcast: PodcastResult, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
    ) {
        PodcastCover(
            url = podcast.thumbnail,
            title = podcast.title,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f),
            browseId = podcast.browseId
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = podcast.title,
            color = Color.White,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = podcast.subtitle,
            color = Color(0xFFB3B3B3),
            fontSize = 12.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}