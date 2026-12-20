package com.example.data.sources

import com.github.junrar.Archive
import com.github.junrar.exception.UnsupportedRarV5Exception
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import net.lingala.zip4j.ZipFile
import net.lingala.zip4j.exception.ZipException
import net.lingala.zip4j.model.ZipParameters
import net.lingala.zip4j.model.enums.AesKeyStrength
import net.lingala.zip4j.model.enums.CompressionLevel
import net.lingala.zip4j.model.enums.CompressionMethod
import net.lingala.zip4j.model.enums.EncryptionMethod
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

enum class ArchiveFormat(val label: String) {
    ZIP("ZIP"),
    RAR("RAR"),
    TAR("TAR"),
    TAR_GZ("TAR.GZ"),
    GZIP("GZ")
}

enum class ArchiveCompressionLevel(val label: String, val zip4jLevel: CompressionLevel) {
    FAST("Hızlı", CompressionLevel.FAST),
    NORMAL("Normal", CompressionLevel.NORMAL),
    MAXIMUM("En Yüksek", CompressionLevel.MAXIMUM)
}

data class ArchiveEntryItem(
    val fullPath: String,
    val name: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val compressedSizeBytes: Long,
    val modifiedEpochMs: Long = 0L,
    val isEncrypted: Boolean = false
)

data class ArchiveInspectionResult(
    val archiveFile: File,
    val displayName: String,
    val format: ArchiveFormat,
    val entries: List<ArchiveEntryItem>,
    val isEncrypted: Boolean,
    val isModifiable: Boolean
) {
    val totalUncompressedBytes: Long
        get() = entries.filterNot { it.isDirectory }.sumOf { it.sizeBytes.coerceAtLeast(0L) }

    val fileCount: Int
        get() = entries.count { !it.isDirectory }
}

class ArchivePasswordRequiredException(message: String = "Bu arşiv şifre korumalı.") : IOException(message)

/**
 * Full-featured Archive Manager supporting:
 * - ZIP (inspect, extract all/selected, create with optional AES-256 password & compression level,
 *   add files, remove entries, and repack/re-close) via Zip4j
 * - RAR (inspect, extract all/selected, convert/repack to ZIP) via Junrar
 * - TAR / TAR.GZ / TGZ / GZ (inspect, extract all/selected, create TAR.GZ) via pure USTAR + GZIP
 *
 * All extraction paths enforce strict Zip-Slip canonical boundary checks.
 */
class ArchiveEngine {

    fun detectFormat(fileName: String): ArchiveFormat? {
        val lower = fileName.lowercase()
        return when {
            lower.endsWith(".zip") -> ArchiveFormat.ZIP
            lower.endsWith(".rar") -> ArchiveFormat.RAR
            lower.endsWith(".tar.gz") || lower.endsWith(".tgz") -> ArchiveFormat.TAR_GZ
            lower.endsWith(".tar") -> ArchiveFormat.TAR
            lower.endsWith(".gz") -> ArchiveFormat.GZIP
            else -> null
        }
    }

    suspend fun inspectArchive(
        archiveFile: File,
        displayName: String = archiveFile.name
    ): ArchiveInspectionResult = withContext(Dispatchers.IO) {
        if (!archiveFile.exists() || !archiveFile.isFile) {
            throw IOException("Arşiv dosyası bulunamadı.")
        }
        val format = detectFormat(displayName)
            ?: throw IOException("Desteklenmeyen arşiv biçimi: $displayName")

        when (format) {
            ArchiveFormat.ZIP -> inspectZip(archiveFile, displayName)
            ArchiveFormat.RAR -> inspectRar(archiveFile, displayName)
            ArchiveFormat.TAR -> inspectTar(archiveFile, displayName, gzipped = false)
            ArchiveFormat.TAR_GZ -> inspectTar(archiveFile, displayName, gzipped = true)
            ArchiveFormat.GZIP -> inspectGzip(archiveFile, displayName)
        }
    }

