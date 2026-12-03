package com.marco.nuvox.desktop

import com.marco.nuvox.data.VideoPlaybackCandidate

internal fun preferredVideoCandidates(
    streams: List<VideoPlaybackCandidate>,
    maxHeight: Int
): List<VideoPlaybackCandidate> {
    val sameHeight = compareBy<VideoPlaybackCandidate> { codecPriority(it.codec) }.thenBy { it.audioUrl != null }
    val withinLimit = streams.filter { it.height in 1..maxHeight }
        .sortedWith(compareByDescending<VideoPlaybackCandidate> { it.height }.then(sameHeight))
    val unknownHeight = streams.filter { it.height <= 0 }.sortedWith(sameHeight)
    val aboveLimit = streams.filter { it.height > maxHeight }
        .sortedWith(compareBy<VideoPlaybackCandidate> { it.height }.then(sameHeight))
    return if (withinLimit.isEmpty()) unknownHeight + aboveLimit else withinLimit + unknownHeight
}

private fun codecPriority(codec: String?): Int = when (codec?.substringBefore('.')?.lowercase()) {
    "avc1", "avc3", "h264" -> 0
    "vp9", "vp09" -> 1
    "av1", "av01" -> 3
    else -> 2
}
