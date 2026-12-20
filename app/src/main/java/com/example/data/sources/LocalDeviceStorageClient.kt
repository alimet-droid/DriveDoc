package com.example.data.sources

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.storage.StorageManager
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.documentfile.provider.DocumentFile
import com.example.BuildConfig
import com.example.data.model.DriveDocument
import com.example.data.model.DriveFolder
import com.example.data.model.DriveImage
import com.example.data.model.DriveSubtitle
import com.example.data.model.DriveVideo
import com.example.data.model.LocalStorageStats
import com.example.data.model.MediaFileClassifier
import com.example.data.model.MediaSourceConfig
import com.example.data.model.MountedStorageVolume
import com.example.data.model.SortOrder
import com.example.data.repository.FolderCoverMedia
import com.example.data.repository.FolderListingResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Direct in-app local internal storage & mounted removable USB/SD volume file manager client.
 *
 * When Android 11+ All Files Access (`Environment.isExternalStorageManager()`) is granted,
 * directly opens and manages real device Internal Storage (`/storage/emulated/0`) AND
 * mounted removable USB drives (`/storage/<UUID>`) inside the app without invoking Android's
 * system file picker. Falls back gracefully to app-scoped external storage before permission
 * is granted so the app remains immediately usable on first launch.
 */
class LocalDeviceStorageClient(
    private val context: Context
) {
    private val appScopedDir: File by lazy {
        val dir = context.getExternalFilesDir(null) ?: File(context.filesDir, "storage")
        if (!dir.exists()) {
            dir.mkdirs()
        }
        seedDefaultFoldersIfEmpty(dir)
        dir
    }

    fun hasAllFilesAccess(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching { Environment.isExternalStorageManager() }.getOrDefault(false)
        } else {
            val ext = runCatching { Environment.getExternalStorageDirectory() }.getOrNull()
            ext != null && ext.exists() && ext.canRead()
        }
    }

    fun isShowingDeviceRoot(): Boolean {
        if (!hasAllFilesAccess()) return false
        val ext = runCatching { Environment.getExternalStorageDirectory() }.getOrNull() ?: return false
        return ext.exists() && ext.isDirectory && ext.canRead()
    }

    val rootDir: File
        get() {
            if (isShowingDeviceRoot()) {
                return Environment.getExternalStorageDirectory()
            }
            return appScopedDir
        }

    val rootPath: String
        get() = rootDir.absolutePath

    private fun seedDefaultFoldersIfEmpty(root: File) {
        val existing = root.listFiles()
        if (existing != null && existing.isEmpty()) {
            listOf("Belgeler", "İndirilenler", "Medya").forEach { name ->
                runCatching { File(root, name).mkdirs() }
            }
        }
    }

    /**
     * Lists all mounted removable USB OTG flash drives and SD cards accessible directly via
     * filesystem paths (API 30+ `StorageVolume.directory`) when All Files Access is granted.
     */
    fun listMountedRemovableVolumes(): List<MountedStorageVolume> {
        if (!hasAllFilesAccess()) return emptyList()
        val results = mutableListOf<MountedStorageVolume>()
        val seenPaths = mutableSetOf<String>()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val sm = context.getSystemService(Context.STORAGE_SERVICE) as? StorageManager
            sm?.storageVolumes.orEmpty().forEach { vol ->
                if (!vol.isPrimary && vol.isRemovable) {
                    val dir = runCatching { vol.directory }.getOrNull()
                    if (dir != null && dir.exists() && dir.isDirectory && dir.canRead()) {
                        val canon = runCatching { dir.canonicalPath }.getOrElse { dir.absolutePath }
                        if (seenPaths.add(canon)) {
                            val (total, free, used) = readStatFs(dir)
                            val label = runCatching { vol.getDescription(context) }.getOrNull()
                                ?.takeIf { it.isNotBlank() }
                                ?: dir.name.ifBlank { "USB Bellek" }
                            results.add(
                                MountedStorageVolume(
                                    id = "mounted_usb_${MediaFileClassifier.safeStableId("vol", canon)}",
                                    name = label,
                                    rootPath = canon,
                                    totalBytes = total,
                                    freeBytes = free,
                                    usedBytes = used,
                                    isRemovable = true
                                )
                            )
                        }
                    }
                }
            }
        }
        return results
    }

    fun getStorageStats(targetPath: String? = null): LocalStorageStats {
        val dir = when {
            !targetPath.isNullOrBlank() -> File(targetPath).takeIf { it.exists() } ?: rootDir
            else -> rootDir
        }
        val (total, free, used) = readStatFs(dir)
        return LocalStorageStats(
            totalBytes = total,
            freeBytes = free,
            usedBytes = used,
            workspacePath = rootPath,
            hasAllFilesAccess = hasAllFilesAccess(),
            isShowingDeviceRoot = isShowingDeviceRoot()
        )
    }

    private fun readStatFs(dir: File): Triple<Long, Long, Long> {
        return runCatching {
            val stat = StatFs(dir.path)
            val total = stat.totalBytes
            val free = stat.availableBytes
            val used = (total - free).coerceAtLeast(0L)
            Triple(total, free, used)
        }.getOrElse {
            Triple(0L, 0L, 0L)
        }
    }

    private fun allowedRootCanonicalPaths(): List<String> {
        val roots = mutableListOf<String>()
        runCatching { appScopedDir.canonicalPath }.getOrNull()?.let { roots.add(it) }
        if (hasAllFilesAccess()) {
            runCatching { Environment.getExternalStorageDirectory().canonicalPath }
                .getOrNull()?.let { roots.add(it) }
            listMountedRemovableVolumes().forEach { vol ->
                roots.add(vol.rootPath)
            }
        }
        return roots.distinct()
    }

    fun resolveSafeDir(path: String): File {
        val target = if (path.isBlank()) rootDir.canonicalFile else File(path).canonicalFile
        val allowed = allowedRootCanonicalPaths()
        val permitted = allowed.any { root ->
            target.path == root || target.path.startsWith(root + File.separator)
        }
        if (!permitted) {
            throw IOException("Geçersiz veya izin verilmeyen klasör yolu.")
        }
        return target
    }

    fun resolveQuickSubfolder(subfolderName: String): File? {
        val base = rootDir
        val candidate = File(base, subfolderName)
        if (candidate.exists() && candidate.isDirectory) return candidate
        // Also check common Turkish / English equivalents inside app-scoped workspace
        val alt = when (subfolderName) {
            "Download" -> File(base, "İndirilenler")
            "Documents" -> File(base, "Belgeler")
            "Movies", "DCIM", "Pictures" -> File(base, "Medya")
            else -> null
        }
        if (alt != null && alt.exists() && alt.isDirectory) return alt
        // If All Files Access is granted and standard folder doesn't exist yet, create it
        if (isShowingDeviceRoot()) {
            runCatching { candidate.mkdirs() }
            if (candidate.exists() && candidate.isDirectory) return candidate
        }
        return null
    }

    fun getContentUriForFile(file: File): Uri {
        return FileProvider.getUriForFile(
            context,
            "${BuildConfig.APPLICATION_ID}.fileprovider",
            file
        )
    }

    suspend fun listDirectory(
        directoryPath: String,
        sortOrder: SortOrder,
        showHidden: Boolean = false,
        sourceId: String = MediaSourceConfig.LOCAL_DEVICE_ID
    ): FolderListingResult = withContext(Dispatchers.IO) {
        val dir = resolveSafeDir(directoryPath)
        if (!dir.exists() || !dir.isDirectory) {
            throw IOException("Klasör bulunamadı: ${dir.name}")
        }

        val entries = dir.listFiles().orEmpty()
        val folders = mutableListOf<DriveFolder>()
        val videos = mutableListOf<DriveVideo>()
        val images = mutableListOf<DriveImage>()
        val documents = mutableListOf<DriveDocument>()

        entries.forEach { file ->
            val name = file.name
            if (!showHidden && name.startsWith(".")) return@forEach
            val isoDate = formatTimestamp(file.lastModified())
            val absPath = file.absolutePath

            if (file.isDirectory) {
                val isVault = File(file, VAULT_MANIFEST_FILE_NAME).isFile
                folders.add(
                    DriveFolder(
                        id = absPath,
                        name = name,
                        modifiedTime = isoDate,
                        isEncryptedVault = isVault
                    )
                )
            } else {
                val size = file.length().coerceAtLeast(0L)
                val ext = MediaFileClassifier.extensionOf(name).ifBlank { null }
                val mime = MediaFileClassifier.guessMimeType(name, "application/octet-stream")
                val fileUri = Uri.fromFile(file).toString()

                when {
                    MediaFileClassifier.isVideo(name, mime) -> {
                        videos.add(
                            DriveVideo(
                                id = MediaFileClassifier.safeStableId("loc", absPath),
                                name = name,
                                mimeType = MediaFileClassifier.guessMimeType(name, "video/mp4"),
                                sizeBytes = size,
                                modifiedTime = isoDate,
                                driveThumbnailLink = null,
                                hasDriveThumbnail = false,
                                width = null,
                                height = null,
                                durationMillis = null,
                                fileExtension = ext,
                                parentFolderId = dir.absolutePath,
                                customStreamUrl = fileUri,
                                sourceId = sourceId,
                                nativeId = absPath
                            )
                        )
                    }
                    MediaFileClassifier.isImage(name, mime) -> {
                        images.add(
                            DriveImage(
                                id = MediaFileClassifier.safeStableId("loc", absPath),
                                name = name,
                                mimeType = MediaFileClassifier.guessMimeType(name, "image/jpeg"),
                                sizeBytes = size,
                                modifiedTime = isoDate,
                                driveThumbnailLink = null,
                                hasDriveThumbnail = false,
                                width = null,
                                height = null,
                                fileExtension = ext,
                                customMediaUrl = fileUri,
                                sourceId = sourceId,
                                nativeId = absPath,
                                parentFolderId = dir.absolutePath
                            )
                        )
                    }
                    else -> {
                        documents.add(
                            DriveDocument(
                                id = absPath,
                                name = name,
                                mimeType = mime,
                                sizeBytes = size,
                                modifiedTime = isoDate,
                                fileExtension = ext,
                                kind = MediaFileClassifier.classifyDocumentKind(name, mime),
                                parentFolderId = dir.absolutePath,
                                sourceId = sourceId,
                                remotePathOrUrl = absPath,
                                isReadOnlySource = false
                            )
                        )
                    }
                }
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

    /**
     * Performs a fast recursive search across subfolders inside a local or mounted USB directory
     * (skips encrypted vault internals and limits depth/results so large storage stays snappy).
     */
    suspend fun searchRecursive(
        directoryPath: String,
        query: String,
        sortOrder: SortOrder,
        showHidden: Boolean = false,
        sourceId: String = MediaSourceConfig.LOCAL_DEVICE_ID,
        maxResults: Int = 200
    ): FolderListingResult = withContext(Dispatchers.IO) {
        val root = resolveSafeDir(directoryPath)
        val needle = query.trim().lowercase(Locale.getDefault())
        if (needle.isBlank()) {
            return@withContext listDirectory(directoryPath, sortOrder, showHidden, sourceId)
        }

        val folders = mutableListOf<DriveFolder>()
        val videos = mutableListOf<DriveVideo>()
        val images = mutableListOf<DriveImage>()
        val documents = mutableListOf<DriveDocument>()
        var totalFound = 0

        val queue = ArrayDeque<Pair<File, Int>>()
        queue.add(root to 0)

        while (queue.isNotEmpty() && totalFound < maxResults) {
            val (current, depth) = queue.removeFirst()
            if (depth > 8) continue
            val children = current.listFiles() ?: continue
            for (file in children) {
                if (totalFound >= maxResults) break
                val name = file.name
                if (!showHidden && name.startsWith(".")) continue
                val isVault = file.isDirectory && File(file, VAULT_MANIFEST_FILE_NAME).isFile

                if (name.lowercase(Locale.getDefault()).contains(needle)) {
                    val isoDate = formatTimestamp(file.lastModified())
                    val absPath = file.absolutePath
                    if (file.isDirectory) {
                        folders.add(DriveFolder(absPath, name, isoDate, isEncryptedVault = isVault))
                    } else {
                        val size = file.length().coerceAtLeast(0L)
                        val ext = MediaFileClassifier.extensionOf(name).ifBlank { null }
                        val mime = MediaFileClassifier.guessMimeType(name, "application/octet-stream")
                        val fileUri = Uri.fromFile(file).toString()
                        when {
                            MediaFileClassifier.isVideo(name, mime) -> videos.add(
                                DriveVideo(
                                    id = MediaFileClassifier.safeStableId("loc", absPath),
                                    name = name,
                                    mimeType = MediaFileClassifier.guessMimeType(name, "video/mp4"),
                                    sizeBytes = size,
                                    modifiedTime = isoDate,
                                    driveThumbnailLink = null,
                                    hasDriveThumbnail = false,
                                    width = null,
                                    height = null,
                                    durationMillis = null,
                                    fileExtension = ext,
                                    parentFolderId = current.absolutePath,
                                    customStreamUrl = fileUri,
                                    sourceId = sourceId,
                                    nativeId = absPath
                                )
                            )
                            MediaFileClassifier.isImage(name, mime) -> images.add(
                                DriveImage(
                                    id = MediaFileClassifier.safeStableId("loc", absPath),
                                    name = name,
                                    mimeType = MediaFileClassifier.guessMimeType(name, "image/jpeg"),
                                    sizeBytes = size,
                                    modifiedTime = isoDate,
                                    driveThumbnailLink = null,
                                    hasDriveThumbnail = false,
                                    width = null,
                                    height = null,
                                    fileExtension = ext,
                                    customMediaUrl = fileUri,
                                    sourceId = sourceId,
                                    nativeId = absPath,
                                    parentFolderId = current.absolutePath
                                )
                            )
                            else -> documents.add(
                                DriveDocument(
                                    id = absPath,
                                    name = name,
                                    mimeType = mime,
                                    sizeBytes = size,
                                    modifiedTime = isoDate,
                                    fileExtension = ext,
                                    kind = MediaFileClassifier.classifyDocumentKind(name, mime),
                                    parentFolderId = current.absolutePath,
                                    sourceId = sourceId,
                                    remotePathOrUrl = absPath,
                                    isReadOnlySource = false
                                )
                            )
                        }
                    }
                    totalFound++
                }

                // Do not descend into encrypted vaults (filenames inside are encrypted) or Android/data
                if (file.isDirectory && !isVault && name != "Android") {
                    queue.add(file to (depth + 1))
                }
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

    suspend fun createFolder(parentPath: String, folderName: String): File = withContext(Dispatchers.IO) {
        val cleanName = sanitizeName(folderName)
        val parent = resolveSafeDir(parentPath)
        val target = resolveUniqueTarget(parent, cleanName)
        if (!target.mkdirs()) {
            throw IOException("Klasör oluşturulamadı: $cleanName")
        }
        target
    }

    suspend fun createDocument(
        parentPath: String,
        fileName: String,
        bytes: ByteArray,
        mimeType: String,
        sourceId: String = MediaSourceConfig.LOCAL_DEVICE_ID
    ): DriveDocument = withContext(Dispatchers.IO) {
        val cleanName = sanitizeName(fileName)
        val parent = resolveSafeDir(parentPath)
        val target = resolveUniqueTarget(parent, cleanName)
        target.writeBytes(bytes)
        val ext = MediaFileClassifier.extensionOf(target.name).ifBlank { null }
        DriveDocument(
            id = target.absolutePath,
            name = target.name,
            mimeType = mimeType,
            sizeBytes = bytes.size.toLong(),
            modifiedTime = formatTimestamp(target.lastModified()),
            fileExtension = ext,
            kind = MediaFileClassifier.classifyDocumentKind(target.name, mimeType),
            parentFolderId = parent.absolutePath,
            sourceId = sourceId,
            remotePathOrUrl = target.absolutePath,
            isReadOnlySource = false
        )
    }

    suspend fun readBytes(filePath: String): ByteArray = withContext(Dispatchers.IO) {
        val file = resolveSafeDir(filePath)
        if (!file.exists() || !file.isFile) {
            throw IOException("Dosya bulunamadı.")
        }
        file.readBytes()
    }

    suspend fun writeBytes(filePath: String, bytes: ByteArray): Unit = withContext(Dispatchers.IO) {
        val file = resolveSafeDir(filePath)
        file.parentFile?.mkdirs()
        file.writeBytes(bytes)
    }

    suspend fun renameItem(itemPath: String, newName: String): File = withContext(Dispatchers.IO) {
        val cleanName = sanitizeName(newName)
        val source = resolveSafeDir(itemPath)
        val parent = source.parentFile ?: throw IOException("Üst klasör bulunamadı.")
        val dest = File(parent, cleanName)
        if (dest.exists() && dest.canonicalPath != source.canonicalPath) {
            throw IOException("'$cleanName' adında bir öğe zaten var.")
        }
        if (!source.renameTo(dest)) {
            throw IOException("Yeniden adlandırılamadı: ${source.name}")
        }
        dest
    }

    suspend fun deleteItem(itemPath: String): Unit = withContext(Dispatchers.IO) {
        val target = resolveSafeDir(itemPath)
        val allowedRoots = allowedRootCanonicalPaths()
        if (target.canonicalPath in allowedRoots) {
            throw IOException("Kök depolama klasörü silinemez.")
        }
        if (!target.deleteRecursively()) {
            throw IOException("Silinemedi: ${target.name}")
        }
    }

    suspend fun copyLocal(sourcePath: String, destDirPath: String): File = withContext(Dispatchers.IO) {
        val src = resolveSafeDir(sourcePath)
        val destDir = resolveSafeDir(destDirPath)
        if (!destDir.isDirectory) throw IOException("Hedef klasör bulunamadı.")
        if (src.isDirectory && isDescendantOrSame(src, destDir)) {
            throw IOException("Bir klasör kendi içine kopyalanamaz.")
        }
        val destFile = resolveUniqueTarget(destDir, src.name)
        copyRecursive(src, destFile)
        destFile
    }

    suspend fun moveLocal(sourcePath: String, destDirPath: String): File = withContext(Dispatchers.IO) {
        val src = resolveSafeDir(sourcePath)
        val destDir = resolveSafeDir(destDirPath)
        if (!destDir.isDirectory) throw IOException("Hedef klasör bulunamadı.")
        if (src.parentFile?.canonicalPath == destDir.canonicalPath) {
            return@withContext src
        }
        if (src.isDirectory && isDescendantOrSame(src, destDir)) {
            throw IOException("Bir klasör kendi içine taşınamaz.")
        }
        val destFile = resolveUniqueTarget(destDir, src.name)
        if (src.renameTo(destFile)) {
            return@withContext destFile
        }
        copyRecursive(src, destFile)
        if (!src.deleteRecursively()) {
            throw IOException("Kopyalandı ancak kaynak silinemedi: ${src.name}")
        }
        destFile
    }

    suspend fun duplicateLocal(sourcePath: String): File = withContext(Dispatchers.IO) {
        val src = resolveSafeDir(sourcePath)
        val parent = src.parentFile ?: throw IOException("Üst klasör bulunamadı.")
        val destFile = resolveUniqueTarget(parent, src.name)
        copyRecursive(src, destFile)
        destFile
    }

    suspend fun compressToZip(
        sourcePaths: List<String>,
        destDirPath: String,
        zipName: String
    ): File = withContext(Dispatchers.IO) {
        val destDir = resolveSafeDir(destDirPath)
        val cleanZipName = sanitizeName(
            if (zipName.lowercase().endsWith(".zip")) zipName else "$zipName.zip"
        )
        val zipFile = resolveUniqueTarget(destDir, cleanZipName)
        val resolvedSources = sourcePaths.map { resolveSafeDir(it) }

        ZipOutputStream(BufferedOutputStream(FileOutputStream(zipFile))).use { zos ->
            resolvedSources.forEach { src ->
                if (src.exists()) {
                    addFileToZip(zos, src, src.name)
                }
            }
        }
        zipFile
    }

    suspend fun extractZip(zipPath: String, destDirPath: String): File = withContext(Dispatchers.IO) {
        val zipFile = resolveSafeDir(zipPath)
        val parentDir = resolveSafeDir(destDirPath)
        val baseName = zipFile.nameWithoutExtension.ifBlank { "Arsiv" }
        val extractRoot = resolveUniqueTarget(parentDir, baseName)
        extractRoot.mkdirs()
        val extractRootCanonical = extractRoot.canonicalFile

        ZipInputStream(BufferedInputStream(FileInputStream(zipFile))).use { zis ->
            val buffer = ByteArray(16 * 1024)
            var entry: ZipEntry? = zis.nextEntry
            while (entry != null) {
                val outFile = File(extractRootCanonical, entry.name).canonicalFile
                if (!outFile.path.startsWith(extractRootCanonical.path + File.separator) &&
                    outFile.path != extractRootCanonical.path
                ) {
                    throw IOException("Güvenli olmayan ZIP yolu engellendi: ${entry.name}")
                }
                if (entry.isDirectory) {
                    outFile.mkdirs()
                } else {
                    outFile.parentFile?.mkdirs()
                    FileOutputStream(outFile).use { fos ->
                        var count: Int
                        while (zis.read(buffer).also { count = it } != -1) {
                            fos.write(buffer, 0, count)
                        }
                    }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
        extractRoot
    }

    suspend fun importUrisToDirectory(
        uris: List<Uri>,
        destDirPath: String
    ): Int = withContext(Dispatchers.IO) {
        val destDir = resolveSafeDir(destDirPath)
        var imported = 0
        uris.forEach { uri ->
            val doc = DocumentFile.fromSingleUri(context, uri)
            val rawName = doc?.name?.takeIf { it.isNotBlank() }
                ?: uri.lastPathSegment?.substringAfterLast('/')
                ?: "ice_aktarilan_${System.currentTimeMillis()}"
            val target = resolveUniqueTarget(destDir, sanitizeName(rawName))
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(target).use { output ->
                    input.copyTo(output, bufferSize = 32 * 1024)
                }
                imported++
            }
        }
        imported
    }

    suspend fun computeFolderStats(folderPath: String): Triple<Int, Int, Long> = withContext(Dispatchers.IO) {
        val dir = resolveSafeDir(folderPath)
        var files = 0
        var folders = 0
        var totalSize = 0L
        dir.walkTopDown().drop(1).forEach { entry ->
            if (entry.isDirectory) {
                folders++
            } else {
                files++
                totalSize += entry.length().coerceAtLeast(0L)
            }
        }
        Triple(files, folders, totalSize)
    }

    suspend fun computeSha256(filePath: String): String? = withContext(Dispatchers.IO) {
        runCatching {
            val file = resolveSafeDir(filePath)
            if (!file.isFile || file.length() > 150L * 1024L * 1024L) return@runCatching null
            val md = MessageDigest.getInstance("SHA-256")
            FileInputStream(file).use { fis ->
                val buf = ByteArray(32 * 1024)
                var read: Int
                while (fis.read(buf).also { read = it } != -1) {
                    md.update(buf, 0, read)
                }
            }
            md.digest().joinToString("") { "%02x".format(it) }
        }.getOrNull()
    }

    fun getPermissionsLabel(filePath: String): String? {
        return runCatching {
            val f = resolveSafeDir(filePath)
            val r = if (f.canRead()) "r" else "-"
            val w = if (f.canWrite()) "w" else "-"
            val x = if (f.canExecute()) "x" else "-"
            "$r$w$x (${if (f.canWrite()) "Okuma / Yazma" else "Salt Okunur"})"
        }.getOrNull()
    }

    suspend fun peekFirstMedia(folderPath: String): FolderCoverMedia? = withContext(Dispatchers.IO) {
        runCatching {
            val dir = resolveSafeDir(folderPath)
            if (File(dir, VAULT_MANIFEST_FILE_NAME).isFile) return@withContext null
            val listing = listDirectory(folderPath, SortOrder.MODIFIED_DESC, showHidden = false)
            listing.videos.firstOrNull()?.let { return@withContext FolderCoverMedia.Video(it) }
            listing.images.firstOrNull()?.let { return@withContext FolderCoverMedia.Image(it) }
            null
        }.getOrNull()
    }

    suspend fun listSubtitlesForVideo(video: DriveVideo): List<DriveSubtitle> = withContext(Dispatchers.IO) {
        val parentPath = video.parentFolderId ?: return@withContext emptyList()
        val baseVideoName = video.name.substringBeforeLast('.').lowercase()
        runCatching {
            val parent = resolveSafeDir(parentPath)
            parent.listFiles().orEmpty()
                .filter { it.isFile && MediaFileClassifier.isSubtitle(it.name) }
                .map { file ->
                    DriveSubtitle(
                        id = MediaFileClassifier.safeStableId("locsub", file.absolutePath),
                        name = file.name,
                        extension = MediaFileClassifier.extensionOf(file.name),
                        customMediaUrl = Uri.fromFile(file).toString()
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
        }.getOrDefault(emptyList())
    }

    private fun copyRecursive(src: File, dest: File) {
        if (src.isDirectory) {
            if (!dest.exists() && !dest.mkdirs()) {
                throw IOException("Klasör oluşturulamadı: ${dest.name}")
            }
            src.listFiles().orEmpty().forEach { child ->
                copyRecursive(child, File(dest, child.name))
            }
        } else {
            dest.parentFile?.mkdirs()
            FileInputStream(src).use { input ->
                FileOutputStream(dest).use { output ->
                    input.copyTo(output, bufferSize = 64 * 1024)
                }
            }
        }
    }

    private fun addFileToZip(zos: ZipOutputStream, file: File, entryPath: String) {
        if (file.isDirectory) {
            val dirEntry = if (entryPath.endsWith("/")) entryPath else "$entryPath/"
            zos.putNextEntry(ZipEntry(dirEntry))
            zos.closeEntry()
            file.listFiles().orEmpty().forEach { child ->
                addFileToZip(zos, child, "$dirEntry${child.name}")
            }
        } else {
            zos.putNextEntry(ZipEntry(entryPath))
            BufferedInputStream(FileInputStream(file)).use { bis ->
                val buffer = ByteArray(16 * 1024)
                var count: Int
                while (bis.read(buffer).also { count = it } != -1) {
                    zos.write(buffer, 0, count)
                }
            }
            zos.closeEntry()
        }
    }

    private fun isDescendantOrSame(ancestor: File, candidate: File): Boolean {
        val a = ancestor.canonicalPath
        val c = candidate.canonicalPath
        return c == a || c.startsWith(a + File.separator)
    }

    fun resolveUniqueTarget(parent: File, desiredName: String): File {
        var candidate = File(parent, desiredName)
        if (!candidate.exists()) return candidate
        val dotIdx = desiredName.lastIndexOf('.')
        val base = if (dotIdx > 0) desiredName.substring(0, dotIdx) else desiredName
        val ext = if (dotIdx > 0) desiredName.substring(dotIdx) else ""
        var counter = 1
        while (candidate.exists()) {
            candidate = File(parent, "$base ($counter)$ext")
            counter++
        }
        return candidate
    }

    private fun sanitizeName(raw: String): String {
        val cleaned = raw.trim().replace(Regex("[/\\\\:*?\"<>|]"), "_")
        if (cleaned.isBlank() || cleaned == "." || cleaned == "..") {
            throw IOException("Geçersiz dosya veya klasör adı.")
        }
        return cleaned
    }

    private fun formatTimestamp(epochMs: Long): String? {
        if (epochMs <= 0L) return null
        val fmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        return fmt.format(Date(epochMs))
    }

    companion object {
        const val VAULT_MANIFEST_FILE_NAME = ".ddvault.json"

        fun buildAllFilesAccessSettingsIntent(context: Context): Intent {
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                Intent(
                    Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                    Uri.parse("package:${context.packageName}")
                )
            } else {
                Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:${context.packageName}")
                )
            }
        }
    }
}
