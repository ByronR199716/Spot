package com.marco.nuvox.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.marco.nuvox.data.KeyValueStores
import com.marco.nuvox.data.SponsorSegment
import com.marco.nuvox.data.fetchSponsorBlockSegments

internal object DesktopSponsorBlock {
    private val settings by lazy { KeyValueStores.get(dataDir, "desktop_audio") }
    private const val KEY = "sponsorBlockEnabled"
    var enabled by mutableStateOf(settings.getBoolean(KEY, false))
        private set

    fun updateEnabled(value: Boolean) {
        settings.edit { putBoolean(KEY, value) }
        enabled = value
    }

    suspend fun segments(videoId: String): List<SponsorSegment> =
        if (videoId.startsWith("local:")) emptyList() else fetchSponsorBlockSegments(videoId)

}
