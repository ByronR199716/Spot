package ec.spotmusic.ui

import coil.intercept.Interceptor
import coil.request.ImageResult
import coil.request.SuccessResult

/**
 * Carátulas nítidas para canciones que vienen de un video.
 *
 * YouTube Music da a los videos (videoclips, en vivo, subidas de usuarios) la miniatura del video
 * (`i.ytimg.com/vi/<id>/hqdefault.jpg`, `sddefault.jpg`…): 480×360 o 640×480 con franjas negras.
 * Al recortarla a cuadrado quedaba con zoom y pixelada. Aquí se pide primero `maxresdefault.jpg`
 * (1280×720, sin franjas); si el video no la tiene (YouTube responde 404), se usa la original.
 */
class YtArtworkInterceptor : Interceptor {
    override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
        val request = chain.request
        val better = (request.data as? String)?.let(::maxResVideoThumb)
        if (better != null) {
            val result = chain.proceed(request.newBuilder().data(better).build())
            if (result is SuccessResult) return result
        }
        return chain.proceed(request)
    }

    companion object {
        private val VIDEO_THUMB = Regex(
            """^https?://i\d?\.ytimg\.com/(vi|vi_webp)/([A-Za-z0-9_-]{6,})/(default|mqdefault|hqdefault|sddefault|hq720|hqdefault_\d+)\.(jpg|webp)(\?.*)?$"""
        )

        fun maxResVideoThumb(url: String): String? {
            val m = VIDEO_THUMB.matchEntire(url) ?: return null
            return "https://i.ytimg.com/vi/${m.groupValues[2]}/maxresdefault.jpg"
        }
    }
}
