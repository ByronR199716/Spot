package com.marco.nuvox.connect

import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.Player
import coil.compose.AsyncImage
import java.io.IOException
import java.net.Socket
import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.resume
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull

private const val LAN_PERMISSION = "android.permission.ACCESS_LOCAL_NETWORK"

@Composable
internal fun AndroidConnectDialog(controller: Player?, onClose: () -> Unit) {
    if (controller == null) {
        AlertDialog(
            onDismissRequest = onClose,
            title = { Text("SpotMusic Connect") },
            text = { Text("Esperando al reproductor…") },
            confirmButton = { TextButton(onClick = onClose) { Text("Cerrar") } }
        )
        return
    }
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val scope = rememberCoroutineScope()
    var client by remember { mutableStateOf<ConnectClient?>(null) }
    var manualValue by remember { mutableStateOf("") }
    var showManual by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf("") }
    var browse by remember {
        mutableStateOf(Build.VERSION.SDK_INT < 37 || context.checkSelfPermission(LAN_PERMISSION) == PackageManager.PERMISSION_GRANTED)
    }
    var afterPermission by remember { mutableStateOf<(() -> Unit)?>(null) }
    var resolving by remember { mutableStateOf<String?>(null) }
    val devices = remember { mutableStateMapOf<String, NsdServiceInfo>() }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val action = afterPermission
        afterPermission = null
        if (granted) action?.invoke() else notice = "Android necesita permiso de red local para vincularse."
    }
    val player = remember(controller) { AndroidConnectPlayer(context, controller, scope) }
    val library = remember { ConnectLibraryStore(context.applicationContext) }
    val connectivity = remember { context.getSystemService(ConnectivityManager::class.java) }
    val discovery = remember { context.getSystemService(NsdManager::class.java) }
    val wifi = remember { AtomicReference<Network?>() }
    val currentClose by rememberUpdatedState(onClose)
    val requestingPermission by rememberUpdatedState(afterPermission != null)
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP && !requestingPermission) currentClose()
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    DisposableEffect(connectivity) {
        val available = LinkedHashSet<Network>()
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                available.add(network)
                wifi.set(available.lastOrNull())
            }
            override fun onLost(network: Network) {
                available.remove(network)
                wifi.set(available.lastOrNull())
            }
        }
        val request = NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build()
        val registered = runCatching { connectivity.registerNetworkCallback(request, callback) }.isSuccess
        onDispose { if (registered) runCatching { connectivity.unregisterNetworkCallback(callback) } }
    }
    DisposableEffect(client) {
        val active = client
        onDispose { active?.close() }
    }
    DisposableEffect(browse && client == null) {
        devices.clear()
        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(type: String) = Unit
            override fun onDiscoveryStopped(type: String) = Unit
            override fun onStartDiscoveryFailed(type: String, error: Int) {
                scope.launch { notice = "No se pudo buscar por Wi-Fi. Puedes ingresar la dirección que muestra Desktop." }
            }
            override fun onStopDiscoveryFailed(type: String, error: Int) = Unit
            override fun onServiceFound(info: NsdServiceInfo) {
                scope.launch { if (info.serviceName in devices || devices.size < 12) devices[info.serviceName] = info }
            }
            override fun onServiceLost(info: NsdServiceInfo) {
                scope.launch { devices.remove(info.serviceName) }
            }
        }
        val started = browse && client == null && runCatching {
            discovery.discoverServices(CONNECT_SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener)
        }.isSuccess
        onDispose { if (started) runCatching { discovery.stopServiceDiscovery(listener) } }
    }
    fun withPermission(action: () -> Unit) {
        if (Build.VERSION.SDK_INT >= 37 && context.checkSelfPermission(LAN_PERMISSION) != PackageManager.PERMISSION_GRANTED) {
            afterPermission = action
            permission.launch(LAN_PERMISSION)
        } else action()
    }
    fun beginPairing(create: (String, () -> Socket) -> ConnectClient) {
        if (wifi.get() == null) {
            notice = "Conecta el teléfono a una red Wi-Fi."
            return
        }
        client = create("Android ${Build.MODEL}") {
            wifi.get()?.socketFactory?.createSocket() ?: throw IOException("Wi-Fi unavailable")
        }
        manualValue = ""
        notice = ""
    }
    fun connect(endpoint: ConnectEndpoint) = beginPairing { name, openSocket ->
        ConnectClient.discovered(endpoint, name, scope, player, openSocket = openSocket, library = library)
    }
    fun resolve(info: NsdServiceInfo) {
        resolving = info.serviceName
        notice = ""
        scope.launch {
            try {
                val resolved = withTimeoutOrNull(8_000) { discovery.resolveConnectService(info) }
                val endpoint = resolved?.connectEndpoint()
                when {
                    endpoint == null -> notice = "No pude encontrar la dirección de esa PC. Vuelve a habilitar Connect en Desktop."
                    resolved?.attributes?.get(CONNECT_PAIRING_ATTRIBUTE)?.decodeToString() != CONNECT_PAIRING_COMPARISON ->
                        notice = "Esta versión de Desktop usa el código anterior. Actualizala o ingresa ese código abajo."
                    else -> connect(endpoint)
                }
            } finally {
                resolving = null
            }
        }
    }
    val session = client?.session
    val state = if (session == null) ConnectState() else session.state.collectAsState().value
    var approved by remember(session, state.pairingCode) { mutableStateOf(false) }
    var syncEnabled by remember(session) { mutableStateOf(false) }
    var actionRunning by remember(session) { mutableStateOf(false) }
    fun perform(success: String, action: suspend () -> ConnectResult) {
        if (actionRunning) return
        actionRunning = true
        scope.launch {
            try {
                val result = action()
                notice = if (result == ConnectResult.OK) success else result.displayText()
            } finally { actionRunning = false }
        }
    }
    AlertDialog(onDismissRequest = onClose, title = { Text("SpotMusic Connect") }, text = {
        Column(Modifier.heightIn(max = 540.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(9.dp)) {
            if (client == null) {
                Text("En la PC, abre SpotMusic Connect y toca Habilitar vinculación. Usa la misma red Wi-Fi.")
                if (!browse) OutlinedButton(onClick = { withPermission { browse = true } }) { Text("Buscar equipos") }
                if (browse && devices.isEmpty()) Text("Buscando equipos…")
                devices.values.sortedBy { it.serviceName }.forEach { info ->
                    OutlinedButton(onClick = { resolve(info) }, enabled = resolving == null,
                        modifier = Modifier.fillMaxWidth()) {
                        Text(if (resolving == info.serviceName) "Conectando…" else "Vincular con ${info.serviceName}")
                    }
                }
                TextButton(onClick = { showManual = !showManual }) {
                    Text(if (showManual) "Ocultar opciones manuales" else "Ingresar dirección o código anterior")
                }
                if (showManual) {
                    OutlinedTextField(
                        value = manualValue, onValueChange = { manualValue = it.take(140) },
                        label = { Text("Dirección o código anterior") }, singleLine = true,
                        visualTransformation = if (manualValue.startsWith("NVX1-")) {
                            PasswordVisualTransformation()
                        } else VisualTransformation.None,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(enabled = manualValue.isNotBlank() && resolving == null, onClick = {
                        withPermission {
                            val endpoint = ConnectEndpoint.parse(manualValue)
                            val ticket = ConnectTicket.parse(manualValue)
                            when {
                                endpoint != null -> connect(endpoint)
                                ticket != null -> beginPairing { name, openSocket ->
                                    ConnectClient(ticket, name, scope, player, openSocket = openSocket, library = library)
                                }
                                else -> notice = "Ingresa la dirección completa que muestra Desktop."
                            }
                        }
                    }) { Text("Vincular") }
                }
            } else {
                Text(state.displayText())
                state.pairingCode?.let { pairingCode ->
                    Text(pairingCode, style = MaterialTheme.typography.headlineLarge)
                    if (approved) Text("Esperando que autorices el vínculo en la PC.")
                    else Button(onClick = { client?.answer(true); approved = true }) { Text("Los códigos coinciden") }
                }
                val remote = state.remote
                if (state.status == ConnectStatus.CONNECTED && remote != null && session != null) {
                    RemoteControls(remote) { command ->
                        perform("") { session.send(command) }
                    }
                    OutlinedButton(onClick = {
                        perform("Reproducción transferida a Desktop.") { session.transferPlayback() }
                    }, enabled = !actionRunning) { Text("Enviar mi reproducción a Desktop") }
                    Row {
                        Checkbox(syncEnabled, { enabled ->
                            syncEnabled = enabled
                            session.enableLibrarySync(enabled)
                        })
                        Text("Permitir sincronizar favoritos y playlists", Modifier.padding(top = 12.dp))
                    }
                    if (syncEnabled) {
                        if (!state.remoteLibraryEnabled) Text("Activa la opción también en Desktop.")
                        OutlinedButton(enabled = state.remoteLibraryEnabled && !actionRunning, onClick = {
                            perform("Bibliotecas sincronizadas.") { session.syncLibrary() }
                        }) { Text("Sincronizar ahora") }
                    }
                }
                OutlinedButton(onClick = {
                    client = null
                    notice = ""
                }) { Text(if (state.status == ConnectStatus.CONNECTED) "Desconectar" else "Volver") }
                if (state.status == ConnectStatus.CONNECTED && session != null) TextButton(
                    enabled = !actionRunning,
                    onClick = { perform("Vínculo revocado.") {
                        session.send(ConnectCommand.Revoke).also { if (it == ConnectResult.OK) client = null }
                    } }
                ) { Text("Revocar vínculo") }
            }
            if (notice.isNotEmpty()) Text(notice, color = MaterialTheme.colorScheme.primary)
        }
    }, confirmButton = { TextButton(onClick = onClose) { Text("Cerrar") } })
}

@Suppress("DEPRECATION")
private suspend fun NsdManager.resolveConnectService(info: NsdServiceInfo): NsdServiceInfo? =
    suspendCancellableCoroutine { continuation ->
        val listener = object : NsdManager.ResolveListener {
            override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) = continuation.resume(null)
            override fun onServiceResolved(serviceInfo: NsdServiceInfo) = continuation.resume(serviceInfo)
        }
        try {
            resolveService(info, listener)
        } catch (_: Exception) {
            continuation.resume(null)
        }
    }

