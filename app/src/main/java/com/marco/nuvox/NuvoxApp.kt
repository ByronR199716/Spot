package com.marco.nuvox

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import ec.spotmusic.ui.YtArtworkInterceptor

class NuvoxApp : Application(), ImageLoaderFactory {

    // Cargador de imágenes de toda la app (Coil) con carátulas en alta resolución para videos.
    override fun newImageLoader(): ImageLoader =
        ImageLoader.Builder(this)
            .components { add(YtArtworkInterceptor()) }
            .build()
}
