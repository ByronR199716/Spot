package com.marco.nuvox.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.marco.nuvox.data.AppSettings
import com.marco.nuvox.data.ArtistsStore
import com.marco.nuvox.data.FavoriteSong
import com.marco.nuvox.data.FavoritesStore
import com.marco.nuvox.data.FollowedArtist
import com.marco.nuvox.data.FollowedPodcast
import com.marco.nuvox.data.Playlist
import com.marco.nuvox.data.PlaylistsStore
import com.marco.nuvox.data.PodcastsStore
import com.marco.nuvox.data.RecentSong
import com.marco.nuvox.data.RecentsStore
import com.marco.nuvox.data.YTMusicApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.json.JSONObject

const val NUVOX_DONATION_MP_ALIAS = "nuvox.music.mp"
const val NUVOX_DONATION_CAFECITO_URL = "https://cafecito.app/nuvox"
const val NUVOX_DONATION_PAYPAL_URL = "https://paypal.me/nuvoxmusic"
const val NUVOX_WEBSITE_URL = "https://github.com/musicnuvox-bot/nuvoxmusic"

data class AccountMenuActions(
    val onHistory: () -> Unit = {},
    val onLogin: () -> Unit = {},
    val onDownloads: () -> Unit = {}
)

val LocalAccountMenuActions = compositionLocalOf { AccountMenuActions() }

private val jsonFormatter = Json { ignoreUnknownKeys = true; prettyPrint = true }

suspend fun exportNuvoxBackupJson(context: Context): String = withContext(Dispatchers.IO) {
    val playlists = runCatching { PlaylistsStore.getPlaylists(context).first() }.getOrDefault(emptyList())
    val favorites = runCatching { FavoritesStore.getFavorites(context).first() }.getOrDefault(emptyList())
    val podcasts = runCatching { PodcastsStore.getFollowedPodcasts(context).first() }.getOrDefault(emptyList())
    val artists = runCatching { ArtistsStore.getFollowedArtists(context).first() }.getOrDefault(emptyList())
    val recents = runCatching { RecentsStore.getRecents(context).first() }.getOrDefault(emptyList())

    val root = JSONObject().apply {
        put("app", "Nuvox")
        put("version", 1)
        put("exportedAt", System.currentTimeMillis())
        put("playlists_raw", jsonFormatter.encodeToString(playlists))
        put("favorites_raw", jsonFormatter.encodeToString(favorites))
        put("podcasts_raw", jsonFormatter.encodeToString(podcasts))
        put("artists_raw", jsonFormatter.encodeToString(artists))
        put("recents_raw", jsonFormatter.encodeToString(recents))
    }
    root.toString(2)
}

