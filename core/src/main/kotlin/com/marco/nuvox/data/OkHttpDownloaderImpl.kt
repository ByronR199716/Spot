package com.marco.nuvox.data

import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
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

        val call = client.newCall(builder.build())
        val scope = requestScope.get()
        scope?.attach(call)
        try {
            call.execute().use { response ->
                val bodyString = response.body?.string() ?: ""
                return NPResponse(
                    response.code,
                    response.message,
                    response.headers.toMultimap(),
                    bodyString,
                    response.request.url.toString()
                )
            }
        } finally {
            scope?.detach()
        }
    }

    companion object {
        private val requestScope = ThreadLocal<RequestScope>()

        // NewPipe es síncrono. Cancelar la llamada de OkHttp también interrumpe la espera de red.
        suspend fun <T> cancellableExtraction(extract: () -> T): T = withContext(Dispatchers.IO) {
            suspendCancellableCoroutine { continuation ->
                val scope = RequestScope()
                continuation.invokeOnCancellation { scope.cancel() }
                if (continuation.isActive) {
                    requestScope.set(scope)
                    try {
                        continuation.resumeWith(runCatching(extract))
                    } finally {
                        requestScope.remove()
                    }
                }
            }
        }
    }

    private class RequestScope {
        private var activeCall: Call? = null
        private var cancelled = false

        @Synchronized
        fun attach(call: Call) {
            activeCall = call
            if (cancelled) call.cancel()
        }

        @Synchronized
        fun detach() {
            activeCall = null
        }

        @Synchronized
        fun cancel() {
            cancelled = true
            activeCall?.cancel()
        }
    }
}
