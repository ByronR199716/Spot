package com.marco.nuvox.desktop

import java.io.File
import java.io.IOException
import java.time.Instant
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val startupKey = """HKCU:\Software\Microsoft\Windows\CurrentVersion\Run"""
private const val maxDiagnosticBytes = 256 * 1024L

internal val desktopLogFile: File get() = File(dataDir.parentFile, "logs/desktop.log")

// Keep source URLs, account details and exception messages out of this file.
@Synchronized
internal fun recordDesktopDiagnostic(
    event: String,
    cause: Throwable? = null,
    file: File = desktopLogFile
) {
    runCatching {
        file.parentFile.mkdirs()
        if (file.length() >= maxDiagnosticBytes) file.writeText("", Charsets.UTF_8)
        val detail = cause?.let { " (${it.javaClass.simpleName})" }.orEmpty()
        val singleLineEvent = event.replace(Regex("[\\r\\n]+"), " ").trim()
        file.appendText("${Instant.now()} $singleLineEvent$detail\n", Charsets.UTF_8)
    }
}

internal fun desktopStartupLauncher(): File? {
    if (!System.getProperty("os.name", "").startsWith("Windows", ignoreCase = true)) return null
    val runtime = File(System.getProperty("java.home", ""))
    return sequenceOf(
        System.getProperty("jpackage.app-path")?.let(::File),
        runtime.parentFile?.takeIf { runtime.name.equals("runtime", true) }?.resolve("Nuvox.exe")
    ).filterNotNull().firstOrNull { it.name.equals("Nuvox.exe", true) && it.isFile }
}

internal suspend fun isDesktopStartupEnabled(): Boolean = withContext(Dispatchers.IO) {
    runStartupRegistry("if (!(Get-ItemProperty -LiteralPath '$startupKey' -Name NuvoxDesktop -ErrorAction SilentlyContinue)) { exit 1 }")
}

internal suspend fun setDesktopStartup(launcher: File, enabled: Boolean): Boolean = withContext(Dispatchers.IO) {
    if (enabled) {
        runStartupRegistry(
            """
            if (!(Test-Path -LiteralPath '$startupKey')) { New-Item -Path '$startupKey' | Out-Null }
            Set-ItemProperty -LiteralPath '$startupKey' -Name NuvoxDesktop -Value ([string][char]34 + ${'$'}env:NUVOX_STARTUP_EXE + [char]34)
            """.trimIndent().replace("\n", "; "),
            launcher
        )
    } else {
        runStartupRegistry(
            "if (Get-ItemProperty -LiteralPath '$startupKey' -Name NuvoxDesktop -ErrorAction SilentlyContinue) " +
                "{ Remove-ItemProperty -LiteralPath '$startupKey' -Name NuvoxDesktop }"
        )
    }
}

private fun runStartupRegistry(script: String, launcher: File? = null): Boolean = try {
    val process = ProcessBuilder("powershell.exe", "-NoProfile", "-NonInteractive",
        "-Command", "\$ErrorActionPreference = 'Stop'; $script")
        .apply { if (launcher != null) environment()["NUVOX_STARTUP_EXE"] = launcher.absolutePath }
        .redirectOutput(ProcessBuilder.Redirect.DISCARD)
        .redirectError(ProcessBuilder.Redirect.DISCARD)
        .start()
    try {
        process.waitFor(5, TimeUnit.SECONDS) && process.exitValue() == 0
    } finally {
        if (process.isAlive) process.destroyForcibly()
    }
} catch (_: IOException) {
    false
}
