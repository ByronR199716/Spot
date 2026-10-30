package com.marco.nuvox.data

import android.content.Context
import android.util.Log
import com.marco.nuvox.util.LogSink

/** Conecta los logs de :core con Logcat. */
object AndroidLogSink : LogSink {
    override fun d(tag: String, message: String) {
        Log.d(tag, message)
    }

    override fun w(tag: String, message: String, throwable: Throwable?) {
        if (throwable != null) Log.w(tag, message, throwable) else Log.w(tag, message)
    }

    override fun e(tag: String, message: String, throwable: Throwable?) {
        if (throwable != null) Log.e(tag, message, throwable) else Log.e(tag, message)
    }
}

/**
 * Guarda la sesión en el MISMO archivo de SharedPreferences y con las mismas
 * claves de siempre ("nuvox_session"), así que la sesión de Google que ya
 * tenés en el teléfono no se pierde.
 */
class AndroidSessionStorage(context: Context) : SessionStorage {
    private val prefs = context.applicationContext
        .getSharedPreferences(YTMusicApi.PREFS_NAME, Context.MODE_PRIVATE)

    override fun getString(key: String): String? = prefs.getString(key, null)

    override fun putString(key: String, value: String) {
        prefs.edit().putString(key, value).apply()
    }

    override fun remove(key: String) {
        prefs.edit().remove(key).apply()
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
