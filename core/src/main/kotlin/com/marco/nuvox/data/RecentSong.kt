package com.marco.nuvox.data

import kotlinx.serialization.Serializable

@Serializable
data class RecentSong(
    val videoId: String,
    val title: String,
    val artist: String,
    val thumbnail: String,
    val playedAt: Long
)

fun RecentSong.toSearchResult() = SearchResult(
    videoId = videoId,
    title = title,
    artist = artist,
    duration = 0,
    thumbnail = thumbnail,
    views = "",
    durationText = "",
    publishedTime = ""
)