package com.marco.nuvox.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.coroutines.flow.first
import java.io.File

@Serializable
data class LibraryExport(
    val exportVersion: Int = 1,
    val exportedAt: Long,
    val followedArtists: List<FollowedArtist>,
    val favorites: List<FavoriteSong>,
    val playlists: List<Playlist>,
    val recents: List<RecentSong>,
    val downloads: List<DownloadedSong>
)

sealed class LibraryImportResult {
    data class Success(
        val artistsImported: Int,
        val favoritesImported: Int,
        val playlistsImported: Int,
        val recentsImported: Int,
        val downloadsRestored: Int,
        val downloadsSkipped: Int
    ) : LibraryImportResult()
    data class Error(val message: String) : LibraryImportResult()
}

/**
 * Exporta e importa la biblioteca como JSON. Vive en :core: `context: Any`
 * (en Android es el Context, en PC una carpeta o NuvoxDataStores.baseDir),
 * igual que los stores que usa.
 */
object LibraryBackup {
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true }

    suspend fun exportLibrary(context: Any): String {
        val artists = ArtistsStore.getFollowedArtists(context).first()
        val favorites = FavoritesStore.getFavorites(context).first()
        val playlists = PlaylistsStore.getPlaylists(context).first()
        val recents = RecentsStore.getRecents(context).first()
        val downloads = DownloadsStore.getDownloads(context).first()

        val export = LibraryExport(
            exportedAt = System.currentTimeMillis(),
            followedArtists = artists,
            favorites = favorites,
            playlists = playlists,
            recents = recents,
            downloads = downloads
        )
        return json.encodeToString(export)
    }

    suspend fun importLibrary(context: Any, jsonString: String): LibraryImportResult {
        val export = try {
            json.decodeFromString<LibraryExport>(jsonString)
        } catch (e: Exception) {
            return LibraryImportResult.Error("El archivo no tiene un formato válido de backup de Nuvox.")
        }

        return try {
            var artistsImported = 0
            for (artist in export.followedArtists) {
                val alreadyFollowing = ArtistsStore.getFollowedArtists(context).first()
                    .any { it.name.equals(artist.name, ignoreCase = true) }
                if (!alreadyFollowing) {
                    ArtistsStore.toggleFollow(context, artist)
                    artistsImported++
                }
            }

            var favoritesImported = 0
            for (favorite in export.favorites) {
                val alreadyFavorite = FavoritesStore.getFavorites(context).first()
                    .any { it.videoId == favorite.videoId }
                if (!alreadyFavorite) {
                    FavoritesStore.toggleFavorite(context, favorite)
                    favoritesImported++
                }
            }

            val playlistsImported = PlaylistsStore.restorePlaylists(context, export.playlists)

            for (recent in export.recents.asReversed()) {
                RecentsStore.addRecent(context, recent)
            }

            var downloadsRestored = 0
            var downloadsSkipped = 0
            for (download in export.downloads) {
                if (File(download.localPath).exists()) {
                    DownloadsStore.addDownload(context, download)
                    downloadsRestored++
                } else {
                    downloadsSkipped++
                }
            }

            LibraryImportResult.Success(
                artistsImported = artistsImported,
                favoritesImported = favoritesImported,
                playlistsImported = playlistsImported,
                recentsImported = export.recents.size,
                downloadsRestored = downloadsRestored,
                downloadsSkipped = downloadsSkipped
            )
        } catch (e: Exception) {
            LibraryImportResult.Error("Error al importar: ${e.message}")
        }
    }
}
