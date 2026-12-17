package com.marco.nuvox.desktop

import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.awt.Frame
import java.awt.GraphicsEnvironment
import java.awt.Rectangle
import java.awt.Toolkit
import javax.swing.JFrame
import javax.swing.SwingUtilities

class DesktopMaximizeTest {
    @Test
    fun maximizarNoTapaLaBarraDeTareas() {
        assumeTrue(System.getProperty("os.name").startsWith("Windows") && !GraphicsEnvironment.isHeadless())
        lateinit var frame: JFrame
        SwingUtilities.invokeAndWait {
            frame = JFrame().apply {
                isUndecorated = true
                setBounds(100, 100, 600, 400)
                isVisible = true
            }
        }
        try {
            val config = frame.graphicsConfiguration
            val screen = config.bounds
            val insets = Toolkit.getDefaultToolkit().getScreenInsets(config)
            val work = Rectangle(
                screen.x + insets.left, screen.y + insets.top,
                screen.width - insets.left - insets.right, screen.height - insets.top - insets.bottom
            )
            fun maximize(): Rectangle {
                SwingUtilities.invokeAndWait { frame.extendedState = Frame.MAXIMIZED_BOTH }
                Thread.sleep(1500)
                val bounds = frame.bounds
                SwingUtilities.invokeAndWait { frame.extendedState = Frame.NORMAL }
                Thread.sleep(1500)
                return bounds
            }
            println("pantalla=$screen util=$work")
            println("sin arreglo=${maximize()}")
            SwingUtilities.invokeAndWait { keepMaximizedInWorkArea(frame) }
            repeat(2) {
                val fixed = maximize()
                println("con arreglo=$fixed")
                assertTrue("se sale del área útil: $fixed / $work", work.contains(fixed))
                assertTrue("no llena el área útil: $fixed / $work", fixed.height >= work.height - 2)
            }
        } finally {
            SwingUtilities.invokeAndWait { frame.dispose() }
        }
    }
}
