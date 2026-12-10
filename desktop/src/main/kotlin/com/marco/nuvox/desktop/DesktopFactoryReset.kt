package com.marco.nuvox.desktop

import com.marco.nuvox.data.JsonFileKeyValueStore
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.nio.file.StandardOpenOption.CREATE_NEW
import java.util.UUID
import java.util.concurrent.TimeUnit

internal data class DesktopResetDownload(val id: String, val path: String)

internal data class DesktopResetResult(val failures: Int, val keptDownloads: Boolean) {
    val message: String
        get() = when {
            failures > 0 -> "El restablecimiento quedó incompleto. No se pudieron eliminar $failures elementos. Revisa los archivos y vuelve a intentarlo."
            keptDownloads -> "Se restablecieron los datos de SpotMusic. Se conservaron las descargas locales."
            else -> "Se restablecieron los datos de SpotMusic y se borraron las descargas locales."
        }
}

private const val audioIndex = "downloads_prefs.preferences_pb"
private const val tubeIndex = "tube_library.json"
private const val tubeDownloadsKey = "desktop_downloads"
private val downloadExtensions = setOf("m4a", "webm", "mp4", "mkv", "mp3", "opus")
private val profileFiles = setOf("session.json", "session.json.tmp", "cookies.txt", "desktop_theme.txt", "desktop_logo.txt",
    "later_episodes.json", "play_stats.json", "play_stats.json.tmp", "nuvox_podcast_ids.json", "nuvox_episode_progress.json")

/** Runs before opening any stores or controllers. Only Nuvox-owned locations and registered media are considered. */
internal fun resetDesktopData(
    profile: Path,
    translationCache: Path,
    includeDownloads: Boolean,
    downloads: List<DesktopResetDownload> = emptyList()
): DesktopResetResult {
    val root = profile.toAbsolutePath().normalize()
    val storeDir = root.resolve("datastore")
    var failures = 0
    fun attempt(action: () -> Unit) {
        try { action() } catch (_: IOException) { failures++ } catch (_: SecurityException) { failures++ }
    }
    if (!isOwnedDirectory(root) || (Files.exists(storeDir, NOFOLLOW_LINKS) && !isOwnedDirectory(storeDir))) {
        return DesktopResetResult(1, true)
    }
    if (includeDownloads) {
        val preferences = storeDir.resolve("desktop_playback.json")
        val custom = if (Files.isRegularFile(preferences, NOFOLLOW_LINKS)) {
            JsonFileKeyValueStore(preferences.toFile()).getString("downloadFolder")?.let { File(it).toPath() }
        } else null
        val allowed = listOfNotNull(root.resolve("downloads"), root.resolve("Tube"), custom, custom?.resolve("Tube"))
            .filter(Path::isAbsolute).map(Path::normalize).toSet()
        downloads.distinctBy { it.path }.forEach { download ->
            attempt {
                val path = File(download.path).toPath()
                if (Files.notExists(path, NOFOLLOW_LINKS)) return@attempt
                val name = path.fileName?.toString().orEmpty()
                if (!path.isAbsolute || path != path.normalize() || path.parent !in allowed ||
                    name.substringBeforeLast('.') != download.id || name.substringAfterLast('.').lowercase() !in downloadExtensions ||
                    !Files.isRegularFile(path, NOFOLLOW_LINKS) || !isOwnedDirectory(path.parent)) {
                    throw IOException("Ruta de descarga fuera de una carpeta administrada.")
                }
                Files.deleteIfExists(path)
            }
        }
    }
    val keepDownloads = !includeDownloads || failures > 0
    if (Files.isDirectory(storeDir, NOFOLLOW_LINKS)) attempt {
        Files.newDirectoryStream(storeDir).use { entries ->
            for (path in entries) {
                val name = path.fileName.toString()
                if (keepDownloads && name == audioIndex) continue
                if (keepDownloads && name == tubeIndex && Files.isRegularFile(path, NOFOLLOW_LINKS)) {
                    attempt {
                        val store = JsonFileKeyValueStore(path.toFile())
                        val saved = store.getString(tubeDownloadsKey)
                        store.edit {
                            clear()
                            if (saved != null) putString(tubeDownloadsKey, saved)
                        }
                    }
                } else if (name.endsWith(".preferences_pb") || name.endsWith(".preferences_pb.tmp") ||
                    name.endsWith(".json") || name.endsWith(".json.corrupto") ||
                    (name.startsWith("nuvox-prefs-") && name.endsWith(".tmp"))) {
                    attempt { deleteOwnedFile(path) }
                }
            }
        }
    }
    profileFiles.forEach { name -> attempt { deleteOwnedFile(root.resolve(name)) } }
    attempt {
        Files.newDirectoryStream(root) { path ->
            val name = path.fileName.toString()
            name.endsWith(".tmp") && (name.startsWith("nuvox-theme-") || name.startsWith("nuvox-logo-"))
        }.use { entries -> entries.forEach(::deleteOwnedFile) }
    }
    attempt { clearOwnedFlatDirectory(root.resolve("logs")) }
    attempt { clearOwnedFlatDirectory(translationCache.toAbsolutePath().normalize()) }
    return DesktopResetResult(failures, keepDownloads)
}

