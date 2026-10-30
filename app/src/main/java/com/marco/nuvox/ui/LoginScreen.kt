package com.marco.nuvox.ui

import android.annotation.SuppressLint
import android.webkit.CookieManager
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import com.marco.nuvox.data.AppSecurity
import com.marco.nuvox.data.AppSettings
import com.marco.nuvox.data.YTMusicApi
import kotlinx.coroutines.launch
import org.json.JSONObject
import org.json.JSONTokener

private const val LOGIN_URL =
    "https://accounts.google.com/ServiceLogin?service=youtube&continue=https://music.youtube.com/"
private const val MUSIC_COOKIE_DOMAIN = "https://music.youtube.com"

private val ACCOUNTS_HOST_REGEX = Regex("""https://(accounts\.google\.[a-z.]+)/""")

// Lista blanca estricta de dominios permitidos durante el flujo OAuth/WebLogin de Google
private val ALLOWED_LOGIN_HOST_SUFFIXES = listOf(
    "google.com",
    "youtube.com",
    "gstatic.com",
    "googleusercontent.com",
    "googleapis.com",
    "gvt1.com"
)

private fun isAllowedLoginUrl(url: String): Boolean {
    return runCatching {
        val uri = android.net.Uri.parse(url)
        val scheme = uri.scheme?.lowercase() ?: return false
        if (scheme != "https") return false
        val host = uri.host?.lowercase() ?: return false
        ALLOWED_LOGIN_HOST_SUFFIXES.any { allowed ->
            host == allowed || host.endsWith(".$allowed") || host.startsWith("accounts.google.")
        }
    }.getOrDefault(false)
}

private fun secureAuthLog(message: String) {
    if (AppSettings.debugLogs) {
        android.util.Log.d("NuvoxAuth", AppSecurity.sanitizeLogMessage(message))
    }
}

private const val PROFILE_PHOTO_JS = """
(function() {
    function findImgSrcIn(el) {
        if (!el) return null;
        if (el.tagName === 'IMG' && el.src) return el.src;
        var innerImg = el.querySelector && el.querySelector('img');
        if (innerImg && innerImg.src) return innerImg.src;
        if (el.shadowRoot) {
            var shadowImg = el.shadowRoot.querySelector('img');
            if (shadowImg && shadowImg.src) return shadowImg.src;
        }
        return null;
    }
    function collect(root, avatarEls, allImgs) {
        var all = root.querySelectorAll('*');
        for (var i = 0; i < all.length; i++) {
            var el = all[i];
            if (el.id && el.id.toLowerCase().indexOf('avatar') !== -1) {
                avatarEls.push(el);
            }
            if (el.tagName === 'IMG' && el.src) {
                allImgs.push(el.src);
            }
            if (el.shadowRoot) collect(el.shadowRoot, avatarEls, allImgs);
        }
    }
    var avatarEls = [];
    var allImgs = [];
    collect(document, avatarEls, allImgs);

    var avatarSrcs = [];
    for (var j = 0; j < avatarEls.length; j++) {
        var src = findImgSrcIn(avatarEls[j]);
        if (src) avatarSrcs.push(src);
    }

    var googleImgs = allImgs.filter(function(src) {
        return src.indexOf('googleusercontent.com') !== -1;
    });

    return JSON.stringify({
        chosen: avatarSrcs[0] || null,
        avatarIdMatches: avatarSrcs,
        allGoogleImgs: googleImgs
    });
})();
"""

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun LoginScreen(onLoginSuccess: () -> Unit) {
    val context = LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var detectedAccountsHost = remember { "accounts.google.com" }
    var webViewRef: WebView? = remember { null }

    DisposableEffect(Unit) {
        onDispose {
            // Limpiar caché en RAM y formulario al cerrar la pantalla de login
            webViewRef?.apply {
                stopLoading()
                clearCache(true)
                clearFormData()
                clearHistory()
                destroy()
            }
        }
    }

    AndroidView(
        modifier = Modifier.fillMaxSize(),
        factory = {
            WebView(context).apply {
                webViewRef = this
                settings.apply {
                    javaScriptEnabled = true
                    domStorageEnabled = true
                    databaseEnabled = false
                    // Hardening de seguridad del WebView
                    allowFileAccess = false
                    allowContentAccess = false
                    @Suppress("DEPRECATION")
                    allowFileAccessFromFileURLs = false
                    @Suppress("DEPRECATION")
                    allowUniversalAccessFromFileURLs = false
                    javaScriptCanOpenWindowsAutomatically = false
                    setSupportMultipleWindows(false)
                    mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                        safeBrowsingEnabled = true
                    }
                    saveFormData = false
                }

                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(
                        view: WebView?,
                        request: android.webkit.WebResourceRequest?
                    ): Boolean {
                        val url = request?.url?.toString().orEmpty()
                        if (!isAllowedLoginUrl(url)) {
                            secureAuthLog("Navegación bloqueada por seguridad hacia URL no autorizada: $url")
                            return true // Bloquea la carga
                        }

                        ACCOUNTS_HOST_REGEX.find(url)?.groupValues?.get(1)?.let { host ->
                            if (host != detectedAccountsHost) {
                                secureAuthLog("Dominio de accounts detectado: $host")
                                detectedAccountsHost = host
                            }
                        }
                        return false
                    }

                    override fun onPageStarted(
                        view: WebView?,
                        url: String?,
                        favicon: android.graphics.Bitmap?
                    ) {
                        super.onPageStarted(view, url, favicon)
                        if (url != null && !isAllowedLoginUrl(url)) {
                            view?.stopLoading()
                            return
                        }
                        secureAuthLog("onPageStarted: host=${android.net.Uri.parse(url.orEmpty()).host}")
                    }

                    override fun onPageFinished(view: WebView?, url: String?) {
                        super.onPageFinished(view, url)

                        val musicCookie = CookieManager.getInstance().getCookie(MUSIC_COOKIE_DOMAIN)
                        val accountsCookie = CookieManager.getInstance()
                            .getCookie("https://$detectedAccountsHost")

                        secureAuthLog(
                            "onPageFinished: accountsHost=$detectedAccountsHost, " +
                                    "tieneSAPISID=${musicCookie?.contains("SAPISID") == true}"
                        )

                        scope.launch {
                            val photoUrl = YTMusicApi.tryFetchProfilePhotoViaListAccounts()
                            photoUrl?.let { YTMusicApi.cacheProfilePhotoUrl(context, it) }
                        }

                        if (musicCookie != null && musicCookie.contains("SAPISID")) {
                            scope.launch {
                                YTMusicApi.loginWithCookies(
                                    context = context,
                                    musicCookie = musicCookie,
                                    accountsCookie = accountsCookie,
                                    accountsHost = detectedAccountsHost
                                )
                                // Una vez capturadas y cifradas las cookies en AppSettings,
                                // limpiamos las cookies residuales del WebView por seguridad
                                CookieManager.getInstance().flush()
                                onLoginSuccess()
                            }

                            runProfilePhotoExtraction(view) { photoUrl, _, retryScheduled ->
                                if (photoUrl != null) {
                                    YTMusicApi.cacheProfilePhotoUrl(context, photoUrl)
                                } else if (!retryScheduled) {
                                    secureAuthLog("No se encontró foto de perfil tras el reintento")
                                }
                            }
                        }
                    }
                }

                loadUrl(LOGIN_URL)
            }
        }
    )
}

