package com.marco.nuvox.player

enum class AudioQuality(private val targetKbps: Int) {
    HIGH(Int.MAX_VALUE),
    NORMAL(128),
    DATA_SAVER(64);

    internal fun rank(kbps: Int): Int = when {
        kbps <= 0 -> Int.MIN_VALUE
        kbps <= targetKbps -> kbps
        else -> -kbps
    }
}
