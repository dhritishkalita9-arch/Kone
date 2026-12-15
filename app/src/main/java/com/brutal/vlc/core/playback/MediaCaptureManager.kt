package com.brutal.vlc.core.playback

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.view.PixelCopy
import android.view.SurfaceView
import android.view.TextureView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.coroutines.resume

data class CaptureResultInfo(
    val uri: Uri,
    val displayName: String,
    val relativeFolder: String,
)

/**
 * Full-resolution hardware Surface PixelCopy screenshot capturer and lossless
 * MediaExtractor/MediaMuxer clip trimmer (exports MP4 clips without re-encoding).
 */
class MediaCaptureManager(private val context: Context) {

    suspend fun captureTextureScreenshot(
        textureView: TextureView,
        titleHint: String,
        targetWidth: Int = 0,
        targetHeight: Int = 0,
    ): Result<CaptureResultInfo> = withContext(Dispatchers.Main) {
        if (!textureView.isAvailable || textureView.width <= 0 || textureView.height <= 0) {
            return@withContext Result.failure(IllegalStateException("Video texture is not ready yet."))
        }
        val outW = targetWidth.takeIf { it in 64..4096 } ?: textureView.width
        val outH = targetHeight.takeIf { it in 64..4096 } ?: textureView.height
        val bitmap = textureView.getBitmap(outW, outH)
            ?: return@withContext Result.failure(IllegalStateException("Unable to read video frame."))

        withContext(Dispatchers.IO) {
            runCatching {
                saveBitmapToPictures(bitmap, titleHint)
            }.also {
                bitmap.recycle()
            }
        }
    }

    suspend fun captureScreenshot(
        surfaceView: SurfaceView,
        titleHint: String,
        targetWidth: Int = 0,
        targetHeight: Int = 0,
    ): Result<CaptureResultInfo> = withContext(Dispatchers.Main) {
        if (!surfaceView.holder.surface.isValid || surfaceView.width <= 0 || surfaceView.height <= 0) {
            return@withContext Result.failure(IllegalStateException("Video surface is not ready for capture."))
        }

        val outW = targetWidth.takeIf { it in 64..4096 } ?: surfaceView.width
        val outH = targetHeight.takeIf { it in 64..4096 } ?: surfaceView.height
        val bitmap = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)

        val copyResult = suspendCancellableCoroutine<Int> { cont ->
            PixelCopy.request(
                surfaceView,
                bitmap,
                { code ->
                    if (cont.isActive) cont.resume(code)
                },
                Handler(Looper.getMainLooper()),
            )
        }

        if (copyResult != PixelCopy.SUCCESS) {
            bitmap.recycle()
            return@withContext Result.failure(IllegalStateException("PixelCopy failed (code=$copyResult)."))
        }

