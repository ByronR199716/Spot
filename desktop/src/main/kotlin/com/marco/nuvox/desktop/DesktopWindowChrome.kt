package com.marco.nuvox.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.window.WindowDraggableArea
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CropSquare
import androidx.compose.material.icons.rounded.FilterNone
import androidx.compose.material.icons.rounded.Minimize
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.awt.ComposeWindow
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.FrameWindowScope
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.WindowScope
import androidx.compose.ui.window.WindowState
import com.sun.jna.Library
import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.Structure
import java.awt.Container
import java.awt.EventQueue
import java.awt.Frame
import java.awt.GraphicsEnvironment
import java.awt.Rectangle
import java.awt.Toolkit
import java.awt.Window
import java.awt.event.ComponentAdapter
import java.awt.event.ComponentEvent
import java.awt.event.HierarchyEvent
import java.awt.event.HierarchyListener
import java.awt.event.WindowAdapter
import java.awt.event.WindowEvent
import java.awt.event.WindowStateListener
import javax.swing.JComponent
import javax.swing.RootPaneContainer

internal val LocalDesktopWindowDensity = staticCompositionLocalOf<Density?> { null }

internal data class DesktopWindowGeometrySnapshot(
    val placement: WindowPlacement,
    val position: WindowPosition,
    val size: DpSize,
    val awtBounds: Rectangle?,
    val floatingFallbackBounds: Rectangle? = null
)

private interface WinDwmapi : Library {
    fun DwmSetWindowAttribute(hwnd: Pointer, dwAttribute: Int, pvAttribute: Pointer, cbAttribute: Int): Int
}

@Structure.FieldOrder("left", "top", "right", "bottom")
internal class WinNativeRect : Structure() {
    @JvmField var left: Int = 0
    @JvmField var top: Int = 0
    @JvmField var right: Int = 0
    @JvmField var bottom: Int = 0
}

@Structure.FieldOrder("cbSize", "rcMonitor", "rcWork", "dwFlags")
internal class WinNativeMonitorInfo : Structure() {
    @JvmField var cbSize: Int = size()
    @JvmField var rcMonitor: WinNativeRect = WinNativeRect()
    @JvmField var rcWork: WinNativeRect = WinNativeRect()
    @JvmField var dwFlags: Int = 0
}

private interface WinUser32 : Library {
    fun MonitorFromWindow(hwnd: Pointer, dwFlags: Int): Pointer?
    fun GetMonitorInfoW(hMonitor: Pointer, lpmi: WinNativeMonitorInfo): Boolean
    fun SetWindowPos(
        hWnd: Pointer,
        hWndInsertAfter: Pointer?,
        X: Int,
        Y: Int,
        cx: Int,
        cy: Int,
        uFlags: Int
    ): Boolean
    fun InvalidateRect(hWnd: Pointer, lpRect: Pointer?, bErase: Boolean): Boolean
}

private object WindowsBorderlessDwm {
    private const val DWMWA_USE_IMMERSIVE_DARK_MODE_OLD = 19
    private const val DWMWA_USE_IMMERSIVE_DARK_MODE = 20
    private const val DWMWA_BORDER_COLOR = 34
    private const val DWMWA_COLOR_NONE = -2 // 0xFFFFFFFE

    private const val MONITOR_DEFAULTTONEAREST = 2
    private const val SWP_NOZORDER = 0x0004
    private const val SWP_NOACTIVATE = 0x0010
    private const val SWP_FRAMECHANGED = 0x0020

    private val isWindows: Boolean =
        System.getProperty("os.name").orEmpty().startsWith("Windows", ignoreCase = true)

    private val dwmApi: WinDwmapi? by lazy {
        if (!isWindows) null
        else runCatching { Native.load("dwmapi", WinDwmapi::class.java) }.getOrNull()
    }

    private val user32Api: WinUser32? by lazy {
        if (!isWindows) null
        else runCatching { Native.load("user32", WinUser32::class.java) }.getOrNull()
    }

