package com.example.data.sources

import android.net.Uri
import com.example.BuildConfig
import com.example.data.model.DriveDocument
import com.example.data.model.DriveFolder
import com.example.data.model.DriveImage
import com.example.data.model.DriveSubtitle
import com.example.data.model.DriveVideo
import com.example.data.model.MediaFileClassifier
import com.example.data.model.MediaSourceConfig
import com.example.data.model.MediaSourceType
import com.example.data.model.SortOrder
import com.example.data.repository.FolderCoverMedia
import com.example.data.repository.FolderListingResult
import com.hierynomus.msdtyp.AccessMask
import com.hierynomus.msfscc.FileAttributes
import com.hierynomus.mssmb2.SMB2CreateDisposition
import com.hierynomus.mssmb2.SMB2ShareAccess
import com.hierynomus.smbj.SMBClient
import com.hierynomus.smbj.SmbConfig
import com.hierynomus.smbj.auth.AuthenticationContext
import com.hierynomus.smbj.connection.Connection
import com.hierynomus.smbj.session.Session
import com.hierynomus.smbj.share.DiskShare
import com.hierynomus.smbj.share.File as SmbFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.IOException
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.EnumSet
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

data class SmbStreamEntry(
    val source: MediaSourceConfig,
    val remotePath: String,
    val displayName: String,
    val mimeType: String,
    val sizeBytes: Long
)

/**
 * Process-local registry exposing SMB/NAS files as native seekable `content://` URIs via
 * [com.example.data.network.DriveVideoContentProvider] so ExoPlayer, Coil, MediaMetadataRetriever,
 * and third-party video players stream directly from SMB2/SMB3 NAS servers with instant seeking.
 */
object SmbMediaRegistry {
    private val entries = ConcurrentHashMap<String, SmbStreamEntry>()
    private val sourcesById = ConcurrentHashMap<String, MediaSourceConfig>()

    val authority: String
        get() = "${BuildConfig.APPLICATION_ID}.videoprovider"

    fun syncSources(sources: List<MediaSourceConfig>) {
        sourcesById.clear()
        sources.filter { it.type == MediaSourceType.SMB_NAS }.forEach { src ->
            sourcesById[src.id] = src
        }
    }

    fun registerFile(
        source: MediaSourceConfig,
        remotePath: String,
        displayName: String,
        mimeType: String,
        sizeBytes: Long
    ): Uri {
        val token = MediaFileClassifier.safeStableId("smb", "${source.id}|$remotePath")
        entries[token] = SmbStreamEntry(
            source = source,
            remotePath = remotePath,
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
            .authority(authority)
            .appendPath("smb")
            .appendPath(token)
            .appendPath(safeName)
            .build()
    }

    fun resolve(uri: Uri): SmbStreamEntry? {
        val segments = uri.pathSegments
        if (segments.size < 2 || segments[0] != "smb") return null
        val token = segments[1]
        val entry = entries[token] ?: return null
        val freshSource = sourcesById[entry.source.id]
        return if (freshSource != null) entry.copy(source = freshSource) else entry
    }

    fun clear() {
        entries.clear()
    }
}

/**
 * Active random-access SMB file handle kept open while a ProxyFileDescriptor reads or seeks.
 */
class OpenSmbFileHandle(
    private val client: SMBClient,
    private val connection: Connection,
    private val session: Session,
    private val share: DiskShare,
    val file: SmbFile,
    val sizeBytes: Long
) : Closeable {
    override fun close() {
        runCatching { file.close() }
        runCatching { share.close() }
        runCatching { session.close() }
        runCatching { connection.close() }
        runCatching { client.close() }
    }
}

/**
 * Real SMB2/SMB3 NAS client using SMBJ (`com.hierynomus:smbj`).
 * Supports Synology, QNAP, TrueNAS, Windows shared folders, and Samba servers.
 */
class SmbNasClient {

    private fun buildClient(): SMBClient {
        val config = SmbConfig.builder()
            .withTimeout(20, TimeUnit.SECONDS)
            .withSoTimeout(25, TimeUnit.SECONDS)
            .withMultiProtocolNegotiate(true)
            .build()
        return SMBClient(config)
    }

