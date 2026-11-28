package com.marco.nuvoxtube

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.HttpDataSource
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.EOFException

@OptIn(UnstableApi::class)
class ChunkedHttpDataSourceTest {
    private val block = 1024 * 1024
    private val bytes = ByteArray(2 * block + 57) { (it % 251).toByte() }
    private val spec = DataSpec.Builder().setUri("https://cdn.googlevideo.com/videoplayback").build()

    private inner class Server(val ignoresRange: Boolean = false) :
        HttpDataSource by DefaultHttpDataSource.Factory().createDataSource() {
        val requests = mutableListOf<DataSpec>()
        var cutBody = false
        private var position = 0
        private var end = 0

        override fun open(dataSpec: DataSpec): Long {
            requests += dataSpec
            position = dataSpec.position.toInt()
            end = if (dataSpec.length == C.LENGTH_UNSET.toLong() || ignoresRange) bytes.size
                else minOf(position + dataSpec.length.toInt(), bytes.size)
            return if (dataSpec.length == C.LENGTH_UNSET.toLong()) (end - position).toLong() else dataSpec.length
        }

        override fun getResponseCode() = when {
            requests.last().position == bytes.size.toLong() -> 416
            ignoresRange -> 200
            else -> 206
        }

        override fun getResponseHeaders() = mapOf(
            "Content-Range" to listOf("bytes ${requests.last().position}-${end - 1}/${bytes.size}")
        )

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            val count = minOf(length, end - position - if (cutBody) 1 else 0)
            if (count <= 0) return C.RESULT_END_OF_INPUT
            bytes.copyInto(buffer, offset, position, position + count)
            position += count
            return count
        }
    }

    private fun ChunkedHttpDataSource.readAll(): ByteArray {
        val buffer = ByteArray(3997)
        val output = ByteArrayOutputStream()
        while (true) {
            val count = read(buffer, 0, buffer.size)
            if (count == C.RESULT_END_OF_INPUT) return output.toByteArray()
            output.write(buffer, 0, count)
        }
    }

    @Test fun readsContiguousRangesAndReopensAtSeekPosition() {
        val server = Server()
        val source = ChunkedHttpDataSource(server)
        try {
            assertEquals(bytes.size.toLong(), source.open(spec))
            assertArrayEquals(bytes, source.readAll())
            assertEquals(listOf(0L, block.toLong(), 2L * block), server.requests.map { it.position })
            assertEquals(listOf(block.toLong(), block.toLong(), 57L), server.requests.map { it.length })
            source.close()
            assertEquals(80L, source.open(spec.subrange(311, 80)))
            assertArrayEquals(bytes.copyOfRange(311, 391), source.readAll())
            source.close()
            assertEquals(0L, source.open(spec.subrange(bytes.size.toLong())))
            assertEquals(0, source.readAll().size)
        } finally {
            source.close()
        }
    }

    @Test fun ignoresRangeOnceThenReadsContinuouslyFromSeekPosition() {
        val server = Server(ignoresRange = true)
        val source = ChunkedHttpDataSource(server)
        try {
            assertEquals(bytes.size - 500L, source.open(spec.subrange(500)))
            assertArrayEquals(bytes.copyOfRange(500, bytes.size), source.readAll())
            assertEquals(listOf(block.toLong(), C.LENGTH_UNSET.toLong()), server.requests.map { it.length })
        } finally {
            source.close()
        }
    }

    @Test fun truncatedBodyRaisesAnIoErrorInsteadOfSkippingBytes() {
        val source = ChunkedHttpDataSource(Server().apply { cutBody = true })
        try {
            source.open(spec)
            assertThrows(EOFException::class.java) { source.readAll() }
        } finally {
            source.close()
        }
    }
}
