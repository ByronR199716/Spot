package com.marco.nuvox.player

import android.content.Intent
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService

/**
 * Configuración de ExoPlayer amigable con la batería para audio continuo.
 *
 * @OptIn(UnstableApi::class): DefaultLoadControl, setBufferDurationsMs, setPrioritizeTimeOverSizeThresholds
 * y ExoPlayer.Builder.setLoadControl están marcadas @UnstableApi en Media3. Es solo un reconocimiento
 * al compilador (la API puede cambiar entre versiones de Media3); no altera el comportamiento.
 *
 * ⚠️ Este servicio NO incluye la resolución de URIs "nuvox://" (ResolvingDataSource) que usa tu
 * PlaybackQueue. Si tu servicio real ya existe con otro nombre, no registres este en el manifest:
 * copiá los bloques marcados con 🔋 dentro del servicio real.
 *
 * Manifest requerido:
 *   <uses-permission android:name="android.permission.WAKE_LOCK" />
 *   <uses-permission android:name="android.permission.FOREGROUND_SERVICE" />
 *   <uses-permission android:name="android.permission.FOREGROUND_SERVICE_MEDIA_PLAYBACK" />
 *   <service android:name=".player.PlayerService"
 *            android:foregroundServiceType="mediaPlayback" android:exported="true">
 *       <intent-filter><action android:name="androidx.media3.session.MediaSessionService" /></intent-filter>
 *   </service>
 */
@UnstableApi
class PlayerService : MediaSessionService() {

    private var mediaSession: MediaSession? = null

    override fun onCreate() {
        super.onCreate()

        // 🔋 Buffer en ráfagas: con max > min, ExoPlayer descarga hasta llenar 120 s y luego deja
        // la radio inactiva ~90 s. Con min == max descargaría trocitos constantemente y mantendría
        // el módem de datos despierto. Para audio son ~2 MB, irrelevante en memoria.
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                /* minBufferMs = */ 30_000,
                /* maxBufferMs = */ 120_000,
                /* bufferForPlaybackMs = */ 2_500,
                /* bufferForPlaybackAfterRebufferMs = */ 5_000
            )
            .setPrioritizeTimeOverSizeThresholds(true)
            .build()

        val player = ExoPlayer.Builder(this)
            .setLoadControl(loadControl)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .setUsage(C.USAGE_MEDIA)
                    .build(),
                /* handleAudioFocus = */ true
            )
            // 🔋 Pausa al desconectar auriculares.
            .setHandleAudioBecomingNoisy(true)
            // 🔋 WakeLock + WifiLock SOLO mientras reproduce (ExoPlayer los suelta al pausar).
            // NETWORK porque Nuvox hace streaming; con solo descargas alcanza WAKE_MODE_LOCAL.
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()

        mediaSession = MediaSession.Builder(this, player).build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    // 🔋 Si el usuario saca la app de recientes y no hay nada sonando, el servicio se detiene.
    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = mediaSession?.player
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        mediaSession?.run {
            player.release()
            release()
        }
        mediaSession = null
        super.onDestroy()
    }
}