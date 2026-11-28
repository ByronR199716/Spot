package com.marco.nuvox.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

object DownloadStatus {
    // Almacena un conjunto único con los IDs de los videos que se están descargando ahora mismo
    private val _downloading = MutableStateFlow<Set<String>>(emptySet())

    // El flujo público que la interfaz (Compose) observa para mostrar el spinner
    val downloading: StateFlow<Set<String>> = _downloading.asStateFlow()

    /**
     * Enciende el indicador de carga agregando el ID a la lista.
     */
    fun markStart(videoId: String) {
        _downloading.update { it + videoId }
    }

    /**
     * Apaga el indicador de carga quitando el ID de la lista.
     */
    fun markEnd(videoId: String) {
        _downloading.update { it - videoId }
    }
}
