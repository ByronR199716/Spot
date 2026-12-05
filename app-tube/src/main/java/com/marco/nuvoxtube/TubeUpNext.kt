package com.marco.nuvoxtube

internal fun playlistPosition(videos: List<TubeVideo>, currentId: String, index: Int?): Int {
    val position = index?.minus(1)
    return position?.takeIf { videos.getOrNull(it)?.id == currentId }
        ?: videos.indexOfFirst { it.id == currentId }
}

internal fun nextRecommendation(
    related: List<TubeVideo>,
    currentId: String,
    playedIds: Set<String>
): TubeVideo? = related.firstOrNull { it.id != currentId && it.id !in playedIds }
