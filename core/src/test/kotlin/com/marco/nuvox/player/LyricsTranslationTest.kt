package com.marco.nuvox.player

import java.io.File
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LyricsTranslationTest {
    @get:Rule val folder = TemporaryFolder()

    @Test
    fun translatesRepeatedVersesOnceAndKeepsOriginalTimestamps() = runBlocking {
        val engine = FakeEngine()
        val original = LyricsResult.Synced(listOf(
            LyricLine(500, "Open the door"),
            LyricLine(1_000, ""),
            LyricLine(1_200, "Open the door"),
            LyricLine(3_500, "Follow the light")
        ))
        val result = ready(translator(engine).translate(original, null, "es"))
        assertEquals(listOf("Open the door", "Follow the light"), engine.lastLines)
        assertEquals("Open the door", result.displayLine(original.lines[0].text, 0, LyricsDisplayMode.ORIGINAL))
        assertEquals("", result.displayLine("", 1, LyricsDisplayMode.BILINGUAL))
        assertEquals("es: Open the door", result.displayLine(original.lines[2].text, 2, LyricsDisplayMode.TRANSLATED))
        assertEquals("Follow the light\nes: Follow the light",
            result.displayLine(original.lines[3].text, 3, LyricsDisplayMode.BILINGUAL))
        assertEquals(listOf(500L, 1_000L, 1_200L, 3_500L), original.lines.map(LyricLine::timeMs))
        assertEquals(2, LyricsRepository.currentLineIndex(original.lines, 3_499L))
    }

    @Test
    fun groupsPlainOriginalAndTranslationWhileKeepingParagraphs() = runBlocking {
        val original = "First line\r\n\r\nSecond line\r\n"
        val result = ready(translator(FakeEngine()).translate(LyricsResult.PlainOnly(original), null, "es"))
        assertEquals(original, result.displayPlain(original, LyricsDisplayMode.ORIGINAL))
        assertEquals("es: First line\n\nes: Second line\n", result.displayPlain(original, LyricsDisplayMode.TRANSLATED))
        assertEquals("First line\nes: First line\n\nSecond line\nes: Second line\n",
            result.displayPlain(original, LyricsDisplayMode.BILINGUAL))
    }

    @Test
    fun cacheSurvivesRestartAndSeparatesDestinationsAndManualSource() = runBlocking {
        val engine = FakeEngine()
        val dir = folder.newFolder()
        val original = LyricsResult.PlainOnly("A verse to translate")
        ready(translator(engine, dir).translate(original, null, "es"))
        val offline = FakeEngine().apply { failure = IOException("offline") }
        val cached = ready(translator(offline, dir).translate(original, null, "es"))
        assertEquals("es: A verse to translate", cached.displayPlain(original.text, LyricsDisplayMode.TRANSLATED))
        assertEquals(0, offline.detections)
        assertEquals(0, offline.translations)
        ready(translator(engine, dir).translate(original, null, "pt"))
        ready(translator(engine, dir).translate(original, "en", "es"))
        ready(translator(engine, dir).translate(LyricsResult.PlainOnly("Different words"), null, "es"))
        assertEquals(4, engine.translations)
        assertEquals(3, engine.detections)
    }

    @Test
    fun concurrentRequestsTranslateOnlyOnce() = runBlocking {
        val engine = FakeEngine()
        val translator = translator(engine)
        val lyrics = LyricsResult.PlainOnly("A repeated request")
        val first = async { translator.translate(lyrics, null, "es") }
        val second = async { translator.translate(lyrics, null, "es") }
        ready(first.await())
        ready(second.await())
        assertEquals(1, engine.translations)
    }

    @Test
    fun missingAmbiguousAndFailedTranslationsLeaveOriginalAvailable() = runBlocking {
        val engine = FakeEngine()
        val translator = translator(engine)
        val lyrics = LyricsResult.PlainOnly("A first line\nA second one")
        assertTrue(translator.translate(LyricsResult.NotFound, null, "es") is LyricsTranslationResult.Unavailable)
        assertEquals(0, engine.detections)
        engine.detectedLanguage = null
        assertTrue(translator.translate(lyrics, null, "es") is LyricsTranslationResult.Unavailable)
        engine.incomplete = true
        assertTrue(translator.translate(lyrics, "en", "es") is LyricsTranslationResult.Unavailable)
        engine.incomplete = false
        engine.failure = IOException("offline")
        assertTrue(translator.translate(lyrics, "en", "es") is LyricsTranslationResult.Unavailable)
        engine.failure = null
        ready(translator.translate(lyrics, "en", "es"))
        assertEquals(3, engine.translations)
        assertEquals("A first line\nA second one", lyrics.text)
    }

    @Test
    fun cancelledTranslationDoesNotPopulateCache() = runBlocking {
        val entered = CompletableDeferred<Unit>()
        val waiting = CompletableDeferred<Unit>()
        val engine = FakeEngine().apply { beforeTranslate = { entered.complete(Unit); waiting.await() } }
        val translator = translator(engine)
        val lyrics = LyricsResult.PlainOnly("A track that changed")
        val active = async { translator.translate(lyrics, null, "es") }
        entered.await()
        active.cancelAndJoin()
        waiting.complete(Unit)
        ready(translator.translate(lyrics, null, "es"))
        assertEquals(2, engine.translations)
    }

    @Test
    fun cacheEnforcesEntryAndByteLimitsAndExpiresEntries() {
        val directory = folder.newFolder()
        var now = 1_800_000_000_000L
        val cache = LyricsTranslationCache(directory, maxEntries = 2, maxBytes = 200) { now }
        val keys = ('a'..'f').map { it.toString().repeat(64) }
        keys.take(3).forEach { cache.write(it, listOf("verse")); now += 2_000 }
        assertNull(cache.read(keys[0], 1))
        assertEquals(listOf("verse"), cache.read(keys[1], 1))
        now += 2_000
        cache.write(keys[3], listOf("y".repeat(130)))
        assertTrue(directory.listFiles().orEmpty().sumOf(File::length) <= 200)
        assertEquals(listOf("y".repeat(130)), cache.read(keys[3], 1))
        now += 7L * 24 * 60 * 60 * 1_000
        assertNull(cache.read(keys[3], 1))
    }

    private fun translator(engine: FakeEngine, dir: File = folder.newFolder()) =
        LyricsTranslator(engine, LyricsTranslationCache(dir))

    private fun ready(result: LyricsTranslationResult) = (result as LyricsTranslationResult.Ready).translation

    private class FakeEngine : LyricsTranslationEngine {
        override val cacheNamespace = "test-v1"
        override val languages = listOf("en", "es", "pt")
        var detectedLanguage: String? = "en"
        var detections = 0
        var translations = 0
        var incomplete = false
        var failure: IOException? = null
        var beforeTranslate: suspend () -> Unit = {}
        var lastLines = emptyList<String>()

        override suspend fun detectLanguage(sample: String): String? {
            detections++
            return detectedLanguage
        }

        override suspend fun translateLines(lines: List<String>, source: String, target: String): List<String> {
            lastLines = lines
            translations++
            beforeTranslate()
            failure?.let { throw it }
            return if (incomplete) emptyList() else lines.map { "$target: $it" }
        }
    }
}
