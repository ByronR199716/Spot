package com.marco.nuvox.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage

sealed class OptionsTarget {
    data class Song(val title: String, val artist: String, val thumbnail: String?) : OptionsTarget()
    data class Playlist(val title: String, val subtitle: String, val thumbnail: String?) : OptionsTarget()
}

private val SheetBg = Color(0xFF141414)
private val CardBg = Color(0xFF1F1F1F)
private val CardBorder = Color(0xFF2C2C2C)
private val SubtleGray = Color(0xFFA7A7A7)
private val DangerRed = Color(0xFFFF5252)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SongOptionsSheet(
    target: OptionsTarget,
    isDownloaded: Boolean,
    isDownloading: Boolean,
    isPinned: Boolean,
    onDismiss: () -> Unit,
    onPlayNext: () -> Unit,
    onAddToQueue: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onShare: () -> Unit,
    onStartMix: () -> Unit,
    onCreatePlaylistFromSong: (() -> Unit)? = null,
    onDownloadToggle: () -> Unit,
    onPinToShortcut: (() -> Unit)? = null,
    onPinToggle: () -> Unit,
    isFavorite: Boolean? = null,
    onToggleFavorite: (() -> Unit)? = null,
    onGoToArtist: (() -> Unit)? = null,
    onGoToAlbum: (() -> Unit)? = null
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val accent = MaterialTheme.colorScheme.primary
    val (title, subtitle, thumbnail) = when (target) {
        is OptionsTarget.Song -> Triple(target.title, target.artist, target.thumbnail)
        is OptionsTarget.Playlist -> Triple(target.title, target.subtitle, target.thumbnail)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = SheetBg,
        dragHandle = { BottomSheetDefaults.DragHandle(color = Color(0xFF444444)) }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp)
        ) {
            // --- Cabecera con portada, título/artista, botón de favorito y cerrar ---
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(Color(0xFF1E2D24), CardBg)
                        )
                    )
                    .border(1.dp, CardBorder, RoundedCornerShape(14.dp))
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AsyncImage(
                    model = thumbnail,
                    contentDescription = title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(56.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color.DarkGray)
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        color = Color.White,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (subtitle.isNotBlank()) {
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = subtitle,
                            color = if (onGoToArtist != null) accent else SubtleGray,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = if (onGoToArtist != null) {
                                Modifier.clickable { onGoToArtist() }
                            } else {
                                Modifier
                            }
                        )
                    }
                }

                if (isFavorite != null && onToggleFavorite != null) {
                    IconButton(onClick = onToggleFavorite) {
                        Icon(
                            imageVector = if (isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                            contentDescription = if (isFavorite) "Quitar de favoritos" else "Agregar a favoritos",
                            tint = if (isFavorite) accent else Color.White,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }

                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.08f))
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Cerrar",
                        tint = Color.LightGray,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // --- 3 Acciones Rápidas superiores ---
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                QuickTileButton(
                    icon = Icons.AutoMirrored.Rounded.PlaylistPlay,
                    label = "Reproducir\nsiguiente",
                    onClick = onPlayNext,
                    modifier = Modifier.weight(1f)
                )
                QuickTileButton(
                    icon = Icons.AutoMirrored.Rounded.PlaylistAdd,
                    label = "Guardar en\nplaylist",
                    onClick = onAddToPlaylist,
                    modifier = Modifier.weight(1f)
                )
                QuickTileButton(
                    icon = Icons.Rounded.Share,
                    label = if (target is OptionsTarget.Playlist) "Compartir\nplaylist" else "Compartir\ncanción",
                    onClick = onShare,
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            // --- Bloque 1: Cola y Radio Inteligente ---
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(CardBg)
                    .border(1.dp, CardBorder, RoundedCornerShape(14.dp))
            ) {
                OptionRow(
                    icon = Icons.Rounded.AutoAwesome,
                    label = if (target is OptionsTarget.Playlist) "Mix inteligente de esta playlist" else "Mix inteligente de esta canción",
                    subtitle = if (target is OptionsTarget.Playlist) "Usa la primera canción como punto de partida"
                        else "Reproduce este tema y arma una radio similar",
                    tint = accent,
                    onClick = onStartMix
                )

                if (onCreatePlaylistFromSong != null) {
                    SheetDivider()
                    OptionRow(
                        icon = Icons.Rounded.AutoAwesome,
                        label = "Crear playlist Mix en Biblioteca",
                        subtitle = "Genera y guarda ~22 canciones similares",
                        tint = accent,
                        onClick = onCreatePlaylistFromSong
                    )
                }

                SheetDivider()
                OptionRow(
                    icon = Icons.AutoMirrored.Rounded.QueueMusic,
                    label = "Agregar al final de la fila",
                    subtitle = "Se reproducirá después de la cola actual",
                    tint = Color.White,
                    onClick = onAddToQueue
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            // --- Bloque 2: Descarga, Biblioteca y Navegación ---
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(CardBg)
                    .border(1.dp, CardBorder, RoundedCornerShape(14.dp))
            ) {
                OptionRow(
                    icon = if (isDownloaded) Icons.Rounded.DownloadDone else Icons.Rounded.Download,
                    label = when {
                        isDownloading -> "Descargando audio..."
                        isDownloaded -> "Descargada (Tocar para eliminar)"
                        else -> "Descargar para escuchar sin conexión"
                    },
                    subtitle = when {
                        isDownloading -> "Guardando archivo en tu dispositivo"
                        isDownloaded -> "Disponible offline en Tu Biblioteca > Descargas"
                        else -> "Guarda el audio en tu teléfono"
                    },
                    tint = when {
                        isDownloading -> accent
                        isDownloaded -> DangerRed
                        else -> Color.White
                    },
                    onClick = onDownloadToggle,
                    enabled = !isDownloading,
                    loading = isDownloading
                )

                SheetDivider()
                OptionRow(
                    icon = Icons.Rounded.PushPin,
                    label = if (isPinned) "Desfijar de Tu Biblioteca" else "Fijar arriba en Tu Biblioteca",
                    subtitle = if (isPinned) "Quita este acceso rápido de tus fijados" else "Aparecerá primero en la sección Fijados",
                    tint = if (isPinned) accent else Color.White,
                    onClick = onPinToggle
                )

                if (onPinToShortcut != null) {
                    SheetDivider()
                    OptionRow(
                        icon = Icons.Rounded.PushPin,
                        label = "Crear acceso directo en Inicio",
                        subtitle = "Abre este contenido desde el inicio del teléfono",
                        tint = Color.White,
                        onClick = onPinToShortcut
                    )
                }

                if (onGoToArtist != null) {
                    SheetDivider()
                    OptionRow(
                        icon = Icons.Rounded.Person,
                        label = "Ir al artista",
                        subtitle = subtitle.takeIf { it.isNotBlank() } ?: "Ver perfil y discografía",
                        tint = Color.White,
                        onClick = onGoToArtist
                    )
                }

                if (onGoToAlbum != null) {
                    SheetDivider()
                    OptionRow(
                        icon = Icons.Rounded.Album,
                        label = "Ir al álbum",
                        subtitle = "Abrir el disco completo de esta canción",
                        tint = Color.White,
                        onClick = onGoToAlbum
                    )
                }
            }
        }
    }
}

@Composable
private fun SheetDivider() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 56.dp, end = 16.dp)
            .height(1.dp)
            .background(Color(0xFF2A2A2A))
    )
}

@Composable
private fun QuickTileButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(CardBg)
            .border(1.dp, CardBorder, RoundedCornerShape(12.dp))
            .clickable { onClick() }
            .padding(vertical = 12.dp, horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.07f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = Color.White,
                modifier = Modifier.size(24.dp)
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = label,
            color = Color.White,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            lineHeight = 14.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun OptionRow(
    icon: ImageVector,
    label: String,
    subtitle: String? = null,
    tint: Color,
    onClick: () -> Unit,
    enabled: Boolean = true,
    loading: Boolean = false
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled) { onClick() }
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(tint.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center
        ) {
            if (loading) {
                CircularProgressIndicator(
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp
                )
            } else {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = tint,
                    modifier = Modifier.size(24.dp)
                )
            }
        }
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                color = Color.White,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    color = SubtleGray,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
