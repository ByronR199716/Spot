package com.marco.nuvox.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class YouTubePlaylistLinkTest {
    @Test
    fun extractsThePlaylistFromSharedAndEmbeddedYouTubeLinks() {
        assertEquals("VLPLabc_12", YouTubePlaylistLink.browseId("Mi playlist (https://youtu.be/abcdefghijk?list=PLabc_12)"))
        assertEquals("VLPLabc_12", YouTubePlaylistLink.browseId("https://youtube.com/embed/videoseries?list=PLabc_12"))
        assertNull(YouTubePlaylistLink.browseId("https://example.org/?url=https://youtu.be/abcdefghijk?list=PLabc_12"))
    }

    @Test
    fun newPipeUsesTheRawPlaylistIdFromYouTubeMusicAndWatchLinks() {
        for (link in listOf(
            "https://music.youtube.com/playlist?list=VLPLabc_12&si=abc",
            "https://www.youtube.com/watch?v=video&list=PLabc_12"
        )) {
            val browseId = checkNotNull(YouTubePlaylistLink.browseId(link))
            assertEquals(
                "https://www.youtube.com/playlist?list=PLabc_12",
                YouTubePlaylistImporter.canonicalPlaylistUrl(browseId)
            )
        }
    }

    @Test
    fun extractsBrowseIdFromPlaylistAndWatchLinks() {
        assertEquals("VLPLabc_12", YouTubePlaylistLink.browseId("https://www.youtube.com/playlist?list=PLabc_12"))
        assertEquals("VLPLabc_12", YouTubePlaylistLink.browseId("music.youtube.com/playlist?list=VLPLabc_12&si=abc"))
        assertEquals("VLRDabc-12", YouTubePlaylistLink.browseId("https://youtube.com/watch?v=video&list=RDabc-12"))
    }

    @Test
    fun rejectsLinksWithoutAValidPlaylistIdOnYouTube() {
        assertNull(YouTubePlaylistLink.browseId("https://youtube.com/watch?v=video"))
        assertNull(YouTubePlaylistLink.browseId("https://youtube.com/playlist?list=PL%20abc"))
        assertNull(YouTubePlaylistLink.browseId("https://youtube.com.example.org/playlist?list=PLabc"))
        assertNull(YouTubePlaylistLink.browseId("https://youtube.com/channel/test?list=PLabc"))
    }
}
