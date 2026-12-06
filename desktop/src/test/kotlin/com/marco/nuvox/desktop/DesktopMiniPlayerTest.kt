package com.marco.nuvox.desktop

import java.awt.Dimension
import java.awt.Insets
import java.awt.Point
import java.awt.Rectangle
import org.junit.Assert.assertEquals
import org.junit.Test

class DesktopMiniPlayerTest {
    @Test
    fun positionsAboveTheTaskbarWithAMargin() {
        assertEquals(
            Point(1556, 924),
            miniPlayerLocation(Rectangle(0, 0, 1920, 1080), Insets(0, 0, 40, 0), Dimension(352, 104))
        )
    }

    @Test
    fun accountsForANegativeMonitorOriginAndRightInset() {
        assertEquals(
            Point(-404, 908),
            miniPlayerLocation(Rectangle(-1920, -56, 1920, 1080), Insets(0, 0, 0, 40), Dimension(352, 104))
        )
    }
}
