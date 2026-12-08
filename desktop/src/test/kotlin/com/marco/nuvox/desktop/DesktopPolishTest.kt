package com.marco.nuvox.desktop

import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.WindowPlacement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DesktopPolishTest {
    @Test
    fun shortsGridAdaptsBetweenFiveAndSixColumns() {
        assertEquals(5, shortsGridColumns(680.dp))
        assertEquals(5, shortsGridColumns(1000.dp))
        assertEquals(6, shortsGridColumns(1128.dp))
        assertEquals(6, shortsGridColumns(1600.dp))
    }

    @Test
    fun shortStagePreservesVerticalNineSixteenAspectRatio() {
        val wideBounds = calculateShortStageBounds(maxWidth = 900.dp, maxHeight = 640.dp, hasNavigation = true)
        assertTrue(wideBounds.showSideNav)
        assertEquals(640f, wideBounds.stageHeight.value, 0.5f)
        assertEquals(360f, wideBounds.stageWidth.value, 0.5f)

        val tallBounds = calculateShortStageBounds(maxWidth = 340.dp, maxHeight = 700.dp, hasNavigation = true)
        assertTrue(tallBounds.showSideNav)
        assertEquals(212f, tallBounds.stageWidth.value, 0.5f)
        assertEquals(212f * 16f / 9f, tallBounds.stageHeight.value, 0.5f)

        val narrowBounds = calculateShortStageBounds(maxWidth = 220.dp, maxHeight = 500.dp, hasNavigation = true)
        assertFalse(narrowBounds.showSideNav)
        assertEquals(220f, narrowBounds.stageWidth.value, 0.5f)
    }

    @Test
    fun partyFullscreenTogglesBetweenFullscreenAndFloating() {
        assertEquals(WindowPlacement.Fullscreen, togglePartyWindowPlacement(WindowPlacement.Floating))
        assertEquals(WindowPlacement.Fullscreen, togglePartyWindowPlacement(WindowPlacement.Maximized))
        assertEquals(WindowPlacement.Floating, togglePartyWindowPlacement(WindowPlacement.Fullscreen))
    }

    @Test
    fun slimSliderMathClampsAndMapsValuesAccurately() {
        assertEquals(0.5f, sliderFraction(50f, 0f..100f), 0.001f)
        assertEquals(0f, sliderFraction(-10f, 0f..100f), 0.001f)
        assertEquals(1f, sliderFraction(150f, 0f..100f), 0.001f)
        assertEquals(0f, sliderFraction(1f, 5f..5f), 0.001f)

        assertEquals(0f, sliderValueFromOffset(6f, 212f, 6f, 0f..100f), 0.01f)
        assertEquals(50f, sliderValueFromOffset(106f, 212f, 6f, 0f..100f), 0.01f)
        assertEquals(100f, sliderValueFromOffset(206f, 212f, 6f, 0f..100f), 0.01f)
        assertEquals(0.25f, sliderValueFromOffset(55f, 210f, 5f, 0f..1f), 0.001f)
    }
}
