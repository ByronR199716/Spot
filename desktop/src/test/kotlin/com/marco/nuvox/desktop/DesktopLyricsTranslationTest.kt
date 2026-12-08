package com.marco.nuvox.desktop

import com.marco.nuvox.player.LyricsTranslationUnavailable
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DesktopLyricsTranslationTest {
    @get:Rule val temp = TemporaryFolder()

    @Test
    fun findsBundledApertiumNextToTheInstalledLauncher() {
        val install = temp.newFolder("Programs", "Nuvox")
        val launcher = File(install, "Nuvox.exe").apply { writeText("fixture") }
        val runtime = File(install, "runtime").apply { mkdir() }
        val bundled = createBundledEngine(File(install, "app/resources"))
        val incomplete = temp.newFolder("wrong-resources")
        File(incomplete, "apertium").mkdir()

        assertEquals(bundled, resolveBundledApertiumRoot(incomplete.path, launcher.path, null))
        assertEquals(bundled, resolveBundledApertiumRoot("\$APPDIR\\resources", null, runtime.path))
    }

    @Test
    fun usesConfiguredComposeResourcesInDevelopmentAndIgnoresEmptyDirectories() {
        val resources = temp.newFolder("preparedResources")
        val bundled = createBundledEngine(resources)
        assertEquals(bundled, resolveBundledApertiumRoot(resources.path, null, null))
        assertNull(resolveBundledApertiumRoot(temp.newFolder("empty").path, null, null))
        val staging = temp.newFolder("staging")
        val staged = createBundledEngine(File(staging, "windows-x64"))
        assertEquals(staged, resolveBundledApertiumRoot(staging.path, null, null))
    }

    private fun createBundledEngine(resources: File): File {
        val engine = File(resources, "apertium")
        File(engine, "bin").mkdirs()
        File(engine, "bin/apertium-transfer.exe").writeText("fixture")
        return engine
    }

    @Test
    fun detectsTheSourceLanguageLocally() = runBlocking {
        val engine = DesktopLyricsTranslation()
        assertEquals("en", engine.detectLanguage("The window is closed, but we can still hear the people in the street."))
        assertEquals("es", engine.detectLanguage("La ventana está cerrada, pero todavía podemos escuchar a la gente en la calle."))
    }

    @Test
    fun escapesInputAndDecodesOutputWithoutLosingParagraphs() = runBlocking {
        val engine = DesktopLyricsTranslation { modes, input ->
            assertEquals(listOf("eng-spa", "en-es"), modes)
            assertEquals("<p>Dawn &amp; &lt;light&gt;</p>\n<p>Walk home</p>", input)
            "<p>Alba &amp; luz</p>\n<p>Volvé a casa</p>"
        }
        assertEquals(listOf("Alba & luz", "Volvé a casa"),
            engine.translateLines(listOf("Dawn & <light>", "Walk home"), "en", "es"))
    }

    @Test
    fun rejectsUnsupportedPairsWithoutStartingTheEngine() = runBlocking {
        val engine = DesktopLyricsTranslation { _, _ -> error("Unexpected external process") }
        try {
            engine.translateLines(listOf("Bonjour"), "fr", "en")
            fail("Expected an unsupported pair")
        } catch (expected: LyricsTranslationUnavailable) {
            assertTrue(expected.message.orEmpty().contains("Apertium"))
        }
    }

    @Test
    fun translatesThroughThePortableWindowsEngine() = runBlocking {
        assumeTrue(java.lang.Boolean.getBoolean("nuvox.test.nativeApertium"))
        assertTrue(System.getProperty("os.name").startsWith("Windows"))
        assertFalse(System.getenv("NUVOX_APERTIUM_HOME").isNullOrBlank())
        val engine = DesktopLyricsTranslation()
        val spanish = engine.translateLines(listOf("Good morning", "My house is small."), "en", "es")
        assertEquals(2, spanish.size)
        assertTrue(spanish[0].contains("Buenos días"))
        assertTrue(spanish[1].contains("pequeña"))
        val english = engine.translateLines(listOf("Mi casa es pequeña."), "es", "en")
        assertEquals(1, english.size)
        assertTrue(english.single().contains("small"))
    }

    @Test
    fun usesTheBundledWindowsEngineInBothDirections() = runBlocking {
        val root = System.getProperty("nuvox.test.bundledApertium").orEmpty()
        assumeTrue(root.isNotBlank())
        assertTrue(System.getProperty("os.name").startsWith("Windows"))
        val bundled = DesktopBundledApertium(File(root))
        assertTrue(bundled.hasMode("eng-spa"))
        assertTrue(bundled.hasMode("spa-eng"))
        assertFalse(bundled.hasMode("por-spa"))
        val engine = DesktopLyricsTranslation { modes, input ->
            bundled.translate(modes.first(), input)
        }
        val original = listOf("Good morning & goodbye", "My house is small.")
        val spanish = engine.translateLines(original, "en", "es")
        assertEquals(2, spanish.size)
        assertTrue(spanish[0], spanish[0].contains("Buenos días"))
        assertTrue(spanish[0], spanish[0].contains("&"))
        assertTrue(spanish[1], spanish[1].contains("pequeña"))
        assertTrue("Mi casa es pequeña", engine.translateLines(listOf("Mi casa es pequeña."), "es", "en")
            .single().contains("small"))
    }
}
