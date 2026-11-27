package com.marco.nuvox.data

import android.content.Context

/** Guarda la sesión en las preferencias existentes y migra los valores anteriores al leerlos. */
class AndroidSessionStorage(context: Context) : SessionStorage {
    private val prefs = context.applicationContext
        .getSharedPreferences(YTMusicApi.PREFS_NAME, Context.MODE_PRIVATE)

    override fun getString(key: String): String? = synchronized(prefs) {
        val raw = prefs.getString(key, null) ?: return@synchronized null
        if (AppSecurity.isEncrypted(raw)) return@synchronized AppSecurity.decrypt(raw)

        // Si el Keystore está temporalmente inaccesible, reintentar la migración en la próxima lectura.
        val encrypted = AppSecurity.encryptPlaintext(raw) ?: return@synchronized null
        prefs.edit().putString(key, encrypted).apply()
        raw
    }

    override fun putString(key: String, value: String) {
        synchronized(prefs) {
            val encrypted = AppSecurity.encryptPlaintext(value)
            // SharedPreferences elimina la clave cuando el valor es null.
            prefs.edit().putString(key, encrypted).apply()
        }
    }

    override fun remove(key: String) {
        synchronized(prefs) {
            prefs.edit().remove(key).apply()
        }
    }
}
