package com.marco.nuvoxtube

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

private const val SHORTS_CHANNEL_CONCURRENCY = 4
private const val MAX_SHORTS_CHANNELS = 8

internal suspend fun prioritizedShorts(
    subscriptions: List<TubeSubscription>,
    limit: Int,
    loadSubscription: suspend (TubeSubscription) -> List<TubeVideo>,
    discover: suspend (remaining: Int, knownIds: Set<String>) -> List<TubeVideo>
): List<TubeVideo> {
    if (limit <= 0) return emptyList()
    val channels = subscriptions.distinctBy {
        it.channelUrl.trim().trimEnd('/').ifBlank { it.channel.trim().lowercase() }
    }
    val subscribed = loadShortsChannels(channels, limit, loadSubscription)
    val remaining = limit - subscribed.size
    if (remaining == 0) return subscribed
    val knownIds = subscribed.mapTo(mutableSetOf()) { it.id }
    return (subscribed + discover(remaining, knownIds)).distinctBy { it.id }.take(limit)
}

internal suspend fun <T> loadShortsChannels(
    channels: List<T>,
    limit: Int,
    load: suspend (T) -> List<TubeVideo>
): List<TubeVideo> = coroutineScope {
    if (limit <= 0) return@coroutineScope emptyList()
    val found = linkedMapOf<String, TubeVideo>()
    for (batch in channels.take(MAX_SHORTS_CHANNELS).chunked(SHORTS_CHANNEL_CONCURRENCY)) {
        val videos = batch.map { channel -> async { load(channel) } }.awaitAll()
        for (channelVideos in videos) {
            for (video in channelVideos) {
                found.putIfAbsent(video.id, video)
                if (found.size == limit) return@coroutineScope found.values.toList()
            }
        }
    }
    found.values.toList()
}
