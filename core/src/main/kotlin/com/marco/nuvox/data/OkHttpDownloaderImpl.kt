package com.marco.nuvox.data

import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Response as NPResponse
import org.schabi.newpipe.extractor.downloader.Request as NPRequest

class OkHttpDownloaderImpl(
    private val client: OkHttpClient,
    private val youtubeAcceptLanguage: String? = null
) : Downloader() {
    override fun execute(request: NPRequest): NPResponse {
        val url = request.url().toHttpUrl()
        val builder = Request.Builder().url(url)
        request.headers().forEach { (key, values) ->
            values.forEach { builder.addHeader(key, it) }
        }
        if (youtubeAcceptLanguage != null && (url.host == "youtube.com" || url.host.endsWith(".youtube.com"))) {
            builder.header("Accept-Language", youtubeAcceptLanguage)
        }
        val body = request.dataToSend()?.toRequestBody()
        builder.method(request.httpMethod(), body)

        client.newCall(builder.build()).execute().use { response ->
            val bodyString = response.body?.string() ?: ""
            return NPResponse(
                response.code,
                response.message,
                response.headers.toMultimap(),
                bodyString,
                response.request.url.toString()
            )
        }
    }
}