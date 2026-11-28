package com.marco.nuvoxtube

import android.content.Context
import android.os.Build
import android.widget.Toast
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext

@Composable
internal fun TubeDownloadSheet(video: TubeVideo, downloaded: Set<String>, downloading: Set<String>, dismiss: () -> Unit) {
    val context = LocalContext.current
    TubeSheet("Descargar", dismiss) {
        listOf(false, true).forEach { audio ->
            val name = tubeDownloadWorkName(video.id, audio)
            val status = when (name) {
                in downloaded -> "Descargado"
                in downloading -> "En curso"
                else -> ""
            }
            TubeRow(if (audio) "Solo audio" else "Video", if (audio) Icons.Rounded.Headphones else Icons.Rounded.Movie,
                status, enabled = status.isEmpty()) {
                dismiss()
                enqueueTubeDownload(context, video, audio)
            }
        }
    }
}

internal fun enqueueTubeDownload(context: Context, video: TubeVideo, audioOnly: Boolean) {
    // En Android 13+ pedimos permiso de notificaciones antes
    // de lanzar el Worker (que muestra una notificación de progreso).
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        val hasPermission = context.checkSelfPermission(
            android.Manifest.permission.POST_NOTIFICATIONS
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
        if (!hasPermission) {
            context.findActivity()?.requestPermissions(
                arrayOf(android.Manifest.permission.POST_NOTIFICATIONS),
                /* requestCode = */ 1001
            )
            // Lanzamos la descarga de todas formas; si el usuario
            // deniega el permiso, el Worker sigue corriendo
            // pero sin notificación visible.
        }
    }

    val downloadSettings = TubeSettings(context)

    val constraints = androidx.work.Constraints.Builder()
        .setRequiredNetworkType(
            if (downloadSettings.wifiOnlyDownloads) androidx.work.NetworkType.UNMETERED
            else androidx.work.NetworkType.CONNECTED
        )
        .build()
    val workRequest = androidx.work.OneTimeWorkRequestBuilder<TubeDownloadWorker>()
        .setConstraints(constraints)
        .setInputData(
            androidx.work.workDataOf(
                TubeDownloadWorker.KEY_VIDEO_ID   to video.id,
                TubeDownloadWorker.KEY_TITLE      to video.title,
                TubeDownloadWorker.KEY_CHANNEL    to video.channel,
                TubeDownloadWorker.KEY_THUMBNAIL  to video.thumbnail,
                TubeDownloadWorker.KEY_AUDIO_ONLY to audioOnly
            )
        )
        .build()
    androidx.work.WorkManager.getInstance(context).enqueueUniqueWork(
        tubeDownloadWorkName(video.id, audioOnly),
        androidx.work.ExistingWorkPolicy.KEEP,
        workRequest
    )

    val tipoDescarga = if (audioOnly) "audio" else "video"
    Toast.makeText(
        context,
        "Descargando ${tipoDescarga} «${video.title}»…",
        Toast.LENGTH_SHORT
    ).show()
}
