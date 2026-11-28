package com.marco.nuvoxtube

import com.marco.nuvox.data.VideoPlaybackSources
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TubeLinkTest {
    private val video = "dQw4w9WgXcQ"
    private val playlist = "PL1234567890abcdefghij"

    @Test fun acceptsWatchLinksOnEveryYouTubeHost() {
        for (host in listOf("youtube.com", "www.youtube.com", "m.youtube.com")) {
            assertEquals(TubeLink.Video(video), parseTubeLink("https://$host/watch?v=$video"))
        }
        assertEquals(TubeLink.Video(video, music = true), parseTubeLink("https://music.youtube.com/watch?v=$video"))
    }

    @Test fun preservesShortsAndStartTimeInShortUrls() {
        assertEquals(TubeLink.Video(video, shorts = true), parseTubeLink("https://youtube.com/shorts/$video?si=ignored"))
        assertEquals(TubeLink.Video(video, 90_000), parseTubeLink("https://youtu.be/$video?t=1m30s&si=ignored"))
        assertEquals(TubeLink.Video(video, 1_000), parseTubeLink("http://youtu.be/$video#t=1"))
    }

    @Test fun preservesPlaylistContextAndIndex() {
        val context = TubeLink.Playlist(playlist, 4, music = true)
        assertEquals(context, parseTubeLink("https://music.youtube.com/playlist?list=$playlist&index=4"))
        assertEquals(
            TubeLink.Video(video, 62_000, music = true, playlist = context),
            parseTubeLink("https://music.youtube.com/watch?v=$video&list=$playlist&index=4&t=1m2s&si=abc&feature=shared")
        )
        assertEquals(TubeLink.Playlist(playlist), parseTubeLink("https://www.youtube.com/playlist?list=$playlist"))
        assertEquals(TubeLink.Playlist(playlist), parseTubeLink("https://youtube.com/embed/videoseries?list=$playlist"))
    }

    @Test fun acceptsLiveAndEmbedFormats() {
        assertEquals(TubeLink.Video(video), parseTubeLink("https://www.youtube.com/live/$video"))
        assertEquals(TubeLink.Video(video, 12_000), parseTubeLink("https://youtube.com/embed/$video?start=12"))
    }

    @Test fun findsAnAllowedUrlInSharedTextAndIgnoresSurroundingText() {
        assertEquals(
            TubeLink.Video(video, 5_000),
            sharedTubeLink("Mirá este video: (https://example.org/ignored). https://youtu.be/$video?t=5.\nGracias")
        )
        assertNull(sharedTubeLink("https://youtu.be.ejemplo.com/$video"))
    }

    @Test fun readsUriListsWithoutOpeningCommentsOrUnrelatedUrls() {
        val input = "# https://youtu.be/$video\r\n" +
            "https://youtube.com.ejemplo.com/watch?v=$video\r\n" +
            "https://music.youtube.com/playlist?list=$playlist&index=2"
        assertEquals(TubeLink.Playlist(playlist, 2, music = true), sharedTubeLink(input, TUBE_SHARE_URI_LIST))
        assertNull(sharedTubeLink("# https://youtu.be/$video", TUBE_SHARE_URI_LIST))
        assertNull(sharedTubeLink("Texto alrededor https://youtu.be/$video", TUBE_SHARE_URI_LIST))
        assertNull(sharedTubeLink("<a href='https://youtu.be/$video'>Ver</a>", "text/html"))
    }

    @Test fun rejectsUnsafeAuthoritiesSchemesAndRedirectUrls() {
        for (url in listOf(
            "javascript:https://youtu.be/$video",
            "file://youtube.com/watch?v=$video",
            "https://youtube.com@ejemplo.com/watch?v=$video",
            "https://evil@youtube.com/watch?v=$video",
            "https://www.youtube.com.ejemplo.com/watch?v=$video",
            "https://youtube.com:444/watch?v=$video",
            "https://youtube.com./watch?v=$video",
            "https://youtube.com/redirect?q=https://youtu.be/$video",
            "https://youtu.be/$video/more"
        )) assertNull(url, parseTubeLink(url))
    }

    @Test fun rejectsConflictingMalformedOrOversizedParameters() {
        for (url in listOf(
            "https://youtube.com/watch?v=$video&%76=$video",
            "https://youtube.com/watch?v=%xx",
            "https://youtu.be/invalid",
            "https://youtu.be/$video?list=PL%2Fescape",
            "https://youtu.be/$video?t=-1",
            "https://youtu.be/$video?t=999999999h",
            "https://youtu.be/$video?index=0",
            "https://youtu.be/$video?si=" + "a".repeat(4100)
        )) assertNull(url, parseTubeLink(url))
    }

    @Test fun picksTheExactTracksThatPlaybackWillUse() {
        val sources = VideoPlaybackSources("av", "video", 720, "audio")
        assertEquals(TubeStreamChoice("video", "audio"), chooseTubeStreams(sources, false, 720, false))
        assertEquals(TubeStreamChoice("av", progressive = true), chooseTubeStreams(sources, false, 360, false))
        assertEquals(TubeStreamChoice("av", progressive = true), chooseTubeStreams(sources, false, 720, true))
        assertEquals(TubeStreamChoice("audio"), chooseTubeStreams(sources, true, 720, false))
        assertNull(chooseTubeStreams(sources.copy(audioUrl = null), true, 720, false))
    }
}
