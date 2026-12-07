package com.marco.nuvox.data

import android.content.ContentProvider
import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.res.AssetFileDescriptor
import android.database.Cursor
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.provider.MediaStore.Audio.Media
import android.util.LruCache
import android.util.Size
import androidx.core.graphics.drawable.toBitmap
import com.marco.nuvox.R
import java.io.ByteArrayOutputStream
import java.io.FileNotFoundException
import java.io.IOException

private const val COVER_SIZE = 512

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
    val saved = thumbnail?.takeIf { it.isNotBlank() }?.let(Uri::parse)
    val track = deviceAudioUri(id) ?: return saved
    if (context == null) return saved ?: Uri.withAppendedPath(track, "albumart")
    val artwork = localArtworkUri(context, track)
    return when {
        saved == null || saved == track || saved == Uri.withAppendedPath(track, "albumart") -> artwork
        saved.authority?.endsWith(".localart") == true ->
            saved.buildUpon().authority(artwork.authority).build()
        else -> saved
    }
}

/** Entrega la misma imagen local a Coil, Media3 y los controles de Android. */
class LocalAudioArtworkProvider : ContentProvider() {
    override fun onCreate() = true
    override fun getType(uri: Uri) = "image/png"

    private val cache = object : LruCache<Uri, ByteArray>(16 * 1024 * 1024) {
        override fun sizeOf(key: Uri, value: ByteArray) = value.size
    }
    private val cacheLocks = Array(8) { Any() }
    private val defaultCover by lazy {
        val drawable = requireNotNull(requireNotNull(context).getDrawable(R.drawable.ic_local_record))
        encodeCover(drawable.toBitmap(192, 192))
    }

    override fun openAssetFile(uri: Uri, mode: String): AssetFileDescriptor {
        val ctx = requireNotNull(context)
        val parts = uri.pathSegments
        val id = parts.getOrNull(1)?.toLongOrNull()
        if (mode != "r" || parts.size != 2 || id == null || id < 0) throw FileNotFoundException()
        val track = ContentUris.withAppendedId(Media.getContentUri(parts[0]), id)
        // openPipeHelper ejecuta la extracción y la escritura en un worker del proveedor.
        val fd = openPipeHelper(uri, getType(uri), null, Unit) { output, _, _, _, _ ->
            try {
                ParcelFileDescriptor.AutoCloseOutputStream(output).use { stream ->
                    val lock = cacheLocks[(uri.hashCode() and Int.MAX_VALUE) % cacheLocks.size]
                    val bytes = synchronized(lock) {
                        cache.get(uri) ?: loadCover(ctx, track).also { cache.put(uri, it) }
                    }
                    stream.write(bytes)
                }
            } catch (_: IOException) {
                // El lector puede salir de la pantalla antes de terminar de leer la imagen.
            }
        }
        return AssetFileDescriptor(fd, 0, AssetFileDescriptor.UNKNOWN_LENGTH)
    }

    private fun loadCover(ctx: Context, track: Uri): ByteArray {
        val resolver = ctx.contentResolver

        val picture = readArtwork {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(ctx, track)
                retriever.embeddedPicture
            } finally {
                retriever.release()
            }
        }
        val cover = picture?.let { readArtwork { decodeEmbeddedCover(it) } }
            ?: platformCover(resolver, track, Uri.withAppendedPath(track, "albumart"))
            ?: albumCover(resolver, track)
        return cover?.let(::encodeCover) ?: defaultCover
    }

    private fun albumCover(resolver: ContentResolver, track: Uri): Bitmap? {
        val albumId = readArtwork {
            resolver.query(track, arrayOf(Media.ALBUM_ID, Media.ALBUM), null, null, null)?.use { row ->
                if (row.moveToFirst()) {
                    val album = row.getString(1)
                    row.getLong(0).takeIf { it > 0 && !album.isNullOrBlank() && album != MediaStore.UNKNOWN_STRING }
                } else null
            }
        } ?: return null
        val volume = track.pathSegments.first()
        val album = ContentUris.withAppendedId(MediaStore.Audio.Albums.getContentUri(volume), albumId)
        val legacy = Media.getContentUri(volume).buildUpon()
            .path("/$volume/audio/albumart/$albumId").build()
        return platformCover(resolver, album, legacy)
    }

    private fun platformCover(resolver: ContentResolver, item: Uri, legacy: Uri): Bitmap? = readArtwork {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            resolver.loadThumbnail(item, Size(COVER_SIZE, COVER_SIZE), null)
        } else {
            resolver.openInputStream(legacy)?.use { BitmapFactory.decodeStream(it) }
        }
    }

    private fun decodeEmbeddedCover(bytes: ByteArray): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val longestSide = maxOf(bounds.outWidth, bounds.outHeight)
        if (longestSide <= 0) return null
        val options = BitmapFactory.Options().apply {
            inSampleSize = Integer.highestOneBit((longestSide / COVER_SIZE).coerceAtLeast(1))
        }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
    }

    private fun encodeCover(bitmap: Bitmap): ByteArray {
        val longestSide = maxOf(bitmap.width, bitmap.height)
        val cover = if (longestSide > COVER_SIZE) {
            val scale = COVER_SIZE.toFloat() / longestSide
            Bitmap.createScaledBitmap(
                bitmap,
                (bitmap.width * scale).toInt().coerceAtLeast(1),
                (bitmap.height * scale).toInt().coerceAtLeast(1),
                true
            )
        } else bitmap
        return ByteArrayOutputStream().use { out ->
            cover.compress(Bitmap.CompressFormat.PNG, 100, out)
            out.toByteArray()
        }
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
