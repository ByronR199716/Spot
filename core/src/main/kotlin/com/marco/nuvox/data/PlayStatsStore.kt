package com.marco.nuvox.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * Registro de estadísticas de escucha por canción.
 * Se guarda en %APPDATA%\Nuvox\play_stats.json (PC) o en la carpeta dataDir de Android.
 *
 * Compatibilidad: es opcional — si el archivo no existe se empieza vacío sin romper nada.
 * LibraryBackup puede ignorarlo tranquilamente; si en el futuro se incluye en el respaldo,
 * basta con que los campos sean opcionales con valor por defecto.
 */
@Serializable
data class PlayStat(
    val videoId: String,
    val title: String,
    val artist: String,
    val thumbnail: String = "",
    val playCount: Int = 0,
    val lastPlayedAt: Long = 0L,
    /** Tiempo total escuchado en milisegundos. */
    val totalListenedMs: Long = 0L
)

object PlayStatsStore {
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = false }
    private val lock = Any()
    /** En PC: File(dataDir.parentFile, "play_stats.json"). En Android: File(dataDir, "play_stats.json"). */
    private var file: File? = null
    private var cache: MutableMap<String, PlayStat>? = null

    /** Debe llamarse al arrancar la app (igual que los otros stores de disco). */
    fun init(statsFile: File) {
        synchronized(lock) {
            file = statsFile
            cache = null // fuerza recarga
        }
    }

    private fun load(): MutableMap<String, PlayStat> {
        cache?.let { return it }
        val f = file ?: return mutableMapOf()
        val map = LinkedHashMap<String, PlayStat>()
        if (f.exists()) {
            try {
                json.decodeFromString<List<PlayStat>>(f.readText(Charsets.UTF_8))
                    .forEach { map[it.videoId] = it }
            } catch (_: Exception) {
                // archivo corrupto: empieza vacío
            }
        }
        cache = map
        return map
    }

    private fun persist(map: Map<String, PlayStat>) {
        val f = file ?: return
        try {
            f.parentFile?.mkdirs()
            val tmp = File(f.path + ".tmp")
            tmp.writeText(json.encodeToString(map.values.toList()), Charsets.UTF_8)
            Files.move(tmp.toPath(), f.toPath(), StandardCopyOption.REPLACE_EXISTING)
        } catch (_: Exception) {}
    }

    /**
     * Registra una reproducción válida (se llama cuando se supera el umbral de 30 s o 50%).
     * [listenedMs] es el tiempo real escuchado en esta sesión.
     */
    fun recordPlay(videoId: String, title: String, artist: String, thumbnail: String, listenedMs: Long) {
        synchronized(lock) {
            val map = load()
            val prev = map[videoId] ?: PlayStat(videoId, title, artist, thumbnail)
            map[videoId] = prev.copy(
                title = title,
                artist = artist,
                thumbnail = thumbnail,
                playCount = prev.playCount + 1,
                lastPlayedAt = System.currentTimeMillis(),
                totalListenedMs = prev.totalListenedMs + listenedMs
            )
            persist(map)
        }
    }

    /** Todas las estadísticas ordenadas por reproducciones descendentes. */
    fun getAll(): List<PlayStat> = synchronized(lock) {
        load().values.sortedByDescending { it.playCount }
    }

    /** Top N por cantidad de reproducciones. Filtra opcionalmente por período (epoch ms). */
    fun getTopSongs(limit: Int = 10, sinceMs: Long = 0L): List<PlayStat> = synchronized(lock) {
        load().values
            .filter { it.lastPlayedAt >= sinceMs }
            .sortedByDescending { it.playCount }
            .take(limit)
    }

    /** Top N artistas: agrupa reproducciones por artista. */
    fun getTopArtists(limit: Int = 10, sinceMs: Long = 0L): List<Pair<String, Int>> = synchronized(lock) {
        load().values
            .filter { it.lastPlayedAt >= sinceMs }
            .groupBy { it.artist.trim() }
            .mapValues { (_, stats) -> stats.sumOf { it.playCount } }
            .entries
            .sortedByDescending { it.value }
            .take(limit)
            .map { it.key to it.value }
    }

    /** Horas totales escuchadas (en todo el tiempo o desde [sinceMs]). */
    fun getTotalListenedMs(sinceMs: Long = 0L): Long = synchronized(lock) {
        load().values
            .filter { it.lastPlayedAt >= sinceMs }
            .sumOf { it.totalListenedMs }
    }

    /** Borra todas las estadísticas. */
    fun clearAll() {
        synchronized(lock) {
            cache = mutableMapOf()
            persist(emptyMap())
        }
    }

    /**
     * Devuelve canciones favoritas que no se han reproducido en los últimos [thresholdDays] días.
     * Útil para la playlist inteligente "Hace tiempo que no las escuchas".
     */
    fun getFavoritesNotPlayedSince(
        favorites: List<FavoriteSong>,
        thresholdDays: Int = 30
    ): List<FavoriteSong> {
        val thresholdMs = System.currentTimeMillis() - thresholdDays * 86_400_000L
        synchronized(lock) {
            val map = load()
            return favorites.filter { fav ->
                val stat = map[fav.videoId]
                stat == null || stat.lastPlayedAt < thresholdMs
            }
        }
    }

    /**
     * Devuelve canciones favoritas que nunca fueron reproducidas (playCount == 0 o sin registro).
     */
    fun getUnplayedFavorites(favorites: List<FavoriteSong>): List<FavoriteSong> {
        synchronized(lock) {
            val map = load()
            return favorites
                .filter { fav -> (map[fav.videoId]?.playCount ?: 0) == 0 }
                .sortedByDescending { it.addedAt }
        }
    }

    /**
     * Joyas ocultas: favoritas con pocas reproducciones (1..maxPlays), priorizando las m?s antiguas.
     */
    fun getHiddenGemFavorites(
        favorites: List<FavoriteSong>,
        maxPlays: Int = 2
    ): List<FavoriteSong> {
        synchronized(lock) {
            val map = load()
            return favorites
                .filter { fav ->
                    val count = map[fav.videoId]?.playCount ?: 0
                    count in 1..maxPlays
                }
                .sortedBy { fav -> map[fav.videoId]?.lastPlayedAt ?: 0L }
        }
    }
}
