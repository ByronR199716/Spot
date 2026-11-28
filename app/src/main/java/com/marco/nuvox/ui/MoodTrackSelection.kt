package com.marco.nuvox.ui

import com.marco.nuvox.data.MoodPlaylist
import com.marco.nuvox.data.SearchResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

internal data class MoodTracks(val tracks: List<SearchResult>, val unavailable: Int)

internal suspend fun loadMoodTracks(
    playlists: List<MoodPlaylist>,
    load: suspend (MoodPlaylist) -> List<SearchResult>,
): MoodTracks = coroutineScope {
    val permits = Semaphore(3)
    val lists = playlists.distinctBy { it.browseId }.map { playlist ->
        async {
            permits.withPermit {
                try {
                    load(playlist)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    emptyList()
                }
            }
        }
    }.awaitAll()
    MoodTracks(lists.flatten().filter { it.videoId.isNotBlank() }.distinctBy { it.videoId },
        lists.count { it.isEmpty() })
}
