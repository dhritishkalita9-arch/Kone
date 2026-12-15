package com.brutal.vlc.core.playback

import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Extracts and caches quantized-timestamp scrub preview frames (2-second buckets)
 * so horizontal swipe-to-scrub shows a smooth live Neo-Brutalist preview thumbnail box
 * without stalling the video decoder.
 */
class ScrubThumbnailExtractor(private val context: Context) {

    private val frameCache = LruCache<Long, ImageBitmap>(36)
    private var retriever: MediaMetadataRetriever? = null
    private var preparedUri: String? = null
    private var isLocalSupported = false
    private val lock = Any()

    fun prepare(uri: Uri) {
        val uriStr = uri.toString()
        if (preparedUri == uriStr) return

        synchronized(lock) {
            releaseInternal()
            preparedUri = uriStr
            val scheme = uri.scheme?.lowercase()
            isLocalSupported = scheme == null ||
                scheme == ContentResolver.SCHEME_FILE ||
                scheme == ContentResolver.SCHEME_CONTENT

            if (!isLocalSupported) return

            val r = MediaMetadataRetriever()
            try {
                if (scheme == ContentResolver.SCHEME_FILE || scheme == null) {
                    r.setDataSource(uri.path ?: uriStr)
                } else {
                    r.setDataSource(context, uri)
                }
                retriever = r
            } catch (_: Throwable) {
                runCatching { r.release() }
                retriever = null
                isLocalSupported = false
            }
        }
    }

    suspend fun getFrameForPosition(positionMs: Long): ImageBitmap? {
        if (!isLocalSupported) return null
        val bucketMs = (positionMs.coerceAtLeast(0L) / 2_000L) * 2_000L
        frameCache.get(bucketMs)?.let { return it }

        return withContext(Dispatchers.IO) {
            frameCache.get(bucketMs)?.let { return@withContext it }
            val bitmap = synchronized(lock) {
                val r = retriever ?: return@synchronized null
                try {
                    val raw = r.getFrameAtTime(
                        bucketMs * 1_000L,
                        MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                    ) ?: return@synchronized null
                    val scaledW = 240
                    val aspect = raw.width.toFloat() / raw.height.toFloat().coerceAtLeast(1f)
                    val scaledH = (scaledW / aspect).toInt().coerceIn(80, 180)
                    Bitmap.createScaledBitmap(raw, scaledW, scaledH, true).also {
                        if (it != raw) raw.recycle()
                    }
                } catch (_: Throwable) {
                    null
                }
            } ?: return@withContext null

            val image = bitmap.asImageBitmap()
            frameCache.put(bucketMs, image)
            image
        }
    }

    fun release() {
        synchronized(lock) {
            releaseInternal()
        }
    }

    private fun releaseInternal() {
        frameCache.evictAll()
        preparedUri = null
        isLocalSupported = false
        try {
            retriever?.release()
        } catch (_: Throwable) {
        }
        retriever = null
    }
}