    suspend fun extractArchive(
        archiveFile: File,
        destDir: File,
        displayName: String = archiveFile.name,
        selectedPaths: Set<String>? = null,
        password: String? = null,
        createSubfolder: Boolean = true
    ): File = withContext(Dispatchers.IO) {
        val format = detectFormat(displayName)
            ?: throw IOException("Desteklenmeyen arşiv biçimi: $displayName")
        if (!destDir.exists()) destDir.mkdirs()

        val extractRoot = if (createSubfolder && selectedPaths == null) {
            val base = stripArchiveExtension(displayName).ifBlank { "Arsiv" }
            resolveUniqueTarget(destDir, base).also { it.mkdirs() }
        } else {
            destDir
        }

        when (format) {
            ArchiveFormat.ZIP -> extractZip(archiveFile, extractRoot, selectedPaths, password)
            ArchiveFormat.RAR -> extractRar(archiveFile, extractRoot, selectedPaths)
            ArchiveFormat.TAR -> extractTar(archiveFile, extractRoot, selectedPaths, gzipped = false)
            ArchiveFormat.TAR_GZ -> extractTar(archiveFile, extractRoot, selectedPaths, gzipped = true)
            ArchiveFormat.GZIP -> extractGzip(archiveFile, extractRoot, displayName)
        }
        extractRoot
    }

    suspend fun extractSingleEntryToFile(
        archiveFile: File,
        entryPath: String,
        targetDir: File,
        displayName: String = archiveFile.name,
        password: String? = null
    ): File = withContext(Dispatchers.IO) {
        val format = detectFormat(displayName)
            ?: throw IOException("Desteklenmeyen arşiv biçimi.")
        targetDir.mkdirs()
        val normalized = normalizeArchivePath(entryPath)
        val fileName = normalized.substringAfterLast('/').ifBlank { "dosya" }
        val outFile = safeResolveWithin(targetDir, fileName)

        when (format) {
            ArchiveFormat.ZIP -> {
                val zf = openZipFile(archiveFile, password)
                val header = zf.fileHeaders.firstOrNull {
                    normalizeArchivePath(it.fileName) == normalized
                } ?: throw IOException("Arşiv içi öğe bulunamadı.")
                try {
                    zf.getInputStream(header).use { input ->
                        FileOutputStream(outFile).use { output ->
                            input.copyTo(output, bufferSize = 32 * 1024)
                        }
                    }
                } catch (e: ZipException) {
                    if (e.type == ZipException.Type.WRONG_PASSWORD || e.message?.contains("password", true) == true) {
                        throw ArchivePasswordRequiredException("ZIP şifresi hatalı veya eksik.")
                    }
                    throw IOException(e.localizedMessage ?: "ZIP öğesi çıkarılamadı.", e)
                }
            }
            ArchiveFormat.RAR -> {
                try {
                    Archive(archiveFile).use { rar ->
                        val header = rar.fileHeaders.firstOrNull {
                            normalizeArchivePath(it.fileName) == normalized
                        } ?: throw IOException("RAR öğesi bulunamadı.")
                        if (header.isEncrypted) {
                            throw ArchivePasswordRequiredException("Şifreli RAR dosyaları önizlenemiyor.")
                        }
                        FileOutputStream(outFile).use { fos ->
                            rar.extractFile(header, fos)
                        }
                    }
                } catch (e: UnsupportedRarV5Exception) {
                    throw IOException("RAR5 biçimi desteklenmiyor (yalnızca klasik RAR4 desteklenir).", e)
                }
            }
            ArchiveFormat.TAR, ArchiveFormat.TAR_GZ -> {
                val tempRoot = File(targetDir, "tar_${System.currentTimeMillis()}").also { it.mkdirs() }
                try {
                    extractTar(archiveFile, tempRoot, setOf(normalized), gzipped = format == ArchiveFormat.TAR_GZ)
                    val extracted = safeResolveWithin(tempRoot, normalized)
                    if (!extracted.isFile) throw IOException("Öğe çıkarılamadı.")
                    extracted.copyTo(outFile, overwrite = true)
                } finally {
                    tempRoot.deleteRecursively()
                }
            }
            ArchiveFormat.GZIP -> {
                extractGzip(archiveFile, targetDir, displayName)
            }
        }
        outFile
    }

    suspend fun createZipArchive(
        sources: List<File>,
        destZipFile: File,
        password: String? = null,
        compressionLevel: ArchiveCompressionLevel = ArchiveCompressionLevel.NORMAL
    ): File = withContext(Dispatchers.IO) {
        destZipFile.parentFile?.mkdirs()
        if (destZipFile.exists()) destZipFile.delete()

        val zf = if (!password.isNullOrEmpty()) {
            ZipFile(destZipFile, password.toCharArray())
        } else {
            ZipFile(destZipFile)
        }

        val params = buildZipParameters(password, compressionLevel)
        sources.forEach { src ->
            if (!src.exists()) return@forEach
            if (src.isDirectory) {
                zf.addFolder(src, ZipParameters(params))
            } else {
                zf.addFile(src, ZipParameters(params))
            }
        }
        destZipFile
    }

