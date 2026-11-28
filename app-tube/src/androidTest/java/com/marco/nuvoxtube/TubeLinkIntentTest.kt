package com.marco.nuvoxtube

import android.content.ClipData
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TubeLinkIntentTest {
    private val video = "dQw4w9WgXcQ"
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun receivesBrowserViewIntentsAndChecksManifestPaths() {
        for (url in listOf(
            "https://youtube.com/shorts/$video",
            "https://www.youtube.com/watch?v=$video",
            "http://m.youtube.com/watch?v=$video",
            "https://music.youtube.com/playlist?list=PL1234567",
            "https://youtu.be/$video"
        )) {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
                .addCategory(Intent.CATEGORY_BROWSABLE).setPackage(context.packageName)
            assertEquals(MainActivity::class.java.name, intent.resolveActivity(context.packageManager)?.className)
            assertNotNull(intent.toTubeLinkRequest()?.link)
        }
        val unrelated = Intent(Intent.ACTION_VIEW, Uri.parse("https://youtube.com/account"))
            .addCategory(Intent.CATEGORY_BROWSABLE).setPackage(context.packageName)
        assertNull(unrelated.resolveActivity(context.packageManager))
    }

    @Test fun receivesSharesWithTextAndClipData() {
        val share = Intent(Intent.ACTION_SEND).setType("text/plain").setPackage(context.packageName)
            .putExtra(Intent.EXTRA_TEXT, "Mirá esto https://youtu.be/$video?t=7")
        assertEquals(MainActivity::class.java.name, share.resolveActivity(context.packageManager)?.className)
        assertEquals(TubeLink.Video(video, 7_000), share.toTubeLinkRequest()?.link)
        share.removeExtra(Intent.EXTRA_TEXT)
        share.clipData = ClipData.newPlainText("Enlace", "https://m.youtube.com/shorts/$video")
        assertEquals(TubeLink.Video(video, shorts = true), share.toTubeLinkRequest()?.link)
    }

    @Test fun resolvesUriListsAndSendIntentsWithAWebDataUri() {
        val uri = Uri.parse("https://youtu.be/$video?t=9")
        for (mime in listOf(TUBE_SHARE_TEXT, TUBE_SHARE_URI_LIST)) {
            val share = Intent(Intent.ACTION_SEND)
                .setDataAndType(uri, mime)
                .setPackage(context.packageName)
            assertEquals(MainActivity::class.java.name, share.resolveActivity(context.packageManager)?.className)
            assertEquals(TubeLink.Video(video, 9_000), share.toTubeLinkRequest()?.link)

            share.setDataAndType(Uri.parse("https://youtu.be.ejemplo.com/$video"), mime)
            assertNull(share.resolveActivity(context.packageManager))
            assertNull(share.toTubeLinkRequest()?.link)
        }

        val list = Intent(Intent.ACTION_SEND).setType(TUBE_SHARE_URI_LIST).setPackage(context.packageName)
            .putExtra(Intent.EXTRA_TEXT, "# URL anterior https://youtu.be/$video\nhttps://youtube.com/shorts/$video")
        assertEquals(MainActivity::class.java.name, list.resolveActivity(context.packageManager)?.className)
        assertEquals(TubeLink.Video(video, shorts = true), list.toTubeLinkRequest()?.link)
    }

    @Test fun ignoresLauncherIntentsAndRejectsUntrustedShares() {
        assertNull(Intent(Intent.ACTION_MAIN).toTubeLinkRequest())
        val share = Intent(Intent.ACTION_SEND).setType("text/plain")
        share.clipData = ClipData.newRawUri("Archivo", Uri.parse("content://example/$video"))
        assertNotNull(share.toTubeLinkRequest())
        assertNull(share.toTubeLinkRequest()?.link)
        assertNull(Intent(Intent.ACTION_SEND).setType("image/png").toTubeLinkRequest()?.link)
    }

    @Test fun deliversNewIntentsToTheSameActivityWhenOpenOrInBackground() {
        fun share(message: String) = Intent(Intent.ACTION_SEND, null, context, MainActivity::class.java)
            .setType("text/plain").putExtra(Intent.EXTRA_TEXT, message)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val launch = share("Texto compartido al iniciar Tube")
        ActivityScenario.launch<MainActivity>(launch).use { scenario ->
            lateinit var original: MainActivity
            scenario.onActivity { activity ->
                original = activity
                assertEquals(launch.getCharSequenceExtra(Intent.EXTRA_TEXT), activity.intent.getCharSequenceExtra(Intent.EXTRA_TEXT))
            }

            fun sendAndAwait(message: String) {
                context.startActivity(share(message))
                var delivered = false
                val deadline = SystemClock.elapsedRealtime() + 10_000
                while (!delivered && SystemClock.elapsedRealtime() < deadline) {
                    scenario.onActivity { activity ->
                        assertSame(original, activity)
                        delivered = activity.intent.getCharSequenceExtra(Intent.EXTRA_TEXT) == message
                    }
                    if (!delivered) SystemClock.sleep(50)
                }
                assertTrue("La Activity debe recibir ACTION_SEND en onNewIntent", delivered)
            }

            sendAndAwait("Texto compartido con Tube abierto")
            scenario.moveToState(Lifecycle.State.CREATED)
            sendAndAwait("Texto compartido con Tube en segundo plano")
        }
    }
}
