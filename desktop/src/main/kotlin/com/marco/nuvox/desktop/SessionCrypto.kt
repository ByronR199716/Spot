package com.marco.nuvox.desktop

import com.sun.jna.platform.win32.Crypt32Util

/**
 * Cifrado del archivo de sesión de la versión de PC.
 *
 * Usa DPAPI (`CryptProtectData` / `CryptUnprotectData`), el mismo mecanismo que
 * usa Windows para proteger credenciales. La clave la deriva el sistema a partir
 * del usuario de Windows: el archivo cifrado solo se puede descifrar por la misma
 * cuenta en la misma máquina. Así `%APPDATA%\Nuvox\session.json` (que además es
 * una carpeta Roaming) deja de contener cookies de Google en texto plano.
 *
 * Si DPAPI no está disponible o falla, [protect] devuelve `null` y el llamador
 * NO debe escribir nada: nunca se cae a texto plano (fail-closed).
 */
internal object SessionCrypto {

    /** Marca el archivo como cifrado con DPAPI (formato versionado de Nuvox). */
    val MAGIC: ByteArray = byteArrayOf(
        'N'.code.toByte(), 'U'.code.toByte(), 'V'.code.toByte(),
        'X'.code.toByte(), 'D'.code.toByte(), 'P'.code.toByte(),
        'A'.code.toByte(), 'P'.code.toByte(), 'I'.code.toByte(),
        '1'.code.toByte(), '\n'.code.toByte()
    )

    private val isWindows: Boolean =
        System.getProperty("os.name").orEmpty().startsWith("Windows", ignoreCase = true)

    fun isSupported(): Boolean = isWindows

    /** Devuelve el blob cifrado o `null` si no se pudo cifrar. */
    fun protect(plain: ByteArray): ByteArray? {
        if (!isWindows || plain.isEmpty()) return null
        return runCatching { Crypt32Util.cryptProtectData(plain) }.getOrNull()
    }

    /** Devuelve el contenido original o `null` si no se pudo descifrar. */
    fun unprotect(cipher: ByteArray): ByteArray? {
        if (!isWindows || cipher.isEmpty()) return null
        return runCatching { Crypt32Util.cryptUnprotectData(cipher) }.getOrNull()
    }
}

/** `true` si [bytes] empieza con [SessionCrypto.MAGIC]. */
internal fun ByteArray.hasSessionMagic(): Boolean {
    val magic = SessionCrypto.MAGIC
    if (size < magic.size) return false
    for (i in magic.indices) {
        if (this[i] != magic[i]) return false
    }
    return true
}
