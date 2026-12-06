package com.marco.nuvox

import android.content.Intent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class IncomingShareTest {
    private val spotifyPlaylist = "https://open.spotify.com/playlist/37i9dQZF1DXcBWIGoYBM5M"
    private val spotifyTrack = "https://open.spotify.com/track/4uLU6hMCjMI75M1A2tKUQC"
    private val youtubePlaylists = listOf(
        "https://www.youtube.com/playlist?list=PLabc_12",
        "https://music.youtube.com/playlist?list=VLPLabc_12",
        "https://www.youtube.com/watch?v=abcdefghijk&list=PLabc_12",
        "https://youtu.be/abcdefghijk?list=PLabc_12"
    )

    @Test
    fun routesPlaylistLinksInSendTextAndViewUrisToTheImporter() {
        for (url in youtubePlaylists + spotifyPlaylist) {
            val shared = "Escuchá esta playlist\n$url"
            assertEquals(IncomingShare.Playlist(shared), classifyIncomingShare(Intent.ACTION_SEND, shared))
            assertEquals(IncomingShare.Playlist(url), classifyIncomingShare(Intent.ACTION_VIEW, url))
        }
    }

    @Test
    fun prioritizesAPlaylistInClipDataOverTheOtherSharedText() {
        val playlist = youtubePlaylists.last()
        assertEquals(
            IncomingShare.Playlist(playlist),
            classifyIncomingShare(Intent.ACTION_SEND, spotifyTrack, "Nombre", playlist)
        )
    }

    @Test
    fun preservesSongSearchForSingleYouTubeVideosAndPlainText() {
        for (text in listOf(
            "Una canción",
            "https://www.youtube.com/watch?v=abcdefghijk",
            "https://youtu.be/abcdefghijk",
            "https://music.youtube.com/playlist?list="
        )) {
            assertEquals(IncomingShare.Song(text), classifyIncomingShare(Intent.ACTION_SEND, text))
        }
        assertNull(classifyIncomingShare(Intent.ACTION_VIEW, "https://youtu.be/abcdefghijk"))
    }

    @Test
    fun preservesSpotifyTrackAndShortLinkRouting() {
        for (link in listOf(spotifyTrack, "https://spoti.fi/example")) {
            assertEquals(IncomingShare.SpotifyLink(link), classifyIncomingShare(Intent.ACTION_SEND, link))
            assertEquals(IncomingShare.SpotifyLink(link), classifyIncomingShare(Intent.ACTION_VIEW, link))
        }
    }
}
