package com.marco.nuvox.connect

import java.net.InetAddress
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import com.marco.nuvox.data.FavoriteSong
import com.marco.nuvox.data.Playlist
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okio.ByteString.Companion.toByteString
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import org.junit.Assert.*
import org.junit.Test

class ConnectTransportTest {
    private class TestPlayer(private val events: MutableList<String> = CopyOnWriteArrayList()) : ConnectPlayer {
        val next = AtomicInteger()
        val pause = AtomicInteger()
        val track = ConnectTrack("AAAAAAAAAAA", "Canción", "Artista")
        @Volatile var current = ConnectPlayback(current = track, positionMs = 12345, queue = listOf(track), queueSize = 1)
        @Volatile var sourceAvailable = true
        @Volatile var afterNext: (() -> Unit)? = null
        @Volatile var afterOpen: (() -> Unit)? = null
        override fun snapshot() = current
        override suspend fun control(command: ConnectCommand): ConnectResult {
            if (command == ConnectCommand.Next) {
                next.incrementAndGet()
                afterNext?.also { afterNext = null }?.invoke()
            }
            if (command == ConnectCommand.Pause) pause.incrementAndGet()
            return ConnectResult.OK
        }

        override suspend fun prepareTransfer(track: ConnectTrack): ConnectPreparedPlayback? {
            events += "prepare"
            if (!sourceAvailable) return null
            return ConnectPreparedPlayback { position, playing ->
                events += "open"
                current = current.copy(current = track, positionMs = position, playing = playing)
                afterOpen?.also { afterOpen = null }?.invoke()
                true
            }
        }

        override suspend fun pauseForTransfer(expected: ConnectPlayback): Long? {
            if (!expected.sameTrackAs(current)) return null
            events += "pause"
            current = current.copy(playing = false)
            return current.positionMs
        }
    }

    @Test fun ticketValidatesVersionLengthAndEndpoint() {
        val key = ByteArray(32) { 3 }.toByteString()
        val code = ConnectTicket(InetAddress.getByName("192.168.0.12"), 48000, key, key).encode()
        assertEquals("192.168.0.12", ConnectTicket.parse(code)?.address?.hostAddress)
        assertEquals(48000, ConnectTicket.parse(" $code ")?.port)
        assertNull(ConnectTicket.parse(code + "A"))
        val public = ConnectTicket(InetAddress.getByName("8.8.8.8"), 48000, key, key)
        assertNull(ConnectTicket.parse(public.encode()))
    }

    @Test fun endpointOnlyAcceptsLocalIpv4AndAnUnprivilegedPort() {
        val endpoint = ConnectEndpoint.parse("192.168.0.12:49152")
        assertEquals("192.168.0.12", endpoint?.address?.hostAddress)
        assertEquals(49152, endpoint?.port)
        assertNull(ConnectEndpoint.parse("8.8.8.8:49152"))
        assertNull(ConnectEndpoint.parse("localhost:49152"))
        assertNull(ConnectEndpoint.parse("192.168.0.12:443"))
        assertNull(ConnectEndpoint.parse("192.168.0.256:49152"))
        assertNull(ConnectEndpoint.parse("192.168.0.12:65536"))
    }

    @Test fun comparisonWaitsForBothDevicesThenAllowsControlAndReconnect(): Unit = runBlocking {
        val desktop = TestPlayer()
        openHost(desktop).use { host ->
            val endpoint = ConnectEndpoint(host.ticket.address, host.ticket.port)
            ConnectClient.discovered(endpoint, "Android", this, TestPlayer(), Dispatchers.Default).use { client ->
                val desktopCode = withTimeout(7000) { host.session.state.first { it.pairingCode != null } }.pairingCode
                val phoneCode = withTimeout(7000) { client.session.state.first { it.pairingCode != null } }.pairingCode
                assertEquals(desktopCode, phoneCode)
                assertTrue(Regex("[0-9]{3} [0-9]{3}").matches(requireNotNull(desktopCode)))
                host.answer(true)
                assertEquals(ConnectResult.DISCONNECTED, client.session.send(ConnectCommand.Next))
                assertNull(client.session.state.value.remote)
                client.answer(true)
                waitFor(client.session, ConnectStatus.CONNECTED)
                assertEquals(ConnectResult.OK, withTimeout(5000) { client.session.send(ConnectCommand.Next) })
                assertEquals(1, desktop.next.get())
                host.interruptTransport()
                waitFor(host.session, ConnectStatus.RECONNECTING)
                waitFor(host.session, ConnectStatus.CONNECTED)
                waitFor(client.session, ConnectStatus.CONNECTED)
                assertNull(client.session.state.value.pairingCode)
                assertEquals(ConnectResult.OK, withTimeout(5000) { client.session.send(ConnectCommand.Next) })
                assertEquals(2, desktop.next.get())
            }
        }
    }

