package com.marco.nuvox.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

data class SearchUpdate<T>(
    val items: List<T>,
    val failedSources: Int,
    val complete: Boolean,
)

internal fun <S, T : Any> searchUpdates(
    sources: List<S>,
    permits: Semaphore,
    request: suspend (S) -> T?,
): Flow<SearchUpdate<T?>> = flow {
    coroutineScope {
        val completed = Channel<IndexedValue<T?>>(Channel.UNLIMITED)
        for ((index, source) in sources.withIndex()) launch {
            val response = try {
                permits.withPermit { request(source) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            completed.send(IndexedValue(index, response))
        }
        val responses = MutableList<T?>(sources.size) { null }
        var failed = 0
        repeat(sources.size) { step ->
            val (index, result) = completed.receive()
            responses[index] = result
            if (result == null) failed++
            emit(SearchUpdate(responses.toList(), failed, step == sources.lastIndex))
        }
    }
}
