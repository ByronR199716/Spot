package com.marco.nuvox.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.window.WindowDraggableArea
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.awt.ComposeWindow
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.*
import java.awt.Dimension
import java.awt.Frame
import java.awt.Insets
import java.awt.Point
import java.awt.Rectangle
import java.awt.Toolkit

private val floatingWindowSize = DpSize(352.dp, 104.dp)

internal fun miniPlayerLocation(bounds: Rectangle, insets: Insets, size: Dimension): Point {
    val margin = 12
    return Point(
        (bounds.x + bounds.width - insets.right - size.width - margin).coerceAtLeast(bounds.x + insets.left),
        (bounds.y + bounds.height - insets.bottom - size.height - margin).coerceAtLeast(bounds.y + insets.top)
    )
}

@Composable
internal fun ApplicationScope.DesktopMiniPlayerWindow(
    owner: ComposeWindow,
    mainState: WindowState,
    enabled: Boolean,
    content: @Composable FrameWindowScope.(restore: () -> Unit, dismiss: () -> Unit) -> Unit
) {
    val minimized = mainState.isMinimized
    var dismissed by remember(minimized) { mutableStateOf(false) }
    val state = remember { WindowState(position = WindowPosition.PlatformDefault, size = floatingWindowSize) }
    val show = minimized && enabled && !dismissed
    LaunchedEffect(show, owner) {
        if (show && state.position !is WindowPosition.Absolute) {
            val monitor = owner.graphicsConfiguration
            val position = miniPlayerLocation(
                monitor.bounds,
                Toolkit.getDefaultToolkit().getScreenInsets(monitor),
                Dimension(floatingWindowSize.width.value.toInt(), floatingWindowSize.height.value.toInt())
            )
            state.position = WindowPosition.Absolute(position.x.dp, position.y.dp)
        }
    }
    if (show && state.position is WindowPosition.Absolute) {
        val dismiss = { dismissed = true }
        Window(
            onCloseRequest = dismiss,
            state = state,
            title = "Mini reproductor de SpotMusic",
            undecorated = true,
            transparent = true,
            alwaysOnTop = true,
            resizable = false
        ) {
            val restore = {
                mainState.isMinimized = false
                owner.extendedState = owner.extendedState and Frame.ICONIFIED.inv()
                owner.toFront()
                owner.requestFocus()
            }
            content(restore, dismiss)
        }
    }
}

@Composable
internal fun FrameWindowScope.DesktopMiniPlayerCard(
    title: String?,
    artist: String,
    artwork: String,
    progress: Float,
    isPlaying: Boolean,
    loading: Boolean,
    onPrevious: () -> Unit,
    onToggle: () -> Unit,
    onNext: () -> Unit,
    onRestore: () -> Unit,
    onClose: () -> Unit
) {
    val accent = MaterialTheme.colorScheme.primary
    val shape = RoundedCornerShape(16.dp)
    val enabled = title != null && !loading
    val background = Brush.linearGradient(
        listOf(lerp(Color(0xFF171B24), accent, 0.12f).copy(alpha = 0.97f), Color(0xF5161820))
    )

    Box(Modifier.fillMaxSize().padding(6.dp).shadow(5.dp, shape, clip = false)) {
        Box(Modifier.fillMaxSize().clip(shape).border(1.dp, Color.White.copy(alpha = 0.12f), shape)) {
            WindowDraggableArea(Modifier.fillMaxSize()) {
                Box(Modifier.fillMaxSize().background(background)) {
                    Row(
                        modifier = Modifier.fillMaxSize().padding(start = 12.dp, end = 114.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RemoteImage(artwork, Modifier.size(56.dp).clip(RoundedCornerShape(10.dp)))
                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(
                                title ?: "Nada en reproducción",
                                color = Color.White,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (artist.isNotBlank()) {
                                Text(
                                    artist,
                                    color = Color.White.copy(alpha = 0.60f),
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                    Box(
                        Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(3.dp)
                            .background(Color.White.copy(alpha = 0.10f))
                    ) {
                        Box(Modifier.fillMaxHeight().fillMaxWidth(progress).background(accent))
                    }
                }
            }
            Row(Modifier.align(Alignment.TopEnd).padding(top = 4.dp, end = 6.dp)) {
                MiniWindowAction(Icons.Filled.OpenInFull, "Restaurar ventana", onRestore)
                MiniWindowAction(Icons.Filled.Close, "Cerrar mini reproductor", onClose)
            }
            Row(
                Modifier.align(Alignment.CenterEnd).padding(top = 14.dp, end = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onPrevious, enabled = enabled, modifier = Modifier.size(30.dp)) {
                    Icon(Icons.Filled.SkipPrevious, "Anterior", Modifier.size(19.dp))
                }
                IconButton(
                    onClick = onToggle,
                    enabled = enabled,
                    modifier = Modifier.size(36.dp).clip(CircleShape),
                    colors = IconButtonDefaults.iconButtonColors(
                        containerColor = accent,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        disabledContainerColor = accent.copy(alpha = 0.18f)
                    )
                ) {
                    if (loading) {
                        CircularProgressIndicator(Modifier.size(16.dp), color = accent, strokeWidth = 2.dp)
                    } else {
                        Icon(
                            if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                            if (isPlaying) "Pausar" else "Reproducir",
                            Modifier.size(22.dp)
                        )
                    }
                }
                IconButton(onClick = onNext, enabled = enabled, modifier = Modifier.size(30.dp)) {
                    Icon(Icons.Filled.SkipNext, "Siguiente", Modifier.size(19.dp))
                }
            }
        }
    }
}

@Composable
private fun MiniWindowAction(icon: ImageVector, label: String, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    IconButton(
        onClick = onClick,
        interactionSource = interaction,
        modifier = Modifier.size(24.dp),
        colors = IconButtonDefaults.iconButtonColors(
            containerColor = if (hovered) Color.White.copy(alpha = 0.13f) else Color.Transparent,
            contentColor = Color.White.copy(alpha = if (hovered) 1f else 0.57f)
        )
    ) {
        Icon(icon, label, Modifier.size(14.dp))
    }
}
