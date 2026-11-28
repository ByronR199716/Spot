package com.marco.nuvoxtube

import com.marco.nuvox.data.VideoPlaybackSources

internal data class TubeStreamChoice(val primary: String, val audio: String? = null, val progressive: Boolean = false)

internal fun chooseTubeStreams(
    sources: VideoPlaybackSources,
    audioOnly: Boolean,
    height: Int,
    forceProgressive: Boolean
): TubeStreamChoice? {
    val progressive = sources.progressiveUrl
    val video = sources.videoOnlyUrl
    val audio = sources.audioUrl
    if (audioOnly) return audio?.let { TubeStreamChoice(it) }
    val merged = if (video != null && audio != null) TubeStreamChoice(video, audio) else null
    return when {
        merged != null && !forceProgressive && (height > 360 || progressive == null) -> merged
        progressive != null -> TubeStreamChoice(progressive, progressive = true)
        merged != null -> merged
        video != null -> TubeStreamChoice(video)
        else -> null
    }
}