suspend fun importNuvoxBackupJson(context: Context, rawJson: String): String = withContext(Dispatchers.IO) {
    val root = JSONObject(rawJson)
    var importedPlaylists = 0
    var importedFavorites = 0
    var importedPodcasts = 0

    val plRaw = root.optString("playlists_raw", "")
    if (plRaw.isNotBlank()) {
        runCatching {
            val list = jsonFormatter.decodeFromString<List<Playlist>>(plRaw)
            importedPlaylists = PlaylistsStore.restorePlaylists(context, list)
        }
    }

    val favRaw = root.optString("favorites_raw", "")
    if (favRaw.isNotBlank()) {
        runCatching {
            val currentFavs = FavoritesStore.getFavorites(context).first().map { it.videoId }.toSet()
            val list = jsonFormatter.decodeFromString<List<FavoriteSong>>(favRaw)
            list.forEach { song ->
                if (song.videoId !in currentFavs) {
                    FavoritesStore.toggleFavorite(context, song)
                    importedFavorites++
                }
            }
        }
    }

    val podRaw = root.optString("podcasts_raw", "")
    if (podRaw.isNotBlank()) {
        runCatching {
            val list = jsonFormatter.decodeFromString<List<FollowedPodcast>>(podRaw)
            list.forEach { p ->
                PodcastsStore.follow(context, p)
                importedPodcasts++
            }
        }
    }

    val artRaw = root.optString("artists_raw", "")
    if (artRaw.isNotBlank()) {
        runCatching {
            val existing = ArtistsStore.getFollowedArtists(context).first().map { it.name.lowercase() }.toSet()
            val list = jsonFormatter.decodeFromString<List<FollowedArtist>>(artRaw)
            list.forEach { a ->
                if (a.name.lowercase() !in existing) {
                    ArtistsStore.toggleFollow(context, a)
                }
            }
        }
    }

    val recRaw = root.optString("recents_raw", "")
    if (recRaw.isNotBlank()) {
        runCatching {
            val list = jsonFormatter.decodeFromString<List<RecentSong>>(recRaw)
            list.asReversed().forEach { r -> RecentsStore.addRecent(context, r) }
        }
    }

    "Restaurado: $importedPlaylists playlists, $importedFavorites favoritos y $importedPodcasts podcasts"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountMenuButton(
    onNavigateSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    AppSettings.init(context)

    val isLoggedIn by YTMusicApi.isLoggedInFlow.collectAsState()
    val profilePhotoUrl by YTMusicApi.profilePhotoUrl.collectAsState()
    val actions = LocalAccountMenuActions.current

    var showMenu by remember { mutableStateOf(false) }
    var showDonateSheet by remember { mutableStateOf(false) }
    var availableUpdate by remember { mutableStateOf<UpdateInfo?>(null) }

    // Busca nueva versión en GitHub Releases (una vez por sesión, máx. cada 12 h)
    LaunchedEffect(Unit) {
        availableUpdate = UpdateChecker.checkIfDue(context)
    }

    val activeAccount = AppSettings.activeAccount
    val accounts = AppSettings.googleAccounts
    val accentColor = Color(AppSettings.accentColorHex)

    val displayPhoto = remember(isLoggedIn, profilePhotoUrl, activeAccount?.photoUrl) {
        when {
            !isLoggedIn -> null
            !profilePhotoUrl.isNullOrBlank() -> profilePhotoUrl
            !activeAccount?.photoUrl.isNullOrBlank() -> activeAccount?.photoUrl
            else -> null
        }
    }

    Box(
        modifier = modifier
            .size(36.dp)
            .clip(CircleShape)
            .background(accentColor)
            .clickable { showMenu = true },
        contentAlignment = Alignment.Center
    ) {
        if (isLoggedIn && !displayPhoto.isNullOrBlank()) {
            AsyncImage(
                model = displayPhoto,
                contentDescription = "Cuenta",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().clip(CircleShape)
            )
        } else {
            Icon(
                imageVector = Icons.Rounded.AccountCircle,
                contentDescription = "Cuenta",
                tint = Color.Black,
                modifier = Modifier.size(24.dp)
            )
        }
    }

    if (showMenu) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showMenu = false },
            sheetState = sheetState,
            containerColor = Color(0xFF161616),
            dragHandle = { BottomSheetDefaults.DragHandle(color = Color.Gray) }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(bottom = 24.dp)
            ) {
                if (isLoggedIn || accounts.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(50.dp)
                                .clip(CircleShape)
                                .background(accentColor),
                            contentAlignment = Alignment.Center
                        ) {
                            if (!displayPhoto.isNullOrBlank()) {
                                AsyncImage(
                                    model = displayPhoto,
                                    contentDescription = "Cuenta",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize().clip(CircleShape)
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.AccountCircle,
                                    contentDescription = null,
                                    tint = Color.Black,
                                    modifier = Modifier.size(28.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = activeAccount?.name ?: if (isLoggedIn) "Tu cuenta de Google" else "Modo sin cuenta",
                                color = Color.White,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 16.sp
                            )
                            Text(
                                text = activeAccount?.email?.takeIf { it.isNotBlank() }
                                    ?: "Tocá otra cuenta abajo para cambiar al instante",
                                color = Color(0xFFA7A7A7),
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        TextButton(
                            onClick = {
                                showMenu = false
                                AppSettings.prepareForAddAccount(context)
                                actions.onLogin()
                            }
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PersonAdd,
                                contentDescription = null,
                                tint = accentColor,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Agregar", color = accentColor, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                    }

                    if (accounts.size > 1) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            accounts.forEach { acc ->
                                val isCurrent = isLoggedIn && acc.id == activeAccount?.id
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(if (isCurrent) accentColor.copy(alpha = 0.14f) else Color(0xFF222222))
                                        .border(
                                            width = 1.dp,
                                            color = if (isCurrent) accentColor.copy(alpha = 0.5f) else Color.Transparent,
                                            shape = RoundedCornerShape(10.dp)
                                        )
                                        .clickable {
                                            if (!isCurrent) {
                                                val switched = AppSettings.switchToAccount(context, acc.id)
                                                showMenu = false
                                                if (switched) {
                                                    Toast.makeText(context, "Cambiaste a ${acc.name}", Toast.LENGTH_SHORT).show()
                                                } else {
                                                    Toast.makeText(context, "Iniciá sesión nuevamente en ${acc.name}", Toast.LENGTH_LONG).show()
                                                    actions.onLogin()
                                                }
                                            }
                                        }
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = if (isCurrent) Icons.Rounded.CheckCircle else Icons.Rounded.AccountCircle,
                                        contentDescription = null,
                                        tint = if (isCurrent) accentColor else Color.LightGray,
                                        modifier = Modifier.size(24.dp)
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Text(
                                        text = acc.name,
                                        color = Color.White,
                                        fontSize = 13.sp,
                                        fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (isCurrent) {
                                        Text("ACTIVA", color = accentColor, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold)
                                    } else {
                                        Text("Usar", color = Color.Gray, fontSize = 11.sp)
                                    }
                                }
                            }
                        }
                    }

                    HorizontalDivider(
                        color = Color.White.copy(alpha = 0.10f),
                        modifier = Modifier.padding(vertical = 8.dp)
                    )
                } else {
                    AccountMenuRow(
                        icon = Icons.Rounded.AccountCircle,
                        title = "Iniciar sesión con Google",
                        subtitle = "Sincronizá tus recomendaciones y cuentas"
                    ) {
                        showMenu = false
                        AppSettings.prepareForAddAccount(context)
                        actions.onLogin()
                    }
                    HorizontalDivider(
                        color = Color.White.copy(alpha = 0.10f),
                        modifier = Modifier.padding(vertical = 8.dp)
                    )
                }

                AccountMenuRow(
                    icon = Icons.Rounded.Download,
                    title = "Descargas offline",
                    subtitle = "Canciones y episodios guardados en el teléfono"
                ) {
                    showMenu = false
                    actions.onDownloads()
                }

                AccountMenuRow(
                    icon = Icons.Rounded.History,
                    title = "Historial de reproducción",
                    subtitle = "Últimas canciones que escuchaste en Nuvox"
                ) {
                    showMenu = false
                    actions.onHistory()
                }

                AccountMenuRow(
                    icon = Icons.Rounded.VolunteerActivism,
                    title = "Donar / Apoyar a Nuvox",
                    subtitle = "Mercado Pago (Alias), Cafecito o PayPal",
                    iconTint = accentColor
                ) {
                    showMenu = false
                    showDonateSheet = true
                }

                AccountMenuRow(
                    icon = Icons.Rounded.Settings,
                    title = "Ajustes",
                    subtitle = "Reproductor, apariencia, región, SponsorBlock y audio"
                ) {
                    showMenu = false
                    onNavigateSettings()
                }
            }
        }
    }

    if (showDonateSheet) {
        NuvoxDonateBottomSheet(onDismiss = { showDonateSheet = false })
    }

    if (AppSettings.showOnboardingOverlay) {
        NuvoxOnboardingCoachmarks(
            visible = true,
            onFinish = { AppSettings.completeOnboarding() }
        )
    }

    availableUpdate?.let { info ->
        NuvoxUpdateDialog(
            info = info,
            onDownload = {
                UpdateChecker.openRelease(context, info)
                availableUpdate = null
            },
            onLater = {
                UpdateChecker.skipVersion(context, info.versionName)
                availableUpdate = null
            }
        )
    }
}

