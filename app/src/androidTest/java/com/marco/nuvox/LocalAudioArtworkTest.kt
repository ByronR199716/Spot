package com.marco.nuvox

import android.content.ContentValues
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import android.provider.MediaStore
import androidx.core.graphics.drawable.toBitmap
import androidx.media3.datasource.DataSourceBitmapLoader
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.ErrorResult
import coil.request.SuccessResult
import com.marco.nuvox.data.localArtworkUri
import com.marco.nuvox.data.songArtworkUri
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion = 29)
class LocalAudioArtworkTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val resolver = context.contentResolver

    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    @Test fun embeddedAlbumAndMissingArtworkReachTheLibraryAndPlayer() = runBlocking {
        val tracks = mutableListOf<Uri>()
        val folder = "Music/nuvox-artwork-${UUID.randomUUID()}"
        val samples = mapOf(
            "track-with-cover.mp3" to "audio/mpeg",
            "album-track.mp3" to "audio/mpeg",
            "track-with-cover.m4a" to "audio/mp4",
            "track-with-cover.flac" to "audio/flac",
            "track-with-cover.ogg" to "audio/ogg",
            "track-without-cover.mp3" to "audio/mpeg"
        )
        try {
            for ((name, mimeType) in samples) {
                val album = when (name) {
                    "track-with-cover.mp3", "album-track.mp3" -> "album"
                    else -> name.substringAfterLast('.').let { extension ->
                        if (name == "track-without-cover.mp3") "sin-album" else extension
                    }
                }
                val values = ContentValues().apply {
                    put(MediaStore.Audio.Media.DISPLAY_NAME, name)
                    put(MediaStore.Audio.Media.MIME_TYPE, mimeType)
                    put(MediaStore.Audio.Media.RELATIVE_PATH, "$folder/$album/")
                    put(MediaStore.Audio.Media.IS_PENDING, 1)
                }
                val track = requireNotNull(resolver.insert(MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values))
                tracks.add(track)
                instrumentation.context.assets.open("local-artwork/$name").use { input ->
                    requireNotNull(resolver.openOutputStream(track)).use { input.copyTo(it) }
                }
                resolver.update(track, ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) }, null, null)
            }
            val loader = DataSourceBitmapLoader(context)
            for ((index, track) in tracks.withIndex()) {
                val name = samples.keys.elementAt(index)
                val uri = localArtworkUri(context, track)
                assertEquals(uri, songArtworkUri(context, track.toString(), ""))
                val request = ImageRequest.Builder(context).data(uri).size(64).allowHardware(false).build()
                val image = context.imageLoader.execute(request)
                if (image is ErrorResult) throw AssertionError("Coil: $name", image.throwable)
                val cover = (image as SuccessResult).drawable.toBitmap()
                val controls = loader.loadBitmap(uri).get(8, TimeUnit.SECONDS)
                for (bitmap in listOf(cover, controls)) {
                    if (name != "track-without-cover.mp3") assertTrue("Falta la carátula roja de $name", hasRedCenter(bitmap))
                    else {
                        assertFalse(hasRedCenter(bitmap))
                        assertTrue(bitmap.getPixel(bitmap.width / 2, bitmap.height / 4) != bitmap.getPixel(0, 0))
                    }
                }
            }
            val versionedUri = localArtworkUri(context, tracks.first(), 42)
            val aggregateTrack = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI.buildUpon()
                .appendPath(tracks.first().lastPathSegment)
                .build()
            assertEquals(versionedUri, songArtworkUri(context, aggregateTrack.toString(), versionedUri.toString()))
            val oldArtwork = Uri.withAppendedPath(tracks.first(), "albumart")
            assertEquals(localArtworkUri(context, tracks.first()), songArtworkUri(context, tracks.first().toString(), oldArtwork.toString()))
            resolver.openInputStream(versionedUri).use { assertTrue(hasRedCenter(BitmapFactory.decodeStream(it))) }
        } finally {
            tracks.forEach { resolver.delete(it, null, null) }
        }
    }

    private fun hasRedCenter(bitmap: Bitmap): Boolean {
        val pixel = bitmap.getPixel(bitmap.width / 2, bitmap.height / 2)
        return Color.red(pixel) > 200 && Color.green(pixel) < 35 && Color.blue(pixel) < 35
    }
}
