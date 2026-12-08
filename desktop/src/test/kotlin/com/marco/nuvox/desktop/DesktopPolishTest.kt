package com.marco.nuvox.desktop

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.use
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.Density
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
        assertEquals(-10f, sliderValueFromOffset(-5f, 8f, 6f, -10f..10f), 0.01f)
        assertEquals(0f, sliderValueFromOffset(4f, 8f, 6f, -10f..10f), 0.01f)
        assertEquals(10f, sliderValueFromOffset(9f, 8f, 6f, -10f..10f), 0.01f)
        assertEquals(5f, sliderValueFromOffset(10f, 0f, 6f, 5f..10f), 0.01f)
    }

    @Test
    fun slimSliderHandlesClickAndDragInsideScrollableParent() {
        var value = 0f
        var finished = 0
        ImageComposeScene(width = 300, height = 100, density = Density(1f)) {
            var v by remember { mutableFloatStateOf(0f) }
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                Row(Modifier.fillMaxWidth()) {
                    SlimSlider(
                        value = v,
                        onValueChange = { v = it; value = it },
                        onValueChangeFinished = { finished++ },
                        valueRange = 0f..100f,
                        modifier = Modifier.width(200.dp).padding(horizontal = 8.dp)
                    )
                }
            }
        }.use { scene ->
            scene.render(0L)
            scene.sendPointerEvent(PointerEventType.Enter, Offset(100f, 10f))
            scene.render(16_000_000L)
            scene.sendPointerEvent(
                PointerEventType.Press,
                Offset(100f, 10f),
                buttons = PointerButtons(isPrimaryPressed = true),
                button = PointerButton.Primary
            )
            scene.render(32_000_000L)
            assertEquals(50f, value, 0.01f)
            assertEquals(0, finished)
            scene.sendPointerEvent(PointerEventType.Release, Offset(100f, 10f),
                buttons = PointerButtons(), button = PointerButton.Primary)
            assertEquals(1, finished)
            scene.sendPointerEvent(PointerEventType.Press, Offset(100f, 10f),
                buttons = PointerButtons(isPrimaryPressed = true), button = PointerButton.Primary)
            scene.sendPointerEvent(
                PointerEventType.Move,
                Offset(150f, 10f),
                buttons = PointerButtons(isPrimaryPressed = true)
            )
            scene.render(48_000_000L)
            assertTrue(value > 75f)
            assertEquals(1, finished)
            scene.sendPointerEvent(
                PointerEventType.Release,
                Offset(150f, 10f),
                buttons = PointerButtons(isPrimaryPressed = false),
                button = PointerButton.Primary
            )
            scene.render(64_000_000L)
        }
        assertTrue(value > 75f)
        assertEquals(2, finished)
    }
}
