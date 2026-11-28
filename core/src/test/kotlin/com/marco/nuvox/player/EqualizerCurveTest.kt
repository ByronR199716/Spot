package com.marco.nuvox.player

import org.junit.Assert.assertEquals
import org.junit.Test

class EqualizerCurveTest {
    @Test fun mapsSavedCurveBetweenDevicesOnLogFrequencyScale() {
        assertEquals(listOf(0, 300, 600, 600),
            mapEqualizerBands(listOf(600, 0), listOf(400, 100), listOf(50, 200, 400, 800)))
    }

    @Test fun keepsLegacyLevelsAndResamplesRatherThanResettingTheProfile() {
        assertEquals(listOf(400, -400), mapEqualizerBands(listOf(400, -400), emptyList(), listOf(100, 1_000)))
        assertEquals(listOf(400, 0, -400),
            mapEqualizerBands(listOf(400, -400), emptyList(), listOf(100, 300, 1_000)))
    }
}
