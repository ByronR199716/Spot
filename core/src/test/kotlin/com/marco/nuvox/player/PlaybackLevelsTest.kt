package com.marco.nuvox.player

import org.junit.Assert.assertEquals
import org.junit.Test

class PlaybackLevelsTest {
    @Test fun qualityPrefersHighestAtOrBelowTargetAndFallsBackToLowestOverIt() {
        val streams = listOf(0, 256, 160, 128, 70, 50)
        assertEquals(256, streams.maxBy(AudioQuality.HIGH::rank))
        assertEquals(128, streams.maxBy(AudioQuality.NORMAL::rank))
        assertEquals(50, streams.maxBy(AudioQuality.DATA_SAVER::rank))
        assertEquals(70, listOf(0, 256, 70).maxBy(AudioQuality.DATA_SAVER::rank))
    }

    @Test fun replayGainUsesDecibelsAndSkipsInvalidOrPositiveGain() {
        assertEquals(0.501f, replayGainVolume("-6.0 dB"), 0.001f)
        for (tag in listOf(null, "NaN", "+20 dB", "abc")) {
            assertEquals(1f, replayGainVolume(tag), 0f)
        }
    }

    @Test fun fadesAreLimitedToMusicTransitionsAndBounded() {
        assertEquals(1_000L, transitionHalfMillis(2, 180_000L, live = false, repeatsTrack = false))
        assertEquals(0L, transitionHalfMillis(4, 900_000L, live = false, repeatsTrack = false))
        assertEquals(0L, transitionHalfMillis(4, 180_000L, live = true, repeatsTrack = false))
        assertEquals(0L, transitionHalfMillis(4, 180_000L, live = false, repeatsTrack = true))
        assertEquals(0.05f, transitionVolume(-1.0), 0f)
        assertEquals(1f, transitionVolume(2.0), 0f)
    }
}
