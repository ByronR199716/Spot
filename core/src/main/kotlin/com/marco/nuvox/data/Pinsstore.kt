package com.marco.nuvox.data

import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

const val MAX_PINNED_ITEMS = 4

@Serializable
enum class PinnedItemType { PLAYLIST, SONG, CREATOR, DOWNLOAD }

@Serializable
data class PinnedItem(
    val id: String,
    val type: PinnedItemType,
    val title: String,
    val subtitle: String,
    val thumbnail: String,
    val pinnedAt: Long
)

/** Convierte un ítem pineado de tipo canción/descarga en algo reproducible. */
fun PinnedItem.toSearchResult() = SearchResult(
    videoId = id,
    title = title,
    artist = subtitle,
    thumbnail = thumbnail,
    duration = 0,
    durationText = "",
    publishedTime = "",
    views = ""
)

enum class PinResult { PINNED, UNPINNED, LIMIT_REACHED }

object PinsStore {
    private val PINS_KEY = stringPreferencesKey("pinned_items_json")
    private val json = Json { ignoreUnknownKeys = true }

    private fun ds(context: Any) = NuvoxDataStores.get(context, "nuvox_pins")

    fun getPins(context: Any): Flow<List<PinnedItem>> {
        return ds(context).data.map { prefs ->
            val raw = prefs[PINS_KEY] ?: return@map emptyList()
            try {
                json.decodeFromString<List<PinnedItem>>(raw).sortedByDescending { it.pinnedAt }
            } catch (e: Exception) {
                emptyList()
            }
        }
    }

    /**
     * Pinea o despinea un ítem (identificado por id+type, no solo id, para que un mismo
     * videoId pueda estar pineado como SONG y como DOWNLOAD sin pisarse).
     * - Si ya estaba pineado: lo saca, devuelve UNPINNED.
     * - Si no estaba pineado y ya hay MAX_PINNED_ITEMS: no hace nada, devuelve LIMIT_REACHED.
     * - Si no estaba pineado y hay lugar: lo agrega, devuelve PINNED.
     */
    suspend fun togglePin(context: Any, item: PinnedItem): PinResult {
        var result = PinResult.PINNED
        ds(context).edit { prefs ->
            val raw = prefs[PINS_KEY]
            val current = if (raw != null) {
                try {
                    json.decodeFromString<List<PinnedItem>>(raw)
                } catch (e: Exception) {
                    emptyList()
                }
            } else {
                emptyList()
            }

            val alreadyPinned = current.any { it.id == item.id && it.type == item.type }
            val updated = when {
                alreadyPinned -> {
                    result = PinResult.UNPINNED
                    current.filterNot { it.id == item.id && it.type == item.type }
                }
                current.size >= MAX_PINNED_ITEMS -> {
                    result = PinResult.LIMIT_REACHED
                    current
                }
                else -> {
                    result = PinResult.PINNED
                    current + item
                }
            }
            prefs[PINS_KEY] = json.encodeToString(updated)
        }
        return result
    }

    fun isPinned(pins: List<PinnedItem>, id: String, type: PinnedItemType): Boolean {
        return pins.any { it.id == id && it.type == type }
    }
}
