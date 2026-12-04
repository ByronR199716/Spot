package ec.spotmusic.access

import android.content.Context
import androidx.media3.common.Player
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Detiene la reproducción cuando el acceso termina, aunque la app esté cerrada.
 *
 * Se engancha al reproductor del servicio de música (que sigue vivo con la notificación):
 * revisa el acceso cada vez que empieza a sonar algo y cada minuto mientras suena. Si el
 * código venció o fue desactivado, para, vacía la cola y la notificación desaparece.
 * Sin internet se respetan las horas de gracia, como siempre.
 *
 * [scope] debe correr en el hilo principal (el reproductor solo se toca desde ahí).
 */
object AccessPlaybackGuard {
    private const val CHECK_EVERY_MS = 60_000L

    fun attach(context: Context, player: Player, scope: CoroutineScope): Job {
        val controller = AccessRuntime.controller(context)

        suspend fun checkAndStop() {
            runCatching { controller.check() }
            if (controller.state.value is AccessState.Locked && player.mediaItemCount > 0) {
                runCatching {
                    player.stop()
                    player.clearMediaItems()
                }
            }
        }

        player.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (isPlaying) scope.launch { checkAndStop() }
            }
        })

        return scope.launch {
            while (isActive) {
                delay(CHECK_EVERY_MS)
                if (player.isPlaying) checkAndStop()
            }
        }
    }
}
