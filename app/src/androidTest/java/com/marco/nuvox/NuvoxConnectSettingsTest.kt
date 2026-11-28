package com.marco.nuvox

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.marco.nuvox.ui.MainScreen
import com.marco.nuvox.ui.theme.NuvoxTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NuvoxConnectSettingsTest {
    @get:Rule val compose = createComposeRule()

    @Test fun connectCanBeOpenedBeforeThePlayerIsReady() {
        compose.setContent {
            NuvoxTheme {
                MainScreen(controller = null, onSongClick = { _, _ -> })
            }
        }

        compose.onNodeWithContentDescription("Cuenta").performClick()
        compose.onNodeWithText("Ajustes").performClick()
        compose.onNodeWithText("Nuvox Connect").assertIsDisplayed().performClick()
        compose.onNodeWithText("Esperando al reproductor…").assertIsDisplayed()
    }
}
