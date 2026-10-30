package com.marco.nuvox.player

import com.marco.nuvox.data.SearchResult
import com.marco.nuvox.data.YTMusicApi

/**
 * Encapsula la lógica de "radio inteligente" (qué canciones agregar cuando
 * la cola se está por terminar), separada de PlaybackQueue (SRP).
 * PlaybackQueue solo necesita "dame hasta N canciones para esta cola dado
 * este artista/canción semilla" — no le importa de dónde vienen ni cómo se
 * deduplican contra lo ya existente.
 *
 * FIX: antes intentaba primero YTMusicApi.searchSongs(artistName) — una
 * búsqueda de texto genérica, sin filtrar por tipo de contenido — y recién
 * si no encontraba nada caía a getRelatedSongs(). searchSongs() devuelve
 * playlists, mixes y canales mezclados con canciones reales, y el filtro
 * `it.artist.equals(artistName, ignoreCase = true)` no alcanza para
 * excluirlos: una playlist subida por el canal oficial del artista (o uno
 * con el mismo nombre) pasa el filtro igual sin ser una canción, y termina
 * en la cola con metadata rara (ej. el conteo de pistas o de vistas en el
 * lugar del artista). getRelatedSongs() no tiene ese problema — es el mismo
 * endpoint de "relacionados" que ya usa SimilarSongsEngine (pestaña
 * Similares y botón Mix), que solo devuelve canciones — así que ahora es la
 * única fuente, sin el paso intermedio de búsqueda por artista.
 */
class SmartRadioProvider {
    suspend fun fetchCandidates(
        artistName: String,
        seedVideoId: String,
        currentQueue: List<SearchResult>,
        limit: Int = 5,
        filterExplicit: Boolean = false
    ): List<SearchResult> {
        val existingIds = currentQueue.mapTo(HashSet()) { it.videoId }

        return YTMusicApi.getRelatedSongs(seedVideoId, maxPerArtist = 3)
            .asSequence()
            .filter { it.videoId !in existingIds }
            .filter { !filterExplicit || !it.isExplicit }
            .take(limit)
            .toList()
    }
}