package com.marco.nuvox.data

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Seguridad transparente de Nuvox:
 * - Cifra automáticamente en segundo plano las cookies de sesión (AES-256-GCM con Android Keystore).
 * - Oculta tokens y cookies sensibles en Logcat cuando los logs de depuración están activos.
 */
object AppSecurity {

    private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
    private const val KEY_ALIAS = "nuvox_master_aes_key_v1"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val GCM_TAG_LENGTH = 128
    private const val CIPHER_PREFIX = "ENCv1:"

    private val SENSITIVE_COOKIE_REGEX = Regex(
        """((?:SAPISID|__Secure-3PAPISID|__Secure-1PAPISID|SSID|HSID|SID|APISID|LOGIN_INFO|VISITOR_INFO1_LIVE)=)([^;\s"']+)""",
        RegexOption.IGNORE_CASE
    )
    private val AUTH_HEADER_REGEX = Regex(
        """(SAPISIDHASH\s+)([^\s"']+)""",
        RegexOption.IGNORE_CASE
    )

    @Synchronized
    private fun getOrCreateSecretKey(): SecretKey {
        val keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        val existingKey = keyStore.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry
        if (existingKey != null) return existingKey.secretKey

        val keyGenerator = KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES,
            KEYSTORE_PROVIDER
        )
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .build()

        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }

    internal fun isEncrypted(value: String): Boolean = value.startsWith(CIPHER_PREFIX)

    fun encrypt(plainText: String?): String? {
        if (plainText.isNullOrEmpty()) return plainText
        if (isEncrypted(plainText)) return plainText
        return encryptPlaintext(plainText)
    }

    internal fun encryptPlaintext(plainText: String): String? =
        runCatching {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateSecretKey())
            val iv = cipher.iv
            val encryptedBytes = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))

            val ivBase64 = Base64.encodeToString(iv, Base64.NO_WRAP)
            val dataBase64 = Base64.encodeToString(encryptedBytes, Base64.NO_WRAP)
            "$CIPHER_PREFIX$ivBase64:$dataBase64"
        }.getOrNull()

    fun decrypt(cipherText: String?): String? {
        if (cipherText.isNullOrEmpty()) return cipherText
        if (!isEncrypted(cipherText)) return cipherText

        return runCatching {
            val payload = cipherText.removePrefix(CIPHER_PREFIX)
            val parts = payload.split(":", limit = 2)
            if (parts.size != 2) return null

            val iv = Base64.decode(parts[0], Base64.NO_WRAP)
            val encryptedBytes = Base64.decode(parts[1], Base64.NO_WRAP)

            val cipher = Cipher.getInstance(TRANSFORMATION)
            val spec = GCMParameterSpec(GCM_TAG_LENGTH, iv)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateSecretKey(), spec)
            String(cipher.doFinal(encryptedBytes), Charsets.UTF_8)
        }.getOrNull()
    }

    fun sanitizeLogMessage(message: String): String {
        return message
            .replace(SENSITIVE_COOKIE_REGEX) { "${it.groupValues[1]}***REDACTED***" }
            .replace(AUTH_HEADER_REGEX) { "${it.groupValues[1]}***REDACTED***" }
    }
}
