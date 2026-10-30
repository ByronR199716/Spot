package com.marco.nuvox.player

import android.os.Handler
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import com.marco.nuvox.data.AppSettings

/**
 * Aplica "Omitir silencios" y "Velocidad" a un ExoPlayer y los mantiene
 * actualizados cuando el usuario cambia los ajustes.
 *
 * Devuelve una función para desuscribirse: llamarla cuando se libere el player.
 *
 * Uso en el servicio (después de construir el ExoPlayer):
 *     private var unbindSettings: (() -> Unit)? = null
 *     // onCreate:
 *     AppSettings.init(this)
 *     unbindSettings = bindPlayerSettings(player)
 *     // onDestroy:
 *     unbindSettings?.invoke()
 *
 * Uso en VideoPlayerDialog: igual, con un DisposableEffect:
 *     DisposableEffect(player) {
 *         val unbind = bindPlayerSettings(player)
 *         onDispose { unbind() }
 *     }
 */
@OptIn(UnstableApi::class)
fun bindPlayerSettings(player: ExoPlayer): () -> Unit {
    val handler = Handler(player.applicationLooper)

    fun apply() {
        player.skipSilenceEnabled = AppSettings.skipSilence
        player.setPlaybackSpeed(AppSettings.playbackSpeed)
    }

    apply()
    val remove = AppSettings.addListener { handler.post { apply() } }
    return {
        remove()
        handler.removeCallbacksAndMessages(null)
    }
}