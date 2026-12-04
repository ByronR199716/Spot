package com.marco.nuvox.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import java.io.File

@Serializable
data class LibraryExport(
    val exportVersion: Int,
    val exportedAt: Long,
    val followedArtists: List<FollowedArtist>,
    val favorites: List<FavoriteSong>,
    val playlists: List<Playlist>,
    val recents: List<RecentSong>,
    val downloads: List<DownloadedSong>,
    val podcasts: List<FollowedPodcast> = emptyList()
)

sealed class LibraryImportResult {
    data class Success(
        val artistsImported: Int,
        val favoritesImported: Int,
        val playlistsImported: Int,
        val recentsImported: Int,
        val downloadsRestored: Int,
        val downloadsSkipped: Int,
        val podcastsImported: Int,
        val failedSections: List<String>
    ) : LibraryImportResult() {
        fun summary(): String {
            val result = "Restaurados: $playlistsImported playlists, $favoritesImported favoritos, " +
                "$artistsImported artistas, $podcastsImported podcasts, $recentsImported recientes y " +
                "$downloadsRestored descargas. Descargas omitidas: $downloadsSkipped."
            return if (failedSections.isEmpty()) result
            else "Importación parcial. $result Secciones con errores: ${failedSections.joinToString()}."
        }
    }
    data class Error(val message: String) : LibraryImportResult()
}

/**
 * Exporta e importa la biblioteca como JSON. Vive en :core: `context: Any`
 * (en Android es el Context, en PC una carpeta o NuvoxDataStores.baseDir),
 * igual que los stores que usa.
 */
object LibraryBackup {
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true }
    private const val VERSION = 2

    suspend fun exportLibrary(context: Any): String {
        val artists = ArtistsStore.getFollowedArtists(context).first()
        val favorites = FavoritesStore.getFavorites(context).first()
        val playlists = PlaylistsStore.getPlaylists(context).first()
        val recents = RecentsStore.getRecents(context).first()
        val downloads = DownloadsStore.getDownloads(context).first()
        val podcasts = PodcastsStore.getFollowedPodcasts(context).first()

        val export = LibraryExport(
            exportVersion = VERSION,
            exportedAt = System.currentTimeMillis(),
            followedArtists = artists,
            favorites = favorites,
            playlists = playlists,
            recents = recents,
            downloads = downloads,
            podcasts = podcasts
        )
        return json.encodeToString(export)
    }

    suspend fun importLibrary(
        context: Any,
        jsonString: String,
        downloadsDir: File,
        additionalDownloadDirs: List<File> = emptyList()
    ): LibraryImportResult {
        val export = try {
            decodeBackup(jsonString)
        } catch (e: Exception) {
            return LibraryImportResult.Error("El archivo no tiene un formato válido de backup de SpotMusic.")
        }

        val failedSections = mutableListOf<String>()
        suspend fun restore(name: String, action: suspend () -> Int): Int = try {
            action()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            failedSections += name
            0
        }

        val artists = restore("artistas") { ArtistsStore.restoreArtists(context, export.followedArtists) }
        val favorites = restore("favoritos") { FavoritesStore.restoreFavorites(context, export.favorites) }
        val playlists = restore("playlists") { PlaylistsStore.restorePlaylists(context, export.playlists) }
        val podcasts = restore("podcasts") { PodcastsStore.restorePodcasts(context, export.podcasts) }
        val recents = restore("historial") { RecentsStore.restoreRecents(context, export.recents) }
        var restored = 0
        var skipped = 0
        if (export.downloads.isNotEmpty()) restore("descargas") {
            val roots = (listOf(downloadsDir) + additionalDownloadDirs).map { it.canonicalFile.toPath() }
            for (download in export.downloads.distinctBy { it.videoId to it.isVideo }) {
                val local = File(download.localPath).canonicalFile
                if (local.isFile && roots.any { local.toPath().startsWith(it) }) {
                    if (DownloadsStore.restoreDownload(context, download.copy(localPath = local.path))) restored++
                } else skipped++
            }
            restored
        }
        return LibraryImportResult.Success(artists, favorites, playlists, recents, restored, skipped, podcasts, failedSections)
    }

    internal fun decodeBackup(raw: String): LibraryExport {
        val root = json.parseToJsonElement(raw).jsonObject
        if (root["app"] == JsonPrimitive("Nuvox") && root["version"] == JsonPrimitive(1)) {
            return LibraryExport(
                exportVersion = 1,
                exportedAt = root.getValue("exportedAt").jsonPrimitive.long,
                followedArtists = decodeLegacyList(root, "artists_raw"),
                favorites = decodeLegacyList(root, "favorites_raw"),
                playlists = decodeLegacyList(root, "playlists_raw"),
                recents = decodeLegacyList(root, "recents_raw"),
                downloads = emptyList(),
                podcasts = decodeLegacyList(root, "podcasts_raw")
            )
        }
        // El exportador Desktop original omitía exportVersion cuando valía 1.
        val version = root["exportVersion"]?.jsonPrimitive?.intOrNull
        require(if ("exportVersion" in root) version == 1 || version == VERSION else "app" !in root)
        val versioned = JsonObject(root + ("exportVersion" to JsonPrimitive(version ?: 1)))
        return json.decodeFromJsonElement<LibraryExport>(versioned)
    }

    private inline fun <reified T> decodeLegacyList(root: JsonObject, key: String): List<T> {
        val value = root.getValue(key).jsonPrimitive
        require(value.isString)
        return json.decodeFromString(value.content)
    }
}
