package com.marco.nuvox.data

import kotlinx.serialization.Serializable

// Modelo de un lanzamiento nuevo detectado (álbum o single) de un artista
// que el usuario ya escucha. Lo usa YTMusicApi.getLatestReleasesForArtists()
// y lo persiste NewReleasesStore.
@Serializable
data class NewRelease(
    val browseId: String,
    val artistName: String,
    val title: String,
    val subtitle: String, // año, o "Álbum"/"Single" según lo devuelva YT Music
    val thumbnail: String,
    val isAlbum: Boolean,
    val detectedAtEpochMs: Long
)