@Suppress("DEPRECATION")
private fun NsdServiceInfo.connectEndpoint(): ConnectEndpoint? {
    val addresses = if (Build.VERSION.SDK_INT >= 34) hostAddresses else listOfNotNull(host)
    return addresses.firstNotNullOfOrNull { ConnectEndpoint.fromLan(it, port) }
}

@Composable
private fun RemoteControls(remote: ConnectPlayback, send: (ConnectCommand) -> Unit) {
    val track = remote.current
    if (track != null) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (track.artwork.isNotEmpty()) AsyncImage(track.artwork, null, Modifier.size(50.dp))
            Column { Text(track.title); Text(track.artist) }
        }
        Text("${formatConnectTime(remote.positionMs)} / ${formatConnectTime(remote.durationMs)}")
        if (remote.durationMs > 0) LinearProgressIndicator(
            progress = { (remote.positionMs.toFloat() / remote.durationMs).coerceIn(0f, 1f) },
            modifier = Modifier.fillMaxWidth()
        )
    }
    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        TextButton(onClick = { send(ConnectCommand.Previous) }) { Text("Anterior") }
        TextButton(onClick = { send(if (remote.playing) ConnectCommand.Pause else ConnectCommand.Play) }) {
            Text(if (remote.playing) "Pausar" else "Reproducir")
        }
        TextButton(onClick = { send(ConnectCommand.Next) }) { Text("Siguiente") }
    }
    var volume by remember(remote.volume) { mutableFloatStateOf(remote.volume.toFloat()) }
    Text("Volumen remoto")
    Slider(volume, { volume = it }, valueRange = 0f..100f,
        onValueChangeFinished = { send(ConnectCommand.Volume(volume.toInt())) })
    var showQueue by remember { mutableStateOf(false) }
    TextButton(onClick = { showQueue = !showQueue }) {
        Text(if (showQueue) "Ocultar cola" else "Cola (${remote.queueSize})")
    }
    if (showQueue) remote.queue.forEachIndexed { index, item ->
        Column {
            Text("${if (index == remote.queueIndex) "▶ " else ""}${item.title}")
            Row {
                TextButton(enabled = item.portable, onClick = { send(ConnectCommand.QueuePlay(index, item.id)) }) { Text("Abrir") }
                TextButton(enabled = item.portable, onClick = { send(ConnectCommand.QueueRemove(index, item.id)) }) { Text("Quitar") }
                val previous = remote.queue.getOrNull(index - 1)?.takeIf { it.portable }
                if (previous != null && item.portable) TextButton(
                    onClick = { send(ConnectCommand.QueueMove(index, item.id, index - 1, previous.id)) }
                ) { Text("Subir") }
            }
        }
    }
}
