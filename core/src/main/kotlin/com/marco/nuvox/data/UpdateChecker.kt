package com.marco.nuvox.data

import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.net.URI
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

data class AppUpdateInfo(
    val latestVersion: String,
    val releaseUrl: String,
    val changelog: String? = null,
    val minSupportedVersion: String? = null
)

enum class UpdatePlatform(internal val manifestKey: String) {
    ANDROID("android"),
    DESKTOP("desktop"),
    NUVOXTUBE("nuvoxtube")
}

sealed interface UpdateResult {
    data class Available(val info: AppUpdateInfo) : UpdateResult
    data object UpToDate : UpdateResult
    data object Failed : UpdateResult
}

object UpdateChecker {
    // Actualizar esta URL si el manifiesto se mueve a otro repositorio o rama.
    const val MANIFEST_URL = "https://raw.githubusercontent.com/nuvox-project/Nuvox/main/version.json"

    private const val MAX_MANIFEST_BYTES = 64L * 1024
    private val client = OkHttpClient.Builder().callTimeout(5, TimeUnit.SECONDS).build()
    private val checkedThisSession = ConcurrentHashMap.newKeySet<UpdatePlatform>()
    private val notices = UpdatePlatform.entries.associateWith { MutableStateFlow<AppUpdateInfo?>(null) }
    private val noticeMutex = Mutex()
    private val preferenceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun startupNotice(platform: UpdatePlatform) = notices.getValue(platform).asStateFlow()

    /** SpotMusic: apagado. Las versiones se avisan desde el panel de códigos, no desde el repositorio de Nuvox. */
    const val ENABLED = false

    suspend fun checkAtStartup(storageContext: Any, platform: UpdatePlatform, installedVersion: String) {
        if (!ENABLED) return
        if (!checkedThisSession.add(platform)) return
        try {
            val update = (checkNow(platform, installedVersion) as? UpdateResult.Available)?.info ?: return
            noticeMutex.withLock {
                val dismissed = store(storageContext).data.first()[dismissedKey(platform)]
                if (isAfterDismissal(update.latestVersion, dismissed)) notices.getValue(platform).value = update
            }
        } catch (e: CancellationException) {
            checkedThisSession.remove(platform)
            throw e
        } catch (_: IOException) {
            // Un fallo al leer preferencias tampoco interrumpe el inicio.
        } catch (_: IllegalStateException) {
            // El almacenamiento puede no estar disponible durante el arranque.
        }
    }

    suspend fun checkNow(platform: UpdatePlatform, installedVersion: String): UpdateResult =
        if (!ENABLED) UpdateResult.UpToDate else try {
            val info = fetchManifest(platform)
            if (compareVersions(info.latestVersion, installedVersion) > 0) UpdateResult.Available(info)
            else UpdateResult.UpToDate
        } catch (e: CancellationException) {
            throw e
        } catch (_: IOException) {
            UpdateResult.Failed
        } catch (_: IllegalArgumentException) {
            UpdateResult.Failed
        } catch (_: IllegalStateException) {
            UpdateResult.Failed
        }

    fun closeStartupNotice(platform: UpdatePlatform) {
        notices.getValue(platform).value = null
    }

    fun dismiss(storageContext: Any, platform: UpdatePlatform, info: AppUpdateInfo) {
        preferenceScope.launch {
            noticeMutex.withLock {
                val notice = notices.getValue(platform)
                if (notice.value?.let { compareVersions(it.latestVersion, info.latestVersion) <= 0 } == true) {
                    notice.value = null
                }
                try {
                    val key = dismissedKey(platform)
                    store(storageContext).edit { preferences ->
                        if (isAfterDismissal(info.latestVersion, preferences[key])) preferences[key] = info.latestVersion
                    }
                } catch (_: IOException) {
                    // El aviso se cierra aunque el almacenamiento local falle.
                } catch (_: IllegalStateException) {
                    // El aviso también se cierra si DataStore no está disponible.
                }
            }
        }
    }

    private fun store(context: Any) = NuvoxDataStores.get(context, "nuvox_updates")
    private fun dismissedKey(platform: UpdatePlatform) =
        stringPreferencesKey("dismissedUpdateVersion_${platform.manifestKey}")

