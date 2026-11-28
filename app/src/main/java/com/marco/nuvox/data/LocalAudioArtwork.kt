package com.marco.nuvox.data

import android.content.ContentProvider
import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.res.AssetFileDescriptor
import android.database.Cursor
import android.graphics.Bitmap
import android.graphics.Point
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.provider.MediaStore.Audio.Media
import androidx.core.graphics.drawable.toBitmap
import com.marco.nuvox.R
import java.io.ByteArrayOutputStream
import java.io.FileNotFoundException
import java.io.IOException

internal fun deviceAudioUri(id: String): Uri? {
    if (!id.startsWith("content://")) return null
    val uri = Uri.parse(id)
    val path = uri.pathSegments
    return uri.takeIf {
        it.authority == MediaStore.AUTHORITY && path.size == 4 && path[1] == "audio" &&
            path[2] == "media" && path[3].toLongOrNull() != null
    }
}

internal fun localArtworkUri(context: Context, track: Uri, modified: Long? = null): Uri =
    Uri.Builder().scheme(ContentResolver.SCHEME_CONTENT).authority("${context.packageName}.localart")
        .appendPath(track.pathSegments.first()).appendPath(track.lastPathSegment)
        .apply { if (modified != null) appendQueryParameter("v", modified.toString()) }.build()

internal fun songArtworkUri(context: Context?, id: String, thumbnail: String?): Uri? {
    if (!thumbnail.isNullOrBlank()) return Uri.parse(thumbnail)
    val track = deviceAudioUri(id) ?: return null
    return if (context != null) localArtworkUri(context, track) else Uri.withAppendedPath(track, "albumart")
}

/** Entrega la misma imagen local a Coil, Media3 y los controles de Android. */
class LocalAudioArtworkProvider : ContentProvider() {
    override fun onCreate() = true
    override fun getType(uri: Uri) = "image/*"

    private val defaultCover by lazy {
        val drawable = requireNotNull(requireNotNull(context).getDrawable(R.drawable.ic_local_record))
        ByteArrayOutputStream().use { out ->
            drawable.toBitmap(192, 192).compress(Bitmap.CompressFormat.PNG, 100, out)
            out.toByteArray()
        }
    }

    override fun openAssetFile(uri: Uri, mode: String): AssetFileDescriptor {
        val ctx = requireNotNull(context)
        val parts = uri.pathSegments
        val id = parts.getOrNull(1)?.toLongOrNull()
        if (mode != "r" || parts.size != 2 || id == null || id < 0) throw FileNotFoundException()
        val volume = parts[0]
        val track = ContentUris.withAppendedId(MediaStore.Audio.Media.getContentUri(volume), id)
        val resolver = ctx.contentResolver
        platformCover(resolver, track, Uri.withAppendedPath(track, "albumart"))?.let { return it }

        // Algunos proveedores no generan una miniatura aunque el archivo tenga imagen incrustada.
        val picture = readArtwork {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(ctx, track)
                retriever.embeddedPicture
            } finally {
                retriever.release()
            }
        }
        if (picture != null && picture.isNotEmpty()) return imageBytes(uri, picture)

        val albumId = readArtwork {
            resolver.query(track, arrayOf(Media.ALBUM_ID, Media.ALBUM, Media.ARTIST), null, null, null)?.use { row ->
                if (row.moveToFirst() && listOf(row.getString(1), row.getString(2)).all {
                        !it.isNullOrBlank() && it != "<unknown>"
                    }) row.getLong(0) else null
            }
        }
        if (albumId != null && albumId > 0) {
            val album = ContentUris.withAppendedId(MediaStore.Audio.Albums.getContentUri(volume), albumId)
            val legacy = MediaStore.Audio.Media.getContentUri(volume).buildUpon()
                .path("/$volume/audio/albumart/$albumId").build()
            platformCover(resolver, album, legacy)?.let { return it }
        }
        return imageBytes(uri, defaultCover)
    }

    private fun platformCover(resolver: ContentResolver, item: Uri, legacy: Uri): AssetFileDescriptor? = readArtwork {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val size = Bundle().apply { putParcelable(ContentResolver.EXTRA_SIZE, Point(768, 768)) }
            resolver.openTypedAssetFileDescriptor(item, "image/*", size)
        } else {
            resolver.openAssetFileDescriptor(legacy, "r")
        }
    }

    private fun imageBytes(uri: Uri, bytes: ByteArray): AssetFileDescriptor {
        val fd = openPipeHelper(uri, "image/*", null, bytes) { output, _, _, _, data ->
            try {
                ParcelFileDescriptor.AutoCloseOutputStream(output).use { it.write(data) }
            } catch (_: IOException) {
                // El lector puede salir de la pantalla antes de terminar de leer la imagen.
            }
        }
        return AssetFileDescriptor(fd, 0, bytes.size.toLong())
    }

    private inline fun <T> readArtwork(read: () -> T?): T? = try {
        read()
    } catch (_: IOException) {
        null
    } catch (_: RuntimeException) {
        null
    }

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?,
                       selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = throw UnsupportedOperationException()
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int =
        throw UnsupportedOperationException()
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int =
        throw UnsupportedOperationException()
}