    @Test fun decliningOnThePhoneCancelsPairingEvenAfterDesktopApproves(): Unit = runBlocking {
        openHost(TestPlayer()).use { host ->
            val endpoint = ConnectEndpoint(host.ticket.address, host.ticket.port)
            ConnectClient.discovered(endpoint, "Android", this, TestPlayer(), Dispatchers.Default).use { client ->
                withTimeout(7000) { host.session.state.first { it.pairingCode != null } }
                withTimeout(7000) { client.session.state.first { it.pairingCode != null } }
                host.answer(true)
                client.answer(false)
                waitFor(host.session, ConnectStatus.REJECTED)
                waitFor(client.session, ConnectStatus.REJECTED)
                assertNull(host.session.state.value.remote)
                assertNull(client.session.state.value.remote)
            }
        }
    }

    @Test fun failingPlaybackSnapshotDoesNotPublishFalseConnections(): Unit = runBlocking {
        val desktop = TestPlayer()
        val attempts = AtomicInteger()
        val startup = object : ConnectPlayer by desktop {
            override fun snapshot(): ConnectPlayback {
                check(attempts.incrementAndGet() >= 4) { "Player is still starting" }
                return desktop.snapshot()
            }
        }
        openHost(startup).use { host ->
            val endpoint = ConnectEndpoint(host.ticket.address, host.ticket.port)
            ConnectClient.discovered(endpoint, "Android", this, TestPlayer(), Dispatchers.Default).use { client ->
                val desktopStatuses = CopyOnWriteArrayList<ConnectStatus>()
                val phoneStatuses = CopyOnWriteArrayList<ConnectStatus>()
                val desktopObserver = launch(start = CoroutineStart.UNDISPATCHED) {
                    host.session.state.map { it.status }.distinctUntilChanged().collect { desktopStatuses += it }
                }
                val phoneObserver = launch(start = CoroutineStart.UNDISPATCHED) {
                    client.session.state.map { it.status }.distinctUntilChanged().collect { phoneStatuses += it }
                }
                try {
                    withTimeout(7000) { host.session.state.first { it.pairingCode != null } }
                    withTimeout(7000) { client.session.state.first { it.pairingCode != null } }
                    client.answer(true)
                    host.answer(true)
                    withTimeout(9000) {
                        host.session.state.first { it.status == ConnectStatus.CONNECTED && it.remote != null }
                        client.session.state.first { it.status == ConnectStatus.CONNECTED && it.remote != null }
                    }
                    assertEquals(ConnectResult.OK, withTimeout(5000) { client.session.send(ConnectCommand.Next) })
                    assertEquals(1, desktop.next.get())
                    for (statuses in listOf(desktopStatuses, phoneStatuses)) {
                        assertTrue(statuses.toString(), ConnectStatus.RECONNECTING in statuses)
                        assertEquals(statuses.toString(), 1, statuses.count { it == ConnectStatus.CONNECTED })
                        assertEquals(statuses.toString(), ConnectStatus.CONNECTED, statuses.last())
                    }
                } finally {
                    desktopObserver.cancel()
                    phoneObserver.cancel()
                }
            }
        }
    }

    @Test fun comparisonCommitmentCannotBeReusedWithAnotherCertificateOrNonce() {
        val pin = ByteArray(32) { 12 }.toByteString()
        val phoneNonce = ByteArray(32) { 3 }.toByteString()
        val other = ByteArray(32) { 4 }.toByteString()
        val commitment = connectPairingCommitment(pin, phoneNonce)
        assertTrue(commitment.matchesPairingCommitment(pin, phoneNonce))
        assertFalse(commitment.matchesPairingCommitment(other, phoneNonce))
        assertFalse(commitment.matchesPairingCommitment(pin, other))
    }

