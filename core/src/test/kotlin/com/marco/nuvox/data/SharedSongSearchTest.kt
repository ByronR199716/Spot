package com.marco.nuvox.data

import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SharedSongSearchTest {
    private val link = "https://share.google/testSong123"

    @Test fun sharedCaptionWorksEvenIfTheShortLinkExpires() {
        assertEquals(SharedSongSearch(query = "Pensamientos"), parseSharedSong("Pensamientos $link"))
        assertEquals(SharedSongSearch(query = "Pensamientos"), parseSharedSong(link, "Pensamientos - Búsqueda de Google"))
        assertEquals(SharedSongSearch(googleLink = link), parseSharedSong(link, "Google"))
    }

    @Test fun fullSearchUrlKeepsArtistAccentsAndVersion() {
        val url = "https://www.google.com.ar/search?q=Pensamientos+%C2%B7+Artista+%28en+vivo%29&source=sh"
        assertEquals("Pensamientos · Artista (en vivo)", parseSharedSong(url).query)
        assertEquals("Pensamientos", parseSharedSong("Pensamientos").query)
        assertEquals(SharedSongSearch(), parseSharedSong("https://other.example/search?q=unrelated"))
    }

    @Test fun resolvesRedirectsWithoutSearchingTheOpaqueIdOrFetchingThirdPartySites() = runBlocking {
        val wrapper = "https://www.google.com/share.google?q=testSong123"
        suspend fun follow(destination: String): String? {
            val seen = mutableListOf<String>()
            val client = OkHttpClient.Builder().addInterceptor { chain ->
                val from = chain.request().url.toString()
                seen.add(from)
                Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                    .code(302).message("Found").body("".toResponseBody())
                    .header("Location", if (from == link) wrapper else destination).build()
            }.build()
            val query = resolveSharedGoogleSong(link, client)
            assertEquals(listOf(link, wrapper), seen)
            return query
        }
        assertEquals("Pensamientos Artista", follow("/search?q=Pensamientos+Artista"))
        assertNull(follow("https://share.google/error"))
        assertNull(follow("https://other.example/track"))
    }
}
