package com.marco.nuvoxtube

import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.SystemClock
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.util.concurrent.ListenableFuture
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.TimeUnit
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

@RunWith(AndroidJUnit4::class)
class TubePlaybackServiceTest {
    @Test fun serviceDeclaresBackgroundMediaAndSharesThePlayerAcrossControllers() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val app = instrumentation.targetContext.applicationContext as TubeApp
        val component = ComponentName(app, TubePlaybackService::class.java)
        @Suppress("DEPRECATION")
        val info = app.packageManager.getServiceInfo(component, 0)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            assertEquals(ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK, info.foregroundServiceType)
        }
        @Suppress("DEPRECATION")
        val permissions = app.packageManager.getPackageInfo(app.packageName, PackageManager.GET_PERMISSIONS)
        assertTrue("android.permission.FOREGROUND_SERVICE_MEDIA_PLAYBACK" in permissions.requestedPermissions.orEmpty())

        fun connect(): ListenableFuture<MediaController> {
            lateinit var connection: ListenableFuture<MediaController>
            instrumentation.runOnMainSync {
                connection = MediaController.Builder(app, SessionToken(app, component)).buildAsync()
            }
            connection.get(10, TimeUnit.SECONDS)
            return connection
        }

        val first = connect()
        var firstReleased = false
        try {
            val initial = app.playback.value
            assertNotNull(initial)
            val second = connect()
            try {
                instrumentation.runOnMainSync { MediaController.releaseFuture(first) }
                firstReleased = true
                instrumentation.waitForIdleSync()
                assertSame(initial, app.playback.value)
                instrumentation.runOnMainSync { assertTrue(second.get().isConnected) }
            } finally {
                instrumentation.runOnMainSync { MediaController.releaseFuture(second) }
            }
        } finally {
            if (!firstReleased) instrumentation.runOnMainSync { MediaController.releaseFuture(first) }
        }
    }

    @androidx.annotation.OptIn(UnstableApi::class)
    @Test fun audioContinuesAfterTheActivityClosesAndReopens() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val app = instrumentation.targetContext.applicationContext as TubeApp
        val clip = File.createTempFile("tube-background-", ".wav", app.cacheDir)
        try {
            val sampleRate = 8_000
            val audioBytes = sampleRate * 2 * 30
            val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
                .put("RIFF".toByteArray()).putInt(audioBytes + 36).put("WAVEfmt ".toByteArray())
                .putInt(16).putShort(1).putShort(1).putInt(sampleRate).putInt(sampleRate * 2)
                .putShort(2).putShort(16).put("data".toByteArray()).putInt(audioBytes)
            clip.outputStream().use {
                it.write(header.array())
                it.write(ByteArray(audioBytes))
            }

            fun awaitPlayback(description: String, condition: () -> Boolean) {
                val deadline = SystemClock.elapsedRealtime() + 20_000
                var ready = false
                while (!ready && SystemClock.elapsedRealtime() < deadline) {
                    instrumentation.runOnMainSync { ready = condition() }
                    if (!ready) SystemClock.sleep(50)
                }
                assertTrue(description, ready)
            }

            lateinit var playback: TubePlayerController
            ActivityScenario.launch(MainActivity::class.java).use {
                awaitPlayback("El servicio de reproducción debe iniciarse") { app.playback.value != null }
                it.onActivity {
                    playback = requireNotNull(app.playback.value)
                    playback.play(TubeVideo("local:test", "Audio de prueba", "", "",
                        localPath = clip.path, downloadedAudioOnly = true))
                }
                awaitPlayback("El archivo local debe reproducirse y avanzar") {
                    playback.player.isPlaying && playback.player.currentPosition >= 500
                }
            }
            var closedAt = 0L
            instrumentation.runOnMainSync { closedAt = playback.player.currentPosition }
            awaitPlayback("El audio debe seguir avanzando después de cerrar la actividad") {
                app.playback.value === playback && playback.player.currentPosition >= closedAt + 500
            }
            ActivityScenario.launch(MainActivity::class.java).use {
                awaitPlayback("La actividad debe recuperar el mismo reproductor activo") {
                    app.playback.value === playback && playback.player.isPlaying
                }
                lateinit var reopened: MainActivity
                it.onActivity { activity -> reopened = activity }
                val original = reopened.intent
                val rejected = Uri.parse("https://youtu.be.ejemplo.com/dQw4w9WgXcQ")
                try {
                    app.startActivity(Intent(Intent.ACTION_VIEW, rejected, app, MainActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    awaitPlayback("El enlace inválido debe llegar sin detener el audio") {
                        reopened.intent.data == rejected &&
                            playback.state.value.video?.id == "local:test" && playback.player.isPlaying
                    }
                } finally {
                    // ActivityScenario matches lifecycle events against its launch intent.
                    instrumentation.runOnMainSync { reopened.intent = original }
                }
            }
        } finally {
            instrumentation.runOnMainSync { app.playback.value?.stop() }
            clip.delete()
        }
    }
}
