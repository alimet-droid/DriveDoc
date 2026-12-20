package com.example.data.cache

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import com.example.data.model.DriveImage
import com.example.data.model.DriveVideo
import com.example.data.model.MediaSourceConfig
import com.example.data.model.ThumbnailSource
import com.example.data.model.ThumbnailState
import com.example.data.sources.HttpSourceCredentialRegistry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.util.TreeMap
import kotlin.math.abs

/**
 * Reliable, lightweight thumbnail engine supporting Google Drive, HTTP/HTTPS WebDAV,
 * SMB/NAS (`content://`), and USB/OTG (`content://`) videos and images.
 */
class VideoThumbnailEngine(
    context: Context,
    private val okHttpClient: OkHttpClient,
    private val tokenProvider: () -> String?
) {
    private val appContext = context.applicationContext

    private val thumbCacheDir: File = File(appContext.cacheDir, "video_thumbs").apply {
        mkdirs()
    }

    private val httpThumbSemaphore = Semaphore(permits = 8)
    private val videoDecoderSemaphore = Semaphore(permits = 2)

    fun getCachedThumbnail(itemId: String): ThumbnailState.Ready? {
        if (!SAFE_ID_REGEX.matches(itemId)) return null
        val extractedFile = safeCacheFile("thumb_${itemId}_f.jpg")
        if (extractedFile != null && extractedFile.exists() && extractedFile.length() > 256L) {
            return ThumbnailState.Ready(
                localFilePath = extractedFile.absolutePath,
                source = ThumbnailSource.EXTRACTED_FRAME
            )
        }
        val driveFile = safeCacheFile("thumb_${itemId}_d.jpg")
        if (driveFile != null && driveFile.exists() && driveFile.length() > 256L) {
            return ThumbnailState.Ready(
                localFilePath = driveFile.absolutePath,
                source = ThumbnailSource.DRIVE
            )
        }
        return null
    }

    suspend fun loadOrExtractThumbnail(
        video: DriveVideo,
        forceExtractFrame: Boolean = false
    ): ThumbnailState = withContext(Dispatchers.IO) {
        if (!SAFE_ID_REGEX.matches(video.id)) {
            return@withContext ThumbnailState.Failed
        }

        if (!forceExtractFrame) {
            getCachedThumbnail(video.id)?.let { return@withContext it }

            if (video.hasDriveThumbnail && !video.driveThumbnailLink.isNullOrBlank()) {
                val driveResult = httpThumbSemaphore.withPermit {
                    fetchDriveThumbnail(video.id, video.driveThumbnailLink)
                }
                if (driveResult != null) {
                    return@withContext driveResult
                }
            }
        }

        val headers = resolveHeadersForUrl(video.sourceId, video.streamUrl)
        if (video.sourceId == MediaSourceConfig.GOOGLE_DRIVE_ID && headers.isEmpty()) {
            return@withContext ThumbnailState.Failed
        }

        videoDecoderSemaphore.withPermit {
            if (!forceExtractFrame) {
                getCachedThumbnail(video.id)?.let { return@withPermit it }
            }
            extractFrameFromStream(video, headers) ?: ThumbnailState.Failed
        }
    }

    suspend fun loadOrFetchImageThumbnail(image: DriveImage): ThumbnailState =
        withContext(Dispatchers.IO) {
            if (!SAFE_ID_REGEX.matches(image.id)) {
                return@withContext ThumbnailState.Failed
            }
            getCachedThumbnail(image.id)?.let { return@withContext it }

            if (image.hasDriveThumbnail && !image.driveThumbnailLink.isNullOrBlank()) {
                val driveResult = httpThumbSemaphore.withPermit {
                    fetchDriveThumbnail(image.id, image.driveThumbnailLink)
                }
                if (driveResult != null) {
                    return@withContext driveResult
                }
            }

            httpThumbSemaphore.withPermit {
                getCachedThumbnail(image.id)?.let { return@withPermit it }
                if (image.isLocalContentUri) {
                    decodeAndScaleContentUriImage(image) ?: ThumbnailState.Failed
                } else {
                    fetchAndScaleRawImage(image) ?: ThumbnailState.Failed
                }
            }
        }

    fun createScrubPreviewSession(video: DriveVideo): VideoScrubPreviewSession? {
        if (!SAFE_ID_REGEX.matches(video.id)) return null
        if (video.sourceId == MediaSourceConfig.GOOGLE_DRIVE_ID && tokenProvider().isNullOrBlank()) {
            return null
        }
        return VideoScrubPreviewSession(
            appContext = appContext,
            streamUrl = video.streamUrl,
            headersProvider = { resolveHeadersForUrl(video.sourceId, video.streamUrl) }
        )
    }

    private fun resolveHeadersForUrl(sourceId: String, url: String): Map<String, String> {
        if (url.startsWith("content://", ignoreCase = true) ||
            url.startsWith("file://", ignoreCase = true)
        ) {
            return emptyMap()
        }
        return if (sourceId == MediaSourceConfig.GOOGLE_DRIVE_ID) {
            val token = tokenProvider()
            if (!token.isNullOrBlank()) mapOf("Authorization" to "Bearer $token") else emptyMap()
        } else {
            val basic = HttpSourceCredentialRegistry.getAuthorizationHeader(url)
            if (!basic.isNullOrBlank()) mapOf("Authorization" to basic) else emptyMap()
        }
    }

    private fun fetchDriveThumbnail(itemId: String, rawUrl: String): ThumbnailState.Ready? {
        if (!rawUrl.startsWith("https://")) return null
        val upgradedUrl = rawUrl.replace(Regex("=s\\d+$"), "=s240")
        return try {
            val request = Request.Builder()
                .url(upgradedUrl)
                .get()
                .build()
            okHttpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return null
                val bytes = response.body?.bytes() ?: return null
                if (bytes.size < 512) return null

                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                if (bounds.outWidth < 60 || bounds.outHeight < 40) return null

                val targetFile = safeCacheFile("thumb_${itemId}_d.jpg") ?: return null
                val tempFile = safeCacheFile("thumb_${itemId}_d.tmp") ?: return null
                FileOutputStream(tempFile).use { it.write(bytes) }
                if (!tempFile.renameTo(targetFile)) {
                    tempFile.copyTo(targetFile, overwrite = true)
                    tempFile.delete()
                }
                ThumbnailState.Ready(
                    localFilePath = targetFile.absolutePath,
                    source = ThumbnailSource.DRIVE
                )
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun decodeAndScaleContentUriImage(image: DriveImage): ThumbnailState.Ready? {
        var decoded: Bitmap? = null
        return try {
            val uri = Uri.parse(image.mediaUrl)
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            appContext.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, bounds)
            } ?: return null
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

            var sampleSize = 1
            while (bounds.outWidth / sampleSize > TARGET_WIDTH * 2) {
                sampleSize *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.RGB_565
            }
            val raw = appContext.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOpts)
            } ?: return null
            decoded = scaleDownBitmap(raw, TARGET_WIDTH)

            val targetFile = safeCacheFile("thumb_${image.id}_d.jpg") ?: return null
            val tempFile = safeCacheFile("thumb_${image.id}_d.tmp") ?: return null
            FileOutputStream(tempFile).use { out ->
                decoded!!.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
            }
            if (!tempFile.renameTo(targetFile)) {
                tempFile.copyTo(targetFile, overwrite = true)
                tempFile.delete()
            }
            ThumbnailState.Ready(
                localFilePath = targetFile.absolutePath,
                source = ThumbnailSource.DRIVE
            )
        } catch (_: Exception) {
            null
        } finally {
            decoded?.recycle()
        }
    }

    private fun fetchAndScaleRawImage(image: DriveImage): ThumbnailState.Ready? {
        var decoded: Bitmap? = null
        return try {
            val request = Request.Builder()
                .url(image.mediaUrl)
                .get()
                .build()
            okHttpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return null
                val bytes = response.body?.bytes() ?: return null
                if (bytes.size < 256) return null

                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

                var sampleSize = 1
                while (bounds.outWidth / sampleSize > TARGET_WIDTH * 2) {
                    sampleSize *= 2
                }
                val decodeOpts = BitmapFactory.Options().apply {
                    inSampleSize = sampleSize
                    inPreferredConfig = Bitmap.Config.RGB_565
                }
                val raw = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts) ?: return null
                decoded = scaleDownBitmap(raw, TARGET_WIDTH)

                val targetFile = safeCacheFile("thumb_${image.id}_d.jpg") ?: return null
                val tempFile = safeCacheFile("thumb_${image.id}_d.tmp") ?: return null
                FileOutputStream(tempFile).use { out ->
                    decoded!!.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
                }
                if (!tempFile.renameTo(targetFile)) {
                    tempFile.copyTo(targetFile, overwrite = true)
                    tempFile.delete()
                }
                ThumbnailState.Ready(
                    localFilePath = targetFile.absolutePath,
                    source = ThumbnailSource.DRIVE
                )
            }
        } catch (_: Exception) {
            null
        } finally {
            decoded?.recycle()
        }
    }

    private fun extractFrameFromStream(
        video: DriveVideo,
        headers: Map<String, String>
    ): ThumbnailState.Ready? {
        val retriever = MediaMetadataRetriever()
        var bitmap: Bitmap? = null
        return try {
            if (video.isLocalContentUri) {
                retriever.setDataSource(appContext, Uri.parse(video.streamUrl))
            } else {
                retriever.setDataSource(video.streamUrl, headers)
            }

            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull()
                ?: video.durationMillis
            val width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                ?.toIntOrNull()
                ?: video.width
            val height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                ?.toIntOrNull()
                ?: video.height

            bitmap = retrieveScaledFrame(retriever, 0L, TARGET_WIDTH, TARGET_HEIGHT)
            if (bitmap == null || (isNearlyBlackFrame(bitmap) && (durationMs == null || durationMs > 2_500L))) {
                val fallbackTimeUs = when {
                    durationMs != null && durationMs > 4_000L -> 1_500_000L
                    durationMs != null && durationMs > 1_000L -> durationMs * 300L
                    else -> 1_000_000L
                }
                val brighter = retrieveScaledFrame(retriever, fallbackTimeUs, TARGET_WIDTH, TARGET_HEIGHT)
                if (brighter != null) {
                    bitmap?.recycle()
                    bitmap = brighter
                }
            }

            if (bitmap == null) {
                bitmap = retriever.getFrameAtTime(-1L)
            }

            val finalBitmap = bitmap ?: return null
            val targetFile = safeCacheFile("thumb_${video.id}_f.jpg") ?: return null
            val tempFile = safeCacheFile("thumb_${video.id}_f.tmp") ?: return null

            FileOutputStream(tempFile).use { out ->
                finalBitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
            }
            if (!tempFile.renameTo(targetFile)) {
                tempFile.copyTo(targetFile, overwrite = true)
                tempFile.delete()
            }

            ThumbnailState.Ready(
                localFilePath = targetFile.absolutePath,
                source = ThumbnailSource.EXTRACTED_FRAME,
                extractedDurationMillis = durationMs,
                extractedWidth = width,
                extractedHeight = height
            )
        } catch (_: Exception) {
            null
        } finally {
            bitmap?.recycle()
            runCatching { retriever.release() }
        }
    }

    private fun safeCacheFile(fileName: String): File? {
        val candidate = File(thumbCacheDir, fileName)
        val baseCanonical = thumbCacheDir.canonicalPath + File.separator
        return if (candidate.canonicalPath.startsWith(baseCanonical)) {
            candidate
        } else {
            null
        }
    }

    suspend fun clearCache() = withContext(Dispatchers.IO) {
        thumbCacheDir.listFiles()?.forEach { file ->
            file.delete()
        }
    }

    suspend fun getCacheSizeBytes(): Long = withContext(Dispatchers.IO) {
        thumbCacheDir.listFiles()?.sumOf { it.length() } ?: 0L
    }

    companion object {
        private const val TARGET_WIDTH = 240
        private const val TARGET_HEIGHT = 135
        private const val JPEG_QUALITY = 60
        private val SAFE_ID_REGEX = Regex("^[a-zA-Z0-9_-]{4,128}$")

        internal fun retrieveScaledFrame(
            retriever: MediaMetadataRetriever,
            timeUs: Long,
            maxWidth: Int,
            maxHeight: Int
        ): Bitmap? {
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                retriever.getScaledFrameAtTime(
                    timeUs,
                    MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                    maxWidth,
                    maxHeight
                )
            } else {
                val raw = retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    ?: return null
                scaleDownBitmap(raw, maxWidth)
            }
        }

        internal fun scaleDownBitmap(source: Bitmap, maxWidth: Int): Bitmap {
            if (source.width <= maxWidth) return source
            val ratio = maxWidth.toFloat() / source.width.toFloat()
            val newHeight = (source.height * ratio).toInt().coerceAtLeast(1)
            val scaled = Bitmap.createScaledBitmap(source, maxWidth, newHeight, true)
            if (scaled != source) {
                source.recycle()
            }
            return scaled
        }

        private fun isNearlyBlackFrame(bitmap: Bitmap): Boolean {
            if (bitmap.width < 8 || bitmap.height < 8) return false
            var sumLuma = 0L
            var samples = 0
            val stepX = (bitmap.width / 6).coerceAtLeast(1)
            val stepY = (bitmap.height / 6).coerceAtLeast(1)
            var y = stepY
            while (y < bitmap.height - stepY) {
                var x = stepX
                while (x < bitmap.width - stepX) {
                    val px = bitmap.getPixel(x, y)
                    val luma = (Color.red(px) * 299 + Color.green(px) * 587 + Color.blue(px) * 114) / 1000
                    sumLuma += luma
                    samples++
                    x += stepX
                }
                y += stepY
            }
            return samples > 0 && (sumLuma / samples) < 14L
        }
    }
}

