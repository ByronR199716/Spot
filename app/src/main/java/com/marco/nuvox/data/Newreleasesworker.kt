package com.marco.nuvox.data

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import kotlinx.coroutines.flow.first

// Corre una vez por día (programado por NewReleasesScheduler): junta los
// artistas que el usuario ya escucha y les pregunta a YTMusicApi si tienen
// lanzamientos nuevos. Lo nuevo se guarda en NewReleasesStore para que la
// UI lo muestre (ej. una sección "Novedades" en Home).
class NewReleasesWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        return try {
            val artistNames = artistNamesFromPlaylists(applicationContext)
            if (artistNames.isEmpty()) {
                android.util.Log.d(
                    "NuvoxNewReleases",
                    "Sin artistas para chequear (el usuario no tiene canciones guardadas en ninguna playlist todavía)"
                )
                return Result.success()
            }

            val fetched = YTMusicApi.getLatestReleasesForArtists(artistNames)
            val fresh = NewReleasesStore.recordFetchedReleases(applicationContext, fetched)

            android.util.Log.d(
                "NuvoxNewReleases",
                "Worker terminado: ${artistNames.size} artistas chequeados, " +
                        "${fetched.size} lanzamientos totales, ${fresh.size} nuevos detectados"
            )
            Result.success()
        } catch (e: Exception) {
            android.util.Log.e("NuvoxNewReleases", "Fallo el worker de novedades: ${e.message}", e)
            // Retry con backoff exponencial (configurado en NewReleasesScheduler)
            // en vez de success silencioso — puede ser un corte de red puntual,
            // no necesariamente un fallo real que valga la pena ignorar.
            Result.retry()
        }
    }

    // NOTA / DECISIÓN ABIERTA: por ahora la "señal" de qué artistas le
    // interesan al usuario es simplemente el conjunto de artistas de las
    // canciones que ya guardó en sus playlists propias (PlaylistsStore) —
    // es la fuente de datos que ya existe, sin requerir ningún paso extra
    // de "seguir artista". Asume que FavoriteSong tiene un campo `artist`
    // (mismo patrón que SearchResult en YTMusicApi.kt) — ajustar el nombre
    // del campo si no coincide exactamente.
    //
    // Si en el futuro se agrega una lista explícita de "artistas seguidos"
    // o de favoritos sueltos (no solo canciones en playlists), sumar esa
    // fuente aquí también, con distinct() para no duplicar.
    private suspend fun artistNamesFromPlaylists(context: Context): List<String> {
        val playlists = PlaylistsStore.getPlaylists(context).first()
        return playlists
            .flatMap { it.songs }
            .map { it.artist.trim() }
            .filter { it.isNotBlank() }
            .distinct()
    }
}