private fun isOwnedDirectory(path: Path): Boolean =
    Files.isDirectory(path, NOFOLLOW_LINKS) && path.toRealPath() == path

private fun deleteOwnedFile(path: Path) {
    if (Files.notExists(path, NOFOLLOW_LINKS)) return
    if (Files.isDirectory(path, NOFOLLOW_LINKS)) throw IOException("Se esperaba un archivo.")
    Files.deleteIfExists(path)
}

private fun clearOwnedFlatDirectory(path: Path) {
    if (Files.notExists(path, NOFOLLOW_LINKS)) return
    if (!isOwnedDirectory(path)) throw IOException("La carpeta no es una ubicación local de SpotMusic.")
    Files.newDirectoryStream(path).use { entries -> entries.forEach(::deleteOwnedFile) }
    Files.delete(path)
}

private const val resetTokenEnvironment = "NUVOX_FACTORY_RESET"
private fun resetFile(root: Path, token: UUID, extension: String) = root.resolve(".factory-reset-$token.$extension")

/** The replacement waits for this process to exit so no in-memory store can write old data back. */
internal fun reopenForDesktopReset(profile: Path, includeDownloads: Boolean, downloads: List<DesktopResetDownload>) {
    val root = profile.toAbsolutePath().normalize()
    if (!isOwnedDirectory(root)) throw IOException("Carpeta de SpotMusic no disponible.")
    val token = UUID.randomUUID()
    val requestFile = resetFile(root, token, "json")
    val argsFile = resetFile(root, token, "args")
    try {
        val items = JSONArray()
        if (includeDownloads) downloads.forEach { items.put(JSONObject().put("id", it.id).put("path", it.path)) }
        Files.writeString(requestFile, JSONObject().put("pid", ProcessHandle.current().pid())
            .put("includeDownloads", includeDownloads).put("downloads", items).toString(), CREATE_NEW)
        val command = desktopStartupLauncher()?.let { listOf(it.absolutePath) } ?: run {
            val javaBin = File(System.getProperty("java.home"), "bin")
            val java = File(javaBin, "javaw.exe").takeIf(File::isFile) ?: File(javaBin, "java")
            val properties = listOf("compose.application.resources.dir", "nuvox.desktop.version", "nuvox.mpv.userAgent")
                .mapNotNull { name -> System.getProperty(name)?.let { "-D$name=$it" } }
            val args = properties + listOf("-cp", System.getProperty("java.class.path"), "com.marco.nuvox.desktop.MainKt")
            Files.writeString(argsFile, args.joinToString("\n") { argument ->
                "\"" + argument.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
            }, Charsets.UTF_8, CREATE_NEW)
            listOf(java.absolutePath, "@$argsFile")
        }
        ProcessBuilder(command).apply {
            environment()[resetTokenEnvironment] = token.toString()
            redirectOutput(ProcessBuilder.Redirect.DISCARD)
            redirectError(ProcessBuilder.Redirect.DISCARD)
        }.start()
    } catch (error: Exception) {
        runCatching { Files.deleteIfExists(requestFile) }
        runCatching { Files.deleteIfExists(argsFile) }
        throw IOException("No se pudo volver a abrir SpotMusic.", error)
    }
}

internal fun completePendingDesktopReset(profile: Path, translationCache: Path): DesktopResetResult? {
    val rawToken = System.getenv(resetTokenEnvironment) ?: return null
    val root = profile.toAbsolutePath().normalize()
    return try {
        val token = UUID.fromString(rawToken)
        val request = resetFile(root, token, "json")
        if (!isOwnedDirectory(root) || !Files.isRegularFile(request, NOFOLLOW_LINKS)) return DesktopResetResult(1, true)
        val data = JSONObject(Files.readString(request))
        ProcessHandle.of(data.getLong("pid")).ifPresent { it.onExit().get(30, TimeUnit.SECONDS) }
        Files.delete(request)
        Files.deleteIfExists(resetFile(root, token, "args"))
        val items = data.getJSONArray("downloads")
        val downloads = List(items.length()) { i ->
            val item = items.getJSONObject(i)
            DesktopResetDownload(item.getString("id"), item.getString("path"))
        }
        resetDesktopData(root, translationCache, data.getBoolean("includeDownloads"), downloads)
    } catch (_: Exception) {
        DesktopResetResult(1, true)
    }
}
