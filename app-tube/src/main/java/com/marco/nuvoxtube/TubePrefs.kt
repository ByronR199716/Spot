package com.marco.nuvoxtube

import android.content.Context
import android.content.SharedPreferences

class TubePrefs private constructor(prefs: SharedPreferences) : TubeLibrary(
    { key -> prefs.getString(key, null) },
    { key, value -> prefs.edit().putString(key, value).apply() }
) {
    constructor(context: Context) : this(context.applicationContext.getSharedPreferences("nuvox_tube_prefs", Context.MODE_PRIVATE))
}
