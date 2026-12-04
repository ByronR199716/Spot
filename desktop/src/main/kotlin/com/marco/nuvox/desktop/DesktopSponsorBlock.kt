package com.marco.nuvox.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.marco.nuvox.data.KeyValueStores
import com.marco.nuvox.data.SponsorSegment
import com.marco.nuvox.data.fetchSponsorBlockSegments
import com.marco.nuvox.data.sponsorBlockCategoryIds

internal object DesktopSponsorBlock {
    private val settings by lazy { KeyValueStores.get(dataDir, "desktop_audio") }
    private const val KEY = "sponsorBlockEnabled"
    private const val CATEGORY_KEY = "sponsorBlockCategories"
    var enabled by mutableStateOf(settings.getBoolean(KEY, false))
        private set
    var categories by mutableStateOf(
        settings.getString(CATEGORY_KEY)?.split(',')?.filter { it in sponsorBlockCategoryIds }?.toSet()
            ?: sponsorBlockCategoryIds.toSet()
    )
        private set

    fun updateEnabled(value: Boolean) {
        settings.edit { putBoolean(KEY, value) }
        enabled = value
    }

    fun updateCategory(category: String, value: Boolean) {
        val selection = if (value) categories + category else categories - category
        settings.edit { putString(CATEGORY_KEY, selection.joinToString(",")) }
        categories = selection
    }

    fun selectedSegments(segments: List<SponsorSegment>): List<SponsorSegment> {
        val selection = categories
        return if (selection.size == sponsorBlockCategoryIds.size) segments
        else segments.filter { it.category in selection }
    }

    suspend fun segments(videoId: String): List<SponsorSegment> =
        if (videoId.startsWith("local:")) emptyList() else fetchSponsorBlockSegments(videoId)

}
