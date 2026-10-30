package com.marco.nuvox.data

/**
 * Dónde se guarda la sesión (cookies y foto de perfil).
 * Android lo implementa con SharedPreferences (AndroidSessionStorage);
 * en PC se implementará con un archivo.
 */
interface SessionStorage {
    fun getString(key: String): String?
    fun putString(key: String, value: String)
    fun remove(key: String)
}