    @Test fun approvalGatesPlaybackAndControlWorksInBothDirections() = runBlocking {
        val desktop = TestPlayer()
        val android = TestPlayer()
        openHost(desktop).use { host ->
            ConnectClient(host.ticket, "Android", this, android, Dispatchers.Default).use { client ->
                waitFor(host.session, ConnectStatus.PAIRING)
                assertNull(host.session.state.value.remote)
                assertNull(client.session.state.value.remote)
                assertEquals(ConnectResult.DISCONNECTED, client.session.send(ConnectCommand.Next))
                host.answer(true)
                waitFor(host.session, ConnectStatus.CONNECTED)
                waitFor(client.session, ConnectStatus.CONNECTED)
                assertEquals(ConnectResult.OK, withTimeout(5000) { client.session.send(ConnectCommand.Next) })
                assertEquals(ConnectResult.OK, withTimeout(5000) { host.session.send(ConnectCommand.Pause) })
                assertEquals(1, desktop.next.get())
                assertEquals(1, android.pause.get())
                assertEquals("Canción", client.session.state.value.remote?.current?.title)
                assertEquals(ConnectResult.STALE, withTimeout(5000) {
                    client.session.send(ConnectCommand.QueueRemove(0, "BBBBBBBBBBB"))
                })
                host.close()
                waitFor(host.session, ConnectStatus.OFF)
                assertEquals(ConnectResult.DISCONNECTED, host.session.send(ConnectCommand.Next))
            }
        }
    }

    @Test fun rejectsWrongCertificateAndKeyAndRequiresNewCodeAfterRejection() = runBlocking {
        openHost(TestPlayer()).use { host ->
            val bad = ByteArray(32).toByteString()
            val wrongPin = ConnectTicket(host.ticket.address, host.ticket.port, bad, host.ticket.key)
            ConnectClient(wrongPin, "Android", this, TestPlayer(), Dispatchers.Default).use { client ->
                waitFor(client.session, ConnectStatus.FAILED)
            }
            val wrongKey = ConnectTicket(host.ticket.address, host.ticket.port, host.ticket.pin, bad)
            ConnectClient(wrongKey, "Android", this, TestPlayer(), Dispatchers.Default).use { client ->
                waitFor(client.session, ConnectStatus.REJECTED)
                assertNull(host.session.state.value.requestName)
            }
            ConnectClient(host.ticket, "Android", this, TestPlayer(), Dispatchers.Default).use { client ->
                waitFor(host.session, ConnectStatus.PAIRING)
                host.answer(false)
                waitFor(client.session, ConnectStatus.REJECTED)
                waitFor(host.session, ConnectStatus.REJECTED)
                assertNull(client.session.state.value.remote)
            }
        }
    }

    @Test fun reconnectReusesConsentAndDoesNotRepeatAnAppliedCommand() = runBlocking {
        val desktop = TestPlayer()
        openHost(desktop).use { host ->
            ConnectClient(host.ticket, "Android", this, TestPlayer(), Dispatchers.Default).use { client ->
                waitFor(host.session, ConnectStatus.PAIRING)
                host.answer(true)
                waitFor(client.session, ConnectStatus.CONNECTED)
                desktop.afterNext = host::interruptTransport
                val result = async { client.session.send(ConnectCommand.Next) }
                assertEquals(ConnectResult.OK, withTimeout(7000) { result.await() })
                assertEquals(1, desktop.next.get())
                assertEquals(ConnectStatus.CONNECTED, host.session.state.value.status)
            }
        }
    }

    @Test fun repeatedCallReturnsTheSameAckWithoutApplyingTwice() = runBlocking {
        val player = TestPlayer()
        val session = ConnectSession(player, Dispatchers.Default)
        session.status(ConnectStatus.CONNECTED, "Android")
        val call = ConnectCall(1, ConnectCommand.Next)
        val message = ConnectExchange(ConnectPlayback(), call, null)
        session.receive(message)
        val ack = session.packet().ack
        session.receive(message)
        assertEquals(ConnectAck(1, ConnectResult.OK), ack)
        assertEquals(ack, session.packet().ack)
        assertEquals(1, player.next.get())
    }

    private suspend fun waitFor(session: ConnectSession, status: ConnectStatus) =
        withTimeout(7000) { session.state.first { it.status == status } }

