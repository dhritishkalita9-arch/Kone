package com.brutal.vlc.core.playback

import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.util.LruCache
import android.util.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * In-memory LRU thumbnail cache + async loader supporting MediaStore thumbnails (API 29+)
 * and fallback MediaMetadataRetriever frame grabs for local files & SAF URIs.
 */
class VideoThumbnailLoader(private val context: Context) {

    private val maxKb = (Runtime.getRuntime().maxMemory() / 1024L / 8L).toInt().coerceAtLeast(8 * 1024)

    private val cache = object : LruCache<String, ImageBitmap>(maxKb) {
        override fun sizeOf(key: String, value: ImageBitmap): Int {
            return (value.width * value.height * 4) / 1024
        }
    }

    suspend fun loadThumbnail(
        uriString: String,
        targetWidth: Int = 360,
        targetHeight: Int = 202,
    ): ImageBitmap? {
        cache.get(uriString)?.let { return it }

        return withContext(Dispatchers.IO) {
            cache.get(uriString)?.let { return@withContext it }

            val bitmap = decodeThumbnailBitmap(uriString, targetWidth, targetHeight) ?: return@withContext null
            val imageBitmap = bitmap.asImageBitmap()
            cache.put(uriString, imageBitmap)
            imageBitmap
        }
    }

    fun getCached(uriString: String): ImageBitmap? = cache.get(uriString)

    fun evictAll() {
        cache.evictAll()
    }

    private fun decodeThumbnailBitmap(uriString: String, width: Int, height: Int): Bitmap? {
        val uri = runCatching { Uri.parse(uriString) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase()

        if (scheme == ContentResolver.SCHEME_CONTENT && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching {
                return context.contentResolver.loadThumbnail(uri, Size(width, height), null)
            }
        }

        if (scheme != null && scheme != ContentResolver.SCHEME_FILE && scheme != ContentResolver.SCHEME_CONTENT) {
            return null
        }

        val retriever = MediaMetadataRetriever()
        return try {
            if (scheme == ContentResolver.SCHEME_FILE || scheme == null) {
                val path = uri.path ?: uriString
                retriever.setDataSource(path)
            } else {
                retriever.setDataSource(context, uri)
            }
            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L
            val frameUs = if (durationMs > 30_000L) 10_000_000L else (durationMs * 250L).coerceAtLeast(0L)
            val raw = retriever.getFrameAtTime(frameUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: retriever.frameAtTime
            raw?.let { src ->
                if (src.width > width * 2 || src.height > height * 2) {
                    val aspect = src.width.toFloat() / src.height.toFloat().coerceAtLeast(1f)
                    val outW = width.coerceAtLeast(160)
                    val outH = (outW / aspect).toInt().coerceAtLeast(90)
                    Bitmap.createScaledBitmap(src, outW, outH, true).also {
                        if (it != src) src.recycle()
                    }
                } else {
                    src
                }
            }
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }
}
