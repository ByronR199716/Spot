package com.marco.nuvoxtube

import android.annotation.SuppressLint
import android.net.Uri
import android.os.Build
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.marco.nuvox.data.YTMusicApi
import kotlinx.coroutines.launch

private const val TUBE_LOGIN_URL =
    "https://accounts.google.com/ServiceLogin?service=youtube&continue=https://www.youtube.com/"
private const val YOUTUBE_COOKIE_DOMAIN = "https://www.youtube.com"
private const val MUSIC_COOKIE_DOMAIN = "https://music.youtube.com"

private val TUBE_ACCOUNTS_HOST_REGEX = Regex("""https://(accounts\.google\.[a-z.]+)/""")
private val ALLOWED_TUBE_LOGIN_HOSTS = listOf(
    "google.com",
    "youtube.com",
    "gstatic.com",
    "googleusercontent.com",
    "googleapis.com",
    "gvt1.com"
)

private fun isAllowedTubeLoginUrl(url: String): Boolean = runCatching {
    val uri = Uri.parse(url)
    if (uri.scheme?.lowercase() != "https") return false
    val host = uri.host?.lowercase() ?: return false
    val isRegionalAccounts = Regex("""^accounts\.google\.(com|co\.[a-z]{2}|com\.[a-z]{2}|[a-z]{2})$""").matches(host)
    isRegionalAccounts || ALLOWED_TUBE_LOGIN_HOSTS.any { allowed ->
        host == allowed || host.endsWith(".$allowed")
    }
}.getOrDefault(false)

@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun TubeLoginScreen(
    onLoginSuccess: () -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var detectedAccountsHost by remember { mutableStateOf("accounts.google.com") }
    var loading by remember { mutableStateOf(true) }
    var completed by remember { mutableStateOf(false) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    BackHandler(onBack = onClose)

    DisposableEffect(Unit) {
        onDispose {
            webViewRef?.apply {
                stopLoading()
                clearCache(true)
                clearFormData()
                clearHistory()
                destroy()
            }
            CookieManager.getInstance().removeAllCookies {
                CookieManager.getInstance().flush()
            }
        }
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = Color(0xFF101010),
        contentColor = Color.White
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onClose) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Volver")
                }
                Text(
                    "Iniciar sesión en YouTube",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
            }
            if (loading) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = {
                    WebView(context).apply {
                        webViewRef = this
                        CookieManager.getInstance().setAcceptCookie(true)
                        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                        settings.apply {
                            javaScriptEnabled = true
                            domStorageEnabled = true
                            databaseEnabled = false
                            allowFileAccess = false
                            allowContentAccess = false
                            @Suppress("DEPRECATION")
                            allowFileAccessFromFileURLs = false
                            @Suppress("DEPRECATION")
                            allowUniversalAccessFromFileURLs = false
                            javaScriptCanOpenWindowsAutomatically = false
                            setSupportMultipleWindows(false)
                            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                safeBrowsingEnabled = true
                            }
                            saveFormData = false
                        }

                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(
                                view: WebView?,
                                request: WebResourceRequest?
                            ): Boolean {
                                val url = request?.url?.toString().orEmpty()
                                if (!isAllowedTubeLoginUrl(url)) return true
                                TUBE_ACCOUNTS_HOST_REGEX.find(url)?.groupValues?.get(1)?.let { host ->
                                    detectedAccountsHost = host
                                }
                                return false
                            }

                            override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                                loading = true
                                if (url != null && !isAllowedTubeLoginUrl(url)) {
                                    view?.stopLoading()
                                }
                            }

                            override fun onPageFinished(view: WebView?, url: String?) {
                                loading = false
                                if (completed) return

                                val cm = CookieManager.getInstance()
                                val ytCookie = cm.getCookie(YOUTUBE_COOKIE_DOMAIN)
                                    ?: cm.getCookie(MUSIC_COOKIE_DOMAIN)
                                val hasSession = ytCookie != null && (
                                    ytCookie.contains("SAPISID=") ||
                                        ytCookie.contains("__Secure-3PAPISID=")
                                    )

                                if (hasSession && ytCookie != null) {
                                    completed = true
                                    val accountsCookie = cm.getCookie("https://$detectedAccountsHost")
                                    scope.launch {
                                        YTMusicApi.loginWithCookies(
                                            context = context,
                                            musicCookie = ytCookie,
                                            accountsCookie = accountsCookie,
                                            accountsHost = detectedAccountsHost
                                        )
                                        cm.removeAllCookies { cm.flush() }
                                        onLoginSuccess()
                                    }
                                }
                            }
                        }

                        loadUrl(TUBE_LOGIN_URL)
                    }
                }
            )
        }
    }
}