package com.marco.nuvox.data

import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Historial de reproducción local, aislado por perfil (solo si la plataforma informa un perfil):
 *  - Cada cuenta guardada tiene su propio DataStore ("nuvox_recents_<id>").
 *  - El Modo sin cuenta (invitado) usa uno aparte ("nuvox_recents_guest") que se vacía
 *    al entrar y al salir del modo invitado, para que siempre arranque limpio.
 *  - El archivo viejo compartido ("nuvox_recents") se migra a la primera cuenta que quede
 *    activa después de actualizar, y después se vacía.
 *  - Si nadie llama a [setActiveProfile] (por ejemplo la versión de escritorio, que no tiene
 *    perfiles), se sigue usando el archivo compartido "nuvox_recents", igual que antes.
 */
@OptIn(ExperimentalCoroutinesApi::class)
object RecentsStore {
    private const val LEGACY_NAME = "nuvox_recents"
    private const val GUEST_NAME = "nuvox_recents_guest"

    private val RECENTS_KEY = stringPreferencesKey("recents_json")
    private const val MAX_RECENTS = 20
    private val json = Json { ignoreUnknownKeys = true }
    private val migrationMutex = Mutex()

    private fun nameFor(accountId: String?): String =
        if (accountId == null) GUEST_NAME
        else "nuvox_recents_" + accountId.replace(Regex("[^A-Za-z0-9_]"), "_")

    private fun dsFor(context: Any, accountId: String?) =
        NuvoxDataStores.get(context, nameFor(accountId))

    private fun legacyDs(context: Any) = NuvoxDataStores.get(context, LEGACY_NAME)

    /** Perfil null = nadie informó perfil (escritorio): se usa el archivo compartido de siempre. */
    private fun dsForProfile(context: Any, profile: ProfileKey?) =
        if (profile == null) legacyDs(context) else dsFor(context, profile.accountId)

    private fun decode(raw: String?): List<RecentSong> {
        if (raw == null) return emptyList()
        return try {
            json.decodeFromString<List<RecentSong>>(raw)
        } catch (e: Exception) {
            emptyList()
        }
    }

    /** Perfil activo. accountId = null significa modo invitado. */
    class ProfileKey(val accountId: String?)

    // null = nadie informó un perfil (escritorio): se usa el archivo compartido sin aislar.
    // En Android, AppSettings.init lo publica antes de que se use el historial.
    private val activeProfile = MutableStateFlow<ProfileKey?>(null)

    /** Lo llama :app cada vez que cambia la cuenta activa (o al iniciar). */
    fun setActiveProfile(accountId: String?) {
        activeProfile.value = ProfileKey(accountId)
    }

    /** Perfil activo como flujo, para stores que se aíslan igual (ej. [SearchRecentsStore]). */
    val activeProfileFlow: Flow<ProfileKey?> get() = activeProfile

    /** Perfil activo en este momento (null = nadie informó perfil, escritorio). */
    fun currentProfile(): ProfileKey? = activeProfile.value

    /** Pasa el historial del archivo viejo compartido al perfil indicado (una sola vez). */
    private suspend fun migrateLegacyInto(context: Any, accountId: String) {
        migrationMutex.withLock {
            val legacyRaw = legacyDs(context).data.first()[RECENTS_KEY] ?: return
            val legacy = decode(legacyRaw)
            if (legacy.isNotEmpty()) {
                dsFor(context, accountId).edit { prefs ->
                    val current = decode(prefs[RECENTS_KEY])
                    val merged = (current + legacy).distinctBy { it.videoId }.take(MAX_RECENTS)
                    prefs[RECENTS_KEY] = json.encodeToString(merged)
                }
            }
            legacyDs(context).edit { prefs -> prefs.remove(RECENTS_KEY) }
        }
    }

    /** Historial del perfil activo; se actualiza solo al cambiar de cuenta o pasar a invitado. */
    fun getRecents(context: Any): Flow<List<RecentSong>> {
        return activeProfile.flatMapLatest { profile ->
            val accountId = profile?.accountId
            flow {
                if (accountId != null) migrateLegacyInto(context, accountId)
                emitAll(dsForProfile(context, profile).data.map { prefs -> decode(prefs[RECENTS_KEY]) })
            }
        }
    }

    suspend fun addRecent(context: Any, song: RecentSong) {
        dsForProfile(context, activeProfile.value).edit { prefs ->
            val current = decode(prefs[RECENTS_KEY])

            // Saca duplicados de la misma canción y la vuelve a poner primera
            val updated = listOf(song) + current.filter { it.videoId != song.videoId }
            prefs[RECENTS_KEY] = json.encodeToString(updated.take(MAX_RECENTS))
        }
    }

    internal suspend fun restoreRecents(context: Any, songs: List<RecentSong>): Int {
        if (songs.isEmpty()) return 0
        var imported = 0
        dsForProfile(context, activeProfile.value).edit { prefs ->
            val current = json.decodeFromString<List<RecentSong>>(prefs[RECENTS_KEY] ?: "[]")
            val merged = (current + songs).sortedByDescending { it.playedAt }
                .distinctBy { it.videoId }.take(MAX_RECENTS)
            imported = merged.count { it !in current }
            if (merged != current) prefs[RECENTS_KEY] = json.encodeToString(merged)
        }
        return imported
    }

    /**
     * Borra el historial de reproducción del perfil activo (Ajustes > Privacidad).
     * getRecents() ya devuelve lista vacía cuando la clave no existe.
     */
    suspend fun clearRecents(context: Any) {
        dsForProfile(context, activeProfile.value).edit { prefs ->
            prefs.remove(RECENTS_KEY)
        }
        SearchRecentsStore.clearProfile(context, activeProfile.value)
    }

    /** Vacía el historial del modo invitado (se llama al entrar y al salir del modo). */
    suspend fun clearGuestRecents(context: Any) {
        dsFor(context, null).edit { prefs -> prefs.remove(RECENTS_KEY) }
        SearchRecentsStore.clearProfile(context, ProfileKey(null))
    }

    /** Borra el historial de una cuenta que se elimina de la app. */
    suspend fun clearAccountRecents(context: Any, accountId: String) {
        dsFor(context, accountId).edit { prefs -> prefs.remove(RECENTS_KEY) }
        SearchRecentsStore.clearProfile(context, ProfileKey(accountId))
    }
}
