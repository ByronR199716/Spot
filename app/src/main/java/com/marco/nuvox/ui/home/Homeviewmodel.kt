package com.nuvox.app.ui.home // TODO: ajustá al package real

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

// ---------------------------------------------------------------------------
// Modelos mínimos. Reemplazalos por los que ya tenga Nuvox.
// ---------------------------------------------------------------------------
data class HomeItem(
    val id: String,
    val title: String,
    val subtitle: String? = null,
    val imageUrl: String? = null,
)

data class HomeData(
    val recents: List<HomeItem> = emptyList(),
    val mixes: List<HomeItem> = emptyList(),
    val trending: List<HomeItem> = emptyList(),
    val podcasts: List<HomeItem> = emptyList(),
)

sealed interface HomeUiState {
    data object Loading : HomeUiState
    data class Success(val data: HomeData) : HomeUiState
    data class Error(val message: String) : HomeUiState
}

// ---------------------------------------------------------------------------
// Repositorios: usá los reales (nombres/firmas son supuestos).
// ---------------------------------------------------------------------------
interface RecentsRepository { suspend fun getRecents(): List<HomeItem> }
interface MixesRepository { suspend fun getMixes(): List<HomeItem> }
interface TrendingRepository { suspend fun getTrending(): List<HomeItem> }
interface PodcastsRepository { suspend fun getPodcasts(): List<HomeItem> }

class HomeViewModel(
    private val recentsRepository: RecentsRepository,
    private val mixesRepository: MixesRepository,
    private val trendingRepository: TrendingRepository,
    private val podcastsRepository: PodcastsRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow<HomeUiState>(HomeUiState.Loading)
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    private var loadJob: Job? = null

    init {
        loadHome()
    }

    /**
     * Carga TODAS las secciones en paralelo. El tiempo total pasa a ser el de la
     * petición más lenta en vez de la suma de todas.
     */
    fun loadHome() {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _uiState.value = HomeUiState.Loading

            // coroutineScope espera a que terminen todos los async hijos.
            // Cada async va envuelto en `safe` para que, si falla una sección,
            // las demás igual se muestren.
            val results = coroutineScope {
                val recents = async(Dispatchers.IO) { safe { recentsRepository.getRecents() } }
                val mixes = async(Dispatchers.IO) { safe { mixesRepository.getMixes() } }
                val trending = async(Dispatchers.IO) { safe { trendingRepository.getTrending() } }
                val podcasts = async(Dispatchers.IO) { safe { podcastsRepository.getPodcasts() } }

                // Los tipos son iguales (Result<List<HomeItem>>), así que awaitAll
                // los resuelve a la vez y devuelve la lista en el mismo orden.
                // (si tus tipos difieren, usá .await() individual: sigue siendo paralelo
                // porque los async ya arrancaron)
                listOf(recents, mixes, trending, podcasts).awaitAll()
            }

            val (recents, mixes, trending, podcasts) = results

            _uiState.value = if (results.all { it.isFailure }) {
                HomeUiState.Error(
                    results.firstNotNullOfOrNull { it.exceptionOrNull()?.message }
                        ?: "No se pudo cargar el contenido"
                )
            } else {
                HomeUiState.Success(
                    HomeData(
                        recents = recents.getOrDefault(emptyList()),
                        mixes = mixes.getOrDefault(emptyList()),
                        trending = trending.getOrDefault(emptyList()),
                        podcasts = podcasts.getOrDefault(emptyList()),
                    )
                )
            }
        }
    }

    // -- helpers -------------------------------------------------------------

    /** runCatching que NO se traga la CancellationException (rompería la cancelación estructurada). */
    private suspend inline fun <T> safe(crossinline block: suspend () -> T): Result<T> =
        try {
            Result.success(block())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }

    /**
     * Factory manual (sin Hilt). Usala donde instancies el ViewModel:
     *   viewModel(factory = HomeViewModel.Factory(recentsRepo, mixesRepo, trendingRepo, podcastsRepo))
     * Si ya tenés otro mecanismo de DI (Koin, ServiceLocator, AppContainer), usá ese
     * y borrá esta clase.
     */
    class Factory(
        private val recentsRepository: RecentsRepository,
        private val mixesRepository: MixesRepository,
        private val trendingRepository: TrendingRepository,
        private val podcastsRepository: PodcastsRepository,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            HomeViewModel(recentsRepository, mixesRepository, trendingRepository, podcastsRepository) as T
    }
}