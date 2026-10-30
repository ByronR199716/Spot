package com.marco.nuvox.data

import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

// Persiste:
// 1. La lista de lanzamientos "nuevos" a mostrar en la UI (ej. una sección
//    "Novedades" en Home) — ya filtrada, no todo lo que se encontró.
// 2. El set de browseId que YA se mostraron como nuevo alguna vez, para no
//    repetir el mismo álbum/single en cada corrida diaria del worker.
// 3. Si ya existe una "línea de base" — ver comentario en
//    recordFetchedReleases() sobre por qué hace falta.
// 4. El timestamp de la última corrida exitosa (para mostrar algo como
//    "última actualización: hace 3 horas" si se quiere en la UI).
//
// Vive en :core. DataStore "nuvox_new_releases" (mismo archivo de siempre en
// Android, vía NuvoxDataStores). `context: Any`: en Android es el Context, en
// PC una carpeta (File) o NuvoxDataStores.baseDir.
object NewReleasesStore {
    private fun ds(context: Any) = NuvoxDataStores.get(context, "nuvox_new_releases")

    private val RELEASES_KEY = stringPreferencesKey("new_releases_list")
    private val SEEN_IDS_KEY = stringPreferencesKey("seen_release_ids")
    private val LAST_RUN_KEY = longPreferencesKey("last_run_epoch_ms")
    private val HAS_BASELINE_KEY = booleanPreferencesKey("has_baseline")

    // Tope de ids "vistos" que se guardan, para que el set no crezca para
    // siempre. Se recorta por antigüedad de inserción (los más viejos se
    // van primero).
    private const val MAX_SEEN_IDS = 500

    fun getNewReleases(context: Any): Flow<List<NewRelease>> =
        ds(context).data.map { prefs ->
            val json = prefs[RELEASES_KEY] ?: "[]"
            try {
                Json.decodeFromString<List<NewRelease>>(json)
            } catch (e: Exception) {
                emptyList()
            }
        }

    fun getLastRunEpochMs(context: Any): Flow<Long?> =
        ds(context).data.map { prefs -> prefs[LAST_RUN_KEY] }

    // Llamado por NewReleasesWorker con TODOS los lanzamientos que encontró
    // esta corrida (no solo los nuevos). Filtra contra lo ya visto, guarda
    // el resultado filtrado como "novedades" a mostrar, y actualiza el set
    // de vistos — todo en una sola transacción de DataStore. Devuelve solo
    // los que son de verdad nuevos, por si el worker quiere loguear/notificar.
    suspend fun recordFetchedReleases(context: Any, fetched: List<NewRelease>): List<NewRelease> {
        var freshOnly: List<NewRelease> = emptyList()
        ds(context).edit { prefs ->
            val hasBaseline = prefs[HAS_BASELINE_KEY] ?: false

            val currentSeenJson = prefs[SEEN_IDS_KEY] ?: "[]"
            val currentSeen = try {
                Json.decodeFromString<List<String>>(currentSeenJson)
            } catch (e: Exception) {
                emptyList()
            }
            val currentSeenSet = currentSeen.toSet()

            freshOnly = if (!hasBaseline) {
                // Primera corrida de la app: no hay línea de base todavía, así
                // que TODO lo que encontramos ahora se toma como "ya conocido"
                // (se guarda en seen) pero NO se muestra como "nuevo" — si no,
                // el usuario vería de golpe toda la discografía de cada artista
                // como si fuera lanzamiento reciente.
                emptyList()
            } else {
                fetched.filterNot { it.browseId in currentSeenSet }
            }

            val updatedSeen = (currentSeen + fetched.map { it.browseId })
                .distinct()
                .takeLast(MAX_SEEN_IDS)

            prefs[SEEN_IDS_KEY] = Json.encodeToString(updatedSeen)
            prefs[RELEASES_KEY] = Json.encodeToString(freshOnly)
            prefs[LAST_RUN_KEY] = System.currentTimeMillis()
            prefs[HAS_BASELINE_KEY] = true
        }
        return freshOnly
    }
}
