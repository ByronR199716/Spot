package com.marco.nuvox.data

import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup
import java.io.IOException
import java.util.concurrent.TimeUnit

data class SharedSongSearch(val query: String? = null, val googleLink: String? = null)

private val webLink = Regex("""(?i)https?://[^\s<>"“”]+""")
private val whitespace = Regex("""[\s\p{Z}]+""")
private val googleSuffix = Regex("""(?i)\s+[-–—|]\s+(?:Google Search|Búsqueda de Google|Buscar con Google|Google)$""")
private val shortHosts = setOf("share.google", "search.app", "g.co")
private val genericTitles = setOf("Google", "Google Search", "Búsqueda de Google", "Buscar con Google", "Compartir", "Share")
private val linkClient = OkHttpClient.Builder()
    .followRedirects(false)
    .followSslRedirects(false)
    .callTimeout(5, TimeUnit.SECONDS)
    .build()

private fun songTitle(raw: CharSequence?): String? {
    val text = raw?.take(8192)?.toString() ?: return null
    val title = webLink.replace(text, " ").replace(whitespace, " ").trim()
        .trimEnd('|', '•', '–', '—').trimEnd().replace(googleSuffix, "")
    return title.take(250).takeIf {
        it.any(Char::isLetterOrDigit) && "://" !in it && genericTitles.none { generic -> generic.equals(it, true) }
    }
}

private fun HttpUrl.isGoogleDomain(): Boolean {
    val domain = topPrivateDomain() ?: return false
    return (host == domain || host == "www.$domain") && domain.substringBefore('.') == "google"
}

private fun HttpUrl.searchQuery(): String? =
    if (encodedPath.trimEnd('/') == "/search" && isGoogleDomain()) songTitle(queryParameter("q")) else null

private fun HttpUrl.canFetch(): Boolean {
    if (!isHttps || port != 443 || username.isNotEmpty() || password.isNotEmpty()) return false
    if (host in shortHosts) return encodedPath !in setOf("/", "/error")
    // Los enlaces cortos de Google pueden pasar por /share.google?q=<identificador opaco>.
    return host in setOf("www.google.com", "google.com", "www.google.com.ar", "google.com.ar") &&
        encodedPath in setOf("/share.google", "/search", "/url")
}

fun parseSharedSong(text: CharSequence?, vararg titles: CharSequence?): SharedSongSearch {
    val shared = text?.take(8192)?.toString().orEmpty()
    val urls = webLink.findAll(shared).mapNotNull { it.value.trimEnd('.', ',', ')', ']').toHttpUrlOrNull() }.toList()
    val query = urls.firstNotNullOfOrNull { it.searchQuery() } ?: songTitle(shared) ?: titles.firstNotNullOfOrNull(::songTitle)
    return if (query != null) SharedSongSearch(query = query)
    else SharedSongSearch(googleLink = urls.firstOrNull { it.canFetch() }?.toString())
}

suspend fun resolveSharedGoogleSong(link: String): String? = resolveSharedGoogleSong(link, linkClient)

internal suspend fun resolveSharedGoogleSong(link: String, client: OkHttpClient): String? = withTimeoutOrNull(8_000) {
    var url = link.toHttpUrlOrNull() ?: return@withTimeoutOrNull null
    try {
        repeat(5) {
            url.searchQuery()?.let { return@withTimeoutOrNull it }
            if (!url.canFetch()) return@withTimeoutOrNull null
            val request = Request.Builder().url(url).build()
            val (location, title) = client.newCall(request).awaitResponse { response ->
                val redirect = if (response.isRedirect) response.header("Location") else null
                val pageTitle = if (response.isSuccessful && url.isGoogleDomain() && url.encodedPath == "/search") {
                    val head = Jsoup.parse(response.peekBody(96 * 1024L).string())
                    songTitle(head.selectFirst("meta[property=og:title]")?.attr("content")) ?: songTitle(head.title())
                } else null
                redirect to pageTitle
            }
            if (location == null) return@withTimeoutOrNull title
            url = url.resolve(location) ?: return@withTimeoutOrNull null
        }
        url.searchQuery()
    } catch (_: IOException) {
        null
    }
}
