package com.marco.nuvox.data

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

internal object AuthorizedMusicDownloads {
    // Agregar únicamente enlaces directos y estables de audio M4A cuya descarga para
    // Nuvox haya autorizado el proveedor. Las URLs del reproductor no son autorización.
    private val sourcesByVideoId: Map<String, String> = emptyMap()

    fun urlFor(videoId: String): HttpUrl? = sourcesByVideoId[videoId]
        ?.toHttpUrlOrNull()
        ?.takeIf { it.isHttps && it.username.isEmpty() && it.password.isEmpty() }
}
