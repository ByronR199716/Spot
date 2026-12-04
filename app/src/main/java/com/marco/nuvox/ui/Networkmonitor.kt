package com.marco.nuvox.ui

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.io.IOException

/**
 * Estado de red de la app (solo :app, usa android.*; NO va en :core).
 *
 * Requiere `<uses-permission android:name="android.permission.ACCESS_NETWORK_STATE" />`
 * en el AndroidManifest. Si faltara, todo cae a "hay internet" (no rompe nada).
 */
object NetworkMonitor {

    /**
     * ¿Hay una red activa con capacidad de Internet? Modo Avión => false.
     * Un Wi-Fi sin salida a Internet devuelve true: ese caso lo cubren el timeout
     * y la captura de IOException en cada pantalla.
     */
    fun hasInternet(context: Context): Boolean = try {
        val cm = context.applicationContext
            .getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val network = cm?.activeNetwork
        when {
            cm == null -> true
            network == null -> false
            else -> cm.getNetworkCapabilities(network)
                ?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
        }
    } catch (e: Exception) {
        true
    }

    /**
     * ¿La excepción (o su causa) es de red? UnknownHostException, SocketTimeoutException,
     * ConnectException, SSLException, etc. heredan todas de IOException.
     */
    fun isNetworkError(t: Throwable): Boolean {
        var current: Throwable? = t
        var depth = 0
        while (current != null && depth < 5) {
            if (current is IOException) return true
            current = current.cause
            depth++
        }
        return false
    }

    /** Estado reactivo: pasa a false al activar Modo Avión y vuelve a true al reconectar. */
    @Composable
    fun rememberIsOnline(): State<Boolean> {
        val appContext = LocalContext.current.applicationContext
        val state = remember { mutableStateOf(hasInternet(appContext)) }

        DisposableEffect(appContext) {
            val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            val callback = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    state.value = true
                }

                override fun onLost(network: Network) {
                    state.value = hasInternet(appContext)
                }

                override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                    state.value = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                }
            }
            try {
                cm?.registerDefaultNetworkCallback(callback)
            } catch (e: Exception) {
                // Sin permiso o sin servicio: nos quedamos con el valor inicial.
            }
            state.value = hasInternet(appContext)
            onDispose {
                try {
                    cm?.unregisterNetworkCallback(callback)
                } catch (e: Exception) {
                    // Ya estaba desregistrado.
                }
            }
        }
        return state
    }
}

/**
 * Pantalla vacía amigable para Inicio (centrada, ocupa el espacio que le des por [modifier]).
 * - [isOffline] = true  -> "Sin conexión a Internet" + Ir a mi biblioteca + Reintentar.
 * - [isOffline] = false -> error genérico (servidor/parseo) + Reintentar.
 */
@Composable
fun OfflineEmptyState(
    isOffline: Boolean,
    accentColor: Color,
    onGoToLibrary: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = if (isOffline) Icons.Rounded.CloudOff else Icons.Rounded.ErrorOutline,
            contentDescription = null,
            tint = Color(0xFF5C5C5C),
            modifier = Modifier.size(88.dp)
        )
        Spacer(modifier = Modifier.height(20.dp))
        Text(
            text = if (isOffline) "Sin conexión a Internet" else "No pudimos cargar tu Inicio",
            color = Color.White,
            fontSize = 20.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = if (isOffline)
                "Tus descargas te esperan. Ve a Tu Biblioteca para escuchar música sin conexión."
            else
                "Algo salió mal de nuestro lado. Prueba de nuevo en un rato.",
            color = Color(0xFFA7A7A7),
            fontSize = 14.sp,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(24.dp))
        if (isOffline) {
            OutlinedButton(
                onClick = onGoToLibrary,
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.35f)),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White)
            ) {
                Text(text = "Ir a mi biblioteca", fontWeight = FontWeight.Medium)
            }
            Spacer(modifier = Modifier.height(4.dp))
        }
        TextButton(onClick = onRetry) {
            Text(
                text = "Reintentar",
                color = if (isOffline) Color(0xFFA7A7A7) else accentColor,
                fontSize = 14.sp
            )
        }
    }
}

/**
 * Estado compacto para Buscar: "no se puede buscar ahora". Ocupa el ancho disponible,
 * sin altura propia, así sirve dentro de un Box centrado o de un item de LazyColumn.
 */
@Composable
fun OfflineSearchState(
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    message: String = "No se puede buscar en este momento."
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 32.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            imageVector = Icons.Rounded.WifiOff,
            contentDescription = null,
            tint = Color(0xFF5C5C5C),
            modifier = Modifier.size(56.dp)
        )
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = "Sin conexión",
            color = Color.White,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = message,
            color = Color(0xFFA7A7A7),
            fontSize = 13.sp,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(8.dp))
        TextButton(onClick = onRetry) {
            Text(text = "Reintentar", color = Color(0xFFA7A7A7), fontSize = 13.sp)
        }
    }
}