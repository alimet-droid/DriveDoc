package com.example.data.sources.usb

import android.content.Context
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.net.Uri
import com.example.data.model.DriveDocument
import com.example.data.model.DriveFolder
import com.example.data.model.DriveImage
import com.example.data.model.DriveSubtitle
import com.example.data.model.DriveVideo
import com.example.data.model.MediaFileClassifier
import com.example.data.model.MediaSourceConfig
import com.example.data.model.MediaSourceType
import com.example.data.model.SortOrder
import com.example.data.network.ExternalVideoStreamRegistry
import com.example.data.repository.FolderCoverMedia
import com.example.data.repository.FolderListingResult
import com.example.data.sources.WebDavHttpClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.ConcurrentHashMap

data class DirectUsbDeviceUi(
    val deviceName: String,
    val displayName: String,
    val vendorId: Int,
    val productId: Int,
    val hasHardwarePermission: Boolean,
    val isScanning: Boolean = false,
    val scanError: String? = null,
    val partitions: List<UsbDiskPartition> = emptyList()
)

data class DirectUsbStreamEntry(
    val sessionId: String,
    val entryId: String,
    val displayName: String,
    val mimeType: String,
    val sizeBytes: Long
)

/**
 * Volatile process-local registry exposing unlocked APFS (Encrypted), BitLocker, and raw USB Host
 * files to [com.example.data.network.DriveVideoContentProvider] via `/usbraw/<token>/<name>`.
 * Keys and handles live strictly in memory and are cleared when locked or disconnected.
 */
object DirectUsbMediaRegistry {
    private val sessions = ConcurrentHashMap<String, MountedUsbSession>()
    private val entries = ConcurrentHashMap<String, DirectUsbStreamEntry>()

    class MountedUsbSession(
        val sourceId: String,
        val deviceName: String,
        val blockDevice: UsbMassStorageBlockDevice,
        val fileSystem: VirtualUsbFileSystem
    ) {
        fun close() {
            runCatching { fileSystem.close() }
            runCatching { blockDevice.close() }
        }
    }

    fun registerSession(session: MountedUsbSession) {
        sessions.put(session.sourceId, session)?.close()
    }

    fun getSession(sourceId: String): MountedUsbSession? = sessions[sourceId]

    fun getAllSessions(): List<MountedUsbSession> = sessions.values.toList()

    fun registerFile(
        sessionId: String,
        entryId: String,
        displayName: String,
        mimeType: String,
        sizeBytes: Long
    ): Uri {
        val token = MediaFileClassifier.safeStableId("usbraw", "$sessionId|$entryId")
        entries[token] = DirectUsbStreamEntry(
            sessionId = sessionId,
            entryId = entryId,
            displayName = displayName,
            mimeType = mimeType,
            sizeBytes = sizeBytes
        )
        val safeName = URLEncoder.encode(
            displayName.replace(Regex("[^a-zA-Z0-9._-]"), "_"),
            Charsets.UTF_8.name()
        )
        return Uri.Builder()
            .scheme("content")
            .authority(ExternalVideoStreamRegistry.authority)
            .appendPath("usbraw")
            .appendPath(token)
            .appendPath(safeName)
            .build()
    }

    fun resolve(uri: Uri): DirectUsbStreamEntry? {
        val segs = uri.pathSegments
        if (segs.size < 2 || segs[0] != "usbraw") return null
        return entries[segs[1]]
    }

    fun openFileHandle(entry: DirectUsbStreamEntry): VirtualUsbFileHandle {
        val session = sessions[entry.sessionId]
            ?: throw IOException("Şifreli USB disk oturumu kapatıldı veya kilitlendi.")
        return session.fileSystem.openFile(entry.entryId)
    }

    fun removeSession(sourceId: String) {
        sessions.remove(sourceId)?.close()
        entries.entries.removeIf { it.value.sessionId == sourceId }
    }

    fun clearAll() {
        sessions.values.forEach { it.close() }
        sessions.clear()
        entries.clear()
    }
}

