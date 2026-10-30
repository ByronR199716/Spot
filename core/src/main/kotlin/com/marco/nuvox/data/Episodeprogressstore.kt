package com.marco.nuvox.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject

/**
 * Avance guardado de un episodio de podcast.
 *
 * [title], [channel] y [thumbnailUrl] (handoff 55) permiten armar la pantalla
 * "Recientes" sin volver a pedir datos a YT Music. Son opcionales: las
 * entradas viejas no los tienen y se completan la próxima vez que suene el
 * episodio.
 */
data class EpisodeProgress(
    val positionMs: Long,
    val durationMs: Long,
    val updatedAtMs: Long,
    val title: String? = null,
    val channel: String? = null,
    val thumbnailUrl: String? = null
) {
    val fraction: Float
        get() = if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f

    val remainingMs: Long
        get() = (durationMs - positionMs).coerceAtLeast(0L)

    /** Terminado: pasó el 95 % o faltan 30 s o menos. */
    val isFinished: Boolean
        get() = durationMs > 0 &&
                (positionMs >= durationMs * 0.95 || durationMs - positionMs <= 30_000L)
}

/**
 * Progreso por videoId, SOLO para episodios de podcast.
 *
 * Antes guardaba cualquier contenido de 10 min o más, y por eso la pantalla
 * "Recientes" se llenaba de mixes y álbumes largos. Ahora una entrada nueva
 * solo se crea si el videoId fue registrado antes con
 * [registerPodcastEpisodes] (las pantallas de podcast lo hacen al mostrar sus
 * episodios). Una entrada que ya existe se sigue actualizando siempre.
 *
 * Migración (una sola vez): al primer arranque con esta versión se borran las
 * entradas viejas que no estén registradas, porque no hay forma de saber cuáles
 * eran música y cuáles podcasts. Los avances de podcasts vuelven a armarse
 * solos al escucharlos de nuevo.
 *
 * Sigue exigiendo [MIN_DURATION_MS] (10 min) para no guardar clips cortos.
 * KeyValueStore "nuvox_episode_progress" (una entrada por videoId; en Android
 * es el mismo SharedPreferences de siempre) y "nuvox_podcast_ids" (registro de ids de podcast, tope [MAX_REGISTERED]).
 * Formato de entrada: JSON {"p","d","u","t","c","i"}; el formato viejo
 * "posición;duración;actualizado" se sigue leyendo. Máximo [MAX_ENTRIES]
 * episodios: si se pasa, borra los menos recientes.
 *
 * El servicio de reproducción escribe y la UI observa [progressFlow].
 */
object EpisodeProgressStore {

    private const val PREFS_NAME = "nuvox_episode_progress"
    private const val REGISTRY_PREFS = "nuvox_podcast_ids"
    private const val K_IDS = "ids"
    private const val K_MIGRATED = "podcast_filter_v1"
    const val MIN_DURATION_MS = 10 * 60 * 1000L
    const val MIN_SAVE_POSITION_MS = 5_000L
    private const val MAX_ENTRIES = 300
    private const val MAX_REGISTERED = 2000

    private val lock = Any()
    private var prefs: KeyValueStore? = null
    private var registryPrefs: KeyValueStore? = null
    private val podcastIds = LinkedHashSet<String>()
    private val _progress = MutableStateFlow<Map<String, EpisodeProgress>>(emptyMap())

    private fun ensureLoaded(context: Any): KeyValueStore = synchronized(lock) {
        prefs?.let { return@synchronized it }
        val progressPrefs = KeyValueStores.get(context, PREFS_NAME)
        val registry = KeyValueStores.get(context, REGISTRY_PREFS)
        registryPrefs = registry

        registry.getString(K_IDS).orEmpty()
            .split(",")
            .filter { it.isNotEmpty() }
            .forEach { podcastIds.add(it) }

        val migrated = registry.getBoolean(K_MIGRATED, false)
        val loaded = HashMap<String, EpisodeProgress>()
        val toPurge = mutableListOf<String>()
        for ((key, value) in progressPrefs.getAllStrings()) {
            if (!migrated && key !in podcastIds) {
                toPurge.add(key)
                continue
            }
            val parsed = parse(value) ?: continue
            loaded[key] = parsed
        }
        if (!migrated) {
            if (toPurge.isNotEmpty()) {
                progressPrefs.edit { toPurge.forEach { remove(it) } }
            }
            registry.edit { putBoolean(K_MIGRATED, true) }
        }
        _progress.value = loaded
        prefs = progressPrefs
        progressPrefs
    }

    /** Mapa videoId -> avance. Se actualiza cada vez que el servicio guarda. */
    fun progressFlow(context: Any): StateFlow<Map<String, EpisodeProgress>> {
        ensureLoaded(context)
        return _progress.asStateFlow()
    }

    fun get(context: Any, videoId: String): EpisodeProgress? {
        ensureLoaded(context)
        return _progress.value[videoId]
    }

    /**
     * Registra videoIds como episodios de podcast. Solo los registrados (o los
     * que ya tienen avance) pueden guardar progreso. Barato: no hace nada si
     * todos ya estaban registrados.
     */
    fun registerPodcastEpisodes(context: Any, videoIds: Collection<String>) {
        ensureLoaded(context)
        synchronized(lock) {
            var changed = false
            for (id in videoIds) {
                if (id.isNotEmpty() && podcastIds.add(id)) changed = true
            }
            if (!changed) return
            while (podcastIds.size > MAX_REGISTERED) {
                val oldest = podcastIds.iterator()
                oldest.next()
                oldest.remove()
            }
            registryPrefs?.edit { putString(K_IDS, podcastIds.joinToString(",")) }
        }
    }

