package com.marco.nuvox.desktop

import com.marco.nuvox.player.LyricsTranslationCache
import com.marco.nuvox.player.LyricsTranslationEngine
import com.marco.nuvox.player.LyricsTranslationUnavailable
import com.marco.nuvox.player.LyricsTranslator
import com.optimaize.langdetect.LanguageDetectorBuilder
import com.optimaize.langdetect.ngram.NgramExtractors
import com.optimaize.langdetect.profiles.LanguageProfileReader
import java.io.File
import java.io.IOException
import java.nio.file.Files
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withTimeoutOrNull
import org.jsoup.Jsoup

private val windows = System.getProperty("os.name").startsWith("Windows", ignoreCase = true)

internal class DesktopLyricsTranslation(
    private val invoke: suspend (List<String>, String) -> String = ::runApertium
) : LyricsTranslationEngine {
    override val cacheNamespace = "apertium-local-html-v1"
    override val languages = listOf("es", "en", "pt", "fr")

    private val detector by lazy {
        LanguageDetectorBuilder.create(NgramExtractors.standard())
            .withProfiles(LanguageProfileReader().readAllBuiltIn()).build()
    }

    override suspend fun detectLanguage(sample: String): String? =
        detector.detect(sample).orNull()?.language

    override suspend fun translateLines(lines: List<String>, source: String, target: String): List<String> {
        val modes = when (source to target) {
            "en" to "es" -> listOf("eng-spa", "en-es")
            "es" to "en" -> listOf("spa-eng", "es-en")
            "pt" to "es" -> listOf("por-spa", "pt-es")
            "es" to "pt" -> listOf("spa-por", "es-pt")
            "fr" to "es" -> listOf("fra-spa", "fr-es")
            "es" to "fr" -> listOf("spa-fra", "es-fr")
            else -> throw LyricsTranslationUnavailable("Apertium admite inglés, portugués y francés desde o hacia español.")
        }
        val input = lines.joinToString("\n") {
            "<p>" + it.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;") + "</p>"
        }
        val output = invoke(modes, input)
        return Jsoup.parseBodyFragment(output).select("p").map { it.text() }
    }
}

internal fun resolveBundledApertiumRoot(resourcesDir: String?, launcherPath: String?, javaHome: String?): File? {
    fun absoluteFile(path: String?): File? = path?.takeIf(String::isNotBlank)?.let(::File)?.takeIf(File::isAbsolute)

    val resources = absoluteFile(resourcesDir)
    val launcher = absoluteFile(launcherPath)
    val runtime = absoluteFile(javaHome)?.takeIf { it.name.equals("runtime", ignoreCase = true) }
    val candidates = listOfNotNull(
        resources,
        launcher?.parentFile?.resolve("app/resources"),
        runtime?.parentFile?.resolve("app/resources"),
        resources?.resolve("windows-x64")
    )
    return candidates.asSequence().map { it.resolve("apertium") }
        .firstOrNull { it.resolve("bin/apertium-transfer.exe").isFile }
}

private suspend fun runApertium(modes: List<String>, input: String): String {
    val bundled = if (windows && System.getenv("NUVOX_APERTIUM_HOME").isNullOrBlank()) {
        resolveBundledApertiumRoot(
            System.getProperty("compose.application.resources.dir"),
            System.getProperty("jpackage.app-path"),
            System.getProperty("java.home")
        )?.let(::DesktopBundledApertium)
    } else null
    bundled?.let { engine ->
        val mode = modes.firstOrNull(engine::hasMode)
        if (mode != null) return engine.translate(mode, input)
    }

    val command = apertiumCommand()
    val installed = try {
        callApertium(command, listOf("-l"), "")
    } catch (_: IOException) {
        null
    }
    if (installed == null) {
        val message = when {
            bundled != null -> "El Apertium incluido en SpotMusic no tiene el par de idiomas ${modes.first()}. Instala ese par en WSL o en Apertium portátil."
            command.directory != null -> "No se pudo abrir Apertium portátil. Revisa la instalación y Git Bash."
            windows -> "Configura Apertium portátil o instalalo en WSL para traducir sin conexión."
            else -> "Instala Apertium para traducir sin conexión."
        }
        throw LyricsTranslationUnavailable(message)
    }
    val available = installed.lineSequence().map(String::trim).toSet()
    val mode = modes.firstOrNull { it in available }
        ?: throw LyricsTranslationUnavailable("Instala el par de idiomas de Apertium (${modes.first()}).")
    val arguments = listOf("-u", "-f", "html", mode)
    val result = if (command.directory == null) callApertium(command, arguments, input)
        else translatePortable(command, arguments, input)
    return result?.takeIf(String::isNotBlank)
        ?: throw LyricsTranslationUnavailable("Apertium no pudo traducir la letra. Revisa la instalación del par.")
}

