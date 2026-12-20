package com.example.data.network

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.res.AssetFileDescriptor
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.ParcelFileDescriptor
import android.os.ProxyFileDescriptorCallback
import android.os.storage.StorageManager
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.system.ErrnoException
import android.system.OsConstants
import androidx.annotation.RequiresApi
import com.example.BuildConfig
import com.example.data.model.DriveVideo
import com.example.data.sources.OpenSmbFileHandle
import com.example.data.sources.SmbMediaRegistry
import com.example.data.sources.SmbNasClient
import com.example.data.sources.SmbStreamEntry
import com.example.data.sources.usb.DirectUsbMediaRegistry
import com.example.data.sources.usb.DirectUsbStreamEntry
import com.example.data.sources.usb.VirtualUsbFileHandle
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.BufferedInputStream
import java.io.FileNotFoundException
import java.io.IOException
import java.net.URLEncoder
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.min

/**
 * Thread-safe, process-local registry mapping ephemeral 128-bit random nonces to authenticated
 * Google Drive or WebDAV/HTTP video entries for [DriveVideoContentProvider].
 *
 * No OAuth tokens or passwords are ever placed in URIs or shared with third-party apps.
 */
object ExternalVideoStreamRegistry {
    private val secureRandom = SecureRandom()
    private val registeredVideos = ConcurrentHashMap<String, DriveVideo>()

    @Volatile
    private var okHttpClient: OkHttpClient? = null

    val authority: String
        get() = "${BuildConfig.APPLICATION_ID}.videoprovider"

    fun configureClient(client: OkHttpClient) {
        okHttpClient = client
    }

    fun getClient(): OkHttpClient? = okHttpClient

    fun registerVideo(video: DriveVideo): Uri {
        if (registeredVideos.size > 32) {
            registeredVideos.clear()
        }
        val nonce = generateNonce()
        registeredVideos[nonce] = video
        val safeName = URLEncoder.encode(
            video.name.replace(Regex("[^a-zA-Z0-9._-]"), "_"),
            Charsets.UTF_8.name()
        )
        return Uri.Builder()
            .scheme("content")
            .authority(authority)
            .appendPath("video")
            .appendPath(nonce)
            .appendPath(safeName)
            .build()
    }

    fun resolve(uri: Uri): DriveVideo? {
        val segments = uri.pathSegments
        if (segments.size < 2 || segments[0] != "video") return null
        val nonce = segments[1]
        if (nonce.length != 32) return null
        return registeredVideos[nonce]
    }

    fun clearStreams() {
        registeredVideos.clear()
    }

    private fun generateNonce(): String {
        val bytes = ByteArray(16)
        secureRandom.nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it) }
    }
}

/**
 * Non-exported, grantUriPermissions-protected [ContentProvider] exposing:
 * 1. Private Google Drive & HTTP/HTTPS WebDAV videos (`/video/...`) to external Android players
 * 2. SMB2/SMB3 NAS videos, images, and subtitles (`/smb/...`) to ExoPlayer, Coil, MediaMetadataRetriever,
 *    and external Android players via native random-access [StorageManager.openProxyFileDescriptor].
 */
class DriveVideoContentProvider : ContentProvider() {

    private val threadCounter = AtomicInteger(0)
    private val smbClient = SmbNasClient()

    override fun onCreate(): Boolean = true