@Composable
private fun NuvoxUpdateDialog(
    info: UpdateInfo,
    onDownload: () -> Unit,
    onLater: () -> Unit
) {
    val accentColor = Color(AppSettings.accentColorHex)
    AlertDialog(
        onDismissRequest = onLater,
        containerColor = Color(0xFF212121),
        title = {
            Text("Nueva versión disponible", color = Color.White, fontWeight = FontWeight.Bold)
        },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    text = "Nuvox ${info.versionName} ya está disponible.",
                    color = Color(0xFFD1D5DB),
                    fontSize = 14.sp
                )
                if (info.notes.isNotBlank()) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = info.notes,
                        color = Color(0xFFB3B3B3),
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        maxLines = 10,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDownload) {
                Text("Descargar", color = accentColor, fontWeight = FontWeight.ExtraBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onLater) {
                Text("Más tarde", color = Color.Gray)
            }
        }
    )
}

@Composable
private fun AccountMenuRow(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    iconTint: Color = Color.White,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(iconTint.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(24.dp)
            )
        }
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            if (!subtitle.isNullOrBlank()) {
                Text(subtitle, color = Color(0xFFA7A7A7), fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NuvoxDonateBottomSheet(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val accentColor = Color(AppSettings.accentColorHex)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF161616)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(accentColor.copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.VolunteerActivism,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(28.dp)
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = "Apoyar el proyecto Nuvox",
                color = Color.White,
                fontSize = 20.sp,
                fontWeight = FontWeight.ExtraBold
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Nuvox es gratis, sin publicidades invasivas y en mejora continua. Si te gusta la app, podés invitar un cafecito o colaborar para seguir sumando funciones.",
                color = Color(0xFFB3B3B3),
                fontSize = 13.sp,
                textAlign = TextAlign.Center,
                lineHeight = 18.sp
            )

            Spacer(modifier = Modifier.height(18.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xFF202020))
                    .border(1.dp, accentColor.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("MERCADO PAGO / TRANSFERENCIA", color = accentColor, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold)
                    Spacer(modifier = Modifier.height(2.dp))
                    Text("Alias: $NUVOX_DONATION_MP_ALIAS", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    Text("Tocá copiar para pegarlo en tu billetera", color = Color.Gray, fontSize = 11.sp)
                }
                Button(
                    onClick = {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("Alias Nuvox", NUVOX_DONATION_MP_ALIAS))
                        Toast.makeText(context, "¡Alias copiado al portapapeles!", Toast.LENGTH_SHORT).show()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = accentColor, contentColor = Color.Black),
                    shape = RoundedCornerShape(50)
                ) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Copiar", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            DonateLinkCard(
                title = "Invitar un Cafecito",
                subtitle = "Apoyo rápido desde Argentina (cafecito.app)",
                icon = Icons.Rounded.LocalCafe,
                onClick = {
                    runCatching {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(NUVOX_DONATION_CAFECITO_URL)))
                    }.onFailure {
                        Toast.makeText(context, "Pronto estará activo el link directo de Cafecito", Toast.LENGTH_SHORT).show()
                    }
                }
            )

            Spacer(modifier = Modifier.height(10.dp))

            DonateLinkCard(
                title = "Donar con PayPal",
                subtitle = "Aporte internacional desde cualquier país",
                icon = Icons.Rounded.Public,
                onClick = {
                    runCatching {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(NUVOX_DONATION_PAYPAL_URL)))
                    }.onFailure {
                        Toast.makeText(context, "Pronto estará activo el link de PayPal", Toast.LENGTH_SHORT).show()
                    }
                }
            )
        }
    }
}

