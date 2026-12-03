package com.marco.nuvox.ui

import com.marco.nuvox.data.SponsorSegment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SponsorBlockTest {
    @Test fun segmentOnlySkipsWithPreferenceOnAndPlaybackRunning() {
        val segment = SponsorSegment(1_000, 4_000, "sponsor")
        assertEquals(4_000L, segment.skipTarget(1_500, enabled = true, playing = true))
        assertNull(segment.skipTarget(1_500, enabled = false, playing = true))
        assertNull(segment.skipTarget(1_500, enabled = true, playing = false))
        assertNull(segment.skipTarget(3_800, enabled = true, playing = true))
    }
}
