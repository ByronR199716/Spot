package com.marco.nuvox.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val PlSheetBg = Color(0xFF181818)
private val PlTileBg = Color(0xFF282828)
private val PlDangerRed = Color(0xFFFF5252)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaylistOptionsSheet(
    playlistName: String,
    isPinned: Boolean,
    onShuffle: () -> Unit,
    onSearchInList: () -> Unit,
    onStartMix: () -> Unit,
    onPlayNext: () -> Unit,
    onAddToQueue: () -> Unit,
    onAddToPlaylistRequest: () -> Unit = {},
    onShare: () -> Unit,
    onPinToggle: () -> Unit,
    onDismiss: () -> Unit,
    subtitle: String = "Playlist",
    thumbnail: String? = null,
    onSortClick: (() -> Unit)? = null,
    onDownloadAll: (() -> Unit)? = null,
    onCleanDuplicates: (() -> Unit)? = null,
    onDeletePlaylist: (() -> Unit)? = null,
    onRenamePlaylist: (() -> Unit)? = null
) {
    val sheetState = rememberModalBottomSheetState()

    LibraryBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = PlSheetBg,
        dragHandle = null
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 24.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 12.dp, top = 18.dp, bottom = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = playlistName,
                        color = Color.White,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = subtitle,
                        color = Color(0xFFA7A7A7),
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Cerrar",
                        tint = Color.White,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }

            HorizontalDivider(color = Color.White.copy(alpha = 0.1f))

            Spacer(modifier = Modifier.height(16.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                PlaylistTopTile(
                    icon = Icons.AutoMirrored.Rounded.PlaylistPlay,
                    label = "Reproducir a continuación",
                    onClick = onPlayNext,
                    modifier = Modifier.weight(1f)
                )
                PlaylistTopTile(
                    icon = Icons.Rounded.Share,
                    label = "Compartir",
                    onClick = onShare,
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            PlaylistFlatOptionRow(
                icon = Icons.Rounded.Shuffle,
                label = "Reproducir aleatoriamente",
                onClick = onShuffle
            )
            PlaylistFlatOptionRow(
                icon = Icons.Rounded.SwapVert,
                label = "Orden: Predeterminado",
                onClick = { onSortClick?.invoke() ?: onDismiss() }
            )
            PlaylistFlatOptionRow(
                icon = Icons.Rounded.Search,
                label = "Buscar en la playlist",
                onClick = onSearchInList
            )
            PlaylistFlatOptionRow(
                icon = Icons.Rounded.AutoAwesome,
                label = "Comenzar mix",
                onClick = onStartMix
            )
            PlaylistFlatOptionRow(
                icon = Icons.AutoMirrored.Rounded.QueueMusic,
                label = "Agregar a la fila",
                onClick = onAddToQueue
            )
            PlaylistFlatOptionRow(
                icon = Icons.AutoMirrored.Rounded.PlaylistAdd,
                label = "Guardar en una playlist",
                onClick = onAddToPlaylistRequest
            )
            PlaylistFlatOptionRow(
                icon = Icons.Rounded.PushPin,
                label = if (isPinned) "Quitar de Accesos directos" else "Fijar en Accesos directos",
                onClick = onPinToggle
            )

            if (onRenamePlaylist != null) {
                PlaylistFlatOptionRow(
                    icon = Icons.Rounded.Edit,
                    label = "Renombrar playlist",
                    onClick = onRenamePlaylist
                )
            }
            if (onDeletePlaylist != null) {
                Spacer(modifier = Modifier.height(4.dp))
                HorizontalDivider(color = Color.White.copy(alpha = 0.1f))
                Spacer(modifier = Modifier.height(4.dp))
                PlaylistFlatOptionRow(
                    icon = Icons.Rounded.Delete,
                    label = "Eliminar playlist de Tu Biblioteca",
                    tint = PlDangerRed,
                    onClick = onDeletePlaylist
                )
            }
        }
    }
}

@Composable
private fun PlaylistTopTile(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .height(82.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(PlTileBg)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = Color.White,
            modifier = Modifier.size(24.dp)
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = label,
            color = Color.White,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun PlaylistFlatOptionRow(
    icon: ImageVector,
    label: String,
    tint: Color = Color.White,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = tint,
            modifier = Modifier.size(24.dp)
        )
        Spacer(modifier = Modifier.width(20.dp))
        Text(
            text = label,
            color = tint,
            fontSize = 15.sp,
            fontWeight = FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
