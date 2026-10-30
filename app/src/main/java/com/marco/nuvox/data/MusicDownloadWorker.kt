package com.marco.nuvox.data

import android.content.Context
import android.os.Build
import android.os.Environment
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.RandomAccessFile
import java.util.concurrent.TimeUnit

class MusicDownloadWorker(
    private val context: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(context, workerParams) {

    companion object {
        // Tamaño de cada pedazo al descargar por Range requests.
        // Chico alcanza para evitar el throttling; no hace falta que sea grande.
        private const val CHUNK_SIZE = 1_000_000L // ~1 MB
        private const val MAX_CONCURRENT_CHUNKS = 4
    }

    // El Dispatcher de OkHttp limita cuántas conexiones simultáneas puede haber
    // por host. Por default son 5, que alcanza para MAX_CONCURRENT_CHUNKS=4,
    // pero lo dejamos explícito para no depender del default.
    private val okHttpDispatcher = Dispatcher().apply {
        maxRequestsPerHost = MAX_CONCURRENT_CHUNKS + 1
    }

    private val client = OkHttpClient.Builder()
        .dispatcher(okHttpDispatcher)
        .connectTimeout(60, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    private val userAgentHeaders: (Request.Builder) -> Request.Builder = { builder ->
        builder
            .addHeader("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/115.0.0.0 Safari/537.36")
            .addHeader("Origin", "https://music.youtube.com")
            .addHeader("Referer", "https://music.youtube.com/")
    }

    override suspend fun doWork(): androidx.work.ListenableWorker.Result = withContext(Dispatchers.IO) {
        val tWorkerStart = System.currentTimeMillis()

        val videoId = inputData.getString("videoId")
            ?: return@withContext androidx.work.ListenableWorker.Result.failure()
        val title = inputData.getString("title") ?: "Desconocido"
        val artist = inputData.getString("artist") ?: "Desconocido"
        val thumbnail = inputData.getString("thumbnail") ?: ""

        // 1. Le avisamos al sistema que esta tarea es importante y no debe matarla
        DownloadNotifications.ensureChannel(context)
        setForeground(createForegroundInfo(title))

        try {
            val tAntesDeUrl = System.currentTimeMillis()
            val audioUrl = YTMusicApi.getAudioUrl(videoId)
            val tDespuesDeUrl = System.currentTimeMillis()
            Log.d(
                "NuvoxWorker",
                "getAudioUrl() tardó ${tDespuesDeUrl - tAntesDeUrl} ms (videoId=$videoId)"
            )

            if (audioUrl.isNullOrBlank()) {
                DownloadStatus.markEnd(videoId)
                return@withContext androidx.work.ListenableWorker.Result.failure()
            }

            val safeTitle = title.replace(Regex("[\\\\/:*?\"<>|]"), "")
            val musicDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC)
            val nuvoxDir = File(musicDir, "Nuvox").apply { mkdirs() }
            val file = File(nuvoxDir, "$safeTitle - $videoId.m4a")

            val tAntesDeDescarga = System.currentTimeMillis()
            val descargaOk = try {
                descargarPorChunks(audioUrl, file)
            } catch (e: Exception) {
                Log.e("NuvoxWorker", "Descarga por chunks falló, cayendo a descarga simple: ${e.message}", e)
                descargarSimple(audioUrl, file)
            }
            val tDespuesDeDescarga = System.currentTimeMillis()

            if (!descargaOk) {
                DownloadStatus.markEnd(videoId)
                return@withContext androidx.work.ListenableWorker.Result.retry()
            }

            Log.d(
                "NuvoxWorker",
                "Descarga completa tardó ${tDespuesDeDescarga - tAntesDeDescarga} ms " +
                        "(${file.length()} bytes escritos en ${file.absolutePath})"
            )

            val tAntesDeStore = System.currentTimeMillis()
            DownloadsStore.addDownload(
                context,
                DownloadedSong(
                    videoId = videoId,
                    title = title,
                    artist = artist,
                    thumbnail = thumbnail,
                    localPath = file.absolutePath,
                    downloadedAt = System.currentTimeMillis()
                )
            )
            val tDespuesDeStore = System.currentTimeMillis()
            Log.d("NuvoxWorker", "DownloadsStore.addDownload() tardó ${tDespuesDeStore - tAntesDeStore} ms")

            DownloadStatus.markEnd(videoId)

            val tWorkerEnd = System.currentTimeMillis()
            Log.d(
                "NuvoxWorker",
                "doWork() TOTAL: ${tWorkerEnd - tWorkerStart} ms " +
                        "(videoId=$videoId, título=\"$title\")"
            )

            androidx.work.ListenableWorker.Result.success()
        } catch (e: Exception) {
            e.printStackTrace()
            Log.e("NuvoxWorker", "Excepción en doWork(): ${e.message}", e)
            DownloadStatus.markEnd(videoId)
            androidx.work.ListenableWorker.Result.failure()
        }
    }

    /**
     * Descarga el archivo en pedazos usando Range requests en paralelo.
     * Devuelve false si el servidor no soporta Range (no responde 206),
     * en cuyo caso el caller debe usar descargarSimple() como fallback.
     */
    private suspend fun descargarPorChunks(audioUrl: String, file: File): Boolean {
        // 1. Probamos con un pedido chico si el servidor soporta Range.
        val probeRequest = userAgentHeaders(
            Request.Builder()
                .url(audioUrl)
                .addHeader("Range", "bytes=0-0")
        ).build()

        val totalLength: Long
        client.newCall(probeRequest).execute().use { probeResponse ->
            if (probeResponse.code != 206) {
                Log.d("NuvoxWorker", "Servidor no soporta Range (code=${probeResponse.code}), usando fallback")
                return false
            }
            // Content-Range viene como "bytes 0-0/TOTAL"
            val contentRange = probeResponse.header("Content-Range")
            totalLength = contentRange?.substringAfterLast("/")?.toLongOrNull()
                ?: probeResponse.header("Content-Length")?.toLongOrNull()
                        ?: run {
                    Log.e("NuvoxWorker", "No se pudo determinar el tamaño total del archivo")
                    return false
                }
        }

        Log.d("NuvoxWorker", "Range soportado, tamaño total=$totalLength bytes, descargando por chunks")

        // 2. Prealojamos el archivo del tamaño final para poder escribir por posición.
        RandomAccessFile(file, "rw").use { raf -> raf.setLength(totalLength) }

        val chunkRanges = mutableListOf<LongRange>()
        var start = 0L
        while (start < totalLength) {
            val end = minOf(start + CHUNK_SIZE - 1, totalLength - 1)
            chunkRanges.add(start..end)
            start = end + 1
        }

        val semaphore = Semaphore(MAX_CONCURRENT_CHUNKS)
        val raf = RandomAccessFile(file, "rw")
        try {
            coroutineScope {
                chunkRanges.map { range ->
                    async(Dispatchers.IO) {
                        semaphore.withPermit {
                            descargarChunk(audioUrl, range, raf)
                        }
                    }
                }.awaitAll()
            }
        } finally {
            raf.close()
        }

        return true
    }

    private fun descargarChunk(audioUrl: String, range: LongRange, raf: RandomAccessFile) {
        val request = userAgentHeaders(
            Request.Builder()
                .url(audioUrl)
                .addHeader("Range", "bytes=${range.first}-${range.last}")
        ).build()

        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("Chunk falló: code=${response.code}, rango=$range")
            }
            val bytes = response.body!!.bytes()
            // El seek + write hay que sincronizarlo porque varios chunks corren
            // en paralelo sobre el mismo RandomAccessFile; la descarga en sí
            // (la parte lenta) ya terminó antes de entrar acá.
            synchronized(raf) {
                raf.seek(range.first)
                raf.write(bytes)
            }
        }
    }

    /**
     * Método original: una sola conexión, todo el archivo de un tirón.
     * Se usa como fallback si el servidor no soporta Range requests.
     */
    private fun descargarSimple(audioUrl: String, file: File): Boolean {
        val request = userAgentHeaders(Request.Builder().url(audioUrl)).build()

        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful || response.body == null) {
                return false
            }
            response.body!!.byteStream().use { input ->
                FileOutputStream(file).use { output ->
                    input.copyTo(output)
                }
            }
        }
        return true
    }

    /**
     * Arma la info que WorkManager necesita para promover este trabajo
     * a "foreground service" con notificación visible.
     */
    private fun createForegroundInfo(songTitle: String): ForegroundInfo {
        val notification = DownloadNotifications.buildDownloadingNotification(context, songTitle).build()
        val notificationId = id.hashCode() // ID único por cada work request

        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(
                notificationId,
                notification,
                android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            ForegroundInfo(notificationId, notification)
        }
    }
}