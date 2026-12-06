package ec.spotmusic.access

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.provider.Settings
import kotlin.random.Random

/** Sesión guardada en SharedPreferences. */
private class PrefsStorage(context: Context) : AccessStorage {
    private val prefs = context.getSharedPreferences("spotmusic_access", Context.MODE_PRIVATE)
    override fun get(key: String): String? = prefs.getString(key, null)
    override fun put(values: Map<String, String>) {
        prefs.edit().apply { values.forEach { (k, v) -> putString(k, v) } }.commit()
    }
    override fun remove(keys: List<String>) {
        prefs.edit().apply { keys.forEach { remove(it) } }.commit()
    }
}

private class AndroidDevice(context: Context) : AccessDevice {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences("spotmusic_access", Context.MODE_PRIVATE)

    @SuppressLint("HardwareIds")
    override fun id(): String {
        // ANDROID_ID es el mismo para SpotMusic y SpotTube (misma firma), así las dos apps
        // del mismo teléfono ocupan un solo espacio del código. Cambia al restablecer el teléfono.
        val id = runCatching { Settings.Secure.getString(appContext.contentResolver, Settings.Secure.ANDROID_ID) }.getOrNull()
        if (!id.isNullOrBlank() && id != "9774d56d682e549c") return "and-$id"
        prefs.getString("device_id", null)?.takeIf { it.isNotBlank() }?.let { return it }
        val generated = "gen-" + (1..16).joinToString("") { Random.nextInt(16).toString(16) }
        prefs.edit().putString("device_id", generated).apply()
        return generated
    }

    override fun name(): String {
        val maker = Build.MANUFACTURER.orEmpty().replaceFirstChar { it.uppercase() }
        val model = Build.MODEL.orEmpty()
        return if (model.startsWith(maker, ignoreCase = true)) model else "$maker $model".trim()
    }
}

/** Un solo controlador por proceso: lo comparten la pantalla de acceso y el guardia de reproducción. */
object AccessRuntime {
    @Volatile private var instance: AccessController? = null

    fun controller(context: Context): AccessController =
        instance ?: synchronized(this) {
            instance ?: AccessController(PrefsStorage(context.applicationContext), AndroidDevice(context)).also { instance = it }
        }
}
