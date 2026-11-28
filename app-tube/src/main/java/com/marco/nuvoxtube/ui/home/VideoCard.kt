package com.marco.nuvoxtube.ui.home

import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.marco.nuvoxtube.TubeVideo

// ── Colores compartidos ─────────────────────────────────────────────────
internal val TubeRed = Color(0xFFFF0033)
internal val CardSurface = Color(0xFF161616)
internal val ChipBg = Color(0xFF222222)
internal val MutedText = Color(0xFFAAAAAA)
private val ShimmerBase = Color(0xFF1E1E1E)
private val ShimmerHighlight = Color(0xFF2A2A2A)

// ── VideoCard ───────────────────────────────────────────────────────────

/**
 * Tarjeta de video estilo YouTube: miniatura 16:9 de ancho completo,
 * badge de duración, avatar/inicial del canal, título (máx 2 líneas),
 * subtítulo compacto y menú de 3 puntos.
 */
@Composable
internal fun VideoCard(
    video: TubeVideo,
    onClick: () -> Unit,
    onChannelClick: () -> Unit = {},
    onLike: (() -> Unit)? = null,
    onDownload: (() -> Unit)? = null,
    onDeleteDownload: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var menuExpanded by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        // ── Miniatura 16:9 ──────────────────────────────────────────────
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(12.dp))
                .background(CardSurface)
        ) {
            if (video.thumbnail.isNotBlank()) {
                AsyncImage(
                    model = video.thumbnail,
                    contentDescription = video.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }

            // Badge «Descargado»
            if (video.isDownloaded) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(10.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color(0xFF00AA44).copy(alpha = 0.9f))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = "Descargado",
                        color = Color.White,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            // Badge de duración
            if (video.durationText.isNotBlank()) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(8.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color.Black.copy(alpha = 0.82f))
                        .padding(horizontal = 5.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = video.durationText,
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // ── Fila: avatar + info + menú ──────────────────────────────────
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 2.dp),
            verticalAlignment = Alignment.Top
        ) {
            // Avatar del canal
            if (video.channelAvatar.isNotBlank()) {
                AsyncImage(
                    model = video.channelAvatar,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(ChipBg)
                        .clickable(onClick = onChannelClick)
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(ChipBg)
                        .clickable(onClick = onChannelClick),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = video.channel.take(1).uppercase(),
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp
                    )
                }
            }
            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = video.title,
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    lineHeight = 19.sp
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = video.metaLine,
                    color = MutedText,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // Menú ⋮
            Box {
                IconButton(
                    onClick = { menuExpanded = true },
                    modifier = Modifier.size(28.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MoreVert,
                        contentDescription = "Más opciones",
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                    modifier = Modifier.background(CardSurface)
                ) {
                    if (onLike != null) {
                        DropdownMenuItem(
                            text = { Text("Me gusta", color = Color.White, fontSize = 14.sp) },
                            leadingIcon = {
                                Icon(Icons.Rounded.ThumbUp, contentDescription = null, tint = Color.White)
                            },
                            onClick = { menuExpanded = false; onLike() }
                        )
                    }
                    if (onDownload != null) {
                        DropdownMenuItem(
                            text = { Text("Descargar", color = Color.White, fontSize = 14.sp) },
                            leadingIcon = {
                                Icon(Icons.Rounded.Download, contentDescription = null, tint = Color.White)
                            },
                            onClick = { menuExpanded = false; onDownload() }
                        )
                    }
                    DropdownMenuItem(
                        text = { Text("Ver canal", color = Color.White, fontSize = 14.sp) },
                        leadingIcon = {
                            Icon(Icons.Rounded.AccountCircle, contentDescription = null, tint = Color.White)
                        },
                        onClick = { menuExpanded = false; onChannelClick() }
                    )
                    DropdownMenuItem(
                        text = { Text("Compartir", color = Color.White, fontSize = 14.sp) },
                        leadingIcon = {
                            Icon(Icons.Rounded.Share, contentDescription = null, tint = Color.White)
                        },
                        onClick = {
                            menuExpanded = false
                            context.shareVideo(video.watchUrl, video.title)
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Abrir en YouTube", color = Color.White, fontSize = 14.sp) },
                        leadingIcon = {
                            Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, tint = Color.White)
                        },
                        onClick = {
                            menuExpanded = false
                            context.openInYouTube(video.watchUrl)
                        }
                    )
                    if (video.isDownloaded || onDeleteDownload != null) {
                        DropdownMenuItem(
                            text = { Text("Eliminar descarga", color = TubeRed, fontSize = 14.sp) },
                            leadingIcon = {
                                Icon(Icons.Rounded.Delete, contentDescription = null, tint = TubeRed)
                            },
                            onClick = { menuExpanded = false; onDeleteDownload?.invoke() }
                        )
                    }
                }
            }
        }
    }
}

// ── Shimmer skeleton ────────────────────────────────────────────────────

/**
 * Esqueleto de tarjeta con efecto shimmer para estado de carga.
 */
@Composable
internal fun VideoCardSkeleton(modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "shimmer")
    val translateAnim by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1000f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "shimmer_translate"
    )
    val shimmerBrush = Brush.linearGradient(
        colors = listOf(ShimmerBase, ShimmerHighlight, ShimmerBase),
        start = Offset(translateAnim - 200f, 0f),
        end = Offset(translateAnim + 200f, 0f)
    )

    Column(modifier = modifier.fillMaxWidth()) {
        // Miniatura skeleton
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(12.dp))
                .background(shimmerBrush)
        )
        Spacer(modifier = Modifier.height(10.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 2.dp),
            verticalAlignment = Alignment.Top
        ) {
            // Avatar skeleton
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(shimmerBrush)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                // Título skeleton
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.9f)
                        .height(14.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(shimmerBrush)
                )
                Spacer(modifier = Modifier.height(8.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.6f)
                        .height(14.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(shimmerBrush)
                )
                Spacer(modifier = Modifier.height(6.dp))
                // Subtítulo skeleton
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.4f)
                        .height(12.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(shimmerBrush)
                )
            }
        }
    }
}

// ── Helpers privados ────────────────────────────────────────────────────

private fun Context.shareVideo(url: String, title: String) {
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, title)
        putExtra(Intent.EXTRA_TEXT, url)
    }
    runCatching {
        startActivity(Intent.createChooser(intent, "Compartir video"))
    }.onFailure {
        Toast.makeText(this, "No hay aplicaciones para compartir.", Toast.LENGTH_SHORT).show()
    }
}

private fun Context.openInYouTube(url: String) {
    val intent = Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url))
    try {
        startActivity(
            Intent(intent)
                .setPackage("com.google.android.youtube")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        return
    } catch (_: android.content.ActivityNotFoundException) { /* fallback */ }
    val chooser = Intent.createChooser(intent, "Abrir fuera de Nuvox Tube")
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { startActivity(chooser) }.onFailure {
        Toast.makeText(this, "No se pudo abrir YouTube.", Toast.LENGTH_SHORT).show()
    }
}