    override fun getType(uri: Uri): String? {
        ExternalVideoStreamRegistry.resolve(uri)?.let { return it.effectiveMimeType }
        SmbMediaRegistry.resolve(uri)?.let { return it.mimeType }
        DirectUsbMediaRegistry.resolve(uri)?.let { return it.mimeType }
        return null
    }

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?
    ): Cursor? {
        val video = ExternalVideoStreamRegistry.resolve(uri)
        val smb = if (video == null) SmbMediaRegistry.resolve(uri) else null
        val usbRaw = if (video == null && smb == null) DirectUsbMediaRegistry.resolve(uri) else null
        if (video == null && smb == null && usbRaw == null) return null

        val cols = projection ?: arrayOf(
            OpenableColumns.DISPLAY_NAME,
            OpenableColumns.SIZE,
            MediaStore.MediaColumns.MIME_TYPE
        )
        val cursor = MatrixCursor(cols, 1)
        val row = arrayOfNulls<Any>(cols.size)
        val displayName = video?.name ?: smb?.displayName ?: usbRaw!!.displayName
        val sizeBytes = video?.sizeBytes ?: smb?.sizeBytes ?: usbRaw!!.sizeBytes
        val mimeType = video?.effectiveMimeType ?: smb?.mimeType ?: usbRaw!!.mimeType
        val rowId = video?.id?.hashCode() ?: smb?.remotePath?.hashCode() ?: usbRaw!!.entryId.hashCode()

        cols.forEachIndexed { index, col ->
            row[index] = when (col) {
                OpenableColumns.DISPLAY_NAME -> displayName
                OpenableColumns.SIZE -> if (sizeBytes > 0L) sizeBytes else null
                MediaStore.MediaColumns.MIME_TYPE -> mimeType
                "_id" -> rowId
                else -> null
            }
        }
        cursor.addRow(row)
        return cursor
    }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (!mode.equals("r", ignoreCase = true)) {
            throw SecurityException("Only read-only mode is permitted.")
        }
        val ctx = context ?: throw FileNotFoundException("Provider context unavailable.")
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            throw FileNotFoundException("ProxyFileDescriptor requires Android 8.0+")
        }

        val storageManager = ctx.getSystemService(Context.STORAGE_SERVICE) as StorageManager

        // Route 0: Direct USB Host (APFS Encrypted / BitLocker / Raw Disk) random-access stream
        val usbRawEntry = DirectUsbMediaRegistry.resolve(uri)
        if (usbRawEntry != null) {
            val handlerThread = HandlerThread(
                "DriveCine-USB-${threadCounter.incrementAndGet()}"
            ).apply { start() }
            val handler = Handler(handlerThread.looper)
            val callback = DirectUsbProxyFileDescriptorCallback(
                entry = usbRawEntry,
                handlerThread = handlerThread
            )
            return try {
                storageManager.openProxyFileDescriptor(
                    ParcelFileDescriptor.MODE_READ_ONLY,
                    callback,
                    handler
                )
            } catch (e: IOException) {
                handlerThread.quitSafely()
                throw FileNotFoundException("Failed to open direct USB stream: ${e.message}")
            }
        }

        // Route 1: SMB / NAS random-access stream
        val smbEntry = SmbMediaRegistry.resolve(uri)
        if (smbEntry != null) {
            val handlerThread = HandlerThread(
                "DriveCine-SMB-${threadCounter.incrementAndGet()}"
            ).apply { start() }
            val handler = Handler(handlerThread.looper)
            val callback = SmbProxyFileDescriptorCallback(
                entry = smbEntry,
                smbClient = smbClient,
                handlerThread = handlerThread
            )
            return try {
                storageManager.openProxyFileDescriptor(
                    ParcelFileDescriptor.MODE_READ_ONLY,
                    callback,
                    handler
                )
            } catch (e: IOException) {
                handlerThread.quitSafely()
                throw FileNotFoundException("Failed to open SMB stream: ${e.message}")
            }
        }

        // Route 2: Google Drive or HTTP/HTTPS WebDAV video stream
        val video = ExternalVideoStreamRegistry.resolve(uri)
            ?: throw FileNotFoundException("Video stream expired or not found.")
        val client = ExternalVideoStreamRegistry.getClient()
            ?: throw FileNotFoundException("HTTP client is not active.")

        val handlerThread = HandlerThread(
            "DriveCine-PFD-${threadCounter.incrementAndGet()}"
        ).apply { start() }
        val handler = Handler(handlerThread.looper)
        val callback = DriveProxyFileDescriptorCallback(
            video = video,
            okHttpClient = client,
            handlerThread = handlerThread
        )
        return try {
            storageManager.openProxyFileDescriptor(
                ParcelFileDescriptor.MODE_READ_ONLY,
                callback,
                handler
            )
        } catch (e: IOException) {
            handlerThread.quitSafely()
            throw FileNotFoundException("Failed to open video stream: ${e.message}")
        }
    }

    override fun openAssetFile(uri: Uri, mode: String): AssetFileDescriptor {
        val video = ExternalVideoStreamRegistry.resolve(uri)
        val smb = if (video == null) SmbMediaRegistry.resolve(uri) else null
        val usbRaw = if (video == null && smb == null) DirectUsbMediaRegistry.resolve(uri) else null
        if (video == null && smb == null && usbRaw == null) {
            throw FileNotFoundException("Stream expired or not found.")
        }
        val pfd = openFile(uri, mode)
        val sizeBytes = video?.sizeBytes ?: smb?.sizeBytes ?: usbRaw!!.sizeBytes
        val length = if (sizeBytes > 0L) sizeBytes else AssetFileDescriptor.UNKNOWN_LENGTH
        return AssetFileDescriptor(pfd, 0L, length)
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?
    ): Int = 0
}