/**
 * Coordinates Android USB Host Mass Storage inspection, APFS (Encrypted) / BitLocker unlocking,
 * and media directory listing.
 */
class DirectUsbDiskClient(
    private val context: Context
) {
    private val usbManager: UsbManager?
        get() = context.getSystemService(Context.USB_SERVICE) as? UsbManager

    fun listAttachedMassStorageDevices(): List<DirectUsbDeviceUi> {
        val manager = usbManager ?: return emptyList()
        return UsbMassStorageBlockDevice.findMassStorageDevices(manager).map { dev ->
            val label = listOfNotNull(
                dev.manufacturerName?.trim()?.takeIf { it.isNotBlank() },
                dev.productName?.trim()?.takeIf { it.isNotBlank() }
            ).joinToString(" ").ifBlank { "USB Depolama (${dev.vendorId.toString(16)}:${dev.productId.toString(16)})" }

            DirectUsbDeviceUi(
                deviceName = dev.deviceName,
                displayName = label,
                vendorId = dev.vendorId,
                productId = dev.productId,
                hasHardwarePermission = manager.hasPermission(dev)
            )
        }
    }

    fun findUsbDevice(deviceName: String): UsbDevice? {
        return usbManager?.deviceList?.values?.firstOrNull { it.deviceName == deviceName }
    }

    suspend fun scanDevicePartitions(deviceName: String): List<UsbDiskPartition> = withContext(Dispatchers.IO) {
        val manager = usbManager ?: throw IOException("USB Host servisi kullanılamıyor.")
        val dev = findUsbDevice(deviceName)
            ?: throw IOException("USB cihazı bağlı değil.")
        if (!manager.hasPermission(dev)) {
            throw IOException("USB donanım izni verilmemiş.")
        }
        val blockDev = UsbMassStorageBlockDevice.open(manager, dev)
        try {
            UsbPartitionTable.scanPartitions(blockDev)
        } finally {
            blockDev.close()
        }
    }

    /**
     * Opens a USB Mass Storage partition (APFS Encrypted, APFS Unencrypted, BitLocker / BitLocker To Go,
     * exFAT, FAT32, or NTFS) in volatile memory and returns a virtual [MediaSourceConfig] ready to browse.
     */
    suspend fun unlockAndMountPartition(
        deviceName: String,
        partition: UsbDiskPartition,
        password: String?
    ): Pair<MediaSourceConfig, String> = withContext(Dispatchers.Default) {
        val manager = usbManager ?: throw IOException("USB Host servisi kullanılamıyor.")
        val dev = findUsbDevice(deviceName)
            ?: throw IOException("USB cihazı çıkarılmış veya bulunamadı.")
        if (!manager.hasPermission(dev)) {
            throw IOException("Önce USB cihazı için donanım izni verin.")
        }

        val blockDev = UsbMassStorageBlockDevice.open(manager, dev)
        try {
            val partSlice = PartitionSliceBlockDevice(
                parent = blockDev,
                startByteOffset = partition.startByteOffset,
                sizeBytes = partition.sizeBytes
            )
            val fs: VirtualUsbFileSystem = when (partition.format) {
                UsbPartitionFormat.APFS_ENCRYPTED -> {
                    ApfsEncryptedVolume.mountVolume(partSlice, partition.apfsVolumeIndex, password)
                }
                UsbPartitionFormat.APFS_UNENCRYPTED -> {
                    ApfsEncryptedVolume.mountVolume(partSlice, partition.apfsVolumeIndex, null)
                }
                UsbPartitionFormat.BITLOCKER -> {
                    BitLockerVolume.unlockAndMount(partSlice, password.orEmpty())
                }
                UsbPartitionFormat.EXFAT, UsbPartitionFormat.FAT32, UsbPartitionFormat.NTFS -> {
                    FatExfatNtfsReader.open(partSlice, partition.name)
                }
                UsbPartitionFormat.UNKNOWN -> {
                    throw IOException("Bu disk bölümü desteklenen bir dosya sistemi içermiyor.")
                }
            }

            val sourceId = MediaFileClassifier.safeStableId("usbraw_vol", "$deviceName|${partition.index}")
            val session = DirectUsbMediaRegistry.MountedUsbSession(
                sourceId = sourceId,
                deviceName = deviceName,
                blockDevice = blockDev,
                fileSystem = fs
            )
            DirectUsbMediaRegistry.registerSession(session)

            val config = MediaSourceConfig(
                id = sourceId,
                type = MediaSourceType.USB_DIRECT_DISK,
                name = fs.volumeName.ifBlank { partition.name },
                shareName = fs.formatLabel,
                treeUri = fs.rootDirectoryId
            )
            config to fs.rootDirectoryId
        } catch (e: Exception) {
            blockDev.close()
            throw e
        }
    }

    suspend fun listDirectory(
        source: MediaSourceConfig,
        directoryId: String,
        sortOrder: SortOrder
    ): FolderListingResult = withContext(Dispatchers.IO) {
        val session = DirectUsbMediaRegistry.getSession(source.id)
            ?: throw IOException("USB disk oturumu kilitlendi veya bağlantı kesildi. Kaynaklar sekmesinden tekrar açın.")
        val targetDir = directoryId.ifBlank { session.fileSystem.rootDirectoryId }
        val entries = session.fileSystem.listDirectory(targetDir)

        val folders = mutableListOf<DriveFolder>()
        val videos = mutableListOf<DriveVideo>()
        val images = mutableListOf<DriveImage>()
        val documents = mutableListOf<DriveDocument>()

        for (entry in entries) {
            val isoDate = formatTimestamp(entry.modifiedEpochMs)
            if (entry.isDirectory) {
                folders.add(
                    DriveFolder(
                        id = entry.id,
                        name = entry.name,
                        modifiedTime = isoDate
                    )
                )
            } else if (MediaFileClassifier.isVideo(entry.name)) {
                val mime = MediaFileClassifier.guessMimeType(entry.name, "video/mp4")
                val contentUri = DirectUsbMediaRegistry.registerFile(
                    sessionId = source.id,
                    entryId = entry.id,
                    displayName = entry.name,
                    mimeType = mime,
                    sizeBytes = entry.sizeBytes
                )
                videos.add(
                    DriveVideo(
                        id = MediaFileClassifier.safeStableId("usbrawv", "${source.id}|${entry.id}"),
                        name = entry.name,
                        mimeType = mime,
                        sizeBytes = entry.sizeBytes,
                        modifiedTime = isoDate,
                        driveThumbnailLink = null,
                        hasDriveThumbnail = false,
                        width = null,
                        height = null,
                        durationMillis = null,
                        fileExtension = MediaFileClassifier.extensionOf(entry.name).ifBlank { null },
                        parentFolderId = targetDir,
                        customStreamUrl = contentUri.toString(),
                        sourceId = source.id,
                        nativeId = entry.id
                    )
                )
            } else if (MediaFileClassifier.isImage(entry.name)) {
                val mime = MediaFileClassifier.guessMimeType(entry.name, "image/jpeg")
                val contentUri = DirectUsbMediaRegistry.registerFile(
                    sessionId = source.id,
                    entryId = entry.id,
                    displayName = entry.name,
                    mimeType = mime,
                    sizeBytes = entry.sizeBytes
                )
                images.add(
                    DriveImage(
                        id = MediaFileClassifier.safeStableId("usbrawi", "${source.id}|${entry.id}"),
                        name = entry.name,
                        mimeType = mime,
                        sizeBytes = entry.sizeBytes,
                        modifiedTime = isoDate,
                        driveThumbnailLink = null,
                        hasDriveThumbnail = false,
                        width = null,
                        height = null,
                        fileExtension = MediaFileClassifier.extensionOf(entry.name).ifBlank { null },
                        customMediaUrl = contentUri.toString(),
                        sourceId = source.id,
                        parentFolderId = targetDir,
                        nativeId = entry.id
                    )
                )
            } else {
                val mime = MediaFileClassifier.guessMimeType(entry.name, "application/octet-stream")
                documents.add(
                    DriveDocument(
                        id = entry.id,
                        name = entry.name,
                        mimeType = mime,
                        sizeBytes = entry.sizeBytes,
                        modifiedTime = isoDate,
                        fileExtension = MediaFileClassifier.extensionOf(entry.name).ifBlank { null },
                        kind = MediaFileClassifier.classifyDocumentKind(entry.name, mime),
                        parentFolderId = targetDir,
                        sourceId = source.id,
                        remotePathOrUrl = entry.id,
                        isReadOnlySource = true
                    )
                )
            }
        }

        FolderListingResult(
            folders = WebDavHttpClient.sortFolders(folders, sortOrder),
            videos = WebDavHttpClient.sortVideos(videos, sortOrder),
            images = WebDavHttpClient.sortImages(images, sortOrder),
            documents = WebDavHttpClient.sortDocuments(documents, sortOrder),
            nextPageToken = null
        )
    }

    suspend fun readDocumentBytes(
        sourceId: String,
        entryId: String,
        maxBytes: Int = 32 * 1024 * 1024
    ): ByteArray = withContext(Dispatchers.IO) {
        val session = DirectUsbMediaRegistry.getSession(sourceId)
            ?: throw IOException("USB disk oturumu kilitlendi veya bağlantı kesildi.")
        session.fileSystem.openFile(entryId).use { handle ->
            val out = ByteArrayOutputStream()
            val buf = ByteArray(64 * 1024)
            var offset = 0L
            while (offset < handle.sizeBytes && out.size() < maxBytes) {
                val toRead = minOf(buf.size.toLong(), handle.sizeBytes - offset).toInt()
                val read = handle.readAt(offset, buf, 0, toRead)
                if (read <= 0) break
                out.write(buf, 0, read)
                offset += read
            }
            out.toByteArray()
        }
    }

    suspend fun peekFirstMedia(source: MediaSourceConfig, directoryId: String): FolderCoverMedia? {
        return try {
            val listing = listDirectory(source, directoryId, SortOrder.MODIFIED_DESC)
            listing.videos.firstOrNull()?.let { return FolderCoverMedia.Video(it) }
            listing.images.firstOrNull()?.let { return FolderCoverMedia.Image(it) }
            null
        } catch (_: Exception) {
            null
        }
    }

    suspend fun listSubtitlesForVideo(source: MediaSourceConfig, video: DriveVideo): List<DriveSubtitle> =
        withContext(Dispatchers.IO) {
            val session = DirectUsbMediaRegistry.getSession(source.id) ?: return@withContext emptyList()
            val parentDir = video.parentFolderId ?: return@withContext emptyList()
            val baseVideoName = video.name.substringBeforeLast('.').lowercase()
            try {
                session.fileSystem.listDirectory(parentDir)
                    .filter { !it.isDirectory && MediaFileClassifier.isSubtitle(it.name) }
                    .map { sub ->
                        val uri = DirectUsbMediaRegistry.registerFile(
                            sessionId = source.id,
                            entryId = sub.id,
                            displayName = sub.name,
                            mimeType = "text/plain",
                            sizeBytes = sub.sizeBytes
                        )
                        DriveSubtitle(
                            id = MediaFileClassifier.safeStableId("usbrawsub", "${source.id}|${sub.id}"),
                            name = sub.name,
                            extension = MediaFileClassifier.extensionOf(sub.name),
                            customMediaUrl = uri.toString()
                        )
                    }
                    .sortedByDescending { sub ->
                        val subBase = sub.name.substringBeforeLast('.').lowercase()
                        when {
                            subBase == baseVideoName -> 2
                            subBase.startsWith(baseVideoName) || baseVideoName.startsWith(subBase) -> 1
                            else -> 0
                        }
                    }
            } catch (_: Exception) {
                emptyList()
            }
        }

    private fun formatTimestamp(epochMs: Long): String? {
        if (epochMs <= 0L) return null
        val fmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        return fmt.format(Date(epochMs))
    }
}
