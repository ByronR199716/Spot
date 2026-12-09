package com.marco.nuvox.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.use
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.WindowPlacement
import com.marco.nuvoxtube.TubeVideo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import javax.swing.JPanel

class DesktopPolishTest {
    @Test
    fun tubeMiniPlayerShowsSpinnerOnlyDuringLoadAndInitialBuffering() {
        val playback = TubePlayback()
        assertTrue(playback.loading)
        assertFalse(playback.playing)

        playback.phase = TubeLoadPhase.READY
        playback.buffering = true
        assertTrue(playback.loading)
        assertFalse(playback.playing)

        playback.paused = true
        assertFalse(playback.loading)
        assertFalse(playback.playing)

        playback.paused = false
        playback.buffering = false
        playback.hasStarted = true
        assertFalse(playback.loading)
        assertTrue(playback.playing)

        playback.buffering = true
        assertFalse(playback.loading)
        assertTrue(playback.playing)

        playback.paused = true
        assertFalse(playback.loading)
        assertFalse(playback.playing)

        playback.phase = TubeLoadPhase.ENDED
        assertFalse(playback.loading)
        assertFalse(playback.playing)
    }

    @Test
    fun sliderKeepsFixedHeightInBoundedWindow() {
        var size = IntSize.Zero
        ImageComposeScene(width = 1280, height = 720, density = Density(1f)) {
            Column(Modifier.fillMaxSize()) {
                SlimSlider(0.5f, {}, Modifier.fillMaxWidth().onSizeChanged { size = it })
            }
        }.use { it.render(0L) }
        assertEquals(1280, size.width)
        assertTrue("Slider height was ${size.height}", size.height in 22..24)
    }

    @Test
    fun fullscreenAndPopupKeepVideoAndBottomControlsVisible() {
        for ((size, fullScreen) in listOf(IntSize(1280, 720) to true, IntSize(860, 640) to false)) {
            var video = IntSize.Zero
            var controlsTop = 0f
            var controlsHeight = 0
            ImageComposeScene(width = size.width, height = size.height, density = Density(1f)) {
                val inset = if (fullScreen) 0.dp else 12.dp
                TubeVideoLayout(
                    Modifier.fillMaxSize().padding(inset),
                    fullScreen,
                    stage = { Box(it.onSizeChanged { video = it }) }
                ) {
                    Column(Modifier.fillMaxWidth().onGloballyPositioned {
                        controlsTop = it.positionInRoot().y
                        controlsHeight = it.size.height
                    }) {
                        SlimSlider(0.5f, {}, Modifier.fillMaxWidth())
                        Row(Modifier.fillMaxWidth().height(48.dp)) {
                            SlimSlider(0.5f, {}, Modifier.width(100.dp))
                        }
                    }
                }
            }.use { it.render(0L) }
            assertTrue(video.width > 0 && video.height > 0)
            assertTrue(controlsTop > video.height)
            assertTrue(controlsHeight >= 70)
            assertEquals(size.height - if (fullScreen) 4f else 12f, controlsTop + controlsHeight, 0.5f)
        }
    }

    @Test
    fun minimizingShowsMiniPlayerForMusicOrTube() {
        for ((music, tube) in listOf(true to false, false to true, true to true)) {
            assertTrue(shouldShowDesktopMiniPlayer(false, true, true, false, music, tube))
            assertFalse(shouldShowDesktopMiniPlayer(false, false, true, false, music, tube))
            assertFalse(shouldShowDesktopMiniPlayer(false, true, false, false, music, tube))
            assertFalse(shouldShowDesktopMiniPlayer(false, true, true, true, music, tube))
        }
        assertFalse(shouldShowDesktopMiniPlayer(false, true, true, false, false, false))
        assertTrue(shouldShowDesktopMiniPlayer(true, false, false, false, false, false))
    }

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

