package com.marco.nuvox.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.nativeKeyCode
import com.marco.nuvox.data.KeyValueStore
import java.awt.event.KeyEvent.*

internal data class DesktopKeyChord(
    val code: Int,
    val ctrl: Boolean = false,
    val alt: Boolean = false,
    val shift: Boolean = false
) {
    val label: String
        get() = listOfNotNull(
            "Ctrl".takeIf { ctrl }, "Alt".takeIf { alt }, "Mayús".takeIf { shift },
            when (code) {
                VK_SPACE -> "Espacio"
                VK_LEFT -> "←"
                VK_RIGHT -> "→"
                VK_UP -> "↑"
                VK_DOWN -> "↓"
                else -> getKeyText(code)
            }
        ).joinToString("+")

    val reserved: Boolean
        get() = code in setOf(VK_ESCAPE, VK_TAB, VK_ENTER) ||
            (alt && code in setOf(VK_F4, VK_LEFT, VK_RIGHT)) ||
            (ctrl && code in setOf(VK_4, VK_7, VK_PLUS, VK_EQUALS, VK_ADD, VK_MINUS, VK_SUBTRACT, VK_0, VK_NUMPAD0)) ||
            (ctrl && !alt && !shift && code in setOf(VK_A, VK_C, VK_V, VK_X, VK_Y, VK_Z))

    fun encode(): String = "$code:${if (ctrl) 1 else 0}${if (alt) 1 else 0}${if (shift) 1 else 0}"

    companion object {
        fun decode(value: String): DesktopKeyChord? {
            val parts = value.split(':')
            val code = parts.firstOrNull()?.toIntOrNull()?.takeIf { it > 0 } ?: return null
            val modifiers = parts.getOrNull(1)?.takeIf { it.length == 3 && it.all { bit -> bit in "01" } } ?: return null
            return DesktopKeyChord(code, modifiers[0] == '1', modifiers[1] == '1', modifiers[2] == '1')
        }
    }
}

internal fun KeyEvent.desktopChord(): DesktopKeyChord? {
    val code = key.nativeKeyCode
    if (isMetaPressed || (nativeKeyEvent as? java.awt.event.KeyEvent)?.isAltGraphDown == true ||
        code in setOf(VK_UNDEFINED, VK_CONTROL, VK_ALT, VK_ALT_GRAPH, VK_SHIFT, VK_META, VK_WINDOWS)) return null
    return DesktopKeyChord(code, isCtrlPressed, isAltPressed, isShiftPressed)
}

internal enum class DesktopShortcut(val label: String, val default: DesktopKeyChord, val playback: Boolean = false, val section: Int? = null) {
    PLAY("Reproducir o pausar", DesktopKeyChord(VK_SPACE), true),
    NEXT("Pista siguiente", DesktopKeyChord(VK_RIGHT, ctrl = true, shift = true), true),
    PREVIOUS("Pista anterior", DesktopKeyChord(VK_LEFT, ctrl = true, shift = true), true),
    VOLUME_UP("Subir volumen", DesktopKeyChord(VK_UP, ctrl = true, shift = true), true),
    VOLUME_DOWN("Bajar volumen", DesktopKeyChord(VK_DOWN, ctrl = true, shift = true), true),
    MUTE("Silenciar o activar sonido", DesktopKeyChord(VK_M, ctrl = true, shift = true), true),
    SEARCH("Abrir buscador", DesktopKeyChord(VK_SPACE, ctrl = true)),
    HOME("Inicio", DesktopKeyChord(VK_1, ctrl = true), section = 0),
    EXPLORE("Explorar", DesktopKeyChord(VK_2, ctrl = true), section = 3),
    TUBE("Tube", DesktopKeyChord(VK_3, ctrl = true), section = 4),
    LIBRARY("Biblioteca", DesktopKeyChord(VK_6, ctrl = true), section = 2),
    SETTINGS("Ajustes", DesktopKeyChord(VK_5, ctrl = true), section = 5),
    MINI("Abrir o cerrar mini reproductor", DesktopKeyChord(VK_P, ctrl = true, shift = true)),
    SIDEBAR("Alternar panel lateral", DesktopKeyChord(VK_B, ctrl = true))
}

internal class DesktopShortcutBindings(private val store: KeyValueStore) {
    private var values by mutableStateOf(store.getAllStrings())

    fun chord(action: DesktopShortcut): DesktopKeyChord? {
        val saved = values[key(action)]
        if (saved == "off") return null
        if (saved != null) return DesktopKeyChord.decode(saved) ?: action.default
        if (action == DesktopShortcut.SEARCH) {
            when (values["searchKey"]) {
                "K" -> return DesktopKeyChord(VK_K, ctrl = true)
                "OFF" -> return null
            }
        }
        return action.default
    }

    fun actionFor(chord: DesktopKeyChord, editingText: Boolean = false): DesktopShortcut? =
        DesktopShortcut.entries.firstOrNull { action ->
            this.chord(action) == chord && (!editingText || (!action.playback && (chord.ctrl || chord.alt)))
        }

    fun assign(action: DesktopShortcut, chord: DesktopKeyChord?): String? {
        if (chord?.reserved == true) return "${chord.label} es un atajo reservado."
        val conflict = chord?.let { actionFor(it) }?.takeUnless { it == action }
        if (conflict != null) return "${chord.label} ya está asignado a «${conflict.label}»."
        store.edit { putString(key(action), chord?.encode() ?: "off") }
        reload()
        return null
    }

    fun restoreDefaults() {
        store.edit {
            DesktopShortcut.entries.forEach { remove(key(it)) }
            remove("searchKey")
        }
        reload()
    }

    fun reload() { values = store.getAllStrings() }

    private fun key(action: DesktopShortcut) = "shortcut.${action.name}"
}
