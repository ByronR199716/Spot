package com.marco.nuvox.data

import com.marco.nuvox.util.PlatformLog
import com.marco.nuvoxtube.YouTubeSearchApi
import com.marco.nuvoxtube.toSearchResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URI
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs

/**
 * Shared discovery catalogs, category definitions, and search/filtering helpers used by
 * Nuvox Search & Explore across platforms without Android or Compose UI dependencies.
 */
object SearchDiscoveryCatalog {

    enum class ExploreHubKind { MUSIC, PODCASTS, AUDIOBOOKS, LIVE_SESSIONS }

    data class ExploreHubSpec(
        val kind: ExploreHubKind,
        val title: String,
        val subtitle: String,
        val colorArgb: Long,
        val coverQuery: String,
        val isPodcastQuery: Boolean = false
    )

    data class HashtagDiscoverySpec(
        val hashtag: String,
        val query: String,
        val colorArgb: Long
    )

    data class PodcastCategorySpec(
        val title: String,
        val query: String,
        val colorArgb: Long,
        val isRanking: Boolean = false,
        val isNewReleases: Boolean = false
    )

    data class PodcastCategoryGroupSpec(
        val title: String,
        val categories: List<PodcastCategorySpec>
    )

    data class AudiobookCategorySpec(
        val title: String,
        val query: String,
        val secondaryQuery: String,
        val colorArgb: Long
    )

    data class FeaturedAudiobookPreviewSpec(
        val title: String,
        val authorAndMeta: String,
        val synopsis: String,
        val cardColor: Long,
        val searchQuery: String
    )

    data class AudiobookCategoryCatalog(
        val featured: List<SearchResult>,
        val recommended: List<SearchResult>,
        val all: List<SearchResult>
    )

    data class LiveSessionPresetSpec(
        val label: String,
        val query: String,
        val colorArgb: Long
    )

    data class LiveConcertEventSpec(
        val artist: String,
        val venue: String,
        val monthShort: String,
        val dayNumber: String,
        val genre: String
    )

    data class LiveVenueSpec(
        val name: String,
        val artistsSummary: String,
        val city: String
    )

    enum class SearchFilterCategory(val label: String) {
        ALL("Todo"),
        SONGS("Canciones"),
        ALBUMS("Álbumes"),
        ARTISTS("Artistas"),
        PLAYLISTS("Playlists"),
        PODCASTS("Podcasts"),
        AUDIOBOOKS("Audiolibros"),
        LIVE_SESSIONS("Conciertos y sesiones"),
        GENRES("Géneros y estados de ánimo")
    }

    enum class SongQuickFilterKind(val label: String) {
        ALL("Todas"),
        SHORT("< 4 min"),
        EXTENDED("+4 min"),
        LIVE_REMIX("En vivo / Remix"),
        CLEAN("Sin explícito")
    }

    enum class PodcastRankMovement { UP, DOWN, UNCHANGED }

    data class PodcastChartEntry(
        val rank: Int,
        val title: String,
        val publisher: String,
        val thumbnailUrl: String,
        val movement: PodcastRankMovement,
        val chartUri: String,
        val resolvedYtBrowseId: String = ""
    )

    val topHubs: List<ExploreHubSpec> = listOf(
        ExploreHubSpec(
            kind = ExploreHubKind.MUSIC,
            title = "Música",
            subtitle = "Rankings y géneros",
            colorArgb = 0xFFE8115BL,
            coverQuery = "pop rock latino exitos"
        ),
        ExploreHubSpec(
            kind = ExploreHubKind.PODCASTS,
            title = "Podcasts",
            subtitle = "Programas y episodios",
            colorArgb = 0xFF006450L,
            coverQuery = "podcast argentino",
            isPodcastQuery = true
        ),
        ExploreHubSpec(
            kind = ExploreHubKind.AUDIOBOOKS,
            title = "Audiolibros",
            subtitle = "Relatos y lecturas",
            colorArgb = 0xFF1E3264L,
            coverQuery = "audiolibro completo voz humana"
        ),
        ExploreHubSpec(
            kind = ExploreHubKind.LIVE_SESSIONS,
            title = "Conciertos y sesiones",
            subtitle = "Unplugged • En vivo",
            colorArgb = 0xFF7C3AEDL,
            coverQuery = "MTV Unplugged Soda Stereo Charly"
        )
    )

    val hashtagDiscoveryItems: List<HashtagDiscoverySpec> = listOf(
        HashtagDiscoverySpec("#pop rock latino", "pop rock latino exitos", 0xFF1D4F91L),
        HashtagDiscoverySpec("#spanish-language\nsoft rock", "rock nacional argentino clasicos", 0xFF3A2A1DL),
        HashtagDiscoverySpec("#rock nacional", "rock argentino soda stereo charly", 0xFF2B3A42L)
    )

    private fun localPodcastQuery(term: String): String = "$term Argentina"

    private fun podcastGroup(title: String, colorArgb: Long, vararg names: String) =
        PodcastCategoryGroupSpec(
            title = title,
            categories = names.map { name ->
                PodcastCategorySpec(
                    title = name,
                    query = localPodcastQuery(name),
                    colorArgb = colorArgb,
                    isRanking = name.equals("Ranking de podcasts", ignoreCase = true),
                    isNewReleases = name.equals("Nuevos Podcasts", ignoreCase = true)
                )
            }
        )