    suspend fun createTarGzArchive(
        sources: List<File>,
        destTarGzFile: File
    ): File = withContext(Dispatchers.IO) {
        destTarGzFile.parentFile?.mkdirs()
        GZIPOutputStream(BufferedOutputStream(FileOutputStream(destTarGzFile))).use { gzos ->
            sources.forEach { src ->
                if (src.exists()) {
                    writeTarEntryRecursive(gzos, src, src.name)
                }
            }
            // Two 512-byte zero blocks mark TAR end-of-archive
            gzos.write(ByteArray(1024))
        }
        destTarGzFile
    }

    suspend fun addFilesToZip(
        zipFile: File,
        filesToAdd: List<File>,
        targetDirInZip: String = "",
        password: String? = null,
        compressionLevel: ArchiveCompressionLevel = ArchiveCompressionLevel.NORMAL
    ): Unit = withContext(Dispatchers.IO) {
        val zf = openZipFile(zipFile, password)
        val cleanRoot = normalizeArchivePath(targetDirInZip).trim('/')
        filesToAdd.forEach { src ->
            if (!src.exists()) return@forEach
            val params = buildZipParameters(password, compressionLevel)
            if (cleanRoot.isNotEmpty()) {
                params.rootFolderNameInZip = cleanRoot
            }
            if (src.isDirectory) {
                zf.addFolder(src, params)
            } else {
                zf.addFile(src, params)
            }
        }
    }

    suspend fun removeEntriesFromZip(
        zipFile: File,
        entryPaths: List<String>
    ): Unit = withContext(Dispatchers.IO) {
        val zf = ZipFile(zipFile)
        val targets = entryPaths.map { normalizeArchivePath(it) }.toSet()
        val headersToDelete = zf.fileHeaders.filter { header ->
            val hPath = normalizeArchivePath(header.fileName)
            targets.any { t ->
                hPath == t || hPath.startsWith("${t.trimEnd('/')}/")
            }
        }.map { it.fileName }
        if (headersToDelete.isNotEmpty()) {
            zf.removeFiles(headersToDelete)
        }
    }

    /**
     * Extracts any supported archive (ZIP / RAR / TAR / TAR.GZ) into a temporary directory and
     * repacks ("Tekrar Kapat / Yeniden Paketle") it into a fresh ZIP archive with optional new
     * password and compression level.
     */
    suspend fun repackArchiveToZip(
        sourceArchive: File,
        destZipFile: File,
        displayName: String = sourceArchive.name,
        sourcePassword: String? = null,
        newPassword: String? = null,
        compressionLevel: ArchiveCompressionLevel = ArchiveCompressionLevel.NORMAL
    ): File = withContext(Dispatchers.IO) {
        val tempDir = File(
            destZipFile.parentFile ?: sourceArchive.parentFile ?: File("."),
            ".repack_${System.currentTimeMillis()}"
        )
        tempDir.mkdirs()
        try {
            extractArchive(
                archiveFile = sourceArchive,
                destDir = tempDir,
                displayName = displayName,
                selectedPaths = null,
                password = sourcePassword,
                createSubfolder = false
            )
            val topLevelChildren = tempDir.listFiles()?.toList().orEmpty()
            val stagingZip = File(tempDir.parentFile, ".repack_out_${System.currentTimeMillis()}.zip")
            try {
                createZipArchive(topLevelChildren, stagingZip, newPassword, compressionLevel)
                if (destZipFile.exists()) destZipFile.delete()
                if (!stagingZip.renameTo(destZipFile)) {
                    stagingZip.copyTo(destZipFile, overwrite = true)
                    stagingZip.delete()
                }
            } finally {
                if (stagingZip.exists()) stagingZip.delete()
            }
            destZipFile
        } finally {
            tempDir.deleteRecursively()
        }
    }

    // --- Internal ZIP Helpers ---

    private fun openZipFile(archiveFile: File, password: String?): ZipFile {
        return if (!password.isNullOrEmpty()) {
            ZipFile(archiveFile, password.toCharArray())
        } else {
            ZipFile(archiveFile)
        }
    }

