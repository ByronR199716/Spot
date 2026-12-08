package com.marco.nuvox.desktop

// Ganancias por banda de los presets históricos, aplicadas con el ecualizador de FFmpeg.
internal val desktopEqualizerFrequencies = listOf(60, 170, 310, 600, 1000, 3000, 6000, 12000, 14000, 16000)

internal val desktopEqualizerPresets = mapOf(
    "Flat" to "0 0 0 0 0 0 0 0 0 0",
    "Classical" to "0 0 0 0 0 0 -7.2 -7.2 -7.2 -9.6",
    "Club" to "0 0 8 5.6 5.6 5.6 3.2 0 0 0",
    "Dance" to "9.6 7.2 2.4 0 0 -5.6 -7.2 -7.2 0 0",
    "Full bass" to "-8 9.6 9.6 5.6 1.6 -4 -8 -10.4 -11.2 -11.2",
    "Full bass and treble" to "7.2 5.6 0 -7.2 -4.8 1.6 8 11.2 12 12",
    "Full treble" to "-9.6 -9.6 -9.6 -4 2.4 11.2 16 16 16 16.8",
    "Headphones" to "4.8 11.2 5.6 -3.2 -2.4 1.6 4.8 9.6 12.8 14.4",
    "Large Hall" to "10.4 10.4 5.6 5.6 0 -4.8 -4.8 -4.8 0 0",
    "Live" to "-4.8 0 4 5.6 5.6 5.6 4 2.4 2.4 2.4",
    "Party" to "7.2 7.2 0 0 0 0 0 0 7.2 7.2",
    "Pop" to "-1.6 4.8 7.2 8 5.6 0 -2.4 -2.4 -1.6 -1.6",
    "Reggae" to "0 0 0 -5.6 0 6.4 6.4 0 0 0",
    "Rock" to "8 4.8 -5.6 -8 -3.2 4 8.8 11.2 11.2 11.2",
    "Ska" to "-2.4 -4.8 -4 0 4 5.6 8.8 9.6 11.2 9.6",
    "Soft" to "4.8 1.6 0 -2.4 0 4 8 9.6 11.2 12",
    "Soft rock" to "4 4 2.4 0 -4 -5.6 -3.2 0 2.4 8.8",
    "Techno" to "8 5.6 0 -5.6 -4.8 0 8 9.6 9.6 8.8"
).mapValues { (_, gains) -> gains.split(' ').map(String::toFloat) }

internal fun desktopAudioFilters(bands: List<Float>, preamp: Int, normalize: Boolean): String {
    val filters = buildList {
        desktopEqualizerFrequencies.zip(bands).forEach { (frequency, gain) ->
            if (gain != 0f) add("equalizer=f=$frequency:t=o:w=1:g=$gain")
        }
        if (normalize) add("dynaudnorm")
        if (preamp != 0) add("volume=${preamp}dB")
    }
    return if (filters.isEmpty()) "" else filters.joinToString(",", "lavfi=[", "]")
}
