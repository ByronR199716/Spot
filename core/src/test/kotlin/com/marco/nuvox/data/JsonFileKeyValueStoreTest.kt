package com.marco.nuvox.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.nio.file.Files

class JsonFileKeyValueStoreTest {
    @Rule @JvmField val files = TemporaryFolder()

    @Test fun aWriteFailureKeepsThePreviousStateAndCanBeRetried() {
        val target = File(files.root, "preferences.json")
        val store = JsonFileKeyValueStore(target)
        store.edit { putString("favorite", "previous") }
        assertEquals("previous", JsonFileKeyValueStore(target).getString("favorite"))

        val saved = File(files.root, "previous.json")
        Files.move(target.toPath(), saved.toPath())
        assertTrue(target.mkdir())
        File(target, "blocker").writeText("simulate unavailable destination")

        assertThrows(IOException::class.java) {
            store.edit { putString("favorite", "unsaved") }
        }
        assertEquals("previous", store.getString("favorite"))
        assertEquals("previous", JsonFileKeyValueStore(saved).getString("favorite"))
        assertEquals(setOf("previous.json", "preferences.json"), files.root.list()!!.toSet())

        val blocked = File(files.root, "blocked")
        Files.move(target.toPath(), blocked.toPath())
        Files.move(saved.toPath(), target.toPath())
        store.edit { putString("favorite", "retry") }
        assertEquals("retry", JsonFileKeyValueStore(target).getString("favorite"))
    }
}
