package com.marco.nuvox.data

import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Modelo de una franja del programador de música semanal.
 *
 * @param id          UUID único de la franja.
 * @param dayOfWeek   1 = Lunes … 7 = Domingo (ISO 8601).
 * @param startHour   Hora de inicio (0-23).
 * @param startMinute Minuto de inicio (0-59).
 * @param playlistId  ID de la playlist a reproducir (de PlaylistsStore).
 * @param endHour     Hora de fin (-1 = sin hora de fin).
 * @param endMinute   Minuto de fin.
 * @param endAction   "stop" = parar, "fade" = fundido gradual antes de parar.
 * @param enabled     Si la franja está activa.
 */
data class MusicScheduleSlot(
    val id: String,
    val dayOfWeek: Int,         // 1=Lun … 7=Dom
    val startHour: Int,
    val startMinute: Int,
    val playlistId: String,
    val playlistName: String,
    val endHour: Int = -1,      // -1 = sin fin automático
    val endMinute: Int = 0,
    val endAction: String = "fade", // "stop" | "fade"
    val enabled: Boolean = true
)

/**
 * Store de franjas del programador semanal.
 * Persiste en un archivo JSON en %APPDATA%\Nuvox\.
 * Diseñado para usarse tanto desde :desktop como desde tests.
 */
object MusicScheduleStore {
    private const val FILE_NAME = "music_schedule.json"

    private fun file(dataDir: File): File = File(dataDir.parentFile, FILE_NAME)

    // ─── Lectura ────────────────────────────────────────────────────────────

    fun load(dataDir: File): List<MusicScheduleSlot> {
        val f = file(dataDir)
        if (!f.exists()) return emptyList()
        return try {
            val arr = JSONArray(f.readText(Charsets.UTF_8))
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val id = o.optString("id").takeIf { it.isNotBlank() } ?: return@mapNotNull null
                MusicScheduleSlot(
                    id = id,
                    dayOfWeek = o.optInt("dayOfWeek", 1).coerceIn(1, 7),
                    startHour = o.optInt("startHour", 8).coerceIn(0, 23),
                    startMinute = o.optInt("startMinute", 0).coerceIn(0, 59),
                    playlistId = o.optString("playlistId", ""),
                    playlistName = o.optString("playlistName", ""),
                    endHour = o.optInt("endHour", -1),
                    endMinute = o.optInt("endMinute", 0).coerceIn(0, 59),
                    endAction = o.optString("endAction", "fade").let {
                        if (it == "stop" || it == "fade") it else "fade"
                    },
                    enabled = o.optBoolean("enabled", true)
                )
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    // ─── Escritura ───────────────────────────────────────────────────────────

    fun save(dataDir: File, slots: List<MusicScheduleSlot>) {
        val arr = JSONArray()
        slots.forEach { s ->
            arr.put(JSONObject().apply {
                put("id", s.id)
                put("dayOfWeek", s.dayOfWeek)
                put("startHour", s.startHour)
                put("startMinute", s.startMinute)
                put("playlistId", s.playlistId)
                put("playlistName", s.playlistName)
                put("endHour", s.endHour)
                put("endMinute", s.endMinute)
                put("endAction", s.endAction)
                put("enabled", s.enabled)
            })
        }
        val f = file(dataDir)
        f.parentFile?.mkdirs()
        f.writeText(arr.toString(), Charsets.UTF_8)
    }

    fun addOrUpdate(dataDir: File, slot: MusicScheduleSlot) {
        val current = load(dataDir).toMutableList()
        val idx = current.indexOfFirst { it.id == slot.id }
        if (idx >= 0) current[idx] = slot else current.add(slot)
        save(dataDir, current)
    }

    fun remove(dataDir: File, slotId: String) {
        val updated = load(dataDir).filterNot { it.id == slotId }
        save(dataDir, updated)
    }

    fun setEnabled(dataDir: File, slotId: String, enabled: Boolean) {
        val current = load(dataDir).toMutableList()
        val idx = current.indexOfFirst { it.id == slotId }
        if (idx >= 0) current[idx] = current[idx].copy(enabled = enabled)
        save(dataDir, current)
    }
}
