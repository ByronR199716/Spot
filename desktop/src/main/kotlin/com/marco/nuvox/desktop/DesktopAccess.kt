package com.marco.nuvox.desktop

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.res.loadImageBitmap
import androidx.compose.ui.res.useResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sun.jna.platform.win32.Advapi32Util
import com.sun.jna.platform.win32.WinReg
import ec.spotmusic.access.AccessController
import ec.spotmusic.access.AccessDevice
import ec.spotmusic.access.AccessState
import ec.spotmusic.access.AccessStorage
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.net.InetAddress
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.prefs.Preferences

/*
 * Acceso por códigos de SpotMusic en la PC (mismo servicio "spotmusic" que el celular).
 * Cada PC ocupa uno de los espacios del código.
 */

private val AccessAccent = Color(0xFF9B3CF0)
private val AccessBg = Color(0xFF121212)
private val AccessMuted = Color(0xFFB3B3B3)
private val AccessErr = Color(0xFFFF6B6B)

/** Sesión guardada en las preferencias de Java (en Windows: registro del usuario). */
private object DesktopAccessStorage : AccessStorage {
    private val node = Preferences.userRoot().node("ec/spotmusic/access")
    override fun get(key: String): String? = node.get(key, null)
    override fun put(values: Map<String, String>) {
        values.forEach { (k, v) -> node.put(k, v) }
        runCatching { node.flush() }
    }
    override fun remove(keys: List<String>) {
        keys.forEach { node.remove(it) }
        runCatching { node.flush() }
    }
}

private object DesktopAccessDevice : AccessDevice {
    private fun machineGuid(): String? = runCatching {
        Advapi32Util.registryGetStringValue(WinReg.HKEY_LOCAL_MACHINE, "SOFTWARE\\Microsoft\\Cryptography", "MachineGuid")
    }.getOrNull()?.takeIf { it.isNotBlank() }

    override fun id(): String {
        // MachineGuid identifica la instalación de Windows: reinstalar SpotMusic no ocupa otro espacio.
        val base = machineGuid() ?: DesktopAccessStorage.get("device_seed") ?: UUID.randomUUID().toString().also {
            DesktopAccessStorage.put(mapOf("device_seed" to it))
        }
        val hash = MessageDigest.getInstance("SHA-256").digest("spotmusic:$base".toByteArray())
        return "pc-" + hash.joinToString("") { "%02x".format(it) }.take(32)
    }

    override fun name(): String {
        val os = System.getProperty("os.name").orEmpty().ifBlank { "PC" }
        val host = runCatching { InetAddress.getLocalHost().hostName }.getOrNull().orEmpty()
        return if (host.isBlank()) "PC · $os" else "PC · $os ($host)"
    }
}

internal object DesktopAccess {
    val controller: AccessController by lazy { AccessController(DesktopAccessStorage, DesktopAccessDevice) }
}

internal val LocalDesktopAccess = compositionLocalOf<AccessState.Unlocked?> { null }

/** Muestra la pantalla de código hasta que haya uno válido. [onLocked]: el acceso terminó con la app abierta. */
@Composable
internal fun DesktopAccessGate(onLocked: () -> Unit, content: @Composable () -> Unit) {
    val controller = DesktopAccess.controller
    val state by controller.state.collectAsState()
    var wasUnlocked by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { controller.check() }
    LaunchedEffect(state is AccessState.Unlocked) {
        while (state is AccessState.Unlocked) {
            delay(60_000)
            controller.check()
        }
    }
    LaunchedEffect(state) {
        when (state) {
            is AccessState.Unlocked -> wasUnlocked = true
            is AccessState.Locked -> if (wasUnlocked) {
                wasUnlocked = false
                onLocked()
            }
            AccessState.Checking -> {}
        }
    }

    when (val s = state) {
        AccessState.Checking -> Box(Modifier.fillMaxSize().background(AccessBg), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = AccessAccent)
        }
        is AccessState.Locked -> DesktopAccessScreen(controller, s.message)
        is AccessState.Unlocked -> CompositionLocalProvider(LocalDesktopAccess provides s) {
            Box(Modifier.fillMaxSize()) {
                content()
                DesktopAppUpdatePrompt()
            }
        }
    }
}