    /** 15 main podcast categories mirrored from Android's PODCAST_HOME_CATEGORIES. */
    val podcastHomeCategories: List<PodcastCategorySpec> = listOf(
        PodcastCategorySpec("Ranking de podcasts", "ranking", 0xFF283EA3L, isRanking = true),
        PodcastCategorySpec("Nuevos Podcasts", "nuevos", 0xFF7D4B94L, isNewReleases = true),
        PodcastCategorySpec("Historias", localPodcastQuery("historias relatos"), 0xFF8C675AL),
        PodcastCategorySpec("Cuidado personal", localPodcastQuery("cuidado personal bienestar"), 0xFF006450L),
        PodcastCategorySpec("Podcasts populares sobre salud", localPodcastQuery("salud mente psicologia"), 0xFF7C6A46L),
        PodcastCategorySpec("Comedia", localPodcastQuery("comedia humor"), 0xFFAF2896L),
        PodcastCategorySpec("Videopodcasts", localPodcastQuery("videopodcast"), 0xFFE13300L),
        PodcastCategorySpec("Educación", localPodcastQuery("educación"), 0xFF006450L),
        PodcastCategorySpec("Arte y entretenimiento", localPodcastQuery("arte entretenimiento"), 0xFF8C675AL),
        PodcastCategorySpec("Podcasts de meditación", localPodcastQuery("meditación"), 0xFF9E5B40L),
        PodcastCategorySpec("Relaciones y pareja", localPodcastQuery("relaciones pareja psicología"), 0xFF8C675AL),
        PodcastCategorySpec("Crímenes reales", localPodcastQuery("crímenes reales"), 0xFF283EA3L),
        PodcastCategorySpec("Noticias y política", localPodcastQuery("noticias política"), 0xFF503750L),
        PodcastCategorySpec("Deportes", localPodcastQuery("deportes"), 0xFF006450L),
        PodcastCategorySpec("Podcasts de negocios", localPodcastQuery("negocios emprendedores"), 0xFF7D4B94L)
    )

    /** 13 podcast spotlight categories mirrored from Android's Podcastcategoryscreen.kt. */
    val podcastSpotlightCategories: List<PodcastCategorySpec> = listOf(
        PodcastCategorySpec("Argentina", "podcast argentino", 0xFF1E3264L),
        PodcastCategorySpec("Noticias", "noticias argentina", 0xFFE8115BL),
        PodcastCategorySpec("Fútbol", "fútbol argentino", 0xFF148A08L),
        PodcastCategorySpec("Historia", "historia argentina", 0xFFBA5D07L),
        PodcastCategorySpec("Humor", "humor", 0xFF8D67ABL),
        PodcastCategorySpec("Educación", "educación docentes", 0xFF477D95L),
        PodcastCategorySpec("Tecnología", "tecnología", 0xFF509BF5L),
        PodcastCategorySpec("Ciencia", "ciencia divulgación", 0xFF006450L),
        PodcastCategorySpec("Negocios", "negocios emprendedores", 0xFF7D4B32L),
        PodcastCategorySpec("Salud y bienestar", "salud bienestar", 0xFF608108L),
        PodcastCategorySpec("Cultura", "cultura", 0xFF8C1932L),
        PodcastCategorySpec("Música", "música", 0xFFE13300L),
        PodcastCategorySpec("Crímenes reales", "crímenes reales", 0xFF503750L)
    )

    /** 7 grouped podcast category sections mirrored from Android's PODCAST_CATEGORY_GROUPS. */
    val podcastCategoryGroups: List<PodcastCategoryGroupSpec> = listOf(
        podcastGroup("Destacados", 0xFF283EA3L, "Ranking de podcasts", "Nuevos Podcasts"),
        podcastGroup("Actualidad y política", 0xFF503750L, "Noticias y política", "Noticias diarias"),
        podcastGroup(
            "Arte y entretenimiento", 0xFF5B6FD6L,
            "Arte y entretenimiento", "Anime", "Celebridades", "Comedia", "Ficción",
            "Películas y TV", "Música", "Cultura pop"
        ),
        podcastGroup(
            "Deportes", 0xFF006450L,
            "Boxeo", "Golf", "Hockey", "Artes marciales mixtas", "Rugby", "Fútbol",
            "Tenis", "Lucha libre"
        ),
        podcastGroup(
            "Negocios y tecnología", 0xFF7D4B94L,
            "Economía", "Espíritu emprendedor", "Finanzas", "Inversiones", "Tecnología"
        ),
        podcastGroup(
            "Salud y estilo de vida", 0xFF006450L,
            "Estilo de vida", "Fitness y nutrición", "Alimentación", "Meditación",
            "Crianza", "Religión y espiritualidad", "Cuidado personal"
        ),
        podcastGroup("Educación", 0xFF2E8B57L, "Educación", "Historia", "Idiomas", "Filosofía", "Ciencia")
    )