    @Test
    fun slimSliderSupportsMouseWheelScrollAndIgnoresInputWhenDisabled() {
        var volume = 50f
        var enabledValue = 10f
        ImageComposeScene(width = 220, height = 100, density = Density(1f)) {
            var vol by remember { mutableFloatStateOf(50f) }
            Column(Modifier.fillMaxSize()) {
                SlimSlider(
                    value = vol,
                    onValueChange = { vol = it; volume = it },
                    valueRange = 0f..100f,
                    scrollStep = 5f,
                    modifier = Modifier.width(160.dp)
                )
                SlimSlider(
                    value = 10f,
                    onValueChange = { enabledValue = it },
                    enabled = false,
                    valueRange = 0f..100f,
                    scrollStep = 5f,
                    modifier = Modifier.width(160.dp)
                )
            }
        }.use { scene ->
            scene.render(0L)
            scene.sendPointerEvent(
                PointerEventType.Scroll,
                Offset(80f, 10f),
                scrollDelta = Offset(0f, -2f)
            )
            scene.render(16_000_000L)
            assertEquals(60f, volume, 0.01f)

            scene.sendPointerEvent(
                PointerEventType.Press,
                Offset(80f, 34f),
                buttons = PointerButtons(isPrimaryPressed = true),
                button = PointerButton.Primary
            )
            scene.sendPointerEvent(
                PointerEventType.Release,
                Offset(80f, 34f),
                buttons = PointerButtons(),
                button = PointerButton.Primary
            )
            scene.sendPointerEvent(
                PointerEventType.Scroll,
                Offset(80f, 34f),
                scrollDelta = Offset(0f, -2f)
            )
            scene.render(32_000_000L)
            assertEquals(10f, enabledValue, 0.01f)
        }
    }

    @Test
    fun filterRelatedVideosFiltersByChannelOrReturnsAll() {
        val currentUrl = "https://www.youtube.com/@CanalNuvox/"
        val v1 = TubeVideo("1", "Uno", "Canal Nuvox", "", channelUrl = "https://www.youtube.com/@CanalNuvox")
        val v2 = TubeVideo("2", "Dos", "Otro Canal", "", channelUrl = "https://www.youtube.com/@Otro")
        val v3 = TubeVideo("3", "Tres", "canal nuvox", "", channelUrl = "")
        val v4 = TubeVideo("4", "Cuatro", "Canal Nuvox", "", channelUrl = "https://www.youtube.com/@OtroHomónimo")
        val related = listOf(v1, v2, v3, v4)

        assertEquals(related, filterRelatedVideos(related, TubeSideTab.ALL, "Canal Nuvox", currentUrl))
        assertEquals(related, filterRelatedVideos(related, TubeSideTab.RELATED, "Canal Nuvox", currentUrl))
        assertEquals(listOf(v1, v3), filterRelatedVideos(related, TubeSideTab.CHANNEL, "Canal Nuvox", currentUrl))
        assertEquals(listOf(v1, v3, v4), filterRelatedVideos(related, TubeSideTab.CHANNEL, "Canal Nuvox", ""))
        assertTrue(filterRelatedVideos(related, TubeSideTab.COMMENTS, "Canal Nuvox", currentUrl).isEmpty())
    }

    @Test
    fun theaterModeTogglesOnlyForRegularNonFullscreenVideos() {
        assertTrue(nextTheaterMode(current = false, isShort = false, isFullScreen = false))
        assertFalse(nextTheaterMode(current = true, isShort = false, isFullScreen = false))
        assertFalse(nextTheaterMode(current = false, isShort = true, isFullScreen = false))
        assertFalse(nextTheaterMode(current = true, isShort = false, isFullScreen = true))
    }

    @Test
    fun descriptionCollapseReflectsLineCountAndLength() {
        assertFalse(shouldCollapseDescription(""))
        assertFalse(shouldCollapseDescription("Descripción corta en una línea."))
        assertTrue(shouldCollapseDescription("Línea 1\nLínea 2\nLínea 3\nLínea 4"))
        assertTrue(shouldCollapseDescription("a".repeat(181)))
    }

