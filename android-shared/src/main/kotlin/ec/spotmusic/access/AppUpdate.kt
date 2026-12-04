package ec.spotmusic.access

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/*
 * Aviso de nueva versión (igual que PremiumMusic). Al abrir la app pregunta al servidor
 * get_app_update('spotmusic', plataforma). La versión se publica desde el panel
 * (Servicios > Actualizaciones). Si la instalada es menor:
 *  - menor que min_version_code → obligatoria: no se puede cerrar el aviso.
 *  - si no → opcional: "Más tarde" la oculta hasta el próximo inicio.
 * "Actualizar" descarga el APK dentro de la app y abre el instalador de Android.
 * Requiere en el manifest REQUEST_INSTALL_PACKAGES y un FileProvider "${applicationId}.spotupdate".
 */

private sealed interface UpdateUi {
    val info: AppUpdateInfo
    data class Available(override val info: AppUpdateInfo) : UpdateUi
    data class Downloading(override val info: AppUpdateInfo, val progress: Float) : UpdateUi
    data class NeedPermission(override val info: AppUpdateInfo, val path: String) : UpdateUi
    data class Ready(override val info: AppUpdateInfo, val path: String) : UpdateUi
    data class Failed(override val info: AppUpdateInfo, val message: String) : UpdateUi
}

@Suppress("DEPRECATION")
private fun installedVersionCode(context: Context): Long = runCatching {
    val info = context.packageManager.getPackageInfo(context.packageName, 0)
    if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else info.versionCode.toLong()
}.getOrDefault(0L)

@Composable
internal fun AppUpdatePrompt(platform: String, accent: Color) {
    val context = LocalContext.current
    val installed = remember { installedVersionCode(context) }
    val title = remember { context.applicationInfo.loadLabel(context.packageManager).toString() }
    var ui by remember { mutableStateOf<UpdateUi?>(null) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        val info = try {
            AccessApi.appUpdate(platform)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null // sin internet: se revisa en el próximo inicio
        }
        if (info != null && info.versionCode > installed) ui = UpdateUi.Available(info)
    }

    val current = ui ?: return
    val info = current.info
    val forced = installed < info.minVersionCode

    fun install(path: String) {
        if (Build.VERSION.SDK_INT < 26 || context.packageManager.canRequestPackageInstalls()) {
            ui = UpdateUi.Ready(info, path)
            runCatching { installApk(context, path) }
        } else {
            ui = UpdateUi.NeedPermission(info, path)
        }
    }

    fun start() {
        ui = UpdateUi.Downloading(info, 0f)
        scope.launch {
            try {
                val path = downloadApk(context, info.url) { p -> ui = UpdateUi.Downloading(info, p) }
                install(path)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ui = UpdateUi.Failed(info, e.message ?: "No se pudo descargar la actualización.")
            }
        }
    }

    val busy = current is UpdateUi.Downloading
    val buttons = ButtonDefaults.buttonColors(containerColor = accent, contentColor = Color.White)
    AlertDialog(
        properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false),
        onDismissRequest = {},
        title = { Text(if (forced) "Actualización obligatoria" else "Nueva versión disponible", fontWeight = FontWeight.Bold) },
        text = {
            Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                Text(
                    if (forced) "Para seguir usando $title instala la nueva versión. Tu código y tus datos se conservan."
                    else "Hay una nueva versión de $title. Tu código y tus datos se conservan."
                )
                if (info.notes.isNotBlank()) {
                    Spacer(Modifier.height(12.dp))
                    Text("Novedades", fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(4.dp))
                    Text(info.notes)
                }
                when (current) {
                    is UpdateUi.Downloading -> {
                        Spacer(Modifier.height(16.dp))
                        Text("Descargando… ${(current.progress * 100).toInt()} %")
                        Spacer(Modifier.height(8.dp))
                        LinearProgressIndicator(progress = { current.progress }, modifier = Modifier.fillMaxWidth(), color = accent)
                    }
                    is UpdateUi.NeedPermission -> {
                        Spacer(Modifier.height(16.dp))
                        Text("Falta un permiso (solo la primera vez): toca \"Dar permiso\", activa \"Permitir de esta fuente\", vuelve aquí y toca \"Instalar\".")
                    }
                    is UpdateUi.Ready -> {
                        Spacer(Modifier.height(16.dp))
                        Text("Toca \"Instalar\" en la ventana de Android. Si la cerraste, tócalo de nuevo aquí.")
                    }
                    is UpdateUi.Failed -> {
                        Spacer(Modifier.height(16.dp))
                        Text(current.message, color = Color(0xFFE53935))
                    }
                    is UpdateUi.Available -> {}
                }
            }
        },
        confirmButton = {
            when (current) {
                is UpdateUi.NeedPermission -> Column {
                    Button(onClick = { openInstallPermissionSettings(context) }, colors = buttons) { Text("Dar permiso") }
                    TextButton(onClick = { install(current.path) }) { Text("Instalar") }
                }
                is UpdateUi.Ready -> Button(onClick = { install(current.path) }, colors = buttons) { Text("Instalar") }
                else -> Button(onClick = { start() }, enabled = !busy, colors = buttons) {
                    Text(if (current is UpdateUi.Failed) "Reintentar" else "Actualizar")
                }
            }
        },
        dismissButton = {
            if (!forced && !busy) TextButton(onClick = { ui = null }) { Text("Más tarde") }
        },
    )
}

