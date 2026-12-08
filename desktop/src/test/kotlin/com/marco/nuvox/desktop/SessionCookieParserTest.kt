package com.marco.nuvox.desktop

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionCookieParserTest {
    @Test
    fun normalizesRawCookiePairs() {
        val result = SessionCookieParser.parse("  SAPISID = fake; PREF=abc==; PREF=duplicate;  ")
        assertEquals("SAPISID=fake; PREF=abc==", result.musicCookie)
        assertTrue(SessionCookieParser.hasSession(result.musicCookie))
        assertNull(result.accountsCookie)
    }

    @Test
    fun parsesBashCurlCookieFlagAndIgnoresBody() {
        val command = "curl 'https://music.youtube.com/' \\\n" +
            "  --data-raw '{\"cookie\":\"ignored\"}' \\\n" +
            "  -b 'SAPISID=fake; PREF=bash'"
        assertEquals("SAPISID=fake; PREF=bash", SessionCookieParser.parse(command).musicCookie)
    }

    @Test
    fun parsesWindowsCurlHeaderAndContinuations() {
        val command = "curl.exe ^\"https://music.youtube.com/^\" ^\r\n" +
            "  -H ^\"accept: */*^\" ^\r\n" +
            "  -H ^\"cOoKiE: __Secure-3PAPISID=fake; PREF=cmd^\""
        assertEquals("__Secure-3PAPISID=fake; PREF=cmd", SessionCookieParser.parse(command).musicCookie)
    }

    @Test
    fun parsesOnlyCookieHeadersFromHttpBlock() {
        val block = "GET / HTTP/1.1\r\nHost: music.youtube.com\r\ncOoKiE: SAPISID=fake\r\n" +
            "Cookie: PREF=headers\r\nX-Trace: ignored\r\n\r\nCookie: BODY=ignored"
        assertEquals("SAPISID=fake; PREF=headers", SessionCookieParser.parse(block).musicCookie)
    }

    @Test
    fun filtersNetscapeCookiesByDomainPathAndExpiry() {
        val text = listOf(
            "\uFEFF# Netscape HTTP Cookie File",
            "#HttpOnly_.youtube.com\tTRUE\t/\tTRUE\t0\tSAPISID\tfake",
            "music.youtube.com\tFALSE\t/\tTRUE\t0\tPREF\tnetscape",
            "accounts.google.com\tFALSE\t/\tTRUE\t0\tACCOUNT\tgoogle",
            ".google.com\tTRUE\t/\tTRUE\t0\tPREF\tgoogle",
            ".youtube.com.evil.test\tTRUE\t/\tTRUE\t0\tEVIL\tignored",
            "www.youtube.com\tFALSE\t/\tTRUE\t0\tPREF\ttube",
            ".youtube.com\tTRUE\t/private\tTRUE\t0\tWRONG_PATH\tignored",
            ".youtube.com\tTRUE\t/\tTRUE\t1\tEXPIRED\tignored"
        ).joinToString("\r\n")
        val parsed = SessionCookieParser.parse(text)
        assertEquals("SAPISID=fake; PREF=netscape", parsed.musicCookie)
        assertEquals("SAPISID=fake; PREF=tube", parsed.tubeCookie)
        assertEquals("ACCOUNT=google; PREF=google", parsed.accountsCookie)
        assertEquals("accounts.google.com", parsed.accountsHost)
    }

    @Test
    fun acceptsExistingCookieEditorJson() {
        val raw = """[{"domain":".youtube.com","name":"SAPISID","value":"fake"}]"""
        assertEquals("SAPISID=fake", SessionCookieParser.parse(raw).musicCookie)
    }

    @Test
    fun rejectsMissingEmptyAndLookalikeSessionCookies() {
        for (raw in listOf(
            "", "not a cookie", "PREF=SAPISID", "NOT_SAPISID=fake", "SAPISID=; PREF=ok",
            "Set-Cookie: SAPISID=fake", "curl 'https://music.youtube.com/' -b cookies.txt",
            "Host: music.youtube.com\n\nCookie: SAPISID=fake",
            ".google.com\tTRUE\t/\tTRUE\t0\tSAPISID\tgoogle-only"
        )) {
            assertFalse(SessionCookieParser.hasSession(SessionCookieParser.parse(raw).musicCookie))
        }
    }
}