@RequiresApi(Build.VERSION_CODES.O)
private class DirectUsbProxyFileDescriptorCallback(
    private val entry: DirectUsbStreamEntry,
    private val handlerThread: HandlerThread
) : ProxyFileDescriptorCallback() {

    private var fileHandle: VirtualUsbFileHandle? = null
    private var cachedSize: Long = entry.sizeBytes
    private var released = false

    private fun ensureHandle(): VirtualUsbFileHandle {
        fileHandle?.let { return it }
        val opened = DirectUsbMediaRegistry.openFileHandle(entry)
        fileHandle = opened
        if (opened.sizeBytes > 0L) cachedSize = opened.sizeBytes
        return opened
    }

    override fun onGetSize(): Long {
        if (cachedSize > 0L) return cachedSize
        return try {
            ensureHandle().sizeBytes
        } catch (_: Exception) {
            throw ErrnoException("onGetSize", OsConstants.EIO)
        }
    }

    override fun onRead(offset: Long, size: Int, data: ByteArray): Int {
        if (released) throw ErrnoException("onRead", OsConstants.EBADF)
        if (offset < 0L || size < 0) throw ErrnoException("onRead", OsConstants.EINVAL)
        if (size == 0) return 0
        return try {
            val handle = ensureHandle()
            val totalSize = if (handle.sizeBytes > 0L) handle.sizeBytes else cachedSize
            if (totalSize > 0L && offset >= totalSize) return 0
            val maxReadable = if (totalSize > 0L) min(size.toLong(), totalSize - offset).toInt() else size
            if (maxReadable <= 0) return 0
            val read = handle.readAt(offset, data, 0, maxReadable)
            if (read < 0) 0 else read
        } catch (_: Exception) {
            throw ErrnoException("onRead", OsConstants.EIO)
        }
    }

    override fun onRelease() {
        released = true
        runCatching { fileHandle?.close() }
        fileHandle = null
        handlerThread.quitSafely()
    }
}

@RequiresApi(Build.VERSION_CODES.O)
private class SmbProxyFileDescriptorCallback(
    private val entry: SmbStreamEntry,
    private val smbClient: SmbNasClient,
    private val handlerThread: HandlerThread
) : ProxyFileDescriptorCallback() {

    private var openHandle: OpenSmbFileHandle? = null
    private var cachedSize: Long = entry.sizeBytes
    private var released = false

    private fun ensureHandle(): OpenSmbFileHandle {
        openHandle?.let { return it }
        val opened = smbClient.openRandomAccessHandle(entry)
        openHandle = opened
        if (opened.sizeBytes > 0L) {
            cachedSize = opened.sizeBytes
        }
        return opened
    }

    override fun onGetSize(): Long {
        if (cachedSize > 0L) return cachedSize
        return try {
            ensureHandle().sizeBytes
        } catch (_: Exception) {
            throw ErrnoException("onGetSize", OsConstants.EIO)
        }
    }

    override fun onRead(offset: Long, size: Int, data: ByteArray): Int {
        if (released) throw ErrnoException("onRead", OsConstants.EBADF)
        if (offset < 0L || size < 0) throw ErrnoException("onRead", OsConstants.EINVAL)
        if (size == 0) return 0

        for (attempt in 0..1) {
            try {
                val handle = ensureHandle()
                val totalSize = if (handle.sizeBytes > 0L) handle.sizeBytes else cachedSize
                if (totalSize > 0L && offset >= totalSize) return 0
                val maxReadable = if (totalSize > 0L) {
                    min(size.toLong(), totalSize - offset).toInt()
                } else {
                    size
                }
                if (maxReadable <= 0) return 0

                val read = handle.file.read(data, offset, 0, maxReadable)
                return if (read < 0) 0 else read
            } catch (_: Exception) {
                closeHandle()
                if (attempt == 1) {
                    throw ErrnoException("onRead", OsConstants.EIO)
                }
            }
        }
        throw ErrnoException("onRead", OsConstants.EIO)
    }

    override fun onRelease() {
        released = true
        closeHandle()
        handlerThread.quitSafely()
    }

    private fun closeHandle() {
        runCatching { openHandle?.close() }
        openHandle = null
    }
}

