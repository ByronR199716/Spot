package com.marco.nuvoxtube

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test
import org.schabi.newpipe.extractor.channel.tabs.ChannelTabs
import org.schabi.newpipe.extractor.linkhandler.ListLinkHandler

class TubeChannelTabsTest {
    @Test
    fun mapsSupportedTabsUsingTheActualNewPipeHandlers() {
        val videos = handler(ChannelTabs.VIDEOS)
        val shorts = handler(ChannelTabs.SHORTS)
        val playlists = handler(ChannelTabs.PLAYLISTS)
        val tabs = mapChannelTabs(listOf(playlists, handler(ChannelTabs.LIVESTREAMS), shorts, videos))

        assertEquals(TubeChannelTab.entries, tabs.keys.toList())
        assertSame(videos, tabs[TubeChannelTab.VIDEOS])
        assertSame(shorts, tabs[TubeChannelTab.SHORTS])
        assertSame(playlists, tabs[TubeChannelTab.PLAYLISTS])
    }

    @Test
    fun doesNotInventLinksForTabsThatTheChannelDoesNotReturn() {
        assertEquals(
            setOf(TubeChannelTab.SHORTS),
            mapChannelTabs(listOf(handler(ChannelTabs.SHORTS))).keys
        )
    }

    private fun handler(filter: String): ListLinkHandler {
        val url = "https://www.youtube.com/@test/$filter"
        return ListLinkHandler(url, url, "channel", listOf(filter), "")
    }
}