    fun resolveHwnd(window: Window): Pointer? {
        if (!window.isDisplayable) return null
        val handle = when (window) {
            is ComposeWindow -> runCatching { window.windowHandle }.getOrDefault(0L)
            else -> 0L
        }
        return when {
            handle != 0L -> Pointer(handle)
            else -> runCatching { Native.getComponentPointer(window) }.getOrNull()
        }
    }

    fun apply(window: Window, borderless: Boolean = true) {
        val dwm = dwmApi ?: return
        val hwnd = resolveHwnd(window) ?: return

        runCatching {
            Memory(4).use { ptr ->
                ptr.setInt(0, 1)
                dwm.DwmSetWindowAttribute(hwnd, DWMWA_USE_IMMERSIVE_DARK_MODE, ptr, 4)
                dwm.DwmSetWindowAttribute(hwnd, DWMWA_USE_IMMERSIVE_DARK_MODE_OLD, ptr, 4)
                if (borderless) {
                    ptr.setInt(0, DWMWA_COLOR_NONE)
                    dwm.DwmSetWindowAttribute(hwnd, DWMWA_BORDER_COLOR, ptr, 4)
                }
            }
        }
    }

    fun snapToMonitorPhysicalBounds(window: Window) {
        val user32 = user32Api ?: return
        val hwnd = resolveHwnd(window) ?: return
        runCatching {
            val monitor = user32.MonitorFromWindow(hwnd, MONITOR_DEFAULTTONEAREST) ?: return
            val info = WinNativeMonitorInfo()
            info.write()
            if (user32.GetMonitorInfoW(monitor, info)) {
                info.read()
                val rc = info.rcMonitor
                val width = rc.right - rc.left
                val height = rc.bottom - rc.top
                if (width > 0 && height > 0) {
                    user32.SetWindowPos(
                        hwnd,
                        null,
                        rc.left,
                        rc.top,
                        width,
                        height,
                        SWP_NOZORDER or SWP_NOACTIVATE or SWP_FRAMECHANGED
                    )
                }
            }
        }
    }

    /** La ventana maximizada ocupa el área útil del monitor (sin tapar la barra de tareas). */
    fun fitToWorkArea(window: Window) {
        val user32 = user32Api ?: return
        val hwnd = resolveHwnd(window) ?: return
        runCatching {
            val monitor = user32.MonitorFromWindow(hwnd, MONITOR_DEFAULTTONEAREST) ?: return
            val info = WinNativeMonitorInfo()
            info.write()
            if (!user32.GetMonitorInfoW(monitor, info)) return
            info.read()
            val work = info.rcWork
            val screen = info.rcMonitor
            val width = work.right - work.left
            var height = work.bottom - work.top
            if (width <= 0 || height <= 0) return
            // Barra de tareas oculta automáticamente: dejar 1 px para que pueda aparecer.
            if (width == screen.right - screen.left && height == screen.bottom - screen.top) height -= 1
            user32.SetWindowPos(hwnd, null, work.left, work.top, width, height, SWP_NOZORDER or SWP_NOACTIVATE)
        }
    }

    fun invalidateHwnd(windowId: Long) {
        if (windowId == 0L) return
        val user32 = user32Api ?: return
        runCatching {
            user32.InvalidateRect(Pointer(windowId), null, false)
        }
    }
}

/**
 * Sin el marco de Windows, al maximizar Java cubre también la barra de tareas. Cada vez que la
 * ventana queda maximizada se ajusta al área útil de su monitor. La pantalla completa de los
 * videos no usa el estado maximizado, así que sigue cubriendo todo.
 */
