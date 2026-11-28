package com.marco.nuvox.player

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LyricsRepositoryTest {
    @Test fun rejectsWrongArtistDurationAndEditionBeforeChoosingSyncedLyrics() {
        fun track(title: String, artist: String, duration: Int, lyrics: String) = JSONObject()
            .put("trackName", title).put("artistName", artist).put("duration", duration)
            .put("syncedLyrics", "[00:02.00]$lyrics")
        val candidates = JSONArray().put(track("Tema", "Otro", 200, "otro artista"))
            .put(track("Tema", "Artista", 225, "duración distinta"))
            .put(track("Tema (Remix)", "Artista", 200, "remix"))
            .put(track("Tema", "Artista", 200, "correcta"))
        assertEquals(LyricsResult.Synced(listOf(LyricLine(2_000, "correcta"))),
            LyricsRepository.chooseCandidate(candidates, "Tema [Official Video]", "Artista - Topic", duration = 200))
        assertEquals(LyricsResult.NotFound,
            LyricsRepository.chooseCandidate(candidates, "Tema (En vivo)", "Artista", duration = 200))
    }

    @Test fun appliesLrcOffsetMultipleTimestampsAndSeekBoundaries() {
        val lrc = "[offset:+250]\n[0:02.25][00:03.5]Coro\n[00:01]Verso [00:22] en el texto"
        val lines = LyricsRepository.parseLrc(lrc)
        assertEquals(listOf(750L, 2_000L, 3_250L), lines.map { it.timeMs })
        assertEquals("Verso [00:22] en el texto", lines.first().text)
        assertEquals(-1, LyricsRepository.currentLineIndex(lines, 749))
        assertEquals(1, LyricsRepository.currentLineIndex(lines, 2_000))
        assertEquals(2, LyricsRepository.currentLineIndex(lines, 3_250))
        assertEquals(0, LyricsRepository.currentLineIndex(lines, 800))
    }

    @Test fun cacheSeparatesEditionsAndExpiresNegativeResultsAndEvictsOldEntries() {
        var now = 0L
        val cache = LyricsCache(nowMs = { now }, maxEntries = 2)
        val studio = LyricsKey("tema", "artista", "álbum", 200)
        val live = studio.copy(title = "tema (en vivo)", duration = 250)
        val otherDuration = studio.copy(duration = 201)
        val lyrics = LyricsResult.PlainOnly("letra")
        cache.put(studio, lyrics)
        cache.put(live, LyricsResult.NotFound)
        assertEquals(lyrics, cache.get(studio))
        assertNull(cache.get(otherDuration))
        now += 10 * 60_000L
        assertNull(cache.get(live))
        cache.put(otherDuration, lyrics)
        cache.put(live, lyrics)
        assertNull(cache.get(studio))
        assertEquals(lyrics, cache.get(live))
    }
}
