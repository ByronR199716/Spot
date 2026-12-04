package com.marco.nuvox.player

import com.marco.nuvox.data.QueueStore
import com.marco.nuvox.data.SearchResult
import com.marco.nuvox.util.PlatformLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Responsable ÚNICAMENTE de persistir el estado de la cola a disco (SRP:
 * antes esto vivía mezclado en PlaybackQueue, que además decidía cuándo
 * disparar cada escritura).
 *
 * PROBLEMA QUE RESUELVE: PlaybackQueue.persistQueueToDisk() lanzaba una
 * corrutina nueva en cada mutación (moveItem, removeAt, insertNext, cada
 * onTimelineChanged del Player...). Sin serialización, dos de esas
 * corrutinas pueden ejecutar QueueStore.save() en paralelo y pisarse la
 * escritura del mismo archivo a mitad de camino. Arrastrar una canción en
 * la UI (onMoveItem se dispara por cada fila que cruza el dedo) podía
 * disparar decenas de escrituras en un segundo.
 *
 * SOLUCIÓN: un único consumidor escribe siempre secuencialmente, alimentado
 * por un Channel de capacidad 1 en modo CONFLATED — si llegan pedidos más
 * rápido de lo que se puede escribir, el canal se queda solo con el más
 * reciente en vez de encolarlos todos. Un debounce corto además coalesce
 * ráfagas de cambios (ej. todo un gesto de reordenamiento) en una sola
 * escritura real a disco.
 *
 * `context: Any`: en Android se pasa el Context de la aplicación; en PC, la
 * carpeta de datos (ver NuvoxDataStores).
 */
class QueuePersistenceManager(
    private val context: Any,
    scope: CoroutineScope,
    private val debounceMillis: Long = 300L
) {
    private data class Snapshot(
        val queue: List<SearchResult>,
        val currentIndex: Int,
        val shuffleEnabled: Boolean,
        val repeatMode: RepeatMode
    )

    private val mailbox = Channel<Snapshot>(capacity = Channel.CONFLATED)

    init {
        scope.launch(Dispatchers.IO) {
            for (snapshot in mailbox) {
                delay(debounceMillis)
                writeToDisk(latestPending(snapshot))
            }
        }
    }

    // Con capacity = CONFLATED solo puede haber, a lo sumo, un pedido más
    // esperando después del que ya sacamos del canal — lo consumimos aquí
    // para no escribir una snapshot vieja si llegó una más nueva durante
    // el debounce.
    private fun latestPending(initial: Snapshot): Snapshot =
        mailbox.tryReceive().getOrNull() ?: initial

    private suspend fun writeToDisk(snapshot: Snapshot) {
        try {
            QueueStore.save(
                context = context,
                queue = snapshot.queue,
                currentIndex = snapshot.currentIndex,
                shuffleEnabled = snapshot.shuffleEnabled,
                repeatMode = snapshot.repeatMode
            )
        } catch (e: Exception) {
            PlatformLog.e("NuvoxPlayback", "No se pudo persistir la cola: ${e.message}")
        }
    }

    /**
     * No suspende y no bloquea al llamador: se puede invocar desde
     * cualquier hilo/callback (incluido el hilo principal en cada
     * onTimelineChanged) sin costo. `trySend` sobre un canal CONFLATED
     * simplemente reemplaza el pedido pendiente si había uno.
     */
    fun requestSave(
        queue: List<SearchResult>,
        currentIndex: Int,
        shuffleEnabled: Boolean,
        repeatMode: RepeatMode
    ) {
        mailbox.trySend(Snapshot(queue, currentIndex, shuffleEnabled, repeatMode))
    }
}
