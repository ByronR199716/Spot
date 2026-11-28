package com.marco.nuvoxtube

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material3.FilterChip
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@Composable
internal fun TubeSettingsScreen(
    playerState: PlayerUiState,
    onQuality: (Int) -> Unit,
    onSpeed: (Float) -> Unit,
    onAudioOnly: (Boolean) -> Unit,
    onIconClick: () -> Unit,
    onLinksClick: () -> Unit,
    onDownloadsClick: () -> Unit,
    onClearHistory: () -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val settings = remember(context) { TubeSettings(context) }
    var downloadMode by remember { mutableStateOf(settings.downloadMode) }
    var wifiOnly by remember { mutableStateOf(settings.wifiOnlyDownloads) }
    var pauseHistory by remember { mutableStateOf(settings.pauseHistory) }
    var confirmClearHistory by remember { mutableStateOf(false) }

    Surface(Modifier.fillMaxSize(), color = Color(0xFF101010), contentColor = Color.White) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Volver")
                }
                Text("Configuración", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            }
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text("Apariencia", style = MaterialTheme.typography.titleMedium, color = Color(0xFFFF4266))
                OutlinedButton(onClick = onIconClick) {
                    Icon(Icons.Rounded.Palette, contentDescription = null)
                    Text("  Ícono de la app · ${LauncherIcon.current(context).label}")
                }

                HorizontalDivider()
                Text("Reproducción", style = MaterialTheme.typography.titleMedium, color = Color(0xFFFF4266))
                Text("Calidad de video", fontWeight = FontWeight.Medium)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TubePlayerController.QUALITY_OPTIONS.forEach { quality ->
                        FilterChip(
                            selected = playerState.qualityHeight == quality,
                            onClick = { onQuality(quality) },
                            label = { Text("${quality}p") }
                        )
                    }
                }
                Text("Velocidad", fontWeight = FontWeight.Medium)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TubeSettings.SPEED_OPTIONS.forEach { speed ->
                        FilterChip(
                            selected = playerState.playbackSpeed == speed,
                            onClick = { onSpeed(speed) },
                            label = { Text("${speed}x") }
                        )
                    }
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Reproducir solo audio", fontWeight = FontWeight.Medium)
                        Text("Podés cambiarlo durante cada video", style = MaterialTheme.typography.bodySmall)
                    }
                    Switch(checked = playerState.audioOnly, onCheckedChange = onAudioOnly)
                }

                HorizontalDivider()
                Text("Descargas", style = MaterialTheme.typography.titleMedium, color = Color(0xFFFF4266))
                Text("Formato predeterminado", fontWeight = FontWeight.Medium)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DownloadMode.entries.forEach { mode ->
                        FilterChip(
                            selected = downloadMode == mode,
                            onClick = { downloadMode = mode; settings.downloadMode = mode },
                            label = { Text(mode.label) }
                        )
                    }
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Descargar con red no medida", fontWeight = FontWeight.Medium)
                        Text("Las descargas esperan una red sin límite de datos", style = MaterialTheme.typography.bodySmall)
                    }
                    Switch(checked = wifiOnly, onCheckedChange = { wifiOnly = it; settings.wifiOnlyDownloads = it })
                }
                OutlinedButton(onClick = onDownloadsClick) { Text("Ver descargas") }

                HorizontalDivider()
                Text("Privacidad e historial", style = MaterialTheme.typography.titleMedium, color = Color(0xFFFF4266))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Pausar historial", fontWeight = FontWeight.Medium)
                        Text("Los videos nuevos no se guardan en el historial", style = MaterialTheme.typography.bodySmall)
                    }
                    Switch(checked = pauseHistory, onCheckedChange = {
                        pauseHistory = it
                        settings.pauseHistory = it
                    })
                }
                OutlinedButton(onClick = { confirmClearHistory = true }) { Text("Borrar historial") }

                HorizontalDivider()
                Text("Enlaces y permisos", style = MaterialTheme.typography.titleMedium, color = Color(0xFFFF4266))
                OutlinedButton(onClick = onLinksClick) { Text("Enlaces compatibles") }
                OutlinedButton(onClick = {
                    context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:${context.packageName}")))
                }) { Text("Permisos y almacenamiento") }
                Spacer(Modifier.padding(bottom = 12.dp))
            }
        }
    }
    if (confirmClearHistory) {
        AlertDialog(
            onDismissRequest = { confirmClearHistory = false },
            title = { Text("Borrar historial") },
            text = { Text("Se eliminarán los videos de tu historial local de Nuvox Tube.") },
            confirmButton = {
                TextButton(onClick = {
                    onClearHistory()
                    confirmClearHistory = false
                    Toast.makeText(context, "Historial borrado", Toast.LENGTH_SHORT).show()
                }) { Text("Borrar") }
            },
            dismissButton = {
                TextButton(onClick = { confirmClearHistory = false }) { Text("Cancelar") }
            }
        )
    }
}
