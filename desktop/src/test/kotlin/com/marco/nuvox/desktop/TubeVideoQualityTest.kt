package com.marco.nuvox.desktop

import com.marco.nuvox.data.VideoPlaybackCandidate
import org.junit.Assert.assertEquals
import org.junit.Test

class TubeVideoQualityTest {
    private val progressive = VideoPlaybackCandidate("progressive", 360)
    private val adaptive720 = VideoPlaybackCandidate("video-720", 720, "audio")
    private val adaptive1080 = VideoPlaybackCandidate("video-1080", 1080, "audio")

    @Test fun prioritizesHigherAdaptiveStreamsButKeepsFallbacks() {
        val streams = listOf(progressive, adaptive720, adaptive1080)
        assertEquals(listOf(adaptive1080, adaptive720, progressive), preferredVideoCandidates(streams, 1080))
        assertEquals(listOf(adaptive720, progressive), preferredVideoCandidates(streams, 720))
    }

    @Test fun missing1080FallsBackTo720() {
        val streams = listOf(progressive, adaptive720)
        assertEquals(listOf(adaptive720, progressive), preferredVideoCandidates(streams, 1080))
    }

    @Test fun matchesProgressiveResolutionBeforeAddingExternalAudio() {
        val muxed720 = VideoPlaybackCandidate("muxed-720", 720)
        assertEquals(listOf(muxed720, adaptive720), preferredVideoCandidates(listOf(adaptive720, muxed720), 720))
    }

    @Test fun prefersH264AndVp9ToAv1AtTheSameHeight() {
        val av1 = adaptive1080.copy(codec = "av01.0.08M.08")
        val vp9 = adaptive1080.copy(codec = "vp09.00.40.08")
        val h264 = adaptive1080.copy(codec = "avc1.640028")
        assertEquals(
            listOf(h264, vp9, av1, adaptive720, progressive),
            preferredVideoCandidates(listOf(av1, adaptive720, progressive, vp9, h264), 1080)
        )
    }
}
