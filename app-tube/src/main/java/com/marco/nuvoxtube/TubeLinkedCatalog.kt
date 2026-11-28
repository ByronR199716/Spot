package com.marco.nuvoxtube

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withTimeoutOrNull
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.Page
import org.schabi.newpipe.extractor.playlist.PlaylistInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem

internal data class TubeLinkedPlaylist(
    val target: TubeLink.Playlist,
    val title: String,
    val channel: String,
    val videos: List<TubeVideo>,
    val nextPage: Page?
)

internal suspend fun linkedVideo(id: String): TubeVideo = runInterruptible(Dispatchers.IO) {
    val extractor = NewPipe.getService(0).getStreamExtractor("https://www.youtube.com/watch?v=$id")
    extractor.fetchPage()
    val duration = runCatching { extractor.length }.getOrDefault(0L).coerceIn(0, Int.MAX_VALUE.toLong()).toInt()
    TubeVideo(
        id = id,
        title = extractor.name,
        channel = runCatching { extractor.uploaderName }.getOrDefault(""),
        thumbnail = runCatching { extractor.thumbnails.lastOrNull()?.url.orEmpty() }.getOrDefault(""),
        channelUrl = runCatching { extractor.uploaderUrl }.getOrDefault(""),
        durationText = formatDurationSeconds(duration),
        durationSeconds = duration
    )
}

internal suspend fun linkedPlaylist(target: TubeLink.Playlist): TubeLinkedPlaylist =
    runInterruptible(Dispatchers.IO) {
        val info = PlaylistInfo.getInfo(NewPipe.getService(0), target.url)
        TubeLinkedPlaylist(
            target, info.name.ifBlank { "Playlist de YouTube" }, info.uploaderName,
            info.relatedItems.mapNotNull { it.linkedVideo() }, info.nextPage
        )
    }

internal suspend fun moreLinkedPlaylist(playlist: TubeLinkedPlaylist): TubeLinkedPlaylist =
    runInterruptible(Dispatchers.IO) {
        val cursor = playlist.nextPage ?: return@runInterruptible playlist
        val page = PlaylistInfo.getMoreItems(NewPipe.getService(0), playlist.target.url, cursor)
        playlist.copy(videos = playlist.videos + page.items.mapNotNull { it.linkedVideo() }, nextPage = page.nextPage)
    }

internal suspend fun <T : Any> loadExternalLink(block: suspend () -> T): T? = withTimeoutOrNull(35_000L) {
    try {
        block()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
    }
}

private fun StreamInfoItem.linkedVideo(): TubeVideo? {
    val id = YouTubeSearchApi.extractVideoId(url) ?: return null
    val seconds = duration.coerceIn(0, Int.MAX_VALUE.toLong()).toInt()
    return TubeVideo(
        id = id,
        title = name,
        channel = uploaderName.orEmpty(),
        thumbnail = thumbnails.lastOrNull()?.url.orEmpty(),
        durationText = formatDurationSeconds(seconds),
        durationSeconds = seconds,
        channelUrl = uploaderUrl.orEmpty()
    )
}
