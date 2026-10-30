package com.marco.nuvox.data

import java.text.Normalizer

/**
 * Detecta canciones duplicadas en una lista.
 * Criterios (en orden):
 *  1. Mismo videoId (duplicado exacto).
 *  2. Título + artista normalizados iguales (quita tildes, minúsculas,
 *     sufijos tipo "(Official Video)", "(Lyrics)", "(Audio)", "(HQ)", etc.)
 *
 * Devuelve grupos de duplicados: cada grupo tiene ≥ 2 elementos.
 * Por convención, la primera aparición de cada grupo se considera "original" y
 * el resto son candidatos a quitar.
 */
object DuplicatesDetector {

    /** Sufijos ruidosos que se eliminan antes de comparar títulos. */
    private val NOISE_SUFFIXES = listOf(
        "(official video)", "(official music video)", "(official audio)",
        "(lyrics)", "(lyric video)", "(letra)", "(con letra)",
        "(audio)", "(official)", "(hq)", "(hd)", "(4k)",
        "(live)", "(live version)", "(live session)", "(live performance)",
        "(visualizer)", "(visualizer video)", "(topic)",
        "(full album)", "(full)", "(extended)", "(remix)", "(remastered)",
        "[official video]", "[lyrics]", "[audio]", "[official]",
        "- official video", "- official audio", "- lyrics",
        "- audio", "- official", "| official", "| lyrics"
    )

    /**
     * Normaliza un texto para comparación: minúsculas, sin tildes,
     * sin paréntesis/corchetes con ruido, espacios comprimidos.
     */
    fun normalize(text: String): String {
        var s = text.lowercase()
        // Quita sufijos conocidos
        for (suffix in NOISE_SUFFIXES) {
            s = s.replace(suffix, "")
        }
        // Quita cualquier texto residual entre paréntesis o corchetes (feat., ft., etc.)
        s = s.replace(Regex("""\s*[\(\[][^\)\]]{0,40}[\)\]]"""), "")
        // Quita tildes / diacríticos
        s = Normalizer.normalize(s, Normalizer.Form.NFD)
            .replace(Regex("\\p{InCombiningDiacriticalMarks}"), "")
        // Comprime espacios
        s = s.replace(Regex("""\s+"""), " ").trim()
        return s
    }

    /**
     * Detecta duplicados en [songs] usando videoId Y título+artista normalizados.
     * Devuelve grupos (≥ 2 elementos cada uno).
     * El orden dentro de cada grupo preserva el orden de aparición original.
     */
    /**
     * Detecta duplicados en [songs] usando videoId Y título+artista normalizados.
     * Devuelve grupos (≥ 2 elementos cada uno).
     * El orden dentro de cada grupo preserva el orden de aparición original.
     */
    fun <T> detectGroups(
        songs: List<T>,
        videoIdOf: (T) -> String,
        titleOf: (T) -> String,
        artistOf: (T) -> String
    ): List<List<T>> = detectGroupsSimple(songs, videoIdOf, titleOf, artistOf)

    /**
     * Verifica si una canción candidata ya existe en la lista (por videoId o por título + artista normalizados).
     */
    fun <T> isDuplicate(
        candidateVideoId: String,
        candidateTitle: String,
        candidateArtist: String,
        existingSongs: List<T>,
        videoIdOf: (T) -> String,
        titleOf: (T) -> String,
        artistOf: (T) -> String
    ): Boolean {
        val candVid = candidateVideoId.trim()
        val candTitleNorm = normalize(candidateTitle)
        val candArtistNorm = normalize(candidateArtist)

        return existingSongs.any { song ->
            val vid = videoIdOf(song).trim()
            if (candVid.isNotBlank() && vid.isNotBlank() && candVid == vid) {
                return@any true
            }
            val titleNorm = normalize(titleOf(song))
            val artistNorm = normalize(artistOf(song))
            candTitleNorm == titleNorm && candArtistNorm == artistNorm
        }
    }

    /** Versión limpia sin el intento de optimización de arriba. */
    private fun <T> detectGroupsSimple(
        songs: List<T>,
        videoIdOf: (T) -> String,
        titleOf: (T) -> String,
        artistOf: (T) -> String
    ): List<List<T>> {
        // Índice por videoId (ignorando vacíos)
        val vidGroups = LinkedHashMap<String, MutableList<T>>()
        // Índice por clave normalizada (título + artista)
        val normGroups = LinkedHashMap<String, MutableList<T>>()

        for (song in songs) {
            val vid = videoIdOf(song).trim()
            val normTitle = normalize(titleOf(song))
            val normArtist = normalize(artistOf(song))
            val normKey = "${normArtist}|||${normTitle}"

            // Primero intenta por videoId
            if (vid.isNotBlank()) {
                if (vidGroups.containsKey(vid)) {
                    vidGroups[vid]!!.add(song)
                    normGroups.getOrPut(normKey) { vidGroups[vid]!! }
                    continue
                }
                val existingGroup = normGroups[normKey]
                if (existingGroup != null) {
                    existingGroup.add(song)
                    vidGroups[vid] = existingGroup
                    continue
                }
                val group = mutableListOf(song)
                vidGroups[vid] = group
                normGroups[normKey] = group
            } else {
                val existingGroup = normGroups[normKey]
                if (existingGroup != null) {
                    existingGroup.add(song)
                } else {
                    normGroups[normKey] = mutableListOf(song)
                }
            }
        }

        return normGroups.values
            .distinctBy { System.identityHashCode(it) }
            .filter { it.size >= 2 }
    }

    /**
     * Atajo para listas de [FavoriteSong].
     */
    fun detectInFavorites(songs: List<FavoriteSong>): List<List<FavoriteSong>> =
        detectGroupsSimple(songs, { it.videoId }, { it.title }, { it.artist })
}

