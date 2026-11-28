package com.marco.nuvoxtube

import com.marco.nuvox.data.DownloadedSong
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

internal fun tubeDownloadWorkName(videoId: String, audioOnly: Boolean): String =
    "tube-download:$videoId:${if (audioOnly) "audio" else "video"}"

internal fun DownloadedSong.legacyTubeSibling(directory: File): DownloadedSong? {
    val file = File(localPath).canonicalFile
    if (file.parentFile != directory.canonicalFile) return null
    val extension = if (isVideo) "mp4" else "m4a"
    val other = if (isVideo) "m4a" else "mp4"
    if (!file.name.endsWith(" - $videoId.$extension")) return null
    val sibling = File(file.parentFile, "${file.nameWithoutExtension}.$other").canonicalFile
    if (sibling.parentFile != file.parentFile || !sibling.isFile || sibling.length() == 0L) return null
    return copy(localPath = sibling.absolutePath, isVideo = !isVideo, downloadedAt = sibling.lastModified())
}

private val publicationLock = Mutex()

internal suspend fun publishTubeDownload(staging: File?, destination: File, register: suspend () -> Boolean) {
    publicationLock.withLock {
        // Una cancelación entre el movimiento y el registro dejaría un archivo huérfano.
        withContext(NonCancellable) {
            val created = !destination.exists()
            if (created && (staging == null || !staging.renameTo(destination))) {
                throw IOException("No se pudo guardar la descarga")
            }
            if (!destination.isFile || destination.length() == 0L) {
                throw IOException("La descarga guardada está vacía o no es un archivo")
            }
            val registered = try {
                register()
            } catch (e: Exception) {
                if (created && !destination.delete()) {
                    e.addSuppressed(IOException("No se pudo revertir el archivo de la descarga"))
                }
                throw e
            }
            if (!registered && created && !destination.delete()) {
                throw IOException("No se pudo limpiar la descarga duplicada")
            }
        }
    }
}
