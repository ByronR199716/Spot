package com.marco.nuvox.desktop

import java.io.File
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

internal enum class DesktopLogo(val id: String, val label: String, val resource: String) {
    ORIGINAL("original", "Original", "nuvox-icon.png"),
    CINTA("cinta", "Cinta", "nuvox-icon-cinta.png"),
    ANILLOS("anillos", "Anillos", "nuvox-icon-anillos.png"),
    ONDAS("ondas", "Ondas", "nuvox-icon-ondas.png")
}

internal fun readDesktopLogo(file: File): DesktopLogo {
    val id = runCatching { file.readText().trim() }.getOrNull()
    return DesktopLogo.entries.firstOrNull { it.id == id } ?: DesktopLogo.ORIGINAL
}

internal fun saveDesktopLogo(file: File, logo: DesktopLogo): Boolean = runCatching {
    val temporary = Files.createTempFile(file.absoluteFile.parentFile.toPath(), "nuvox-logo-", ".tmp")
    try {
        temporary.toFile().writeText(logo.id)
        try {
            Files.move(temporary, file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(temporary, file.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
    } finally {
        runCatching { Files.deleteIfExists(temporary) }
    }
}.isSuccess