    val podcastLocalCarousels: List<Pair<String, String>> = listOf(
        "Tendencias en Argentina" to "La Cruda Migue Granados Paren La Mano Clank Vorterix",
        "Podcasts populares de Argentina" to "La Fórmula Podcast Psicologia Al Desnudo El Método Rebord",
        "Humor y entretenimiento argentino" to "Aislados El Podcast Nadie Dice Nada Luzu TV",
        "Historia y relatos de Argentina" to "Relatos policiales Mauro Szeta Historias de Argentina Basta Chicos",
        "Salud, mente y bienestar" to "Psicologia Al Desnudo Gabriel Rolon Sabiduria Del Ser"
    )

    val podcastChartCountriesMap: Map<String, String> = linkedMapOf(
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

    val podcastChartCountries: List<String> = podcastChartCountriesMap.keys.toList()

    private val argentinaTopPodcastFallback = listOf(
        Triple("La Fórmula Podcast", "Mili Hadad", PodcastRankMovement.UNCHANGED),
        Triple("Salud Mental✨ con Alan Disavia", "Alan Disavia", PodcastRankMovement.UNCHANGED),
        Triple("Aislados El Podcast", "Aislados El Podcast", PodcastRankMovement.UP),
        Triple("BARBANO EN HECHOS REALES", "Resumido Info", PodcastRankMovement.UP),
        Triple("Anécdotas - Nicolás De Tracy", "Nicolás de Tracy", PodcastRankMovement.DOWN),
        Triple("La Venganza Será Terrible (Oficial)", "Alejandro Dolina", PodcastRankMovement.DOWN),
        Triple("Psicologia Al Desnudo | @psi.mammoliti", "Psi Mammoliti", PodcastRankMovement.UP),
        Triple("La Fábrica Podcast", "La Fábrica del Podcast", PodcastRankMovement.UP),
        Triple("Tengo un Plan", "Sergio Beguería y Juan Domínguez", PodcastRankMovement.UP),
        Triple("Historia en Podcast", "Lucas Botta", PodcastRankMovement.DOWN),
        Triple("ROCA PROJECT", "Carlos Roca", PodcastRankMovement.UP),
        Triple("El Método Bryan Tracy - Superate", "DG Podcast", PodcastRankMovement.DOWN),
        Triple("SoundEffectPodcast", "Mr.Sound", PodcastRankMovement.UP),
        Triple("Comedia", "Adrián Lakerman", PodcastRankMovement.DOWN),
        Triple("La Cruda", "Spotify Studios", PodcastRankMovement.DOWN),
        Triple("Clank!", "Clank!", PodcastRankMovement.UP),
        Triple("Farid Dieck | Relatos y Reflexiones", "Farid Dieck", PodcastRankMovement.UP),
        Triple("Perros de la Calle", "Perros de la Calle", PodcastRankMovement.DOWN),
        Triple("LAS MEMORIAS DEL ALMA", "Memorias del Alma", PodcastRankMovement.UP),
        Triple("Financiero, Monetario e Irreverente", "Leandro Ziccarelli", PodcastRankMovement.DOWN)
    )

    private val argentinaTrendingPodcastFallback = listOf(
        Triple("La Fórmula Podcast", "Mili Hadad", PodcastRankMovement.UNCHANGED),
        Triple("ROCA PROJECT", "Carlos Roca", PodcastRankMovement.UNCHANGED),
        Triple("Se Regalan Dudas", "Dudas Media", PodcastRankMovement.UP),
        Triple("la sillita podcast", "la sillita", PodcastRankMovement.DOWN),
        Triple("Psicologia Al Desnudo | @psi.mammoliti", "Psi Mammoliti", PodcastRankMovement.UP),
        Triple("Farid Dieck | Relatos y Reflexiones", "Farid Dieck", PodcastRankMovement.UP),
        Triple("Código 54 Podcast", "Uki Deane", PodcastRankMovement.DOWN),
        Triple("Historia en Podcast", "Lucas Botta", PodcastRankMovement.DOWN),
        Triple("WORLDCAST", "Pedro Buerbaum", PodcastRankMovement.DOWN),
        Triple("La Venganza Será Terrible (Oficial)", "Alejandro Dolina", PodcastRankMovement.DOWN),
        Triple("Deforme Semanal Ideal Total", "Deforme Semanal", PodcastRankMovement.UP),
        Triple("La Fábrica Podcast", "La Fábrica del Podcast", PodcastRankMovement.DOWN),
        Triple("BARBANO EN HECHOS REALES", "Resumido Info", PodcastRankMovement.UP),
        Triple("Aislados El Podcast", "Aislados El Podcast", PodcastRankMovement.DOWN),
        Triple("La Sesión de Sofi Calvo", "HISPA", PodcastRankMovement.UP),
        Triple("Santiago Bilinkis - Futuro en Construcción", "Santiago Bilinkis", PodcastRankMovement.DOWN),
        Triple("Tengo un Plan", "Sergio Beguería y Juan Domínguez", PodcastRankMovement.UP),
        Triple("Paren La Mano", "Vorterix", PodcastRankMovement.UP),
        Triple("Clank!", "Clank!", PodcastRankMovement.UP),
        Triple("Palabra Plena, con Gabriel Rolón", "Infobae", PodcastRankMovement.UP)
    )

    const val AUDIOBOOK_TRENDING_QUERY = "audiolibro completo español voz humana"
    const val AUDIOBOOK_SCREEN_QUERY = "audiolibro novelas famosas español"
    const val AUDIOBOOK_BIO_QUERY = "audiolibro biografia musica historia español"

    /** All 16 audiobook categories mirrored from Android's AUDIOBOOK_CATEGORIES. */
    val audiobookCategories: List<AudiobookCategorySpec> = listOf(
        AudiobookCategorySpec(
            "Biografía y memoria",
            "audiolibro biografia memorias historia real español",
            "biografias famosas audiolibro completo español",
            0xFF006450L
        ),
        AudiobookCategorySpec(
            "Ficción y literatura",
            "audiolibro ficcion literatura clasica novela español",
            "novelas literarias audiolibro completo voz humana",
            0xFF283EA3L
        ),
        AudiobookCategorySpec(
            "Niños y familia",
            "audiolibro cuentos infantiles clasicos español",
            "historias para niños audiolibro completo español",
            0xFF7D4B94L
        ),
        AudiobookCategorySpec(
            "LGBTQ+",
            "audiolibro novela contemporanea diversidad español",
            "literatura moderna audiolibro español",
            0xFF148A08L
        ),
        AudiobookCategorySpec(
            "Misterio y thriller",
            "audiolibro misterio thriller policial suspenso español",
            "novela negra detectives audiolibro completo español",
            0xFFE13300L
        ),
        AudiobookCategorySpec(
            "No ficción",
            "audiolibro no ficcion ensayo divulgacion español",
            "libros historia ciencia sociedad audiolibro español",
            0xFF1E8E5AL
        ),
        AudiobookCategorySpec(
            "Relaciones y crianza",
            "audiolibro psicologia relaciones familia crianza español",
            "inteligencia emocional pareja audiolibro español",
            0xFF7358FFL
        ),
        AudiobookCategorySpec(
            "Romance",
            "audiolibro romance novela romantica español",
            "historias de amor audiolibro completo español",
            0xFFE8115BL
        ),
        AudiobookCategorySpec(
            "Ciencia ficción y fantasía",
            "audiolibro ciencia ficcion fantasia epica español",
            "mundos fantasticos futuro audiolibro completo español",
            0xFF1E3264L
        ),
        AudiobookCategorySpec(
            "Autoayuda",
            "audiolibro desarrollo personal autoayuda superacion español",
            "habitos exito crecimiento personal audiolibro español",
            0xFF0D73ECL
        ),
        AudiobookCategorySpec(
            "Adolescentes y adultos jóvenes",
            "audiolibro juvenil fantasia aventura español",
            "novelas juveniles exitos audiolibro español",
            0xFF503750L
        ),
        AudiobookCategorySpec(
            "Historia",
            "audiolibro historia universal argentina latinoamerica español",
            "grandes civilizaciones biografias historicas audiolibro",
            0xFF27856AL
        ),
        AudiobookCategorySpec(
            "Negocios y finanzas",
            "audiolibro finanzas personales negocios emprendimiento español",
            "economia inversiones liderazgo audiolibro completo",
            0xFF8F3FBFL
        ),
        AudiobookCategorySpec(
            "Terror y suspenso",
            "audiolibro terror horror relatos nocturnos español",
            "cuentos de terror clasicos audiolibro voz humana",
            0xFF8C1D40L
        ),
        AudiobookCategorySpec(
            "Filosofía y psicología",
            "audiolibro filosofia estoicismo psicologia mente español",
            "pensadores clasicos psicologia profunda audiolibro",
            0xFF3E50B4L
        ),
        AudiobookCategorySpec(
            "Clásicos universales",
            "audiolibro clasicos literatura universal español",
            "borges cortazar garcia marquez cervantes audiolibro",
            0xFF6D4C41L
        )
    )

    val featuredAudiobookPreviews: List<FeaturedAudiobookPreviewSpec> = listOf(
        FeaturedAudiobookPreviewSpec(
            title = "Protocolo rebelde: Los diarios de Matabot",
            authorAndMeta = "Martha Wells • 11 may • 3 h 48 min",
            synopsis = "Protocolo rebelde es el tercer libro de la saga de Martha Wells que se ha convertido en superventas.",
            cardColor = 0xFF332940L,
            searchQuery = "audiolibro ciencia ficcion completo español"
        ),
        FeaturedAudiobookPreviewSpec(
            title = "La casa de los espíritus",
            authorAndMeta = "Isabel Allende • 29 oct • 17 h 7 min",
            synopsis = "La primera novela de Isabel Allende narra la saga de una poderosa familia de terratenientes latinoamericanos.",
            cardColor = 0xFF2A3B4CL,
            searchQuery = "la casa de los espiritus isabel allende audiolibro"
        ),
        FeaturedAudiobookPreviewSpec(
            title = "El Monje Que Vendió Su Ferrari",
            authorAndMeta = "Robin S. Sharma • 8 h 15 min",
            synopsis = "Una fábula espiritual sobre alcanzar tus sueños y descubrir tu destino con sabiduría y equilibrio.",
            cardColor = 0xFF4A2535L,
            searchQuery = "el monje que vendio su ferrari audiolibro completo"
        ),
        FeaturedAudiobookPreviewSpec(
            title = "Messi Es un Perro: Y Otros Cuentos de Fútbol",
            authorAndMeta = "Hernán Casciari • 4 h 12 min",
            synopsis = "Relatos inolvidables narrados por Hernán Casciari sobre la pasión, la infancia y la épica del fútbol argentino.",
            cardColor = 0xFF1E3F35L,
            searchQuery = "hernan casciari messi es un perro cuentos"
        )
    )

    val liveSessionPresets: List<LiveSessionPresetSpec> = listOf(
        LiveSessionPresetSpec("Destacados en Vivo", "MTV Unplugged Tiny Desk latino completo", 0xFF7C3AEDL),
        LiveSessionPresetSpec("MTV Unplugged", "MTV Unplugged rock latino completo", 0xFF148A08L),
        LiveSessionPresetSpec("Tiny Desk", "Tiny Desk Concert latin", 0xFFE13300L),
        LiveSessionPresetSpec("Vivo en Argentina", "en vivo Luna Park River Plate recital", 0xFF1E3264L),
        LiveSessionPresetSpec("Sesiones Acústicas", "sesion acustica en vivo estudio", 0xFF006450L)
    )

    val initialLiveEvents: List<LiveConcertEventSpec> = listOf(
        LiveConcertEventSpec("Alex Ubago", "Mercedes Sosa Theater, San Miguel de Tucumán", "nov", "10", "pop"),
        LiveConcertEventSpec("Bersuit Vergarabat", "Mercedes Sosa Theater, San Miguel de Tucumán", "nov", "27", "rock"),
        LiveConcertEventSpec("Eugenia Quevedo", "Bella Vista, San Miguel de Tucumán", "oct", "31", "latina"),
        LiveConcertEventSpec("Sergio Dalma", "Mercedes Sosa Theater, San Miguel de Tucumán", "nov", "6", "pop"),
        LiveConcertEventSpec("Pequeño Pez", "Teatro Juan Bautista Alberdi, San Miguel de Tucumán", "nov", "8", "folklore"),
        LiveConcertEventSpec("Silvestre y La Naranja", "Club All Boys, San Miguel de Tucumán", "nov", "14", "indie"),
        LiveConcertEventSpec("ACRU", "La Gesta Cultural, San Miguel de Tucumán", "oct", "31", "hip hop"),
        LiveConcertEventSpec("Grupo Grace", "Tucumán, Argentina, San Miguel de Tucumán", "oct", "26", "música cristiana"),
        LiveConcertEventSpec("Q' Lokura", "Club Central Córdoba, San Miguel de Tucumán", "oct", "23", "latina")
    )

    val initialLiveVenues: List<LiveVenueSpec> = listOf(
        LiveVenueSpec("Mercedes Sosa Theater", "Alex Ubago, Bersuit Vergarabat, Sergio Dalma y más", "San Miguel de Tucumán"),
        LiveVenueSpec("Diva Night Club", "enzocerobulto, DJ sets en vivo", "San Miguel de Tucumán"),
        LiveVenueSpec("Teatro Juan Bautista Alberdi", "Pequeño Pez, Conciertos sinfónicos y acústicos", "San Miguel de Tucumán"),
        LiveVenueSpec("La Gesta Cultural", "ACRU, Ciclos indie y cultura urbana", "San Miguel de Tucumán"),
        LiveVenueSpec("Club All Boys", "Silvestre y La Naranja, Festivales en vivo", "San Miguel de Tucumán")
    )

    val liveEventGenres: List<String> = listOf(
        "banda sonora", "blues", "humor", "country", "edm",
        "electrónica", "folk", "hip hop", "indie", "jazz",
        "metal", "clásica", "música cristiana", "latina",
        "spoken word", "pop", "punk", "r&b", "reggae",
        "rock", "soul"
    )

    val liveEventCities: List<String> = listOf(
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

    private val moodStripePalette = listOf(
        0xFFE040FBL,
        0xFFFFB300L,
        0xFF00E5FFL,
        0xFFFF5722L,
        0xFF8AB4F8L,
        0xFFCFD8DCL,
        0xFF1DB954L,
        0xFFFF5252L,
        0xFFD4E157L
    )

    fun resolveMoodAccentColor(title: String, rawColorArgb: Long?): Long {
        if (rawColorArgb != null && rawColorArgb != 0L && rawColorArgb != 0xFF2A2A2AL) {
            return rawColorArgb
        }
        return when {
            title.contains("Concentración", ignoreCase = true) ||
                title.contains("Clásica", ignoreCase = true) -> 0xFFCFD8DCL
            title.contains("Pop", ignoreCase = true) -> 0xFFE040FBL
            title.contains("camino", ignoreCase = true) ||
                title.contains("Transporte", ignoreCase = true) -> 0xFFFFB300L
            title.contains("Relajación", ignoreCase = true) ||
                title.contains("Relax", ignoreCase = true) -> 0xFF8AB4F8L
            title.contains("Hiphop", ignoreCase = true) ||
                title.contains("Energía", ignoreCase = true) -> 0xFFFF5722L
            title.contains("Dance", ignoreCase = true) ||
                title.contains("electrón", ignoreCase = true) -> 0xFF00E5FFL
            else -> moodStripePalette[abs(title.hashCode()) % moodStripePalette.size]
        }
    }

    private val liveRegex = Regex("(?i)\\b(live|en vivo|remix|session[s]?|sesi[oó]n(?:es)?|ac[uú]stic[oa]?s?|acoustic|unplugged)\\b")
    private val audiobookKeywordRegex = Regex("(?i)\\b(audiolibro[s]?|audiobook[s]?)\\b")
    private val liveQueryKeywordRegex = Regex(
        "(?i)\\b(en vivo|live|unplugged|tiny desk|concierto[s]?|recital(?:es)?|sesi[oó]n(?:es)?|session[s]?|ac[uú]stic[oa]s?)\\b"
    )

    fun filterSongsByQuickFilter(
        songs: List<SearchResult>,
        quickFilter: SongQuickFilterKind
    ): List<SearchResult> = when (quickFilter) {
        SongQuickFilterKind.ALL -> songs
        SongQuickFilterKind.SHORT -> songs.filter { it.duration in 1..239 }
        SongQuickFilterKind.EXTENDED -> songs.filter { it.duration >= 240 }
        SongQuickFilterKind.LIVE_REMIX -> songs.filter {
            liveRegex.containsMatchIn("${it.title} ${it.artist}")
        }
        SongQuickFilterKind.CLEAN -> songs.filter { !it.isExplicit }
    }

    fun filterMoodCategories(
        sections: List<MoodGenreSection>,
        query: String
    ): List<MoodGenreCategory> {
        val clean = query.trim()
        if (clean.isBlank()) return emptyList()
        return sections
            .flatMap { it.categories }
            .map { cat -> cat to YTMusicApi.relevanceOf(clean, cat.title) }
            .filter { (_, score) -> score >= 1 }
            .sortedByDescending { (_, score) -> score }
            .map { (cat, _) -> cat }
            .distinctBy { it.params.ifBlank { it.browseId + ":" + it.title } }
    }

    /** Builds ordered search queries for audiobooks while avoiding duplicate keywords. */
    fun buildAudiobookSearchQueries(query: String): List<String> {
        val trimmed = query.trim()
        if (trimmed.isBlank()) return emptyList()
        return if (audiobookKeywordRegex.containsMatchIn(trimmed)) {
            listOf(trimmed, "$trimmed español").distinct()
        } else {
            listOf("audiolibro $trimmed español", "audiolibro $trimmed")
        }
    }

    /** Builds search queries for concerts and live sessions without duplicating existing live terms. */
    fun buildLiveSessionSearchQueries(query: String): List<String> {
        val trimmed = query.trim()
        if (trimmed.isBlank()) return emptyList()
        return if (liveQueryKeywordRegex.containsMatchIn(trimmed)) {
            listOf(trimmed)
        } else {
            listOf("$trimmed en vivo concierto", "$trimmed unplugged sesion")
        }
    }

    suspend fun searchAudiobooks(query: String): List<SearchResult> = withContext(Dispatchers.IO) {
        val queries = buildAudiobookSearchQueries(query)
        if (queries.isEmpty()) return@withContext emptyList()
        val combined = mutableListOf<SearchResult>()
        for (q in queries) {
            val found = YTMusicApi.searchSongs(q)
            combined += found
            if (combined.size >= 15) break
        }
        combined.filter { it.videoId.isNotBlank() }.distinctBy { it.videoId }
    }

    /** Resultado tipado de cargar un estante de audiolibros: distingue éxito, vacío y error. */
    sealed interface AudiobookLoadResult {
        data class Success(val items: List<SearchResult>) : AudiobookLoadResult
        data object Empty : AudiobookLoadResult
        data class Error(val message: String) : AudiobookLoadResult
    }

    class AudiobookLoadException(message: String) : Exception(message)

    const val AUDIOBOOK_MIN_DURATION_SEC = 20 * 60
    const val AUDIOBOOK_SOURCE_TIMEOUT_MS = 12_000L
    const val AUDIOBOOK_CACHE_TTL_MS = 15 * 60_000L
    const val AUDIOBOOK_NETWORK_ERROR =
        "No se pudieron cargar los audiolibros. Revisá tu conexión e intentá de nuevo."

    private data class CachedShelf(val items: List<SearchResult>, val storedAtMs: Long)
    private val audiobookShelfCache = ConcurrentHashMap<String, CachedShelf>()

    fun clearAudiobookCache() = audiobookShelfCache.clear()

    /**
     * Prefiere audiolibros largos (>= 20 min). Si el filtro deja la lista vacía (duraciones sin
     * parsear, capítulos cortos), devuelve la lista original sin descartar nada.
     */
    fun preferLongAudiobooks(items: List<SearchResult>): List<SearchResult> {
        val clean = items.filter { it.videoId.isNotBlank() }.distinctBy { it.videoId }
        return clean.filter { it.duration >= AUDIOBOOK_MIN_DURATION_SEC }.ifEmpty { clean }
    }

    /**
     * Hook opcional para registrar en el diagnóstico de la plataforma (p. ej. Desktop) cuando
     * [loadAudiobookShelf] devuelve vacío o error.
     */
    @Volatile
    var audiobookDiagnosticLogger: ((String) -> Unit)? = null

    private fun sanitizeDiagnosticText(text: String, maxLen: Int = 200): String =
        text.replace(Regex("[\\r\\n\\t]+"), " ").trim().take(maxLen)

    /**
     * Carga un estante de audiolibros. Fuente primaria: [primary] (videos de YouTube Music).
     * Si falla o viene vacía intenta [fallback] (canciones de YouTube Music) y luego
     * [youtubeFallback] (búsqueda general de YouTube vía [YouTubeSearchApi]).
     * Cachea resultados exitosos; nunca cuelga (timeout por fuente) y registra una línea
     * diagnóstica si todas las fuentes devuelven vacío o error.
     */
    suspend fun loadAudiobookShelf(
        query: String,
        forceRefresh: Boolean = false,
        nowMs: () -> Long = System::currentTimeMillis,
        primary: suspend (String) -> List<SearchResult> = { YTMusicApi.searchAudiobookVideos(it) },
        fallback: suspend (String) -> List<SearchResult> = { YTMusicApi.searchSongs(it) },
        youtubeFallback: suspend (String) -> List<SearchResult> = { q ->
            OkHttpDownloaderImpl.cancellableExtraction {
                YouTubeSearchApi.searchVideos(q, limit = 20).map { it.toSearchResult() }
            }
        }
    ): AudiobookLoadResult {
        val cleanQuery = query.trim()
        val key = cleanQuery.lowercase()
        if (key.isBlank()) {
            val line = "Audiolibros Empty | query=\"\" | fuentes=none (raw=0)"
            PlatformLog.w("NuvoxAudiobooks", line)
            runCatching { audiobookDiagnosticLogger?.invoke(line) }
            return AudiobookLoadResult.Empty
        }
        if (!forceRefresh) {
            audiobookShelfCache[key]?.let {
                if (nowMs() - it.storedAtMs < AUDIOBOOK_CACHE_TTL_MS) return AudiobookLoadResult.Success(it.items)
            }
        }

        var failed = false
        val attempts = mutableListOf<String>()
        suspend fun attempt(
            sourceName: String,
            source: suspend (String) -> List<SearchResult>
        ): List<SearchResult> {
            return try {
                val r = withTimeoutOrNull(AUDIOBOOK_SOURCE_TIMEOUT_MS) { source(cleanQuery) }
                if (r == null) {
                    failed = true
                    attempts += "$sourceName (error=timeout ${AUDIOBOOK_SOURCE_TIMEOUT_MS}ms)"
                    emptyList()
                } else {
                    val filtered = preferLongAudiobooks(r)
                    if (filtered.isEmpty()) {
                        attempts += "$sourceName (raw=${r.size})"
                    }
                    filtered
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                failed = true
                val errMsg = e.message?.takeIf { it.isNotBlank() }
                    ?.let { "${e.javaClass.simpleName}: $it" }
                    ?: e.javaClass.simpleName
                attempts += "$sourceName (error=${sanitizeDiagnosticText(errMsg)})"
                emptyList()
            }
        }

        val items = attempt("YTMusicApi.searchAudiobookVideos", primary)
            .ifEmpty { attempt("YTMusicApi.searchSongs", fallback) }
            .ifEmpty { attempt("YouTubeSearchApi.searchVideos", youtubeFallback) }
        return when {
            items.isNotEmpty() -> {
                audiobookShelfCache[key] = CachedShelf(items, nowMs())
                AudiobookLoadResult.Success(items)
            }
            else -> {
                val status = if (failed) "Error" else "Empty"
                val line = "Audiolibros $status | query=\"${sanitizeDiagnosticText(cleanQuery, 120)}\" | fuentes=${attempts.joinToString("; ")}"
                PlatformLog.w("NuvoxAudiobooks", line)
                runCatching { audiobookDiagnosticLogger?.invoke(line) }
                if (failed) AudiobookLoadResult.Error(AUDIOBOOK_NETWORK_ERROR) else AudiobookLoadResult.Empty
            }
        }
    }

    suspend fun searchAudiobooksInCategory(
        category: AudiobookCategorySpec,
        query: String
    ): List<SearchResult> {
        val trimmed = query.trim()
        if (trimmed.isBlank()) return emptyList()
        val first = loadAudiobookShelf("audiolibro $trimmed ${category.title} español")
        val result = if (first is AudiobookLoadResult.Success) first
        else loadAudiobookShelf("audiolibro $trimmed español")
        return (result as? AudiobookLoadResult.Success)?.items.orEmpty()
    }

    /** @throws AudiobookLoadException si las tres consultas fallan por red (no por estar vacías). */
    suspend fun loadAudiobookCategoryCatalog(
        category: AudiobookCategorySpec,
        forceRefresh: Boolean = false
    ): AudiobookCategoryCatalog = coroutineScope {
        val q1 = async { loadAudiobookShelf(category.query, forceRefresh) }
        val q2 = async { loadAudiobookShelf(category.secondaryQuery, forceRefresh) }
        val q3 = async { loadAudiobookShelf("audiolibros ${category.title} español completo", forceRefresh) }
        val results = listOf(q1.await(), q2.await(), q3.await())
        if (results.all { it is AudiobookLoadResult.Error }) {
            throw AudiobookLoadException(AUDIOBOOK_NETWORK_ERROR)
        }
        fun AudiobookLoadResult.list() = (this as? AudiobookLoadResult.Success)?.items.orEmpty()
        val r1 = results[0].list()
        val r2 = results[1].list()
        val r3 = results[2].list()
        val combined = (r1 + r2 + r3).filter { it.videoId.isNotBlank() }.distinctBy { it.videoId }
        val featured = r1.ifEmpty { combined.take(10) }
        val featuredIds = featured.map { it.videoId }.toHashSet()
        val recommended = r2.filter { it.videoId !in featuredIds }.ifEmpty { combined.drop(6).take(10) }
        AudiobookCategoryCatalog(featured = featured, recommended = recommended, all = combined)
    }

    suspend fun searchLiveSessions(query: String): List<SearchResult> = withContext(Dispatchers.IO) {
        val queries = buildLiveSessionSearchQueries(query)
        if (queries.isEmpty()) return@withContext emptyList()
        val results = coroutineScope {
            queries.map { q ->
                async(Dispatchers.IO) { runCatching { YTMusicApi.searchSongs(q) }.getOrDefault(emptyList()) }
            }.flatMap { it.await() }
        }
        results.filter { it.videoId.isNotBlank() }.distinctBy { it.videoId }
    }

    suspend fun searchLiveSessionPreset(preset: LiveSessionPresetSpec): List<SearchResult> =
        withContext(Dispatchers.IO) {
            YTMusicApi.searchSongs(preset.query).filter { it.videoId.isNotBlank() }.distinctBy { it.videoId }
        }

    private val chartCache = ConcurrentHashMap<String, List<PodcastChartEntry>>()

    suspend fun fetchPodcastChart(countryName: String, isTrending: Boolean): List<PodcastChartEntry> =
        withContext(Dispatchers.IO) {
            val regionCode = podcastChartCountriesMap[countryName] ?: "ar"
            val chartType = if (isTrending) "trending" else "top"
            val cacheKey = "${regionCode}_$chartType"
            chartCache[cacheKey]?.let { if (it.isNotEmpty()) return@withContext it }

            val remote = tryFetchPodcastChartEndpoint(regionCode, chartType)
            if (remote.isNotEmpty()) {
                chartCache[cacheKey] = remote
                return@withContext remote
            }

            if (regionCode == "ar") {
                val source = if (isTrending) argentinaTrendingPodcastFallback else argentinaTopPodcastFallback
                val fallback = source.mapIndexed { idx, (title, publisher, move) ->
                    PodcastChartEntry(
                        rank = idx + 1,
                        title = title,
                        publisher = publisher,
                        thumbnailUrl = "",
                        movement = move,
                        chartUri = "nuvox:ar:$chartType:$idx"
                    )
                }
                chartCache[cacheKey] = fallback
                return@withContext fallback
            }

            val query = if (isTrending) "podcasts tendencia $countryName" else "top podcasts $countryName"
            val searched = PodcastDiscovery.searchPodcasts(query)
                .ifEmpty { PodcastDiscovery.searchPodcasts("podcast $countryName") }
            val mapped = searched.mapIndexed { idx, p ->
                PodcastChartEntry(
                    rank = idx + 1,
                    title = p.title,
                    publisher = p.subtitle.ifBlank { "Podcast" },
                    thumbnailUrl = p.thumbnail,
                    movement = when (idx % 3) {
                        0 -> PodcastRankMovement.UP
                        2 -> PodcastRankMovement.DOWN
                        else -> PodcastRankMovement.UNCHANGED
                    },
                    chartUri = p.browseId,
                    resolvedYtBrowseId = p.browseId
                )
            }
            if (mapped.isNotEmpty()) chartCache[cacheKey] = mapped
            mapped
        }

    private fun tryFetchPodcastChartEndpoint(regionCode: String, chartType: String): List<PodcastChartEntry> {
        val urlsToTry = listOf(
            "https://podcastcharts.byspotify.com/api/charts/$chartType?region=$regionCode",
            "https://podcastcharts.byspotify.com/api/charts/${if (chartType == "top") "top-podcasts" else "trending-podcasts"}?region=$regionCode"
        )
        for (endpoint in urlsToTry) {
            try {
                val conn = (URI.create(endpoint).toURL().openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 6000
                    readTimeout = 6000
                    setRequestProperty("Accept", "application/json")
                }
                val code = conn.responseCode
                if (code in 200..299) {
                    val body = conn.inputStream.bufferedReader().use { it.readText() }.trim()
                    conn.disconnect()
                    val parsed = parsePodcastChartJson(body)
                    if (parsed.isNotEmpty()) return parsed
                } else {
                    conn.disconnect()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Fall back to next endpoint or curated regional chart.
            }
        }
        return emptyList()
    }

    internal fun parsePodcastChartJson(rawJson: String): List<PodcastChartEntry> {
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
            val result = mutableListOf<PodcastChartEntry>()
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
                    moveRaw.contains("UP") -> PodcastRankMovement.UP
                    moveRaw.contains("DOWN") -> PodcastRankMovement.DOWN
                    else -> PodcastRankMovement.UNCHANGED
                }
                val uri = item.optString("showUri").ifBlank { "chart:$i" }
                result.add(
                    PodcastChartEntry(
                        rank = i + 1,
                        title = showName,
                        publisher = publisher,
                        thumbnailUrl = imageUrl,
                        movement = move,
                        chartUri = uri
                    )
                )
            }
            result
        } catch (_: Exception) {
            emptyList()
        }
    }
}
