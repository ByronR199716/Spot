package com.marco.nuvox.player

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** presetIndex cuando el usuario movió las bandas a mano. */
const val EQ_PRESET_CUSTOM = -1

/**
 * bandLevels en millibels (100 mB = 1 dB), una entrada por banda del
 * dispositivo. Vacío = todavía sin configurar (se aplica plano).
 * bassBoost: 0..1000 (escala del sistema).
 */
data class EqualizerSettings(
    val enabled: Boolean = false,
    val presetIndex: Int = EQ_PRESET_CUSTOM,
    val bandLevels: List<Int> = emptyList(),
    val bassBoost: Int = 0,
    val bandFrequencies: List<Int> = emptyList(),
    val presetName: String? = null,
)

// DataStore propio (archivo aparte del de PlaybackSettings) para no tocar
// el repositorio existente.
private val Context.equalizerStore: DataStore<Preferences> by preferencesDataStore(name = "nuvox_equalizer")

class EqualizerSettingsRepository private constructor(context: Context) {
    private val store = context.applicationContext.equalizerStore

    val flow: Flow<EqualizerSettings> = store.data.map { it.toSettings() }

    suspend fun update(transform: (EqualizerSettings) -> EqualizerSettings) {
        store.edit { prefs ->
            val next = transform(prefs.toSettings())
            prefs[ENABLED] = next.enabled
            prefs[PRESET] = next.presetIndex
            prefs[LEVELS] = next.bandLevels.joinToString(",")
            prefs[BASS] = next.bassBoost
            prefs[FREQUENCIES] = next.bandFrequencies.joinToString(",")
            next.presetName?.let { prefs[PRESET_NAME] = it } ?: prefs.remove(PRESET_NAME)
        }
    }

    private fun Preferences.toSettings() = EqualizerSettings(
        enabled = this[ENABLED] ?: false,
        presetIndex = this[PRESET] ?: EQ_PRESET_CUSTOM,
        bandLevels = this[LEVELS]
            ?.split(",")
            ?.mapNotNull { it.trim().toIntOrNull() }
            ?: emptyList(),
        bassBoost = this[BASS] ?: 0,
        bandFrequencies = this[FREQUENCIES]?.split(",")?.mapNotNull { it.toIntOrNull() }.orEmpty(),
        presetName = this[PRESET_NAME],
    )

    companion object {
        private val ENABLED = booleanPreferencesKey("eq_enabled")
        private val PRESET = intPreferencesKey("eq_preset")
        private val LEVELS = stringPreferencesKey("eq_levels")
        private val BASS = intPreferencesKey("eq_bass")
        private val FREQUENCIES = stringPreferencesKey("eq_band_frequencies_hz")
        private val PRESET_NAME = stringPreferencesKey("eq_preset_name")

        @Volatile private var instance: EqualizerSettingsRepository? = null

        fun get(context: Context): EqualizerSettingsRepository =
            instance ?: synchronized(this) {
                instance ?: EqualizerSettingsRepository(context.applicationContext).also { instance = it }
            }
    }
}
