package com.marco.nuvox.player

import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

private const val TAG = "NuvoxEqualizer"

/** Lo que reporta el dispositivo; la UI se arma con esto (varía por teléfono). */
data class EqualizerInfo(
    val minLevel: Int,                 // millibels
    val maxLevel: Int,                 // millibels
    val centerFreqsHz: List<Int>,
    val presetNames: List<String>,
    val presetLevels: List<List<Int>>, // niveles de cada preset, por banda
    val bassBoostSupported: Boolean,
) {
    val bandCount: Int get() = centerFreqsHz.size
}

internal fun EqualizerSettings.levelsFor(info: EqualizerInfo): List<Int> =
    mapEqualizerBands(bandLevels, bandFrequencies, info.centerFreqsHz)
        .map { it.coerceIn(info.minLevel, info.maxLevel) }

/** Puente servicio -> UI. null = todavía no hay efecto creado (o no soportado). */
object EqualizerInfoHolder {
    private val _info = MutableStateFlow<EqualizerInfo?>(null)
    val flow: StateFlow<EqualizerInfo?> = _info.asStateFlow()
    internal fun publish(info: EqualizerInfo?) { _info.value = info }
}

/**
 * Maneja Equalizer + BassBoost sobre la sesión de audio del ExoPlayer.
 * Todo en el hilo principal (lo llama el servicio). Si el dispositivo no
 * trae el efecto, se degrada sin cerrar la app.
 */
class EqualizerController {
    private var equalizer: Equalizer? = null
    private var bassBoost: BassBoost? = null
    private var info: EqualizerInfo? = null
    private var lastSettings = EqualizerSettings()
    private var attachedSession: Int? = null

    /** Llamar al arrancar y en cada onAudioSessionIdChanged. */
    @OptIn(UnstableApi::class)
    fun attach(sessionId: Int) {
        if (sessionId == attachedSession) return
        releaseEffects()
        info = null
        if (sessionId <= 0 || sessionId == C.AUDIO_SESSION_ID_UNSET) {
            EqualizerInfoHolder.publish(null)
            return
        }
        attachedSession = sessionId

        try {
            val eq = Equalizer(0, sessionId)
            equalizer = eq
            eq.enabled = false
            val range = eq.bandLevelRange
            val bands = eq.numberOfBands.toInt()
            val presets = eq.numberOfPresets.toInt()

            // Lee los niveles de cada preset una sola vez (usePreset los
            // aplica al efecto, por eso se restauran con apply() al final).
            val presetLevels = (0 until presets).map { p ->
                eq.usePreset(p.toShort())
                (0 until bands).map { b -> eq.getBandLevel(b.toShort()).toInt() }
            }
            info = EqualizerInfo(
                minLevel = range[0].toInt(),
                maxLevel = range[1].toInt(),
                centerFreqsHz = (0 until bands).map { eq.getCenterFreq(it.toShort()) / 1000 },
                presetNames = (0 until presets).map { eq.getPresetName(it.toShort()) },
                presetLevels = presetLevels,
                bassBoostSupported = false, // se completa abajo
            )
        } catch (t: RuntimeException) {
            Log.e(TAG, "Equalizer no disponible en este dispositivo: ${t.message}")
            runCatching { equalizer?.release() }
            equalizer = null
            info = null
        }

        try {
            val bb = BassBoost(0, sessionId)
            bassBoost = bb
            val supported = bb.strengthSupported
            info = info?.copy(bassBoostSupported = supported)
                ?: if (supported) EqualizerInfo(0, 0, emptyList(), emptyList(), emptyList(), true) else null
        } catch (t: RuntimeException) {
            Log.e(TAG, "BassBoost no disponible: ${t.message}")
            runCatching { bassBoost?.release() }
            bassBoost = null
        }

        EqualizerInfoHolder.publish(info)
        apply(lastSettings)
    }

    fun apply(settings: EqualizerSettings) {
        lastSettings = settings
        val i = info

        equalizer?.let { eq ->
            try {
                if (i != null && settings.enabled) {
                    settings.levelsFor(i).forEachIndexed { band, level ->
                        eq.setBandLevel(band.toShort(), level.toShort())
                    }
                }
                eq.setEnabled(settings.enabled)
            } catch (t: Throwable) {
                Log.e(TAG, "No se pudo aplicar el ecualizador: ${t.message}")
            }
        }

        bassBoost?.let { bb ->
            try {
                if (bb.strengthSupported && settings.enabled && settings.bassBoost > 0) {
                    bb.setStrength(settings.bassBoost.coerceIn(0, 1000).toShort())
                    bb.setEnabled(true)
                } else {
                    bb.setEnabled(false)
                }
            } catch (t: Throwable) {
                Log.e(TAG, "No se pudo aplicar el refuerzo de graves: ${t.message}")
            }
        }
    }

    private fun releaseEffects() {
        try { equalizer?.release() } catch (_: Throwable) {}
        try { bassBoost?.release() } catch (_: Throwable) {}
        equalizer = null
        bassBoost = null
        attachedSession = null
    }

    /** Llamar en onDestroy ANTES de liberar el player. */
    fun release() {
        releaseEffects()
        info = null
        EqualizerInfoHolder.publish(null)
    }
}
