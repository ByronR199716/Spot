package com.marco.nuvox.connect

import com.marco.nuvox.data.FavoriteSong
import com.marco.nuvox.data.FavoritesStore
import com.marco.nuvox.data.Playlist
import com.marco.nuvox.data.PlaylistsStore
import kotlinx.coroutines.flow.first
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private const val MAX_PLAYLISTS = 80
private const val MAX_SONGS = 1_500
private const val MAX_LIBRARY_BYTES = 90 * 1024
private val playlistId = Regex("[a-zA-Z0-9_-]{1,80}")

@Serializable
data class ConnectLibrary(val favorites: List<FavoriteSong>, val playlists: List<Playlist>) {
    internal fun validated(): ConnectLibrary? {
        if (playlists.size > MAX_PLAYLISTS || favorites.size > MAX_SONGS ||
            playlists.sumOf { it.songs.size } > MAX_SONGS ||
            playlists.any { !playlistId.matches(it.id) || it.name.isBlank() || it.name.length > 160 } ||
            playlists.distinctBy(Playlist::id).size != playlists.size ||
            favorites.any { !it.valid() } || playlists.any { list -> list.songs.any { !it.valid() } }
        ) return null
        val safe = copy(
            favorites = favorites.distinctBy(FavoriteSong::videoId).map(FavoriteSong::safe),
            playlists = playlists.map { it.copy(songs = it.songs.distinctBy(FavoriteSong::videoId).map(FavoriteSong::safe)) }
        )
        return safe.takeIf { Json.encodeToString(it).encodeToByteArray().size <= MAX_LIBRARY_BYTES }
    }

    private fun FavoriteSong.valid() =
        connectCatalogId.matches(videoId) && title.length <= 160 && artist.length <= 120 && thumbnail.length <= 512
}

interface ConnectLibraryAccess {
    suspend fun read(): ConnectLibrary?
    suspend fun merge(library: ConnectLibrary)
}

class ConnectLibraryStore(private val context: Any) : ConnectLibraryAccess {
    override suspend fun read(): ConnectLibrary? {
        fun portable(songs: List<FavoriteSong>) =
            songs.filter { connectCatalogId.matches(it.videoId) }.map(FavoriteSong::safe)
        return ConnectLibrary(
            portable(FavoritesStore.getFavorites(context).first()),
            PlaylistsStore.getPlaylists(context).first().filter { playlistId.matches(it.id) }.map {
                it.copy(name = it.name.take(160), songs = portable(it.songs))
            }
        ).validated()
    }

    override suspend fun merge(library: ConnectLibrary) {
        val safe = requireNotNull(library.validated())
        FavoritesStore.restoreFavorites(context, safe.favorites)
        PlaylistsStore.mergeConnectPlaylists(context, safe.playlists)
    }
}

private fun FavoriteSong.safe(): FavoriteSong = ConnectTrack(videoId, title, artist, thumbnail).safe().let {
    copy(title = it.title, artist = it.artist, thumbnail = it.artwork, addedAt = addedAt.coerceAtLeast(0))
}

internal fun mergeConnectPlaylists(current: List<Playlist>, incoming: List<Playlist>): List<Playlist> {
    val merged = current.toMutableList()
    incoming.forEach { remote ->
        val index = merged.indexOfFirst { it.id == remote.id }
        if (index < 0) merged.add(remote) else {
            val local = merged[index]
            val songs = local.songs.mapTo(HashSet(), FavoriteSong::videoId)
            merged[index] = local.copy(songs = local.songs + remote.songs.filter { songs.add(it.videoId) })
        }
    }
    return merged
}
