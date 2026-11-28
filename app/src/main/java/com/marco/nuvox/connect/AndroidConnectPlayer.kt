package com.marco.nuvox.connect

import android.content.Context
import android.media.AudioManager
import androidx.media3.common.Player
import com.marco.nuvox.data.SearchResult
import com.marco.nuvox.player.PlaybackQueue
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.roundToInt

internal class AndroidConnectPlayer(
    context: Context,
    private val controller: Player,
    private val scope: CoroutineScope
) : ConnectPlayer {
    private val audio = context.getSystemService(AudioManager::class.java)
    private val stream = AudioManager.STREAM_MUSIC

    override fun snapshot(): ConnectPlayback {
        val list = PlaybackQueue.queueFlow.value
        val current = controller.currentMediaItem
        val track = current?.let {
            ConnectTrack(it.mediaId, it.mediaMetadata.title?.toString().orEmpty(),
                it.mediaMetadata.artist?.toString().orEmpty(), it.mediaMetadata.artworkUri?.toString().orEmpty())
        }
        val volume = audio.getStreamVolume(stream) * 100f / audio.getStreamMaxVolume(stream).coerceAtLeast(1)
        return ConnectPlayback(track, controller.currentPosition, controller.duration, controller.playWhenReady,
            volume.roundToInt(), list.take(CONNECT_QUEUE_LIMIT).map(SearchResult::connectTrack),
            controller.currentMediaItemIndex.takeIf { current != null } ?: -1, list.size)
    }

    override suspend fun control(command: ConnectCommand): ConnectResult {
        when (command) {
            ConnectCommand.Play -> if (controller.currentMediaItem != null) controller.play() else return ConnectResult.UNAVAILABLE
            ConnectCommand.Pause -> controller.pause()
            ConnectCommand.Next -> PlaybackQueue.playNext(controller, scope)
            ConnectCommand.Previous -> PlaybackQueue.playPrevious(controller, scope)
            is ConnectCommand.Seek -> controller.seekTo(command.ms.coerceAtMost(controller.duration.takeIf { it >= 0 } ?: command.ms))
            is ConnectCommand.Volume -> {
                if (audio.isVolumeFixed) return ConnectResult.UNAVAILABLE
                val level = (audio.getStreamMaxVolume(stream) * command.percent / 100f).roundToInt()
                audio.setStreamVolume(stream, level, 0)
            }
            is ConnectCommand.QueuePlay -> PlaybackQueue.playAt(command.index, controller, scope)
            is ConnectCommand.QueueRemove -> PlaybackQueue.removeAt(command.index)
            is ConnectCommand.QueueMove -> PlaybackQueue.moveItem(command.from, command.to)
            else -> return ConnectResult.INVALID
        }
        return ConnectResult.OK
    }

    override suspend fun prepareTransfer(track: ConnectTrack): ConnectPreparedPlayback? {
        if (!PlaybackQueue.canOpenConnectTrack(controller)) return null
        val resolved = withContext(Dispatchers.IO) {
            val uri = PlaybackQueue.resolveConnectUri(track.id) ?: return@withContext null
            val readable = if (uri.scheme == "file") {
                uri.path?.let(::File)?.let { it.isFile && it.canRead() && it.length() > 0 } == true
            } else canReadConnectAudio(uri.toString())
            uri.takeIf { readable }
        } ?: return null
        val song = SearchResult(track.id, track.title, track.artist, 0, track.artwork, "", "", "")
        return ConnectPreparedPlayback { position, playing ->
            val opened = PlaybackQueue.openConnectTrack(song, resolved, controller, position, playing)
            opened && withTimeoutOrNull(8_000) {
                while (controller.currentMediaItem?.mediaId != track.id || controller.playbackState != Player.STATE_READY ||
                    (playing && !controller.isPlaying)
                ) delay(30)
                true
            } == true
        }
    }

    override suspend fun pauseForTransfer(expected: ConnectPlayback): Long? {
        if (!expected.sameTrackAs(snapshot()) || !controller.isCommandAvailable(Player.COMMAND_PLAY_PAUSE)) return null
        val position = controller.currentPosition
        controller.pause()
        return withTimeoutOrNull(1_500) {
            while (controller.isPlaying || controller.playWhenReady) delay(25)
            position.takeIf { controller.currentMediaItem?.mediaId == expected.current?.id }
        }
    }
}

private fun SearchResult.connectTrack() = ConnectTrack(videoId, title, artist, thumbnail)