    private fun buildZipParameters(
        password: String?,
        level: ArchiveCompressionLevel
    ): ZipParameters {
        return ZipParameters().apply {
            compressionMethod = CompressionMethod.DEFLATE
            compressionLevel = level.zip4jLevel
            if (!password.isNullOrEmpty()) {
                isEncryptFiles = true
                encryptionMethod = EncryptionMethod.AES
                aesKeyStrength = AesKeyStrength.KEY_STRENGTH_256
            }
        }
    }

    private fun inspectZip(archiveFile: File, displayName: String): ArchiveInspectionResult {
        val zf = ZipFile(archiveFile)
        if (!zf.isValidZipFile) {
            throw IOException("Geçersiz veya bozuk ZIP dosyası.")
        }
        val entries = zf.fileHeaders.mapNotNull { h ->
            val path = normalizeArchivePath(h.fileName)
            if (path.isBlank()) return@mapNotNull null
            ArchiveEntryItem(
                fullPath = path,
                name = path.trimEnd('/').substringAfterLast('/'),
                isDirectory = h.isDirectory || h.fileName.endsWith("/"),
                sizeBytes = h.uncompressedSize.coerceAtLeast(0L),
                compressedSizeBytes = h.compressedSize.coerceAtLeast(0L),
                modifiedEpochMs = h.lastModifiedTimeEpoch,
                isEncrypted = h.isEncrypted
            )
        }
        return ArchiveInspectionResult(
            archiveFile = archiveFile,
            displayName = displayName,
            format = ArchiveFormat.ZIP,
            entries = entries,
            isEncrypted = zf.isEncrypted,
            isModifiable = true
        )
    }

    private fun extractZip(
        archiveFile: File,
        extractRoot: File,
        selectedPaths: Set<String>?,
        password: String?
    ) {
        val zf = openZipFile(archiveFile, password)
        if (zf.isEncrypted && password.isNullOrEmpty()) {
            throw ArchivePasswordRequiredException("Bu ZIP dosyası şifreli. Lütfen şifreyi girin.")
        }
        val normalizedTargets = selectedPaths?.map { normalizeArchivePath(it) }?.toSet()
        val headers = zf.fileHeaders
        val buffer = ByteArray(32 * 1024)

        try {
            headers.forEach { header ->
                val normPath = normalizeArchivePath(header.fileName)
                if (normPath.isBlank()) return@forEach
                if (normalizedTargets != null) {
                    val matched = normalizedTargets.any { t ->
                        normPath == t || normPath.startsWith("${t.trimEnd('/')}/")
                    }
                    if (!matched) return@forEach
                }
                val outFile = safeResolveWithin(extractRoot, normPath)
                if (header.isDirectory || header.fileName.endsWith("/")) {
                    outFile.mkdirs()
                } else {
                    outFile.parentFile?.mkdirs()
                    zf.getInputStream(header).use { input ->
                        FileOutputStream(outFile).use { fos ->
                            var count: Int
                            while (input.read(buffer).also { count = it } != -1) {
                                fos.write(buffer, 0, count)
                            }
                        }
                    }
                }
            }
        } catch (e: ZipException) {
            if (e.type == ZipException.Type.WRONG_PASSWORD ||
                e.message?.contains("password", ignoreCase = true) == true
            ) {
                throw ArchivePasswordRequiredException("ZIP şifresi hatalı.")
            }
            throw IOException(e.localizedMessage ?: "ZIP çıkarılamadı.", e)
        }
    }

    // --- Internal RAR Helpers (Junrar) ---

    private fun inspectRar(archiveFile: File, displayName: String): ArchiveInspectionResult {
        try {
            Archive(archiveFile).use { rar ->
                val entries = rar.fileHeaders.mapNotNull { h ->
                    val path = normalizeArchivePath(h.fileName)
                    if (path.isBlank()) return@mapNotNull null
                    ArchiveEntryItem(
                        fullPath = path,
                        name = path.trimEnd('/').substringAfterLast('/'),
                        isDirectory = h.isDirectory,
                        sizeBytes = h.fullUnpackSize.coerceAtLeast(0L),
                        compressedSizeBytes = h.fullPackSize.coerceAtLeast(0L),
                        modifiedEpochMs = h.mTime?.time ?: 0L,
                        isEncrypted = h.isEncrypted
                    )
                }
                return ArchiveInspectionResult(
                    archiveFile = archiveFile,
                    displayName = displayName,
                    format = ArchiveFormat.RAR,
                    entries = entries,
                    isEncrypted = rar.isEncrypted || entries.any { it.isEncrypted },
                    isModifiable = false
                )
            }
        } catch (e: UnsupportedRarV5Exception) {
            throw IOException(
                "Bu RAR dosyası RAR5 biçiminde. Şu anda klasik RAR (RAR4), ZIP ve TAR.GZ desteklenmektedir.",
                e
            )
        } catch (e: Exception) {
            throw IOException(e.localizedMessage ?: "RAR arşivi okunamadı.", e)
        }
    }

