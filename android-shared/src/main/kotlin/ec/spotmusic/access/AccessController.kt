package ec.spotmusic.access

import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.provider.Settings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.random.Random

sealed interface AccessState {
    data object Checking : AccessState
    data class Locked(val message: String?) : AccessState
    data class Unlocked(val expiresMs: Long, val serverOffsetMs: Long, val code: String) : AccessState
}

/**
 * Decide si la app puede abrirse (mismas reglas que PremiumMusic).
 *
 * - Con un acceso validado hace menos de `revalidate_hours`, abre sin usar internet.
 * - Si toca revalidar y no hay internet, deja usar la app hasta `offline_grace_hours`
 *   desde la última validación, siempre que el acceso no haya vencido.
 * - Si el reloj del teléfono se atrasa a propósito, exige validar en línea.
 */
class AccessController internal constructor(
    context: Context,
    private val api: AccessBackend = AccessApi,
    private val clock: () -> Long = { System.currentTimeMillis() },
) {
    private val appContext = context.applicationContext
    private val prefs: SharedPreferences = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private val _state = MutableStateFlow<AccessState>(AccessState.Checking)
    val state: StateFlow<AccessState> = _state.asStateFlow()

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private val _welcome = MutableStateFlow("")
    val welcome: StateFlow<String> = _welcome.asStateFlow()

    private val mutex = Mutex()

    private data class Session(
        val code: String,
        val expiresMs: Long,
        val validatedAt: Long,
        val offsetMs: Long,
        val lastSeen: Long,
        val revalidateHours: Int,
        val graceHours: Int,
    )

    private fun now() = clock()

    private fun get(key: String) = prefs.getString(key, null).orEmpty()

    @SuppressLint("HardwareIds")
    private fun deviceId(): String {
        // ANDROID_ID es el mismo para SpotMusic y SpotTube (misma firma), así las dos apps
        // del mismo teléfono ocupan un solo espacio del código. Cambia al restablecer el teléfono.
        val id = runCatching { Settings.Secure.getString(appContext.contentResolver, Settings.Secure.ANDROID_ID) }.getOrNull()
        if (!id.isNullOrBlank() && id != "9774d56d682e549c") return "and-$id"
        val saved = get(K_DEVICE)
        if (saved.isNotBlank()) return saved
        val generated = "gen-" + (1..16).joinToString("") { Random.nextInt(16).toString(16) }
        prefs.edit().putString(K_DEVICE, generated).apply()
        return generated
    }

    private fun deviceName(): String {
        val maker = Build.MANUFACTURER.orEmpty().replaceFirstChar { it.uppercase() }
        val model = Build.MODEL.orEmpty()
        return (if (model.startsWith(maker, ignoreCase = true)) model else "$maker $model".trim()).take(80)
    }

    private fun loadSession(): Session? {
        val code = get(K_CODE).ifBlank { return null }
        return Session(
            code = code,
            expiresMs = get(K_EXPIRES).toLongOrNull() ?: return null,
            validatedAt = get(K_VALIDATED).toLongOrNull() ?: 0L,
            offsetMs = get(K_OFFSET).toLongOrNull() ?: 0L,
            lastSeen = get(K_LAST_SEEN).toLongOrNull() ?: 0L,
            revalidateHours = get(K_REVALIDATE).toIntOrNull() ?: 12,
            graceHours = get(K_GRACE).toIntOrNull() ?: 72,
        )
    }

    private fun saveSession(code: String, r: ServerAccess) {
        val t = now()
        prefs.edit()
            .putString(K_CODE, code)
            .putString(K_EXPIRES, (r.expiresMs ?: t).toString())
            .putString(K_VALIDATED, t.toString())
            .putString(K_OFFSET, ((r.serverMs ?: t) - t).toString())
            .putString(K_LAST_SEEN, t.toString())
            .putString(K_REVALIDATE, r.revalidateHours.toString())
            .putString(K_GRACE, r.graceHours.toString())
            .commit()
    }

    private fun clearSession() {
        prefs.edit().apply { listOf(K_CODE, K_EXPIRES, K_VALIDATED, K_OFFSET, K_LAST_SEEN).forEach { remove(it) } }.commit()
    }

    private fun markSeen(t: Long, s: Session) {
        if (t > s.lastSeen) prefs.edit().putString(K_LAST_SEEN, t.toString()).apply()
    }

    private fun unlock(s: Session) {
        _state.value = AccessState.Unlocked(s.expiresMs, s.offsetMs, s.code)
    }

    /** Revisa el acceso guardado. Se llama al abrir la app, cada minuto y al empezar a sonar algo. */
    suspend fun check() = mutex.withLock {
        val s = loadSession() ?: run {
            if (_state.value !is AccessState.Locked) _state.value = AccessState.Locked(null)
            return@withLock
        }
        val t = now()
        val clockMovedBack = t + CLOCK_TOLERANCE_MS < s.lastSeen || t < s.validatedAt - CLOCK_TOLERANCE_MS
        val expired = t + s.offsetMs >= s.expiresMs
        val due = t - s.validatedAt >= s.revalidateHours * HOUR_MS

        if (!clockMovedBack && !expired && !due) {
            markSeen(t, s)
            unlock(s)
            return@withLock
        }
        try {
            applyResult(s.code, api.validateCode(s.code, deviceId(), deviceName()))
        } catch (e: AccessUnavailableException) {
            val withinGrace = !clockMovedBack && t - s.validatedAt < s.graceHours * HOUR_MS
            when {
                expired -> _state.value = AccessState.Locked(
                    "$EXPIRED Si ya te lo renovaron, conéctate a internet y vuelve a abrir la app."
                )
                withinGrace -> { markSeen(t, s); unlock(s) }
                else -> _state.value = AccessState.Locked("Conéctate a internet para verificar tu acceso y vuelve a abrir la app.")
            }
        }
    }

    private fun applyResult(code: String, r: ServerAccess) {
        if (r.ok && r.expiresMs != null) {
            saveSession(code, r)
            loadSession()?.let { unlock(it) }
        } else {
            clearSession()
            // Una segunda prueba en el mismo teléfono: el servidor responde "expired" sin fecha.
            _state.value = AccessState.Locked(
                if (r.reason == "expired" && r.expiresMs == null) TRIAL_USED else messageFor(r.reason)
            )
        }
    }

    /** El usuario escribió un código en la pantalla de acceso. */
    suspend fun submitCode(raw: String) {
        val code = normalizeCode(raw)
        if (code.length < 6) {
            _state.value = AccessState.Locked("Escribe el código completo.")
            return
        }
        if (_busy.value) return
        _busy.value = true
        try {
            mutex.withLock {
                try {
                    applyResult(code, api.validateCode(code, deviceId(), deviceName()))
                } catch (e: AccessUnavailableException) {
                    _state.value = AccessState.Locked("No se pudo conectar. Revisa tu internet e inténtalo de nuevo.")
                }
            }
        } finally {
            _busy.value = false
        }
    }

    suspend fun loadWelcome() {
        try { _welcome.value = api.welcomeMessage() } catch (_: AccessUnavailableException) { }
    }

    private fun messageFor(reason: String): String = when (reason) {
        "invalid" -> "Ese código no existe. Revisa que esté bien escrito."
        "disabled" -> "Este código fue desactivado. Contacta al administrador."
        "expired" -> EXPIRED
        "device_limit" -> "Este código ya se usa en el máximo de dispositivos. Pide al administrador que libere uno."
        "bad_request" -> "No se pudo identificar este dispositivo."
        else -> "No se pudo validar el acceso."
    }

    companion object {
        private const val PREFS = "spotmusic_access"
        private const val K_DEVICE = "device_id"
        private const val K_CODE = "code"
        private const val K_EXPIRES = "expires_ms"
        private const val K_VALIDATED = "validated_ms"
        private const val K_OFFSET = "server_offset_ms"
        private const val K_LAST_SEEN = "last_seen_ms"
        private const val K_REVALIDATE = "revalidate_h"
        private const val K_GRACE = "grace_h"
        private const val HOUR_MS = 3_600_000L
        private const val CLOCK_TOLERANCE_MS = 10 * 60_000L
        private const val EXPIRED = "Tu código venció. Pide uno nuevo para seguir usando la app."
        private const val TRIAL_USED = "Ya usaste tu prueba gratis en este dispositivo. Para seguir, pide un código."

        fun normalizeCode(raw: String) = raw.uppercase().filter { it in 'A'..'Z' || it in '0'..'9' }.take(32)
        fun formatCode(raw: String) = normalizeCode(raw).chunked(4).joinToString("-")
    }
}

/** Un solo controlador por proceso: lo comparten la pantalla de acceso y el guardia de reproducción. */
object AccessRuntime {
    @Volatile private var instance: AccessController? = null

    fun controller(context: Context): AccessController =
        instance ?: synchronized(this) { instance ?: AccessController(context).also { instance = it } }
}
