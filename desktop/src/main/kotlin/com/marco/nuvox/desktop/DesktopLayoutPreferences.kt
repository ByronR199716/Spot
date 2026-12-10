package com.marco.nuvox.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.marco.nuvox.data.KeyValueStores
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.awt.GraphicsEnvironment
import java.awt.Rectangle
import java.io.IOException
import kotlin.properties.ReadWriteProperty
import kotlin.reflect.KProperty

internal enum class DesktopColorMode(val label: String) { DARK("Oscuro"), LIGHT("Claro"), SYSTEM("Sistema") }
internal enum class DesktopSidebarMode(val label: String) { OPEN("Siempre expandido"), HOVER("Expandir al pasar el cursor"), CLOSED("Colapsado") }
internal enum class DesktopMiniSkin(val label: String) { CLASSIC("Clásico"), CASSETTE("Cassette"), VINYL("Vinilo"), Y2K("Y2K") }
internal class DesktopSidebarState {
    private var override by mutableStateOf<Boolean?>(null)
    var hovered = false
    fun isExpanded(hovered: Boolean = this.hovered): Boolean =
        override ?: (DesktopLayoutPreferences.sidebarMode == DesktopSidebarMode.OPEN ||
            DesktopLayoutPreferences.sidebarMode == DesktopSidebarMode.HOVER && hovered)

    fun toggle() {
        override = if (DesktopLayoutPreferences.sidebarMode == DesktopSidebarMode.HOVER && override != null) null else !isExpanded()
    }
}

internal fun restoredDesktopBounds(): Rectangle? {
    if (!DesktopLayoutPreferences.rememberWindow) return null
    val parts = DesktopLayoutPreferences.windowBounds.split(',').mapNotNull(String::toIntOrNull)
    if (parts.size != 4) return null
    val (x, y, width, height) = parts
    val bounds = Rectangle(x, y, width.coerceIn(540, 7680), height.coerceIn(360, 4320))
    return bounds.takeIf {
        GraphicsEnvironment.getLocalGraphicsEnvironment().screenDevices.any { screen ->
            val visible = screen.defaultConfiguration.bounds.intersection(bounds)
            visible.width >= 150 && visible.height >= 80
        }
    }
}

internal object DesktopLayoutPreferences {
    private val store = KeyValueStores.get(dataDir, "desktop_layout")
    val shortcuts = DesktopShortcutBindings(store)
    private var values by mutableStateOf(store.getAllStrings())
    var error by mutableStateOf(false)
        private set

    var colorMode by preference(DesktopColorMode.DARK) { enumValueOf<DesktopColorMode>(it) }
    var sidebarMode by preference(DesktopSidebarMode.OPEN) { enumValueOf<DesktopSidebarMode>(it) }
    var miniSkin by preference(DesktopMiniSkin.CLASSIC) { enumValueOf<DesktopMiniSkin>(it) }
    var uiScale by preference(100) { it.toInt().coerceIn(75, 150) }
    var showBrand by preference(true, String::toBooleanStrict)
    var showQuickActions by preference(true, String::toBooleanStrict)
    var showHomeShortcuts by preference(true, String::toBooleanStrict)
    var showHomeRecents by preference(true, String::toBooleanStrict)
    var reduceMotion by preference(false, String::toBooleanStrict)
    var compactPlayer by preference(false, String::toBooleanStrict)
    var extraPlayerControls by preference(false, String::toBooleanStrict)
    var miniHoverControls by preference(false, String::toBooleanStrict)
    var minimizeToTray by preference(false, String::toBooleanStrict)
    var thinWindowBorder by preference(false, String::toBooleanStrict)
    var rememberWindow by preference(false, String::toBooleanStrict)
    var windowBounds by preference("") { it }
    var miniPosition by preference("") { it }
    var lyricsSize by preference(22) { it.toInt().coerceIn(14, 38) }
    var lyricsFont by preference("Predeterminada") { it }
    var lyricsArtwork by preference(false, String::toBooleanStrict)
    var lyricsLanguage by preference("es") { it }
    var imageCacheMiB by preference(96) { it.toInt().coerceIn(16, 256) }
    var preamp by preference(0) { it.toInt().coerceIn(-12, 12) }
    var normalizeVolume by preference(false, String::toBooleanStrict)
    val lastSection by preference(0) { it.toInt().coerceIn(0, 5) }
    var restoreSession by preference(false, String::toBooleanStrict)

    suspend fun saveLastSection(section: Int) {
        if (section == lastSection) return
        val key = ::lastSection.name
        val encoded = section.toString()
        try {
            withContext(Dispatchers.IO) { store.edit { putString(key, encoded) } }
            values = values + (key to encoded)
            error = false
        } catch (_: IOException) {
            error = true
        }
    }

    fun reset() {
        try {
            store.edit { clear() }
            values = emptyMap()
            shortcuts.reload()
            error = false
        } catch (_: IOException) {
            error = true
        }
    }

    private fun <T> preference(default: T, decode: (String) -> T) = object : ReadWriteProperty<Any?, T> {
        override fun getValue(thisRef: Any?, property: KProperty<*>): T =
            values[property.name]?.let { runCatching { decode(it) }.getOrNull() } ?: default

        override fun setValue(thisRef: Any?, property: KProperty<*>, value: T) {
            if (value == getValue(thisRef, property)) return
            try {
                val encoded = value.toString()
                store.edit { putString(property.name, encoded) }
                values = values + (property.name to encoded)
                error = false
            } catch (_: IOException) {
                error = true
            }
        }
    }
}
