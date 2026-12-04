package com.marco.nuvox.ui

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlin.coroutines.cancellation.CancellationException

data class UpdateInfo(
    val versionName: String,
    val notes: String,
    val releaseUrl: String,
    val apkUrl: String?
)

/** Resultado de un chequeo manual (botón "Buscar actualizaciones" de Ajustes). */
sealed interface UpdateResult {
    data class Available(val info: UpdateInfo) : UpdateResult
    data object UpToDate : UpdateResult
    data object Failed : UpdateResult
}

/**
 * Consulta la última release de GitHub y avisa si hay una versión más nueva que la instalada.
 * Autocontenido: usa solo HttpURLConnection + org.json (sin dependencias nuevas).
 *
 * "Más tarde" / "Omitir": el diálogo debe llamar a [skipVersion] con info.versionName.
 * Esa versión no vuelve a avisarse sola; si sale una más nueva, avisa de nuevo.
 * El chequeo manual ([checkNow]) ignora la versión omitida.
 */
object UpdateChecker {
    // TODO: completar con tu repo real, por ejemplo "tuUsuario/tuRepo".
    // Mientras tenga el valor de ejemplo, el chequeo no hace nada.
    private const val GITHUB_REPO = "TU_USUARIO/TU_REPO"

    private const val PREFS = "nuvox_ui_prefs"
    private const val KEY_LAST_CHECK = "update_last_check"
    private const val KEY_SKIPPED = "update_skipped_version"
    private const val CHECK_INTERVAL_MS = 12L * 60 * 60 * 1000

    @Volatile
    private var checkedThisSession = false

    internal fun isConfigured(): Boolean = GITHUB_REPO.isNotBlank() && GITHUB_REPO != "TU_USUARIO/TU_REPO"

    private fun prefs(context: Context): SharedPreferences =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /**
     * Chequeo automático (una vez por sesión y como máximo cada 12 h).
     * La hora del último chequeo se guarda SOLO si GitHub respondió: si no había
     * internet, se vuelve a intentar en la próxima apertura de la app.
     */
    suspend fun checkIfDue(context: Context): UpdateInfo? {
        if (!isConfigured()) return null
        if (checkedThisSession) return null
        checkedThisSession = true

        val prefs = prefs(context)
        val now = System.currentTimeMillis()
        val elapsed = now - prefs.getLong(KEY_LAST_CHECK, 0L)
        // elapsed negativo = el reloj del teléfono se atrasó: se chequea igual.
        if (elapsed in 0 until CHECK_INTERVAL_MS) return null

        val info = try {
            fetchLatest()
        } catch (e: CancellationException) {
            checkedThisSession = false // se canceló antes de terminar: permitir reintento
            throw e
        } catch (e: Exception) {
            return null // sin conexión o error de GitHub: no se marca como chequeado
        }
        prefs.edit().putLong(KEY_LAST_CHECK, now).apply()

        if (info == null) return null
        if (!isNewer(info.versionName, installedVersion(context))) return null
        if (prefs.getString(KEY_SKIPPED, null) == info.versionName) return null
        return info
    }

    /** Chequeo manual: sin límite de frecuencia y sin respetar la versión omitida. */
    suspend fun checkNow(context: Context): UpdateResult {
        if (!isConfigured()) return UpdateResult.Failed
        val info = try {
            fetchLatest()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return UpdateResult.Failed
        }
        prefs(context).edit().putLong(KEY_LAST_CHECK, System.currentTimeMillis()).apply()

        return if (info != null && isNewer(info.versionName, installedVersion(context))) {
            UpdateResult.Available(info)
        } else {
            UpdateResult.UpToDate
        }
    }

    fun openRelease(context: Context, info: UpdateInfo) {
        val target = info.apkUrl ?: info.releaseUrl
        // Solo abrir enlaces https de GitHub: si el JSON de la release viniera
        // manipulado, no se debe lanzar un ACTION_VIEW a cualquier host (S-13).
        if (!isTrustedReleaseUrl(target)) return
        runCatching {
            context.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse(target)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }

    private val TRUSTED_RELEASE_HOSTS = listOf(
        "github.com",
        "objects.githubusercontent.com",
        "release-assets.githubusercontent.com"
    )

    private fun isTrustedReleaseUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        return runCatching {
            val uri = Uri.parse(url)
            if (!uri.scheme.equals("https", ignoreCase = true)) return false
            val host = uri.host?.lowercase() ?: return false
            TRUSTED_RELEASE_HOSTS.any { trusted ->
                host == trusted || host.endsWith(".$trusted")
            }
        }.getOrDefault(false)
    }

    /**
     * Devuelve la última release, o null si el repo todavía no tiene ninguna (HTTP 404).
     * Lanza IOException si GitHub responde con otro error, para no confundirlo con "sin novedades".
     */
    private suspend fun fetchLatest(): UpdateInfo? = withContext(Dispatchers.IO) {
        val conn = (URL("https://api.github.com/repos/$GITHUB_REPO/releases/latest")
            .openConnection() as HttpURLConnection).apply {
            connectTimeout = 8000
            readTimeout = 8000
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "SpotMusic-UpdateChecker")
        }
        try {
            val code = conn.responseCode
            if (code == 404) return@withContext null
            if (code != 200) throw IOException("GitHub respondió HTTP $code")

            val json = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
            val tag = json.optString("tag_name")
            if (tag.isBlank()) return@withContext null

            var apk: String? = null
            val assets = json.optJSONArray("assets")
            if (assets != null) {
                for (i in 0 until assets.length()) {
                    val a = assets.getJSONObject(i)
                    if (a.optString("name").endsWith(".apk", ignoreCase = true)) {
                        apk = a.optString("browser_download_url").ifBlank { null }
                        break
                    }
                }
            }
            UpdateInfo(
                versionName = tag.removePrefix("v").removePrefix("V"),
                notes = json.optString("body").trim(),
                releaseUrl = json.optString("html_url"),
                apkUrl = apk
            )
        } finally {
            conn.disconnect()
        }
    }

    private fun installedVersion(context: Context): String = runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "0"
    }.getOrDefault("0")

    /** Compara versiones tipo 1.2.3 numéricamente (ignora sufijos como -beta). */
    private fun isNewer(remote: String, local: String): Boolean {
        fun parts(v: String) = v.substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
        val r = parts(remote)
        val l = parts(local)
        for (i in 0 until maxOf(r.size, l.size)) {
            val a = r.getOrElse(i) { 0 }
            val b = l.getOrElse(i) { 0 }
            if (a != b) return a > b
        }
        return false
    }

    /** Llamar desde el botón "Más tarde" / "Omitir esta versión" del diálogo. */
    fun skipVersion(context: Context, version: String) {
        prefs(context).edit().putString(KEY_SKIPPED, version).apply()
    }

    fun getSkippedVersion(context: Context): String? =
        prefs(context).getString(KEY_SKIPPED, null)

    fun clearSkippedVersion(context: Context) {
        prefs(context).edit().remove(KEY_SKIPPED).apply()
    }
}