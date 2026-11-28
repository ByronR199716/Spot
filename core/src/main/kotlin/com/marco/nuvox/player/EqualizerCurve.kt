package com.marco.nuvox.player

import kotlin.math.ln
import kotlin.math.roundToInt

fun mapEqualizerBands(savedLevels: List<Int>, savedFrequencies: List<Int>, targetFrequencies: List<Int>): List<Int> {
    if (savedLevels.isEmpty()) return List(targetFrequencies.size) { 0 }
    val measured = savedLevels.size == savedFrequencies.size && savedFrequencies.all { it > 0 }
    if (!measured) {
        // Antes se guardaban solo índices. Conservá la forma relativa de esa curva.
        return targetFrequencies.indices.map { index ->
            val position = index.toDouble() * savedLevels.lastIndex / targetFrequencies.lastIndex.coerceAtLeast(1)
            val left = position.toInt()
            interpolate(savedLevels[left], savedLevels[(left + 1).coerceAtMost(savedLevels.lastIndex)], position - left)
        }
    }
    val points = savedFrequencies.zip(savedLevels).distinctBy { it.first }.sortedBy { it.first }
    return targetFrequencies.map { frequency ->
        val right = points.indexOfFirst { it.first >= frequency }
        when {
            right < 0 -> points.last().second
            right == 0 -> points.first().second
            else -> {
                val (startHz, startLevel) = points[right - 1]
                val (endHz, endLevel) = points[right]
                val share = ln(frequency.toDouble() / startHz) / ln(endHz.toDouble() / startHz)
                interpolate(startLevel, endLevel, share)
            }
        }
    }
}

private fun interpolate(from: Int, to: Int, share: Double): Int =
    (from * (1.0 - share) + to * share).roundToInt()
