package com.marco.nuvoxtube

private const val MINUTES_PER_DAY = 24 * 60L
private const val MS_PER_MINUTE = 60_000L

private val spanishAge = Regex("""\bhace\s+(\d+|una\b|un\b)\s*([\p{L}]+)\b""")
private val englishAge = Regex("""\b(\d+|an\b|a\b)\s*([\p{L}]+)\s+ago\b""")

fun relativeAgeMinutes(published: String): Long? {
    val text = published.trim().lowercase()
    when (text) {
        "hoy", "today", "ahora", "just now", "hace un momento", "hace unos segundos" -> return 0L
        "ayer", "yesterday" -> return MINUTES_PER_DAY
    }
    val match = spanishAge.find(text) ?: englishAge.find(text) ?: return null
    val unit = when (match.groupValues[2]) {
        "seg", "segs", "segundo", "segundos", "second", "seconds", "s" -> return 0L
        "m", "min", "mins", "minuto", "minutos", "minute", "minutes" -> 1L
        "h", "hr", "hrs", "hora", "horas", "hour", "hours" -> 60L
        "d", "día", "días", "dia", "dias", "day", "days" -> MINUTES_PER_DAY
        "sem", "semana", "semanas", "week", "weeks" -> 7 * MINUTES_PER_DAY
        "mes", "meses", "month", "months" -> 30 * MINUTES_PER_DAY
        "año", "años", "year", "years" -> 365 * MINUTES_PER_DAY
        else -> return null
    }
    val count = when (val amount = match.groupValues[1]) {
        "un", "una", "a", "an" -> 1L
        else -> amount.toLongOrNull() ?: return null
    }
    return count.coerceAtMost(Long.MAX_VALUE / unit) * unit
}

fun TubeVideo.subscriptionAgeMinutes(nowMs: Long): Long? =
    publishedAtMs?.takeIf { it > 0L }?.let { (nowMs - it).coerceAtLeast(0L) / MS_PER_MINUTE }
        ?: relativeAgeMinutes(published)

enum class SubscriptionFeedFilter(val label: String) {
    ALL("Todos"),
    TODAY("Hoy"),
    VIDEOS("Videos"),
    SHORTS("Shorts")
}

fun filterSubscriptionFeed(
    videos: List<TubeVideo>,
    subscription: TubeSubscription?,
    filter: SubscriptionFeedFilter,
    nowMs: Long
): List<TubeVideo> = videos.filter { video ->
    if (subscription != null && !subscription.matches(video)) return@filter false
    val short = video.isShortForm || video.durationSeconds in 1..60
    when (filter) {
        SubscriptionFeedFilter.ALL -> true
        SubscriptionFeedFilter.TODAY -> video.subscriptionAgeMinutes(nowMs)?.let { it < MINUTES_PER_DAY } == true
        SubscriptionFeedFilter.VIDEOS -> !short
        SubscriptionFeedFilter.SHORTS -> short
    }
}

fun orderSubscriptionFeed(videos: List<TubeVideo>, nowMs: Long): List<TubeVideo> = buildList {
    val groups = videos.distinctBy { it.id }.groupBy { it.subscriptionAgeMinutes(nowMs) ?: Long.MAX_VALUE }
    var previousChannel: String? = null
    for ((_, sameAge) in groups.toSortedMap()) {
        val channels = ArrayDeque(sameAge.groupBy {
            it.channelUrl.trimEnd('/').ifBlank { it.channel.trim().lowercase() }
        }.map { (channel, items) -> channel to ArrayDeque(items) })
        while (channels.isNotEmpty()) {
            if (channels.size > 1 && channels.first().first == previousChannel) {
                channels.addLast(channels.removeFirst())
            }
            val (channel, items) = channels.removeFirst()
            add(items.removeFirst())
            previousChannel = channel
            if (items.isNotEmpty()) channels.addLast(channel to items)
        }
    }
}