    /**
     * Guarda el avance. [durationMs] puede venir sin dato (<= 0, como
     * C.TIME_UNSET): en ese caso se usa la duración ya guardada, y si no hay
     * ninguna no se guarda nada (no se sabe si es contenido largo).
     *
     * Si el videoId no es un episodio de podcast registrado y no tiene avance
     * previo, no se guarda nada (música larga, mixes, etc.).
     *
     * [title], [channel] y [thumbnailUrl] son opcionales: si vienen vacíos o
     * nulos se conserva lo que ya estaba guardado.
     */
    fun save(
        context: Any,
        videoId: String,
        positionMs: Long,
        durationMs: Long,
        title: String? = null,
        channel: String? = null,
        thumbnailUrl: String? = null
    ) {
        if (videoId.isEmpty()) return
        val sharedPrefs = ensureLoaded(context)
        synchronized(lock) {
            val existing = _progress.value[videoId]
            if (existing == null && videoId !in podcastIds) return
            val duration = if (durationMs > 0) durationMs else existing?.durationMs ?: return
            if (duration < MIN_DURATION_MS) return
            val position = positionMs.coerceIn(0L, duration)
            // No crear entradas por escuchar apenas unos segundos.
            if (existing == null && position < MIN_SAVE_POSITION_MS) return

            val newTitle = title?.takeIf { it.isNotBlank() } ?: existing?.title
            val newChannel = channel?.takeIf { it.isNotBlank() } ?: existing?.channel
            val newThumb = thumbnailUrl?.takeIf { it.isNotBlank() } ?: existing?.thumbnailUrl

            // Pausado en el mismo punto y sin datos nuevos: no reescribir.
            if (existing != null &&
                existing.positionMs == position &&
                existing.durationMs == duration &&
                existing.title == newTitle &&
                existing.channel == newChannel &&
                existing.thumbnailUrl == newThumb
            ) return

            put(
                sharedPrefs,
                videoId,
                EpisodeProgress(
                    positionMs = position,
                    durationMs = duration,
                    updatedAtMs = System.currentTimeMillis(),
                    title = newTitle,
                    channel = newChannel,
                    thumbnailUrl = newThumb
                )
            )
        }
    }

    /**
     * Completa título, canal y miniatura de un episodio que ya tiene avance
     * guardado, sin tocar la posición ni la fecha de "último escuchado".
     */
    fun updateMetadata(
        context: Any,
        videoId: String,
        title: String?,
        channel: String?,
        thumbnailUrl: String?
    ) {
        if (videoId.isEmpty()) return
        val sharedPrefs = ensureLoaded(context)
        synchronized(lock) {
            val existing = _progress.value[videoId] ?: return
            val updated = existing.copy(
                title = title?.takeIf { it.isNotBlank() } ?: existing.title,
                channel = channel?.takeIf { it.isNotBlank() } ?: existing.channel,
                thumbnailUrl = thumbnailUrl?.takeIf { it.isNotBlank() } ?: existing.thumbnailUrl
            )
            if (updated == existing) return
            put(sharedPrefs, videoId, updated)
        }
    }

    /** Marca como terminado un episodio que ya tenía avance guardado. */
    fun markFinished(context: Any, videoId: String) {
        if (videoId.isEmpty()) return
        val sharedPrefs = ensureLoaded(context)
        synchronized(lock) {
            val existing = _progress.value[videoId] ?: return
            put(
                sharedPrefs,
                videoId,
                existing.copy(positionMs = existing.durationMs, updatedAtMs = System.currentTimeMillis())
            )
        }
    }

    /** Borra todo el avance guardado (para el botón de Privacidad). */
    fun clearAll(context: Any) {
        val sharedPrefs = ensureLoaded(context)
        synchronized(lock) {
            sharedPrefs.edit { clear() }
            _progress.value = emptyMap()
        }
    }

    // Siempre llamar dentro de synchronized(lock).
    private fun put(sharedPrefs: KeyValueStore, videoId: String, entry: EpisodeProgress) {
        var updated = _progress.value + (videoId to entry)
        val removedKeys = mutableListOf<String>()
        if (updated.size > MAX_ENTRIES) {
            val toRemove = updated.entries
                .sortedBy { it.value.updatedAtMs }
                .take(updated.size - MAX_ENTRIES)
                .map { it.key }
            removedKeys.addAll(toRemove)
            updated = updated - toRemove.toSet()
        }
        _progress.value = updated
        sharedPrefs.edit {
            putString(videoId, serialize(entry))
            removedKeys.forEach { remove(it) }
        }
    }

    private fun serialize(p: EpisodeProgress): String =
        JSONObject().apply {
            put("p", p.positionMs)
            put("d", p.durationMs)
            put("u", p.updatedAtMs)
            p.title?.let { put("t", it) }
            p.channel?.let { put("c", it) }
            p.thumbnailUrl?.let { put("i", it) }
        }.toString()

    private fun parse(raw: String): EpisodeProgress? {
        if (raw.startsWith("{")) {
            return try {
                val json = JSONObject(raw)
                EpisodeProgress(
                    positionMs = json.getLong("p"),
                    durationMs = json.getLong("d"),
                    updatedAtMs = json.getLong("u"),
                    title = json.optString("t").takeIf { it.isNotEmpty() },
                    channel = json.optString("c").takeIf { it.isNotEmpty() },
                    thumbnailUrl = json.optString("i").takeIf { it.isNotEmpty() }
                )
            } catch (e: Exception) {
                null
            }
        }
        // Formato viejo: "posición;duración;actualizado".
        val parts = raw.split(";")
        if (parts.size != 3) return null
        val position = parts[0].toLongOrNull() ?: return null
        val duration = parts[1].toLongOrNull() ?: return null
        val updated = parts[2].toLongOrNull() ?: return null
        return EpisodeProgress(position, duration, updated)
    }
}