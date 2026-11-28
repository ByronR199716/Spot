package com.marco.nuvox.desktop

import com.marco.nuvoxtube.TubeLibrary
import com.marco.nuvoxtube.TubeVideo
import kotlinx.coroutines.runBlocking
import okhttp3.*
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException

class DesktopMediaTest {
    @get:Rule val dir = TemporaryFolder()
    private val content = byteArrayOf(10, 20, 30, 40, 50)

    private fun transfer(limit: Long = 10, reply: (Request) -> Response): ByteArray {
        val client = OkHttpClient.Builder().addInterceptor { reply(it.request()) }.build()
        val file = dir.newFile()
        runBlocking { downloadMedia(client, "https://example.test/video", file, limit) }
        return file.readBytes()
    }
    private fun Request.answer(code: Int, bytes: ByteArray, range: String? = null): Response =
        Response.Builder().request(this).protocol(Protocol.HTTP_1_1).code(code).message("test")
            .apply { if (range != null) header("Content-Range", range) }.body(bytes.toResponseBody()).build()

    @Test fun assemblesTwoValidFragments() {
        assertArrayEquals(content, transfer { req ->
            if (req.header("Range")!!.startsWith("bytes=0-")) req.answer(206, content.copyOf(2), "bytes 0-1/5")
            else req.answer(206, content.copyOfRange(2, 5), "bytes 2-4/5")
        })
    }
    @Test fun fullResponseReplacesPartialData() {
        assertArrayEquals(content, transfer { req ->
            if (req.header("Range")!!.startsWith("bytes=0-")) req.answer(206, content.copyOf(2), "bytes 0-1/5")
            else req.answer(200, content)
        })
    }
    @Test fun invalidRangeUsesFullDownload() {
        assertArrayEquals(content, transfer { req ->
            if (req.header("Range") == null) req.answer(200, content)
            else req.answer(206, content.copyOf(2), "bytes 1-2/5")
        })
    }
    @Test fun rejectsOversizedAndTruncatedResponses() {
        assertThrows(IOException::class.java) { transfer(2) { it.answer(200, content) } }
        assertThrows(IOException::class.java) { transfer { it.answer(206, content.copyOf(2), "bytes 0-4/5") } }
    }
    @Test fun librarySurvivesReopenAndClearingHistoryPreservesLikes() {
        val store = mutableMapOf<String, String>()
        fun open() = TubeLibrary(store::get) { key, value -> if (value == null) store.remove(key) else store[key] = value }
        val video = TubeVideo("12345678901", "Ejemplo", "Canal", "", channelUrl = "https://example.test/channel")
        open().apply { toggleLike(video); toggleSubscription(video); recordHistory(video); saveDownload(video) }
        open().apply {
            assertEquals(listOf(video), history())
            clearHistory()
            assertTrue(isLiked(video.id))
            assertTrue(isSubscribed(video.channelUrl, video.channel))
            assertEquals(listOf(video), downloads())
            forgetDownload(video.id)
        }
        assertTrue(open().history().isEmpty())
        assertTrue(open().downloads().isEmpty())
    }
}
