package com.marco.nuvox.data

import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

object SearchHistoryStore {
    private val HISTORY_KEY = stringPreferencesKey("search_history_json")
    private const val MAX_HISTORY = 15
    private val json = Json { ignoreUnknownKeys = true }

    private fun ds(context: Any) = NuvoxDataStores.get(context, "nuvox_search_history")

    fun getRecentSearches(context: Any): Flow<List<String>> {
        return ds(context).data.map { prefs ->
            val raw = prefs[HISTORY_KEY] ?: return@map emptyList()
            try {
                json.decodeFromString<List<String>>(raw)
            } catch (e: Exception) {
                emptyList()
            }
        }
    }

    suspend fun addSearch(context: Any, query: String) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return

        ds(context).edit { prefs ->
            val raw = prefs[HISTORY_KEY]
            val current = if (raw != null) {
                try { json.decodeFromString<List<String>>(raw) } catch (e: Exception) { emptyList() }
            } else emptyList()

            // Saca duplicados (sin importar mayúsculas) y pone la búsqueda nueva primero
            val updated = listOf(trimmed) + current.filter { !it.equals(trimmed, ignoreCase = true) }
            prefs[HISTORY_KEY] = json.encodeToString(updated.take(MAX_HISTORY))
        }
    }

    suspend fun removeSearch(context: Any, query: String) {
        ds(context).edit { prefs ->
            val raw = prefs[HISTORY_KEY] ?: return@edit
            val current = try {
                json.decodeFromString<List<String>>(raw)
            } catch (e: Exception) {
                return@edit
            }
            val updated = current.filterNot { it.equals(query, ignoreCase = true) }
            prefs[HISTORY_KEY] = json.encodeToString(updated)
        }
    }

    suspend fun clearSearches(context: Any) {
        ds(context).edit { prefs ->
            prefs[HISTORY_KEY] = json.encodeToString(emptyList<String>())
        }
    }
}
