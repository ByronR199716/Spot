package com.marco.nuvox.player

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.TransferListener
import androidx.media3.exoplayer.source.CompositeMediaSource
import androidx.media3.exoplayer.source.ForwardingTimeline
import androidx.media3.exoplayer.source.MediaPeriod
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.upstream.Allocator
import com.marco.nuvox.data.AppSettings
import com.marco.nuvox.data.DownloadsStore
import com.marco.nuvox.data.YTMusicApi
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

internal const val EXPLORE_VIDEO_AUTHORITY = "explore-video"

@OptIn(UnstableApi::class)
internal class ExploreVideoMediaSource(
    private val item: MediaItem,
    private val context: Context,
    private val scope: CoroutineScope,
    private val factory: MediaSource.Factory
) : CompositeMediaSource<Unit>() {
    private var child: MediaSource? = null
    private var failure: IOException? = null
    private var resolveJob: Job? = null
    private var generation = 0

    override fun getMediaItem(): MediaItem = item

    override fun prepareSourceInternal(mediaTransferListener: TransferListener?) {
        super.prepareSourceInternal(mediaTransferListener)
        val handler = Handler(checkNotNull(Looper.myLooper()))
        val request = ++generation
        resolveJob = scope.launch(Dispatchers.IO) {
            try {
                val urls = withTimeoutOrNull(12_000L) { resolveUrls() }
                    ?: throw IOException("No se pudo resolver el video ${item.mediaId}")
                handler.post {
                    if (request != generation) return@post
                    val sources = urls.map { url ->
                        factory.createMediaSource(item.buildUpon().setUri(url).build())
                    }
                    val source = if (sources.size == 1) sources.single() else MergingMediaSource(*sources.toTypedArray())
                    child = source
                    prepareChildSource(Unit, source)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handler.post {
                    if (request == generation) failure = IOException("No se pudo cargar el video ${item.mediaId}", e)
                }
            }
        }
    }

    private suspend fun resolveUrls(): List<String>? {
        val id = item.mediaId
        val local = DownloadsStore.getDownloads(context).first().firstOrNull { it.videoId == id && it.isVideo }
            ?.let { File(it.localPath) }?.takeIf { it.isFile }
        if (local != null) return listOf(Uri.fromFile(local).toString())

        val height = item.localConfiguration?.uri?.getQueryParameter("height")?.toIntOrNull()
            ?: AppSettings.maxVideoHeight.takeIf { it > 0 } ?: 720
        val sources = YTMusicApi.getVideoSources(id, height)
        val video = sources?.videoOnlyUrl
        val audio = sources?.audioUrl
        val progressive = sources?.progressiveUrl
        return when {
            video != null && audio != null -> listOf(video, audio)
            progressive != null -> listOf(progressive)
            else -> null
        }
    }

    override fun onChildSourceInfoRefreshed(id: Unit, mediaSource: MediaSource, timeline: Timeline) {
        refreshSourceInfo(object : ForwardingTimeline(timeline) {
            override fun getWindow(
                windowIndex: Int,
                window: Timeline.Window,
                defaultPositionProjectionUs: Long
            ): Timeline.Window = super.getWindow(windowIndex, window, defaultPositionProjectionUs).apply {
                mediaItem = item
            }
        })
    }

    override fun maybeThrowSourceInfoRefreshError() {
        failure?.let { throw it }
        super.maybeThrowSourceInfoRefreshError()
    }

    override fun createPeriod(id: MediaSource.MediaPeriodId, allocator: Allocator, startPositionUs: Long): MediaPeriod =
        checkNotNull(child).createPeriod(id, allocator, startPositionUs)

    override fun releasePeriod(mediaPeriod: MediaPeriod) {
        checkNotNull(child).releasePeriod(mediaPeriod)
    }

    override fun releaseSourceInternal() {
        generation++
        resolveJob?.cancel()
        resolveJob = null
        super.releaseSourceInternal()
        child = null
        failure = null
    }
}