    @Test
    fun tubeWatchLayoutPreservesPlayerAcrossTheaterAndFullscreen() {
        var theaterMode by mutableStateOf(false)
        var fullScreen by mutableStateOf(false)
        var initCount = 0
        var disposeCount = 0
        var attachCount = 0
        var detachCount = 0
        var topBarVisible = false
        var watchInfoVisible = false
        var commentsVisible = false
        var sidePanelVisible = false
        var playerSize = IntSize.Zero

        val attachTracker = object : ModifierNodeElement<AttachTrackNode>() {
            override fun create(): AttachTrackNode = AttachTrackNode(
                onAttach = { attachCount++ },
                onDetach = { detachCount++ }
            )

            override fun update(node: AttachTrackNode) {}
            override fun InspectorInfo.inspectableProperties() { name = "attachTracker" }
            override fun equals(other: Any?): Boolean = other === this
            override fun hashCode(): Int = System.identityHashCode(this)
        }

        ImageComposeScene(width = 1200, height = 800, density = Density(1f)) {
            TubeWatchLayout(
                fullScreen = fullScreen,
                theaterMode = theaterMode,
                isShort = false,
                topBar = {
                    DisposableEffect(Unit) {
                        topBarVisible = true
                        onDispose { topBarVisible = false }
                    }
                    Box(Modifier.fillMaxWidth().height(40.dp))
                },
                player = { playerModifier, stageHeight ->
                    remember { initCount++ }
                    DisposableEffect(Unit) {
                        onDispose { disposeCount++ }
                    }
                    val stageModifier = if (stageHeight != null) playerModifier.height(stageHeight) else playerModifier
                    Box(
                        stageModifier
                            .then(attachTracker)
                            .onSizeChanged { playerSize = it }
                    )
                },
                watchInfo = {
                    DisposableEffect(Unit) {
                        watchInfoVisible = true
                        onDispose { watchInfoVisible = false }
                    }
                    Box(Modifier.fillMaxWidth().height(120.dp))
                },
                comments = {
                    DisposableEffect(Unit) {
                        commentsVisible = true
                        onDispose { commentsVisible = false }
                    }
                    Box(Modifier.fillMaxWidth().height(120.dp))
                },
                sidePanel = { _, panelModifier ->
                    DisposableEffect(Unit) {
                        sidePanelVisible = true
                        onDispose { sidePanelVisible = false }
                    }
                    Box(panelModifier.height(200.dp))
                }
            )
        }.use { scene ->
            fun step(nextTheater: Boolean, nextFull: Boolean, timestampNs: Long) {
                theaterMode = nextTheater
                fullScreen = nextFull
                Snapshot.sendApplyNotifications()
                scene.render(timestampNs)
                assertEquals(1, initCount)
                assertEquals(0, disposeCount)
                assertEquals(1, attachCount)
                assertEquals(0, detachCount)
            }

            // Normal
            scene.render(0L)
            assertEquals(1, initCount)
            assertEquals(0, disposeCount)
            assertEquals(1, attachCount)
            assertEquals(0, detachCount)
            assertTrue(topBarVisible && watchInfoVisible && commentsVisible && sidePanelVisible)
            assertTrue(playerSize.width in 700 until 1000)

            // Normal -> Teatro
            step(nextTheater = true, nextFull = false, timestampNs = 16_000_000L)
            assertTrue(topBarVisible && watchInfoVisible && commentsVisible && sidePanelVisible)
            assertEquals(1200, playerSize.width)

            // Teatro -> Fullscreen
            step(nextTheater = true, nextFull = true, timestampNs = 32_000_000L)
            assertFalse(topBarVisible)
            assertFalse(watchInfoVisible)
            assertFalse(commentsVisible)
            assertFalse(sidePanelVisible)
            assertEquals(IntSize(1200, 800), playerSize)

            // Fullscreen -> Teatro
            step(nextTheater = true, nextFull = false, timestampNs = 48_000_000L)
            assertTrue(topBarVisible && watchInfoVisible && commentsVisible && sidePanelVisible)
            assertEquals(1200, playerSize.width)

            // Teatro -> Normal
            step(nextTheater = false, nextFull = false, timestampNs = 64_000_000L)
            assertTrue(topBarVisible && watchInfoVisible && commentsVisible && sidePanelVisible)
            assertTrue(playerSize.width in 700 until 1000)

            // Normal -> Fullscreen -> Normal
            step(nextTheater = false, nextFull = true, timestampNs = 80_000_000L)
            assertFalse(topBarVisible)
            assertEquals(IntSize(1200, 800), playerSize)

            step(nextTheater = false, nextFull = false, timestampNs = 96_000_000L)
            assertTrue(topBarVisible && watchInfoVisible && commentsVisible && sidePanelVisible)
            assertTrue(playerSize.width in 700 until 1000)
        }
        assertEquals(1, disposeCount)
        assertEquals(1, detachCount)
    }

