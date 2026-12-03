package com.marco.nuvox.data

import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class SpotifyPlaylistImporterTest {
    private val id = "37i9dQZF1DXcBWIGoYBM5M"

    @Test
    fun extractsPlaylistLinksFromSharedText() {
        assertEquals(id, SpotifyPlaylistImporter.extractPlaylistId("https://open.spotify.com/playlist/$id"))
        assertEquals(id, SpotifyPlaylistImporter.extractPlaylistId("Mi lista (https://open.spotify.com/playlist/$id?si=abc)"))
        assertEquals(id, SpotifyPlaylistImporter.extractPlaylistId("https://open.spotify.com/intl-es/playlist/$id/"))
    }

    @Test
    fun rejectsNonPlaylistAndSpoofedLinks() {
        assertNull(SpotifyPlaylistImporter.extractPlaylistId("https://open.spotify.com/track/$id"))
        assertNull(SpotifyPlaylistImporter.extractPlaylistId("https://open.spotify.com/playlist/${id}x"))
        assertNull(SpotifyPlaylistImporter.extractPlaylistId("https://open.spotify.com.example.org/playlist/$id"))
        assertNull(SpotifyPlaylistImporter.extractPlaylistId("https://example.org/?url=https://open.spotify.com/playlist/$id"))
    }

    @Test
    fun detectsShortLinksWithoutAssumingTheyArePlaylists() {
        for (host in listOf("spotify.link", "spoti.fi")) {
            val link = "https://$host/abc123?si=example"
            assertTrue(SpotifyPlaylistImporter.isShortLink(link))
            assertNull(SpotifyPlaylistImporter.extractPlaylistId(link))
        }
    }

    @Test
    fun resolvesShortLinkBeforeExtractingPlaylistId() = runBlocking {
        val visited = mutableListOf<String>()
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            val host = request.url.host
            visited.add(host)
            val location = when (host) {
                "spoti.fi" -> "https://spotify.link/second"
                "spotify.link" -> "https://open.spotify.com/playlist/$id?si=abc"
                else -> error("Solicitud inesperada a $host")
            }
            Response.Builder()
                .request(request)
                .protocol(Protocol.HTTP_1_1)
                .code(302)
                .message("Found")
                .header("Location", location)
                .body("".toResponseBody())
                .build()
        }.build()

        val link = SpotifyPlaylistImporter.resolveShortLink("https://spoti.fi/first", client)
        assertEquals(id, SpotifyPlaylistImporter.extractPlaylistId(link))
        assertEquals(listOf("spoti.fi", "spotify.link"), visited)
    }

    @Test
    fun parsesNextDataInSpotifyOrder() {
        val embed = SpotifyPlaylistImporter.parseEmbed(page("""
            {"type":"playlist","name":"Música para viajar","trackList":[
                {"title":"La primera","subtitle":"Artista A","entityType":"track"},
                {"title":"Sin datos del artista"},
                {"title":"La segunda","subtitle":"Artista B, Artista C","entityType":"track"}
            ]}
        """.trimIndent()))
        assertEquals("Música para viajar", embed.title)
        assertEquals(listOf(
            SpotifyPlaylistTrack("La primera", "Artista A"),
            null,
            SpotifyPlaylistTrack("La segunda", "Artista B, Artista C")
        ), embed.tracks)
    }

    @Test
    fun reportsUnavailableAndUnexpectedFormatInSpanish() {
        val unavailable = assertThrows(IllegalStateException::class.java) {
            SpotifyPlaylistImporter.parseEmbed(page("null"))
        }
        assertTrue(unavailable.message.orEmpty().contains("privada"))
        val changed = assertThrows(IllegalStateException::class.java) {
            SpotifyPlaylistImporter.parseEmbed(page("""{"name":"Ejemplo","tracks":[]}"""))
        }
        assertTrue(changed.message.orEmpty().contains("formato"))
    }

    private fun page(entity: String) = """
        <html><body>
          <script id="__NEXT_DATA__" type="application/json">
            {"props":{"pageProps":{"state":{"data":{"entity":$entity}}}}}
          </script>
        </body></html>
    """.trimIndent()
}
