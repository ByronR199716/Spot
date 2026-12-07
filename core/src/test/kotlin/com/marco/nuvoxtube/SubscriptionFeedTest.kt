package com.marco.nuvoxtube

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SubscriptionFeedTest {
    private val nowMs = 1_800_000_000_000L

    @Test
    fun parsesSpanishAndEnglishRelativeDates() {
        assertEquals(120L, relativeAgeMinutes("hace 2 horas"))
        assertEquals(4_320L, relativeAgeMinutes("hace 3 días"))
        assertEquals(388_800L, relativeAgeMinutes("hace 9 meses"))
        assertEquals(10_080L, relativeAgeMinutes("hace una semana"))
        assertEquals(17L, relativeAgeMinutes("hace 17 min"))
        assertEquals(60L, relativeAgeMinutes("an hour ago"))
        assertEquals(180L, relativeAgeMinutes("Streamed 3 hours ago"))
        assertEquals(0L, relativeAgeMinutes("Hoy"))
        assertNull(relativeAgeMinutes("Descargado"))
        assertNull(relativeAgeMinutes("hace 2 temporadas"))
    }

    @Test
    fun combinesChannelFiltersWithTodayVideosAndShorts() {
        val recentClip = video("short", "a", "hace 2 horas", duration = 60)
        val longerShort = video("flagged", "b", "hace 3 días", duration = 97).copy(isShortForm = true)
        val fullVideo = video("full", "a", "hace 3 días", duration = 61)
        val recentByTimestamp = video("timestamp", "b", "ayer", duration = 125)
            .copy(publishedAtMs = nowMs - 90 * 60_000L)
        val undated = video("undated", "a", "", duration = 0)
        val videos = listOf(recentClip, longerShort, fullVideo, recentByTimestamp, undated)

        fun filtered(filter: SubscriptionFeedFilter, channel: TubeSubscription? = null) =
            filterSubscriptionFeed(videos, channel, filter, nowMs).map { it.id }

        assertEquals(videos.map { it.id }, filtered(SubscriptionFeedFilter.ALL))
        assertEquals(listOf("short", "timestamp"), filtered(SubscriptionFeedFilter.TODAY))
        assertEquals(listOf("full", "timestamp", "undated"), filtered(SubscriptionFeedFilter.VIDEOS))
        assertEquals(listOf("short", "flagged"), filtered(SubscriptionFeedFilter.SHORTS))
        assertEquals(listOf("short"), filtered(SubscriptionFeedFilter.SHORTS, TubeSubscription("a", "https://youtube.com/@a/")))
        assertEquals(listOf("short"), filtered(SubscriptionFeedFilter.TODAY, TubeSubscription("A")))
    }

    @Test
    fun sortsByAgeInterleavesTiesAndUnknownDatesAndDeduplicates() {
        val newest = video("new", "a", "hace 1 min")
        val tieA = video("tie-a", "a", "hace 2 días")
        val tieB = video("tie-b", "b", "2 days ago")
        val unknownA1 = video("unknown-a1", "a", "")
        val unknownA2 = video("unknown-a2", "a", "")
        val unknownB = video("unknown-b", "b", "")
        val sorted = orderSubscriptionFeed(
            listOf(tieA, unknownA1, unknownA2, newest, tieB, unknownB, tieA), nowMs
        )
        assertEquals(listOf(newest, tieB, tieA, unknownB, unknownA1, unknownA2), sorted)
    }

    private fun video(id: String, channel: String, date: String, duration: Int = 90) =
        TubeVideo(id, id, channel, "", published = date, durationSeconds = duration, channelUrl = "https://youtube.com/@$channel")
}
