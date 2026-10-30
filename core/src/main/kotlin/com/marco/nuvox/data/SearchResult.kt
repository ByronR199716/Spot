package com.marco.nuvox.data

// El modelo perfecto para una app tipo Spotify
data class SearchResult(
    val videoId: String,       // El ID de la canción
    val title: String,         // Nombre de la canción
    val artist: String,        // Nombre del Artista / Banda
    val duration: Int,         // Duración en segundos (para la barra de progreso)
    val thumbnail: String,     // Portada del álbum
    val views: String,         // Reproducciones
    val durationText: String,  // Duración en texto (ej: "3:45")
    val publishedTime: String, // Año de lanzamiento
    // Lote E: contenido explícito. Default false para no romper :app ni
    // ningún constructor existente que no lo pase.
    val isExplicit: Boolean = false
)