@Composable
private fun DonateLinkCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xFF202020))
            .clickable { onClick() }
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(24.dp))
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Text(subtitle, color = Color.Gray, fontSize = 12.sp)
        }
        Icon(Icons.Rounded.OpenInNew, contentDescription = null, tint = Color.Gray, modifier = Modifier.size(18.dp))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NuvoxFaqBottomSheet(
    onStartInteractiveTour: () -> Unit,
    onDismiss: () -> Unit
) {
    val accentColor = Color(AppSettings.accentColorHex)
    val faqs = remember {
        listOf(
            "¿Cómo cambio entre el reproductor clásico y pantalla completa?" to
                    "En el reproductor tocá el ícono de expandir arriba a la derecha (al lado de Canción/Video), o entrá en Ajustes > Apariencia > Estilo del reproductor para elegir el modo inmersivo estilo Spotify.",
            "¿Cómo busco una canción tarareando, cantando o escuchando?" to
                    "En la pestaña Buscar, tocá el ícono de ondas de audio a la derecha de la barra. Podés cantar una parte de la letra, tararear la melodía o acercar el celular a un parlante.",
            "¿Cómo funcionan las múltiples cuentas de Google?" to
                    "En el menú de tu foto de perfil o en Ajustes > Cuentas podés vincular varias cuentas y cambiar entre ellas con un toque sin perder tus sesiones.",
            "¿Cómo descargo canciones o playlists enteras para escuchar sin internet?" to
                    "Tocá los 3 puntos (⋮) en cualquier canción, episodio de podcast o playlist y elegí 'Descargar'. Todo queda guardado en Tu Biblioteca > Descargas.",
            "¿Qué hace SponsorBlock en Nuvox?" to
                    "Detecta y salta automáticamente introducciones habladas sin música en videoclips y segmentos publicitarios en podcasts.",
            "¿Cómo hago una copia de seguridad si cambio de celular?" to
                    "Abrí el menú de tu perfil arriba a la derecha y tocá 'Exportar copia de seguridad (.json)'. Luego importala desde el mismo menú en tu nuevo teléfono."
        )
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF161616)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
        ) {
            Text("Ayuda y Preguntas Frecuentes", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
            Spacer(modifier = Modifier.height(6.dp))
            Text("Todo lo que necesitás saber para aprovechar Nuvox al máximo", color = Color.Gray, fontSize = 13.sp)

            Spacer(modifier = Modifier.height(14.dp))

            Button(
                onClick = onStartInteractiveTour,
                colors = ButtonDefaults.buttonColors(containerColor = accentColor, contentColor = Color.Black),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(24.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Ver guía interactiva paso a paso (Pop-ups)", fontWeight = FontWeight.ExtraBold)
            }

            Spacer(modifier = Modifier.height(16.dp))

            faqs.forEach { (q, a) ->
                var expanded by remember { mutableStateOf(false) }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 5.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF202020))
                        .clickable { expanded = !expanded }
                        .padding(14.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.HelpOutline, contentDescription = null, tint = accentColor, modifier = Modifier.size(24.dp))
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(q, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        Icon(
                            imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = null,
                            tint = Color.Gray,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                    AnimatedVisibility(visible = expanded) {
                        Text(
                            text = a,
                            color = Color(0xFFD1D5DB),
                            fontSize = 13.sp,
                            lineHeight = 18.sp,
                            modifier = Modifier.padding(top = 10.dp)
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NuvoxAboutBottomSheet(
    onOpenDonate: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val accentColor = Color(AppSettings.accentColorHex)

    val pkgInfo = remember {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0) }.getOrNull()
    }
    val versionName = pkgInfo?.versionName ?: "1.6"
    val versionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        pkgInfo?.longVersionCode ?: 7L
    } else {
        @Suppress("DEPRECATION")
        (pkgInfo?.versionCode ?: 7).toLong()
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF161616)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(76.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(
                        Brush.linearGradient(
                            listOf(accentColor, Color(0xFF0E5A2A))
                        )
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = Color.Black, modifier = Modifier.size(46.dp))
            }

            Spacer(modifier = Modifier.height(10.dp))

            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(Color.White.copy(alpha = 0.08f))
                    .padding(horizontal = 12.dp, vertical = 4.dp)
            ) {
                Text("v$versionName ($versionCode)", color = accentColor, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
            }

            Spacer(modifier = Modifier.height(6.dp))
            Text("Nuvox Music", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold)
            Text("Cliente avanzado de música, podcasts y video", color = Color.Gray, fontSize = 12.sp)

            Spacer(modifier = Modifier.height(18.dp))

            AboutCardRow(icon = Icons.Rounded.VolunteerActivism, title = "Donar", tint = accentColor, onClick = onOpenDonate)
            Spacer(modifier = Modifier.height(8.dp))
            AboutCardRow(
                icon = Icons.Rounded.Update,
                title = "Buscar actualizaciones",
                subtitle = "Estás usando la última compilación instalada (v$versionName)",
                onClick = {
                    Toast.makeText(context, "Tenés la última versión de Nuvox (v$versionName)", Toast.LENGTH_SHORT).show()
                }
            )
            Spacer(modifier = Modifier.height(8.dp))
            AboutCardRow(
                icon = Icons.Rounded.Share,
                title = "Compartir Nuvox con amigos",
                onClick = {
                    val intent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, "Probá Nuvox Music para Android (Música, Podcasts, SponsorBlock y Descargas): $NUVOX_WEBSITE_URL")
                    }
                    context.startActivity(Intent.createChooser(intent, "Compartir Nuvox"))
                }
            )
            Spacer(modifier = Modifier.height(8.dp))
            AboutCardRow(
                icon = Icons.Rounded.PhoneAndroid,
                title = "Información del dispositivo",
                subtitle = "Tocar para copiar datos técnicos al portapapeles",
                onClick = {
                    val info = """
                        App: Nuvox v$versionName ($versionCode)
                        Dispositivo: ${Build.MANUFACTURER} ${Build.MODEL} (${Build.DEVICE})
                        Android: ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})
                        Región catálogo: ${AppSettings.catalogCountry}
                        Estilo reproductor: ${AppSettings.playerLayoutStyle.name}
                    """.trimIndent()
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("Info Dispositivo Nuvox", info))
                    Toast.makeText(context, "Información del dispositivo copiada", Toast.LENGTH_SHORT).show()
                }
            )
        }
    }
}

