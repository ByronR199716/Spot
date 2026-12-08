package com.marco.nuvoxtube

import android.content.ClipData
import android.content.ClipboardManager
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.marco.nuvoxtube.ui.home.TubeRed

private val shortsScrim = Color(0xAA101014)
private val shortsText = TextStyle(
    color = Color.White,
    shadow = Shadow(Color.Black, Offset(0f, 2f), blurRadius = 4f)
)

internal val TubeVideo.shortUrl: String get() = "https://youtube.com/shorts/$id"

@Composable
internal fun ShortsHeader(
    muted: Boolean,
    showCloseButton: Boolean,
    onClose: () -> Unit,
    onMute: () -> Unit,
    onSearch: () -> Unit,
    onOptions: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (showCloseButton) {
            IconButton(onClick = onClose) {
                Icon(Icons.Rounded.Close, "Cerrar", tint = Color.White)
            }
        }
        Text(
            text = "Shorts",
            modifier = Modifier.weight(1f),
            style = shortsText,
            fontSize = 21.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Row(Modifier.clip(RoundedCornerShape(16.dp)).background(shortsScrim)) {
            IconButton(onClick = onMute) {
                Icon(
                    if (muted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                    if (muted) "Activar sonido" else "Silenciar",
                    tint = Color.White
                )
            }
            IconButton(onClick = onSearch) {
                Icon(Icons.Rounded.Search, "Buscar", tint = Color.White)
            }
            IconButton(onClick = onOptions) {
                Icon(Icons.Rounded.MoreVert, "Más opciones", tint = Color.White)
            }
        }
    }
}

@Composable
internal fun ShortsActions(
    video: TubeVideo,
    liked: Boolean,
    saved: Boolean,
    onLike: () -> Unit,
    onComments: () -> Unit,
    onSave: () -> Unit,
    onShare: () -> Unit,
    onChannel: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.width(68.dp).clip(RoundedCornerShape(19.dp)).background(shortsScrim)
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        ShortsAction("Me gusta", if (liked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, liked, onLike)
        ShortsAction("Comentarios", Icons.Rounded.ChatBubbleOutline, onClick = onComments)
        ShortsAction(if (saved) "Guardado" else "Guardar", if (saved) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder, saved, onSave)
        ShortsAction("Compartir", Icons.Rounded.Share, onClick = onShare)
        ShortsAction("Canal", Icons.Rounded.AccountCircle, onClick = onChannel) {
            ShortsAvatar(video, RoundedCornerShape(7.dp), Modifier.size(27.dp))
        }
    }
}

@Composable
private fun ShortsAction(
    label: String,
    icon: ImageVector,
    active: Boolean? = null,
    onClick: () -> Unit,
    art: @Composable (() -> Unit)? = null
) {
    Column(
        modifier = Modifier.fillMaxWidth()
            .semantics { if (active != null) selected = active }
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 49.dp).padding(vertical = 5.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically)
    ) {
        if (art != null) art() else Icon(icon, null, tint = if (active == true) TubeRed else Color.White)
        Text(label, style = shortsText, fontSize = 10.sp, textAlign = TextAlign.Center, maxLines = 1)
    }
}

@Composable
internal fun ShortsInfo(
    video: TubeVideo,
    subscribed: Boolean,
    onSubscribe: () -> Unit,
    onChannel: () -> Unit,
    onTitle: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.weight(1f, fill = false).clickable(role = Role.Button, onClick = onChannel),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                ShortsAvatar(video, CircleShape, Modifier.size(32.dp))
                Text(
                    video.channel, style = shortsText, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
            Surface(
                onClick = onSubscribe,
                shape = CircleShape,
                color = if (subscribed) shortsScrim else Color.White,
                contentColor = if (subscribed) Color.White else Color(0xFF16161C)
            ) {
                Text(
                    if (subscribed) "Suscripto" else "Suscribirse",
                    Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
            }
        }
        Text(
            video.title, Modifier.clickable(role = Role.Button, onClick = onTitle),
            style = shortsText, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun ShortsAvatar(video: TubeVideo, shape: Shape, modifier: Modifier) {
    Box(modifier.clip(shape).background(Color(0xFF292932)), contentAlignment = Alignment.Center) {
        Icon(Icons.Rounded.Person, null, tint = Color.White, modifier = Modifier.size(18.dp))
        if (video.channelAvatar.isNotBlank()) {
            AsyncImage(video.channelAvatar, null, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
        }
    }
}

private enum class ShortsOption { MENU, QUALITY, SPEED }

@Composable
internal fun ShortsOptions(
    video: TubeVideo,
    state: PlayerUiState,
    controller: TubePlayerController,
    onOpen: () -> Unit,
    onDownload: () -> Unit,
    onRefresh: (() -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var option by remember { mutableStateOf(ShortsOption.MENU) }
    val current = state.video?.id == video.id
    when (option) {
        ShortsOption.QUALITY -> TubeChoiceSheet(
            "Calidad de video", Icons.Rounded.HighQuality, TubePlayerController.QUALITY_OPTIONS,
            state.qualityHeight, { "${it}p" }, { option = ShortsOption.MENU }
        ) { value ->
            if (current) controller.setQuality(value)
        }
        ShortsOption.SPEED -> TubeChoiceSheet(
            "Velocidad de reproducción", Icons.Rounded.Speed, TubeSettings.SPEED_OPTIONS,
            state.playbackSpeed, { "${it}×" }, { option = ShortsOption.MENU }, controller::setPlaybackSpeed
        )
        ShortsOption.MENU -> TubeSheet("Opciones del Short", onDismiss) {
            TubeRow("Calidad de video", Icons.Rounded.HighQuality, state.qualityLabel, enabled = current) {
                option = ShortsOption.QUALITY
            }
            TubeRow("Velocidad de reproducción", Icons.Rounded.Speed, "${state.playbackSpeed}×") {
                option = ShortsOption.SPEED
            }
            TubeRow(
                "Subtítulos", Icons.Rounded.Subtitles,
                enabled = current && state.hasSubtitles,
                subtitle = when {
                    !current || !state.hasSubtitles -> "No disponibles"
                    state.subtitlesEnabled -> "Activados"
                    else -> "Desactivados"
                }
            ) { controller.toggleSubtitles() }
            if (onRefresh != null) {
                TubeRow("Actualizar Shorts", Icons.Rounded.Refresh, "Cargar un lote nuevo y variado") {
                    onDismiss()
                    onRefresh()
                }
            }
            TubeRow("Abrir en reproductor completo", Icons.Rounded.OpenInFull) {
                onDismiss()
                onOpen()
            }
            TubeRow("Descargar", Icons.Rounded.Download) {
                onDismiss()
                onDownload()
            }
            TubeRow("Copiar enlace", Icons.Rounded.ContentCopy) {
                context.getSystemService(ClipboardManager::class.java)
                    ?.setPrimaryClip(ClipData.newPlainText("Short de YouTube", video.shortUrl))
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                    Toast.makeText(context, "Enlace copiado", Toast.LENGTH_SHORT).show()
                }
                onDismiss()
            }
        }
    }
}
