package com.marco.nuvoxtube

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.verify.domain.DomainVerificationManager
import android.content.pm.verify.domain.DomainVerificationUserState
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner

internal const val YOUTUBE_PACKAGE = "com.google.android.youtube"
private const val TEST_YOUTUBE_URL = "https://youtu.be/jNQXAC9IVRw"

internal data class DefaultLinksStatus(
    val linkHandlingAllowed: Boolean,
    val selectedHosts: Int,
    val totalHosts: Int,
    val youtubeInstalled: Boolean,
    val currentHandlerLabel: String,
    val handledByNuvoxTube: Boolean
) {
    val isReady: Boolean
        get() = handledByNuvoxTube || (linkHandlingAllowed && totalHosts > 0 && selectedHosts == totalHosts)
}

internal fun inspectDefaultLinks(context: Context): DefaultLinksStatus {
    val pm = context.packageManager
    val youtubeInstalled = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageInfo(YOUTUBE_PACKAGE, PackageManager.PackageInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(YOUTUBE_PACKAGE, 0)
        }
        true
    }.getOrDefault(false)

    var allowed = true
    var selected = 0
    var total = 0
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        runCatching {
            val manager = context.getSystemService(DomainVerificationManager::class.java)
            val userState = manager?.getDomainVerificationUserState(context.packageName)
            if (userState != null) {
                allowed = userState.isLinkHandlingAllowed
                val hostMap = userState.hostToStateMap
                total = hostMap.size
                selected = hostMap.values.count { state ->
                    state == DomainVerificationUserState.DOMAIN_STATE_SELECTED ||
                        state == DomainVerificationUserState.DOMAIN_STATE_VERIFIED
                }
            }
        }
    }

    val testIntent = Intent(Intent.ACTION_VIEW, Uri.parse(TEST_YOUTUBE_URL))
    val resolved = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.resolveActivity(testIntent, PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong()))
        } else {
            @Suppress("DEPRECATION")
            pm.resolveActivity(testIntent, PackageManager.MATCH_DEFAULT_ONLY)
        }
    }.getOrNull()

    val resolvedPkg = resolved?.activityInfo?.packageName
    val handledByNuvox = resolvedPkg == context.packageName
    val handlerLabel = when {
        resolvedPkg == null || resolvedPkg == "android" -> "Selector del sistema (preguntar siempre)"
        handledByNuvox -> "Nuvox Tube"
        else -> runCatching { resolved.loadLabel(pm).toString() }.getOrDefault(resolvedPkg)
    }

    return DefaultLinksStatus(
        linkHandlingAllowed = allowed,
        selectedHosts = selected,
        totalHosts = total,
        youtubeInstalled = youtubeInstalled,
        currentHandlerLabel = handlerLabel,
        handledByNuvoxTube = handledByNuvox
    )
}

