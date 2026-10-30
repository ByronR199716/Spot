package com.marco.nuvox.data

import android.content.Context
import androidx.work.Constraints
import androidx.work.Data
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import java.io.File

fun downloadSong(context: Context, song: SearchResult) {
    // 1. Encendemos el spinner en la UI inmediatamente
    DownloadStatus.markStart(song.videoId)

    // 2. Empaquetamos los datos
    val inputData = Data.Builder()
        .putString("videoId", song.videoId)
        .putString("title", song.title)
        .putString("artist", song.artist)
        .putString("thumbnail", song.thumbnail)
        .build()

    val constraints = Constraints.Builder()
        .setRequiredNetworkType(NetworkType.CONNECTED)
        .build()

    val downloadRequest = OneTimeWorkRequestBuilder<MusicDownloadWorker>()
        .setInputData(inputData)
        .setConstraints(constraints)
        .build()

    // 3. Delegamos la descarga en segundo plano al sistema
    WorkManager.getInstance(context).enqueue(downloadRequest)
}

/**
 * Borra una canción descargada: elimina el archivo físico del almacenamiento
 * y quita el registro de DownloadsStore para que desaparezca de la lista.
 */
suspend fun deleteDownload(context: Context, song: DownloadedSong) {
    try {
        val file = File(song.localPath)
        if (file.exists()) {
            file.delete()
        }
    } catch (e: Exception) {
        e.printStackTrace()
    }

    DownloadsStore.removeDownload(context, song.videoId)
}

/**
 * Convierte una canción descargada al modelo SearchResult que usa
 * el resto de la UI (reproductor, listas, etc.)
 */
fun DownloadedSong.toSearchResult(): SearchResult {
    return SearchResult(
        videoId = this.videoId,
        title = this.title,
        artist = this.artist,
        duration = 0,
        thumbnail = this.thumbnail,
        views = "",
        durationText = "",
        publishedTime = ""
    )
}