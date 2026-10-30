package com.marco.nuvox.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppLogicUnitTest {

    @Test
    fun appSecurity_sanitizeLogMessage_redactsSensitiveCookies() {
        val rawLog = "Headers: Cookie=SAPISID=abc123secret; SSID=xyz789; PREF=volume=100"
        val sanitized = AppSecurity.sanitizeLogMessage(rawLog)

        assertTrue("SAPISID debe ser redactado", sanitized.contains("SAPISID=***REDACTED***"))
        assertTrue("SSID debe ser redactado", sanitized.contains("SSID=***REDACTED***"))
        assertFalse("No debe contener el secreto original", sanitized.contains("abc123secret"))
        assertTrue("Cookies no sensibles deben permanecer", sanitized.contains("PREF=volume=100"))
    }

    @Test
    fun appSecurity_sanitizeLogMessage_redactsAuthHeader() {
        val rawLog = "Authorization: SAPISIDHASH 1699999999_abcdef0123456789"
        val sanitized = AppSecurity.sanitizeLogMessage(rawLog)

        assertTrue("SAPISIDHASH debe ser redactado", sanitized.contains("SAPISIDHASH ***REDACTED***"))
        assertFalse("El hash no debe aparecer", sanitized.contains("abcdef0123456789"))
    }

    @Test
    fun duplicatesDetector_normalize_cleansNoiseAndAccents() {
        val dirtyTitle = "Canción Especial (Official Music Video) [Lyrics]"
        val normalized = DuplicatesDetector.normalize(dirtyTitle)

        assertEquals("cancion especial", normalized)
    }

    @Test
    fun duplicatesDetector_normalize_cleansParenthesisAndExtraSpaces() {
        val dirtyTitle = "  My Song   (feat. Artist X)  - Official Video  "
        val normalized = DuplicatesDetector.normalize(dirtyTitle)

        assertEquals("my song", normalized)
    }
}