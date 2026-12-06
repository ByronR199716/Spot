package com.marco.nuvox.desktop

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import ec.spotmusic.access.AccessApi
import ec.spotmusic.access.AppUpdateInfo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlin.system.exitProcess

/*
 * Aviso de nueva versión de SpotMusic PC (como YTPremium PC).
 * Al abrir, con el acceso activo, pregunta a get_app_update('spotmusic','pc').
 * Versión instalada = 100 + N de la versión 1.0.N (pc-build-N); en el panel se publica 100 + N.
 * "Actualizar" baja el MSI a %TEMP%, cierra la app, lo instala encima con msiexec (por usuario,
 * sin administrador) y vuelve a abrir SpotMusic. El código y los datos se conservan.
 */

private val UpdateAccent = Color(0xFF9B3CF0)

private sealed interface PcUpdateUi {
    val info: AppUpdateInfo
    data class Available(override val info: AppUpdateInfo) : PcUpdateUi
    data class Downloading(override val info: AppUpdateInfo, val progress: Float) : PcUpdateUi
    data class Installing(override val info: AppUpdateInfo) : PcUpdateUi
    data class Failed(override val info: AppUpdateInfo, val message: String) : PcUpdateUi
}

/** 1.0.N → 100 + N. Null si la app no corre instalada (por ejemplo, desde Gradle). */
private fun installedVersionCode(): Int? {
    val v = System.getProperty("nuvox.desktop.version") ?: return null
    val n = v.split('.').getOrNull(2)?.toIntOrNull() ?: return null
    return 100 + n
}

/** El .exe de SpotMusic que está corriendo (para volver a abrirlo después de instalar). */
private fun runningExe(): String? =
    ProcessHandle.current().info().command().orElse(null)
        ?.takeIf { it.endsWith(".exe", ignoreCase = true) && !it.endsWith("java.exe", ignoreCase = true) }

@Composable
internal fun DesktopAppUpdatePrompt() {
    val isWindows = remember { System.getProperty("os.name").orEmpty().startsWith("Windows", ignoreCase = true) }
    val installed = remember { installedVersionCode() }
    var ui by remember { mutableStateOf<PcUpdateUi?>(null) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        if (!isWindows || installed == null || runningExe() == null) return@LaunchedEffect
        val info = try {
            AccessApi.appUpdate("pc")
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null // sin internet: se revisa en el próximo inicio
        }
        if (info != null && info.versionCode > installed) ui = PcUpdateUi.Available(info)
    }

    val current = ui ?: return
    val info = current.info
    val forced = installed != null && installed < info.minVersionCode

    fun start() {
        ui = PcUpdateUi.Downloading(info, 0f)
        scope.launch {
            try {
                val msi = downloadMsi(info.url) { p -> ui = PcUpdateUi.Downloading(info, p) }
                ui = PcUpdateUi.Installing(info)
                launchInstallerAndExit(msi)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ui = PcUpdateUi.Failed(info, e.message ?: "No se pudo descargar la actualización.")
            }
        }
    }

    val busy = current is PcUpdateUi.Downloading || current is PcUpdateUi.Installing
    AlertDialog(
        properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false),
        onDismissRequest = {},
        title = { Text(if (forced) "Actualización obligatoria" else "Nueva versión disponible", fontWeight = FontWeight.Bold) },
        text = {
            Column {
                Text(
                    if (forced) "Para seguir usando SpotMusic instala la nueva versión. Tu código y tus datos se conservan."
                    else "Hay una nueva versión de SpotMusic. Tu código y tus datos se conservan."
                )
                if (info.notes.isNotBlank()) {
                    Spacer(Modifier.height(12.dp))
                    Text("Novedades", fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(4.dp))
                    Text(info.notes)
                }
                when (current) {
                    is PcUpdateUi.Downloading -> {
                        Spacer(Modifier.height(16.dp))
                        Text("Descargando… ${(current.progress * 100).toInt()} %")
                        Spacer(Modifier.height(8.dp))
                        LinearProgressIndicator(progress = { current.progress }, modifier = Modifier.fillMaxWidth(), color = UpdateAccent)
                    }
                    is PcUpdateUi.Installing -> {
                        Spacer(Modifier.height(16.dp))
                        Text("Instalando… SpotMusic se cerrará y se volverá a abrir sola en unos segundos.")
                    }
                    is PcUpdateUi.Failed -> {
                        Spacer(Modifier.height(16.dp))
                        Text(current.message, color = Color(0xFFE53935))
                    }
                    is PcUpdateUi.Available -> {}
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { start() },
                enabled = !busy,
                colors = ButtonDefaults.buttonColors(containerColor = UpdateAccent, contentColor = Color.White),
            ) { Text(if (current is PcUpdateUi.Failed) "Reintentar" else "Actualizar") }
        },
        dismissButton = {
            if (!forced && !busy) TextButton(onClick = { ui = null }) { Text("Más tarde") }
        },
    )
}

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

private suspend fun downloadMsi(url: String, onProgress: (Float) -> Unit): File = withContext(Dispatchers.IO) {
    val dir = File(System.getProperty("java.io.tmpdir"), "SpotMusic-update").apply { mkdirs() }
    dir.listFiles()?.forEach { it.delete() }
    val file = File(dir, "SpotMusic-Update.msi")
    try {
        val conn = openFollowingRedirects(url)
        try {
            if (conn.responseCode !in 200..299) throw IOException("HTTP ${conn.responseCode}")
            val total = conn.contentLengthLong
            conn.inputStream.use { input ->
                file.outputStream().use { output ->
                    val buffer = ByteArray(256 * 1024)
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
            if (total > 0 && file.length() != total) throw IOException("Descarga incompleta")
        } finally {
            conn.disconnect()
        }
    } catch (e: IOException) {
        file.delete()
        throw Exception("No se pudo descargar. Revisa tu internet e inténtalo de nuevo.", e)
    }
    // Un MSI empieza con la cabecera de los archivos compuestos de Windows (D0 CF 11 E0).
    val header = file.inputStream().use { it.readNBytes(4) }
    if (!header.contentEquals(byteArrayOf(0xD0.toByte(), 0xCF.toByte(), 0x11, 0xE0.toByte()))) {
        file.delete()
        throw Exception("El archivo descargado no es un instalador válido.")
    }
    file
}

/**
 * Deja corriendo un script que espera a que SpotMusic se cierre, instala el MSI encima
 * (/passive: solo una barra de progreso, sin preguntas) y vuelve a abrir la app.
 */
private fun launchInstallerAndExit(msi: File) {
    val exe = runningExe() ?: throw Exception("No se encontró SpotMusic.exe.")
    val log = File(msi.parentFile, "install.log")
    val script = File(msi.parentFile, "actualizar.cmd")
    script.writeText(
        """
        @echo off
        timeout /t 3 /nobreak >nul
        msiexec /i "${msi.absolutePath}" /passive /norestart /l*v "${log.absolutePath}"
        start "" "$exe"
        """.trimIndent().replace("\n", "\r\n"),
        Charsets.UTF_8
    )
    ProcessBuilder("cmd.exe", "/c", "start", "\"\"", "/min", script.absolutePath)
        .directory(msi.parentFile)
        .start()
    Thread.sleep(500)
    exitProcess(0)
}
