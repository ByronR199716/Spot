package com.marco.nuvox.connect

import java.util.Locale

fun ConnectState.displayText(): String = when (status) {
    ConnectStatus.OFF -> "Desconectado"
    ConnectStatus.WAITING_FOR_PAIR -> "Elegí esta PC en Nuvox App."
    ConnectStatus.PAIRING -> requestName?.let { "$it solicita vincularse." }
        ?: if (pairingCode == null) "Conectando con Desktop…" else "Compará el código con el de la PC."
    ConnectStatus.LINKING -> "Estableciendo el vínculo con $peerName…"
    ConnectStatus.CONNECTED -> "Vinculado con $peerName"
    ConnectStatus.RECONNECTING -> "Reconectando con $peerName…"
    ConnectStatus.EXPIRED -> "Venció la invitación o se perdió la conexión. Habilitá la vinculación otra vez en la PC."
    ConnectStatus.REJECTED -> "La vinculación se canceló. Habilitala otra vez en la PC para reintentar."
    ConnectStatus.FAILED -> "No se pudo conectar. Revisá que Nuvox Connect esté habilitado en la PC y que ambos equipos estén en la misma red."
}

fun ConnectResult.displayText(): String = when (this) {
    ConnectResult.OK -> ""
    ConnectResult.INVALID -> "La solicitud no es válida."
    ConnectResult.STALE -> "Cambió la reproducción o la cola. Volvé a intentarlo."
    ConnectResult.UNAVAILABLE -> "El otro dispositivo no pudo completar la acción."
    ConnectResult.DISCONNECTED -> "El otro dispositivo está desconectado."
    ConnectResult.BUSY -> "Esperá a que termine la acción anterior."
    ConnectResult.SOURCE_UNAVAILABLE -> "El destino no pudo acceder al audio. Seguí escuchando en este dispositivo."
    ConnectResult.TRANSFER_INTERRUPTED -> "La transferencia no se confirmó. Verificá cuál equipo quedó en pausa antes de reanudar."
    ConnectResult.SYNC_DISABLED -> "Activá la sincronización de biblioteca en ambos equipos."
    ConnectResult.LIBRARY_LIMIT -> "La biblioteca supera el límite de este intercambio. No se aplicó una copia parcial por tamaño."
}

fun formatConnectTime(ms: Long): String {
    val seconds = ms.coerceAtLeast(0) / 1000
    return String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60)
}
