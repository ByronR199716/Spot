package com.marco.nuvox.desktop

import com.marco.nuvox.data.YTMusicApi
import com.marco.nuvoxtube.TubeVideo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.concurrent.TimeUnit

/** Googlevideo puede limitar las respuestas largas. Cada parte se verifica antes de continuar. */
internal suspend fun downloadMedia(client: OkHttpClient, url: String, file: File, limit: Long): String =
    withContext(Dispatchers.IO) {
        var start = 0L
        var total: Long? = null
        var mime = ""
        var whole = false
        val rangePattern = Regex("""bytes (\d+)-(\d+)/(\d+)""")
        while (true) {
            currentCoroutineContext().ensureActive()
            val end = minOf(start + 8 * 1024 * 1024 - 1, (total ?: Long.MAX_VALUE) - 1)
            val request = Request.Builder().url(url)
                .header("Referer", "https://www.youtube.com/")
                .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) Chrome/124.0 Safari/537.36")
                .apply { if (!whole) header("Range", "bytes=$start-$end") }.build()
            client.newCall(request).execute().use { response ->
                val body = response.body ?: throw IOException("Respuesta vacía")
                val range = response.header("Content-Range")
                val expected = if (response.code == 200 && range == null) {
                    start = 0
                    total = body.contentLength().takeIf { it >= 0 }
                    total
                } else if (!whole && response.code == 206) {
                    val parts = range?.let { rangePattern.matchEntire(it)?.groupValues }
                    val first = parts?.get(1)?.toLongOrNull()
                    val last = parts?.get(2)?.toLongOrNull()
                    val size = parts?.get(3)?.toLongOrNull()
                    if (first != start || last == null || size == null || last !in start..end ||
                        last >= size || (total != null && total != size)) {
                        whole = true
                        return@use
                    }
                    total = size
                    last - start + 1
                } else throw IOException("Respuesta HTTP ${response.code} al descargar")
                if ((total ?: 0) > limit) throw IOException("El archivo supera el límite de descarga")
                if (start == 0L) mime = response.header("Content-Type").orEmpty()
                var written = 0L
                java.io.FileOutputStream(file, start > 0).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    val input = body.byteStream()
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val count = input.read(buffer)
                        if (count == -1) break
                        written += count
                        if (start + written > limit || (expected != null && written > expected)) {
                            throw IOException("La respuesta excede el tamaño esperado")
                        }
                        output.write(buffer, 0, count)
                    }
                }
                if (written == 0L || (expected != null && written != expected)) throw IOException("Transferencia incompleta")
                start += written
                if (response.code == 200 || start == total) return@withContext mime
            }
        }
        @Suppress("UNREACHABLE_CODE")
        error("Transferencia interrumpida")
    }

private val videoHttp = OkHttpClient.Builder().readTimeout(60, TimeUnit.SECONDS).build()

internal suspend fun saveTubeVideo(video: TubeVideo, directory: File): TubeVideo = withContext(Dispatchers.IO) {
    val sources = YTMusicApi.getVideoSources(video.id, 1080) ?: throw IOException("Video no disponible")
    require(Regex("[a-zA-Z0-9_-]{11}").matches(video.id)) { "Identificador de video inválido" }
    directory.mkdirs()
    val temps = mutableListOf<File>()
    fun temp(): File = File.createTempFile("tube-", ".part", directory).also { temps.add(it) }
    val limit = 1024L * 1024 * 1024
    try {
        val output = temp()
        val progressive = sources.progressiveUrl
        val extension = if (!progressive.isNullOrBlank()) {
            val mime = downloadMedia(videoHttp, progressive, output, limit)
            if ("webm" in mime) "webm" else "mp4"
        } else {
            val picture = sources.videoOnlyUrl ?: throw IOException("Falta la pista de video")
            val sound = sources.audioUrl ?: throw IOException("Falta la pista de audio")
            val image = temp()
            val audio = temp()
            downloadMedia(videoHttp, picture, image, limit)
            downloadMedia(videoHttp, sound, audio, limit - image.length())
            val process = try {
                ProcessBuilder("ffmpeg", "-nostdin", "-loglevel", "error", "-y", "-i", image.path, "-i", audio.path,
                    "-map", "0:v:0", "-map", "1:a:0", "-c", "copy", "-f", "matroska", output.path)
                    .redirectError(ProcessBuilder.Redirect.DISCARD).redirectOutput(ProcessBuilder.Redirect.DISCARD).start()
            } catch (e: IOException) { throw IOException("Este video necesita FFmpeg instalado para unir imagen y audio", e) }
            try {
                while (!process.waitFor(250, TimeUnit.MILLISECONDS)) currentCoroutineContext().ensureActive()
                if (process.exitValue() != 0) throw IOException("FFmpeg no pudo unir las pistas")
            } finally {
                if (process.isAlive) process.destroyForcibly().waitFor()
            }
            "mkv"
        }
        if (output.length() !in 1..limit) throw IOException("El video final tiene un tamaño inválido")
        currentCoroutineContext().ensureActive()
        val dest = File(directory, "${video.id}.$extension")
        Files.move(output.toPath(), dest.toPath(), StandardCopyOption.REPLACE_EXISTING)
        video.copy(localPath = dest.absolutePath)
    } finally {
        temps.forEach { it.delete() }
    }
}