private data class ApertiumCommand(val prefix: List<String>, val directory: File? = null)

private fun apertiumCommand(): ApertiumCommand {
    if (!windows) return ApertiumCommand(listOf("apertium"))
    val home = System.getenv("NUVOX_APERTIUM_HOME")?.takeIf(String::isNotBlank)
        ?: return ApertiumCommand(listOf("wsl.exe", "--exec", "apertium"))
    val root = File(home)
    if (!root.isAbsolute || !File(root, "bin/apertium").isFile || !File(root, "share/apertium/modes").isDirectory) {
        throw LyricsTranslationUnavailable("NUVOX_APERTIUM_HOME tiene que apuntar a la carpeta de Apertium portátil.")
    }
    val configuredBash = System.getenv("NUVOX_APERTIUM_BASH")?.takeIf(String::isNotBlank)
    val candidates = if (configuredBash != null) listOf(File(configuredBash)) else listOfNotNull(
        System.getenv("ProgramFiles")?.let { File(it, "Git/bin/bash.exe") },
        System.getenv("LOCALAPPDATA")?.let { File(it, "Programs/Git/bin/bash.exe") }
    )
    val bash = candidates.firstOrNull { it.isAbsolute && it.isFile }
        ?: throw LyricsTranslationUnavailable("Instala Git for Windows o indica la ruta de Git Bash en NUVOX_APERTIUM_BASH.")
    val script = "export PATH=./bin:\$PATH APERTIUM_PATH=./bin APERTIUM_TRANSFUSE=no LC_ALL=C LANG=C; " +
        "exec bash -o pipefail ./bin/apertium -d ./share/apertium \"\$@\""
    return ApertiumCommand(listOf(bash.path, "--noprofile", "--norc", "-c", script, "apertium"), root)
}

private suspend fun translatePortable(command: ApertiumCommand, arguments: List<String>, input: String): String? {
    // The Windows HTML formatter requires filenames for this portable build.
    val scratch = Files.createTempDirectory("nuvox-apertium-").toFile()
    val original = File(scratch, "input.html")
    val translated = File(scratch, "output.html")
    return try {
        original.writeText(input)
        val paths = listOf(original, translated).map { it.absolutePath.replace('\\', '/') }
        callApertium(command, arguments + paths, "") ?: return null
        if (translated.isFile && translated.length() in 1..MAX_APERTIUM_OUTPUT.toLong()) translated.readText()
        else null
    } finally {
        original.delete()
        translated.delete()
        scratch.delete()
    }
}

internal const val MAX_APERTIUM_OUTPUT = 256 * 1024

private suspend fun callApertium(command: ApertiumCommand, arguments: List<String>, input: String): String? =
    withTimeoutOrNull(25_000) {
        coroutineScope {
            val builder = ProcessBuilder(command.prefix + arguments).directory(command.directory)
                .redirectError(ProcessBuilder.Redirect.DISCARD)
            if (command.directory != null) builder.environment().remove("BASH_ENV")
            val process = builder.start()
            try {
                val writer = async(Dispatchers.IO) {
                    process.outputStream.bufferedWriter(Charsets.UTF_8).use { it.write(input) }
                }
                val reader = async(Dispatchers.IO) {
                    process.inputStream.use { it.readNBytes(MAX_APERTIUM_OUTPUT + 1) }
                }
                // Read before waiting so an unexpected volume of output cannot fill the pipe.
                val bytes = reader.await()
                if (bytes.size > MAX_APERTIUM_OUTPUT) return@coroutineScope null
                if (runInterruptible(Dispatchers.IO) { process.waitFor() } != 0) return@coroutineScope null
                writer.await()
                bytes.toString(Charsets.UTF_8).trimStart('\uFEFF')
            } finally {
                if (process.isAlive) {
                    process.descendants().use { descendants -> descendants.forEach { it.destroyForcibly() } }
                    process.destroyForcibly()
                }
            }
        }
    }

internal fun desktopLyricsCacheDirectory(): File {
    val root = System.getenv("LOCALAPPDATA") ?: File(System.getProperty("user.home"), ".cache").path
    return File(root, "SpotMusic/lyrics-translations")
}

internal val desktopLyricsTranslator by lazy {
    LyricsTranslator(DesktopLyricsTranslation(), LyricsTranslationCache(desktopLyricsCacheDirectory()))
}