    private fun buildAuth(source: MediaSourceConfig): AuthenticationContext {
        return if (source.username.isBlank()) {
            AuthenticationContext.guest()
        } else {
            AuthenticationContext(
                source.username.trim(),
                source.password.toCharArray(),
                source.domain.trim()
            )
        }
    }

    suspend fun testConnection(source: MediaSourceConfig): Result<String> = withContext(Dispatchers.IO) {
        try {
            if (source.host.isBlank()) {
                return@withContext Result.failure(IllegalArgumentException("Sunucu IP veya adresi girin."))
            }
            if (source.shareName.isBlank()) {
                return@withContext Result.failure(IllegalArgumentException("Paylaşım klasörü adını girin (örn: Media)."))
            }
            val listing = listDirectory(source, "", SortOrder.NAME_ASC)
            val total = listing.folders.size + listing.videos.size + listing.images.size + listing.documents.size
            Result.success("SMB/NAS bağlantısı başarılı ($total öğe bulundu)")
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun listDirectory(
        source: MediaSourceConfig,
        relativePath: String,
        sortOrder: SortOrder
    ): FolderListingResult = withContext(Dispatchers.IO) {
        val normalizedDir = relativePath.trim().trim('\\', '/').replace('/', '\\')
        val shareName = source.shareName.trim().trim('\\', '/')
        if (source.host.isBlank() || shareName.isBlank()) {
            throw IOException("SMB sunucu adresi veya paylaşım adı eksik.")
        }

        val client = buildClient()
        try {
            val port = if (source.port > 0) source.port else 445
            client.connect(source.host.trim(), port).use { connection ->
                val session = connection.authenticate(buildAuth(source))
                session.use { authSession ->
                    val share = authSession.connectShare(shareName) as? DiskShare
                        ?: throw IOException("'$shareName' paylaşımı bir disk klasörü değil.")
                    share.use { diskShare ->
                        val rawItems = diskShare.list(normalizedDir)
                        val folders = mutableListOf<DriveFolder>()
                        val videos = mutableListOf<DriveVideo>()
                        val images = mutableListOf<DriveImage>()
                        val documents = mutableListOf<DriveDocument>()

                        rawItems.forEach { info ->
                            val name = info.fileName
                            if (name.isNullOrBlank() || name == "." || name == "..") return@forEach
                            val childPath = if (normalizedDir.isEmpty()) name else "$normalizedDir\\$name"
                            val isDir = (info.fileAttributes and FileAttributes.FILE_ATTRIBUTE_DIRECTORY.value) != 0L
                            val isoDate = formatFileTime(info.lastWriteTime?.toEpochMillis())

                            if (isDir) {
                                folders.add(
                                    DriveFolder(
                                        id = childPath,
                                        name = name,
                                        modifiedTime = isoDate
                                    )
                                )
                            } else if (MediaFileClassifier.isVideo(name)) {
                                val size = info.endOfFile.coerceAtLeast(0L)
                                val mime = MediaFileClassifier.guessMimeType(name, "video/mp4")
                                val uri = SmbMediaRegistry.registerFile(
                                    source = source,
                                    remotePath = childPath,
                                    displayName = name,
                                    mimeType = mime,
                                    sizeBytes = size
                                )
                                videos.add(
                                    DriveVideo(
                                        id = MediaFileClassifier.safeStableId("smb", "${source.id}|$childPath"),
                                        name = name,
                                        mimeType = mime,
                                        sizeBytes = size,
                                        modifiedTime = isoDate,
                                        driveThumbnailLink = null,
                                        hasDriveThumbnail = false,
                                        width = null,
                                        height = null,
                                        durationMillis = null,
                                        fileExtension = MediaFileClassifier.extensionOf(name).ifBlank { null },
                                        parentFolderId = normalizedDir,
                                        customStreamUrl = uri.toString(),
                                        sourceId = source.id,
                                        nativeId = childPath
                                    )
                                )
                            } else if (MediaFileClassifier.isImage(name)) {
                                val size = info.endOfFile.coerceAtLeast(0L)
                                val mime = MediaFileClassifier.guessMimeType(name, "image/jpeg")
                                val uri = SmbMediaRegistry.registerFile(
                                    source = source,
                                    remotePath = childPath,
                                    displayName = name,
                                    mimeType = mime,
                                    sizeBytes = size
                                )
                                images.add(
                                    DriveImage(
                                        id = MediaFileClassifier.safeStableId("smb", "${source.id}|$childPath"),
                                        name = name,
                                        mimeType = mime,
                                        sizeBytes = size,
                                        modifiedTime = isoDate,
                                        driveThumbnailLink = null,
                                        hasDriveThumbnail = false,
                                        width = null,
                                        height = null,
                                        fileExtension = MediaFileClassifier.extensionOf(name).ifBlank { null },
                                        customMediaUrl = uri.toString(),
                                        sourceId = source.id,
                                        parentFolderId = normalizedDir,
                                        nativeId = childPath
                                    )
                                )
                            } else {
                                val size = info.endOfFile.coerceAtLeast(0L)
                                val mime = MediaFileClassifier.guessMimeType(name, "application/octet-stream")
                                documents.add(
                                    DriveDocument(
                                        id = childPath,
                                        name = name,
                                        mimeType = mime,
                                        sizeBytes = size,
                                        modifiedTime = isoDate,
                                        fileExtension = MediaFileClassifier.extensionOf(name).ifBlank { null },
                                        kind = MediaFileClassifier.classifyDocumentKind(name, mime),
                                        parentFolderId = normalizedDir,
                                        sourceId = source.id,
                                        remotePathOrUrl = childPath,
                                        isReadOnlySource = false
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
                }
            }
        } finally {
            runCatching { client.close() }
        }
    }

    suspend fun readDocumentBytes(
        source: MediaSourceConfig,
        remotePath: String
    ): ByteArray = withContext(Dispatchers.IO) {
        val entry = SmbStreamEntry(
            source = source,
            remotePath = remotePath,
            displayName = remotePath.substringAfterLast('\\'),
            mimeType = "application/octet-stream",
            sizeBytes = 0L
        )
        readWholeFileBytes(entry) ?: throw IOException("SMB dosyası okunamadı.")
    }

    suspend fun writeDocumentBytes(
        source: MediaSourceConfig,
        remotePath: String,
        bytes: ByteArray
    ): Unit = withContext(Dispatchers.IO) {
        val client = buildClient()
        try {
            val port = if (source.port > 0) source.port else 445
            client.connect(source.host.trim(), port).use { connection ->
                connection.authenticate(buildAuth(source)).use { authSession ->
                    val share = authSession.connectShare(source.shareName.trim()) as? DiskShare
                        ?: throw IOException("SMB paylaşımı açılamadı.")
                    share.use { diskShare ->
                        diskShare.openFile(
                            remotePath,
                            EnumSet.of(AccessMask.GENERIC_WRITE, AccessMask.GENERIC_READ),
                            null,
                            SMB2ShareAccess.ALL,
                            SMB2CreateDisposition.FILE_OVERWRITE_IF,
                            null
                        ).use { smbFile ->
                            smbFile.outputStream.use { os ->
                                os.write(bytes)
                                os.flush()
                            }
                        }
                    }
                }
            }
        } finally {
            runCatching { client.close() }
        }
    }

    suspend fun createDocument(
        source: MediaSourceConfig,
        parentDir: String,
        fileName: String,
        bytes: ByteArray,
        mimeType: String
    ): DriveDocument = withContext(Dispatchers.IO) {
        val normalizedDir = parentDir.trim().trim('\\', '/').replace('/', '\\')
        val childPath = if (normalizedDir.isEmpty()) fileName else "$normalizedDir\\$fileName"
        writeDocumentBytes(source, childPath, bytes)
        DriveDocument(
            id = childPath,
            name = fileName,
            mimeType = mimeType,
            sizeBytes = bytes.size.toLong(),
            modifiedTime = formatFileTime(System.currentTimeMillis()),
            fileExtension = MediaFileClassifier.extensionOf(fileName).ifBlank { null },
            kind = MediaFileClassifier.classifyDocumentKind(fileName, mimeType),
            parentFolderId = normalizedDir,
            sourceId = source.id,
            remotePathOrUrl = childPath,
            isReadOnlySource = false
        )
    }

    suspend fun createFolder(
        source: MediaSourceConfig,
        parentDir: String,
        folderName: String
    ) {
        createFolderReturningPath(source, parentDir, folderName)
    }

    suspend fun createFolderReturningPath(
        source: MediaSourceConfig,
        parentDir: String,
        folderName: String
    ): String = withContext(Dispatchers.IO) {
        val normalizedDir = parentDir.trim().trim('\\', '/').replace('/', '\\')
        val childPath = if (normalizedDir.isEmpty()) folderName else "$normalizedDir\\$folderName"
        val client = buildClient()
        try {
            val port = if (source.port > 0) source.port else 445
            client.connect(source.host.trim(), port).use { connection ->
                connection.authenticate(buildAuth(source)).use { authSession ->
                    val share = authSession.connectShare(source.shareName.trim()) as? DiskShare
                        ?: throw IOException("SMB paylaşımı açılamadı.")
                    share.use { diskShare ->
                        if (!diskShare.folderExists(childPath)) {
                            diskShare.mkdir(childPath)
                        }
                    }
                }
            }
            childPath
        } finally {
            runCatching { client.close() }
        }
    }

    suspend fun moveItem(
        source: MediaSourceConfig,
        fromPath: String,
        destDir: String,
        newName: String
    ): Unit = withContext(Dispatchers.IO) {
        val normalizedDir = destDir.trim().trim('\\', '/').replace('/', '\\')
        val targetPath = if (normalizedDir.isEmpty()) newName else "$normalizedDir\\$newName"
        val client = buildClient()
        try {
            val port = if (source.port > 0) source.port else 445
            client.connect(source.host.trim(), port).use { connection ->
                connection.authenticate(buildAuth(source)).use { authSession ->
                    val share = authSession.connectShare(source.shareName.trim()) as? DiskShare
                        ?: throw IOException("SMB paylaşımı açılamadı.")
                    share.use { diskShare ->
                        diskShare.open(
                            fromPath,
                            EnumSet.of(AccessMask.DELETE, AccessMask.GENERIC_WRITE),
                            null,
                            SMB2ShareAccess.ALL,
                            SMB2CreateDisposition.FILE_OPEN,
                            null
                        ).use { entry ->
                            entry.rename(targetPath, false)
                        }
                    }
                }
            }
        } finally {
            runCatching { client.close() }
        }
    }

    suspend fun renameItem(
        source: MediaSourceConfig,
        remotePath: String,
        newName: String
    ): Unit = withContext(Dispatchers.IO) {
        val parent = if (remotePath.contains('\\')) remotePath.substringBeforeLast('\\') else ""
        val targetPath = if (parent.isEmpty()) newName else "$parent\\$newName"
        val client = buildClient()
        try {
            val port = if (source.port > 0) source.port else 445
            client.connect(source.host.trim(), port).use { connection ->
                connection.authenticate(buildAuth(source)).use { authSession ->
                    val share = authSession.connectShare(source.shareName.trim()) as? DiskShare
                        ?: throw IOException("SMB paylaşımı açılamadı.")
                    share.use { diskShare ->
                        diskShare.open(
                            remotePath,
                            EnumSet.of(AccessMask.DELETE, AccessMask.GENERIC_WRITE),
                            null,
                            SMB2ShareAccess.ALL,
                            SMB2CreateDisposition.FILE_OPEN,
                            null
                        ).use { entry ->
                            entry.rename(targetPath, false)
                        }
                    }
                }
            }
        } finally {
            runCatching { client.close() }
        }
    }

    suspend fun deleteItem(
        source: MediaSourceConfig,
        remotePath: String,
        isDirectory: Boolean
    ): Unit = withContext(Dispatchers.IO) {
        val client = buildClient()
        try {
            val port = if (source.port > 0) source.port else 445
            client.connect(source.host.trim(), port).use { connection ->
                connection.authenticate(buildAuth(source)).use { authSession ->
                    val share = authSession.connectShare(source.shareName.trim()) as? DiskShare
                        ?: throw IOException("SMB paylaşımı açılamadı.")
                    share.use { diskShare ->
                        if (isDirectory) {
                            diskShare.rmdir(remotePath, true)
                        } else {
                            diskShare.rm(remotePath)
                        }
                    }
                }
            }
        } finally {
            runCatching { client.close() }
        }
    }

    suspend fun peekFirstMedia(
        source: MediaSourceConfig,
        relativePath: String
    ): FolderCoverMedia? = withContext(Dispatchers.IO) {
        try {
            val listing = listDirectory(source, relativePath, SortOrder.MODIFIED_DESC)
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
        val parentDir = video.parentFolderId ?: return@withContext emptyList()
        val baseVideoName = video.name.substringBeforeLast('.').lowercase()
        val client = buildClient()
        try {
            val port = if (source.port > 0) source.port else 445
            client.connect(source.host.trim(), port).use { connection ->
                val session = connection.authenticate(buildAuth(source))
                session.use { authSession ->
                    val share = authSession.connectShare(source.shareName.trim()) as? DiskShare
                        ?: return@withContext emptyList()
                    share.use { diskShare ->
                        diskShare.list(parentDir)
                            .filter { info ->
                                val name = info.fileName
                                val isDir = (info.fileAttributes and FileAttributes.FILE_ATTRIBUTE_DIRECTORY.value) != 0L
                                !isDir && !name.isNullOrBlank() && MediaFileClassifier.isSubtitle(name)
                            }
                            .map { info ->
                                val name = info.fileName
                                val childPath = if (parentDir.isEmpty()) name else "$parentDir\\$name"
                                val uri = SmbMediaRegistry.registerFile(
                                    source = source,
                                    remotePath = childPath,
                                    displayName = name,
                                    mimeType = "text/plain",
                                    sizeBytes = info.endOfFile.coerceAtLeast(0L)
                                )
                                DriveSubtitle(
                                    id = MediaFileClassifier.safeStableId("smbsub", "${source.id}|$childPath"),
                                    name = name,
                                    extension = MediaFileClassifier.extensionOf(name),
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
                    }
                }
            }
        } catch (_: Exception) {
            emptyList()
        } finally {
            runCatching { client.close() }
        }
    }

    fun openRandomAccessHandle(entry: SmbStreamEntry): OpenSmbFileHandle {
        val source = entry.source
        val client = buildClient()
        var connection: Connection? = null
        var session: Session? = null
        var share: DiskShare? = null
        var file: SmbFile? = null
        try {
            val port = if (source.port > 0) source.port else 445
            connection = client.connect(source.host.trim(), port)
            session = connection.authenticate(buildAuth(source))
            share = session.connectShare(source.shareName.trim()) as? DiskShare
                ?: throw IOException("SMB paylaşımı açılamadı: ${source.shareName}")
            file = share.openFile(
                entry.remotePath,
                EnumSet.of(AccessMask.GENERIC_READ),
                null,
                SMB2ShareAccess.ALL,
                SMB2CreateDisposition.FILE_OPEN,
                null
            )
            val resolvedSize = if (entry.sizeBytes > 0L) {
                entry.sizeBytes
            } else {
                file.fileInformation.standardInformation.endOfFile
            }
            return OpenSmbFileHandle(
                client = client,
                connection = connection,
                session = session,
                share = share,
                file = file,
                sizeBytes = resolvedSize
            )
        } catch (e: Exception) {
            runCatching { file?.close() }
            runCatching { share?.close() }
            runCatching { session?.close() }
            runCatching { connection?.close() }
            runCatching { client.close() }
            throw IOException("SMB dosyası açılamadı: ${e.message}", e)
        }
    }

    fun readWholeFileBytes(entry: SmbStreamEntry, maxBytes: Int = 25 * 1024 * 1024): ByteArray? {
        return try {
            openRandomAccessHandle(entry).use { handle ->
                val out = ByteArrayOutputStream()
                val buf = ByteArray(64 * 1024)
                var offset = 0L
                while (offset < handle.sizeBytes && out.size() < maxBytes) {
                    val read = handle.file.read(buf, offset)
                    if (read <= 0) break
                    out.write(buf, 0, read)
                    offset += read
                }
                out.toByteArray()
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun formatFileTime(epochMs: Long?): String? {
        if (epochMs == null || epochMs <= 0L) return null
        val fmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        return fmt.format(Date(epochMs))
    }
}
