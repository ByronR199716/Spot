package ec.spotmusic.access

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Respuesta del servidor a validate_access. */
data class ServerAccess(
    val ok: Boolean,
    val reason: String,
    val expiresMs: Long?,
    val serverMs: Long?,
    val revalidateHours: Int,
    val graceHours: Int,
)

data class AppUpdateInfo(
    val versionCode: Int,
    val minVersionCode: Int,
    val url: String,
    val notes: String,
)

/** No se pudo hablar con el servidor (sin internet, servidor pausado, error HTTP). */
class AccessUnavailableException(message: String, cause: Throwable? = null) : Exception(message, cause)

interface AccessBackend {
    suspend fun validateCode(code: String, deviceId: String, deviceName: String): ServerAccess
    suspend fun welcomeMessage(): String
}

object AccessApi : AccessBackend {
    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .callTimeout(20, TimeUnit.SECONDS)
        .build()
    private val JSON = "application/json".toMediaType()

    private suspend fun rpc(function: String, body: JSONObject): JSONObject = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url("${AccessConfig.SUPABASE_URL.trimEnd('/')}/rest/v1/rpc/$function")
            .header("apikey", AccessConfig.SUPABASE_ANON_KEY)
            .header("Authorization", "Bearer ${AccessConfig.SUPABASE_ANON_KEY}")
            .post(body.toString().toRequestBody(JSON))
            .build()
        val text = try {
            client.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) throw AccessUnavailableException("HTTP ${response.code}: ${body.take(200)}")
                body
            }
        } catch (e: IOException) {
            throw AccessUnavailableException("Sin conexión", e)
        }
        try {
            JSONObject(text)
        } catch (e: Exception) {
            throw AccessUnavailableException("Respuesta inválida", e)
        }
    }

    private fun JSONObject.str(key: String): String? = if (isNull(key)) null else optString(key, "").ifBlank { null }
    private fun JSONObject.longOrNull(key: String): Long? = if (has(key) && !isNull(key)) optLong(key) else null

    override suspend fun validateCode(code: String, deviceId: String, deviceName: String): ServerAccess {
        val o = rpc("validate_access", JSONObject().apply {
            put("p_code", code)
            put("p_device_id", deviceId)
            put("p_device_name", deviceName)
            put("p_service", AccessConfig.SERVICE)
        })
        return ServerAccess(
            ok = o.optBoolean("ok", false),
            reason = o.str("reason") ?: "invalid",
            expiresMs = o.longOrNull("expires_ms"),
            serverMs = o.longOrNull("server_ms"),
            revalidateHours = o.optInt("revalidate_hours", 12),
            graceHours = o.optInt("offline_grace_hours", 72),
        )
    }

    override suspend fun welcomeMessage(): String =
        rpc("get_public_config", JSONObject()).str("welcome_message").orEmpty()

    /** Última versión publicada desde el panel (tabla app_releases). Null si no hay ninguna. */
    suspend fun appUpdate(platform: String): AppUpdateInfo? {
        val o = rpc("get_app_update", JSONObject().apply {
            put("p_service", AccessConfig.SERVICE)
            put("p_platform", platform)
        })
        if (!o.has("version_code")) return null
        val url = o.str("url") ?: return null
        return AppUpdateInfo(
            versionCode = o.optInt("version_code", 0),
            minVersionCode = o.optInt("min_version_code", 0),
            url = url,
            notes = o.str("notes").orEmpty(),
        )
    }
}
