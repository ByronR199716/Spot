package com.marco.nuvox.desktop

import com.marco.nuvox.data.OkHttpDownloaderImpl
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Test
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.localization.Localization

class TubeLocaleTest {
    @Test fun desktopSendsASingleSpanishHeaderForRelatedSearchAndBrowse() {
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            assertEquals(listOf("es-AR,es;q=0.9"), request.headers("Accept-Language"))
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1)
                .code(200).message("OK").body("{}".toResponseBody()).build()
        }.build()
        val downloader = OkHttpDownloaderImpl(client, youtubeAcceptLanguage = "es-AR,es;q=0.9")
        for (endpoint in listOf("next", "search", "browse")) {
            val request = Request.newBuilder()
                .post("https://www.youtube.com/youtubei/v1/$endpoint", "{}".toByteArray())
                .localization(Localization("en", "US"))
                .build()
            downloader.execute(request)
        }
    }
}
