package com.marco.nuvox.player

import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import com.marco.nuvox.data.AppSettings
import com.marco.nuvox.data.DownloadsStore
import com.marco.nuvox.data.QueueStore
import com.marco.nuvox.data.RecentSong
import com.marco.nuvox.data.RecentsStore
import com.marco.nuvox.data.SearchResult
import com.marco.nuvox.data.YTMusicApi
import com.marco.nuvox.ui.NuvoxWidgetProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

object PlaybackQueue {

    const val NUVOX_URI_SCHEME = "nuvox"
    private const val NUVOX_URI_AUTHORITY = "resolve"

    private const val EXTRA_DURATION = "nuvox.duration"
    private const val EXTRA_DURATION_TEXT = "nuvox.durationText"
    private const val EXTRA_PUBLISHED_TIME = "nuvox.publishedTime"
    private const val EXTRA_VIEWS = "nuvox.views"

    private const val AUDIO_RESOLUTION_TIMEOUT_MS = 12_000L
    private const val RESTORE_WAIT_MS = 5_000L

    // Las URLs de YouTube viven horas; 20 min es conservador. Cada open() del DataSource de ExoPlayer
    // (seek, reconexión, recarga tras pausa de buffer) pasa por resolveStreamUri: sin caché eso era
    // una llamada de red + descifrado por cada apertura.
    private const val STREAM_URL_TTL_MS = 20 * 60_000L
    private const val STREAM_URL_CACHE_MAX = 50
    private class CachedStreamUrl(val url: String, val expiresAtElapsed: Long)
    private val streamUrlCache = ConcurrentHashMap<String, CachedStreamUrl>()

    private val _queue = MutableStateFlow<List<SearchResult>>(emptyList())
    val queueFlow: StateFlow<List<SearchResult>> = _queue.asStateFlow()

    private val _currentIndex = MutableStateFlow(-1)
    val currentIndexFlow: StateFlow<Int> = _currentIndex.asStateFlow()

    private val _shuffleEnabled = MutableStateFlow(false)
    val shuffleEnabledFlow: StateFlow<Boolean> = _shuffleEnabled.asStateFlow()

    private val _repeatMode = MutableStateFlow(RepeatMode.OFF)
    val repeatModeFlow: StateFlow<RepeatMode> = _repeatMode.asStateFlow()

    private val _autoplayEnabled = MutableStateFlow(true)
    val autoplayEnabledFlow: StateFlow<Boolean> = _autoplayEnabled.asStateFlow()

    fun setAutoplayEnabled(enabled: Boolean) {
        _autoplayEnabled.value = enabled
    }

    private val _isPlaying = MutableStateFlow(false)
    val isPlayingFlow: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private var appContext: Context? = null

    private var attachedPlayer: Player? = null
    private var attachedListener: Player.Listener? = null
    private var pendingLoadingListener: Player.Listener? = null

    private val queueMutationLock = Any()
    private val restoreDone = CompletableDeferred<Unit>()

    private lateinit var persistence: QueuePersistenceManager
    private lateinit var errorPolicy: SkipBrokenItemPolicy

    private val persistenceScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val internalScope = CoroutineScope(Dispatchers.Main.immediate + SupervisorJob())

    private var lastNotifiedMediaId: String? = null

    @Suppress("UNUSED_PARAMETER")
    fun init(
        context: Context,
        persistence: QueuePersistenceManager = QueuePersistenceManager(context.applicationContext, persistenceScope),
        smartRadio: SmartRadioProvider = SmartRadioProvider(),
        errorPolicy: SkipBrokenItemPolicy = SkipBrokenItemPolicy()
    ) {
        appContext = context.applicationContext
        this.persistence = persistence
        this.errorPolicy = errorPolicy
        restoreQueueFromDisk()
    }

    private var restoreStarted = false

