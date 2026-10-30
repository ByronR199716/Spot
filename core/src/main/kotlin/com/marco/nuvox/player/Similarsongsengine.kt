package com.marco.nuvox.player

import com.marco.nuvox.util.PlatformLog
import com.marco.nuvox.data.RecentsStore
import com.marco.nuvox.data.SearchResult
import com.marco.nuvox.data.YTMusicApi
import kotlinx.coroutines.flow.first

/**
 * Genera una playlist de "canciones parecidas" a partir de una canción
 * semilla, combinando dos fuentes:
 *
 * 1. YTMusicApi.getRelatedSongs(seed.videoId) — el pool de candidatas.
 *    Ya viene pasado por diversify()/normalizeTitle() adentro de YTMusicApi,
 *    así que covers/karaoke/remixes de la MISMA canción con otro artista
 *    quedan afuera antes de llegar acá (no hay que filtrarlos de nuevo).
 *
 * 2. RecentsStore — el historial real de reproducción del usuario. Se arma
 *    un conteo de "cuántas veces escuchaste a cada artista" y se usa como
 *    boost de puntaje: entre dos canciones igual de relacionadas con la
 *    semilla, gana la del artista que más escuchás. Esto es lo que hace que
 *    la playlist se sienta "tuya" y no una lista genérica de relacionados.
 */
object SimilarSongsEngine {
    private const val MAX_RESULTS = 30

    // Cuántos puntos suma cada aparición del artista en el historial
    // reciente. Es un valor elegido a ojo (no hay ninguna fórmula "correcta"
    // acá) — si en la práctica el historial pesa demasiado o muy poco frente
    // al orden de relacionados, este es el número para ajustar.
    private const val HISTORY_WEIGHT_PER_PLAY = 3

    suspend fun generate(context: Any, seed: SearchResult): List<SearchResult> {
        val related = YTMusicApi.getRelatedSongs(seed.videoId, maxPerArtist = 3)
        if (related.isEmpty()) {
            PlatformLog.d(
                "NuvoxSimilar",
                "getRelatedSongs() no devolvió nada para \"${seed.title}\" (videoId=${seed.videoId})"
            )
            return emptyList()
        }

        val recentSongs = try {
            RecentsStore.getRecents(context).first()
        } catch (e: Exception) {
            PlatformLog.e("NuvoxSimilar", "No se pudo leer RecentsStore: ${e.message}")
            emptyList()
        }

        val playsPerArtist = mutableMapOf<String, Int>()
        recentSongs.forEach { recent ->
            val key = recent.artist.trim().lowercase()
            playsPerArtist[key] = (playsPerArtist[key] ?: 0) + 1
        }

        // positionScore: getRelatedSongs() ya viene ordenado por relevancia a
        // la semilla (lo primero que devuelve YouTube es lo más cercano), así
        // que a mayor índice, menor puntaje base.
        val scored = related.mapIndexed { index, song ->
            val positionScore = related.size - index
            val historyBoost = (playsPerArtist[song.artist.trim().lowercase()] ?: 0) * HISTORY_WEIGHT_PER_PLAY
            song to (positionScore + historyBoost)
        }

        val result = scored.sortedByDescending { it.second }.map { it.first }.take(MAX_RESULTS)

        PlatformLog.d(
            "NuvoxSimilar",
            "Semilla=\"${seed.title}\": ${related.size} relacionadas, ${recentSongs.size} en historial, " +
                    "${result.size} en la playlist final"
        )

        return result
    }
}