        withContext(Dispatchers.IO) {
            runCatching {
                saveBitmapToPictures(bitmap, titleHint)
            }.also {
                bitmap.recycle()
            }
        }
    }

    private fun saveBitmapToPictures(bitmap: Bitmap, titleHint: String): CaptureResultInfo {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val safeTitle = titleHint.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(24).ifBlank { "shot" }
        val fileName = "KONE_${safeTitle}_$stamp.png"

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/KONE")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val itemUri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("Could not create MediaStore screenshot entry.")
            resolver.openOutputStream(itemUri)?.use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            } ?: throw IllegalStateException("Failed to open screenshot output stream.")
            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            resolver.update(itemUri, values, null, null)
            return CaptureResultInfo(itemUri, fileName, "Pictures/KONE")
        }

        @Suppress("DEPRECATION")
        val dir = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES),
            "KONE",
        ).apply { mkdirs() }
        val outFile = File(dir, fileName)
        FileOutputStream(outFile).use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        return CaptureResultInfo(Uri.fromFile(outFile), fileName, "Pictures/KONE")
    }

    /**
     * Losslessly copies compressed video + audio samples between [startMs] and [endMs]
     * using Android's MediaExtractor + MediaMuxer into Movies/BrutalVLC/.
     */
    suspend fun trimClipLossless(
        sourceUri: Uri,
        titleHint: String,
        startMs: Long,
        endMs: Long,
    ): Result<CaptureResultInfo> = withContext(Dispatchers.IO) {
        if (endMs <= startMs + 300L) {
            return@withContext Result.failure(IllegalArgumentException("Trim duration must be at least 0.5 seconds."))
        }
        val scheme = sourceUri.scheme?.lowercase()
        if (scheme != null && scheme != "file" && scheme != "content") {
            return@withContext Result.failure(
                IllegalStateException("Lossless quick-trim requires a local video file or downloaded media URI."),
            )
        }

        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val safeTitle = titleHint.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(24).ifBlank { "clip" }
        val fileName = "Trim_${safeTitle}_$stamp.mp4"
        val tempFile = File(context.cacheDir, fileName)

        val extractor = MediaExtractor()
        var muxer: MediaMuxer? = null

        return@withContext runCatching {
            if (scheme == "file" || scheme == null) {
                extractor.setDataSource(sourceUri.path ?: sourceUri.toString())
            } else {
                extractor.setDataSource(context, sourceUri, null)
            }

            val trackCount = extractor.trackCount
            if (trackCount <= 0) {
                throw IllegalStateException("No elementary streams found to trim.")
            }

            muxer = MediaMuxer(tempFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            val trackIndexMap = HashMap<Int, Int>(trackCount)
            var maxBufferSize = 1024 * 1024

            for (i in 0 until trackCount) {
                val format = extractor.getTrackFormat(i)
                val mime = format.getString(MediaFormat.KEY_MIME).orEmpty()
                if (!mime.startsWith("video/") && !mime.startsWith("audio/")) continue

                if (format.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) {
                    maxBufferSize = maxOf(maxBufferSize, format.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE))
                }
                val muxIdx = runCatching { muxer!!.addTrack(format) }.getOrNull()
                if (muxIdx != null) {
                    trackIndexMap[i] = muxIdx
                    extractor.selectTrack(i)
                }
            }

            if (trackIndexMap.isEmpty()) {
                throw IllegalStateException("Video/Audio codec cannot be muxed directly into MP4 container without transcoding.")
            }

            val rotationMeta = extractRotationDegrees(extractor, trackCount)
            if (rotationMeta != null) {
                muxer?.setOrientationHint(rotationMeta)
            }

            val startUs = startMs.coerceAtLeast(0L) * 1_000L
            val endUs = endMs * 1_000L

            extractor.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            muxer?.start()

            val buffer = ByteBuffer.allocate(maxBufferSize)
            val bufferInfo = MediaCodec.BufferInfo()
            var baseSampleUs: Long? = null

            while (true) {
                val srcTrack = extractor.sampleTrackIndex
                if (srcTrack < 0) break

                bufferInfo.offset = 0
                bufferInfo.size = extractor.readSampleData(buffer, 0)
                if (bufferInfo.size < 0) break

                val sampleTimeUs = extractor.sampleTime
                if (sampleTimeUs > endUs) {
                    // Finish after reaching end timestamp cleanly across tracks
                    extractor.advance()
                    if (extractor.sampleTrackIndex < 0 || extractor.sampleTime > endUs + 250_000L) break
                    continue
                }

                val muxTrack = trackIndexMap[srcTrack]
                if (muxTrack != null) {
                    val anchor = baseSampleUs ?: sampleTimeUs.also { baseSampleUs = it }
                    bufferInfo.presentationTimeUs = (sampleTimeUs - anchor).coerceAtLeast(0L)
                    bufferInfo.flags = extractor.sampleFlags
                    muxer?.writeSampleData(muxTrack, buffer, bufferInfo)
                }
                extractor.advance()
            }

            muxer?.stop()
            muxer?.release()
            muxer = null

            publishTrimmedVideo(tempFile, fileName)
        }.also {
            runCatching { muxer?.release() }
            runCatching { extractor.release() }
            runCatching { if (tempFile.exists()) tempFile.delete() }
        }
    }

    private fun extractRotationDegrees(extractor: MediaExtractor, trackCount: Int): Int? {
        for (i in 0 until trackCount) {
            val fmt = extractor.getTrackFormat(i)
            val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
            if (mime.startsWith("video/") && fmt.containsKey(MediaFormat.KEY_ROTATION)) {
                return fmt.getInteger(MediaFormat.KEY_ROTATION)
            }
        }
        return null
    }

    private fun publishTrimmedVideo(tempFile: File, fileName: String): CaptureResultInfo {
        if (!tempFile.exists() || tempFile.length() == 0L) {
            throw IllegalStateException("Trim produced an empty file.")
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, fileName)
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/KONE")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val itemUri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("Could not create MediaStore video entry.")
            resolver.openOutputStream(itemUri)?.use { out ->
                tempFile.inputStream().use { inp -> inp.copyTo(out) }
            } ?: throw IllegalStateException("Failed to open video output stream.")
            values.clear()
            values.put(MediaStore.Video.Media.IS_PENDING, 0)
            resolver.update(itemUri, values, null, null)
            return CaptureResultInfo(itemUri, fileName, "Movies/KONE")
        }

        @Suppress("DEPRECATION")
        val dir = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES),
            "KONE",
        ).apply { mkdirs() }
        val target = File(dir, fileName)
        tempFile.copyTo(target, overwrite = true)
        return CaptureResultInfo(Uri.fromFile(target), fileName, "Movies/KONE")
    }
}