    @Test fun transferChecksDestinationThenPausesSourceAndPreservesPositionInBothDirections(): Unit = runBlocking {
        val events = CopyOnWriteArrayList<String>()
        val android = TestPlayer(events)
        val desktop = TestPlayer(events)
        android.current = android.current.copy(playing = true)
        openHost(desktop).use { host ->
            ConnectClient(host.ticket, "Android", this, android, Dispatchers.Default).use { client ->
                waitFor(host.session, ConnectStatus.PAIRING)
                host.answer(true)
                waitFor(client.session, ConnectStatus.CONNECTED)
                desktop.sourceAvailable = false
                assertEquals(ConnectResult.SOURCE_UNAVAILABLE, withTimeout(7000) { client.session.transferPlayback() })
                assertEquals(listOf("prepare"), events)
                assertTrue(android.current.playing)
                events.clear()
                desktop.sourceAvailable = true
                desktop.afterOpen = host::interruptTransport
                assertEquals(ConnectResult.OK, withTimeout(7000) { client.session.transferPlayback() })
                assertEquals(listOf("prepare", "pause", "open"), events)
                assertFalse(android.current.playing)
                assertTrue(desktop.current.playing)
                assertEquals(12345L, desktop.current.positionMs)
                desktop.current = desktop.current.copy(playing = false, positionMs = 4321L)
                events.clear()
                assertEquals(ConnectResult.OK, withTimeout(7000) { host.session.transferPlayback() })
                assertEquals(listOf("prepare", "pause", "open"), events)
                assertFalse(android.current.playing)
                assertEquals(4321L, android.current.positionMs)
                assertEquals(ConnectResult.OK, withTimeout(7000) { client.session.send(ConnectCommand.Revoke) })
                waitFor(host.session, ConnectStatus.OFF)
            }
        }
    }

    @Test fun librarySyncNeedsPermissionOnBothPeersAndMergesIdempotently() = runBlocking {
        val a = FavoriteSong("AAAAAAAAAAA", "Una canción", "Artista", "", 1)
        val b = FavoriteSong("BBBBBBBBBBB", "Otra canción", "Artista", "", 2)
        val android = Library(ConnectLibrary(listOf(a), listOf(Playlist("mix", "Android", listOf(a), 1))))
        val desktop = Library(ConnectLibrary(listOf(b), listOf(Playlist("mix", "Desktop", listOf(b), 2))))
        openHost(TestPlayer(), desktop).use { host ->
            ConnectClient(host.ticket, "Android", this, TestPlayer(), Dispatchers.Default, library = android).use { client ->
                waitFor(host.session, ConnectStatus.PAIRING)
                host.answer(true)
                waitFor(client.session, ConnectStatus.CONNECTED)
                client.session.enableLibrarySync(true)
                assertEquals(ConnectResult.SYNC_DISABLED, client.session.syncLibrary())
                assertEquals(listOf(b), desktop.value.favorites)
                host.session.enableLibrarySync(true)
                withTimeout(7000) { client.session.state.first { it.remoteLibraryEnabled } }
                repeat(2) { assertEquals(ConnectResult.OK, withTimeout(7000) { client.session.syncLibrary() }) }
                assertEquals(listOf(a, b), android.value.favorites)
                assertEquals(listOf(b, a), desktop.value.favorites)
                assertEquals(Playlist("mix", "Android", listOf(a, b), 1), android.value.playlists.single())
                assertEquals(Playlist("mix", "Desktop", listOf(b, a), 2), desktop.value.playlists.single())
            }
        }
    }

    private class Library(initial: ConnectLibrary) : ConnectLibraryAccess {
        @Volatile var value = initial
        override suspend fun read() = value
        override suspend fun merge(library: ConnectLibrary) {
            // The test keeps the original thumbnail to make the expected metadata readable.
            fun FavoriteSong.withoutCover() = copy(thumbnail = "")
            value = ConnectLibrary(
                (value.favorites + library.favorites).distinctBy(FavoriteSong::videoId).map { it.withoutCover() },
                mergeConnectPlaylists(value.playlists, library.playlists.map { p ->
                    p.copy(songs = p.songs.map { it.withoutCover() })
                })
            )
        }
    }

    private suspend fun kotlinx.coroutines.CoroutineScope.openHost(player: ConnectPlayer, library: ConnectLibraryAccess? = null) =
        ConnectHost.openOn(InetAddress.getByName("127.0.0.1"), "Desktop", this, player, Dispatchers.Default, library) {
            val cert = HeldCertificate.Builder().commonName("Connect Test").build()
            ConnectHostIdentity(HandshakeCertificates.Builder().heldCertificate(cert).build().sslContext(), cert.certificate)
        }
}
