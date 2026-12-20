package com.example.data.sources

import com.example.data.model.ClipboardMode
import com.example.data.model.DriveDocument
import com.example.data.model.FileClipboardState
import com.example.data.model.FileManagerItem
import com.example.data.model.ItemPropertiesInfo
import com.example.data.model.ManagedItemKind
import com.example.data.model.MediaFileClassifier
import com.example.data.model.MediaSourceConfig
import com.example.data.model.MediaSourceType
import com.example.data.model.SortOrder
import com.example.data.repository.DriveRepository
import com.example.data.repository.FolderListingResult
import com.example.data.sources.usb.DirectUsbDiskClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlin.coroutines.coroutineContext

/**
 * Unified cross-source File Manager engine handling rename, delete, copy, cut/move,
 * duplicate, ZIP compress/extract, and properties across Local Storage, SAF folders,
 * Google Drive, WebDAV, SMB/NAS, and read-only sources.
 */
class FileTransferEngine(
    private val localClient: LocalDeviceStorageClient,
    private val usbClient: UsbStorageClient,
    private val driveRepository: DriveRepository,
    private val webDavClient: WebDavHttpClient,
    private val smbNasClient: SmbNasClient,
    private val directUsbClient: DirectUsbDiskClient,
    private val sourceResolver: (String) -> MediaSourceConfig?
) {

    suspend fun renameItem(item: FileManagerItem, newName: String) = withContext(Dispatchers.IO) {
        val cleanName = newName.trim()
        if (cleanName.isBlank()) throw IOException("Geçerli bir ad girin.")
        when (item.sourceType) {
            MediaSourceType.LOCAL_DEVICE_STORAGE -> localClient.renameItem(item.nativeId, cleanName)
            MediaSourceType.INTERNAL_STORAGE, MediaSourceType.USB_STORAGE -> {
                usbClient.renameDocument(item.nativeId, cleanName)
            }
            MediaSourceType.GOOGLE_DRIVE -> driveRepository.renameItem(item.nativeId, cleanName)
            MediaSourceType.WEBDAV -> {
                val src = requireSource(item.sourceId)
                webDavClient.renameItem(src, item.nativeId, cleanName)
            }
            MediaSourceType.SMB_NAS -> {
                val src = requireSource(item.sourceId)
                smbNasClient.renameItem(src, item.nativeId, cleanName)
            }
            MediaSourceType.HTTP_SERVER, MediaSourceType.USB_DIRECT_DISK -> {
                throw IOException("Bu kaynak salt okunurdur.")
            }
        }
    }

    suspend fun deleteItems(
        items: List<FileManagerItem>,
        onProgress: (completed: Int, total: Int, currentName: String) -> Unit = { _, _, _ -> }
    ) = withContext(Dispatchers.IO) {
        val total = items.size
        items.forEachIndexed { index, item ->
            coroutineContext.ensureActive()
            onProgress(index, total, item.name)
            deleteSingleItem(item)
            onProgress(index + 1, total, item.name)
        }
    }

    suspend fun pasteItems(
        clipboard: FileClipboardState,
        destSourceId: String,
        destSourceType: MediaSourceType,
        destFolderId: String,
        onProgress: (completed: Int, total: Int, currentName: String) -> Unit = { _, _, _ -> }
    ): Int = withContext(Dispatchers.IO) {
        if (!isWritable(destSourceType)) {
            throw IOException("Hedef konum salt okunurdur. Başka bir klasör veya sekme seçin.")
        }
        val items = clipboard.items
        val total = items.size
        var completed = 0
        for (item in items) {
            coroutineContext.ensureActive()
            onProgress(completed, total, item.name)
            guardNotIntoSelf(item, destSourceId, destFolderId)

            val sameSource = item.sourceId == destSourceId && item.sourceType == destSourceType
            if (sameSource) {
                executeSameSourcePaste(
                    item = item,
                    mode = clipboard.mode,
                    destSourceId = destSourceId,
                    destSourceType = destSourceType,
                    destFolderId = destFolderId
                )
            } else {
                copyItemCrossSource(
                    item = item,
                    destSourceId = destSourceId,
                    destSourceType = destSourceType,
                    destFolderId = destFolderId
                )
                if (clipboard.mode == ClipboardMode.CUT) {
                    deleteSingleItem(item)
                }
            }
            completed++
            onProgress(completed, total, item.name)
        }
        completed
    }

    suspend fun duplicateItem(item: FileManagerItem): Unit = withContext(Dispatchers.IO) {
        if (!isWritable(item.sourceType)) {
            throw IOException("Salt okunur kaynakta çoğaltma yapılamaz.")
        }
        if (item.sourceType == MediaSourceType.LOCAL_DEVICE_STORAGE) {
            localClient.duplicateLocal(item.nativeId)
            return@withContext
        }
        val parent = item.parentFolderId ?: throw IOException("Üst klasör bilgisi bulunamadı.")
        val copyName = buildCopyFileName(item.name, item.isDirectory)
        when (item.sourceType) {
            MediaSourceType.GOOGLE_DRIVE -> {
                if (!item.isDirectory) {
                    driveRepository.copyItem(item.nativeId, parent, copyName)
                } else {
                    copyItemCrossSource(
                        item = item.copy(name = copyName),
                        destSourceId = item.sourceId,
                        destSourceType = item.sourceType,
                        destFolderId = parent,
                        overrideName = copyName
                    )
                }
            }
            MediaSourceType.WEBDAV -> {
                val src = requireSource(item.sourceId)
                webDavClient.copyItem(src, item.nativeId, parent, copyName, item.isDirectory)
            }
            else -> {
                copyItemCrossSource(
                    item = item,
                    destSourceId = item.sourceId,
                    destSourceType = item.sourceType,
                    destFolderId = parent,
                    overrideName = copyName
                )
            }
        }
    }

    suspend fun compressToZip(
        items: List<FileManagerItem>,
        destSourceId: String,
        destSourceType: MediaSourceType,
        destFolderId: String,
        zipName: String,
        onProgress: (completed: Int, total: Int, currentName: String) -> Unit = { _, _, _ -> }
    ): Unit = withContext(Dispatchers.IO) {
        if (!isWritable(destSourceType)) {
            throw IOException("Hedef klasör salt okunurdur.")
        }
        val safeZipName = zipName.trim().let {
            if (it.endsWith(".zip", ignoreCase = true)) it else "$it.zip"
        }
        if (destSourceType == MediaSourceType.LOCAL_DEVICE_STORAGE &&
            items.all { it.sourceType == MediaSourceType.LOCAL_DEVICE_STORAGE }
        ) {
            onProgress(0, items.size, safeZipName)
            localClient.compressToZip(
                sourcePaths = items.map { it.nativeId },
                destDirPath = destFolderId,
                zipName = safeZipName
            )
            onProgress(items.size, items.size, safeZipName)
            return@withContext
        }

        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            items.forEachIndexed { idx, item ->
                coroutineContext.ensureActive()
                onProgress(idx, items.size, item.name)
                addItemToZipStream(item, "", zos)
                onProgress(idx + 1, items.size, item.name)
            }
        }
        writeNewFileToDestination(
            destSourceId = destSourceId,
            destSourceType = destSourceType,
            destFolderId = destFolderId,
            fileName = safeZipName,
            bytes = baos.toByteArray(),
            mimeType = "application/zip"
        )
    }

    suspend fun extractZip(
        item: FileManagerItem,
        destSourceId: String,
        destSourceType: MediaSourceType,
        destFolderId: String,
        onProgress: (completed: Int, total: Int, currentName: String) -> Unit = { _, _, _ -> }
    ): Int = withContext(Dispatchers.IO) {
        if (!isWritable(destSourceType)) {
            throw IOException("Hedef klasör salt okunurdur.")
        }
        if (item.sourceType == MediaSourceType.LOCAL_DEVICE_STORAGE &&
            destSourceType == MediaSourceType.LOCAL_DEVICE_STORAGE
        ) {
            onProgress(0, 1, item.name)
            val extractedDir = localClient.extractZip(item.nativeId, destFolderId)
            val count = extractedDir.walkTopDown().count { it.isFile }
            onProgress(1, 1, item.name)
            return@withContext count
        }

        onProgress(0, 1, item.name)
        val zipBytes = readItemBytes(item)
        val rootFolderName = item.name.substringBeforeLast('.').ifBlank { "Arsiv" }
        val rootDestId = createFolderReturningId(destSourceId, destSourceType, destFolderId, rootFolderName)
        val folderCache = mutableMapOf<String, String>("" to rootDestId)
        var extractedCount = 0

        ZipInputStream(ByteArrayInputStream(zipBytes)).use { zis ->
            var entry: ZipEntry? = zis.nextEntry
            while (entry != null) {
                coroutineContext.ensureActive()
                val rawName = entry.name.replace('\\', '/').trimStart('/')
                if (rawName.isNotBlank() && !rawName.contains("..")) {
                    if (entry.isDirectory) {
                        ensureNestedFolder(
                            destSourceId = destSourceId,
                            destSourceType = destSourceType,
                            relativePath = rawName.trimEnd('/'),
                            folderCache = folderCache
                        )
                    } else {
                        val parentRel = if (rawName.contains('/')) rawName.substringBeforeLast('/') else ""
                        val fileName = rawName.substringAfterLast('/')
                        if (fileName.isNotBlank()) {
                            val targetParentId = ensureNestedFolder(
                                destSourceId = destSourceId,
                                destSourceType = destSourceType,
                                relativePath = parentRel,
                                folderCache = folderCache
                            )
                            val fileBytes = zis.readBytes()
                            val mime = MediaFileClassifier.guessMimeType(fileName, "application/octet-stream")
                            writeNewFileToDestination(
                                destSourceId = destSourceId,
                                destSourceType = destSourceType,
                                destFolderId = targetParentId,
                                fileName = fileName,
                                bytes = fileBytes,
                                mimeType = mime
                            )
                            extractedCount++
                            onProgress(extractedCount, extractedCount + 1, fileName)
                        }
                    }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
        onProgress(extractedCount, extractedCount.coerceAtLeast(1), item.name)
        extractedCount
    }

    suspend fun loadProperties(
        item: FileManagerItem,
        locationLabel: String
    ): ItemPropertiesInfo = withContext(Dispatchers.IO) {
        var resolvedSize = item.sizeBytes
        var folderFileCount: Int? = null
        var folderSubdirCount: Int? = null

        if (item.isDirectory) {
            if (item.sourceType == MediaSourceType.LOCAL_DEVICE_STORAGE) {
                val (files, dirs, totalBytes) = localClient.computeFolderStats(item.nativeId)
                folderFileCount = files
                folderSubdirCount = dirs
                resolvedSize = totalBytes
            } else {
                val listing = runCatching { listChildren(item) }.getOrNull()
                if (listing != null) {
                    folderSubdirCount = listing.folders.size
                    folderFileCount = listing.videos.size + listing.images.size + listing.documents.size
                    resolvedSize = listing.videos.sumOf { it.sizeBytes } +
                        listing.images.sumOf { it.sizeBytes } +
                        listing.documents.sumOf { it.sizeBytes }
                }
            }
        }

        var sha256: String? = null
        var permsLabel: String? = null
        if (item.sourceType == MediaSourceType.LOCAL_DEVICE_STORAGE) {
            permsLabel = localClient.getPermissionsLabel(item.nativeId)
            if (!item.isDirectory) {
                sha256 = localClient.computeSha256(item.nativeId)
            }
        }

        ItemPropertiesInfo(
            item = item,
            locationLabel = locationLabel,
            pathOrId = item.nativeId,
            resolvedSizeBytes = resolvedSize,
            folderFileCount = folderFileCount,
            folderSubdirCount = folderSubdirCount,
            sha256Checksum = sha256,
            permissionsLabel = permsLabel
        )
    }

    private suspend fun executeSameSourcePaste(
        item: FileManagerItem,
        mode: ClipboardMode,
        destSourceId: String,
        destSourceType: MediaSourceType,
        destFolderId: String
    ) {
        when (destSourceType) {
            MediaSourceType.LOCAL_DEVICE_STORAGE -> {
                if (mode == ClipboardMode.CUT) {
                    localClient.moveLocal(item.nativeId, destFolderId)
                } else {
                    localClient.copyLocal(item.nativeId, destFolderId)
                }
            }
            MediaSourceType.INTERNAL_STORAGE, MediaSourceType.USB_STORAGE -> {
                val src = requireSource(destSourceId)
                if (mode == ClipboardMode.CUT && !item.parentFolderId.isNullOrBlank()) {
                    val moved = usbClient.tryNativeMoveWithinSameTree(
                        source = src,
                        sourceDocUriStr = item.nativeId,
                        sourceParentUriStr = item.parentFolderId,
                        targetParentUriStr = destFolderId
                    )
                    if (moved) return
                }
                copyItemCrossSource(item, destSourceId, destSourceType, destFolderId)
                if (mode == ClipboardMode.CUT) deleteSingleItem(item)
            }
            MediaSourceType.GOOGLE_DRIVE -> {
                if (mode == ClipboardMode.CUT) {
                    driveRepository.moveItem(item.nativeId, item.parentFolderId, destFolderId)
                } else if (!item.isDirectory) {
                    driveRepository.copyItem(item.nativeId, destFolderId)
                } else {
                    copyItemCrossSource(item, destSourceId, destSourceType, destFolderId)
                }
            }
            MediaSourceType.WEBDAV -> {
                val src = requireSource(destSourceId)
                if (mode == ClipboardMode.CUT) {
                    webDavClient.moveItem(src, item.nativeId, destFolderId, item.name, item.isDirectory)
                } else {
                    webDavClient.copyItem(src, item.nativeId, destFolderId, item.name, item.isDirectory)
                }
            }
            MediaSourceType.SMB_NAS -> {
                val src = requireSource(destSourceId)
                if (mode == ClipboardMode.CUT) {
                    smbNasClient.moveItem(src, item.nativeId, destFolderId, item.name)
                } else {
                    copyItemCrossSource(item, destSourceId, destSourceType, destFolderId)
                }
            }
            MediaSourceType.HTTP_SERVER, MediaSourceType.USB_DIRECT_DISK -> {
                throw IOException("Salt okunur kaynağa yapıştırılamaz.")
            }
        }
    }

    private suspend fun copyItemCrossSource(
        item: FileManagerItem,
        destSourceId: String,
        destSourceType: MediaSourceType,
        destFolderId: String,
        overrideName: String? = null
    ) {
        coroutineContext.ensureActive()
        val targetName = overrideName ?: item.name
        if (item.isDirectory) {
            val newFolderId = createFolderReturningId(destSourceId, destSourceType, destFolderId, targetName)
            val listing = listChildren(item)
            listing.folders.forEach { childFolder ->
                copyItemCrossSource(
                    item = FileManagerItem(
                        key = "folder:${item.sourceId}:${childFolder.id}",
                        kind = ManagedItemKind.FOLDER,
                        name = childFolder.name,
                        sourceId = item.sourceId,
                        sourceType = item.sourceType,
                        nativeId = childFolder.id,
                        parentFolderId = item.nativeId,
                        mimeType = "vnd.android.document/directory",
                        sizeBytes = 0L,
                        modifiedTime = childFolder.modifiedTime,
                        isReadOnly = item.isReadOnly
                    ),
                    destSourceId = destSourceId,
                    destSourceType = destSourceType,
                    destFolderId = newFolderId
                )
            }
            listing.videos.forEach { video ->
                val nativeId = video.nativeId ?: video.customStreamUrl ?: video.id
                copyItemCrossSource(
                    item = FileManagerItem(
                        key = "video:${item.sourceId}:$nativeId",
                        kind = ManagedItemKind.VIDEO,
                        name = video.name,
                        sourceId = item.sourceId,
                        sourceType = item.sourceType,
                        nativeId = nativeId,
                        parentFolderId = video.parentFolderId ?: item.nativeId,
                        mimeType = video.mimeType,
                        sizeBytes = video.sizeBytes,
                        modifiedTime = video.modifiedTime,
                        isReadOnly = item.isReadOnly,
                        customMediaUrl = video.customStreamUrl
                    ),
                    destSourceId = destSourceId,
                    destSourceType = destSourceType,
                    destFolderId = newFolderId
                )
            }
            listing.images.forEach { img ->
                val nativeId = img.nativeId ?: img.customMediaUrl ?: img.id
                copyItemCrossSource(
                    item = FileManagerItem(
                        key = "image:${item.sourceId}:$nativeId",
                        kind = ManagedItemKind.IMAGE,
                        name = img.name,
                        sourceId = item.sourceId,
                        sourceType = item.sourceType,
                        nativeId = nativeId,
                        parentFolderId = img.parentFolderId ?: item.nativeId,
                        mimeType = img.mimeType,
                        sizeBytes = img.sizeBytes,
                        modifiedTime = img.modifiedTime,
                        isReadOnly = item.isReadOnly,
                        customMediaUrl = img.customMediaUrl
                    ),
                    destSourceId = destSourceId,
                    destSourceType = destSourceType,
                    destFolderId = newFolderId
                )
            }
            listing.documents.forEach { doc ->
                val nativeId = doc.remotePathOrUrl ?: doc.id
                copyItemCrossSource(
                    item = FileManagerItem(
                        key = "doc:${item.sourceId}:$nativeId",
                        kind = ManagedItemKind.DOCUMENT,
                        name = doc.name,
                        sourceId = item.sourceId,
                        sourceType = item.sourceType,
                        nativeId = nativeId,
                        parentFolderId = doc.parentFolderId ?: item.nativeId,
                        mimeType = doc.mimeType,
                        sizeBytes = doc.sizeBytes,
                        modifiedTime = doc.modifiedTime,
                        isReadOnly = doc.isReadOnlySource,
                        document = doc
                    ),
                    destSourceId = destSourceId,
                    destSourceType = destSourceType,
                    destFolderId = newFolderId
                )
            }
        } else {
            val bytes = readItemBytes(item)
            writeNewFileToDestination(
                destSourceId = destSourceId,
                destSourceType = destSourceType,
                destFolderId = destFolderId,
                fileName = targetName,
                bytes = bytes,
                mimeType = item.mimeType.ifBlank {
                    MediaFileClassifier.guessMimeType(targetName, "application/octet-stream")
                }
            )
        }
    }

    private suspend fun addItemToZipStream(
        item: FileManagerItem,
        prefix: String,
        zos: ZipOutputStream
    ) {
        val entryPath = if (prefix.isBlank()) item.name else "$prefix/${item.name}"
        if (item.isDirectory) {
            zos.putNextEntry(ZipEntry("$entryPath/"))
            zos.closeEntry()
            val listing = listChildren(item)
            listing.folders.forEach { folder ->
                addItemToZipStream(
                    item = FileManagerItem(
                        key = "folder:${item.sourceId}:${folder.id}",
                        kind = ManagedItemKind.FOLDER,
                        name = folder.name,
                        sourceId = item.sourceId,
                        sourceType = item.sourceType,
                        nativeId = folder.id,
                        parentFolderId = item.nativeId,
                        mimeType = "vnd.android.document/directory",
                        sizeBytes = 0L,
                        modifiedTime = folder.modifiedTime
                    ),
                    prefix = entryPath,
                    zos = zos
                )
            }
            listing.videos.forEach { v ->
                val nid = v.nativeId ?: v.customStreamUrl ?: v.id
                addFileBytesToZip(
                    entryPath = "$entryPath/${v.name}",
                    bytes = readItemBytes(
                        FileManagerItem(
                            key = "v:$nid",
                            kind = ManagedItemKind.VIDEO,
                            name = v.name,
                            sourceId = item.sourceId,
                            sourceType = item.sourceType,
                            nativeId = nid,
                            parentFolderId = v.parentFolderId,
                            mimeType = v.mimeType,
                            sizeBytes = v.sizeBytes,
                            modifiedTime = v.modifiedTime,
                            customMediaUrl = v.customStreamUrl
                        )
                    ),
                    zos = zos
                )
            }
            listing.images.forEach { img ->
                val nid = img.nativeId ?: img.customMediaUrl ?: img.id
                addFileBytesToZip(
                    entryPath = "$entryPath/${img.name}",
                    bytes = readItemBytes(
                        FileManagerItem(
                            key = "i:$nid",
                            kind = ManagedItemKind.IMAGE,
                            name = img.name,
                            sourceId = item.sourceId,
                            sourceType = item.sourceType,
                            nativeId = nid,
                            parentFolderId = img.parentFolderId,
                            mimeType = img.mimeType,
                            sizeBytes = img.sizeBytes,
                            modifiedTime = img.modifiedTime,
                            customMediaUrl = img.customMediaUrl
                        )
                    ),
                    zos = zos
                )
            }
            listing.documents.forEach { doc ->
                val nid = doc.remotePathOrUrl ?: doc.id
                addFileBytesToZip(
                    entryPath = "$entryPath/${doc.name}",
                    bytes = readItemBytes(
                        FileManagerItem(
                            key = "d:$nid",
                            kind = ManagedItemKind.DOCUMENT,
                            name = doc.name,
                            sourceId = item.sourceId,
                            sourceType = item.sourceType,
                            nativeId = nid,
                            parentFolderId = doc.parentFolderId,
                            mimeType = doc.mimeType,
                            sizeBytes = doc.sizeBytes,
                            modifiedTime = doc.modifiedTime,
                            document = doc
                        )
                    ),
                    zos = zos
                )
            }
        } else {
            addFileBytesToZip(entryPath, readItemBytes(item), zos)
        }
    }

    private fun addFileBytesToZip(entryPath: String, bytes: ByteArray, zos: ZipOutputStream) {
        zos.putNextEntry(ZipEntry(entryPath))
        zos.write(bytes)
        zos.closeEntry()
    }

    private suspend fun ensureNestedFolder(
        destSourceId: String,
        destSourceType: MediaSourceType,
        relativePath: String,
        folderCache: MutableMap<String, String>
    ): String {
        if (relativePath.isBlank()) return folderCache[""]!!
        folderCache[relativePath]?.let { return it }
        val segments = relativePath.split('/').filter { it.isNotBlank() }
        var currentRel = ""
        var currentId = folderCache[""]!!
        for (segment in segments) {
            currentRel = if (currentRel.isEmpty()) segment else "$currentRel/$segment"
            currentId = folderCache.getOrPut(currentRel) {
                createFolderReturningId(destSourceId, destSourceType, currentId, segment)
            }
        }
        return currentId
    }

    private suspend fun deleteSingleItem(item: FileManagerItem) {
        when (item.sourceType) {
            MediaSourceType.LOCAL_DEVICE_STORAGE -> localClient.deleteItem(item.nativeId)
            MediaSourceType.INTERNAL_STORAGE, MediaSourceType.USB_STORAGE -> {
                usbClient.deleteDocument(item.nativeId)
            }
            MediaSourceType.GOOGLE_DRIVE -> driveRepository.deleteItem(item.nativeId)
            MediaSourceType.WEBDAV -> {
                val src = requireSource(item.sourceId)
                webDavClient.deleteItem(src, item.nativeId)
            }
            MediaSourceType.SMB_NAS -> {
                val src = requireSource(item.sourceId)
                smbNasClient.deleteItem(src, item.nativeId, item.isDirectory)
            }
            MediaSourceType.HTTP_SERVER, MediaSourceType.USB_DIRECT_DISK -> {
                throw IOException("Salt okunur kaynaktan silme yapılamaz.")
            }
        }
    }

    private suspend fun listChildren(item: FileManagerItem): FolderListingResult {
        return when (item.sourceType) {
            MediaSourceType.LOCAL_DEVICE_STORAGE -> {
                localClient.listDirectory(item.nativeId, SortOrder.NAME_ASC, showHidden = true)
            }
            MediaSourceType.INTERNAL_STORAGE, MediaSourceType.USB_STORAGE -> {
                val src = requireSource(item.sourceId)
                usbClient.listDirectory(src, item.nativeId, SortOrder.NAME_ASC)
            }
            MediaSourceType.GOOGLE_DRIVE -> {
                driveRepository.listFolderContents(item.nativeId, SortOrder.NAME_ASC)
            }
            MediaSourceType.WEBDAV, MediaSourceType.HTTP_SERVER -> {
                val src = requireSource(item.sourceId)
                webDavClient.listDirectory(src, item.nativeId, SortOrder.NAME_ASC)
            }
            MediaSourceType.SMB_NAS -> {
                val src = requireSource(item.sourceId)
                smbNasClient.listDirectory(src, item.nativeId, SortOrder.NAME_ASC)
            }
            MediaSourceType.USB_DIRECT_DISK -> {
                val src = requireSource(item.sourceId)
                directUsbClient.listDirectory(src, item.nativeId, SortOrder.NAME_ASC)
            }
        }
    }

    suspend fun readItemBytes(item: FileManagerItem): ByteArray = withContext(Dispatchers.IO) {
        when (item.sourceType) {
            MediaSourceType.LOCAL_DEVICE_STORAGE -> localClient.readBytes(item.nativeId)
            MediaSourceType.INTERNAL_STORAGE, MediaSourceType.USB_STORAGE -> {
                usbClient.readDocumentBytes(item.nativeId)
            }
            MediaSourceType.GOOGLE_DRIVE -> {
                val doc = item.document
                if (doc != null) driveRepository.downloadDocumentBytes(doc)
                else driveRepository.downloadFileBytes(item.nativeId)
            }
            MediaSourceType.WEBDAV, MediaSourceType.HTTP_SERVER -> {
                val src = requireSource(item.sourceId)
                webDavClient.downloadDocumentBytes(src, item.nativeId)
            }
            MediaSourceType.SMB_NAS -> {
                val src = requireSource(item.sourceId)
                smbNasClient.readDocumentBytes(src, item.nativeId)
            }
            MediaSourceType.USB_DIRECT_DISK -> {
                val src = requireSource(item.sourceId)
                directUsbClient.readDocumentBytes(src.id, item.nativeId)
            }
        }
    }

    private suspend fun writeNewFileToDestination(
        destSourceId: String,
        destSourceType: MediaSourceType,
        destFolderId: String,
        fileName: String,
        bytes: ByteArray,
        mimeType: String
    ) {
        when (destSourceType) {
            MediaSourceType.LOCAL_DEVICE_STORAGE -> {
                localClient.createDocument(destFolderId, fileName, bytes, mimeType)
            }
            MediaSourceType.INTERNAL_STORAGE, MediaSourceType.USB_STORAGE -> {
                val src = requireSource(destSourceId)
                usbClient.createDocument(src, destFolderId, fileName, mimeType, bytes)
            }
            MediaSourceType.GOOGLE_DRIVE -> {
                driveRepository.createDocument(destFolderId, fileName, bytes, mimeType)
            }
            MediaSourceType.WEBDAV -> {
                val src = requireSource(destSourceId)
                webDavClient.createDocument(src, destFolderId, fileName, bytes, mimeType)
            }
            MediaSourceType.SMB_NAS -> {
                val src = requireSource(destSourceId)
                smbNasClient.createDocument(src, destFolderId, fileName, bytes, mimeType)
            }
            MediaSourceType.HTTP_SERVER, MediaSourceType.USB_DIRECT_DISK -> {
                throw IOException("Salt okunur kaynağa yazılamaz.")
            }
        }
    }

    private suspend fun createFolderReturningId(
        destSourceId: String,
        destSourceType: MediaSourceType,
        destFolderId: String,
        folderName: String
    ): String {
        return when (destSourceType) {
            MediaSourceType.LOCAL_DEVICE_STORAGE -> {
                localClient.createFolder(destFolderId, folderName).absolutePath
            }
            MediaSourceType.INTERNAL_STORAGE, MediaSourceType.USB_STORAGE -> {
                val src = requireSource(destSourceId)
                usbClient.createFolderReturningUri(src, destFolderId, folderName)
            }
            MediaSourceType.GOOGLE_DRIVE -> {
                driveRepository.createFolderReturningId(destFolderId, folderName)
            }
            MediaSourceType.WEBDAV -> {
                val src = requireSource(destSourceId)
                webDavClient.createFolderReturningUrl(src, destFolderId, folderName)
            }
            MediaSourceType.SMB_NAS -> {
                val src = requireSource(destSourceId)
                smbNasClient.createFolderReturningPath(src, destFolderId, folderName)
            }
            MediaSourceType.HTTP_SERVER, MediaSourceType.USB_DIRECT_DISK -> {
                throw IOException("Salt okunur kaynakta klasör oluşturulamaz.")
            }
        }
    }

    private fun requireSource(sourceId: String): MediaSourceConfig {
        return sourceResolver(sourceId)
            ?: throw IOException("Depolama kaynağı bulunamadı.")
    }

    private fun isWritable(type: MediaSourceType): Boolean {
        return type != MediaSourceType.HTTP_SERVER && type != MediaSourceType.USB_DIRECT_DISK
    }

    private fun guardNotIntoSelf(
        item: FileManagerItem,
        destSourceId: String,
        destFolderId: String
    ) {
        if (!item.isDirectory || item.sourceId != destSourceId) return
        val srcId = item.nativeId.trimEnd('/', '\\')
        val dstId = destFolderId.trimEnd('/', '\\')
        if (srcId == dstId ||
            dstId.startsWith("$srcId/") ||
            dstId.startsWith("$srcId\\")
        ) {
            throw IOException("'${item.name}' klasörü kendi içine taşınamaz veya kopyalanamaz.")
        }
    }

    private fun buildCopyFileName(name: String, isDirectory: Boolean): String {
        if (isDirectory || !name.contains('.')) return "$name (Kopya)"
        val base = name.substringBeforeLast('.')
        val ext = name.substringAfterLast('.')
        return "$base (Kopya).$ext"
    }
}
