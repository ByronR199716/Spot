package com.marco.nuvox.desktop

import com.marco.nuvox.player.LyricsTranslationUnavailable
import java.io.File
import java.io.IOException
import java.nio.file.Files
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

internal class DesktopBundledApertium(private val root: File) {
    fun hasMode(mode: String): Boolean {
        if (!supports(mode)) return false
        // Use the same stages and model paths as translation. The source HTML is created at runtime.
        return pipeline(mode, "").flatten().all { argument ->
            val file = File(argument)
            !file.isAbsolute || file.isFile
        }
    }

    suspend fun translate(mode: String, input: String): String {
        require(supports(mode))
        val output = try {
            withTimeoutOrNull(25_000) {
                withContext(Dispatchers.IO) {
                    val source = Files.createTempFile("nuvox-apertium-", ".html")
                    try {
                        Files.writeString(source, input)
                        translateFile(mode, source.toFile())
                    } finally {
                        Files.deleteIfExists(source)
                    }
                }
            }
        } catch (_: IOException) {
            null
        }
        return output?.takeIf(String::isNotBlank)
            ?: throw LyricsTranslationUnavailable("Apertium incluido no pudo traducir la letra. Revisa la instalación de SpotMusic.")
    }

    private suspend fun translateFile(mode: String, source: File): String? = coroutineScope {
        val processes = ProcessBuilder.startPipeline(pipeline(mode, source.absolutePath).map { arguments ->
            ProcessBuilder(arguments).directory(root).redirectError(ProcessBuilder.Redirect.DISCARD).apply {
                environment()["LC_ALL"] = "C"
                environment()["LANG"] = "C"
            }
        })
        try {
            processes.first().outputStream.close()
            val reader = async(Dispatchers.IO) {
                processes.last().inputStream.use { it.readNBytes(MAX_APERTIUM_OUTPUT + 1) }
            }
            val bytes = reader.await()
            if (bytes.size > MAX_APERTIUM_OUTPUT || processes.any { runInterruptible { it.waitFor() } != 0 }) {
                return@coroutineScope null
            }
            bytes.toString(Charsets.UTF_8).trimStart('\uFEFF')
        } finally {
            processes.filter(Process::isAlive).forEach(Process::destroyForcibly)
        }
    }

    // Debian apertium-eng-spa 0.8.1 defines these two pipelines. The Windows 3.10
    // driver adds word-boundary stages and uses -n to suppress unknown-word marks.
    private fun pipeline(mode: String, sourcePath: String): List<List<String>> {
        fun model(file: String) = File(root, "share/apertium/apertium-eng-spa/$file").absolutePath
        fun stage(command: String, vararg args: String) =
            listOf(File(root, "bin/$command.exe").absolutePath, *args)

        return buildList {
            add(stage("apertium-deshtml", sourcePath))
            add(stage("lt-proc", model("$mode.automorf.bin")))
            add(stage("apertium-wblank-attach"))
            add(stage("apertium-tagger", "-g", model("$mode.prob")))
            add(stage("apertium-pretransfer"))
            if (mode == "eng-spa") {
                add(stage("apertium-transfer", "-n",
                    model("apertium-eng-spa.eng-spa.genitive.t1x"), model("eng-spa.genitive.bin")))
            }
            add(stage("lt-proc", "-b", model("$mode.autobil.bin")))
            add(stage("lrx-proc", "-m", model("$mode.autolex.bin")))
            add(stage("apertium-transfer", "-b", model("apertium-eng-spa.$mode.t1x"), model("$mode.t1x.bin")))
            add(stage("apertium-interchunk", model("apertium-eng-spa.$mode.t2x"), model("$mode.t2x.bin")))
            add(stage("apertium-postchunk", model("apertium-eng-spa.$mode.t3x"), model("$mode.t3x.bin")))
            add(stage("apertium-wblank-detach"))
            add(stage("lt-proc", "-n", model("$mode.autogen.bin")))
            add(stage("lt-proc", "-p", model("$mode.autopgen.bin")))
            add(stage("apertium-rehtml"))
        }
    }

    companion object {
        fun supports(mode: String) = mode == "eng-spa" || mode == "spa-eng"
    }
}
