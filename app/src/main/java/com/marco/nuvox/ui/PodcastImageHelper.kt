package com.marco.nuvox.ui

import android.content.Context
import coil.request.ImageRequest

/**
 * Arma un [ImageRequest] con claves fijas de memoria y disco basadas en el [browseId] del podcast.
 * Esto asegura que Coil recupere la portada de la caché local en disco aunque la URL firmada
 * haya vencido o cambiado, evitando portadas vacías al iniciar la app.
 */
fun podcastCoverRequest(context: Context, browseId: String, thumbnailUrl: String): ImageRequest {
    val highResUrl = thumbnailUrl.upscaledCover()
    val key = "podcast_cover_$browseId"
    return ImageRequest.Builder(context)
        .data(highResUrl)
        .diskCacheKey(key)
        .memoryCacheKey(key)
        .crossfade(true)
        .build()
}
