package com.marco.nuvox.ui.theme

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Test

class NuvoxThemeTest {
    @Test fun foregroundFollowsContrastForUserAccent() {
        assertEquals(Color.Black, accentForeground(Color(0xFF1ED760)))
        assertEquals(Color.White, accentForeground(Color(0xFF191970)))
    }
}
