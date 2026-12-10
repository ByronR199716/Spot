package com.marco.nuvox.desktop

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.hoverable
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.onFocusChanged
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

internal fun shouldShowDesktopMiniPlayer(
    manual: Boolean,
    minimized: Boolean,
    enabled: Boolean,
    dismissed: Boolean,
    hasMusic: Boolean,
    hasTubeVideo: Boolean
): Boolean = manual || (minimized && enabled && !dismissed && (hasMusic || hasTubeVideo))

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
    show: Boolean,
    dismiss: () -> Unit,
    onKeyEvent: (androidx.compose.ui.input.key.KeyEvent) -> Boolean,
    content: @Composable FrameWindowScope.(restore: () -> Unit, dismiss: () -> Unit) -> Unit
) {
    val state = remember {
        val parts = DesktopLayoutPreferences.miniPosition.split(',').mapNotNull(String::toIntOrNull)
        val position = if (parts.size == 2) WindowPosition(parts[0].dp, parts[1].dp) else WindowPosition.PlatformDefault
        WindowState(position = position, size = floatingWindowSize)
    }
    val reset = DesktopLayoutPreferences.miniPosition.isBlank()
    LaunchedEffect(show, owner, reset) {
        val position = state.position as? WindowPosition.Absolute
        val visible = position != null && java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment().screenDevices.any {
            val area = it.defaultConfiguration.bounds.intersection(
                Rectangle(position.x.value.toInt(), position.y.value.toInt(),
                    floatingWindowSize.width.value.toInt(), floatingWindowSize.height.value.toInt())
            )
            area.width >= 100 && area.height >= 44
        }
        if (show && (reset || !visible)) {
            val monitor = owner.graphicsConfiguration
            val defaultPosition = miniPlayerLocation(
                monitor.bounds,
                Toolkit.getDefaultToolkit().getScreenInsets(monitor),
                Dimension(floatingWindowSize.width.value.toInt(), floatingWindowSize.height.value.toInt())
            )
            state.position = WindowPosition.Absolute(defaultPosition.x.dp, defaultPosition.y.dp)
        }
    }
    LaunchedEffect(show, state) {
        if (show) snapshotFlow { state.position }.collectLatest { position ->
            delay(300)
            if (position is WindowPosition.Absolute) {
                DesktopLayoutPreferences.miniPosition = "${position.x.value.toInt()},${position.y.value.toInt()}"
            }
        }
    }
    if (show && state.position is WindowPosition.Absolute) {
        Window(
            onCloseRequest = dismiss,
            state = state,
            title = "Mini reproductor de SpotMusic",
            undecorated = true,
            transparent = true,
            alwaysOnTop = true,
            onPreviewKeyEvent = onKeyEvent,
            resizable = false
        ) {
            val restore = {
                dismiss()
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
    onPrevious: (() -> Unit)?,
    onToggle: () -> Unit,
    onNext: (() -> Unit)?,
    onRestore: () -> Unit,
    onClose: () -> Unit,
    animateProgress: Boolean = false
) {
    val progressBar = if (animateProgress && !DesktopLayoutPreferences.reduceMotion) {
        animateFloatAsState(progress, tween(durationMillis = 250, easing = LinearEasing))
    } else rememberUpdatedState(progress)
    val skin = DesktopLayoutPreferences.miniSkin
    val accent = when (skin) {
        DesktopMiniSkin.CLASSIC -> Color(0xFF38D98B)
        DesktopMiniSkin.CASSETTE -> Color(0xFFF3C27C)
        DesktopMiniSkin.VINYL -> Color(0xFF92DEA5)
        DesktopMiniSkin.Y2K -> Color(0xFFC7C9FF)
    }
    val shape = RoundedCornerShape(when (skin) {
        DesktopMiniSkin.CLASSIC -> 16.dp
        DesktopMiniSkin.CASSETTE -> 8.dp
        DesktopMiniSkin.VINYL -> 28.dp
        DesktopMiniSkin.Y2K -> 22.dp
    })
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    var focused by remember { mutableStateOf(false) }
    val showPlayback = !DesktopLayoutPreferences.miniHoverControls || hovered || focused
    val enabled = title != null && !loading
    val base = when (skin) {
        DesktopMiniSkin.CLASSIC -> Color(0xFF101916)
        DesktopMiniSkin.CASSETTE -> Color(0xFF30251E)
        DesktopMiniSkin.VINYL -> Color(0xFF161816)
        DesktopMiniSkin.Y2K -> Color(0xFF23284A)
    }
    val background = Brush.linearGradient(listOf(lerp(base, accent, .20f), base))

    Box(Modifier.fillMaxSize().hoverable(interaction).onFocusChanged { focused = it.hasFocus }.focusGroup()
        .padding(6.dp).shadow(5.dp, shape, clip = false)) {
        Box(Modifier.fillMaxSize().clip(shape).border(1.dp, Color.White.copy(alpha = 0.12f), shape)) {
            WindowDraggableArea(Modifier.fillMaxSize()) {
                Box(Modifier.fillMaxSize().background(background)) {
                    Row(
                        modifier = Modifier.fillMaxSize().padding(start = 12.dp, end = if (showPlayback) 114.dp else 42.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val artworkShape = if (skin == DesktopMiniSkin.VINYL) CircleShape else RoundedCornerShape(8.dp)
                        Box(Modifier.size(56.dp).clip(artworkShape), contentAlignment = Alignment.Center) {
                            RemoteImage(artwork, Modifier.fillMaxSize())
                            if (skin == DesktopMiniSkin.VINYL) {
                                Box(Modifier.size(12.dp).background(base, CircleShape).border(2.dp, accent, CircleShape))
                            }
                            if (skin == DesktopMiniSkin.CASSETTE) {
                                Row(Modifier.align(Alignment.BottomCenter).padding(4.dp).background(base, CircleShape)
                                    .padding(horizontal = 6.dp, vertical = 3.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    repeat(2) { Box(Modifier.size(6.dp).border(1.dp, accent, CircleShape)) }
                                }
                            }
                        }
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
                            .drawBehind {
                                drawRect(accent, size = size.copy(width = size.width * progressBar.value))
                            }
                    )
                }
            }
            Row(Modifier.align(Alignment.TopEnd).padding(top = 4.dp, end = 6.dp)) {
                MiniWindowAction(Icons.Filled.OpenInFull, "Restaurar ventana", onRestore)
                MiniWindowAction(Icons.Filled.Close, "Cerrar mini reproductor", onClose)
            }
            Row(
                Modifier.align(Alignment.CenterEnd).padding(top = 14.dp, end = 8.dp).alpha(if (showPlayback) 1f else 0f),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { onPrevious?.invoke() }, enabled = enabled && onPrevious != null, modifier = Modifier.size(30.dp)) {
                    Icon(Icons.Filled.SkipPrevious, "Anterior", Modifier.size(19.dp))
                }
                IconButton(
                    onClick = onToggle,
                    enabled = enabled,
                    modifier = Modifier.size(36.dp).clip(CircleShape),
                    colors = IconButtonDefaults.iconButtonColors(
                        containerColor = accent,
                        contentColor = Color.Black,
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
                IconButton(onClick = { onNext?.invoke() }, enabled = enabled && onNext != null, modifier = Modifier.size(30.dp)) {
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
