package com.marco.nuvox.player

import com.marco.nuvox.data.FavoriteSong
import com.marco.nuvox.data.PlayStat
import com.marco.nuvox.data.PlayStatsStore
import com.marco.nuvox.data.RecentSong

/**
 * Arma listas virtuales ("playlists inteligentes") a partir de los stores existentes.
 * No persiste datos propios: lee RecentsStore, FavoritesStore y PlayStatsStore.
 *
 * Todas las funciones son puras (no suspend) porque los datos ya est?n en memoria.
 * Compatible con :app: no usa ninguna API Android-only.
 */
object SmartPlaylistsProvider {

    private const val DAY_MS = 86_400_000L

    /** Top canciones m?s escuchadas (por PlayStatsStore). */
    fun mostPlayed(
        stats: List<PlayStat>,
        limit: Int = 50,
        sinceMs: Long = 0L
    ): List<PlayStat> =
        stats
            .filter { it.playCount > 0 && (sinceMs == 0L || it.lastPlayedAt >= sinceMs) }
            .sortedWith(compareByDescending<PlayStat> { it.playCount }.thenByDescending { it.totalListenedMs })
            .take(limit)

    /** Canciones m?s escuchadas en los ?ltimos [days] d?as ("En bucle esta semana"). */
    fun weeklyMostPlayed(
        stats: List<PlayStat>,
        limit: Int = 30,
        days: Int = 7
    ): List<PlayStat> {
        val cutoff = System.currentTimeMillis() - (days * DAY_MS)
        return mostPlayed(stats = stats, limit = limit, sinceMs = cutoff)
    }

    /** Canciones favoritas agregadas recientemente (ordenadas por [addedAt] descendente). */
    fun recentlyAdded(
        favorites: List<FavoriteSong>,
        limit: Int = 50,
        filterExplicit: Boolean = false
    ): List<FavoriteSong> =
        favorites
            .sortedByDescending { it.addedAt }
            .take(limit)

    /** Canciones escuchadas recientemente (del historial de RecentsStore). */
    fun recentlyPlayed(
        recents: List<RecentSong>,
        limit: Int = 50
    ): List<RecentSong> =
        recents.take(limit)

    /** Canciones favoritas que no se reprodujeron en los ?ltimos [thresholdDays] d?as. */
    fun notPlayedRecently(
        favorites: List<FavoriteSong>,
        limit: Int = 50,
        thresholdDays: Int = 30
    ): List<FavoriteSong> =
        PlayStatsStore.getFavoritesNotPlayedSince(favorites, thresholdDays).take(limit)

    /** Canciones guardadas en Favoritos que a?n no registran reproducciones. */
    fun unplayedFavorites(
        favorites: List<FavoriteSong>,
        limit: Int = 50
    ): List<FavoriteSong> =
        PlayStatsStore.getUnplayedFavorites(favorites).take(limit)

    /** Favoritas con muy pocas escuchas (1 o 2) para redescubrir ("Joyas ocultas"). */
    fun hiddenGems(
        favorites: List<FavoriteSong>,
        limit: Int = 40,
        maxPlays: Int = 2
    ): List<FavoriteSong> =
        PlayStatsStore.getHiddenGemFavorites(favorites, maxPlays).take(limit)

    /** IDs de las playlists inteligentes disponibles. */
    val SMART_PLAYLIST_IDS = listOf(
        "smart:most_played",
        "smart:weekly_heavy",
        "smart:recently_added",
        "smart:recently_played",
        "smart:not_played_recently",
        "smart:unplayed_favorites",
        "smart:hidden_gems"
    )

    fun labelFor(id: String): String = when (id) {
        "smart:most_played"         -> "M?s escuchadas"
        "smart:weekly_heavy"        -> "En bucle esta semana"
        "smart:recently_added"      -> "Agregadas hace poco"
        "smart:recently_played"     -> "Escuchadas recientemente"
        "smart:not_played_recently" -> "Hace tiempo que no las escuchas"
        "smart:unplayed_favorites"  -> "Favoritas sin estrenar"
        "smart:hidden_gems"         -> "Joyas ocultas"
        else                        -> id
    }

    fun emojiFor(id: String): String = when (id) {
        "smart:most_played"         -> "??"
        "smart:weekly_heavy"        -> "?"
        "smart:recently_added"      -> "?"
        "smart:recently_played"     -> "??"
        "smart:not_played_recently" -> "??"
        "smart:unplayed_favorites"  -> "??"
        "smart:hidden_gems"         -> "??"
        else                        -> "??"
    }
}
