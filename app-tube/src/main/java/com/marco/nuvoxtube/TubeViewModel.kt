package com.marco.nuvoxtube

import android.app.Application
import android.os.Environment
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.marco.nuvox.data.DownloadsStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

enum class FeedMode { HOME, SHORTS, SUBSCRIPTIONS, LIBRARY }

/** Sección visible dentro de la pestaña Biblioteca. */
enum class LibrarySection { LIKED, HISTORY, DOWNLOADS }

data class FeedUiState(
    val items: List<TubeVideo> = emptyList(),
    val isLoading: Boolean = false,
    val error: String? = null,
    val selectedChip: String = "Todo",
    val query: String = "",
    val mode: FeedMode = FeedMode.HOME,
    val librarySection: LibrarySection = LibrarySection.LIKED
)

/**
 * Carga el feed real de YouTube con NewPipeExtractor (`YouTubeSearchApi`) y
 * expone las acciones locales (suscripciones y "Me gusta").
 *
 * - "Todo" combina suscripciones, intereses recientes y descubrimiento rotativo.
 * - Cada pastilla usa el buscador general de YouTube (o un kiosco oficial).
 * - Suscripciones y Biblioteca leen la persistencia local de [TubePrefs].
 */
class TubeViewModel(application: Application) : AndroidViewModel(application) {

    private val prefs = TubePrefs(application)

    private val _state = MutableStateFlow(FeedUiState())
    val state: StateFlow<FeedUiState> = _state.asStateFlow()

    private val _externalLink = MutableStateFlow<TubeLinkRequest?>(null)
    internal val externalLink = _externalLink.asStateFlow()

    internal fun receiveExternalLink(request: TubeLinkRequest) {
        _externalLink.value = request
    }

    internal fun isCurrentExternalLink(request: TubeLinkRequest) = _externalLink.value === request

    internal fun finishExternalLink(request: TubeLinkRequest) {
        if (isCurrentExternalLink(request)) _externalLink.value = null
    }

    private val _subscriptions = MutableStateFlow(prefs.subscriptions())
    val subscriptions: StateFlow<List<TubeSubscription>> = _subscriptions.asStateFlow()

    private val _likedIds = MutableStateFlow(prefs.likedVideos().map { it.id }.toSet())
    val likedIds: StateFlow<Set<String>> = _likedIds.asStateFlow()

    private val downloads = DownloadsStore.getDownloads(application)
    val downloadedVariants: StateFlow<Set<String>> = downloads
        .map { list ->
            list.filter { File(it.localPath).isFile }
                .map { tubeDownloadWorkName(it.videoId, !it.isVideo) }.toSet()
        }
        .flowOn(Dispatchers.IO)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    private var loadJob: Job? = null

