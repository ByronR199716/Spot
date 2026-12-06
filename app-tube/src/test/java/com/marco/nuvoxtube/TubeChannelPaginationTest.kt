package com.marco.nuvoxtube

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test
import org.schabi.newpipe.extractor.Page

class TubeChannelPaginationTest {
    @Test
    fun appendsPagesInOrderWithoutRepeatingVideos() {
        val first = video("first")
        val second = video("second")
        val third = video("third")
        val cursor = cursor("next")
        val initial = TubeChannelPagination().append(TubeChannelPage(listOf(first, second, second), cursor))
        val end = initial.append(TubeChannelPage(listOf(video("second", "Nueva versión"), third), null))

        assertSame(cursor, initial.nextPage)
        assertEquals(listOf(first, second), initial.items)
        assertEquals(listOf(first, second, third), end.items)
        assertNull(end.nextPage)
    }

    @Test
    fun keepsPlaylistItemsAndStopsWhenAnEarlierCursorRepeats() {
        val first = playlist("PLfirst")
        val second = playlist("PLsecond")
        val third = playlist("PLthird")
        val pageOne = TubeChannelPagination().append(TubeChannelPage(listOf(first), cursor("a")))
        val pageTwo = pageOne.append(TubeChannelPage(listOf(first, second), cursor("b")))
        val pageThree = pageTwo.append(TubeChannelPage(listOf(second, third), cursor("a")))

        assertEquals(listOf(first, second, third), pageThree.items)
        assertNull(pageThree.nextPage)
    }

    private fun video(id: String, title: String = id) =
        TubeChannelItem.Video(TubeVideo(id = id, title = title, channel = "", thumbnail = ""))

    private fun playlist(id: String) = TubeChannelItem.Playlist(id, id, "", 2)

    private fun cursor(token: String) = Page("https://www.youtube.com/youtubei/v1/browse", token.encodeToByteArray())
}
