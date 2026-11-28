package com.marco.nuvoxtube

/** Las preferencias locales solo reordenan el inicio existente. */
fun rankTubeHome(videos: List<TubeVideo>, liked: List<TubeVideo>, history: List<TubeVideo>): List<TubeVideo> {
    val recent = history.distinctBy { it.id }.take(20)
    val likedChannels = liked.distinctBy { it.id }.groupingBy(::channelKey).eachCount()
    val recentChannels = recent.groupingBy(::channelKey).eachCount()
    val justWatched = recent.take(3).mapTo(HashSet()) { it.id }
    return videos.distinctBy { it.id }.mapIndexed { index, video ->
        val key = channelKey(video)
        val affinity = if (key.isBlank()) 0 else {
            (likedChannels[key] ?: 0).coerceAtMost(2) * 2 + (recentChannels[key] ?: 0).coerceAtMost(2)
        }
        val score = affinity - index - (if (video.id in justWatched) 3 else 0)
        video to score
    }.sortedByDescending { it.second }.map { it.first }
}

private fun channelKey(video: TubeVideo): String =
    video.channelUrl.trimEnd('/').ifBlank { video.channel.trim().lowercase() }