    private val cache = object : LinkedHashMap<String, CacheEntry>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CacheEntry>?): Boolean = size > 48
    }

    init {
        viewModelScope.launch(Dispatchers.IO) {
            val root = application.getExternalFilesDir(Environment.DIRECTORY_MUSIC) ?: File(application.filesDir, "music")
            val directory = File(root, "SpotTube")
            try {
                for (download in downloads.first()) {
                    download.legacyTubeSibling(directory)?.let { DownloadsStore.restoreDownload(application, it) }
                }
            } catch (e: IOException) {
                android.util.Log.w("NuvoxTube", "No se pudieron recuperar las variantes anteriores", e)
            }
        }
        viewModelScope.launch {
            downloads.collect { records ->
                _state.update { state ->
                    if (state.mode == FeedMode.LIBRARY && state.librarySection == LibrarySection.DOWNLOADS) {
                        val downloaded = records.map { it.toTubeVideo() }
                        state.copy(items = downloaded, error = if (downloaded.isEmpty()) EMPTY_DOWNLOADS else null)
                    } else state
                }
            }
        }
    }

    fun ensureLoaded() {
        if (_state.value.items.isEmpty() && !_state.value.isLoading) {
            loadChip("Todo")
        }
    }

    fun loadChip(chip: String) {
        load(query = "", chip = chip, mode = FeedMode.HOME)
    }

    fun search(query: String) {
        val clean = query.trim()
        if (clean.isEmpty()) {
            loadChip("Todo")
        } else {
            load(query = clean, chip = _state.value.selectedChip, mode = FeedMode.HOME)
        }
    }

    fun setMode(mode: FeedMode) {
        val current = _state.value
        when (mode) {
            FeedMode.HOME -> load("", current.selectedChip, mode)
            FeedMode.SHORTS -> load("", _state.value.selectedChip, mode)
            FeedMode.SUBSCRIPTIONS -> load("", _state.value.selectedChip, mode)
            FeedMode.LIBRARY -> load("", _state.value.selectedChip, mode, current.librarySection)
        }
    }

    /** Cambia entre "Me gusta" e "Historial" dentro de Biblioteca. */
    fun showLibrarySection(section: LibrarySection) {
        if (_state.value.librarySection == section && _state.value.mode == FeedMode.LIBRARY) return
        load("", _state.value.selectedChip, FeedMode.LIBRARY, section)
    }

    fun clearHistory() {
        prefs.clearHistory()
        if (_state.value.mode == FeedMode.LIBRARY && _state.value.librarySection == LibrarySection.HISTORY) {
            reloadCurrent()
        }
    }

    fun deleteDownload(video: TubeVideo) {
        viewModelScope.launch {
            val item = downloads.first().find { it.videoId == video.id && it.localPath == video.localPath }
            if (item != null && !DownloadsStore.deleteDownloadedFile(getApplication(), item)) {
                android.widget.Toast.makeText(getApplication(), "No se pudo eliminar la descarga", android.widget.Toast.LENGTH_SHORT).show()
                return@launch
            }
            if (_state.value.mode == FeedMode.LIBRARY && _state.value.librarySection == LibrarySection.DOWNLOADS) {
                reloadCurrent()
            }
        }
    }

    fun refresh() = retry()

    fun retry() {
        val current = _state.value
        synchronized(cache) { cache.clear() }
        load(current.query, current.selectedChip, current.mode, current.librarySection)
    }

    /** Registra el video en el historial local (se llama al empezar a verlo). */
    fun recordPlayed(video: TubeVideo) {
        if (!TubeSettings(getApplication()).pauseHistory) prefs.recordHistory(video)
    }

    // --- Acciones locales ---

    /** Devuelve `true` si el canal quedó suscripto. */
    fun toggleSubscription(video: TubeVideo): Boolean {
        val subscribed = prefs.toggleSubscription(video)
        _subscriptions.value = prefs.subscriptions()
        if (_state.value.mode == FeedMode.SUBSCRIPTIONS) reloadCurrent()
        return subscribed
    }

    /** Devuelve `true` si el video quedó marcado con "Me gusta". */
    fun toggleLike(video: TubeVideo): Boolean {
        val liked = prefs.toggleLike(video)
        _likedIds.value = prefs.likedVideos().map { it.id }.toSet()
        if (_state.value.mode == FeedMode.LIBRARY) reloadCurrent()
        return liked
    }

    // --- Carga ---

    private fun reloadCurrent() {
        val current = _state.value
        load(current.query, current.selectedChip, current.mode, current.librarySection)
    }

    private fun load(
        query: String,
        chip: String,
        mode: FeedMode,
        librarySection: LibrarySection = _state.value.librarySection
    ) {
        loadJob?.cancel()
        _state.update {
            it.copy(
                isLoading = true,
                error = null,
                items = if (it.mode == mode && it.librarySection == librarySection) it.items else emptyList(),
                selectedChip = chip,
                query = query,
                mode = mode,
                librarySection = librarySection
            )
        }
        loadJob = viewModelScope.launch {
            val outcome = withContext(Dispatchers.IO) {
                try {
                    Result.success(fetch(query = query, chip = chip, mode = mode, section = librarySection))
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Result.failure(e)
                }
            }
            val showDownloads = mode == FeedMode.LIBRARY && librarySection == LibrarySection.DOWNLOADS
            val items = outcome.getOrNull().orEmpty().distinctBy { if (showDownloads) it.localPath else it.id }
            val failed = outcome.isFailure

            android.util.Log.d(
                "NuvoxTubeFeed",
                "mode=$mode chip=$chip query=\"$query\" -> ${items.size} videos" +
                    items.firstOrNull()?.let { " (1º: ${it.title})" }.orEmpty()
            )

            if (failed) {
                YouTubeSearchApi.logError("feed $mode/$chip", outcome.exceptionOrNull()!!)
            }

            _state.update {
                it.copy(
                    items = items,
                    isLoading = false,
                    error = when {
                        items.isNotEmpty() -> null
                        failed -> "No se pudieron cargar los videos. Revisa tu conexión."
                        mode == FeedMode.SUBSCRIPTIONS ->
                            "Todavía no sigues ningún canal. Suscribite desde un video para ver sus novedades aquí."
                        mode == FeedMode.LIBRARY ->
                            when (librarySection) {
                                LibrarySection.HISTORY -> "Todavía no viste ningún video."
                                LibrarySection.LIKED -> "Todavía no marcaste ningún video con \"Me gusta\"."
                                LibrarySection.DOWNLOADS -> EMPTY_DOWNLOADS
                            }
                        mode == FeedMode.SHORTS ->
                            "No encontramos Shorts disponibles."
                        query.isNotBlank() ->
                            "No encontramos resultados para \"$query\"."
                        else -> "No hay videos para esta categoría."
                    }
                )
            }
        }
    }

    private suspend fun fetch(
        query: String,
        chip: String,
        mode: FeedMode,
        section: LibrarySection
    ): List<TubeVideo> =
        when (mode) {
            FeedMode.LIBRARY -> when (section) {
                LibrarySection.LIKED -> prefs.likedVideos()
                LibrarySection.HISTORY -> prefs.history()
                LibrarySection.DOWNLOADS -> loadDownloads()
            }

            FeedMode.SUBSCRIPTIONS -> subscriptionsFeed()

            FeedMode.SHORTS -> {
                cached("shorts:${if (query.isBlank()) "" else query}") {
                    runInterruptible { YouTubeSearchApi.searchShorts(query) }
                }
            }

            FeedMode.HOME -> if (query.isNotBlank()) {
                cached("search:$query") { runInterruptible { YouTubeSearchApi.searchVideos(query) } }
            } else {
                chipVideos(chip)
            }
        }

    private suspend fun loadDownloads(): List<TubeVideo> {
        val list = DownloadsStore.getDownloads(getApplication()).first()
        return list.map { it.toTubeVideo() }
    }

    private suspend fun chipVideos(chip: String): List<TubeVideo> = when (chip) {
        "Todo" -> rankTubeHome(cached("home") { mixedHome() }, prefs.likedVideos(), prefs.history())
        "Musica" -> cached("chip:musica") { YouTubeSearchApi.searchVideos("música") }
        "Novedades" -> cached("chip:novedades") { YouTubeSearchApi.searchVideos("noticias de hoy") }
        "En directo" -> cached("chip:live") { kioskOrSearch("live", "en vivo") }
        "Videojuegos" -> cached("chip:gaming") { kioskOrSearch("trending_gaming", "videojuegos") }
        "Infantil" -> cached("chip:infantil") { YouTubeSearchApi.searchVideos("videos infantiles") }
        "Programacion" -> cached("chip:programacion") {
            YouTubeSearchApi.searchVideos("programación tutorial")
        }
        "Podcasts" -> cached("chip:podcasts") {
            kioskOrSearch("trending_podcasts_episodes", "podcast")
        }
        else -> cached("chip:$chip") { YouTubeSearchApi.searchVideos(chip) }
    }

    /**
     * Construye un Home dinámico sin requerir login:
     * combina novedades de suscripciones, intereses recientes (historial/Me gusta)
     * y categorías de descubrimiento rotativas en cada recarga.
     */
    private suspend fun mixedHome(): List<TubeVideo> = coroutineScope {
        val subs = prefs.subscriptions().shuffled().take(2)
        val interestSeeds = (prefs.history().take(8) + prefs.likedVideos().take(8))
            .map { it.channel.trim() }
            .filter { it.isNotBlank() }
            .distinct()
            .shuffled()
            .take(2)

        val discoveryQueries = DISCOVERY_POOL.shuffled().take(3)

        val jobs = mutableListOf<kotlinx.coroutines.Deferred<List<TubeVideo>>>()

        // 1. Novedades de canales suscriptos
        for (sub in subs) {
            jobs += async(Dispatchers.IO) {
                runCatching {
                    if (sub.channelUrl.isNotBlank()) {
                        YouTubeSearchApi.channelVideos(sub.channelUrl, limit = 6)
                    } else {
                        YouTubeSearchApi.searchVideos(sub.channel, limit = 6)
                    }
                }.onFailure { YouTubeSearchApi.logError("home/sub ${sub.channel}", it) }
                    .getOrDefault(emptyList())
            }
        }

        // 2. Relacionados a canales vistos o con Me gusta
        for (seed in interestSeeds) {
            jobs += async(Dispatchers.IO) {
                runCatching { YouTubeSearchApi.searchVideos(seed, limit = 8) }
                    .onFailure { YouTubeSearchApi.logError("home/seed $seed", it) }
                    .getOrDefault(emptyList())
            }
        }

        // 3. Tendencias + descubrimiento variado
        jobs += async(Dispatchers.IO) {
            kioskOrSearch("Trending", "tendencias hoy").shuffled().take(12)
        }
        for (query in discoveryQueries) {
            jobs += async(Dispatchers.IO) {
                runCatching { YouTubeSearchApi.searchVideos(query, limit = 10) }
                    .onFailure { YouTubeSearchApi.logError("home/$query", it) }
                    .getOrDefault(emptyList())
            }
        }

        val lists = jobs.awaitAll().map { it.shuffled() }.shuffled()

        val result = mutableListOf<TubeVideo>()
        val seenIds = mutableSetOf<String>()
        val seenTitles = mutableSetOf<String>()
        var index = 0
        while (result.size < HOME_LIMIT && lists.any { index < it.size }) {
            for (list in lists) {
                val item = list.getOrNull(index) ?: continue
                if (!seenIds.add(item.id)) continue
                val titleKey = YouTubeSearchApi.normalizedTitle(item.title)
                if (!seenTitles.add(titleKey)) continue
                result += item
                if (result.size >= HOME_LIMIT) break
            }
            index++
        }
        result
    }

    private suspend fun subscriptionsFeed(): List<TubeVideo> = coroutineScope {
        val subs = prefs.subscriptions()
        if (subs.isEmpty()) return@coroutineScope emptyList()

        val collected = mutableListOf<TubeVideo>()
        for (batch in subs.take(MAX_SUBSCRIPTION_CHANNELS).chunked(SUBSCRIPTION_BATCH_SIZE)) {
            val batchVideos = batch.map { sub ->
                async(Dispatchers.IO) {
                    runCatching {
                        if (sub.channelUrl.isNotBlank()) {
                            YouTubeSearchApi.channelVideos(sub.channelUrl, limit = 6)
                        } else {
                            YouTubeSearchApi.searchVideos(sub.channel, limit = 6)
                        }
                    }.onFailure {
                        YouTubeSearchApi.logError("suscripción ${sub.channel}", it)
                    }.getOrDefault(emptyList())
                }
            }.awaitAll().flatten()
            collected += batchVideos
        }
        collected.distinctBy { it.id }
    }

    private fun kioskOrSearch(kioskId: String, fallbackQuery: String): List<TubeVideo> {
        val kiosk = runCatching { YouTubeSearchApi.kioskVideos(kioskId) }
            .onFailure { YouTubeSearchApi.logError("kiosco $kioskId", it) }
            .getOrDefault(emptyList())
        return kiosk.ifEmpty { YouTubeSearchApi.searchVideos(fallbackQuery) }
    }

    private suspend fun cached(
        key: String,
        loader: suspend () -> List<TubeVideo>
    ): List<TubeVideo> {
        val now = System.currentTimeMillis()
        synchronized(cache) {
            val entry = cache[key]
            if (entry != null && now - entry.loadedAtMs < CACHE_TTL_MS) return entry.items
            cache.remove(key)
        }

        val items = loader()
        if (items.isNotEmpty()) synchronized(cache) { cache[key] = CacheEntry(items, now) }
        return items
    }

    private data class CacheEntry(val items: List<TubeVideo>, val loadedAtMs: Long)

    private companion object {
        const val EMPTY_DOWNLOADS = "Todavía no descargaste ningún video o audio."
        const val HOME_LIMIT = 40
        const val MAX_SUBSCRIPTION_CHANNELS = 30
        const val SUBSCRIPTION_BATCH_SIZE = 6
        const val CACHE_TTL_MS = 10 * 60 * 1000L

        val DISCOVERY_POOL = listOf(
            "documental completo",
            "ciencia y tecnología",
            "curiosidades del mundo",
            "entrevistas podcast",
            "resumen partidos fútbol",
            "historia documental",
            "cine análisis",
            "videojuegos novedades",
            "música en vivo",
            "programación y tecnología"
        )
    }
}