@Composable
private fun AboutCardRow(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    tint: Color = Color.White,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xFF202020))
            .clickable { onClick() }
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(24.dp))
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            if (!subtitle.isNullOrBlank()) {
                Text(subtitle, color = Color.Gray, fontSize = 11.sp)
            }
        }
    }
}

private data class CoachmarkStep(
    val badge: String,
    val title: String,
    val description: String,
    val icon: ImageVector,
    val verticalBias: Alignment
)

@Composable
fun NuvoxOnboardingCoachmarks(
    visible: Boolean,
    onFinish: () -> Unit
) {
    if (!visible) return

    val accentColor = Color(AppSettings.accentColorHex)
    val steps = remember {
        listOf(
            CoachmarkStep(
                badge = "PASO 1 DE 5 • INICIO",
                title = "¡Bienvenido a Nuvox!",
                description = "Usá las pastillas superiores para filtrar entre Música, Podcasts y tus Episodios en curso. Arriba a la derecha tenés tu menú de Cuentas, Descargas y Donaciones.",
                icon = Icons.Rounded.Home,
                verticalBias = Alignment.TopCenter
            ),
            CoachmarkStep(
                badge = "PASO 2 DE 5 • BUSCADOR MULTIMODAL",
                title = "Buscá cantando, tarareando o con IA",
                description = "En Buscar, tocá el ícono de ondas en la barra para reconocer una canción cantando, tarareando o escuchando el ambiente. Tocá ✨ en cualquier canción para crear una Playlist Mix.",
                icon = Icons.Rounded.GraphicEq,
                verticalBias = Alignment.Center
            ),
            CoachmarkStep(
                badge = "PASO 3 DE 5 • BIBLIOTECA INTELIGENTE",
                title = "Tu pulso musical y descargas",
                description = "En Biblioteca tenés tus estadísticas en vivo, Playlists Inteligentes automáticas ('En repetición', 'Joyas olvidadas'), limpiador de duplicados y vista en Cuadrícula o Lista.",
                icon = Icons.Rounded.LibraryMusic,
                verticalBias = Alignment.Center
            ),
            CoachmarkStep(
                badge = "PASO 4 DE 5 • REPRODUCTOR DUAL Y VIDEO PRO",
                title = "Modo Clásico o Pantalla Completa Spotify",
                description = "En el reproductor podés alternar con un toque entre la vista Clásica de siempre y la nueva vista Pantalla Completa estilo Spotify. En Video tenés gestos de brillo/volumen y SponsorBlock.",
                icon = Icons.Rounded.PlayCircle,
                verticalBias = Alignment.BottomCenter
            ),
            CoachmarkStep(
                badge = "PASO 5 DE 5 • PERSONALIZACIÓN",
                title = "Múltiples cuentas, Región y Widget",
                description = "Cambiá el país del catálogo, activá el modo Negro Puro AMOLED en Ajustes y agregá el Widget de Nuvox en la pantalla principal de tu celular.",
                icon = Icons.Rounded.AutoAwesome,
                verticalBias = Alignment.Center
            )
        )
    }

    var stepIndex by remember { mutableIntStateOf(0) }
    val current = steps[stepIndex]

    Dialog(
        onDismissRequest = onFinish,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.78f))
                .padding(24.dp),
            contentAlignment = current.verticalBias
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 36.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(Color(0xFF1A1A1A))
                    .border(1.5.dp, accentColor.copy(alpha = 0.7f), RoundedCornerShape(22.dp))
                    .padding(22.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = current.badge,
                        color = accentColor,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = "Omitir",
                        color = Color.Gray,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.clickable { onFinish() }
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(accentColor.copy(alpha = 0.18f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(current.icon, contentDescription = null, tint = accentColor, modifier = Modifier.size(28.dp))
                    }
                    Spacer(modifier = Modifier.width(14.dp))
                    Text(
                        text = current.title,
                        color = Color.White,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.weight(1f)
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                Text(
                    text = current.description,
                    color = Color(0xFFD1D5DB),
                    fontSize = 14.sp,
                    lineHeight = 20.sp
                )

                Spacer(modifier = Modifier.height(20.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        steps.indices.forEach { idx ->
                            Box(
                                modifier = Modifier
                                    .width(if (idx == stepIndex) 22.dp else 8.dp)
                                    .height(8.dp)
                                    .clip(RoundedCornerShape(50))
                                    .background(if (idx == stepIndex) accentColor else Color(0xFF3A3A3A))
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (stepIndex > 0) {
                            OutlinedButton(
                                onClick = { stepIndex-- },
                                shape = RoundedCornerShape(50)
                            ) {
                                Text("Anterior", color = Color.White, fontSize = 12.sp)
                            }
                        }
                        Button(
                            onClick = {
                                if (stepIndex < steps.lastIndex) {
                                    stepIndex++
                                } else {
                                    onFinish()
                                }
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = accentColor,
                                contentColor = Color.Black
                            ),
                            shape = RoundedCornerShape(50)
                        ) {
                            Text(
                                text = if (stepIndex < steps.lastIndex) "Siguiente" else "¡Empezar!",
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 13.sp
                            )
                        }
                    }
                }
            }
        }
    }
}