package com.marco.nuvox

import android.content.ComponentName
import android.net.Uri
import android.os.Build
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.marco.nuvox.connect.*
import com.marco.nuvox.data.SearchResult
import com.marco.nuvox.player.PlaybackQueue
import com.marco.nuvox.player.PlaybackService
import java.io.File
import java.net.NetworkInterface
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NuvoxConnectInstrumentedTest {
    @Test fun approvedTlsSessionSendsCommandsOnAndroid(): Unit = runBlocking {
        var calls = 0
        val endpoint = object : ConnectPlayer {
            override fun snapshot() = ConnectPlayback(current = ConnectTrack("AAAAAAAAAAA", "Tema", "Artista"))
            override suspend fun control(command: ConnectCommand): ConnectResult {
                assertEquals(ConnectCommand.Next, command)
                calls++
                return ConnectResult.OK
            }
        }
        openTestHost(endpoint).use { host ->
            val ticket = requireNotNull(ConnectTicket.parse(host.ticket.encode()))
            ConnectClient(ticket, "Cliente", this, endpoint, Dispatchers.Default).use { client ->
                withTimeout(8_000) { host.session.state.first { it.status == ConnectStatus.PAIRING } }
                assertEquals(0, calls)
                assertNull(client.session.state.value.remote)
                host.answer(true)
                withTimeout(8_000) { client.session.state.first { it.remote?.current?.title == "Tema" } }
                assertEquals(ConnectResult.OK, withTimeout(8_000) { client.session.send(ConnectCommand.Next) })
                assertEquals(1, calls)
            }
        }
    }

    @Test fun comparesSixDigitsAndRequiresConfirmationOnBothAndroidTlsPeers(): Unit = runBlocking {
        val player = object : ConnectPlayer {
            override fun snapshot() = ConnectPlayback(current = ConnectTrack("AAAAAAAAAAA", "Tema", "Artista"))
            override suspend fun control(command: ConnectCommand) = ConnectResult.OK
        }
        openTestHost(player).use { host ->
            val endpoint = requireNotNull(ConnectEndpoint.fromLan(host.ticket.address, host.ticket.port))
            ConnectClient.discovered(endpoint, "Cliente", this, player, Dispatchers.Default).use { client ->
                val hostCode = withTimeout(8_000) { host.session.state.first { it.pairingCode != null } }.pairingCode
                val phoneCode = withTimeout(8_000) { client.session.state.first { it.pairingCode != null } }.pairingCode
                assertEquals(hostCode, phoneCode)
                client.answer(true)
                assertEquals(ConnectResult.DISCONNECTED, client.session.send(ConnectCommand.Next))
                assertNull(host.session.state.value.remote)
                host.answer(true)
                withTimeout(8_000) { client.session.state.first { it.remote?.current?.title == "Tema" } }
                assertEquals(ConnectResult.OK, withTimeout(8_000) { client.session.send(ConnectCommand.Next) })
            }
        }
    }

    private suspend fun CoroutineScope.openTestHost(player: ConnectPlayer): ConnectHost {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        if (Build.VERSION.SDK_INT >= 37) {
            instrumentation.uiAutomation.grantRuntimePermission(instrumentation.targetContext.packageName,
                "android.permission.ACCESS_LOCAL_NETWORK")
        }
        val address = NetworkInterface.getNetworkInterfaces().toList().flatMap { it.inetAddresses.toList() }
            .first { it.isConnectLanAddress() }
        return ConnectHost.open(address, "Anfitrión", this, player, Dispatchers.Default) {
            val cert = HeldCertificate.Builder().commonName("Connect Test").build()
            ConnectHostIdentity(HandshakeCertificates.Builder().heldCertificate(cert).build().sslContext(), cert.certificate)
        }
    }

    @Test fun transferredLocalTrackStaysPausedAndPreservesQueueInRealService(): Unit = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val temporary = File.createTempFile("connect-sample", ".wav", context.cacheDir)
        try {
            writeSilentWave(temporary)
            val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
            val pending = withContext(Dispatchers.Main) { MediaController.Builder(context, token).buildAsync() }
            val controller = withContext(Dispatchers.IO) { pending.get(8, TimeUnit.SECONDS) }
            withContext(Dispatchers.Main) {
                try {
                    PlaybackQueue.init(context)
                    val other = MediaItem.Builder().setMediaId("AAAAAAAAAAA").setUri(Uri.fromFile(temporary)).build()
                    val song = SearchResult("BBBBBBBBBBB", "Transferida", "Artista", 6, "", "", "", "")
                    controller.setMediaItem(other)
                    controller.prepare()
                    assertTrue(PlaybackQueue.openConnectTrack(song, Uri.fromFile(temporary), controller, 1_200, false))
                    withTimeout(8_000) {
                        while (controller.playbackState != Player.STATE_READY || controller.currentMediaItem?.mediaId != song.videoId) delay(30)
                    }
                    assertFalse(controller.isPlaying)
                    assertFalse(controller.playWhenReady)
                    assertEquals(2, controller.mediaItemCount)
                    assertEquals(other.mediaId, controller.getMediaItemAt(0).mediaId)
                    assertEquals(1_200, controller.currentPosition, 100)
                    controller.play()
                    withTimeout(6_000) { while (!controller.isPlaying || controller.currentPosition < 1_400) delay(30) }
                    controller.stop()
                    controller.clearMediaItems()
                    assertTrue(PlaybackQueue.openConnectTrack(song, Uri.fromFile(temporary), controller, 2_000, true))
                    withTimeout(8_000) { while (!controller.isPlaying || controller.currentPosition < 2_000) delay(30) }
                    assertEquals(1, controller.mediaItemCount)
                } finally {
                    controller.stop()
                    controller.clearMediaItems()
                    controller.release()
                }
            }
        } finally {
            temporary.delete()
        }
    }

    private fun assertEquals(expected: Long, actual: Long, tolerance: Long) {
        assertTrue("Expected $expected ± $tolerance, received $actual", kotlin.math.abs(expected - actual) <= tolerance)
    }

    private fun writeSilentWave(file: File) {
        val rate = 8_000
        val size = 6 * rate * 2
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        header.put("RIFF".toByteArray()).putInt(36 + size).put("WAVEfmt ".toByteArray())
        header.putInt(16).putShort(1).putShort(1).putInt(rate).putInt(rate * 2).putShort(2).putShort(16)
        header.put("data".toByteArray()).putInt(size)
        file.outputStream().use { it.write(header.array()); it.write(ByteArray(size)) }
    }
}
