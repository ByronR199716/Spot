package com.marco.nuvox.data

import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * "Recientes" de la pantalla Buscar (estilo Spotify): solo guarda las canciones que el usuario
 * toca en Buscar para escucharlas. Es independiente de [RecentsStore], que registra todo lo
 * reproducido y alimenta "Escuchados recientemente" en Inicio.
 *
 * Igual que [RecentsStore], está aislado por perfil:
 *  - Cada cuenta tiene su archivo ("nuvox_search_recents_<id>").
 *  - El modo invitado usa "nuvox_search_recents_guest" (se vacía junto con el historial de invitado).
 *  - Si nadie informó perfil (escritorio) se usa "nuvox_search_recents".
 *
 * Kotlin/JVM puro (sin android.*), apto para :core.
 */
@OptIn(ExperimentalCoroutinesApi::class)
object SearchRecentsStore {
    private const val BASE_NAME = "nuvox_search_recents"
    private val RECENTS_KEY = stringPreferencesKey("search_tapped_recents_json")
    private const val MAX_RECENTS = 50
    private val json = Json { ignoreUnknownKeys = true }

    // Scope propio del store: las escrituras no se cancelan si la pantalla sale de la composición.
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private fun nameFor(profile: RecentsStore.ProfileKey?): String = when {
        profile == null -> BASE_NAME
        profile.accountId == null -> BASE_NAME + "_guest"
        else -> BASE_NAME + "_" + profile.accountId.replace(Regex("[^A-Za-z0-9_]"), "_")
    }

    private fun dsFor(context: Any, profile: RecentsStore.ProfileKey?) =
        NuvoxDataStores.get(context, nameFor(profile))

    private fun decode(raw: String?): List<RecentSong> {
        if (raw == null) return emptyList()
        return try {
            json.decodeFromString<List<RecentSong>>(raw)
        } catch (e: Exception) {
            emptyList()
        }
    }

    /** Recientes de Buscar del perfil activo; cambia solo al cambiar de cuenta o pasar a invitado. */
    fun getRecents(context: Any): Flow<List<RecentSong>> =
        RecentsStore.activeProfileFlow.flatMapLatest { profile ->
            dsFor(context, profile).data.map { prefs -> decode(prefs[RECENTS_KEY]) }
        }

    /** Agrega (o sube al primer lugar) una canción que el usuario tocó en Buscar. */
    suspend fun addRecent(context: Any, song: RecentSong) {
        if (song.videoId.isBlank()) return
        dsFor(context, RecentsStore.currentProfile()).edit { prefs ->
            val current = decode(prefs[RECENTS_KEY])
            val updated = listOf(song) + current.filter { it.videoId != song.videoId }
            prefs[RECENTS_KEY] = json.encodeToString(updated.take(MAX_RECENTS))
        }
    }

    /** Igual que [addRecent] pero sin depender del scope de la pantalla que lo llama. */
    fun addRecentInBackground(context: Any, song: RecentSong, onError: (Throwable) -> Unit = {}) {
        appScope.launch {
            try {
                addRecent(context, song)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                onError(e)
            }
        }
    }

    suspend fun removeRecent(context: Any, videoId: String) {
        dsFor(context, RecentsStore.currentProfile()).edit { prefs ->
            val current = decode(prefs[RECENTS_KEY])
            if (current.none { it.videoId == videoId }) return@edit
            prefs[RECENTS_KEY] = json.encodeToString(current.filterNot { it.videoId == videoId })
        }
    }

    fun removeRecentInBackground(context: Any, videoId: String) {
        appScope.launch {
            try {
                removeRecent(context, videoId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                // Sin efecto visible: la fila ya se oculta en pantalla.
            }
        }
    }

    /** Vacía los Recientes de Buscar del perfil activo. */
    suspend fun clearRecents(context: Any) = clearProfile(context, RecentsStore.currentProfile())

    /** Vacía los Recientes de Buscar de un perfil puntual (la usa [RecentsStore] al borrar historiales). */
    suspend fun clearProfile(context: Any, profile: RecentsStore.ProfileKey?) {
        dsFor(context, profile).edit { prefs -> prefs.remove(RECENTS_KEY) }
    }
}