    private fun extractRar(
        archiveFile: File,
        extractRoot: File,
        selectedPaths: Set<String>?
    ) {
        val normalizedTargets = selectedPaths?.map { normalizeArchivePath(it) }?.toSet()
        try {
            Archive(archiveFile).use { rar ->
                if (rar.isEncrypted) {
                    throw ArchivePasswordRequiredException("Şifreli RAR arşivleri şu anda çıkarılamıyor.")
                }
                rar.fileHeaders.forEach { header ->
                    val normPath = normalizeArchivePath(header.fileName)
                    if (normPath.isBlank()) return@forEach
                    if (normalizedTargets != null) {
                        val matched = normalizedTargets.any { t ->
                            normPath == t || normPath.startsWith("${t.trimEnd('/')}/")
                        }
                        if (!matched) return@forEach
                    }
                    val outFile = safeResolveWithin(extractRoot, normPath)
                    if (header.isDirectory) {
                        outFile.mkdirs()
                    } else {
                        if (header.isEncrypted) {
                            throw ArchivePasswordRequiredException("Şifreli RAR öğesi çıkarılamıyor: ${header.fileName}")
                        }
                        outFile.parentFile?.mkdirs()
                        FileOutputStream(outFile).use { fos ->
                            rar.extractFile(header, fos)
                        }
                    }
                }
            }
        } catch (e: UnsupportedRarV5Exception) {
            throw IOException("RAR5 biçimi desteklenmiyor (klasik RAR4 desteklenir).", e)
        } catch (e: IOException) {
            throw e
        } catch (e: Exception) {
            throw IOException(e.localizedMessage ?: "RAR arşivi çıkarılamadı.", e)
        }
    }

    // --- Pure Kotlin USTAR TAR & GZIP Helpers ---

    private fun inspectTar(
        archiveFile: File,
        displayName: String,
        gzipped: Boolean
    ): ArchiveInspectionResult {
        val entries = mutableListOf<ArchiveEntryItem>()
        openTarStream(archiveFile, gzipped).use { input ->
            readTarStream(input) { path, isDir, size, mtimeMs, _ ->
                val norm = normalizeArchivePath(path)
                if (norm.isNotBlank()) {
                    entries.add(
                        ArchiveEntryItem(
                            fullPath = norm,
                            name = norm.trimEnd('/').substringAfterLast('/'),
                            isDirectory = isDir,
                            sizeBytes = size,
                            compressedSizeBytes = size,
                            modifiedEpochMs = mtimeMs,
                            isEncrypted = false
                        )
                    )
                }
                false // skip body bytes during inspection
            }
        }
        return ArchiveInspectionResult(
            archiveFile = archiveFile,
            displayName = displayName,
            format = if (gzipped) ArchiveFormat.TAR_GZ else ArchiveFormat.TAR,
            entries = entries,
            isEncrypted = false,
            isModifiable = false
        )
    }

    private fun extractTar(
        archiveFile: File,
        extractRoot: File,
        selectedPaths: Set<String>?,
        gzipped: Boolean
    ) {
        val normalizedTargets = selectedPaths?.map { normalizeArchivePath(it) }?.toSet()
        openTarStream(archiveFile, gzipped).use { input ->
            readTarStream(input) { path, isDir, size, _, bodyReader ->
                val norm = normalizeArchivePath(path)
                if (norm.isBlank()) return@readTarStream false
                if (normalizedTargets != null) {
                    val matched = normalizedTargets.any { t ->
                        norm == t || norm.startsWith("${t.trimEnd('/')}/")
                    }
                    if (!matched) return@readTarStream false
                }
                val outFile = safeResolveWithin(extractRoot, norm)
                if (isDir) {
                    outFile.mkdirs()
                    false
                } else {
                    outFile.parentFile?.mkdirs()
                    FileOutputStream(outFile).use { fos ->
                        bodyReader(fos)
                    }
                    true
                }
            }
        }
    }

