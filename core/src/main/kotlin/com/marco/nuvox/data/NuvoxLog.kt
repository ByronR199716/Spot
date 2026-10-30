package com.marco.nuvox.data

import com.marco.nuvox.util.PlatformLog

/**
 * Reemplazo de Log.d que solo escribe si "Logs de depuración" está activado.
 * Usar en los logs temporales (NuvoxVideo, NuvoxHomeSubtitle, NuvoxExplore,
 * NuvoxCharts...). Log.e y Log.w se pueden dejar como están.
 *
 * Vive en :core; la app conecta [enabled] con AppSettings.debugLogs
 * (ver AppSettings.init). Mientras no se conecte, no escribe nada.
 */
object NuvoxLog {
    @Volatile
    var enabled: () -> Boolean = { false }

    fun d(tag: String, message: String) {
        if (enabled()) PlatformLog.d(tag, message)
    }
}