/**
 * Pre-warmed native [MediaMetadataRetriever] scrub preview session working across
 * Google Drive, HTTP/HTTPS WebDAV, SMB/NAS (`content://`), and USB/OTG (`content://`).
 */
class VideoScrubPreviewSession(
    private val appContext: Context,
    private val streamUrl: String,
    private val headersProvider: () -> Map<String, String>
) {
    private val mutex = Mutex()
    private val cacheLock = Any()
    private val timedFrames = TreeMap<Long, Bitmap>()

    private var retriever: MediaMetadataRetriever? = null

    @Volatile
    private var isClosed = false
    private var consecutiveFailures = 0

    fun getNearestCachedFrame(positionMs: Long): Bitmap? = synchronized(cacheLock) {
        if (timedFrames.isEmpty()) return null
        val target = positionMs.coerceAtLeast(0L)
        val floor = timedFrames.floorEntry(target)
        val ceiling = timedFrames.ceilingEntry(target)
        val best = when {
            floor == null -> ceiling
            ceiling == null -> floor
            abs(target - floor.key) <= abs(ceiling.key - target) -> floor
            else -> ceiling
        }?.value
        if (best != null && !best.isRecycled) best else null
    }

    fun hasCloseCachedFrame(positionMs: Long, toleranceMs: Long): Boolean = synchronized(cacheLock) {
        if (timedFrames.isEmpty()) return false
        val target = positionMs.coerceAtLeast(0L)
        val floor = timedFrames.floorKey(target)
        val ceiling = timedFrames.ceilingKey(target)
        val distFloor = floor?.let { abs(target - it) } ?: Long.MAX_VALUE
        val distCeiling = ceiling?.let { abs(ceiling - target) } ?: Long.MAX_VALUE
        minOf(distFloor, distCeiling) <= toleranceMs
    }

    suspend fun warmUp() = withContext(Dispatchers.IO) {
        mutex.withLock {
            if (isClosed || retriever != null) return@withLock
            ensureRetrieverLocked()
        }
    }

    suspend fun getFrameAt(positionMs: Long): Bitmap? = withContext(Dispatchers.IO) {
        val clampedMs = positionMs.coerceAtLeast(0L)
        if (hasCloseCachedFrame(clampedMs, CACHE_HIT_TOLERANCE_MS)) {
            return@withContext getNearestCachedFrame(clampedMs)
        }

        mutex.withLock {
            if (isClosed || consecutiveFailures >= 5) return@withLock getNearestCachedFrame(clampedMs)
            if (hasCloseCachedFrame(clampedMs, CACHE_HIT_TOLERANCE_MS)) {
                return@withLock getNearestCachedFrame(clampedMs)
            }

            val activeRetriever = ensureRetrieverLocked() ?: run {
                consecutiveFailures++
                return@withLock getNearestCachedFrame(clampedMs)
            }

            try {
                val frame = VideoThumbnailEngine.retrieveScaledFrame(
                    retriever = activeRetriever,
                    timeUs = clampedMs * 1000L,
                    maxWidth = SCRUB_WIDTH,
                    maxHeight = SCRUB_HEIGHT
                )
                if (frame != null) {
                    consecutiveFailures = 0
                    putFrame(clampedMs, frame)
                    frame
                } else {
                    getNearestCachedFrame(clampedMs)
                }
            } catch (_: Exception) {
                consecutiveFailures++
                getNearestCachedFrame(clampedMs)
            }
        }
    }

    private fun putFrame(positionMs: Long, bitmap: Bitmap) = synchronized(cacheLock) {
        if (timedFrames.size >= MAX_STORED_FRAMES) {
            val firstKey = timedFrames.firstKey()
            if (firstKey != null) {
                timedFrames.remove(firstKey)
            }
        }
        timedFrames[positionMs] = bitmap
    }

    private fun ensureRetrieverLocked(): MediaMetadataRetriever? {
        retriever?.let { return it }
        if (isClosed) return null
        return try {
            MediaMetadataRetriever().also { mmr ->
                if (streamUrl.startsWith("content://", ignoreCase = true) ||
                    streamUrl.startsWith("file://", ignoreCase = true)
                ) {
                    mmr.setDataSource(appContext, Uri.parse(streamUrl))
                } else {
                    mmr.setDataSource(streamUrl, headersProvider())
                }
                retriever = mmr
            }
        } catch (_: Exception) {
            null
        }
    }

    fun release() {
        isClosed = true
        val toRelease = retriever
        retriever = null
        runCatching { toRelease?.release() }
        synchronized(cacheLock) {
            timedFrames.clear()
        }
    }

    companion object {
        private const val SCRUB_WIDTH = 160
        private const val SCRUB_HEIGHT = 90
        private const val CACHE_HIT_TOLERANCE_MS = 1_200L
        private const val MAX_STORED_FRAMES = 48
    }
}
