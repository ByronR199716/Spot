package ec.spotmusic.access

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal val AccessBackground = Color(0xFF121212)
internal val AccessText = Color.White
internal val AccessMuted = Color(0xFFB3B3B3)
internal val AccessError = Color(0xFFFF6B6B)

/** El acceso activo, para mostrar el tiempo restante dentro de la app ("Mi acceso"). */
val LocalAccessStatus = compositionLocalOf<AccessState.Unlocked?> { null }

/**
 * Envuelve la app: muestra la pantalla de código hasta que haya un código válido.
 * [onLocked] se llama si el acceso termina con la app abierta (por ejemplo, para detener la música).
 * [updatePlatform]: fila de app_releases para el aviso de nueva versión ("android"), o null para no avisar.
 */
@Composable
fun AccessGate(
    accent: Color,
    updatePlatform: String?,
    onLocked: () -> Unit,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val controller = remember { AccessRuntime.controller(context) }
    val state by controller.state.collectAsState()
    var wasUnlocked by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { controller.check() }

    // Mientras la app está abierta, revisa cada minuto (sin internet salvo que toque revalidar).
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
        AccessState.Checking -> Box(
            Modifier.fillMaxSize().background(AccessBackground),
            contentAlignment = Alignment.Center,
        ) { CircularProgressIndicator(color = accent) }

        is AccessState.Locked -> AccessScreen(controller, s.message, accent)

        is AccessState.Unlocked -> CompositionLocalProvider(LocalAccessStatus provides s) {
            Box(Modifier.fillMaxSize()) {
                content()
                if (updatePlatform != null) AppUpdatePrompt(updatePlatform, accent)
            }
        }
    }
}

@Composable
private fun AccessScreen(controller: AccessController, message: String?, accent: Color) {
    val context = LocalContext.current
    val appInfo = context.applicationInfo
    val pm = context.packageManager
    val title = remember { appInfo.loadLabel(pm).toString() }
    val icon = remember { runCatching { appInfo.loadIcon(pm).toBitmap(192, 192).asImageBitmap() }.getOrNull() }
    val scope = rememberCoroutineScope()
    val welcome by controller.welcome.collectAsState()
    val busy by controller.busy.collectAsState()
    var field by remember { mutableStateOf(TextFieldValue("")) }
    val canSubmit = !busy && AccessController.normalizeCode(field.text).length >= 6
    val submit: () -> Unit = { if (canSubmit) scope.launch { controller.submitCode(field.text) } }

    LaunchedEffect(Unit) { controller.loadWelcome() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AccessBackground)
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 32.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (icon != null) {
            Image(icon, contentDescription = null, modifier = Modifier.size(88.dp).clip(RoundedCornerShape(22.dp)))
        }
        Text(title, color = AccessText, fontSize = 28.sp, fontWeight = FontWeight.Bold)
        Text("Ingresa tu código de acceso", color = AccessText, fontSize = 17.sp)
        if (welcome.isNotBlank()) {
            Text(
                welcome, color = AccessMuted, fontSize = 14.sp, textAlign = TextAlign.Center,
                modifier = Modifier.widthIn(max = 420.dp),
            )
        }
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
            textStyle = androidx.compose.ui.text.TextStyle(
                fontFamily = FontFamily.Monospace, fontSize = 18.sp, letterSpacing = 2.sp, color = AccessText,
            ),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = accent, focusedLabelColor = accent, cursorColor = accent,
                unfocusedBorderColor = Color(0xFF555555), unfocusedLabelColor = AccessMuted,
                focusedTextColor = AccessText, unfocusedTextColor = AccessText,
                focusedPlaceholderColor = Color(0xFF777777), unfocusedPlaceholderColor = Color(0xFF777777),
            ),
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Characters,
                autoCorrectEnabled = false,
                imeAction = ImeAction.Done,
            ),
            keyboardActions = KeyboardActions(onDone = { submit() }),
            modifier = Modifier.widthIn(max = 420.dp).fillMaxWidth(),
        )
        message?.let {
            Text(
                it, color = AccessError, fontSize = 14.sp, textAlign = TextAlign.Center,
                modifier = Modifier.widthIn(max = 420.dp),
            )
        }
        Button(
            onClick = submit,
            enabled = canSubmit,
            colors = ButtonDefaults.buttonColors(
                containerColor = accent,
                contentColor = Color.White,
                disabledContainerColor = accent.copy(alpha = 0.35f),
                disabledContentColor = Color.White.copy(alpha = 0.7f),
            ),
            modifier = Modifier.widthIn(max = 420.dp).fillMaxWidth().height(52.dp),
        ) {
            if (busy) {
                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = Color.White)
            } else {
                Text("Canjear código", fontWeight = FontWeight.Bold)
            }
        }
    }
}