private data class ProfilePhotoResult(
    val chosen: String?,
    val avatarIdMatches: List<String>,
    val allGoogleImgs: List<String>
)

private fun parseProfilePhotoResult(rawResult: String?): ProfilePhotoResult {
    if (rawResult.isNullOrBlank() || rawResult == "null") {
        return ProfilePhotoResult(chosen = null, avatarIdMatches = emptyList(), allGoogleImgs = emptyList())
    }
    return try {
        val jsonString = JSONTokener(rawResult).nextValue() as? String
            ?: return ProfilePhotoResult(null, emptyList(), emptyList())
        val obj = JSONObject(jsonString)

        fun readStringList(key: String): List<String> {
            val arr = obj.optJSONArray(key) ?: return emptyList()
            val list = mutableListOf<String>()
            for (i in 0 until arr.length()) {
                arr.optString(i).takeIf { it.isNotBlank() }?.let { list.add(it) }
            }
            return list
        }

        ProfilePhotoResult(
            chosen = obj.optString("chosen").takeIf { it.isNotBlank() && it != "null" },
            avatarIdMatches = readStringList("avatarIdMatches"),
            allGoogleImgs = readStringList("allGoogleImgs")
        )
    } catch (e: Exception) {
        ProfilePhotoResult(null, emptyList(), emptyList())
    }
}

private fun runProfilePhotoExtraction(
    view: WebView?,
    attempt: Int = 1,
    onResult: (photoUrl: String?, avatarIdMatches: List<String>, retryScheduled: Boolean) -> Unit
) {
    view?.evaluateJavascript(PROFILE_PHOTO_JS) { rawResult ->
        val parsed = parseProfilePhotoResult(rawResult)
        if (parsed.chosen == null && attempt == 1) {
            view.postDelayed({
                runProfilePhotoExtraction(view, attempt = 2, onResult = onResult)
            }, 2000L)
            onResult(null, parsed.avatarIdMatches, true)
        } else {
            onResult(parsed.chosen, parsed.avatarIdMatches, false)
        }
    }
}