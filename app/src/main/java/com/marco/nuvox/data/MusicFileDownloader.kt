package com.marco.nuvox.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.DataInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.RandomAccessFile

internal class MusicFileDownloader(private val client: OkHttpClient) {
    companion object {
        private const val CHUNK_SIZE = 1_000_000L
        private const val MAX_CONCURRENT_CHUNKS = 4
    }

    private val userAgentHeaders: (Request.Builder) -> Request.Builder = { builder ->
        builder
            .addHeader("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/115.0.0.0 Safari/537.36")
            .addHeader("Origin", "https://music.youtube.com")
            .addHeader("Referer", "https://music.youtube.com/")
    }

    suspend fun descargar(url: String, file: File): Boolean = try {
        descargarPorChunks(url, file)
    } catch (e: IOException) {
        descargarSimple(url, file)
    }

    private suspend fun descargarPorChunks(audioUrl: String, file: File): Boolean {
        val probeRequest = userAgentHeaders(
            Request.Builder().url(audioUrl).addHeader("Range", "bytes=0-0")
        ).build()

        val totalLength: Long
        client.newCall(probeRequest).execute().use { probeResponse ->
            if (probeResponse.code == 200) return guardarCompleto(probeResponse, file)
            val range = probeResponse.header("Content-Range")
            val total = range?.substringAfterLast('/')?.toLongOrNull()
            if (probeResponse.code != 206 || total == null || total <= 0 || range != "bytes 0-0/$total") {
                throw IOException("El servidor no confirmó el tamaño del archivo")
            }
            totalLength = total
        }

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
                            descargarChunk(audioUrl, range, totalLength, raf)
                        }
                    }
                }.awaitAll()
            }
        } finally {
            raf.close()
        }
        return true
    }

    private fun descargarChunk(audioUrl: String, range: LongRange, totalLength: Long, raf: RandomAccessFile) {
        val request = userAgentHeaders(
            Request.Builder().url(audioUrl).addHeader("Range", "bytes=${range.first}-${range.last}")
        ).build()

        client.newCall(request).execute().use { response ->
            val expectedRange = "bytes ${range.first}-${range.last}/$totalLength"
            if (response.code != 206 || response.header("Content-Range") != expectedRange) {
                throw IOException("Respuesta incorrecta para el rango $range")
            }
            val bytes = ByteArray((range.last - range.first + 1).toInt())
            val body = response.body ?: throw IOException("Fragmento vacío")
            DataInputStream(body.byteStream()).use { input ->
                input.readFully(bytes)
                if (input.read() != -1) throw IOException("Fragmento demasiado largo")
            }
            synchronized(raf) {
                raf.seek(range.first)
                raf.write(bytes)
            }
        }
    }

    private fun descargarSimple(audioUrl: String, file: File): Boolean {
        val request = userAgentHeaders(Request.Builder().url(audioUrl)).build()
        return client.newCall(request).execute().use { guardarCompleto(it, file) }
    }

    private fun guardarCompleto(response: okhttp3.Response, file: File): Boolean {
        val body = response.body ?: return false
        if (response.code != 200 || response.header("Content-Range") != null) return false
        val written = FileOutputStream(file).use { body.byteStream().copyTo(it) }
        return written > 0 && (body.contentLength() < 0 || written == body.contentLength())
    }
}