internal fun openDefaultLinksSettings(context: Context, targetPackage: String) {
    val primary = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        Intent(Settings.ACTION_APP_OPEN_BY_DEFAULT_SETTINGS, Uri.parse("package:$targetPackage"))
    } else {
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$targetPackage"))
    }
    val fallback = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$targetPackage"))

    try {
        context.startActivity(primary.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: ActivityNotFoundException) {
        try {
            context.startActivity(fallback.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) {
            Toast.makeText(context, "No se pudieron abrir los ajustes de la app.", Toast.LENGTH_SHORT).show()
        }
    } catch (_: SecurityException) {
        context.startActivity(fallback.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

private tailrec fun Context.findLifecycleOwner(): LifecycleOwner? = when (this) {
    is LifecycleOwner -> this
    is ContextWrapper -> baseContext.findLifecycleOwner()
    else -> null
}

@Composable
internal fun TubeDefaultLinksScreen(onClose: () -> Unit) {
    val context = LocalContext.current
    var status by remember { mutableStateOf(inspectDefaultLinks(context)) }
    val lifecycleOwner = remember(context) { context.findLifecycleOwner() }

    BackHandler(onBack = onClose)

    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                status = inspectDefaultLinks(context)
            }
        }
        lifecycleOwner?.lifecycle?.addObserver(observer)
        onDispose { lifecycleOwner?.lifecycle?.removeObserver(observer) }
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = Color(0xFF101010),
        contentColor = Color.White
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onClose) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Volver")
                }
                Text(
                    "Enlaces predeterminados",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                StatusCard(status)

                if (status.youtubeInstalled) {
                    StepCard(
                        step = "Paso 1",
                        title = "Desactivá los enlaces en YouTube",
                        description = "Entrá a los ajustes de YouTube y desactivá «Abrir vínculos compatibles» para que Android deje de interceptar los links.",
                        buttonText = "Abrir ajustes de YouTube",
                        primary = false,
                        onClick = { openDefaultLinksSettings(context, YOUTUBE_PACKAGE) }
                    )
                }

                StepCard(
                    step = if (status.youtubeInstalled) "Paso 2" else "Paso 1",
                    title = "Activá los enlaces en Nuvox Tube",
                    description = "Activá «Abrir vínculos compatibles» y marcá todos los dominios admitidos (youtube.com, youtu.be, m.youtube.com y music.youtube.com).",
                    buttonText = "Abrir ajustes de Nuvox Tube",
                    primary = true,
                    onClick = { openDefaultLinksSettings(context, context.packageName) }
                )

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color(0xFF1C1C1C))
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Rounded.Link,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "Probar configuración",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Text(
                        "App actual para enlaces de YouTube: ${status.currentHandlerLabel}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.LightGray
                    )
                    OutlinedButton(
                        onClick = {
                            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(TEST_YOUTUBE_URL))
                            runCatching { context.startActivity(intent) }
                                .onFailure {
                                    Toast.makeText(context, "No se pudo abrir el enlace de prueba.", Toast.LENGTH_SHORT).show()
                                }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Probar enlace de YouTube")
                    }
                }

                Spacer(Modifier.height(12.dp))
            }
        }
    }
}

@Composable
private fun StatusCard(status: DefaultLinksStatus) {
    val accent = if (status.isReady) Color(0xFF2ECC71) else Color(0xFFF39C12)
    val headline = if (status.isReady) {
        "Listo: Nuvox Tube abre tus enlaces"
    } else {
        "Falta activar enlaces en Ajustes"
    }
    val detail = buildString {
        if (status.totalHosts > 0) {
            append("Dominios activos: ${status.selectedHosts} de ${status.totalHosts}.")
        } else {
            append("Manejador actual: ${status.currentHandlerLabel}.")
        }
        if (!status.linkHandlingAllowed) {
            append(" «Abrir vínculos compatibles» está desactivado.")
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(accent.copy(alpha = 0.14f))
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = if (status.isReady) Icons.Rounded.CheckCircle else Icons.Rounded.Info,
            contentDescription = null,
            tint = accent,
            modifier = Modifier.size(28.dp)
        )
        Spacer(Modifier.width(12.dp))
        Column {
            Text(headline, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = Color.White)
            Spacer(Modifier.height(2.dp))
            Text(detail, style = MaterialTheme.typography.bodySmall, color = Color.LightGray)
        }
    }
}

@Composable
private fun StepCard(
    step: String,
    title: String,
    description: String,
    buttonText: String,
    primary: Boolean,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xFF1C1C1C))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(step, style = MaterialTheme.typography.labelMedium, color = Color(0xFF64B5F6), fontWeight = FontWeight.Bold)
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = Color.White)
        Text(description, style = MaterialTheme.typography.bodyMedium, color = Color.LightGray)
        Spacer(Modifier.height(4.dp))
        if (primary) {
            Button(
                onClick = onClick,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFE53935), contentColor = Color.White)
            ) {
                Icon(Icons.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(buttonText)
            }
        } else {
            OutlinedButton(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(buttonText)
            }
        }
    }
}