    private suspend fun fetchManifest(platform: UpdatePlatform): AppUpdateInfo = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(MANIFEST_URL).header("Accept", "application/json").build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            val source = response.body?.source() ?: throw IOException("Respuesta vacía")
            if (source.request(MAX_MANIFEST_BYTES + 1)) throw IOException("Manifiesto demasiado grande")
            parseManifest(source.readUtf8(), platform)
        }
    }

    internal fun parseManifest(text: String, platform: UpdatePlatform): AppUpdateInfo {
        val root = Json.parseToJsonElement(text) as? JsonObject ?: error("Manifiesto inválido")
        val platformEntry = root[platform.manifestKey]
        val entry = when {
            platformEntry != null -> platformEntry as? JsonObject ?: error("Bloque de plataforma inválido")
            platform == UpdatePlatform.NUVOXTUBE -> error("Falta el bloque nuvoxtube")
            else -> root
        }
        val latestVersion = entry.manifestString("latestVersion") ?: error("Falta latestVersion")
        val releaseUrl = entry.manifestString("releaseUrl") ?: error("Falta releaseUrl")
        val minVersion = entry.manifestString("minSupportedVersion")
        val latest = parseVersion(latestVersion)
        if (minVersion != null) require(parseVersion(minVersion) <= latest)
        val release = URI.create(releaseUrl)
        require(
            release.scheme.equals("https", ignoreCase = true) && release.userInfo == null &&
                release.host?.lowercase() in setOf("github.com", "objects.githubusercontent.com", "release-assets.githubusercontent.com")
        ) { "URL de release inválida" }
        return AppUpdateInfo(latestVersion, releaseUrl, entry.manifestString("changelog"), minVersion)
    }

    private fun JsonObject.manifestString(key: String): String? {
        val value = get(key) ?: return null
        if (value == JsonNull) return null
        require(value is JsonPrimitive && value.isString) { "Campo inválido: $key" }
        return value.content.trim().takeIf { it.isNotEmpty() }
    }

    internal fun compareVersions(first: String, second: String): Int = parseVersion(first).compareTo(parseVersion(second))

    internal fun isAfterDismissal(latest: String, dismissed: String?): Boolean =
        dismissed == null || runCatching { compareVersions(latest, dismissed) > 0 }.getOrDefault(true)

    private val versionPattern = Regex(
        """^[vV]?(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)(?:-([0-9A-Za-z-]+(?:\.[0-9A-Za-z-]+)*))?(?:\+[0-9A-Za-z-]+(?:\.[0-9A-Za-z-]+)*)?$"""
    )

    private fun parseVersion(version: String): SemanticVersion {
        val match = requireNotNull(versionPattern.matchEntire(version.trim())) { "Versión inválida" }
        val prerelease = match.groupValues[4].takeIf { it.isNotEmpty() }?.split('.').orEmpty()
        require(prerelease.none { it.length > 1 && it.startsWith('0') && it.all(Char::isDigit) })
        return SemanticVersion(match.groupValues.subList(1, 4), prerelease)
    }

    private class SemanticVersion(val numbers: List<String>, val prerelease: List<String>) : Comparable<SemanticVersion> {
        override fun compareTo(other: SemanticVersion): Int {
            for (index in numbers.indices) {
                val comparison = compareNumeric(numbers[index], other.numbers[index])
                if (comparison != 0) return comparison
            }
            if (prerelease.isEmpty() || other.prerelease.isEmpty()) {
                return prerelease.isEmpty().compareTo(other.prerelease.isEmpty())
            }
            for ((first, second) in prerelease.zip(other.prerelease)) {
                val firstNumeric = first.all(Char::isDigit)
                val secondNumeric = second.all(Char::isDigit)
                val comparison = when {
                    firstNumeric && secondNumeric -> compareNumeric(first, second)
                    firstNumeric != secondNumeric -> secondNumeric.compareTo(firstNumeric)
                    else -> first.compareTo(second)
                }
                if (comparison != 0) return comparison
            }
            return prerelease.size.compareTo(other.prerelease.size)
        }
    }

    private fun compareNumeric(first: String, second: String): Int =
        if (first.length != second.length) first.length.compareTo(second.length) else first.compareTo(second)
}
