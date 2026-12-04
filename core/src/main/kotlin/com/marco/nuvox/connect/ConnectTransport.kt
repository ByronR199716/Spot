package com.marco.nuvox.connect

import java.io.Closeable
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.util.concurrent.TimeUnit
import javax.net.SocketFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLServerSocket
import javax.net.ssl.SSLSocket
import javax.net.ssl.X509TrustManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.encodeToString
import okio.ByteString
import okio.ByteString.Companion.decodeBase64
import okio.ByteString.Companion.toByteString

private const val INVITE_MS = 120_000L
private const val RECONNECT_MS = 22_000L
private const val IO_TIMEOUT = 35_000
private const val HELLO_TIMEOUT = 3_000
private const val FRAME_LIMIT = 256 * 1024
private const val POLL_MS = 900L
private const val PAIRING_POLL_MS = 300L
private val random = SecureRandom()

private fun makeKey() = ByteArray(32).also(random::nextBytes).toByteString()
private fun certPin(certificate: X509Certificate) = certificate.encoded.toByteString().sha256()
private fun matches(value: String, expected: ByteString): Boolean =
    value.length == 44 && value.decodeBase64()?.let {
        MessageDigest.isEqual(it.toByteArray(), expected.toByteArray())
    } == true
private fun elapsedMs() = TimeUnit.NANOSECONDS.toMillis(System.nanoTime())
private fun deviceName(name: String) = name.filterNot(Char::isISOControl).take(60).ifBlank { "SpotMusic" }

fun InetAddress.isConnectLanAddress(): Boolean =
    this is Inet4Address && (isSiteLocalAddress || isLinkLocalAddress)

/** A transient out-of-band invitation. Its key and pin never appear in DNS-SD. */
class ConnectTicket internal constructor(
    val address: InetAddress,
    val port: Int,
    internal val pin: ByteString,
    internal val key: ByteString
) {
    fun encode(): String {
        val buffer = ByteBuffer.allocate(71).put(CONNECT_PROTOCOL.toByte())
            .put(address.address).putShort(port.toShort()).put(pin.toByteArray()).put(key.toByteArray())
        return "NVX1-" + buffer.array().toByteString().base64Url().trimEnd('=')
    }

    companion object {
        fun parse(code: String): ConnectTicket? = parse(code, false)

        internal fun parse(code: String, allowLoopback: Boolean): ConnectTicket? {
            val text = code.trim()
            if (text.length != 100 || !text.startsWith("NVX1-")) return null
            val bytes = text.substring(5).decodeBase64() ?: return null
            if (bytes.size != 71 || bytes.base64Url().trimEnd('=') != text.substring(5)) return null
            val buffer = ByteBuffer.wrap(bytes.toByteArray())
            if (buffer.get().toInt() != CONNECT_PROTOCOL) return null
            val address = InetAddress.getByAddress(ByteArray(4).also { buffer.get(it) })
            val port = buffer.short.toInt() and 0xffff
            if (!address.isConnectLanAddress() && !(allowLoopback && address.isLoopbackAddress)) return null
            if (port < 1024) return null
            return ConnectTicket(address, port, ByteArray(32).also { buffer.get(it) }.toByteString(),
                ByteArray(32).also { buffer.get(it) }.toByteString())
        }
    }
}

private class ConnectFrames(socket: SSLSocket) {
    private val input = DataInputStream(socket.inputStream.buffered())
    private val output = DataOutputStream(socket.outputStream.buffered())

    inline fun <reified T> read(limit: Int = FRAME_LIMIT): T {
        val length = input.readInt()
        if (length !in 1..limit) throw IOException("Invalid Connect frame")
        return Json.decodeFromString(ByteArray(length).also { input.readFully(it) }.decodeToString())
    }

    inline fun <reified T> write(value: T) {
        val bytes = Json.encodeToString(value).encodeToByteArray()
        if (bytes.size !in 1..FRAME_LIMIT) throw IOException("Invalid Connect frame")
        output.writeInt(bytes.size)
        output.write(bytes)
        output.flush()
    }
}

private fun Socket.closeQuietly() = runCatching { close() }

private fun SSLSocket.limitTls() {
    enabledProtocols = supportedProtocols.filter { it == "TLSv1.2" || it == "TLSv1.3" }.toTypedArray()
}

class ConnectHostIdentity(val context: SSLContext, val certificate: X509Certificate)

