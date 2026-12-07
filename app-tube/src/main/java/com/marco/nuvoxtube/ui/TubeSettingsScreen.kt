package com.marco.nuvoxtube

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import com.marco.nuvox.data.UpdatePlatform
import com.marco.nuvox.ui.CheckForUpdates
import com.marco.nuvox.ui.NuvoxAboutContent

@Composable
internal fun TubeSettingsScreen(
    playerState: PlayerUiState,
    onQuality: (Int) -> Unit,
    onSpeed: (Float) -> Unit,
    onAudioOnly: (Boolean) -> Unit,
    onLinksClick: () -> Unit,
    onDownloadsClick: () -> Unit,
    onClearHistory: () -> Unit,
    accountState: TubeAccountUiState = TubeAccountUiState(),
    onLoginClick: () -> Unit = {},
    onSyncAccount: () -> Unit = {},
    onLogout: () -> Unit = {},
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val settings = remember(context) { TubeSettings(context) }
    var downloadMode by remember { mutableStateOf(settings.downloadMode) }
    var wifiOnly by remember { mutableStateOf(settings.wifiOnlyDownloads) }
    var pauseHistory by remember { mutableStateOf(settings.pauseHistory) }
    var sponsorBlockEnabled by remember { mutableStateOf(settings.sponsorBlockEnabled) }
    var confirmClearHistory by remember { mutableStateOf(false) }
    var showDefaultLinks by remember { mutableStateOf(false) }
    var confirmLogout by remember { mutableStateOf(false) }

    var selector by remember { mutableStateOf<String?>(null) }
    val dismiss = { selector = null }
    Surface(Modifier.fillMaxSize(), color = Color(0xFF101010), contentColor = Color.White) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Volver")
                }
                Text("Ajustes", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            }
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                Section("Cuenta")
                if (!accountState.isLoggedIn) {
                    TubeRow(
                        "Iniciar sesión en YouTube",
                        Icons.Rounded.AccountCircle,
                        "Sincronizar suscripciones, Me gusta e historial",
                        action = onLoginClick
                    )
                } else {
                    val accountTitle = accountState.profile?.name?.ifBlank { "Cuenta de YouTube" } ?: "Cuenta de YouTube"
                    val accountSubtitle = when {
                        accountState.isSyncing -> "Sincronizando..."
                        !accountState.lastSyncSummary.isNullOrBlank() -> accountState.lastSyncSummary
                        !accountState.profile?.handle.isNullOrBlank() -> accountState.profile?.handle.orEmpty()
                        else -> "Sesión activa · Toca para sincronizar"
                    }
                    TubeRow(accountTitle, Icons.Rounded.AccountCircle, accountSubtitle, action = onSyncAccount)
                    TubeRow("Cerrar sesión", Icons.Rounded.Refresh, "Desconectar cuenta de YouTube") { confirmLogout = true }
                }
                Section("General")
                TubeRow("Enlaces compatibles", Icons.Rounded.Link, "Abrir enlaces de YouTube en SpotTube") { showDefaultLinks = true }
                TubeRow("Permisos y almacenamiento", Icons.Rounded.Security, "Ajustes de Android") {
                    context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")))
                }
                Section("Reproducción")
                TubeRow("Calidad de video", Icons.Rounded.HighQuality, playerState.qualityLabel) { selector = "quality" }
                TubeRow("Velocidad", Icons.Rounded.Speed, "${playerState.playbackSpeed}×") { selector = "speed" }
                TubeRow("Solo audio", Icons.Rounded.Headphones, "Reproducir sin imagen",
                    trailing = { Switch(playerState.audioOnly, null) }) { onAudioOnly(!playerState.audioOnly) }
                TubeRow("SponsorBlock", Icons.Rounded.Security, "Omitir segmentos automáticamente",
                    trailing = { Switch(sponsorBlockEnabled, null) }) {
                    sponsorBlockEnabled = !sponsorBlockEnabled
                    settings.sponsorBlockEnabled = sponsorBlockEnabled
                }
                Section("Descargas")
                TubeRow("Formato predeterminado", Icons.Rounded.Movie, downloadMode.label) { selector = "format" }
                TubeRow("Solo en redes sin límite", Icons.Rounded.Wifi, "Esperar una conexión no medida",
                    trailing = { Switch(wifiOnly, null) }) {
                    wifiOnly = !wifiOnly
                    settings.wifiOnlyDownloads = wifiOnly
                }
                TubeRow("Ver descargas", Icons.Rounded.Download, "Videos y audio guardados", action = onDownloadsClick)
                Section("Historial y privacidad")
                TubeRow("Pausar historial", Icons.Rounded.History, "Dejar de guardar reproducciones",
                    trailing = { Switch(pauseHistory, null) }) {
                    pauseHistory = !pauseHistory
                    settings.pauseHistory = pauseHistory
                }
                TubeRow("Borrar historial", Icons.Rounded.Delete, "Eliminar el historial de este dispositivo") { confirmClearHistory = true }
                Section("Acerca de")
                NuvoxAboutContent(
                    BuildConfig.VERSION_NAME,
                    Modifier.padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 20.dp)
                )
                // "Buscar actualizaciones" de Nuvox oculto.
                /* CheckForUpdates(
                    context,
                    UpdatePlatform.NUVOXTUBE,
                    BuildConfig.VERSION_NAME,
                    Modifier.padding(horizontal = 20.dp).padding(bottom = 20.dp)
                ) */
            }
        }
    }
    when (selector) {
        "quality" -> TubeChoiceSheet("Calidad de video", Icons.Rounded.HighQuality, TubePlayerController.QUALITY_OPTIONS,
            playerState.qualityHeight, { "${it}p" }, dismiss, onQuality)
        "speed" -> TubeChoiceSheet("Velocidad", Icons.Rounded.Speed, TubeSettings.SPEED_OPTIONS,
            playerState.playbackSpeed, { "${it}×" }, dismiss, onSpeed)
        "format" -> TubeChoiceSheet("Formato predeterminado", Icons.Rounded.Download, DownloadMode.entries,
            downloadMode, { it.label }, dismiss) {
            downloadMode = it
            settings.downloadMode = it
        }
    }
    if (confirmClearHistory) {
        ConfirmClearHistory(onClearHistory) { confirmClearHistory = false }
    }
    if (showDefaultLinks) {
        TubeDefaultLinksScreen(onClose = { showDefaultLinks = false })
    }
    if (confirmLogout) {
        ConfirmTubeLogoutDialog(onConfirm = { confirmLogout = false; onLogout() }, onDismiss = { confirmLogout = false })
    }
}