    private fun restoreQueueFromDisk() {
        val ctx = appContext ?: return
        if (restoreStarted) return
        restoreStarted = true
        persistenceScope.launch {
            try {
                val restored = QueueStore.restore(ctx) ?: return@launch
                if (restored.queue.isEmpty()) return@launch

                val originalCurrentSong = restored.queue.getOrNull(restored.currentIndex)
                val dedupedQueue = restored.queue.distinctBy { it.videoId }
                val hadDuplicates = dedupedQueue.size != restored.queue.size

                val newCurrentIndex = if (originalCurrentSong != null) {
                    dedupedQueue.indexOfFirst { it.videoId == originalCurrentSong.videoId }
                        .takeIf { it >= 0 } ?: 0
                } else {
                    restored.currentIndex
                }

                synchronized(queueMutationLock) {
                    _queue.value = dedupedQueue
                    _currentIndex.value = newCurrentIndex.coerceIn(-1, dedupedQueue.size - 1)
                    _shuffleEnabled.value = restored.shuffleEnabled
                    _repeatMode.value = restored.repeatMode
                }

                if (hadDuplicates) {
                    requestPersist()
                }

                withContext(Dispatchers.Main) {
                    val player = attachedPlayer
                    if (player != null && player.mediaItemCount == 0) {
                        pushQueueStateIntoPlayer(player)
                    }
                    syncWidgetIfChanged()
                }
            } catch (e: Exception) {
                android.util.Log.e("NuvoxPlayback", "No se pudo restaurar la cola desde disco: ${e.message}")
            } finally {
                restoreDone.complete(Unit)
            }
        }
    }

    suspend fun attachAndRestore(player: Player): Boolean {
        withTimeoutOrNull(RESTORE_WAIT_MS) { restoreDone.await() }
        ensureBound(player)
        syncWidgetIfChanged()
        return _queue.value.isNotEmpty() || player.mediaItemCount > 0
    }

    private fun requestPersist() {
        if (!::persistence.isInitialized) return
        persistence.requestSave(
            queue = _queue.value,
            currentIndex = _currentIndex.value,
            shuffleEnabled = _shuffleEnabled.value,
            repeatMode = _repeatMode.value
        )
    }

    private data class WidgetSnapshot(
        val title: String,
        val artist: String,
        val thumbnail: String,
        val isPlaying: Boolean
    )
    private var lastWidgetSnapshot: WidgetSnapshot? = null

    /**
     * Fuerza la actualización del Widget (para llamadores externos, p. ej. NuvoxWidgetProvider.onUpdate).
     */
    fun syncWidgetNow() = pushWidget(force = true)

    /**
     * Uso interno. Un cambio de canción dispara onTimelineChanged + onMediaItemTransition +
     * onPlaybackStateChanged + onIsPlayingChanged casi juntos; antes eso eran 4-6 actualizaciones
     * idénticas del widget (con su carátula). Ahora solo se empuja si algo visible cambió.
     */
    private fun syncWidgetIfChanged() = pushWidget(force = false)

    private fun pushWidget(force: Boolean) {
        val ctx = appContext ?: return
        val currentSong = _queue.value.getOrNull(_currentIndex.value)
            ?: attachedPlayer?.currentMediaItem?.let { toSearchResult(it) }
            ?: return

        val playing = attachedPlayer?.isPlaying ?: _isPlaying.value
        val snapshot = WidgetSnapshot(currentSong.title, currentSong.artist, currentSong.thumbnail, playing)
        if (!force && snapshot == lastWidgetSnapshot) return
        lastWidgetSnapshot = snapshot

        NuvoxWidgetProvider.pushUpdate(
            context = ctx,
            title = currentSong.title,
            artist = currentSong.artist,
            thumbnail = currentSong.thumbnail,
            isPlaying = playing
        )
    }

    /**
     * Controles directos invocados desde NuvoxWidgetProvider para respuesta instantánea en 2do plano.
     */
    fun togglePlayPauseFromWidget(context: Context): Boolean {
        if (appContext == null) init(context)
        val player = attachedPlayer ?: return false
        internalScope.launch {
            if (player.mediaItemCount == 0 && _queue.value.isNotEmpty()) {
                pushQueueStateIntoPlayer(player)
            }
            if (player.isPlaying) {
                player.pause()
            } else {
                if (player.playbackState == Player.STATE_IDLE) {
                    player.prepare()
                }
                player.play()
            }
            _isPlaying.value = player.isPlaying
            syncWidgetIfChanged()
        }
        return true
    }