class ConnectHost private constructor(
    val ticket: ConnectTicket,
    val session: ConnectSession,
    private val listener: SSLServerSocket,
    private val name: String,
    scope: CoroutineScope
) : Closeable {
    @Volatile private var socket: SSLSocket? = null
    @Volatile private var decision: ConnectPairingApproval? = null
    private val task: Job = scope.launch(Dispatchers.IO) { serve() }.also {
        it.invokeOnCompletion { runCatching { listener.close() } }
    }

    fun answer(allow: Boolean) {
        decision?.answer(allow)
    }

    override fun close() {
        decision?.answer(false)
        socket?.closeQuietly()
        runCatching { listener.close() }
        task.cancel()
    }

    internal fun interruptTransport() {
        socket?.closeQuietly()
    }

    private suspend fun serve() {
        var finalStatus = ConnectStatus.OFF
        var token: ByteString? = null
        var peer = ""
        var deadline = elapsedMs() + INVITE_MS
        try {
            session.status(ConnectStatus.WAITING_FOR_PAIR)
            while (!listener.isClosed) {
                val remaining = deadline - elapsedMs()
                if (remaining <= 0) {
                    finalStatus = ConnectStatus.EXPIRED
                    break
                }
                listener.soTimeout = remaining.toInt()
                val connection = try {
                    listener.accept() as SSLSocket
                } catch (_: SocketTimeoutException) {
                    continue
                }
                val freshPairing = token == null
                var authorized = false
                var exchangedState = false
                socket = connection
                if (listener.isClosed) { connection.closeQuietly(); break }
                try {
                    connection.use {
                        it.soTimeout = HELLO_TIMEOUT
                        it.tcpNoDelay = true
                        it.limitTls()
                        it.startHandshake()
                        val frames = ConnectFrames(it)
                        val hello = frames.read<ConnectHello>(PAIRING_FRAME_LIMIT)
                        val existingToken = token
                        if (hello.version == CONNECT_PROTOCOL && elapsedMs() < deadline) {
                            if (existingToken != null) {
                                authorized = hello.resume && matches(hello.key, existingToken)
                            } else if (!hello.resume) {
                                val commitment = hello.key.takeIf { key -> key.startsWith(COMPARE_HELLO) }
                                    ?.substring(COMPARE_HELLO.length)?.pairingSecret()
                                if (commitment == null && !matches(hello.key, ticket.key)) {
                                    frames.write(ConnectWelcome(false))
                                    return@use
                                }
                                val request = deviceName(hello.name)
                                // A valid commitment takes this invitation even if the peer aborts.
                                finalStatus = ConnectStatus.REJECTED
                                authorized = approveInvitation(frames, deadline, request, commitment)
                                if (authorized) {
                                    finalStatus = ConnectStatus.OFF
                                    token = makeKey()
                                    peer = request
                                }
                            }
                        }
                        frames.write(ConnectWelcome(authorized, token?.base64Url().orEmpty().takeIf { authorized }.orEmpty(), name))
                        if (!authorized) return@use
                        it.soTimeout = IO_TIMEOUT
                        if (freshPairing) session.status(ConnectStatus.LINKING, peer)
                        while (!it.isClosed) {
                            session.receive(frames.read<ConnectExchange>())
                            frames.write(session.packet())
                            if (session.revoked) return
                            if (!exchangedState) {
                                session.connected(peer)
                                exchangedState = true
                            }
                        }
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    // Drop malformed, unauthenticated and disconnected sockets. The invitation/token remains bounded.
                } finally {
                    socket = null
                }
                if (finalStatus == ConnectStatus.REJECTED) break
                if (authorized && !listener.isClosed) {
                    if (freshPairing || exchangedState) deadline = elapsedMs() + RECONNECT_MS
                    session.status(ConnectStatus.RECONNECTING, peer)
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: IOException) {
            if (!listener.isClosed) finalStatus = ConnectStatus.FAILED
        } finally {
            socket?.closeQuietly()
            runCatching { listener.close() }
            withContext(NonCancellable) { session.end(finalStatus) }
        }
    }

    private suspend fun approveInvitation(
        frames: ConnectFrames,
        deadline: Long,
        request: String,
        commitment: ByteString?
    ): Boolean {
        val confirmation = ConnectPairingApproval()
        decision = confirmation
        try {
            if (commitment == null) {
                session.status(ConnectStatus.PAIRING, request = request)
                return withTimeoutOrNull((deadline - elapsedMs()).coerceAtLeast(1)) { confirmation.await() } == true
            }

            val desktopNonce = makeKey()
            frames.write(ConnectPairingNonce(desktopNonce.base64Url()))
            val phoneNonce = frames.read<ConnectPairingNonce>(PAIRING_FRAME_LIMIT).nonce.pairingSecret() ?: return false
            if (!commitment.matchesPairingCommitment(ticket.pin, phoneNonce)) return false
            session.status(ConnectStatus.PAIRING, request = request, pairingCode = connectPairingCode(ticket.pin, phoneNonce, desktopNonce))

            while (elapsedMs() < deadline) {
                val phoneVote = frames.read<ConnectPairingVote>(PAIRING_FRAME_LIMIT)
                val hostVote = confirmation.vote
                val result = when {
                    elapsedMs() >= deadline || phoneVote == ConnectPairingVote.REJECT ||
                        hostVote == ConnectPairingVote.REJECT -> ConnectPairingVote.REJECT
                    hostVote == ConnectPairingVote.APPROVE && phoneVote == ConnectPairingVote.APPROVE -> ConnectPairingVote.APPROVE
                    else -> ConnectPairingVote.WAITING
                }
                frames.write(result)
                if (result != ConnectPairingVote.WAITING) return result == ConnectPairingVote.APPROVE
            }
            return false
        } finally {
            decision = null
        }
    }

    companion object {
        suspend fun open(
            address: InetAddress,
            name: String,
            scope: CoroutineScope,
            player: ConnectPlayer,
            playerDispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
            library: ConnectLibraryAccess? = null,
            identity: () -> ConnectHostIdentity
        ): ConnectHost {
            require(address.isConnectLanAddress())
            return openOn(address, name, scope, player, playerDispatcher, library, identity)
        }

        internal suspend fun openOn(
            address: InetAddress,
            name: String,
            scope: CoroutineScope,
            player: ConnectPlayer,
            playerDispatcher: CoroutineDispatcher,
            library: ConnectLibraryAccess? = null,
            identity: () -> ConnectHostIdentity
        ): ConnectHost = withContext(Dispatchers.IO) {
            val hostIdentity = identity()
            val listener = hostIdentity.context.serverSocketFactory.createServerSocket() as SSLServerSocket
            try {
                listener.bind(InetSocketAddress(address, 0), 4)
                val ticket = ConnectTicket(address, listener.localPort, certPin(hostIdentity.certificate), makeKey())
                ConnectHost(ticket, ConnectSession(player, playerDispatcher, library), listener, deviceName(name), scope)
            } catch (e: Exception) {
                listener.close()
                throw e
            }
        }
    }
}

class ConnectClient private constructor(
    private val endpoint: ConnectEndpoint,
    private val ticket: ConnectTicket?,
    private val name: String,
    scope: CoroutineScope,
    player: ConnectPlayer,
    playerDispatcher: CoroutineDispatcher,
    private val openSocket: () -> Socket,
    library: ConnectLibraryAccess?
) : Closeable {
    constructor(
        ticket: ConnectTicket,
        name: String,
        scope: CoroutineScope,
        player: ConnectPlayer,
        playerDispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
        openSocket: () -> Socket = { SocketFactory.getDefault().createSocket() },
        library: ConnectLibraryAccess? = null
    ) : this(ConnectEndpoint(ticket.address, ticket.port), ticket, name, scope, player, playerDispatcher, openSocket, library)

    val session = ConnectSession(player, playerDispatcher, library)
    @Volatile private var socket: Socket? = null
    @Volatile private var closed = false
    @Volatile private var decision: ConnectPairingApproval? = null
    private val task = scope.launch(Dispatchers.IO) { connect() }

    fun answer(allow: Boolean) {
        decision?.answer(allow)
    }

    override fun close() {
        closed = true
        socket?.closeQuietly()
        task.cancel()
    }

    private suspend fun connect() {
        var token: ByteString? = null
        var pin = ticket?.pin
        var peer = ""
        var retryUntil: Long? = null
        var retryDelay = 250L
        var finalStatus = ConnectStatus.OFF
        try {
            session.status(ConnectStatus.PAIRING)
            while (!closed && kotlinx.coroutines.currentCoroutineContext().isActive) {
                try {
                    openSocket().use { raw ->
                        socket = raw
                        if (closed) return
                        raw.soTimeout = HELLO_TIMEOUT
                        raw.connect(InetSocketAddress(endpoint.address, endpoint.port), HELLO_TIMEOUT)
                        raw.tcpNoDelay = true
                        val factory = pairingTls(pin).socketFactory
                        val tls = factory.createSocket(raw, endpoint.address.hostAddress, endpoint.port, true) as SSLSocket
                        tls.use {
                            it.limitTls()
                            it.startHandshake()
                            val frames = ConnectFrames(it)
                            val key = token ?: ticket?.key
                            if (key == null) {
                                it.soTimeout = HELLO_TIMEOUT
                                val peerPin = certPin(it.session.peerCertificates.single() as X509Certificate)
                                if (!compareWithDesktop(frames, peerPin)) {
                                    finalStatus = ConnectStatus.REJECTED
                                    return
                                }
                                pin = peerPin
                            } else {
                                it.soTimeout = if (token == null) (INVITE_MS + HELLO_TIMEOUT).toInt() else HELLO_TIMEOUT
                                frames.write(ConnectHello(CONNECT_PROTOCOL, key.base64Url(), token != null, deviceName(name)))
                            }
                            val response = frames.read<ConnectWelcome>(PAIRING_FRAME_LIMIT)
                            val authenticated = response.token.take(45).decodeBase64()
                            if (!response.accepted || authenticated?.size != 32) {
                                finalStatus = ConnectStatus.REJECTED
                                return
                            }
                            val freshPairing = token == null
                            token = authenticated
                            peer = deviceName(response.name)
                            it.soTimeout = IO_TIMEOUT
                            if (freshPairing) session.status(ConnectStatus.LINKING, peer)
                            var exchangedState = false
                            while (!closed) {
                                frames.write(session.packet())
                                session.receive(frames.read<ConnectExchange>())
                                if (!exchangedState) {
                                    session.connected(peer)
                                    exchangedState = true
                                    retryUntil = null
                                    retryDelay = 250
                                }
                                delay(POLL_MS)
                            }
                        }
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    if (closed) break
                    if (token == null) {
                        finalStatus = ConnectStatus.FAILED
                        break
                    }
                    val until = retryUntil ?: (elapsedMs() + RECONNECT_MS).also { retryUntil = it }
                    if (elapsedMs() >= until) {
                        finalStatus = ConnectStatus.EXPIRED
                        break
                    }
                    session.status(ConnectStatus.RECONNECTING, peer)
                    delay(retryDelay)
                    retryDelay = (retryDelay * 2).coerceAtMost(2_000)
                } finally {
                    socket = null
                }
            }
        } finally {
            withContext(NonCancellable) { session.end(finalStatus) }
        }
    }

    private suspend fun compareWithDesktop(frames: ConnectFrames, pin: ByteString): Boolean {
        val phoneNonce = makeKey()
        val commitment = connectPairingCommitment(pin, phoneNonce).base64Url()
        frames.write(ConnectHello(CONNECT_PROTOCOL, COMPARE_HELLO + commitment, false, deviceName(name)))
        val desktopNonce = frames.read<ConnectPairingNonce>(PAIRING_FRAME_LIMIT).nonce.pairingSecret() ?: return false
        frames.write(ConnectPairingNonce(phoneNonce.base64Url()))
        val confirmation = ConnectPairingApproval()
        decision = confirmation
        try {
            session.status(ConnectStatus.PAIRING, pairingCode = connectPairingCode(pin, phoneNonce, desktopNonce))
            val deadline = elapsedMs() + INVITE_MS
            while (!closed && elapsedMs() < deadline) {
                val vote = confirmation.vote
                frames.write(vote)
                when (frames.read<ConnectPairingVote>(PAIRING_FRAME_LIMIT)) {
                    ConnectPairingVote.APPROVE -> return vote == ConnectPairingVote.APPROVE
                    ConnectPairingVote.REJECT -> return false
                    ConnectPairingVote.WAITING -> delay(PAIRING_POLL_MS)
                }
            }
            return false
        } finally {
            decision = null
        }
    }

    private fun pairingTls(expectedPin: ByteString?): SSLContext = SSLContext.getInstance("TLS").apply {
        val trust = object : X509TrustManager {
            override fun getAcceptedIssuers() = emptyArray<X509Certificate>()
            override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) {
                throw CertificateException("Client certificate not expected")
            }
            override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {
                if (chain.size != 1 || (expectedPin != null &&
                    !MessageDigest.isEqual(certPin(chain[0]).toByteArray(), expectedPin.toByteArray()))
                ) {
                    throw CertificateException("Unrecognized Nuvox Connect certificate")
                }
                chain[0].checkValidity()
                // The provisional peer receives only the comparison exchange. Playback requires both approvals.
                if (expectedPin == null) chain[0].verify(chain[0].publicKey)
            }
        }
        init(null, arrayOf(trust), random)
    }

    companion object {
        fun discovered(
            endpoint: ConnectEndpoint,
            name: String,
            scope: CoroutineScope,
            player: ConnectPlayer,
            playerDispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
            openSocket: () -> Socket = { SocketFactory.getDefault().createSocket() },
            library: ConnectLibraryAccess? = null
        ): ConnectClient = ConnectClient(endpoint, null, name, scope, player, playerDispatcher, openSocket, library)
    }
}
