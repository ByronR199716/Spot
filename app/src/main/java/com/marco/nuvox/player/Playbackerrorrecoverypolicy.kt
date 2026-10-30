package com.marco.nuvox.player

import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import com.marco.nuvox.data.YTMusicApi

/**
 * Política de recuperación ante errores de reproducción, separada de
 * PlaybackQueue (SRP: PlaybackQueue ya no decide "qué hacer" ante un error,
 * solo notifica que pasó) y expuesta como interfaz (OCP: se puede cambiar
 * la estrategia — reintentar antes de descartar, backoff exponencial,
 * avisar a analytics, etc. — sin tocar PlaybackQueue ni el binder del
 * Player).
 */
interface PlaybackErrorRecoveryPolicy {
    fun onError(player: Player, failedIndex: Int, error: PlaybackException? = null)
    fun onPlaybackReady()
}

/**
 * Estrategia actual de Nuvox:
 *  1. Si el error es un estado HTTP malo (403, 404, 410...: URL de audio
 *     rechazada), reintenta la MISMA canción hasta maxUrlRetries veces
 *     pidiendo otro stream a YTMusicApi (handoff 59). No se saca de la cola.
 *  2. Si no, o si ya se reintentó, saca la canción rota de la cola y sigue
 *     con la siguiente, hasta un tope de intentos consecutivos.
 */
class SkipBrokenItemPolicy(
    private val maxConsecutiveSkips: Int = 3,
    private val maxUrlRetries: Int = 2
) : PlaybackErrorRecoveryPolicy {
    private var consecutiveErrors = 0
    private val urlRetries = mutableMapOf<String, Int>()

    override fun onPlaybackReady() {
        consecutiveErrors = 0
        urlRetries.clear()
    }

    override fun onError(player: Player, failedIndex: Int, error: PlaybackException?) {
        if (error != null &&
            error.errorCode == PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS &&
            failedIndex in 0 until player.mediaItemCount
        ) {
            val id = player.getMediaItemAt(failedIndex).mediaId
            val intentos = urlRetries[id] ?: 0
            if (id.isNotEmpty() && intentos < maxUrlRetries) {
                urlRetries[id] = intentos + 1
                android.util.Log.w(
                    "NuvoxPlayback",
                    "HTTP rechazado para id=$id: reintento ${intentos + 1}/$maxUrlRetries con otro stream"
                )
                YTMusicApi.reportAudioUrlRejected(id)
                player.prepare()
                return
            }
        }

        consecutiveErrors++
        if (consecutiveErrors > maxConsecutiveSkips) {
            android.util.Log.e(
                "NuvoxPlayback",
                "Se alcanzó el máximo de $maxConsecutiveSkips intentos de auto-skip, se abandona"
            )
            return
        }
        if (player.mediaItemCount <= 1) return
        if (failedIndex !in 0 until player.mediaItemCount) return

        // Si era la canción que sonaba, el Player pasa solo a la que quedó
        // en su lugar tras remover el ítem roto.
        player.removeMediaItem(failedIndex)
        player.prepare()
        player.play()
    }
}