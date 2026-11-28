package com.marco.nuvox.connect

import java.util.UUID
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

enum class ConnectStatus { OFF, WAITING_FOR_PAIR, PAIRING, LINKING, CONNECTED, RECONNECTING, EXPIRED, REJECTED, FAILED }

data class ConnectState(
    val status: ConnectStatus = ConnectStatus.OFF,
    val peerName: String = "",
    val remote: ConnectPlayback? = null,
    val requestName: String? = null,
    val remoteLibraryEnabled: Boolean = false,
    val pairingCode: String? = null
)

/** One ordered call in each direction. Its id and reply survive a broken socket within the same pairing. */
class ConnectSession internal constructor(
    private val player: ConnectPlayer,
    private val playerDispatcher: CoroutineDispatcher,
    private val library: ConnectLibraryAccess? = null
) {
    private val mutableState = MutableStateFlow(ConnectState())
    val state = mutableState.asStateFlow()
    private val mutex = Mutex()
    private var sequence = 0L
    private var received: ConnectAck? = null
    private var peerCallId: Long? = null
    private var outgoing: Pending? = null
    private var closed = false
    private var lastSent: ConnectPlayback? = null
    private var lastSentQueue: List<ConnectTrack>? = null
    private var prepared: Prepared? = null
    private val transferring = AtomicBoolean()
    private val libraryEnabled = AtomicBoolean()
    @Volatile internal var revoked = false
        private set

    private data class Pending(val call: ConnectCall, val reply: CompletableDeferred<ConnectAck>)
    private data class Prepared(
        val id: String,
        val target: ConnectPlayback,
        val openedAt: Long,
        val playback: ConnectPreparedPlayback
    )

    suspend fun send(command: ConnectCommand): ConnectResult = request(command).result

    private suspend fun request(command: ConnectCommand): ConnectAck {
        val reply = mutex.withLock {
            if (closed || state.value.status != ConnectStatus.CONNECTED) return ConnectAck(0, ConnectResult.DISCONNECTED)
            if (outgoing != null) return ConnectAck(0, ConnectResult.BUSY)
            CompletableDeferred<ConnectAck>().also {
                outgoing = Pending(ConnectCall(++sequence, command), it)
            }
        }
        val ack = withTimeoutOrNull(35_000) { reply.await() }
        if (ack != null) return ack
        mutex.withLock { if (outgoing?.reply === reply) outgoing = null }
        return ConnectAck(0, ConnectResult.DISCONNECTED)
    }

    suspend fun transferPlayback(): ConnectResult {
        if (!transferring.compareAndSet(false, true)) return ConnectResult.BUSY
        try {
            val initial = withContext(playerDispatcher) { player.snapshot().safe() }
            val track = initial.current?.takeIf { it.portable } ?: return ConnectResult.SOURCE_UNAVAILABLE
            val transferId = UUID.randomUUID().toString()
            val ready = send(ConnectCommand.PrepareTransfer(transferId, track))
            if (ready != ConnectResult.OK) return ready
            if (state.value.status != ConnectStatus.CONNECTED) return ConnectResult.DISCONNECTED
            val position = withContext(playerDispatcher) { player.pauseForTransfer(initial) }
                ?: return ConnectResult.STALE
            val result = send(ConnectCommand.CommitTransfer(
                transferId, position.coerceIn(0, ConnectCommand.MAX_POSITION), initial.playing
            ))
            return if (result == ConnectResult.OK) result else ConnectResult.TRANSFER_INTERRUPTED
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            return ConnectResult.UNAVAILABLE
        } finally {
            transferring.set(false)
        }
    }

    fun enableLibrarySync(enabled: Boolean) {
        libraryEnabled.set(enabled && library != null)
    }

    suspend fun syncLibrary(): ConnectResult {
        val store = library ?: return ConnectResult.SYNC_DISABLED
        if (!canSync(state.value.remoteLibraryEnabled)) return ConnectResult.SYNC_DISABLED
        return libraryOperation {
            val local = store.read() ?: return@libraryOperation ConnectResult.LIBRARY_LIMIT
            val reply = request(ConnectCommand.SyncLibrary(local))
            if (reply.result != ConnectResult.OK) return@libraryOperation reply.result
            if (!canSync(state.value.remoteLibraryEnabled)) return@libraryOperation ConnectResult.SYNC_DISABLED
            val remote = reply.library?.validated() ?: return@libraryOperation ConnectResult.INVALID
            store.merge(remote)
            ConnectResult.OK
        }
    }

    internal suspend fun packet(): ConnectExchange {
        val local = withContext(playerDispatcher) { player.snapshot().safe() }
        return mutex.withLock {
            val playback = local.copy(queue = emptyList())
            ConnectExchange(
                playback.takeUnless { it == lastSent }, outgoing?.call, received?.takeIf { it.id == peerCallId },
                local.queue.takeUnless { it == lastSentQueue }, libraryEnabled.get()
            ).also {
                lastSent = playback
                lastSentQueue = local.queue
            }
        }
    }

    internal suspend fun receive(packet: ConnectExchange) {
        mutex.withLock {
            if (closed) return
            peerCallId = packet.call?.id
            val current = outgoing
            if (current != null && packet.ack?.id == current.call.id) {
                outgoing = null
                current.reply.complete(packet.ack)
            }
            val old = mutableState.value
            val remote = (packet.playback ?: old.remote)?.copy(queue = packet.queue ?: old.remote?.queue.orEmpty())
            mutableState.value = old.copy(remote = remote?.safe(), remoteLibraryEnabled = packet.libraryEnabled)
        }
        val call = packet.call ?: return
        val accepted = mutex.withLock { !closed && call.id > (received?.id ?: 0) }
        if (!accepted) return
        val ack = withContext(playerDispatcher) {
            try {
                apply(call, packet.libraryEnabled)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                ConnectAck(call.id, ConnectResult.UNAVAILABLE)
            }
        }
        mutex.withLock {
            if (!closed) received = ack
        }
    }

    private suspend fun apply(call: ConnectCall, offersLibrary: Boolean): ConnectAck {
        fun ack(result: ConnectResult) = ConnectAck(call.id, result)
        return when (val command = call.command) {
            ConnectCommand.Revoke -> {
                revoked = true
                ack(ConnectResult.OK)
            }
            is ConnectCommand.PrepareTransfer -> {
                if (transferring.get()) return ack(ConnectResult.BUSY)
                if (!transferIdValid(command.transferId) || !command.track.portable) return ack(ConnectResult.INVALID)
                prepared = null
                val target = player.snapshot().safe()
                val ready = withTimeoutOrNull(12_000) { player.prepareTransfer(command.track.safe()) }
                    ?: return ack(ConnectResult.SOURCE_UNAVAILABLE)
                prepared = Prepared(command.transferId, target, System.nanoTime(), ready)
                ack(ConnectResult.OK)
            }
            is ConnectCommand.CommitTransfer -> {
                val transfer = prepared?.takeIf { it.id == command.transferId } ?: return ack(ConnectResult.STALE)
                prepared = null
                val fresh = TimeUnit.NANOSECONDS.toSeconds(System.nanoTime() - transfer.openedAt) <= 30
                if (!fresh || transferring.get() || !transfer.target.sameTrackAs(player.snapshot().safe())) {
                    return ack(ConnectResult.STALE)
                }
                if (command.positionMs !in 0..ConnectCommand.MAX_POSITION) return ack(ConnectResult.INVALID)
                ack(if (transfer.playback.open(command.positionMs, command.playing)) ConnectResult.OK else ConnectResult.UNAVAILABLE)
            }
            is ConnectCommand.SyncLibrary -> {
                val store = library ?: return ack(ConnectResult.SYNC_DISABLED)
                if (!canSync(offersLibrary)) return ack(ConnectResult.SYNC_DISABLED)
                val remote = command.library.validated() ?: return ack(ConnectResult.INVALID)
                val local = store.read() ?: return ack(ConnectResult.LIBRARY_LIMIT)
                if (!canSync(offersLibrary)) return ack(ConnectResult.SYNC_DISABLED)
                store.merge(remote)
                ConnectAck(call.id, ConnectResult.OK, local)
            }
            else -> {
                if (transferring.get()) return ack(ConnectResult.BUSY)
                if (!command.validFor(player.snapshot().safe())) return ack(ConnectResult.STALE)
                ack(player.control(command))
            }
        }
    }

    private fun canSync(remoteEnabled: Boolean) = libraryEnabled.get() && remoteEnabled

    private suspend fun libraryOperation(block: suspend () -> ConnectResult): ConnectResult = try {
        block()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        ConnectResult.UNAVAILABLE
    }

    internal suspend fun status(
        status: ConnectStatus,
        name: String = "",
        request: String? = null,
        pairingCode: String? = null
    ) {
        mutex.withLock {
            if (closed) return
            lastSent = null
            lastSentQueue = null
            peerCallId = null
            mutableState.value = ConnectState(status, name, requestName = request, pairingCode = pairingCode)
        }
    }

    internal suspend fun connected(name: String) {
        mutex.withLock {
            if (closed) return
            mutableState.value = mutableState.value.copy(
                status = ConnectStatus.CONNECTED,
                peerName = name,
                requestName = null,
                pairingCode = null
            )
        }
    }

    internal suspend fun end(status: ConnectStatus) {
        mutex.withLock {
            closed = true
            outgoing?.reply?.complete(ConnectAck(0, ConnectResult.DISCONNECTED))
            outgoing = null
            mutableState.value = ConnectState(status)
        }
    }
}

private fun transferIdValid(value: String) = value.length == 36 &&
    runCatching { UUID.fromString(value).toString() == value }.getOrDefault(false)

fun ConnectPlayback.sameTrackAs(other: ConnectPlayback): Boolean =
    current?.id == other.current?.id && queueIndex == other.queueIndex && playing == other.playing
