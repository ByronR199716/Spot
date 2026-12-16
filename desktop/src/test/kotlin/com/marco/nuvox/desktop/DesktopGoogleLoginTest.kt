package com.marco.nuvox.desktop

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DesktopGoogleLoginTest {
    @Test
    fun cookiesDeLaVentanitaSirvenParaLaSesion() {
        val output = """{"status":"ok","cookies":[""" +
            """{"name":"SAPISID","value":"prueba","domain":".youtube.com","path":"/"},""" +
            """{"name":"LSID","value":"otra","domain":"accounts.google.com","path":"/"}]}"""
        val result = DesktopGoogleLogin.parse(output + "\n")
        assertTrue(result is GoogleLoginResult.Cookies)
        val parsed = SessionCookieParser.parse((result as GoogleLoginResult.Cookies).json)
        assertEquals("SAPISID=prueba", parsed.musicCookie)
        assertEquals("SAPISID=prueba", parsed.tubeCookie)
        assertEquals("LSID=otra", parsed.accountsCookie)
    }

    @Test
    fun cancelarYErrores() {
        assertEquals(GoogleLoginResult.Cancelled, DesktopGoogleLogin.parse("""{"status":"cancelled"}"""))
        assertEquals(GoogleLoginResult.Failed, DesktopGoogleLogin.parse("basura"))
        assertEquals(GoogleLoginResult.Failed, DesktopGoogleLogin.parse("""{"status":"error"}"""))
    }
}