@RequiresApi(Build.VERSION_CODES.O)
private class DriveProxyFileDescriptorCallback(
    private val video: DriveVideo,
    private val okHttpClient: OkHttpClient,
    private val handlerThread: HandlerThread
) : ProxyFileDescriptorCallback() {

    private var cachedSize: Long = video.sizeBytes
    private var activeResponse: Response? = null
    private var activeStream: BufferedInputStream? = null
    private var streamPos: Long = -1L

    private var headCache: ByteArray? = null
    private var tailCacheOffset: Long = -1L
    private var tailCache: ByteArray? = null

    private var released = false

    override fun onGetSize(): Long {
        if (cachedSize > 0L) return cachedSize
        val probed = probeContentLength()
        if (probed > 0L) {
            cachedSize = probed
            return probed
        }
        throw ErrnoException("onGetSize", OsConstants.EIO)
    }

    override fun onRead(offset: Long, size: Int, data: ByteArray): Int {
        if (released) throw ErrnoException("onRead", OsConstants.EBADF)
        if (offset < 0L || size < 0) throw ErrnoException("onRead", OsConstants.EINVAL)
        if (size == 0) return 0

        val totalSize = if (cachedSize > 0L) cachedSize else onGetSize()
        if (offset >= totalSize) return 0

        val maxReadable = min(size.toLong(), totalSize - offset).toInt()
        if (maxReadable <= 0) return 0

        val head = headCache
        if (head != null && offset + maxReadable <= head.size) {
            System.arraycopy(head, offset.toInt(), data, 0, maxReadable)
            return maxReadable
        }

        val tail = tailCache
        if (tail != null && tailCacheOffset >= 0L && offset >= tailCacheOffset) {
            val relStart = (offset - tailCacheOffset).toInt()
            if (relStart >= 0 && relStart + maxReadable <= tail.size) {
                System.arraycopy(tail, relStart, data, 0, maxReadable)
                return maxReadable
            }
        }

        if (tail == null && totalSize > HEAD_TAIL_CACHE_BYTES && offset >= totalSize - HEAD_TAIL_CACHE_BYTES) {
            val tailStart = (totalSize - HEAD_TAIL_CACHE_BYTES).coerceAtLeast(0L)
            val fetchedTail = fetchByteRange(tailStart, totalSize - 1L)
            if (fetchedTail != null && fetchedTail.isNotEmpty()) {
                tailCacheOffset = tailStart
                tailCache = fetchedTail
                val relStart = (offset - tailStart).toInt()
                if (relStart >= 0 && relStart < fetchedTail.size) {
                    val toCopy = min(maxReadable, fetchedTail.size - relStart)
                    System.arraycopy(fetchedTail, relStart, data, 0, toCopy)
                    return toCopy
                }
            }
        }

        for (attempt in 0..1) {
            try {
                ensureStreamAt(offset)
                val stream = activeStream ?: throw IOException("No active stream")
                var totalRead = 0
                while (totalRead < maxReadable) {
                    val read = stream.read(data, totalRead, maxReadable - totalRead)
                    if (read == -1) break
                    totalRead += read
                    streamPos += read
                }
                if (totalRead > 0) {
                    if (offset == 0L && headCache == null && totalRead >= 4096) {
                        headCache = data.copyOf(totalRead)
                    }
                    return totalRead
                }
                if (offset + totalRead >= totalSize) return 0
                closeActiveStream()
            } catch (_: IOException) {
                closeActiveStream()
                if (attempt == 1) {
                    throw ErrnoException("onRead", OsConstants.EIO)
                }
            }
        }
        throw ErrnoException("onRead", OsConstants.EIO)
    }

    override fun onRelease() {
        released = true
        closeActiveStream()
        headCache = null
        tailCache = null
        handlerThread.quitSafely()
    }

    private fun ensureStreamAt(targetOffset: Long) {
        val current = activeStream
        if (current != null && streamPos >= 0L) {
            if (targetOffset == streamPos) {
                return
            }
            val forwardGap = targetOffset - streamPos
            if (forwardGap in 1..MAX_SKIP_FORWARD_BYTES) {
                var remaining = forwardGap
                val discard = ByteArray(16 * 1024)
                while (remaining > 0L) {
                    val n = current.read(discard, 0, min(discard.size.toLong(), remaining).toInt())
                    if (n == -1) break
                    remaining -= n
                    streamPos += n
                }
                if (remaining == 0L) return
            }
        }

        closeActiveStream()
        val request = Request.Builder()
            .url(video.streamUrl)
            .header("Accept-Encoding", "identity")
            .header("Range", "bytes=$targetOffset-")
            .get()
            .build()

        val response = okHttpClient.newCall(request).execute()
        if (!response.isSuccessful && response.code != 206) {
            val code = response.code
            response.close()
            throw IOException("HTTP $code for range $targetOffset-")
        }

        if (cachedSize <= 0L) {
            parseTotalLength(response)?.let { cachedSize = it }
        }

        val body = response.body ?: run {
            response.close()
            throw IOException("Empty response body")
        }

        val buffered = BufferedInputStream(body.byteStream(), STREAM_BUFFER_BYTES)

        if (response.code == 200 && targetOffset > 0L) {
            var remaining = targetOffset
            val discard = ByteArray(32 * 1024)
            while (remaining > 0L) {
                val n = buffered.read(discard, 0, min(discard.size.toLong(), remaining).toInt())
                if (n == -1) break
                remaining -= n
            }
            if (remaining > 0L) {
                buffered.close()
                response.close()
                throw IOException("Could not skip to offset $targetOffset")
            }
        }

        activeResponse = response
        activeStream = buffered
        streamPos = targetOffset
    }

    private fun fetchByteRange(startInclusive: Long, endInclusive: Long): ByteArray? {
        return try {
            val request = Request.Builder()
                .url(video.streamUrl)
                .header("Accept-Encoding", "identity")
                .header("Range", "bytes=$startInclusive-$endInclusive")
                .get()
                .build()
            okHttpClient.newCall(request).execute().use { response ->
                if (response.code != 206 && !response.isSuccessful) return null
                response.body?.bytes()
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun probeContentLength(): Long {
        return try {
            val request = Request.Builder()
                .url(video.streamUrl)
                .header("Accept-Encoding", "identity")
                .header("Range", "bytes=0-0")
                .get()
                .build()
            okHttpClient.newCall(request).execute().use { response ->
                parseTotalLength(response) ?: -1L
            }
        } catch (_: Exception) {
            -1L
        }
    }

    private fun parseTotalLength(response: Response): Long? {
        val contentRange = response.header("Content-Range")
        if (!contentRange.isNullOrBlank()) {
            val slashIdx = contentRange.lastIndexOf('/')
            if (slashIdx != -1 && slashIdx + 1 < contentRange.length) {
                contentRange.substring(slashIdx + 1).trim().toLongOrNull()?.let { return it }
            }
        }
        return response.header("Content-Length")?.trim()?.toLongOrNull()
    }

    private fun closeActiveStream() {
        runCatching { activeStream?.close() }
        runCatching { activeResponse?.close() }
        activeStream = null
        activeResponse = null
        streamPos = -1L
    }

    companion object {
        private const val HEAD_TAIL_CACHE_BYTES = 256 * 1024
        private const val MAX_SKIP_FORWARD_BYTES = 192 * 1024L
        private const val STREAM_BUFFER_BYTES = 128 * 1024
    }
}