@Composable
private fun DesktopAccessScreen(controller: AccessController, message: String?) {
    val scope = rememberCoroutineScope()
    val welcome by controller.welcome.collectAsState()
    val busy by controller.busy.collectAsState()
    var field by remember { mutableStateOf(TextFieldValue("")) }
    val canSubmit = !busy && AccessController.normalizeCode(field.text).length >= 6
    val submit: () -> Unit = { if (canSubmit) scope.launch { controller.submitCode(field.text) } }
    LaunchedEffect(Unit) { controller.loadWelcome() }

    Box(Modifier.fillMaxSize().background(AccessBg), contentAlignment = Alignment.Center) {
        Column(
            Modifier.widthIn(max = 440.dp).padding(32.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Image(
                BitmapPainter(useResource("spotmusic-icon.png", ::loadImageBitmap)), null,
                Modifier.size(96.dp).clip(RoundedCornerShape(22.dp))
            )
            Text("SpotMusic", color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Bold)
            Text("Ingresa tu código de acceso", color = Color.White, fontSize = 17.sp)
            if (welcome.isNotBlank()) Text(welcome, color = AccessMuted, fontSize = 14.sp, textAlign = TextAlign.Center)
            Spacer(Modifier.height(4.dp))
            OutlinedTextField(
                value = field,
                onValueChange = {
                    val formatted = AccessController.formatCode(it.text)
                    field = TextFieldValue(formatted, TextRange(formatted.length))
                },
                singleLine = true,
                label = { Text("Código") },
                placeholder = { Text("XXXX-XXXX-XXXX", fontFamily = FontFamily.Monospace) },
                textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 18.sp, letterSpacing = 2.sp, color = Color.White),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = AccessAccent, focusedLabelColor = AccessAccent, cursorColor = AccessAccent,
                    unfocusedBorderColor = Color(0xFF555555), unfocusedLabelColor = AccessMuted,
                    focusedTextColor = Color.White, unfocusedTextColor = Color.White,
                ),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { submit() }),
                modifier = Modifier.fillMaxWidth(),
            )
            message?.let { Text(it, color = AccessErr, fontSize = 14.sp, textAlign = TextAlign.Center) }
            Button(
                onClick = submit,
                enabled = canSubmit,
                colors = ButtonDefaults.buttonColors(
                    containerColor = AccessAccent, contentColor = Color.White,
                    disabledContainerColor = AccessAccent.copy(alpha = 0.35f), disabledContentColor = Color.White.copy(alpha = 0.7f),
                ),
                modifier = Modifier.fillMaxWidth().height(52.dp),
            ) {
                if (busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = Color.White)
                else Text("Canjear código", fontWeight = FontWeight.Bold)
            }
        }
    }
}

/** "Mi acceso" para Ajustes: tiempo restante, vencimiento y código enmascarado. */
@Composable
internal fun DesktopAccessStatus() {
    val status = LocalDesktopAccess.current ?: return
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            nowMs = System.currentTimeMillis()
            delay(30_000)
        }
    }
    val left = status.expiresMs - (nowMs + status.serverOffsetMs)
    val expires = remember(status.expiresMs) {
        SimpleDateFormat("d 'de' MMMM 'de' yyyy, HH:mm", Locale.forLanguageTag("es")).format(Date(status.expiresMs - status.serverOffsetMs))
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        AccessRow("Tiempo restante", remaining(left))
        AccessRow("Vence", expires)
        AccessRow("Suscripción", "XXXX-XXXX-" + status.code.filter { it.isLetterOrDigit() }.uppercase().takeLast(4))
    }
}

@Composable
private fun AccessRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, color = AccessMuted, fontSize = 14.sp)
        Text(value, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium)
    }
}

private fun remaining(ms: Long): String {
    if (ms <= 0) return "Vencido"
    val minutes = ms / 60_000
    val days = minutes / 1440
    val hours = (minutes / 60) % 24
    fun p(n: Long, one: String, many: String) = "$n ${if (n == 1L) one else many}"
    return when {
        days >= 1 -> "${p(days, "día", "días")} y ${p(hours, "hora", "horas")}"
        hours >= 1 -> "${p(hours, "hora", "horas")} y ${p(minutes % 60, "minuto", "minutos")}"
        else -> p(minutes.coerceAtLeast(1), "minuto", "minutos")
    }
}
