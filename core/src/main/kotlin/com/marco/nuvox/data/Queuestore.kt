package com.marco.nuvox.data

import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.marco.nuvox.player.RepeatMode
import com.marco.nuvox.util.PlatformLog
import kotlinx.coroutines.flow.first
import org.json.JSONArray
import org.json.JSONObject

// Persistencia de la cola de reproducción (DataStore "playback_queue_store").
// Los campos de SearchResult que se guardan: videoId, title, artist,
// thumbnail, duration (Int), durationText, publishedTime y views (String).
// Si SearchResult cambia, ajustar save() y restore() juntos.

object QueueStore {
    private val KEY_QUEUE_JSON = stringPreferencesKey("queue_json")
    private val KEY_CURRENT_INDEX = intPreferencesKey("current_index")
    private val KEY_SHUFFLE_ENABLED = booleanPreferencesKey("shuffle_enabled")
    private val KEY_REPEAT_MODE = stringPreferencesKey("repeat_mode")

    private fun ds(context: Any) = NuvoxDataStores.get(context, "playback_queue_store")

    data class RestoredState(
        val queue: List<SearchResult>,
        val currentIndex: Int,
        val shuffleEnabled: Boolean,
        val repeatMode: RepeatMode
    )

    suspend fun save(
        context: Any,
        queue: List<SearchResult>,
        currentIndex: Int,
        shuffleEnabled: Boolean,
        repeatMode: RepeatMode
    ) {
        val jsonArray = JSONArray()
        queue.forEach { song ->
            val obj = JSONObject()
            obj.put("videoId", song.videoId)
            obj.put("title", song.title)
            obj.put("artist", song.artist)
            obj.put("thumbnail", song.thumbnail)
            obj.put("duration", song.duration)
            obj.put("durationText", song.durationText)
            obj.put("publishedTime", song.publishedTime)
            obj.put("views", song.views)
            jsonArray.put(obj)
        }

        ds(context).edit { prefs ->
            prefs[KEY_QUEUE_JSON] = jsonArray.toString()
            prefs[KEY_CURRENT_INDEX] = currentIndex
            prefs[KEY_SHUFFLE_ENABLED] = shuffleEnabled
            prefs[KEY_REPEAT_MODE] = repeatMode.name
        }
    }

    suspend fun restore(context: Any): RestoredState? {
        val prefs = ds(context).data.first()
        val jsonString = prefs[KEY_QUEUE_JSON] ?: return null

        val jsonArray = try {
            JSONArray(jsonString)
        } catch (e: Exception) {
            PlatformLog.e("NuvoxPlayback", "JSON de cola guardado corrupto, se descarta: ${e.message}")
            return null
        }

        val queue = mutableListOf<SearchResult>()
        for (i in 0 until jsonArray.length()) {
            val obj = jsonArray.getJSONObject(i)
            queue.add(
                SearchResult(
                    videoId = obj.getString("videoId"),
                    title = obj.getString("title"),
                    artist = obj.getString("artist"),
                    thumbnail = obj.optString("thumbnail", ""),
                    duration = obj.optInt("duration", 0),
                    durationText = obj.optString("durationText", ""),
                    publishedTime = obj.optString("publishedTime", ""),
                    views = obj.optString("views", "")
                )
            )
        }

        val currentIndex = prefs[KEY_CURRENT_INDEX] ?: -1
        val shuffleEnabled = prefs[KEY_SHUFFLE_ENABLED] ?: false
        val repeatModeName = prefs[KEY_REPEAT_MODE] ?: RepeatMode.OFF.name
        val repeatMode = try {
            RepeatMode.valueOf(repeatModeName)
        } catch (e: Exception) {
            PlatformLog.e("NuvoxPlayback", "repeatMode guardado inválido (\"$repeatModeName\"), uso OFF: ${e.message}")
            RepeatMode.OFF
        }

        return RestoredState(queue, currentIndex, shuffleEnabled, repeatMode)
    }

    suspend fun clear(context: Any) {
        ds(context).edit { it.clear() }
    }
}
