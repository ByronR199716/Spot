package com.marco.nuvox.desktop

import androidx.compose.runtime.*
import androidx.compose.ui.window.application
import com.marco.nuvoxtube.TubeVideo
import kotlinx.coroutines.delay
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

class TubePlaybackSmokeTest {
    /** Integración opcional con VLC instalado y un clip indicado por -Dnuvox.test.clip. */
    @Test fun opensAndPlaysLocalVideo() {
        val path = System.getProperty("nuvox.test.clip").orEmpty()
        assumeTrue(path.isNotBlank() && File(path).isFile)
        var played = false
        application(exitProcessOnExit = false) {
            var open by remember { mutableStateOf(true) }
            if (open) {
                TubePlayerWindow(TubeVideo("local:test", "Prueba multimedia", "", "", localPath = path),
                    previous = null, next = null, autoNext = false,
                    onClose = { open = false }, onStarted = { played = true; open = false })
                LaunchedEffect(Unit) { delay(15_000); open = false }
            } else LaunchedEffect(Unit) { exitApplication() }
        }
        assertTrue("VLC debe iniciar el video desde la ventana de Nuvox Tube", played)
    }
}