/** Abre la conexión siguiendo redirecciones (GitHub manda a otro servidor para la descarga). */
private fun openFollowingRedirects(url: String): HttpURLConnection {
    var target = URL(url)
    repeat(6) {
        val conn = target.openConnection() as HttpURLConnection
        conn.connectTimeout = 15_000
        conn.readTimeout = 30_000
        conn.instanceFollowRedirects = false
        val code = conn.responseCode
        val location = conn.getHeaderField("Location")
        if (code in 300..399 && location != null) {
            conn.disconnect()
            target = URL(target, location)
        } else {
            return conn
        }
    }
    throw IOException("Demasiadas redirecciones")
}

@Suppress("DEPRECATION")
private suspend fun downloadApk(context: Context, url: String, onProgress: (Float) -> Unit): String =
    withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val file = File(dir, "update.apk")
        try {
            val conn = openFollowingRedirects(url)
            try {
                if (conn.responseCode !in 200..299) throw IOException("HTTP ${conn.responseCode}")
                val total = conn.contentLengthLong
                conn.inputStream.use { input ->
                    file.outputStream().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        var done = 0L
                        var lastStep = -1
                        while (true) {
                            val n = input.read(buffer)
                            if (n < 0) break
                            output.write(buffer, 0, n)
                            done += n
                            if (total > 0) {
                                val step = (done * 100 / total).toInt()
                                if (step != lastStep) {
                                    lastStep = step
                                    val fraction = done.toFloat() / total
                                    withContext(Dispatchers.Main) { onProgress(fraction) }
                                }
                            }
                        }
                    }
                }
            } finally {
                conn.disconnect()
            }
        } catch (e: IOException) {
            file.delete()
            throw Exception("No se pudo descargar. Revisa tu internet e inténtalo de nuevo.", e)
        }
        val pm = context.packageManager
        val archive = pm.getPackageArchiveInfo(file.path, 0)
        if (archive == null || archive.packageName != context.packageName) {
            file.delete()
            throw Exception("El archivo descargado no es una versión válida de la app.")
        }
        val archiveCode = if (Build.VERSION.SDK_INT >= 28) archive.longVersionCode else archive.versionCode.toLong()
        if (archiveCode <= installedVersionCode(context)) {
            file.delete()
            throw Exception("Ya tienes la versión más reciente.")
        }
        file.path
    }

private fun openInstallPermissionSettings(context: Context) {
    if (Build.VERSION.SDK_INT < 26) return
    runCatching {
        context.startActivity(
            Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
}

private fun installApk(context: Context, path: String) {
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.spotupdate", File(path))
    context.startActivity(
        Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    )
}
