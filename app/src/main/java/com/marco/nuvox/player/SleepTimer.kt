package com.marco.nuvox.player

import android.os.SystemClock
import androidx.media3.common.Player
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Misma API pública que antes (start / cancel / isActive / remainingMillis).
 *
 * Cambio de fondo: el CountDownTimer original despertaba el hilo principal cada 1 s durante TODO
 * el temporizador (3600 veces en una hora) aunque la pantalla estuviera apagada y nadie mirara el valor.
 * Ahora hay dos piezas separadas:
 *  - finishJob: UN solo delay hasta el instante de apagado (no hace nada más hasta entonces).
 *  - tickerJob: actualiza remainingMillis cada 1 s SOLO mientras haya algún colector activo.
 *    Con collectAsStateWithLifecycle, en segundo plano no hay colectores → cero ticks.
 */
object SleepTimer {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var finishJob: Job? = null
    private var tickerJob: Job? = null

    private val _remainingMillis = MutableStateFlow<Long?>(null)
    val remainingMillis: StateFlow<Long?> = _remainingMillis.asStateFlow()

    val isActive: Boolean
        get() = _remainingMillis.value != null

    fun start(minutes: Int, player: Player) {
        cancel()
        val totalMillis = minutes * 60_000L
        val endAt = SystemClock.elapsedRealtime() + totalMillis

        _remainingMillis.value = totalMillis
        startTicker(endAt)

        finishJob = scope.launch {
            // delay() usa uptime; si el dispositivo durmió, re-chequeamos contra elapsedRealtime.
            while (true) {
                val left = endAt - SystemClock.elapsedRealtime()
                if (left <= 0L) break
                delay(left)
            }
            player.stop()
            tickerJob?.cancel()
            tickerJob = null
            _remainingMillis.value = null
            finishJob = null
        }
    }

    fun cancel() {
        finishJob?.cancel()
        finishJob = null
        tickerJob?.cancel()
        tickerJob = null
        _remainingMillis.value = null
    }

    /** Actualiza el valor visible cada segundo, pero solo mientras alguien lo esté observando. */
    private fun startTicker(endAt: Long) {
        tickerJob = scope.launch {
            _remainingMillis.subscriptionCount
                .map { it > 0 }
                .distinctUntilChanged()
                .collectLatest { observed ->
                    if (!observed) return@collectLatest
                    while (true) {
                        _remainingMillis.value = (endAt - SystemClock.elapsedRealtime()).coerceAtLeast(0L)
                        delay(1_000L)
                    }
                }
        }
    }
}