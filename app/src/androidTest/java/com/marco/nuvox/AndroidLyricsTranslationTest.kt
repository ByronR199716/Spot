package com.marco.nuvox

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import com.marco.nuvox.player.AndroidLyricsModels
import com.marco.nuvox.player.AndroidLyricsTranslation
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AndroidLyricsTranslationTest {
    @Test
    fun identifiesEnglishAndSpanishWithoutDownloadingTranslationModels() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val engine = AndroidLyricsTranslation(context)
        assertEquals("en", engine.detectLanguage("The moon is still above the garden. I can see the stars from my window."))
        assertEquals("es", engine.detectLanguage("La luna sigue sobre el jardín. Desde mi ventana puedo ver las estrellas."))
    }

    @Test
    fun translatesWithTheDownloadedModel() = runBlocking {
        assumeTrue(InstrumentationRegistry.getArguments().getString("nuvoxRealTranslation") == "true")
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val engine = AndroidLyricsTranslation(context)
        val result = engine.translateLines(listOf("Good morning", "Thank you very much"), "en", "es")
        assertEquals(2, result.size)
        assertTrue(result[0].lowercase().contains("días"))
        assertTrue(result[1].lowercase().contains("gracias"))
    }

    @Test
    fun listsAndDeletesOnlyTheDownloadedModel() = runBlocking {
        assumeTrue(InstrumentationRegistry.getArguments().getString("nuvoxModelRemoval") == "true")
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val engine = AndroidLyricsTranslation(context)
        engine.translateLines(listOf("Good morning"), "en", "es")
        val installed = AndroidLyricsModels.downloaded()
        assertTrue("es" in installed)
        assertFalse("en" in installed)
        AndroidLyricsModels.delete("es")
        assertEquals(installed - "es", AndroidLyricsModels.downloaded())
        engine.translateLines(listOf("Good evening"), "en", "es")
        assertEquals(installed, AndroidLyricsModels.downloaded())
    }

    @Test
    fun translatesWhileLocalAudioKeepsPlaying() = runBlocking {
        assumeTrue(InstrumentationRegistry.getArguments().getString("nuvoxRealTranslation") == "true")
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val engine = AndroidLyricsTranslation(context)
        engine.translateLines(listOf("Good morning"), "en", "es")
        val clip = File.createTempFile("lyrics-model-playback-", ".wav", context.cacheDir)
        val audio = ByteArray(16_000 * 2 * 24)
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
            .put("RIFF".toByteArray()).putInt(36 + audio.size).put("WAVEfmt ".toByteArray())
            .putInt(16).putShort(1).putShort(1).putInt(16_000).putInt(32_000).putShort(2).putShort(16)
            .put("data".toByteArray()).putInt(audio.size).array()
        clip.outputStream().use { it.write(header); it.write(audio) }
        val player = withContext(Dispatchers.Main) { ExoPlayer.Builder(context).build() }
        try {
            val start = withContext(Dispatchers.Main) {
                player.setMediaItem(MediaItem.fromUri(android.net.Uri.fromFile(clip)))
                player.prepare()
                player.play()
                withTimeout(10_000) { while (!player.isPlaying) delay(25) }
                player.currentPosition
            }
            val lines = (1..48).map { "The morning is quiet in room number $it." }
            assertEquals(lines.size, engine.translateLines(lines, "en", "es").size)
            withContext(Dispatchers.Main) {
                assertTrue(player.isPlaying)
                assertTrue(player.currentPosition > start)
            }
        } finally {
            withContext(Dispatchers.Main) { player.release() }
            clip.delete()
        }
    }
}
