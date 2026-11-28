package com.marco.nuvoxtube

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import java.io.EOFException
import java.io.IOException
import java.net.HttpURLConnection

/** Presenta los rangos del CDN como una sola lectura continua al extractor de Media3. */
@OptIn(UnstableApi::class)
internal class ChunkedHttpDataSource(private val upstream: HttpDataSource) : DataSource by upstream {
    private var request: DataSpec? = null
    private var consumed = 0L
    private var remaining = UNKNOWN
    private var chunkRemaining = 0L

    override fun open(dataSpec: DataSpec): Long {
        val host = dataSpec.uri.host.orEmpty()
        if (dataSpec.httpMethod != DataSpec.HTTP_METHOD_GET ||
            !(host.equals("googlevideo.com", true) || host.endsWith(".googlevideo.com", true)) ||
            dataSpec.uri.path != "/videoplayback"
        ) return upstream.open(dataSpec)

        request = dataSpec.buildUpon()
            .setFlags(dataSpec.flags and DataSpec.FLAG_ALLOW_GZIP.inv())
            .build()
        remaining = dataSpec.length
        openChunk()
        return if (dataSpec.length == UNKNOWN) remaining else dataSpec.length
    }

    private fun openChunk() {
        val spec = checkNotNull(request)
        val size = if (remaining == UNKNOWN) CHUNK_SIZE else minOf(CHUNK_SIZE, remaining)
        val chunk = spec.subrange(consumed, size)
        upstream.open(chunk) // DefaultHttpDataSource genera Range a partir de position y length.
        when (upstream.responseCode) {
            416 -> {
                // Media3 sólo acepta 416 si la posición es exactamente el fin del recurso.
                remaining = 0
                chunkRemaining = 0
            }
            HttpURLConnection.HTTP_PARTIAL -> {
                val header = upstream.responseHeaders["Content-Range"]?.firstOrNull().orEmpty()
                val range = CONTENT_RANGE.matchEntire(header)
                val first = range?.groupValues?.get(1)?.toLongOrNull()
                val last = range?.groupValues?.get(2)?.toLongOrNull()
                val total = range?.groupValues?.get(3)?.toLongOrNull()
                if (first != chunk.position || last == null || last < first || last - first >= size ||
                    (total != null && last >= total)
                ) throw IOException("Content-Range inválido para el bloque solicitado")
                chunkRemaining = last - first + 1
                if (total != null) {
                    val available = total - first
                    remaining = if (remaining == UNKNOWN) available else minOf(available, remaining)
                }
            }
            else -> {
                // El servidor ignora Range. Continuar con una sola conexión evita volver
                // a descargar y descartar todo el prefijo por cada bloque.
                upstream.close()
                request = null
                remaining = upstream.open(spec.subrange(consumed))
            }
        }
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (request == null) return upstream.read(buffer, offset, length)
        if (remaining == 0L) return C.RESULT_END_OF_INPUT
        if (chunkRemaining == 0L) {
            upstream.close()
            openChunk()
            if (request == null) return upstream.read(buffer, offset, length)
            if (remaining == 0L) return C.RESULT_END_OF_INPUT
        }
        val count = upstream.read(buffer, offset, minOf(length.toLong(), chunkRemaining).toInt())
        if (count == C.RESULT_END_OF_INPUT) throw EOFException("Bloque HTTP incompleto")
        consumed += count
        chunkRemaining -= count
        if (remaining != UNKNOWN) remaining -= count
        return count
    }

    override fun close() {
        request = null
        consumed = 0
        remaining = UNKNOWN
        chunkRemaining = 0
        upstream.close()
    }

    private companion object {
        const val CHUNK_SIZE = 1024L * 1024
        const val UNKNOWN = C.LENGTH_UNSET.toLong()
        val CONTENT_RANGE = Regex("""bytes (\d+)-(\d+)/(\d+|\*)""", RegexOption.IGNORE_CASE)
    }
}