    private fun inspectGzip(archiveFile: File, displayName: String): ArchiveInspectionResult {
        val innerName = displayName.removeSuffix(".gz").removeSuffix(".GZ").ifBlank { "dosya" }
        return ArchiveInspectionResult(
            archiveFile = archiveFile,
            displayName = displayName,
            format = ArchiveFormat.GZIP,
            entries = listOf(
                ArchiveEntryItem(
                    fullPath = innerName,
                    name = innerName,
                    isDirectory = false,
                    sizeBytes = archiveFile.length(),
                    compressedSizeBytes = archiveFile.length(),
                    modifiedEpochMs = archiveFile.lastModified()
                )
            ),
            isEncrypted = false,
            isModifiable = false
        )
    }

    private fun extractGzip(archiveFile: File, extractRoot: File, displayName: String) {
        val innerName = displayName.removeSuffix(".gz").removeSuffix(".GZ").ifBlank { "dosya" }
        val outFile = safeResolveWithin(extractRoot, innerName)
        GZIPInputStream(BufferedInputStream(FileInputStream(archiveFile))).use { gzis ->
            FileOutputStream(outFile).use { fos ->
                gzis.copyTo(fos, bufferSize = 32 * 1024)
            }
        }
    }

    private fun openTarStream(file: File, gzipped: Boolean): InputStream {
        val fis = BufferedInputStream(FileInputStream(file))
        return if (gzipped) GZIPInputStream(fis) else fis
    }

    private fun readTarStream(
        input: InputStream,
        onEntry: (path: String, isDir: Boolean, size: Long, mtimeMs: Long, copyBodyTo: (OutputStream) -> Unit) -> Boolean
    ) {
        val header = ByteArray(512)
        while (true) {
            val read = readFullyOrEof(input, header)
            if (read < 512) break
            if (header.all { it == 0.toByte() }) break

            val rawName = parseTarString(header, 0, 100)
            val prefix = parseTarString(header, 345, 155)
            val fullName = if (prefix.isNotBlank()) "$prefix/$rawName" else rawName
            val size = parseTarOctal(header, 124, 12)
            val mtimeSec = parseTarOctal(header, 136, 12)
            val typeFlag = header[156].toInt().toChar()
            val isDir = typeFlag == '5' || fullName.endsWith("/")
            val paddedBytes = ((size + 511L) / 512L) * 512L

            var bodyConsumed = false
            if (typeFlag == '0' || typeFlag == '\u0000' || isDir) {
                bodyConsumed = onEntry(fullName, isDir, size, mtimeSec * 1000L) { out ->
                    copyExactBytes(input, out, size)
                    val rem = paddedBytes - size
                    if (rem > 0) skipExactBytes(input, rem)
                }
            }
            if (!bodyConsumed && paddedBytes > 0) {
                skipExactBytes(input, paddedBytes)
            }
        }
    }

    private fun writeTarEntryRecursive(out: OutputStream, file: File, entryPath: String) {
        val normPath = entryPath.replace('\\', '/').trimStart('/')
        if (file.isDirectory) {
            val dirPath = if (normPath.endsWith("/")) normPath else "$normPath/"
            out.write(buildTarHeader(dirPath, 0L, file.lastModified() / 1000L, isDir = true))
            file.listFiles().orEmpty().forEach { child ->
                writeTarEntryRecursive(out, child, "$dirPath${child.name}")
            }
        } else {
            val size = file.length().coerceAtLeast(0L)
            out.write(buildTarHeader(normPath, size, file.lastModified() / 1000L, isDir = false))
            BufferedInputStream(FileInputStream(file)).use { bis ->
                copyExactBytes(bis, out, size)
            }
            val pad = ((512 - (size % 512)) % 512).toInt()
            if (pad > 0) out.write(ByteArray(pad))
        }
    }

