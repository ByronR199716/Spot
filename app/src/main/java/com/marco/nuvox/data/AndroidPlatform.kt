package com.marco.nuvox.data

import android.content.Context
import android.util.Log
import com.marco.nuvox.util.LogSink

/** Conecta los logs de :core con Logcat, ocultando cookies y tokens (hallazgo S-11). */
object AndroidLogSink : LogSink {
    override fun d(tag: String, message: String) {
        Log.d(tag, AppSecurity.sanitizeLogMessage(message))
    }

    override fun w(tag: String, message: String, throwable: Throwable?) {
        val safe = AppSecurity.sanitizeLogMessage(message)
        if (throwable != null) Log.w(tag, safe, throwable) else Log.w(tag, safe)
    }

    override fun e(tag: String, message: String, throwable: Throwable?) {
        val safe = AppSecurity.sanitizeLogMessage(message)
        if (throwable != null) Log.e(tag, safe, throwable) else Log.e(tag, safe)
    }
}

/**
 * Almacén clave-valor sobre SharedPreferences, con el nombre de archivo que
 * pida el store ("nuvox_episode_progress", "nuvox_podcast_ids"): son los
 * mismos archivos de siempre, así que el progreso de episodios no se pierde.
 */
class AndroidKeyValueStore(context: Context, name: String) : KeyValueStore {
    private val prefs = context.applicationContext
        .getSharedPreferences(name, Context.MODE_PRIVATE)

    override fun getString(key: String): String? = prefs.getString(key, null)

    override fun getBoolean(key: String, default: Boolean): Boolean = prefs.getBoolean(key, default)

    override fun getAllStrings(): Map<String, String> {
        val out = HashMap<String, String>()
        for ((key, value) in prefs.all) {
            if (value is String) out[key] = value
        }
        return out
    }

    override fun edit(block: KeyValueEditor.() -> Unit) {
        val editor = prefs.edit()
        val wrapper = object : KeyValueEditor {
            override fun putString(key: String, value: String) { editor.putString(key, value) }
            override fun putBoolean(key: String, value: Boolean) { editor.putBoolean(key, value) }
            override fun remove(key: String) { editor.remove(key) }
            override fun clear() { editor.clear() }
        }
        wrapper.block()
        editor.apply()
    }
}
