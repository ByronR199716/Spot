package com.marco.nuvox.desktop

import org.json.JSONArray
import java.time.Instant

internal class ParsedSessionCookies(
    val musicCookie: String,
    val tubeCookie: String,
    val accountsCookie: String?,
    val accountsHost: String?
)

internal object SessionCookieParser {
    private val cookieName = Regex("[!#$%&'*+.^_`|~0-9A-Za-z-]+")
    private val cookieHeader = Regex("""(?i)^[ \t]*cookie[ \t]*:[ \t]*(.*)$""")
    private val curlStart = Regex("""(?i)^curl(?:\.exe)?(?:\s|$)""")
    private val curlToken = Regex("""(?:\$?'[^']*'|"(?:\\.|[^"\\])*"|[^\s'"])+""")
    private val accountsDomain = Regex("""(?:accounts\.)?google\.(com|co\.[a-z]{2}|com\.[a-z]{2}|[a-z]{2})""")
    private val sessionNames = setOf("SAPISID", "__Secure-3PAPISID")

    private class ScopedCookie(
        val domain: String,
        val includeSubdomains: Boolean,
        val path: String,
        val name: String,
        val value: String
    )

    fun parse(rawMusic: String, rawAccounts: String = ""): ParsedSessionCookies {
        val music = rawMusic.trim().trimStart('\uFEFF').trim()
        val scoped = scopedCookies(music)
        val accountInput = rawAccounts.trim().trimStart('\uFEFF').trim()
        val explicitScopedAccounts = scopedCookies(accountInput)
        val scopedAccounts = explicitScopedAccounts ?: scoped.orEmpty()
        val host = scopedAccounts.firstOrNull { accountsDomain.matches(it.domain) && it.domain.startsWith("accounts.") }
            ?.domain ?: "accounts.google.com"
        val accounts = if (accountInput.isNotEmpty() && explicitScopedAccounts == null) {
            unscopedHeader(accountInput)
        } else {
            scopedHeader(scopedAccounts.filter { accountsDomain.matches(it.domain) }, host, "/ListAccounts")
        }
        return ParsedSessionCookies(
            musicCookie = if (scoped == null) unscopedHeader(music)
                else scopedHeader(scoped, "music.youtube.com", "/youtubei/v1/account/account_menu"),
            tubeCookie = if (scoped == null) unscopedHeader(music)
                else scopedHeader(scoped, "www.youtube.com", "/youtubei/v1/browse"),
            accountsCookie = accounts.takeIf { it.isNotEmpty() },
            accountsHost = host.takeIf { it != "accounts.google.com" || scopedAccounts.any { it.domain == host } }
        )
    }

    fun hasSession(cookie: String): Boolean =
        cookie.split(';').mapNotNull(::parsePair).any { (name, value) -> name in sessionNames && value.isNotEmpty() }

    private fun unscopedHeader(text: String): String {
        val lines = text.lineSequence().takeWhile { it.isNotBlank() }.toList()
        val values = if (curlStart.containsMatchIn(text)) {
            curlCookies(text)
        } else {
            val headers = lines.mapNotNull { cookieHeader.matchEntire(it)?.groupValues?.get(1) }
            if (headers.isNotEmpty()) headers else listOfNotNull(lines.singleOrNull())
        }
        return values.flatMap { it.split(';') }.mapNotNull(::parsePair)
            .distinctBy { it.first }.joinToString("; ") { (name, value) -> "$name=$value" }
    }

    // Lee los argumentos como texto. Nunca ejecuta el comando ni abre rutas indicadas por -b.
    private fun curlCookies(command: String): List<String> {
        val normalized = command.replace(Regex("""[\\^]\r?\n"""), "")
            .replace(Regex("""\^(["^&|<>])"""), "$1")
        val args = curlToken.findAll(normalized).map { it.value }.toList()
        val cookies = mutableListOf<String>()
        var index = 1
        while (index < args.size) {
            val option = args[index++]
            val flag = option.substringBefore('=')
            if (flag in setOf("-b", "--cookie", "-H", "--header")) {
                val argument = if ('=' in option) option.substringAfter('=') else args.getOrNull(index++) ?: break
                val value = argument.removePrefix("$'").removeSuffix("'")
                    .removeSurrounding("\"").removePrefix("'").replace("\\\"", "\"")
                if (flag == "-b" || flag == "--cookie") cookies += value
                else cookieHeader.matchEntire(value)?.groupValues?.get(1)?.let(cookies::add)
            }
        }
        return cookies
    }

    private fun scopedCookies(text: String): List<ScopedCookie>? {
        if (text.startsWith("[")) {
            return runCatching {
                val entries = JSONArray(text)
                (0 until entries.length()).mapNotNull { index ->
                    val entry = entries.optJSONObject(index) ?: return@mapNotNull null
                    val domain = entry.optString("domain").lowercase()
                    ScopedCookie(
                        domain.trimStart('.'), !entry.optBoolean("hostOnly", !domain.startsWith('.')),
                        entry.optString("path", "/"), entry.optString("name"), entry.optString("value")
                    )
                }
            }.getOrDefault(emptyList())
        }
        val lines = text.lines()
        if (lines.none { it.startsWith("# Netscape", ignoreCase = true) || it.count { char -> char == '\t' } >= 6 }) return null
        val now = Instant.now().epochSecond
        return lines.mapNotNull { line ->
            val fields = line.removePrefix("#HttpOnly_").split('\t', limit = 7)
            if (fields.size != 7 || fields[0].startsWith('#')) return@mapNotNull null
            val domain = fields[0].trimStart('.').lowercase()
            if (domain != "youtube.com" && !domain.endsWith(".youtube.com") &&
                domain != "google.com" && !domain.endsWith(".google.com")
            ) return@mapNotNull null
            val includeSubdomains = fields[1].lowercase().toBooleanStrictOrNull() ?: return@mapNotNull null
            val expires = fields[4].toLongOrNull() ?: return@mapNotNull null
            if (expires != 0L && expires <= now) return@mapNotNull null
            ScopedCookie(domain, includeSubdomains, fields[2], fields[5], fields[6])
        }
    }

    private fun scopedHeader(cookies: List<ScopedCookie>, host: String, path: String): String =
        cookies.filter {
            (host == it.domain || (it.includeSubdomains && host.endsWith(".${it.domain}"))) &&
                (path == it.path || path.startsWith(it.path.trimEnd('/') + "/"))
        }.sortedByDescending { it.path.length }
            .mapNotNull { parsePair("${it.name}=${it.value}") }
            .distinctBy { it.first }.joinToString("; ") { (name, value) -> "$name=$value" }

    private fun parsePair(segment: String): Pair<String, String>? {
        val separator = segment.indexOf('=')
        if (separator < 1) return null
        val name = segment.substring(0, separator).trim()
        val value = segment.substring(separator + 1).trim().removeSurrounding("\"")
        if (!cookieName.matches(name) || value.any { it !in '\u0021'..'\u007e' || it in "\",;\\" }) return null
        return name to value
    }
}
