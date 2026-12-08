package com.marco.nuvox.desktop

import com.marco.nuvox.data.JsonFileKeyValueStore
import java.awt.event.KeyEvent.VK_F8
import java.awt.event.KeyEvent.VK_K
import java.awt.event.KeyEvent.VK_TAB
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DesktopShortcutsTest {
    @get:Rule val temp = TemporaryFolder()

    @Test
    fun assignmentsAndDisabledActionsSurviveReload() {
        val file = temp.newFile()
        val bindings = DesktopShortcutBindings(JsonFileKeyValueStore(file))
        val chord = DesktopKeyChord(VK_F8, shift = true)
        assertNull(bindings.assign(DesktopShortcut.NEXT, chord))
        assertNull(bindings.assign(DesktopShortcut.PLAY, null))

        val loaded = DesktopShortcutBindings(JsonFileKeyValueStore(file))
        assertEquals(chord, loaded.chord(DesktopShortcut.NEXT))
        assertNull(loaded.chord(DesktopShortcut.PLAY))
        assertEquals(DesktopShortcut.NEXT, loaded.actionFor(chord))
        assertNull(loaded.actionFor(DesktopShortcut.PLAY.default))
    }

    @Test
    fun conflictingAndReservedChordsLeaveOriginalBindingsIntact() {
        val bindings = DesktopShortcutBindings(JsonFileKeyValueStore(temp.root.resolve("shortcuts.json")))
        val search = DesktopShortcut.SEARCH.default
        assertTrue(bindings.assign(DesktopShortcut.MUTE, search).orEmpty().contains(DesktopShortcut.SEARCH.label))
        assertNotNull(bindings.assign(DesktopShortcut.MUTE, DesktopKeyChord(VK_TAB)))
        assertEquals(DesktopShortcut.MUTE.default, bindings.chord(DesktopShortcut.MUTE))
        assertEquals(DesktopShortcut.SEARCH, bindings.actionFor(search))
        bindings.assign(DesktopShortcut.SEARCH, null)
        assertNull(bindings.assign(DesktopShortcut.MUTE, search))
        assertEquals(DesktopShortcut.MUTE, bindings.actionFor(search))
    }

    @Test
    fun restoreClearsLegacyAndNewOverridesButKeepsOtherPreferences() {
        val file = temp.root.resolve("shortcuts.json")
        val store = JsonFileKeyValueStore(file)
        store.edit { putString("searchKey", "K"); putString("uiScale", "125") }
        val bindings = DesktopShortcutBindings(store)
        assertEquals(DesktopKeyChord(VK_K, ctrl = true), bindings.chord(DesktopShortcut.SEARCH))
        bindings.assign(DesktopShortcut.HOME, null)
        bindings.restoreDefaults()

        val reopened = JsonFileKeyValueStore(file)
        val restored = DesktopShortcutBindings(reopened)
        DesktopShortcut.entries.forEach { assertEquals(it.default, restored.chord(it)) }
        assertNull(reopened.getString("searchKey"))
        assertEquals("125", reopened.getString("uiScale"))
    }

    @Test
    fun blocksEveryPlaybackBindingDuringTextEntry() {
        val bindings = DesktopShortcutBindings(JsonFileKeyValueStore(temp.root.resolve("shortcuts.json")))
        DesktopShortcut.entries.filter { it.playback }.forEach {
            assertNull(bindings.actionFor(it.default, editingText = true))
        }
        assertEquals(DesktopShortcut.SEARCH, bindings.actionFor(DesktopShortcut.SEARCH.default, editingText = true))
    }
}
