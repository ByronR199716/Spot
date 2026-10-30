package com.marco.nuvox.ui

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.AudioManager
import android.os.Build
import android.view.KeyEvent
import android.widget.RemoteViews
import com.marco.nuvox.MainActivity
import com.marco.nuvox.R
import com.marco.nuvox.data.FavoriteSong
import com.marco.nuvox.data.FavoritesStore
import com.marco.nuvox.player.PlaybackQueue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.net.HttpURLConnection
import java.net.URL

class NuvoxWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        val currentInQueue = PlaybackQueue.queueFlow.value.getOrNull(PlaybackQueue.currentIndexFlow.value)
        if (currentInQueue != null) {
            pushUpdate(
                context = context,
                title = currentInQueue.title,
                artist = currentInQueue.artist,
                thumbnail = currentInQueue.thumbnail,
                isPlaying = PlaybackQueue.isPlayingFlow.value
            )
            return
        }

        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val title = prefs.getString(KEY_TITLE, "Nuvox Music") ?: "Nuvox Music"
        val artist = prefs.getString(KEY_ARTIST, "Tocá para escuchar música") ?: "Tocá para escuchar música"
        val thumb = prefs.getString(KEY_THUMB, "") ?: ""
        val isPlaying = prefs.getBoolean(KEY_PLAYING, false)

        updateAllWidgets(context, title, artist, thumb, isPlaying)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        val appCtx = context.applicationContext
        when (intent.action) {
            ACTION_PLAY_PAUSE -> {
                val handledDirectly = PlaybackQueue.togglePlayPauseFromWidget(appCtx)
                if (!handledDirectly) {
                    wakeUpPlaybackServiceIfNeeded(appCtx, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
                    dispatchMediaKey(appCtx, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
                    val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    val nextPlaying = !prefs.getBoolean(KEY_PLAYING, false)
                    prefs.edit().putBoolean(KEY_PLAYING, nextPlaying).apply()
                    updateAllWidgets(
                        context = appCtx,
                        title = prefs.getString(KEY_TITLE, "Nuvox Music") ?: "Nuvox Music",
                        artist = prefs.getString(KEY_ARTIST, "Reproduciendo en Nuvox") ?: "",
                        thumbnail = prefs.getString(KEY_THUMB, "") ?: "",
                        isPlaying = nextPlaying
                    )
                }
            }

            ACTION_NEXT -> {
                val handledDirectly = PlaybackQueue.skipToNextFromWidget(appCtx)
                if (!handledDirectly) {
                    wakeUpPlaybackServiceIfNeeded(appCtx, KeyEvent.KEYCODE_MEDIA_NEXT)
                    dispatchMediaKey(appCtx, KeyEvent.KEYCODE_MEDIA_NEXT)
                }
            }

            ACTION_PREV -> {
                val handledDirectly = PlaybackQueue.skipToPreviousFromWidget(appCtx)
                if (!handledDirectly) {
                    wakeUpPlaybackServiceIfNeeded(appCtx, KeyEvent.KEYCODE_MEDIA_PREVIOUS)
                    dispatchMediaKey(appCtx, KeyEvent.KEYCODE_MEDIA_PREVIOUS)
                }
            }

            ACTION_FAVORITE -> {
                val currentSong = PlaybackQueue.queueFlow.value.getOrNull(PlaybackQueue.currentIndexFlow.value)
                if (currentSong != null) {
                    widgetScope.launch {
                        FavoritesStore.toggleFavorite(
                            appCtx,
                            FavoriteSong(
                                videoId = currentSong.videoId,
                                title = currentSong.title,
                                artist = currentSong.artist,
                                thumbnail = currentSong.thumbnail,
                                addedAt = System.currentTimeMillis()
                            )
                        )
                        val isNowFav = FavoritesStore.getFavorites(appCtx).first().any { it.videoId == currentSong.videoId }
                        appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                            .edit()
                            .putBoolean(KEY_FAV, isNowFav)
                            .apply()
                        updateAllWidgets(
                            context = appCtx,
                            title = currentSong.title,
                            artist = currentSong.artist,
                            thumbnail = currentSong.thumbnail,
                            isPlaying = PlaybackQueue.isPlayingFlow.value
                        )
                    }
                }
            }
        }
    }

    /**
     * Si la app estaba cerrada y ExoPlayer aún no estaba en memoria, busca el MediaSessionService
     * registrado en el paquete y lo despierta con el botón multimedia correspondiente.
     */
    private fun wakeUpPlaybackServiceIfNeeded(context: Context, keyCode: Int) {
        runCatching {
            val pm = context.packageManager
            val mediaSessionIntent = Intent("androidx.media3.session.MediaSessionService").apply {
                setPackage(context.packageName)
            }
            val resolveInfo = pm.queryIntentServices(mediaSessionIntent, PackageManager.MATCH_ALL)
                .firstOrNull()
                ?.serviceInfo

            if (resolveInfo != null) {
                val serviceComponent = ComponentName(resolveInfo.packageName, resolveInfo.name)
                val mediaButtonIntent = Intent(Intent.ACTION_MEDIA_BUTTON).apply {
                    component = serviceComponent
                    putExtra(Intent.EXTRA_KEY_EVENT, KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(mediaButtonIntent)
                } else {
                    context.startService(mediaButtonIntent)
                }
            }
        }
    }

    private fun dispatchMediaKey(context: Context, keyCode: Int) {
        runCatching {
            val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
            val downEvent = KeyEvent(KeyEvent.ACTION_DOWN, keyCode)
            val upEvent = KeyEvent(KeyEvent.ACTION_UP, keyCode)
            audioManager.dispatchMediaKeyEvent(downEvent)
            audioManager.dispatchMediaKeyEvent(upEvent)
        }
    }

    companion object {
        private const val PREFS_NAME = "nuvox_widget_state"
        private const val KEY_TITLE = "title"
        private const val KEY_ARTIST = "artist"
        private const val KEY_THUMB = "thumbnail"
        private const val KEY_PLAYING = "is_playing"

        private const val ACTION_PLAY_PAUSE = "com.marco.nuvox.widget.ACTION_PLAY_PAUSE"
        private const val ACTION_NEXT = "com.marco.nuvox.widget.ACTION_NEXT"
        private const val ACTION_PREV = "com.marco.nuvox.widget.ACTION_PREV"
        private const val ACTION_FAVORITE = "com.marco.nuvox.widget.ACTION_FAVORITE"
        private const val KEY_FAV = "is_favorite"

        private val widgetScope = CoroutineScope(Dispatchers.IO + SupervisorJob())

        @Volatile
        private var cachedThumbUrl: String = ""

        @Volatile
        private var cachedBitmap: Bitmap? = null

        fun pushUpdate(
            context: Context,
            title: String,
            artist: String,
            thumbnail: String,
            isPlaying: Boolean
        ) {
            val appCtx = context.applicationContext
            appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
                .putString(KEY_TITLE, title)
                .putString(KEY_ARTIST, artist)
                .putString(KEY_THUMB, thumbnail)
                .putBoolean(KEY_PLAYING, isPlaying)
                .apply()

            updateAllWidgets(appCtx, title, artist, thumbnail, isPlaying)
        }

        private fun updateAllWidgets(
            context: Context,
            title: String,
            artist: String,
            thumbnail: String,
            isPlaying: Boolean
        ) {
            val manager = AppWidgetManager.getInstance(context)
            val component = ComponentName(context, NuvoxWidgetProvider::class.java)
            val ids = manager.getAppWidgetIds(component)
            if (ids.isEmpty()) return

            // Si la portada ya está en caché en memoria, actualizamos de inmediato sin parpadeos
            val immediateBmp = if (thumbnail.isNotBlank() && thumbnail == cachedThumbUrl) {
                cachedBitmap
            } else null

            if (immediateBmp != null || thumbnail.isBlank()) {
                renderWidgets(context, manager, ids, title, artist, immediateBmp, isPlaying)
                return
            }

            // Primero pintamos texto y estado Play/Pausa al instante con la carátula previa
            renderWidgets(context, manager, ids, title, artist, cachedBitmap, isPlaying)

            // Y descargamos la nueva carátula en segundo plano
            widgetScope.launch {
                val bmp = runCatching {
                    val conn = (URL(thumbnail).openConnection() as HttpURLConnection).apply {
                        connectTimeout = 5000
                        readTimeout = 5000
                        setRequestProperty("User-Agent", "Mozilla/5.0")
                    }
                    if (conn.responseCode in 200..299) {
                        val bytes = conn.inputStream.use { it.readBytes() }
                        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                    } else null
                }.getOrNull()

                if (bmp != null) {
                    cachedThumbUrl = thumbnail
                    cachedBitmap = bmp
                }

                renderWidgets(context, manager, ids, title, artist, bmp ?: cachedBitmap, isPlaying)
            }
        }

        private fun renderWidgets(
            context: Context,
            manager: AppWidgetManager,
            ids: IntArray,
            title: String,
            artist: String,
            bmp: Bitmap?,
            isPlaying: Boolean
        ) {
            ids.forEach { widgetId ->
                val views = RemoteViews(context.packageName, R.layout.nuvox_app_widget)
                views.setTextViewText(R.id.widget_title, title)
                views.setTextViewText(R.id.widget_artist, artist.ifBlank { "Nuvox Music" })
                views.setImageViewResource(
                    R.id.widget_play_pause,
                    if (isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play
                )

                if (bmp != null) {
                    views.setImageViewBitmap(R.id.widget_cover, bmp)
                } else {
                    views.setImageViewResource(R.id.widget_cover, android.R.drawable.ic_lock_silent_mode_off)
                }

                val openAppIntent = Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                }
                val openPending = PendingIntent.getActivity(
                    context,
                    0,
                    openAppIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                views.setOnClickPendingIntent(R.id.widget_root, openPending)

                val isFav = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getBoolean(KEY_FAV, false)
                views.setImageViewResource(
                    R.id.widget_fav,
                    if (isFav) android.R.drawable.btn_star_big_on else android.R.drawable.btn_star_big_off
                )
                views.setOnClickPendingIntent(
                    R.id.widget_fav,
                    buildBroadcastPending(context, ACTION_FAVORITE, 104)
                )
                views.setOnClickPendingIntent(
                    R.id.widget_prev,
                    buildBroadcastPending(context, ACTION_PREV, 101)
                )
                views.setOnClickPendingIntent(
                    R.id.widget_play_pause,
                    buildBroadcastPending(context, ACTION_PLAY_PAUSE, 102)
                )
                views.setOnClickPendingIntent(
                    R.id.widget_next,
                    buildBroadcastPending(context, ACTION_NEXT, 103)
                )

                manager.updateAppWidget(widgetId, views)
            }
        }

        private fun buildBroadcastPending(context: Context, action: String, reqCode: Int): PendingIntent {
            val intent = Intent(context, NuvoxWidgetProvider::class.java).apply {
                this.action = action
            }
            return PendingIntent.getBroadcast(
                context,
                reqCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }
    }
}