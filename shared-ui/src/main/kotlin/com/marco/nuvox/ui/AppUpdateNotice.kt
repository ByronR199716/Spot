package com.marco.nuvox.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.marco.nuvox.data.AppUpdateInfo
import com.marco.nuvox.data.UpdateChecker
import com.marco.nuvox.data.UpdatePlatform
import com.marco.nuvox.data.UpdateResult
import kotlinx.coroutines.launch

@Composable
fun StartupUpdateNotice(
    storageContext: Any,
    platform: UpdatePlatform,
    installedVersion: String?,
    visible: Boolean = true
) {
    val notice by remember(platform) { UpdateChecker.startupNotice(platform) }.collectAsState()
    LaunchedEffect(platform, installedVersion) {
        if (installedVersion != null) UpdateChecker.checkAtStartup(storageContext, platform, installedVersion)
    }
    if (visible) {
        notice?.let { info ->
            UpdateNoticeDialog(
                info = info,
                onClose = { UpdateChecker.closeStartupNotice(platform) },
                onLater = {
                    UpdateChecker.closeStartupNotice(platform)
                    UpdateChecker.dismiss(storageContext, platform, info)
                }
            )
        }
    }
}

@Composable
fun CheckForUpdates(
    storageContext: Any,
    platform: UpdatePlatform,
    installedVersion: String?,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    var checking by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<UpdateResult?>(null) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        OutlinedButton(
            enabled = !checking,
            onClick = {
                checking = true
                result = null
                scope.launch {
                    try {
                        result = if (installedVersion == null) UpdateResult.Failed
                        else UpdateChecker.checkNow(platform, installedVersion)
                    } finally {
                        checking = false
                    }
                }
            }
        ) { Text("Buscar actualizaciones") }
        when {
            checking -> Text("Buscando actualizaciones…", style = MaterialTheme.typography.bodySmall)
            result == UpdateResult.UpToDate -> Text("Ya tienes la versión más reciente.")
            result == UpdateResult.Failed -> Text(
                "No se pudo comprobar la versión. Prueba de nuevo más tarde.",
                color = MaterialTheme.colorScheme.error
            )
        }
    }
    (result as? UpdateResult.Available)?.info?.let { info ->
        UpdateNoticeDialog(
            info = info,
            onClose = { result = null },
            onLater = {
                result = null
                UpdateChecker.dismiss(storageContext, platform, info)
            }
        )
    }
}

@Composable
private fun UpdateNoticeDialog(info: AppUpdateInfo, onClose: () -> Unit, onLater: () -> Unit) {
    val uriHandler = LocalUriHandler.current
    var openFailed by remember(info) { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Versión ${info.latestVersion} disponible") },
        text = {
            Column(
                Modifier.heightIn(max = 200.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                info.changelog?.let { Text(it, maxLines = 10, overflow = TextOverflow.Ellipsis) }
                if (openFailed) Text("No se pudo abrir el navegador.", color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            Button(onClick = {
                try {
                    uriHandler.openUri(info.releaseUrl)
                    onClose()
                } catch (_: Exception) {
                    openFailed = true
                }
            }) { Text("Descargar actualización") }
        },
        dismissButton = { TextButton(onClick = onLater) { Text("Más tarde") } }
    )
}
