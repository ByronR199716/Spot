package com.marco.nuvox

import android.content.ActivityNotFoundException
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.marco.nuvox.ui.GoogleSongSearchButton
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class GoogleSongSearchTest {
    @get:Rule val compose = createComposeRule()

    @Test fun shareAndTextSelectionOfferContinueInNuvox() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        for (action in listOf(Intent.ACTION_SEND, Intent.ACTION_PROCESS_TEXT)) {
            val intent = Intent(action).setType("text/plain").setPackage(context.packageName)
            val target = requireNotNull(context.packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY))
            assertEquals(MainActivity::class.java.name, target.activityInfo.name)
            assertEquals("Continuar en Nuvox", target.loadLabel(context.packageManager).toString())
        }
    }

    @Test fun missingMusicShortcutOffersTheAvailableAlternative() {
        val google = "com.google.android.googlequicksearchbox"
        val target = InstrumentationRegistry.getInstrumentation().targetContext
        val launcher = target.packageManager.getLaunchIntentForPackage(google)
        val attempts = mutableListOf<Intent>()
        compose.setContent {
            val activity = LocalContext.current
            val context = remember(activity) {
                object : ContextWrapper(activity) {
                    override fun startActivity(intent: Intent) {
                        attempts.add(intent)
                        if (intent.action != Intent.ACTION_MAIN) throw ActivityNotFoundException()
                    }
                }
            }
            CompositionLocalProvider(LocalContext provides context) {
                GoogleSongSearchButton(tint = Color.White)
            }
        }

        compose.onNodeWithContentDescription("Identificar una canción con Google").performClick()
        compose.onNodeWithText("Buscar una canción con Google").assertIsDisplayed()
        assertEquals("$google.MUSIC_SEARCH", attempts.single().action)
        assertEquals(google, attempts.single().`package`)

        if (launcher != null) {
            compose.onNodeWithText("Abrir Google").performClick()
            assertEquals(launcher.component, attempts[1].component)
        } else {
            compose.onNodeWithText("Entendido").performClick()
            assertEquals(1, attempts.size)
        }
        compose.onNodeWithText("Buscar una canción con Google").assertDoesNotExist()
    }
}
