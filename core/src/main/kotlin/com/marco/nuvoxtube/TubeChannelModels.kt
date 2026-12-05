package com.marco.nuvoxtube

import org.schabi.newpipe.extractor.Page
import org.schabi.newpipe.extractor.channel.tabs.ChannelTabs
import org.schabi.newpipe.extractor.linkhandler.ListLinkHandler

enum class TubeChannelTab(val label: String, internal val filter: String) {
    VIDEOS("Videos", ChannelTabs.VIDEOS),
    SHORTS("Shorts", ChannelTabs.SHORTS),
    PLAYLISTS("Playlists", ChannelTabs.PLAYLISTS)
}

sealed interface TubeChannelItem {
    val id: String

    data class Video(val video: TubeVideo) : TubeChannelItem {
        override val id: String get() = video.id
    }

    data class Playlist(
        override val id: String,
        val title: String,
        val thumbnail: String,
        val videoCount: Long
    ) : TubeChannelItem
}

data class TubeChannelPage(val items: List<TubeChannelItem>, val nextPage: Page?)

internal fun mapChannelTabs(handlers: List<ListLinkHandler>): Map<TubeChannelTab, ListLinkHandler> =
    TubeChannelTab.entries.mapNotNull { tab ->
        handlers.firstOrNull { tab.filter in it.contentFilters }?.let { tab to it }
    }.toMap()
