package com.marco.nuvox.player

import kotlin.math.pow

private val REPLAY_GAIN = Regex("""^([+-]?\d+(?:\.\d+)?)\s*(?:db)?$""", RegexOption.IGNORE_CASE)

/** Ganancia segura para un volumen limitado a 1. Las pistas sin etiqueta quedan a unidad. */
fun replayGainVolume(tag: String?): Float {
    val decibels = tag?.trim()?.let(REPLAY_GAIN::matchEntire)?.groupValues?.get(1)?.toDoubleOrNull()
        ?.takeIf { it.isFinite() } ?: return 1f
    return 10.0.pow(decibels.coerceIn(-24.0, 0.0) / 20.0).toFloat()
}

/** Duración de cada rampa de un fundido consecutivo. */
fun transitionHalfMillis(seconds: Int, durationMs: Long, live: Boolean, repeatsTrack: Boolean): Long =
    if (live || repeatsTrack || durationMs !in 30_000L until 600_000L) 0L
    else seconds.coerceIn(0, 12) * 500L

fun transitionVolume(fraction: Double): Float = (0.05 + 0.95 * fraction.coerceIn(0.0, 1.0)).toFloat()