internal fun keepMaximizedInWorkArea(window: Window): () -> Unit {
    val frame = window as? Frame ?: return {}
    val fit = {
        EventQueue.invokeLater {
            if (frame.isDisplayable && (frame.extendedState and Frame.MAXIMIZED_BOTH) == Frame.MAXIMIZED_BOTH) {
                WindowsBorderlessDwm.fitToWorkArea(frame)
            }
        }
    }
    val state = WindowStateListener { fit() }
    val component = object : ComponentAdapter() {
        override fun componentShown(e: ComponentEvent?) = fit()
        override fun componentResized(e: ComponentEvent?) = fit()
        override fun componentMoved(e: ComponentEvent?) = fit()
    }
    frame.addWindowStateListener(state)
    frame.addComponentListener(component)
    fit()
    return {
        frame.removeWindowStateListener(state)
        frame.removeComponentListener(component)
    }
}

internal fun invalidateNativeVideoHwnd(windowId: Long) {
    WindowsBorderlessDwm.invalidateHwnd(windowId)
}

private fun clearSwingBordersAndBackground(container: Container, dark: java.awt.Color) {
    for (component in container.components) {
        component.background = dark
        if (component is JComponent) {
            component.border = null
        }
        if (component is Container) {
            clearSwingBordersAndBackground(component, dark)
        }
    }
}

internal fun configureUndecoratedDesktopWindow(window: Window, borderless: Boolean = true) {
    val dark = java.awt.Color.BLACK
    window.background = dark
    (window as? RootPaneContainer)?.let { container ->
        container.rootPane?.let { root ->
            root.background = dark
            root.border = null
            root.isOpaque = true
        }
        container.layeredPane?.let { layered ->
            layered.background = dark
            layered.border = null
        }
        val content = container.contentPane
        if (content != null) {
            content.background = dark
            if (content is JComponent) {
                content.border = null
                content.isOpaque = true
            }
            clearSwingBordersAndBackground(content, dark)
        }
    }
    WindowsBorderlessDwm.apply(window, borderless = borderless)
}

internal fun currentWindowMonitorBounds(window: Window?): Rectangle {
    val windowBounds = window?.bounds?.takeIf { it.width > 0 && it.height > 0 }
    if (windowBounds != null) {
        val bestDeviceBounds = runCatching {
            GraphicsEnvironment.getLocalGraphicsEnvironment().screenDevices
                .mapNotNull { it.defaultConfiguration?.bounds }
                .maxByOrNull { screen ->
                    val inter = screen.intersection(windowBounds)
                    if (inter.width <= 0 || inter.height <= 0) 0L else inter.width.toLong() * inter.height.toLong()
                }
                ?.takeIf { screen ->
                    val inter = screen.intersection(windowBounds)
                    inter.width > 0 && inter.height > 0
                }
        }.getOrNull()
        if (bestDeviceBounds != null) return Rectangle(bestDeviceBounds)
    }
    window?.graphicsConfiguration?.bounds?.takeIf { it.width > 0 && it.height > 0 }?.let {
        return Rectangle(it)
    }
    val screenSize = Toolkit.getDefaultToolkit().screenSize
    return Rectangle(0, 0, screenSize.width, screenSize.height)
}

private fun revalidateContainerTree(container: Container) {
    if (container is JComponent) {
        container.revalidate()
    } else {
        container.invalidate()
    }
    for (child in container.components) {
        if (child is Container) {
            revalidateContainerTree(child)
        } else {
            child.invalidate()
        }
        child.repaint()
    }
    container.validate()
    container.repaint()
}

internal fun revalidateDesktopWindow(window: Window?) {
    val target = window ?: return
    val task = Runnable {
        if (!target.isDisplayable) return@Runnable
        (target as? RootPaneContainer)?.contentPane?.let { content ->
            revalidateContainerTree(content)
        }
        target.invalidate()
        target.validate()
        target.repaint()
    }
    if (EventQueue.isDispatchThread()) task.run() else EventQueue.invokeLater(task)
}

private fun clearAwtExclusiveFullscreenIfNeeded(window: Window?) {
    val target = window ?: return
    runCatching {
        val device = target.graphicsConfiguration?.device
        if (device?.fullScreenWindow === target) {
            device.fullScreenWindow = null
        }
    }
}

