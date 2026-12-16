package com.marco.nuvox.desktop

import kotlinx.coroutines.suspendCancellableCoroutine
import org.json.JSONObject
import java.io.File
import java.nio.file.Files
import kotlin.concurrent.thread
import kotlin.coroutines.resume

// Inicio de sesión de Google en una ventanita aparte con el WebView2 de Windows
// (desktop/login-helper). La app solo recibe las cookies al terminar.

internal sealed interface GoogleLoginResult {
    /** Arreglo JSON de cookies, en el formato que ya lee SessionCookieParser. */
    class Cookies(val json: String) : GoogleLoginResult
    data object Cancelled : GoogleLoginResult
    data object Failed : GoogleLoginResult
}

internal object DesktopGoogleLogin {
    private const val START_URL = "https://accounts.google.com/ServiceLogin?service=youtube&uilel=3&passive=true" +
        "&continue=https%3A%2F%2Fwww.youtube.com%2Fsignin%3Faction_handle_signin%3Dtrue%26app%3Ddesktop" +
        "%26hl%3Des%26next%3Dhttps%253A%252F%252Fwww.youtube.com%252F&hl=es"

    private fun helper(): File? = System.getProperty("compose.application.resources.dir")
        ?.let { File(it, "login-helper/SpotMusicLogin.exe") }
        ?.takeIf(File::isFile)

    val available: Boolean get() = helper() != null

    fun parse(output: String): GoogleLoginResult = runCatching {
        val result = JSONObject(output.trim().lines().last())
        when (result.getString("status")) {
            "ok" -> GoogleLoginResult.Cookies(result.getJSONArray("cookies").toString())
            "cancelled" -> GoogleLoginResult.Cancelled
            else -> GoogleLoginResult.Failed
        }
    }.getOrDefault(GoogleLoginResult.Failed)

    suspend fun signIn(): GoogleLoginResult {
        val exe = helper() ?: return GoogleLoginResult.Failed
        return suspendCancellableCoroutine { continuation ->
            val worker = thread(start = false, name = "google-login", isDaemon = true) {
                var profile: File? = null
                val result = runCatching {
                    // Perfil nuevo cada vez: para Google siempre es un primer inicio de sesión.
                    profile = Files.createTempDirectory("SpotMusic-login-").toFile()
                    val process = ProcessBuilder(exe.absolutePath, profile!!.absolutePath, START_URL)
                        .redirectError(ProcessBuilder.Redirect.DISCARD)
                        .start()
                    continuation.invokeOnCancellation { process.destroy() }
                    val output = process.inputStream.readBytes().toString(Charsets.UTF_8)
                    process.waitFor()
                    parse(output)
                }.getOrDefault(GoogleLoginResult.Failed)
                if (continuation.isActive) continuation.resume(result)
                // WebView2 tarda un momento en soltar sus archivos.
                for (attempt in 1..10) {
                    Thread.sleep(1000)
                    if (profile?.deleteRecursively() != false) break
                }
            }
            worker.start()
        }
    }
}
