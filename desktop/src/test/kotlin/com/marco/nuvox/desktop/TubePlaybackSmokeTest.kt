package com.marco.nuvox.desktop

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import com.marco.nuvoxtube.TubeVideo
import kotlinx.coroutines.delay
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

class TubePlaybackSmokeTest {
    /** Integración opcional con libmpv y un clip indicado por -Dnuvox.test.clip. */
    @Test fun opensAndPlaysLocalVideo() {
        val path = System.getProperty("nuvox.test.clip").orEmpty()
        assumeTrue(path.isNotBlank() && File(path).isFile)
        var played = false
        application(exitProcessOnExit = false) {
            Window(onCloseRequest = ::exitApplication) {
                val playback = remember { TubePlayback() }
                TubePlaybackView(
                    video = TubeVideo("local:test", "Prueba multimedia", "", "", localPath = path),
                    playback = playback,
                    previous = null,
                    next = null,
                    autoNext = false,
                    onStarted = {
                        played = true
                        exitApplication()
                    },
                    owner = window,
                    modifier = Modifier.fillMaxSize()
                )
                LaunchedEffect(Unit) { delay(15_000); exitApplication() }
            }
        }
        assertTrue("libmpv debe iniciar el video desde la ventana de Nuvox Tube", played)
    }

    @Test fun resumesLocalVideoInsideMainWindow() {
        val path = System.getProperty("nuvox.test.clip").orEmpty()
        assumeTrue(path.isNotBlank() && File(path).isFile)
        var played = false
        application(exitProcessOnExit = false) {
            Window(onCloseRequest = ::exitApplication) {
                val playback = remember { TubePlayback().apply { position = 500L } }
                TubePlaybackView(
                    video = TubeVideo("local:embedded-test", "Video integrado", "", "", localPath = path),
                    playback = playback,
                    previous = null,
                    next = null,
                    autoNext = false,
                    onStarted = {
                        played = playback.position >= 500L && playback.appliedHeight > 0
                        exitApplication()
                    },
                    owner = window,
                    modifier = Modifier.fillMaxSize()
                )
                LaunchedEffect(Unit) { delay(15_000); exitApplication() }
            }
        }
        assertTrue("libmpv debe reanudar en la posición pedida y detectar la resolución", played)
    }
}
