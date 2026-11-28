package com.marco.nuvox

import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.marco.nuvox.player.LyricsDisplayMode
import com.marco.nuvox.player.LyricsResult
import com.marco.nuvox.player.LyricsTranslationCache
import com.marco.nuvox.player.LyricsTranslationEngine
import com.marco.nuvox.player.LyricsTranslationResult
import com.marco.nuvox.player.LyricsTranslator
import com.marco.nuvox.ui.rememberLyricsTranslationResult
import java.io.File
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.awaitCancellation
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LyricsTrackChangeTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun switchingTracksCancelsTheOldTranslationAndShowsOnlyTheNewOne() {
        val previousStarted = AtomicBoolean(false)
        val previousCancelled = AtomicBoolean(false)
        val secondStarted = AtomicBoolean(false)
        val engine = object : LyricsTranslationEngine {
            override val cacheNamespace = UUID.randomUUID().toString()
            override val languages = listOf("en", "es")
            override suspend fun detectLanguage(sample: String) = "en"
            override suspend fun translateLines(lines: List<String>, source: String, target: String): List<String> {
                if (lines.single() == "First track") {
                    previousStarted.set(true)
                    try {
                        awaitCancellation()
                    } finally {
                        previousCancelled.set(true)
                    }
                }
                secondStarted.set(true)
                return listOf("Segunda canción")
            }
        }
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val translator = LyricsTranslator(engine, LyricsTranslationCache(File(context.cacheDir, "lyrics-switch-test")))
        val first = LyricsResult.PlainOnly("First track")
        val second = LyricsResult.PlainOnly("Second track")
        val track = mutableStateOf("first" to first)
        val requested = mutableStateOf(true)
        compose.setContent {
            val (id, lyrics) = track.value
            val result = rememberLyricsTranslationResult(translator, id, lyrics, null, "es", requested.value, 0)
            val translation = (result as? LyricsTranslationResult.Ready)?.translation
            Text(translation?.displayPlain(lyrics.text, LyricsDisplayMode.TRANSLATED) ?: lyrics.text)
        }
        compose.waitUntil(10_000) { previousStarted.get() }
        compose.runOnIdle {
            requested.value = false
            track.value = "second" to second
        }
        compose.waitUntil(10_000) { previousCancelled.get() }
        compose.onNodeWithText("Second track").assertIsDisplayed()
        compose.onNodeWithText("Segunda canción").assertDoesNotExist()
        compose.runOnIdle {
            check(!secondStarted.get())
            requested.value = true
        }
        compose.waitUntil(10_000) {
            compose.onAllNodes(androidx.compose.ui.test.hasText("Segunda canción"))
                .fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Segunda canción").assertIsDisplayed()
        compose.onNodeWithText("First track").assertDoesNotExist()
    }
}