internal fun enterBorderlessFullscreen(window: ComposeWindow?, windowState: WindowState) {
    clearAwtExclusiveFullscreenIfNeeded(window)
    val monitorBounds = currentWindowMonitorBounds(window)
    windowState.placement = WindowPlacement.Floating
    windowState.position = WindowPosition.Absolute(monitorBounds.x.dp, monitorBounds.y.dp)
    windowState.size = DpSize(monitorBounds.width.dp, monitorBounds.height.dp)
    val applyAwt = Runnable {
        val win = window ?: return@Runnable
        clearAwtExclusiveFullscreenIfNeeded(win)
        if ((win.extendedState and Frame.MAXIMIZED_BOTH) != 0) {
            win.extendedState = win.extendedState and Frame.MAXIMIZED_BOTH.inv()
        }
        win.bounds = monitorBounds
        WindowsBorderlessDwm.snapToMonitorPhysicalBounds(win)
        configureUndecoratedDesktopWindow(win)
        revalidateDesktopWindow(win)
    }
    if (EventQueue.isDispatchThread()) applyAwt.run()
    EventQueue.invokeLater(applyAwt)
}

internal fun exitBorderlessFullscreen(
    window: ComposeWindow?,
    windowState: WindowState,
    snapshot: DesktopWindowGeometrySnapshot?
) {
    clearAwtExclusiveFullscreenIfNeeded(window)
    if (snapshot == null) {
        if (windowState.placement == WindowPlacement.Fullscreen) {
            windowState.placement = WindowPlacement.Floating
        }
        revalidateDesktopWindow(window)
        return
    }
    when (snapshot.placement) {
        WindowPlacement.Maximized -> {
            snapshot.floatingFallbackBounds?.takeIf { it.width > 0 && it.height > 0 }?.let { fallback ->
                windowState.position = WindowPosition.Absolute(fallback.x.dp, fallback.y.dp)
                windowState.size = DpSize(fallback.width.dp, fallback.height.dp)
            }
            windowState.placement = WindowPlacement.Maximized
            val applyMax = Runnable {
                val win = window ?: return@Runnable
                clearAwtExclusiveFullscreenIfNeeded(win)
                snapshot.floatingFallbackBounds?.takeIf { it.width > 0 && it.height > 0 }?.let { fallback ->
                    win.extendedState = Frame.NORMAL
                    win.bounds = fallback
                }
                win.extendedState = Frame.MAXIMIZED_BOTH
                configureUndecoratedDesktopWindow(win)
                revalidateDesktopWindow(win)
            }
            if (EventQueue.isDispatchThread()) applyMax.run()
            EventQueue.invokeLater(applyMax)
        }
        else -> {
            windowState.placement = WindowPlacement.Floating
            windowState.position = snapshot.position
            windowState.size = snapshot.size
            val applyFloating = Runnable {
                val win = window ?: return@Runnable
                clearAwtExclusiveFullscreenIfNeeded(win)
                if ((win.extendedState and Frame.MAXIMIZED_BOTH) != 0) {
                    win.extendedState = Frame.NORMAL
                }
                snapshot.awtBounds?.takeIf { it.width > 0 && it.height > 0 }?.let { restored ->
                    win.bounds = restored
                }
                configureUndecoratedDesktopWindow(win)
                revalidateDesktopWindow(win)
            }
            if (EventQueue.isDispatchThread()) applyFloating.run()
            EventQueue.invokeLater(applyFloating)
        }
    }
}

@Composable
private fun SyncUndecoratedWindowChromeEffect(window: Window) {
    DisposableEffect(window) {
        configureUndecoratedDesktopWindow(window)
        var disposed = false
        val syncChrome = {
            EventQueue.invokeLater {
                if (!disposed) configureUndecoratedDesktopWindow(window)
            }
        }
        val hierarchyListener = HierarchyListener { event ->
            if ((event.changeFlags and HierarchyEvent.DISPLAYABILITY_CHANGED.toLong()) != 0L) {
                syncChrome()
            }
        }
        val windowListener = object : WindowAdapter() {
            override fun windowOpened(e: WindowEvent?) = syncChrome()
            override fun windowActivated(e: WindowEvent?) = WindowsBorderlessDwm.apply(window)
        }
        window.addHierarchyListener(hierarchyListener)
        window.addWindowListener(windowListener)
        val stopKeepingWorkArea = keepMaximizedInWorkArea(window)
        syncChrome()
        onDispose {
            disposed = true
            window.removeHierarchyListener(hierarchyListener)
            window.removeWindowListener(windowListener)
            stopKeepingWorkArea()
        }
    }
}