@Composable
private fun Section(title: String) {
    HorizontalDivider(color = Color.White.copy(alpha = 0.1f))
    Text(title, Modifier.padding(start = 20.dp, top = 16.dp, bottom = 6.dp),
        style = MaterialTheme.typography.labelLarge, color = Color.LightGray)
}

@Composable
internal fun ClearHistoryButton(onClearHistory: () -> Unit) {
    var confirm by remember { mutableStateOf(false) }
    IconButton(onClick = { confirm = true }) { Icon(Icons.Rounded.Delete, "Borrar historial", tint = Color.White) }
    if (confirm) ConfirmClearHistory(onClearHistory) { confirm = false }
}

@Composable
private fun ConfirmClearHistory(onClearHistory: () -> Unit, dismiss: () -> Unit) {
    val context = LocalContext.current
    AlertDialog(
        shape = dialogShape, containerColor = panelColor, titleContentColor = Color.White, textContentColor = Color.LightGray,
        onDismissRequest = dismiss,
        title = { Text("Borrar historial") },
        text = { Text("Se eliminarán los videos de tu historial local de SpotTube.") },
        confirmButton = {
            TextButton(onClick = {
                onClearHistory()
                dismiss()
                Toast.makeText(context, "Historial borrado", Toast.LENGTH_SHORT).show()
            }) { Text("Borrar") }
        },
        dismissButton = {
            TextButton(onClick = dismiss) { Text("Cancelar") }
        }
    )
}
