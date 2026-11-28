package com.marco.nuvox.data

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchUpdatesTest {
    @Test fun successfulSourceIsVisibleBeforeTheSlowSourceAndSurvivesAnotherFailure() = runBlocking {
        val releaseSlow = CompletableDeferred<Unit>()
        val events = mutableListOf<SearchUpdate<String?>>()
        withTimeout(3_000) {
            searchUpdates(listOf("base", "songs", "albums"), Semaphore(2)) { source ->
                when (source) {
                    "base" -> error("unavailable")
                    "songs" -> "song"
                    else -> { releaseSlow.await(); "album" }
                }
            }.collect { update ->
                events += update
                if ("song" in update.items) releaseSlow.complete(Unit)
            }
        }
        assertFalse(events.first { "song" in it.items }.complete)
        assertEquals(listOf(null, "song", "album"), events.last().items)
        assertEquals(1, events.last().failedSources)
        assertTrue(events.last().complete)
    }

    @Test fun abandoningSearchCancelsItsInFlightSourcesAndReleasesPermits() = runBlocking {
        val entered = CompletableDeferred<Unit>()
        val permits = Semaphore(1)
        val job = launch {
            searchUpdates(listOf("first", "second"), permits) {
                entered.complete(Unit)
                awaitCancellation()
            }.collect {}
        }
        withTimeout(3_000) { entered.await(); job.cancelAndJoin() }
        assertEquals(1, permits.availablePermits)
    }
}
