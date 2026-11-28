package com.marco.nuvox.connect

import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

private val probeClient by lazy {
    OkHttpClient.Builder().followRedirects(false).callTimeout(5, TimeUnit.SECONDS).build()
}

/** The URL is produced on the receiving device by its own catalog resolver. */
suspend fun canReadConnectAudio(localResolvedUrl: String): Boolean {
    val url = localResolvedUrl.toHttpUrlOrNull()?.takeIf { it.isHttps } ?: return false
    if (url.host != "googlevideo.com" && !url.host.endsWith(".googlevideo.com")) return false
    val request = Request.Builder().url(url).header("Range", "bytes=0-0")
        .header("Accept-Encoding", "identity").build()
    return suspendCancellableCoroutine { continuation ->
        val call = probeClient.newCall(request)
        continuation.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) = continuation.resume(false)
            override fun onResponse(call: Call, response: Response) {
                val readable = try {
                    response.use { it.isSuccessful && it.body?.source()?.request(1) == true }
                } catch (_: IOException) {
                    false
                }
                continuation.resume(readable)
            }
        })
    }
}
