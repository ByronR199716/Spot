package com.marco.nuvox.connect

import java.net.URI
import kotlinx.serialization.Serializable

val connectCatalogId = Regex("[A-Za-z0-9_-]{11}")
const val CONNECT_QUEUE_LIMIT = 40
const val CONNECT_SERVICE_TYPE = "_nuvox-connect._tcp."
internal const val CONNECT_PROTOCOL = 1
private val artworkHosts = setOf("i.ytimg.com", "lh3.googleusercontent.com", "yt3.ggpht.com", "yt3.googleusercontent.com")

@Serializable
data class ConnectTrack(val id: String, val title: String, val artist: String, val artwork: String = "") {
    val portable: Boolean get() = connectCatalogId.matches(id)

    fun safe(): ConnectTrack = copy(
        id = id.takeIf(connectCatalogId::matches).orEmpty(),
        title = title.filterNot(Char::isISOControl).take(160),
        artist = artist.filterNot(Char::isISOControl).take(120),
        artwork = safeArtwork(artwork).ifEmpty {
            if (portable) "https://i.ytimg.com/vi/$id/hqdefault.jpg" else ""
        }
    )

    private fun safeArtwork(value: String): String {
        if (value.length > 512) return ""
        val uri = runCatching { URI(value) }.getOrNull() ?: return ""
        if (uri.scheme != "https" || uri.host?.lowercase() !in artworkHosts || uri.rawUserInfo != null ||
            uri.rawQuery != null || uri.rawFragment != null || (uri.port != -1 && uri.port != 443)
        ) return ""
        return uri.toASCIIString().takeIf { it.length <= 512 }.orEmpty()
    }
}

@Serializable
data class ConnectPlayback(
    val current: ConnectTrack? = null,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val playing: Boolean = false,
    val volume: Int = 0,
    val queue: List<ConnectTrack> = emptyList(),
    val queueIndex: Int = -1,
    val queueSize: Int = 0
) {
    internal fun safe() = copy(
        current = current?.safe(),
        positionMs = positionMs.coerceIn(0, ConnectCommand.MAX_POSITION),
        durationMs = durationMs.coerceIn(0, ConnectCommand.MAX_POSITION),
        volume = volume.coerceIn(0, 100),
        queue = queue.take(CONNECT_QUEUE_LIMIT).map(ConnectTrack::safe),
        queueIndex = queueIndex.coerceAtLeast(-1),
        queueSize = queueSize.coerceAtLeast(0)
    )
}

@Serializable
sealed interface ConnectCommand {
    @Serializable data object Play : ConnectCommand
    @Serializable data object Pause : ConnectCommand
    @Serializable data object Next : ConnectCommand
    @Serializable data object Previous : ConnectCommand
    @Serializable data object Revoke : ConnectCommand
    @Serializable data class Seek(val ms: Long, val expectedId: String) : ConnectCommand
    @Serializable data class Volume(val percent: Int) : ConnectCommand
    @Serializable data class QueuePlay(val index: Int, val expectedId: String) : ConnectCommand
    @Serializable data class QueueRemove(val index: Int, val expectedId: String) : ConnectCommand
    @Serializable data class QueueMove(
        val from: Int, val expectedId: String, val to: Int, val expectedAtTarget: String
    ) : ConnectCommand
    @Serializable data class PrepareTransfer(val transferId: String, val track: ConnectTrack) : ConnectCommand
    @Serializable data class CommitTransfer(val transferId: String, val positionMs: Long, val playing: Boolean) : ConnectCommand
    @Serializable data class SyncLibrary(val library: ConnectLibrary) : ConnectCommand

    companion object {
        const val MAX_POSITION = 7L * 24 * 60 * 60 * 1000
    }
}

enum class ConnectResult {
    OK, INVALID, STALE, UNAVAILABLE, DISCONNECTED, BUSY, SOURCE_UNAVAILABLE, TRANSFER_INTERRUPTED, SYNC_DISABLED, LIBRARY_LIMIT
}

interface ConnectPlayer {
    fun snapshot(): ConnectPlayback
    suspend fun control(command: ConnectCommand): ConnectResult
    suspend fun prepareTransfer(track: ConnectTrack): ConnectPreparedPlayback? = null
    suspend fun pauseForTransfer(expected: ConnectPlayback): Long? = null
}

class ConnectPreparedPlayback(val open: suspend (positionMs: Long, playing: Boolean) -> Boolean)

@Serializable
internal data class ConnectCall(val id: Long, val command: ConnectCommand)

@Serializable
internal data class ConnectAck(val id: Long, val result: ConnectResult, val library: ConnectLibrary? = null)

@Serializable
internal data class ConnectExchange(
    val playback: ConnectPlayback?,
    val call: ConnectCall?,
    val ack: ConnectAck?,
    val queue: List<ConnectTrack>? = null,
    val libraryEnabled: Boolean = false
)

@Serializable
internal data class ConnectHello(val version: Int, val key: String, val resume: Boolean, val name: String = "")

@Serializable
internal data class ConnectWelcome(val accepted: Boolean, val token: String = "", val name: String = "")

internal fun ConnectCommand.validFor(state: ConnectPlayback): Boolean {
    fun hasTrack(index: Int, id: String) =
        index in 0 until CONNECT_QUEUE_LIMIT && connectCatalogId.matches(id) && state.queue.getOrNull(index)?.id == id

    return when (this) {
        ConnectCommand.Play, ConnectCommand.Pause, ConnectCommand.Next, ConnectCommand.Previous -> true
        is ConnectCommand.Volume -> percent in 0..100
        is ConnectCommand.Seek -> ms in 0..ConnectCommand.MAX_POSITION &&
            connectCatalogId.matches(expectedId) && state.current?.id == expectedId
        is ConnectCommand.QueuePlay -> hasTrack(index, expectedId)
        is ConnectCommand.QueueRemove -> hasTrack(index, expectedId)
        is ConnectCommand.QueueMove -> from != to && hasTrack(from, expectedId) && hasTrack(to, expectedAtTarget)
        is ConnectCommand.PrepareTransfer, is ConnectCommand.CommitTransfer, is ConnectCommand.SyncLibrary,
        ConnectCommand.Revoke -> false
    }
}
