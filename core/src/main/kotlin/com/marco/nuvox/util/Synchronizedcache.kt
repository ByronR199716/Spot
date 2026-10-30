package com.marco.nuvox.util

import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Caché simple thread-safe para funciones suspend, con semántica
 * "single-flight": si varias corrutinas llaman a getOrPut() con la misma
 * key al mismo tiempo, solo una de ellas ejecuta realmente el bloque
 * productor; el resto espera (suspendida) y recibe el mismo resultado
 * cuando esté listo, en vez de disparar N requests idénticas en paralelo.
 *
 * No es una caché de propósito general: no maneja expiración/TTL acá.
 * Quien necesite TTL (como el caché de audioUrl de YTMusicApi) mete la
 * fecha de expiración adentro del propio valor cacheado y decide él mismo
 * cuándo un hit sigue siendo válido.
 */
class SynchronizedCache<K, V> {
    private val values = ConcurrentHashMap<K, V>()
    private val keyMutexes = ConcurrentHashMap<K, Mutex>()

    /** Devuelve el valor cacheado para [key], o null si no hay nada guardado. */
    fun getCached(key: K): V? = values[key]

    /**
     * Devuelve el valor cacheado para [key] si existe; si no, ejecuta
     * [producer] exactamente una vez por key incluso bajo llamados
     * concurrentes (single-flight), cachea el resultado si no es null, y lo
     * devuelve. Un resultado null de [producer] NO se cachea, así que una
     * llamada posterior va a reintentar.
     */
    suspend fun getOrPut(key: K, producer: suspend () -> V?): V? {
        values[key]?.let { return it }

        val mutex = keyMutexes.getOrPut(key) { Mutex() }
        return mutex.withLock {
            // Re-chequeo: otra corrutina puede haber completado el valor
            // mientras esta esperaba el lock.
            values[key]?.let { return@withLock it }

            val result = producer()
            if (result != null) {
                values[key] = result
            }
            result
        }
    }

    fun invalidate(key: K) {
        values.remove(key)
    }

    fun clear() {
        values.clear()
    }
}