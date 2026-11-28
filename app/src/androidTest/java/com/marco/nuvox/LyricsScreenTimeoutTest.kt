package com.marco.nuvox

import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.marco.nuvox.data.AppSettings
import com.marco.nuvox.player.rememberMediaController
import com.marco.nuvox.ui.PlayerScreen
import com.marco.nuvox.ui.theme.NuvoxTheme
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LyricsScreenTimeoutTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun collapsingLyricsReleasesScreenOnWhileThePlayerRemainsOpen() {
        val previousSetting = compose.runOnIdle {
            AppSettings.init(compose.activity)
            AppSettings.keepScreenOnLyrics.also { AppSettings.updateKeepScreenOnLyrics(true) }
        }
        try {
            lateinit var playerView: View
            compose.setContent {
                val view = LocalView.current
                SideEffect { playerView = view }
                NuvoxTheme {
                    PlayerScreen(controller = rememberMediaController().value, onBackClick = {})
                }
            }

            compose.waitUntil(10_000) {
                compose.onNodeWithText("LETRA").isDisplayed()
            }
            compose.runOnIdle { assertFalse(playerView.keepScreenOn) }

            compose.onNodeWithText("LETRA").performClick()
            compose.onNodeWithText("Letra").assertIsDisplayed()
            compose.runOnIdle { assertTrue(playerView.keepScreenOn) }

            compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }
            compose.onNodeWithText("LETRA").assertIsDisplayed()
            compose.runOnIdle { assertFalse(playerView.keepScreenOn) }
        } finally {
            compose.runOnIdle { AppSettings.updateKeepScreenOnLyrics(previousSetting) }
        }
    }
}
