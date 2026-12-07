package com.marco.nuvoxtube

import com.marco.nuvox.data.OkHttpDownloaderImpl
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.Call
import okhttp3.EventListener
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class ShortsFeedTest {
    @Test
    fun subscribedShortsComeFirstAndAreDeduplicatedAcrossSources() = runBlocking {
        val first = TubeSubscription("A", "https://www.youtube.com/@a")
        val second = TubeSubscription("B")
        val visited = mutableListOf<TubeSubscription>()
        val shorts = prioritizedShorts(
            subscriptions = listOf(first, first.copy(channelUrl = first.channelUrl + "/"), second),
            limit = 4,
            loadSubscription = {
                visited += it
                if (it == first) listOf(video("1"), video("2"))
                else listOf(video("2"), video("3"))
            },
            discover = { remaining, knownIds ->
                assertEquals(1, remaining)
                assertEquals(setOf("1", "2", "3"), knownIds)
                listOf(video("2"), video("4"), video("5"))
            }
        )

        assertEquals(listOf(first, second), visited)
        assertEquals(listOf("1", "2", "3", "4"), shorts.map { it.id })
    }

    @Test
    fun skipsDiscoveryWhenSubscriptionsFillTheLimit() = runBlocking {
        val shorts = prioritizedShorts(listOf(TubeSubscription("A")), 1,
            loadSubscription = { listOf(video("1"), video("2")) },
            discover = { _, _ -> error("Discovery should only fill remaining slots") }
        )
        assertEquals(listOf("1"), shorts.map { it.id })
    }

    @Test
    fun discoveryFillsAnEmptySubscriptionFeed() = runBlocking {
        val shorts = prioritizedShorts(emptyList(), 2,
            loadSubscription = { error("No subscriptions to load") },
            discover = { limit, knownIds ->
                assertTrue(knownIds.isEmpty())
                assertEquals(2, limit)
                listOf(video("1"), video("1"), video("2"))
            }
        )
        assertEquals(listOf("1", "2"), shorts.map { it.id })
    }

    @Test
    fun channelRequestsRunInParallelWithAtMostFourActive() = runBlocking {
        var active = 0
        var peak = 0
        val shorts = loadShortsChannels((1..12).toList(), limit = 30) { channel ->
            active++
            peak = maxOf(peak, active)
            delay(10)
            active--
            listOf(video(channel.toString()))
        }

        assertEquals(4, peak)
        assertEquals((1..8).map(Int::toString), shorts.map { it.id })
    }

    @Test
    fun cancellingExtractionCancelsTheActiveOkHttpCall() = runBlocking {
        val started = CompletableDeferred<Unit>()
        val cancelled = CountDownLatch(1)
        val client = OkHttpClient.Builder()
            .eventListener(object : EventListener() {
                override fun canceled(call: Call) = cancelled.countDown()
            })
            .addInterceptor {
                started.complete(Unit)
                assertTrue("The call was not cancelled", cancelled.await(3, TimeUnit.SECONDS))
                throw IOException("Cancelled")
            }
            .build()
        val downloader = OkHttpDownloaderImpl(client)
        val extraction = launch {
            OkHttpDownloaderImpl.cancellableExtraction { downloader.get("https://example.invalid") }
        }
        withTimeout(3_000) { started.await() }
        extraction.cancelAndJoin()
        assertEquals(0L, cancelled.count)
    }

    private fun video(id: String) = TubeVideo(id, id, channel = "", thumbnail = "")
}
