package com.marco.nuvox.connect

import java.util.Locale

fun ConnectState.displayText(): String = when (status) {
    ConnectStatus.OFF -> "Desconectado"
    ConnectStatus.WAITING_FOR_PAIR -> "Elige esta PC en SpotMusic."
    ConnectStatus.PAIRING -> requestName?.let { "$it solicita vincularse." }
        ?: if (pairingCode == null) "Conectando con Desktop…" else "Compara el código con el de la PC."
    ConnectStatus.LINKING -> "Estableciendo el vínculo con $peerName…"
    ConnectStatus.CONNECTED -> "Vinculado con $peerName"
    ConnectStatus.RECONNECTING -> "Reconectando con $peerName…"
    ConnectStatus.EXPIRED -> "Venció la invitación o se perdió la conexión. Habilita la vinculación otra vez en la PC."
    ConnectStatus.REJECTED -> "La vinculación se canceló. Habilítala otra vez en la PC para reintentar."
    ConnectStatus.FAILED -> "No se pudo conectar. Revisa que SpotMusic Connect esté habilitado en la PC y que ambos equipos estén en la misma red."
}

fun ConnectResult.displayText(): String = when (this) {
    ConnectResult.OK -> ""
    ConnectResult.INVALID -> "La solicitud no es válida."
    ConnectResult.STALE -> "Cambió la reproducción o la cola. Vuelve a intentarlo."
    ConnectResult.UNAVAILABLE -> "El otro dispositivo no pudo completar la acción."
    ConnectResult.DISCONNECTED -> "El otro dispositivo está desconectado."
    ConnectResult.BUSY -> "Espera a que termine la acción anterior."
    ConnectResult.SOURCE_UNAVAILABLE -> "El destino no pudo acceder al audio. Sigue escuchando en este dispositivo."
    ConnectResult.TRANSFER_INTERRUPTED -> "La transferencia no se confirmó. Verifica cuál equipo quedó en pausa antes de reanudar."
    ConnectResult.SYNC_DISABLED -> "Activa la sincronización de biblioteca en ambos equipos."
    ConnectResult.LIBRARY_LIMIT -> "La biblioteca supera el límite de este intercambio. No se aplicó una copia parcial por tamaño."
}

fun formatConnectTime(ms: Long): String {
    val seconds = ms.coerceAtLeast(0) / 1000
    return String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60)
}