    @Test
    fun tubeFullscreenControlsDesktopWindowPlacement() {
        assertEquals(
            WindowPlacement.Fullscreen,
            resolveDesktopWindowPlacement(WindowPlacement.Floating, partyMode = false, tubeFullscreen = true)
        )
        assertEquals(
            WindowPlacement.Fullscreen,
            resolveDesktopWindowPlacement(WindowPlacement.Maximized, partyMode = false, tubeFullscreen = true)
        )
        assertEquals(
            WindowPlacement.Floating,
            resolveDesktopWindowPlacement(WindowPlacement.Fullscreen, partyMode = false, tubeFullscreen = false)
        )
        assertEquals(
            WindowPlacement.Fullscreen,
            resolveDesktopWindowPlacement(WindowPlacement.Fullscreen, partyMode = true, tubeFullscreen = false)
        )
        assertEquals(
            WindowPlacement.Maximized,
            resolveDesktopWindowPlacement(WindowPlacement.Maximized, partyMode = false, tubeFullscreen = false)
        )
    }

    @Test
    fun tubeVideoSwingHostUsesOpaqueBlackBackground() {
        val canvas = createTubeVideoCanvas()
        assertEquals(java.awt.Color.BLACK, canvas.background)
        assertTrue(canvas.isOpaque)

        val panel = createTubeVideoHostPanel(canvas)
        assertEquals(java.awt.Color.BLACK, panel.background)
        assertTrue(panel.isOpaque)

        val interopParent = JPanel().apply {
            background = java.awt.Color.WHITE
            isOpaque = false
            add(panel)
        }
        applyDarkSwingHost(panel)
        assertEquals(java.awt.Color.BLACK, interopParent.background)
        assertTrue(interopParent.isOpaque)
    }

    @Test
    fun liveStreamsDisableSeekingAndHideFakeEndProgress() {
        val markedLive = TubeVideo("live1", "Stream 24/7", "Canal", "", isLive = true)
        val badgeLive = TubeVideo("live2", "Noticias", "Canal", "", durationText = "EN VIVO")
        val vod = TubeVideo("vod1", "Episodio", "Canal", "", durationSeconds = 600, durationText = "10:00")

        assertTrue(markedLive.isLiveStream)
        assertTrue(badgeLive.isLiveStream)
        assertFalse(vod.isLiveStream)

        assertTrue(com.marco.nuvox.data.YTMusicApi.isLiveStreamUrl("https://manifest.googlevideo.com/api/manifest/hls_variant/id/index.m3u8"))
        assertTrue(com.marco.nuvox.data.YTMusicApi.isLiveStreamUrl("https://manifest.googlevideo.com/api/manifest/dash/id/file.mpd"))
        assertFalse(com.marco.nuvox.data.YTMusicApi.isLiveStreamUrl("https://rr1---sn.googlevideo.com/videoplayback?itag=18"))

        assertTrue(isTubeLivePlayback(markedLive))
        assertTrue(isTubeLivePlayback(vod, streamLive = true))
        assertFalse(isTubeLivePlayback(vod))

        assertFalse(shouldSeekTubePlayback(ready = true, isLive = true, durationMs = 25_000L))
        assertEquals(0f, tubeDisplayedProgress(canSeek = false, scrubbing = null, positionMs = 24_900L, durationMs = 25_000L), 0.0001f)

        assertTrue(shouldSeekTubePlayback(ready = true, isLive = false, durationMs = 60_000L))
        assertEquals(0.5f, tubeDisplayedProgress(canSeek = true, scrubbing = null, positionMs = 30_000L, durationMs = 60_000L), 0.001f)

        var badgeWidth = 0
        ImageComposeScene(width = 320, height = 80, density = Density(1f)) {
            TubeLiveBadge(active = true, modifier = Modifier.onSizeChanged { badgeWidth = it.width })
        }.use { it.render(0L) }
        assertTrue(badgeWidth > 40)
    }

    @Test
    fun mpvPlayerInitializesWithLiveFriendlyOptionsWhenDllPresent() {
        val dll = java.io.File("native/win-x64/libmpv-2.dll").takeIf { it.isFile }
            ?: java.io.File("desktop/native/win-x64/libmpv-2.dll").takeIf { it.isFile }
        org.junit.Assume.assumeTrue(dll != null)
        MpvPlayer(windowId = null).use { mpv ->
            assertFalse(mpv.isPaused())
        }
    }
}

private class AttachTrackNode(
    private val onAttach: () -> Unit,
    private val onDetach: () -> Unit
) : Modifier.Node() {
    override fun onAttach() {
        onAttach.invoke()
    }

    override fun onDetach() {
        onDetach.invoke()
    }
}