    fun skipToNextFromWidget(context: Context): Boolean {
        if (appContext == null) init(context)
        val player = attachedPlayer ?: return false
        internalScope.launch {
            if (player.mediaItemCount == 0 && _queue.value.isNotEmpty()) {
                pushQueueStateIntoPlayer(player)
            }
            if (player.hasNextMediaItem()) {
                player.seekToNextMediaItem()
                player.play()
            } else if (_queue.value.isNotEmpty()) {
                player.seekTo(0, 0L)
                player.play()
            }
            syncQueueStateFromPlayer(player)
            syncWidgetIfChanged()
        }
        return true
    }

    fun skipToPreviousFromWidget(context: Context): Boolean {
        if (appContext == null) init(context)
        val player = attachedPlayer ?: return false
        internalScope.launch {
            if (player.mediaItemCount == 0 && _queue.value.isNotEmpty()) {
                pushQueueStateIntoPlayer(player)
            }
            if (player.hasPreviousMediaItem()) {
                player.seekToPreviousMediaItem()
                player.play()
            } else {
                player.seekTo(0L)
                player.play()
            }
            syncQueueStateFromPlayer(player)
            syncWidgetIfChanged()
        }
        return true
    }

    private fun ensureBound(player: Player) {
        if (attachedPlayer === player && attachedListener != null) return

        attachedPlayer?.let { old -> attachedListener?.let(old::removeListener) }

        val listener = object : Player.Listener {
            override fun onTimelineChanged(timeline: androidx.media3.common.Timeline, reason: Int) {
                syncQueueStateFromPlayer(player)
                syncWidgetIfChanged()
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                syncQueueStateFromPlayer(player)
                if (mediaItem != null && mediaItem.mediaId != lastNotifiedMediaId) {
                    lastNotifiedMediaId = mediaItem.mediaId
                    onSongBecameCurrent(toSearchResult(mediaItem), internalScope)
                }
                syncWidgetIfChanged()
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                _isPlaying.value = isPlaying
                syncWidgetIfChanged()
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_READY) {
                    errorPolicy.onPlaybackReady()
                }
                syncWidgetIfChanged()
            }

            override fun onPlayerError(error: PlaybackException) {
                val failedIndex = player.currentMediaItemIndex
                android.util.Log.e(
                    "NuvoxPlayback",
                    "Error de reproducción en index=$failedIndex: ${error.errorCodeName} ${error.message}"
                )
                player.currentMediaItem?.mediaId?.let { streamUrlCache.remove(it) }
                errorPolicy.onError(player, failedIndex, error)
            }
        }
        player.addListener(listener)
        attachedListener = listener
        attachedPlayer = player
        _isPlaying.value = player.isPlaying

        player.shuffleModeEnabled = _shuffleEnabled.value
        player.repeatMode = toExoRepeatMode(_repeatMode.value)