@Composable
internal fun FrameWindowScope.DesktopWindowFrame(
    windowState: WindowState,
    showTitleBar: Boolean,
    onClose: () -> Unit,
    title: String = "SpotMusic",
    content: @Composable () -> Unit
) {
    SyncUndecoratedWindowChromeEffect(window)
    val rootWindowDensity = LocalDensity.current
    val colors = MaterialTheme.colorScheme
    CompositionLocalProvider(LocalDesktopWindowDensity provides rootWindowDensity) {
        Column(Modifier.fillMaxSize().background(if (showTitleBar) colors.background else Color.Black)) {
            if (showTitleBar) {
                val isMaximized = windowState.placement == WindowPlacement.Maximized
                val toggleMaximize = {
                    windowState.placement = if (isMaximized) WindowPlacement.Floating else WindowPlacement.Maximized
                }
                DesktopTitleBarRow(
                    title = title,
                    draggable = !isMaximized,
                    onDoubleTap = toggleMaximize,
                    onMinimize = { windowState.isMinimized = true },
                    isExpanded = isMaximized,
                    expandDescription = if (isMaximized) "Restaurar" else "Maximizar",
                    onToggleExpand = toggleMaximize,
                    onClose = onClose
                )
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                content()
            }
        }
    }
}

@Composable
private fun WindowScope.DesktopTitleBarRow(
    title: String,
    draggable: Boolean,
    onDoubleTap: () -> Unit,
    onMinimize: () -> Unit,
    isExpanded: Boolean,
    expandDescription: String,
    onToggleExpand: () -> Unit,
    onClose: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(34.dp)
            .background(colors.surfaceContainerLowest)
            .padding(end = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val titleContent: @Composable () -> Unit = {
            Row(
                modifier = Modifier.fillMaxSize().padding(start = 14.dp, end = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(colors.primary)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        val dragAreaModifier = Modifier
            .weight(1f)
            .fillMaxHeight()
            .pointerInput(isExpanded) {
                detectTapGestures(onDoubleTap = { onDoubleTap() })
            }
        if (!draggable) {
            Box(modifier = dragAreaModifier) {
                titleContent()
            }
        } else {
            WindowDraggableArea(modifier = dragAreaModifier) {
                titleContent()
            }
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            WindowControlButton(
                icon = Icons.Rounded.Minimize,
                contentDescription = "Minimizar",
                onClick = onMinimize
            )
            WindowControlButton(
                icon = if (isExpanded) Icons.Rounded.FilterNone else Icons.Rounded.CropSquare,
                contentDescription = expandDescription,
                onClick = onToggleExpand
            )
            WindowControlButton(
                icon = Icons.Rounded.Close,
                contentDescription = "Cerrar",
                isClose = true,
                onClick = onClose
            )
        }
    }
}

@Composable
private fun WindowControlButton(
    icon: ImageVector,
    contentDescription: String,
    isClose: Boolean = false,
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val colors = MaterialTheme.colorScheme
    val bg = when {
        isClose && hovered -> Color(0xFFE81123)
        hovered -> colors.surfaceContainerHighest
        else -> Color.Transparent
    }
    val tint = when {
        isClose && hovered -> Color.White
        hovered -> colors.onSurface
        else -> colors.onSurfaceVariant
    }
    Box(
        modifier = Modifier
            .size(width = 34.dp, height = 26.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(bg)
            .hoverable(interaction)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(15.dp)
        )
    }
}
