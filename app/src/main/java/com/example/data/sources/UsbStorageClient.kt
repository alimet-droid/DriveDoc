package com.example.data.sources

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.storage.StorageVolume
import android.provider.DocumentsContract
import androidx.documentfile.provider.DocumentFile
import com.example.data.model.DriveDocument
import com.example.data.model.DriveFolder
import com.example.data.model.DriveImage
import com.example.data.model.DriveSubtitle
import com.example.data.model.DriveVideo
import com.example.data.model.MediaFileClassifier
import com.example.data.model.MediaSourceConfig
import com.example.data.model.SortOrder
import com.example.data.repository.FolderCoverMedia
import com.example.data.repository.FolderListingResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Zero-permission Storage Access Framework (SAF) client for USB OTG flash drives, external SSDs,
 * SD cards, local folders, and third-party Android SAF DocumentsProviders granted via the Native
 * Android File Manager (`ACTION_OPEN_DOCUMENT_TREE` + `takePersistableUriPermission`).
 */
class UsbStorageClient(
    private val context: Context
) {
    /**
     * Checks whether the app currently holds a persisted read URI grant from Android's
     * Native File Manager for the given SAF tree URI.
     */
    fun hasPersistedReadPermission(treeUriString: String): Boolean {
        if (treeUriString.isBlank()) return false
        val target = Uri.parse(treeUriString)
        val persisted = context.contentResolver.persistedUriPermissions.any { perm ->
            perm.uri == target && perm.isReadPermission
        }
        if (!persisted) return false
        return runCatching {
            val doc = DocumentFile.fromTreeUri(context, target)
            doc != null && doc.exists() && doc.canRead()
        }.getOrDefault(false)
    }

    /**
     * Persists the read permission granted by the user through Android's Native File Manager.
     */
    fun persistTreeReadPermission(treeUri: Uri, intentFlags: Int = Intent.FLAG_GRANT_READ_URI_PERMISSION): Boolean {
        val rwFlags = intentFlags and (Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        val takeFlags = if (rwFlags != 0) rwFlags else Intent.FLAG_GRANT_READ_URI_PERMISSION
        return runCatching {
            context.contentResolver.takePersistableUriPermission(treeUri, takeFlags)
            true
        }.getOrElse {
            runCatching {
                context.contentResolver.takePersistableUriPermission(treeUri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                true
            }.getOrDefault(false)
        }
    }

    /**
     * Releases a previously persisted SAF tree permission when a user removes a USB source.
     */
    fun releasePersistedPermission(treeUriString: String) {
        if (treeUriString.isBlank()) return
        runCatching {
            val uri = Uri.parse(treeUriString)
            context.contentResolver.releasePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        }
    }

    /**
     * Lists a root SAF tree OR any nested subfolder inside that tree using `DocumentsContract`
     * directly (fast single-cursor query and fixes nested subfolder traversal on all SAF providers).
     */
    suspend fun listDirectory(
        source: MediaSourceConfig,
        folderUriString: String,
        sortOrder: SortOrder
    ): FolderListingResult = withContext(Dispatchers.IO) {
        val rootTreeUri = Uri.parse(source.treeUri)
        val targetUri = Uri.parse(folderUriString.ifBlank { source.treeUri })

        val parentDocumentId = resolveDocumentId(rootTreeUri, targetUri)
            ?: throw IOException("USB veya klasör erişim izni bulunamadı. Lütfen Native Dosya Yöneticisi ile tekrar izin verin.")

        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(
            rootTreeUri,
            parentDocumentId
        )

        val folders = mutableListOf<DriveFolder>()
        val videos = mutableListOf<DriveVideo>()
        val images = mutableListOf<DriveImage>()
        val documents = mutableListOf<DriveDocument>()

        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED
        )

        val queried = runCatching {
            context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                val sizeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
                val modIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)

                while (cursor.moveToNext()) {
                    val docId = if (idIdx >= 0) cursor.getString(idIdx) else null
                    val name = if (nameIdx >= 0) cursor.getString(nameIdx) else null
                    if (docId.isNullOrBlank() || name.isNullOrBlank()) continue
                    if (name.startsWith("._")) continue // Skip macOS AppleDouble hidden metadata files

                    val mime = if (mimeIdx >= 0) cursor.getString(mimeIdx) else null
                    val size = if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) cursor.getLong(sizeIdx).coerceAtLeast(0L) else 0L
                    val lastModified = if (modIdx >= 0 && !cursor.isNull(modIdx)) cursor.getLong(modIdx) else 0L
                    val childUri = DocumentsContract.buildDocumentUriUsingTree(rootTreeUri, docId)
                    val childUriStr = childUri.toString()
                    val isoDate = formatTimestamp(lastModified)

                    if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                        folders.add(
                            DriveFolder(
                                id = childUriStr,
                                name = name,
                                modifiedTime = isoDate
                            )
                        )
                    } else if (MediaFileClassifier.isVideo(name, mime)) {
                        videos.add(
                            DriveVideo(
                                id = MediaFileClassifier.safeStableId("usb", "${source.id}|$childUriStr"),
                                name = name,
                                mimeType = mime?.takeIf { it.startsWith("video/", true) }
                                    ?: MediaFileClassifier.guessMimeType(name, "video/mp4"),
                                sizeBytes = size,
                                modifiedTime = isoDate,
                                driveThumbnailLink = null,
                                hasDriveThumbnail = false,
                                width = null,
                                height = null,
                                durationMillis = null,
                                fileExtension = MediaFileClassifier.extensionOf(name).ifBlank { null },
                                parentFolderId = targetUri.toString(),
                                customStreamUrl = childUriStr,
                                sourceId = source.id,
                                nativeId = childUriStr
                            )
                        )
                    } else if (MediaFileClassifier.isImage(name, mime)) {
                        images.add(
                            DriveImage(
                                id = MediaFileClassifier.safeStableId("usb", "${source.id}|$childUriStr"),
                                name = name,
                                mimeType = mime?.takeIf { it.startsWith("image/", true) }
                                    ?: MediaFileClassifier.guessMimeType(name, "image/jpeg"),
                                sizeBytes = size,
                                modifiedTime = isoDate,
                                driveThumbnailLink = null,
                                hasDriveThumbnail = false,
                                width = null,
                                height = null,
                                fileExtension = MediaFileClassifier.extensionOf(name).ifBlank { null },
                                customMediaUrl = childUriStr,
                                sourceId = source.id,
                                nativeId = childUriStr,
                                parentFolderId = targetUri.toString()
                            )
                        )
                    } else {
                        val resolvedMime = mime?.takeIf { it.isNotBlank() }
                            ?: MediaFileClassifier.guessMimeType(name, "application/octet-stream")
                        documents.add(
                            DriveDocument(
                                id = childUriStr,
                                name = name,
                                mimeType = resolvedMime,
                                sizeBytes = size,
                                modifiedTime = isoDate,
                                fileExtension = MediaFileClassifier.extensionOf(name).ifBlank { null },
                                kind = MediaFileClassifier.classifyDocumentKind(name, resolvedMime),
                                parentFolderId = targetUri.toString(),
                                sourceId = source.id,
                                remotePathOrUrl = childUriStr,
                                isReadOnlySource = false
                            )
                        )
                    }
                }
                true
            } ?: false
        }.getOrElse { err ->
            throw IOException(
                "Klasör bağlantısı kesilmiş veya okuma izni geçersiz. (${err.localizedMessage ?: "Erişim reddedildi"})",
                err
            )
        }

        if (!queried) {
            throw IOException("Klasör içeriği okunamadı. Lütfen Dahili Depolama klasör iznini yenileyin.")
        }

        FolderListingResult(
            folders = WebDavHttpClient.sortFolders(folders, sortOrder),
            videos = WebDavHttpClient.sortVideos(videos, sortOrder),
            images = WebDavHttpClient.sortImages(images, sortOrder),
            documents = WebDavHttpClient.sortDocuments(documents, sortOrder),
            nextPageToken = null
        )
    }

    suspend fun readDocumentBytes(uriString: String): ByteArray = withContext(Dispatchers.IO) {
        val uri = Uri.parse(uriString)
        context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: throw IOException("Dosya okunamadı.")
    }

    suspend fun writeDocumentBytes(uriString: String, bytes: ByteArray): Unit = withContext(Dispatchers.IO) {
        val uri = Uri.parse(uriString)
        val out = context.contentResolver.openOutputStream(uri, "wt")
            ?: context.contentResolver.openOutputStream(uri, "w")
            ?: throw IOException("Bu klasörde yazma izni yok. Klasörü yeniden ekleyip izin verebilir veya 'Farklı Kaydet' kullanabilirsiniz.")
        out.use { it.write(bytes) }
    }

    suspend fun createDocument(
        source: MediaSourceConfig,
        parentUriString: String,
        fileName: String,
        mimeType: String,
        bytes: ByteArray
    ): DriveDocument = withContext(Dispatchers.IO) {
        val rootTreeUri = Uri.parse(source.treeUri)
        val parentUri = Uri.parse(parentUriString.ifBlank { source.treeUri })
        val parentDocId = resolveDocumentId(rootTreeUri, parentUri)
            ?: throw IOException("Hedef klasör bulunamadı.")
        val parentDocUri = DocumentsContract.buildDocumentUriUsingTree(rootTreeUri, parentDocId)
        val createdUri = DocumentsContract.createDocument(
            context.contentResolver,
            parentDocUri,
            mimeType,
            fileName
        ) ?: throw IOException("Yeni dosya oluşturulamadı (yazma izni gerekebilir).")
        if (bytes.isNotEmpty()) {
            writeDocumentBytes(createdUri.toString(), bytes)
        }
        DriveDocument(
            id = createdUri.toString(),
            name = fileName,
            mimeType = mimeType,
            sizeBytes = bytes.size.toLong(),
            modifiedTime = formatTimestamp(System.currentTimeMillis()),
            fileExtension = MediaFileClassifier.extensionOf(fileName).ifBlank { null },
            kind = MediaFileClassifier.classifyDocumentKind(fileName, mimeType),
            parentFolderId = parentUri.toString(),
            sourceId = source.id,
            remotePathOrUrl = createdUri.toString(),
            isReadOnlySource = false
        )
    }

    suspend fun createFolder(
        source: MediaSourceConfig,
        parentUriString: String,
        folderName: String
    ): Unit {
        createFolderReturningUri(source, parentUriString, folderName)
    }

    suspend fun createFolderReturningUri(
        source: MediaSourceConfig,
        parentUriString: String,
        folderName: String
    ): String = withContext(Dispatchers.IO) {
        val rootTreeUri = Uri.parse(source.treeUri)
        val parentUri = Uri.parse(parentUriString.ifBlank { source.treeUri })
        val parentDocId = resolveDocumentId(rootTreeUri, parentUri)
            ?: throw IOException("Hedef klasör bulunamadı.")
        val parentDocUri = DocumentsContract.buildDocumentUriUsingTree(rootTreeUri, parentDocId)
        val created = DocumentsContract.createDocument(
            context.contentResolver,
            parentDocUri,
            DocumentsContract.Document.MIME_TYPE_DIR,
            folderName
        ) ?: throw IOException("Yeni klasör oluşturulamadı.")
        created.toString()
    }

    suspend fun renameDocument(uriString: String, newName: String): Unit = withContext(Dispatchers.IO) {
        val uri = Uri.parse(uriString)
        DocumentsContract.renameDocument(context.contentResolver, uri, newName)
            ?: throw IOException("Dosya yeniden adlandırılamadı.")
    }

    suspend fun deleteDocument(uriString: String): Unit = withContext(Dispatchers.IO) {
        val uri = Uri.parse(uriString)
        if (!DocumentsContract.deleteDocument(context.contentResolver, uri)) {
            throw IOException("Dosya silinemedi.")
        }
    }

    suspend fun tryNativeMoveWithinSameTree(
        source: MediaSourceConfig,
        sourceDocUriStr: String,
        sourceParentUriStr: String?,
        targetParentUriStr: String
    ): Boolean = withContext(Dispatchers.IO) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N || sourceParentUriStr.isNullOrBlank()) {
            return@withContext false
        }
        val rootTreeUri = Uri.parse(source.treeUri)
        val srcParentId = resolveDocumentId(rootTreeUri, Uri.parse(sourceParentUriStr)) ?: return@withContext false
        val dstParentId = resolveDocumentId(rootTreeUri, Uri.parse(targetParentUriStr.ifBlank { source.treeUri }))
            ?: return@withContext false
        if (srcParentId == dstParentId) return@withContext true
        val srcParentDocUri = DocumentsContract.buildDocumentUriUsingTree(rootTreeUri, srcParentId)
        val dstParentDocUri = DocumentsContract.buildDocumentUriUsingTree(rootTreeUri, dstParentId)
        runCatching {
            DocumentsContract.moveDocument(
                context.contentResolver,
                Uri.parse(sourceDocUriStr),
                srcParentDocUri,
                dstParentDocUri
            ) != null
        }.getOrDefault(false)
    }

    suspend fun importUrisToFolder(
        source: MediaSourceConfig,
        parentUriString: String,
        uris: List<Uri>
    ): Int = withContext(Dispatchers.IO) {
        var imported = 0
        uris.forEach { uri ->
            val doc = DocumentFile.fromSingleUri(context, uri)
            val name = doc?.name?.takeIf { it.isNotBlank() }
                ?: uri.lastPathSegment?.substringAfterLast('/')
                ?: "dosya_${System.currentTimeMillis()}"
            val mime = doc?.type ?: context.contentResolver.getType(uri)
                ?: MediaFileClassifier.guessMimeType(name, "application/octet-stream")
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: return@forEach
            createDocument(source, parentUriString, name, mime, bytes)
            imported++
        }
        imported
    }

    suspend fun peekFirstMedia(
        source: MediaSourceConfig,
        folderUriString: String
    ): FolderCoverMedia? = withContext(Dispatchers.IO) {
        try {
            val listing = listDirectory(source, folderUriString, SortOrder.MODIFIED_DESC)
            listing.videos.firstOrNull()?.let { return@withContext FolderCoverMedia.Video(it) }
            listing.images.firstOrNull()?.let { return@withContext FolderCoverMedia.Image(it) }
            null
        } catch (_: Exception) {
            null
        }
    }

    suspend fun listSubtitlesForVideo(
        source: MediaSourceConfig,
        video: DriveVideo
    ): List<DriveSubtitle> = withContext(Dispatchers.IO) {
        val parentUriStr = video.parentFolderId ?: return@withContext emptyList()
        val baseVideoName = video.name.substringBeforeLast('.').lowercase()
        try {
            val rootTreeUri = Uri.parse(source.treeUri)
            val parentDocId = resolveDocumentId(rootTreeUri, Uri.parse(parentUriStr))
                ?: return@withContext emptyList()
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(rootTreeUri, parentDocId)
            val projection = arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE
            )
            val found = mutableListOf<DriveSubtitle>()
            context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                while (cursor.moveToNext()) {
                    val docId = if (idIdx >= 0) cursor.getString(idIdx) else null
                    val name = if (nameIdx >= 0) cursor.getString(nameIdx) else null
                    val mime = if (mimeIdx >= 0) cursor.getString(mimeIdx) else null
                    if (docId.isNullOrBlank() || name.isNullOrBlank()) continue
                    if (mime == DocumentsContract.Document.MIME_TYPE_DIR) continue
                    if (MediaFileClassifier.isSubtitle(name)) {
                        val subUri = DocumentsContract.buildDocumentUriUsingTree(rootTreeUri, docId)
                        found.add(
                            DriveSubtitle(
                                id = MediaFileClassifier.safeStableId("usbsub", "${source.id}|$subUri"),
                                name = name,
                                extension = MediaFileClassifier.extensionOf(name),
                                customMediaUrl = subUri.toString()
                            )
                        )
                    }
                }
            }
            found.sortedByDescending { sub ->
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

    fun resolveTreeDisplayName(treeUri: Uri): String {
        val doc = DocumentFile.fromTreeUri(context, treeUri)
        val rawName = doc?.name?.takeIf { it.isNotBlank() }
        if (rawName != null) return rawName
        return treeUri.lastPathSegment?.substringAfterLast(':')?.substringAfterLast('/')
            ?.takeIf { it.isNotBlank() }
            ?: "USB Depolama"
    }

    /**
     * Resolves videos and images picked directly via Android's Native File Manager (`OpenMultipleDocuments`)
     * from USB OTG drives, SD cards, or device storage.
     */
    fun resolvePickedMedia(uris: List<Uri>): Pair<List<DriveVideo>, List<DriveImage>> {
        val videos = mutableListOf<DriveVideo>()
        val images = mutableListOf<DriveImage>()
        uris.forEach { uri ->
            val doc = DocumentFile.fromSingleUri(context, uri)
            val name = doc?.name?.takeIf { it.isNotBlank() }
                ?: uri.lastPathSegment?.substringAfterLast('/')
                ?: "Medya"
            val mime = doc?.type ?: context.contentResolver.getType(uri)
            val size = doc?.length()?.coerceAtLeast(0L) ?: 0L
            val uriStr = uri.toString()
            when {
                MediaFileClassifier.isVideo(name, mime) -> {
                    videos.add(
                        DriveVideo(
                            id = MediaFileClassifier.safeStableId("native", uriStr),
                            name = name,
                            mimeType = mime?.takeIf { it.startsWith("video/", true) }
                                ?: MediaFileClassifier.guessMimeType(name, "video/mp4"),
                            sizeBytes = size,
                            modifiedTime = null,
                            driveThumbnailLink = null,
                            hasDriveThumbnail = false,
                            width = null,
                            height = null,
                            durationMillis = null,
                            fileExtension = MediaFileClassifier.extensionOf(name).ifBlank { null },
                            parentFolderId = null,
                            customStreamUrl = uriStr,
                            sourceId = "native_picker"
                        )
                    )
                }
                MediaFileClassifier.isImage(name, mime) -> {
                    images.add(
                        DriveImage(
                            id = MediaFileClassifier.safeStableId("native", uriStr),
                            name = name,
                            mimeType = mime?.takeIf { it.startsWith("image/", true) }
                                ?: MediaFileClassifier.guessMimeType(name, "image/jpeg"),
                            sizeBytes = size,
                            modifiedTime = null,
                            driveThumbnailLink = null,
                            hasDriveThumbnail = false,
                            width = null,
                            height = null,
                            fileExtension = MediaFileClassifier.extensionOf(name).ifBlank { null },
                            customMediaUrl = uriStr,
                            sourceId = "native_picker"
                        )
                    )
                }
            }
        }
        return videos to images
    }

    private fun resolveDocumentId(rootTreeUri: Uri, targetUri: Uri): String? {
        return runCatching {
            if (targetUri == rootTreeUri) {
                DocumentsContract.getTreeDocumentId(rootTreeUri)
            } else if (DocumentsContract.isDocumentUri(context, targetUri)) {
                DocumentsContract.getDocumentId(targetUri)
            } else {
                DocumentsContract.getTreeDocumentId(targetUri)
            }
        }.getOrNull()
    }

    private fun formatTimestamp(epochMs: Long): String? {
        if (epochMs <= 0L) return null
        val fmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        return fmt.format(Date(epochMs))
    }

    companion object {
        /**
         * Builds a zero-permission persistent-permission `ACTION_OPEN_DOCUMENT_TREE` intent
         * pre-targeted at the device's primary Internal Storage ("Dahili Depolama").
         */
        fun buildGrantInternalStorageTreeIntent(context: Context, initialUri: Uri? = null): Intent {
            val intent = if (initialUri == null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val sm = context.getSystemService(Context.STORAGE_SERVICE) as? android.os.storage.StorageManager
                runCatching { sm?.primaryStorageVolume?.createOpenDocumentTreeIntent() }.getOrNull()
                    ?: Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
            } else {
                Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        val target = initialUri ?: DocumentsContract.buildDocumentUri(
                            "com.android.externalstorage.documents",
                            "primary:"
                        )
                        putExtra(DocumentsContract.EXTRA_INITIAL_URI, target)
                    }
                }
            }
            return intent.apply {
                addFlags(
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or
                        Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
                        Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or
                        Intent.FLAG_GRANT_PREFIX_URI_PERMISSION
                )
            }
        }

        /**
         * Builds a zero-permission `ACTION_OPEN_DOCUMENT_TREE` intent pre-positioned at a well-known
         * primary Internal Storage folder such as `Download`, `Documents`, `Movies`, `DCIM`, `Pictures`, or `Music`.
         */
        fun buildGrantInternalSubfolderIntent(context: Context, subfolder: String): Intent {
            val initialUri = DocumentsContract.buildDocumentUri(
                "com.android.externalstorage.documents",
                "primary:$subfolder"
            )
            return buildGrantInternalStorageTreeIntent(context, initialUri)
        }
    }
}