    private fun buildTarHeader(path: String, size: Long, mtimeSec: Long, isDir: Boolean): ByteArray {
        val header = ByteArray(512)
        val pathBytes = path.toByteArray(Charsets.UTF_8)
        if (pathBytes.size <= 100) {
            System.arraycopy(pathBytes, 0, header, 0, pathBytes.size)
        } else {
            // Split into USTAR prefix (155) + name (100)
            val trimmed = path.takeLast(99).toByteArray(Charsets.UTF_8)
            System.arraycopy(trimmed, 0, header, 0, trimmed.size.coerceAtMost(100))
        }
        writeTarOctal(header, 100, 8, if (isDir) 493L else 420L) // 0755 / 0644
        writeTarOctal(header, 108, 8, 0L)
        writeTarOctal(header, 116, 8, 0L)
        writeTarOctal(header, 124, 12, size)
        writeTarOctal(header, 136, 12, mtimeSec.coerceAtLeast(0L))
        // Checksum field filled with spaces for calculation
        for (i in 148 until 156) header[i] = ' '.code.toByte()
        header[156] = (if (isDir) '5' else '0').code.toByte()
        "ustar\u0000".toByteArray(Charsets.US_ASCII).copyInto(header, 257)
        "00".toByteArray(Charsets.US_ASCII).copyInto(header, 263)

        var checksum = 0L
        for (b in header) checksum += (b.toInt() and 0xFF)
        writeTarOctal(header, 148, 7, checksum)
        header[155] = ' '.code.toByte()
        return header
    }

    private fun writeTarOctal(buf: ByteArray, offset: Int, len: Int, value: Long) {
        val oct = java.lang.Long.toOctalString(value).padStart(len - 1, '0').takeLast(len - 1)
        oct.toByteArray(Charsets.US_ASCII).copyInto(buf, offset)
        buf[offset + len - 1] = 0
    }

    private fun parseTarString(buf: ByteArray, offset: Int, len: Int): String {
        var end = offset
        val limit = (offset + len).coerceAtMost(buf.size)
        while (end < limit && buf[end] != 0.toByte()) end++
        return String(buf, offset, end - offset, Charsets.UTF_8).trim()
    }

    private fun parseTarOctal(buf: ByteArray, offset: Int, len: Int): Long {
        val s = parseTarString(buf, offset, len).trim()
        if (s.isEmpty()) return 0L
        return s.toLongOrNull(8) ?: 0L
    }

    private fun readFullyOrEof(input: InputStream, buf: ByteArray): Int {
        var total = 0
        while (total < buf.size) {
            val n = input.read(buf, total, buf.size - total)
            if (n == -1) break
            total += n
        }
        return total
    }

    private fun copyExactBytes(input: InputStream, output: OutputStream, count: Long) {
        val buf = ByteArray(32 * 1024)
        var remaining = count
        while (remaining > 0) {
            val toRead = minOf(buf.size.toLong(), remaining).toInt()
            val n = input.read(buf, 0, toRead)
            if (n == -1) break
            output.write(buf, 0, n)
            remaining -= n
        }
    }

    private fun skipExactBytes(input: InputStream, count: Long) {
        var remaining = count
        val discard = ByteArray(8192)
        while (remaining > 0) {
            val n = input.read(discard, 0, minOf(discard.size.toLong(), remaining).toInt())
            if (n == -1) break
            remaining -= n
        }
    }

    // --- Security & Path Helpers ---

    internal fun safeResolveWithin(baseDir: File, relativeEntryPath: String): File {
        val baseCanon = baseDir.canonicalFile
        val cleanRel = normalizeArchivePath(relativeEntryPath)
        val outFile = File(baseCanon, cleanRel).canonicalFile
        if (outFile.path != baseCanon.path && !outFile.path.startsWith(baseCanon.path + File.separator)) {
            throw IOException("Güvenli olmayan arşiv yolu engellendi: $relativeEntryPath")
        }
        return outFile
    }

    private fun normalizeArchivePath(raw: String): String {
        return raw.replace('\\', '/').trimStart('/')
    }

    private fun stripArchiveExtension(name: String): String {
        val lower = name.lowercase()
        return when {
            lower.endsWith(".tar.gz") -> name.dropLast(7)
            lower.endsWith(".tgz") -> name.dropLast(4)
            lower.endsWith(".zip") -> name.dropLast(4)
            lower.endsWith(".rar") -> name.dropLast(4)
            lower.endsWith(".tar") -> name.dropLast(4)
            lower.endsWith(".gz") -> name.dropLast(3)
            else -> name.substringBeforeLast('.', name)
        }
    }

    private fun resolveUniqueTarget(parent: File, desiredName: String): File {
        var candidate = File(parent, desiredName)
        var counter = 1
        while (candidate.exists()) {
            candidate = File(parent, "$desiredName ($counter)")
            counter++
        }
        return candidate
    }
}
