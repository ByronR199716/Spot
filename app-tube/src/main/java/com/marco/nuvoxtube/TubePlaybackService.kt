package com.marco.nuvoxtube

import android.app.PendingIntent
import android.content.Intent
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import kotlinx.coroutines.cancel

/** Dueño del reproductor y de la sesión durante toda la reproducción de Tube. */
class TubePlaybackService : MediaSessionService() {
    private lateinit var playback: TubePlayerController
    private var mediaSession: MediaSession? = null
    private val guardScope = kotlinx.coroutines.MainScope()
    private var guardJob: kotlinx.coroutines.Job? = null

    override fun onCreate() {
        super.onCreate()
        playback = TubePlayerController(applicationContext)
        val openTube = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val sessionActivity = PendingIntent.getActivity(
            this, 0, openTube, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        mediaSession = MediaSession.Builder(this, playback.player)
            .setSessionActivity(sessionActivity)
            .build()
        // Para el video/audio cuando el código vence, aunque la app esté cerrada.
        guardJob = ec.spotmusic.access.AccessPlaybackGuard.attach(this, playback.player, guardScope)
        (application as TubeApp).publishPlayback(playback)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    override fun onDestroy() {
        guardJob?.cancel()
        guardScope.cancel()
        (application as TubeApp).publishPlayback(null)
        mediaSession?.release()
        mediaSession = null
        playback.release()
        super.onDestroy()
    }
}