        if (player.mediaItemCount == 0 && _queue.value.isNotEmpty()) {
            pushQueueStateIntoPlayer(player)
        } else if (player.mediaItemCount > 0) {
            syncQueueStateFromPlayer(player)
        }
        syncWidgetIfChanged()
    }

    private fun pushQueueStateIntoPlayer(player: Player) {
        val songs = _queue.value
        if (songs.isEmpty()) return
        val items = songs.map { buildMediaItem(it) }
        val startIndex = _currentIndex.value.coerceIn(0, items.size - 1)
        player.setMediaItems(items, startIndex, 0L)
        player.prepare()
    }

    private fun syncQueueStateFromPlayer(player: Player) {
        val count = player.mediaItemCount
        if (count == 0) return
        val songs = (0 until count).map { toSearchResult(player.getMediaItemAt(it)) }
        val index = player.currentMediaItemIndex.coerceIn(0, songs.size - 1)
        var changed = false
        synchronized(queueMutationLock) {
            if (songs != _queue.value) { _queue.value = songs; changed = true }
            if (index != _currentIndex.value) { _currentIndex.value = index; changed = true }
        }
        // Antes se escribía a disco en cada evento del player aunque no hubiera cambios.
        if (changed) requestPersist()
    }

    private fun toExoRepeatMode(mode: RepeatMode): Int = when (mode) {
        RepeatMode.OFF -> Player.REPEAT_MODE_OFF
        RepeatMode.REPEAT_QUEUE -> Player.REPEAT_MODE_ALL
        RepeatMode.REPEAT_ONE -> Player.REPEAT_MODE_ONE
    }

    fun hasNext(): Boolean {
        attachedPlayer?.let { return it.hasNextMediaItem() }
        return computeNextIndexFallback() != null
    }

    fun hasPrevious(): Boolean {
        attachedPlayer?.let { return it.hasPreviousMediaItem() }
        return _currentIndex.value in _queue.value.indices && _currentIndex.value - 1 >= 0
    }

    private fun computeNextIndexFallback(): Int? {
        val queue = _queue.value
        if (queue.isEmpty()) return null
        val next = _currentIndex.value + 1
        return when {
            next < queue.size -> next
            _repeatMode.value == RepeatMode.REPEAT_QUEUE -> 0
            else -> null
        }
    }

    fun playFrom(songs: List<SearchResult>, startIndex: Int, player: Player, scope: CoroutineScope, onLoadingChange: (Boolean) -> Unit = {}) {
        ensureBound(player)
        synchronized(queueMutationLock) {
            _queue.value = songs
            _currentIndex.value = startIndex.coerceIn(0, songs.size - 1)
        }
        requestPersist()

        val items = songs.map { buildMediaItem(it) }
        watchLoading(player, onLoadingChange)
        player.setMediaItems(items, _currentIndex.value, 0L)
        player.prepare()
        player.play()
        syncWidgetIfChanged()
    }

    fun playNext(player: Player, scope: CoroutineScope, onLoadingChange: (Boolean) -> Unit = {}) {
        ensureBound(player)
        if (!player.hasNextMediaItem()) return
        watchLoading(player, onLoadingChange)
        player.seekToNextMediaItem()
        player.play()
        syncWidgetIfChanged()
    }

    fun playPrevious(player: Player, scope: CoroutineScope, onLoadingChange: (Boolean) -> Unit = {}) {
        ensureBound(player)
        if (!player.hasPreviousMediaItem()) return
        watchLoading(player, onLoadingChange)
        player.seekToPreviousMediaItem()
        player.play()
        syncWidgetIfChanged()
    }

    fun playAt(index: Int, player: Player, scope: CoroutineScope, onLoadingChange: (Boolean) -> Unit = {}) {
        ensureBound(player)
        if (index !in 0 until player.mediaItemCount) return
        watchLoading(player, onLoadingChange)
        player.seekTo(index, 0L)
        player.play()
        syncWidgetIfChanged()
    }

    private fun watchLoading(player: Player, onLoadingChange: (Boolean) -> Unit) {
        pendingLoadingListener?.let(player::removeListener)
        onLoadingChange(true)
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_READY || playbackState == Player.STATE_IDLE) {
                    onLoadingChange(false)
                    player.removeListener(this)
                    if (pendingLoadingListener === this) pendingLoadingListener = null
                }
            }
            override fun onPlayerError(error: PlaybackException) {
                onLoadingChange(false)
                player.removeListener(this)
                if (pendingLoadingListener === this) pendingLoadingListener = null
            }
        }
        pendingLoadingListener = listener
        player.addListener(listener)
    }

    fun toggleShuffle() {
        synchronized(queueMutationLock) {
            _shuffleEnabled.value = !_shuffleEnabled.value
            attachedPlayer?.shuffleModeEnabled = _shuffleEnabled.value
        }
        requestPersist()
    }

    fun cycleRepeatMode() {
        synchronized(queueMutationLock) {
            _repeatMode.value = when (_repeatMode.value) {
                RepeatMode.OFF -> RepeatMode.REPEAT_QUEUE
                RepeatMode.REPEAT_QUEUE -> RepeatMode.REPEAT_ONE
                RepeatMode.REPEAT_ONE -> RepeatMode.OFF
            }
            attachedPlayer?.repeatMode = toExoRepeatMode(_repeatMode.value)
        }
        requestPersist()
    }

    fun moveItem(from: Int, to: Int) {
        synchronized(queueMutationLock) {
            val player = attachedPlayer ?: return
            if (from !in 0 until player.mediaItemCount || to !in 0 until player.mediaItemCount || from == to) return
            player.moveMediaItem(from, to)
        }
    }

    fun removeAt(index: Int) {
        synchronized(queueMutationLock) {
            val player = attachedPlayer ?: return
            if (index !in 0 until player.mediaItemCount || index == player.currentMediaItemIndex) return
            player.removeMediaItem(index)
        }
    }

    fun insertNext(song: SearchResult): Boolean {
        synchronized(queueMutationLock) {
            val player = attachedPlayer
            val list = _queue.value
            if (list.any { it.videoId == song.videoId }) {
                return false
            }
            if (player == null) {
                val current = _currentIndex.value
                val mutableList = list.toMutableList()
                val insertAt = if (current in mutableList.indices) current + 1 else mutableList.size
                mutableList.add(insertAt, song)
                _queue.value = mutableList
                requestPersist()
                return true
            }
            val insertAt = (player.currentMediaItemIndex + 1).coerceIn(0, player.mediaItemCount)
            player.addMediaItem(insertAt, buildMediaItem(song))
            return true
        }
    }

    fun appendToQueue(song: SearchResult): Boolean {
        synchronized(queueMutationLock) {
            val player = attachedPlayer
            val list = _queue.value
            if (list.any { it.videoId == song.videoId }) {
                return false
            }
            if (player == null) {
                _queue.value = list + song
                requestPersist()
                return true
            }
            player.addMediaItem(buildMediaItem(song))
            return true
        }
    }

    fun clearQueue() {
        synchronized(queueMutationLock) {
            val player = attachedPlayer ?: run {
                val current = _queue.value.getOrNull(_currentIndex.value)
                _queue.value = if (current != null) listOf(current) else emptyList()
                _currentIndex.value = if (current != null) 0 else -1
                requestPersist()
                return
            }
            val current = player.currentMediaItemIndex
            if (current < 0) return
            if (current + 1 < player.mediaItemCount) {
                player.removeMediaItems(current + 1, player.mediaItemCount)
            }
            if (current > 0) {
                player.removeMediaItems(0, current)
            }
        }
    }

    /**
     * Inicia un Mix/Radio oficial RDAMVM usando YTMusicApi.generatePlaylistFromSong
     * con respaldo en SimilarSongsEngine. Si la canción semilla ya está sonando,
     * no la reinicia desde 0:00: limpia el resto de la cola y agrega el mix detrás.
     */
    fun startMix(song: SearchResult, scope: CoroutineScope) {
        val player = attachedPlayer
        if (player != null) {
            val currentMediaId = player.currentMediaItem?.mediaId
            if (currentMediaId != song.videoId) {
                playFrom(listOf(song), 0, player, scope)
            } else {
                clearQueue()
            }
        } else {
            synchronized(queueMutationLock) {
                _queue.value = listOf(song)
                _currentIndex.value = 0
            }
            requestPersist()
        }
        fetchAndAppendSmartRadio(song, scope)
    }

    fun pausePlayback() {
        attachedPlayer?.pause()
        syncWidgetIfChanged()
    }

    private fun buildMediaItem(song: SearchResult): MediaItem {
        val metadata = MediaMetadata.Builder()
            .setTitle(song.title)
            .setArtist(song.artist)
            .setArtworkUri(song.thumbnail.toUri())
            .setExtras(Bundle().apply {
                putInt(EXTRA_DURATION, song.duration)
                putString(EXTRA_DURATION_TEXT, song.durationText)
                putString(EXTRA_PUBLISHED_TIME, song.publishedTime)
                putString(EXTRA_VIEWS, song.views)
            })
            .build()

        return MediaItem.Builder()
            .setMediaId(song.videoId)
            .setUri(resolvableUri(song.videoId))
            .setMediaMetadata(metadata)
            .build()
    }

    private fun toSearchResult(item: MediaItem): SearchResult {
        val md = item.mediaMetadata
        val extras = md.extras
        return SearchResult(
            videoId = item.mediaId,
            title = md.title?.toString() ?: "",
            artist = md.artist?.toString() ?: "",
            thumbnail = md.artworkUri?.toString() ?: "",
            duration = extras?.getInt(EXTRA_DURATION) ?: 0,
            durationText = extras?.getString(EXTRA_DURATION_TEXT) ?: "",
            publishedTime = extras?.getString(EXTRA_PUBLISHED_TIME) ?: "",
            views = extras?.getString(EXTRA_VIEWS) ?: ""
        )
    }

    private fun resolvableUri(videoId: String): Uri =
        Uri.Builder().scheme(NUVOX_URI_SCHEME).authority(NUVOX_URI_AUTHORITY).appendPath(videoId).build()

    internal fun resolveStreamUri(videoId: String): Uri {
        val ctx = appContext ?: throw IOException("PlaybackQueue no inicializado (falta llamar a init())")
        val resolved = runBlocking(Dispatchers.IO) {
            withTimeoutOrNull(AUDIO_RESOLUTION_TIMEOUT_MS) { resolveAudioUrl(ctx, videoId) }
        } ?: throw IOException("No se pudo resolver audio para videoId=$videoId (timeout o sin resultado)")
        return Uri.parse(resolved)
    }

    private suspend fun resolveAudioUrl(ctx: Context, videoId: String): String? {
        val downloads = DownloadsStore.getDownloads(ctx).first()
        val downloadedSong = downloads.find { it.videoId == videoId }

        if (downloadedSong != null) {
            val localFile = File(downloadedSong.localPath)
            if (localFile.exists()) {
                return Uri.fromFile(localFile).toString()
            } else {
                DownloadsStore.removeDownload(ctx, videoId)
            }
        }

        streamUrlCache[videoId]
            ?.takeIf { it.expiresAtElapsed > SystemClock.elapsedRealtime() }
            ?.let { return it.url }

        val fresh = YTMusicApi.getAudioUrl(videoId)
        fresh?.let {
            if (streamUrlCache.size >= STREAM_URL_CACHE_MAX) streamUrlCache.clear()
            streamUrlCache[videoId] = CachedStreamUrl(it, SystemClock.elapsedRealtime() + STREAM_URL_TTL_MS)
        }
        return fresh
    }

    private fun onSongBecameCurrent(song: SearchResult, scope: CoroutineScope) {
        val ctx = appContext ?: return
        android.util.Log.d("NuvoxPlayback", "Ahora sonando: \"${song.title}\" (index=${_currentIndex.value})")

        syncWidgetIfChanged()

        if (!AppSettings.incognitoMode) {
            scope.launch(Dispatchers.IO) {
                RecentsStore.addRecent(
                    ctx,
                    RecentSong(song.videoId, song.title, song.artist, song.thumbnail, System.currentTimeMillis())
                )
            }
        }

        if (_autoplayEnabled.value && _currentIndex.value >= _queue.value.size - 2) {
            fetchAndAppendSmartRadio(song, scope)
        }
    }

    private var smartRadioJob: Job? = null

    private fun fetchAndAppendSmartRadio(seed: SearchResult, scope: CoroutineScope) {
        val ctx = appContext ?: return
        smartRadioJob?.cancel()
        smartRadioJob = scope.launch {
            try {
                val currentQueue = _queue.value
                val existingIds = currentQueue.map { it.videoId }.toSet()
                val existingTitles = currentQueue.map { it.title.trim().lowercase() }.toSet()

                val generated = withContext(Dispatchers.IO) {
                    val radioMix = YTMusicApi.generatePlaylistFromSong(seed, targetSize = 22)
                    if (radioMix.size > 1) {
                        radioMix.drop(1)
                    } else {
                        SimilarSongsEngine.generate(ctx, seed)
                    }
                }

                val toAppend = generated.filter {
                    it.videoId !in existingIds && it.title.trim().lowercase() !in existingTitles
                }
                if (toAppend.isEmpty()) return@launch

                synchronized(queueMutationLock) {
                    val player = attachedPlayer
                    if (player != null) {
                        // Una sola mutación de timeline (antes ~22, cada una con resync de cola,
                        // escritura a disco y push al widget) y chequeo de duplicados O(N) en vez de O(N²).
                        val present = HashSet<String>(player.mediaItemCount * 2)
                        for (i in 0 until player.mediaItemCount) present.add(player.getMediaItemAt(i).mediaId)
                        val newItems = toAppend.filter { present.add(it.videoId) }.map { buildMediaItem(it) }
                        if (newItems.isNotEmpty()) player.addMediaItems(newItems)
                    } else {
                        _queue.value = currentQueue + toAppend
                        requestPersist()
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.e("NuvoxSmartRadio", "Fallo generando radio inteligente: ${e.message}", e)
            }
        }
    }
}