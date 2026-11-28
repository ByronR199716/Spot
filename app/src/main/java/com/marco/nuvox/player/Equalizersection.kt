package com.marco.nuvox.player

import android.app.Application
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.Locale

/** Colores de ListItem para el tema oscuro fijo de la app (fondo transparente). */
@Composable
internal fun nuvoxListItemColors() = ListItemDefaults.colors(
    containerColor = Color.Transparent,
    headlineColor = Color.White,
    supportingColor = Color(0xFFB3B3B3),
)

class EqualizerViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = EqualizerSettingsRepository.get(app)

    val settings: StateFlow<EqualizerSettings> = repo.flow.stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5_000), EqualizerSettings()
    )
    val info: StateFlow<EqualizerInfo?> = EqualizerInfoHolder.flow

    fun setEnabled(value: Boolean) {
        viewModelScope.launch { repo.update { it.copy(enabled = value) } }
    }

    fun setPreset(index: Int, device: EqualizerInfo) {
        viewModelScope.launch {
            repo.update {
                it.copy(presetIndex = index, presetName = device.presetNames.getOrNull(index),
                    bandLevels = device.presetLevels.getOrNull(index) ?: it.levelsFor(device),
                    bandFrequencies = device.centerFreqsHz)
            }
        }
    }

    fun setBand(band: Int, level: Int, device: EqualizerInfo) {
        viewModelScope.launch {
            repo.update { s ->
                s.copy(
                    presetIndex = EQ_PRESET_CUSTOM,
                    presetName = null,
                    bandLevels = s.levelsFor(device).toMutableList().also { it[band] = level },
                    bandFrequencies = device.centerFreqsHz
                )
            }
        }
    }

    fun setBassBoost(value: Int) {
        viewModelScope.launch { repo.update { it.copy(bassBoost = value) } }
    }
}

/** Fila + controles del ecualizador: EqualizerSettingsSection() */
@Composable
fun EqualizerSettingsSection(vm: EqualizerViewModel = viewModel()) {
    val settings by vm.settings.collectAsState()
    val info by vm.info.collectAsState()

    Column {
        ListItem(
            modifier = Modifier.clickable { vm.setEnabled(!settings.enabled) },
            colors = nuvoxListItemColors(),
            headlineContent = { Text("Ecualizador") },
            supportingContent = { Text("Ajusta graves, medios y agudos") },
            trailingContent = { Switch(checked = settings.enabled, onCheckedChange = vm::setEnabled) }
        )

        if (!settings.enabled) return@Column

        val i = info
        if (i == null) {
            Text(
                text = "Reproducí una canción para que el sistema informe las bandas disponibles. " +
                        "Si ya está sonando y no aparecen, este dispositivo no trae ecualizador.",
                style = MaterialTheme.typography.bodySmall,
                color = Color(0xFFB3B3B3),
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 16.dp)
            )
            return@Column
        }

        PresetChips(settings, i, vm)

        val levels = settings.levelsFor(i)
        levels.forEachIndexed { band, level ->
            BandSlider(
                label = formatFreq(i.centerFreqsHz[band]),
                level = level,
                min = i.minLevel,
                max = i.maxLevel,
                onCommit = { vm.setBand(band, it, i) }
            )
        }

        if (i.bassBoostSupported) {
            BassSlider(value = settings.bassBoost, onCommit = vm::setBassBoost)
        }

        androidx.compose.foundation.layout.Spacer(Modifier.padding(bottom = 8.dp))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PresetChips(settings: EqualizerSettings, info: EqualizerInfo, vm: EqualizerViewModel) {
    if (info.bandCount == 0) return
    val selected = settings.presetName?.let { info.presetNames.indexOf(it) }
        ?: settings.presetIndex.takeIf { settings.bandFrequencies.isEmpty() && it in info.presetNames.indices }
        ?: EQ_PRESET_CUSTOM
    Row(
        modifier = Modifier
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        FilterChip(
            selected = selected == EQ_PRESET_CUSTOM,
            onClick = { vm.setPreset(EQ_PRESET_CUSTOM, info) },
            label = { Text("Personalizado") }
        )
        info.presetNames.forEachIndexed { idx, name ->
            FilterChip(
                selected = selected == idx,
                onClick = { vm.setPreset(idx, info) },
                label = { Text(name) }
            )
        }
    }
}

@Composable
private fun BandSlider(label: String, level: Int, min: Int, max: Int, onCommit: (Int) -> Unit) {
    var value by remember(level) { mutableFloatStateOf(level.toFloat()) }
    Row(
        modifier = Modifier.padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, modifier = Modifier.width(64.dp), style = MaterialTheme.typography.bodySmall)
        Slider(
            value = value,
            onValueChange = { value = it },
            onValueChangeFinished = { onCommit(value.toInt()) },
            valueRange = min.toFloat()..max.toFloat(),
            modifier = Modifier.weight(1f)
        )
        Text(
            text = String.format(Locale.US, "%+.1f dB", value / 100f),
            modifier = Modifier.width(64.dp),
            style = MaterialTheme.typography.bodySmall
        )
    }
}

@Composable
private fun BassSlider(value: Int, onCommit: (Int) -> Unit) {
    var v by remember(value) { mutableFloatStateOf(value.toFloat()) }
    Row(
        modifier = Modifier.padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("Graves+", modifier = Modifier.width(64.dp), style = MaterialTheme.typography.bodySmall)
        Slider(
            value = v,
            onValueChange = { v = it },
            onValueChangeFinished = { onCommit(v.toInt()) },
            valueRange = 0f..1000f,
            modifier = Modifier.weight(1f)
        )
        Text("${(v / 10f).toInt()}%", modifier = Modifier.width(64.dp), style = MaterialTheme.typography.bodySmall)
    }
}

private fun formatFreq(hz: Int): String =
    if (hz >= 1000) {
        val k = hz / 1000f
        if (k % 1f == 0f) "${k.toInt()} kHz" else String.format(Locale.US, "%.1f kHz", k)
    } else "$hz Hz"
