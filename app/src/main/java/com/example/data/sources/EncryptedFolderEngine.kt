package com.example.data.sources

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import com.example.data.model.MediaSourceConfig
import com.example.data.model.MediaSourceType
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.security.GeneralSecurityException
import java.security.SecureRandom
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

class VaultWrongPasswordException(message: String = "Şifre hatalı.") : IOException(message)

@JsonClass(generateAdapter = true)
data class VaultManifest(
    @Json(name = "version") val version: Int = 1,
    @Json(name = "vaultId") val vaultId: String,
    @Json(name = "name") val name: String,
    @Json(name = "saltBase64") val saltBase64: String,
    @Json(name = "iterations") val iterations: Int = DEFAULT_PBKDF2_ITERATIONS,
    @Json(name = "verifierIvBase64") val verifierIvBase64: String,
    @Json(name = "verifierCipherBase64") val verifierCipherBase64: String,
    @Json(name = "createdAtMs") val createdAtMs: Long
) {
    companion object {
        const val DEFAULT_PBKDF2_ITERATIONS = 120_000
    }
}

@JsonClass(generateAdapter = true)
data class VaultEntryRecord(
    @Json(name = "entryId") val entryId: String,
    @Json(name = "originalName") val originalName: String,
    @Json(name = "mimeType") val mimeType: String,
    @Json(name = "originalSizeBytes") val originalSizeBytes: Long,
    @Json(name = "originalSourceId") val originalSourceId: String,
    @Json(name = "originalSourceType") val originalSourceType: MediaSourceType,
    @Json(name = "originalParentPath") val originalParentPath: String,
    @Json(name = "originalFullPath") val originalFullPath: String,
    @Json(name = "addedAtMs") val addedAtMs: Long
)

@JsonClass(generateAdapter = true)
data class VaultIndexPayload(
    @Json(name = "entries") val entries: List<VaultEntryRecord> = emptyList()
)

data class VaultLocation(
    val id: String,
    val name: String,
    val sourceId: String,
    val sourceType: MediaSourceType,
    val folderPathOrUri: String,
    val storageLabel: String
) {
    val isSafBacked: Boolean
        get() = sourceType == MediaSourceType.USB_STORAGE || sourceType == MediaSourceType.INTERNAL_STORAGE
}

data class UnlockedVaultSession(
    val location: VaultLocation,
    val manifest: VaultManifest,
    val entries: List<VaultEntryRecord>,
    val isLoading: Boolean = false,
    val statusMessage: String? = null
) {
    val totalOriginalBytes: Long
        get() = entries.sumOf { it.originalSizeBytes.coerceAtLeast(0L) }
}

/**
 * Cryptographic Encrypted Folder (Vault) engine supporting BOTH:
 * - Direct filesystem folders (Internal Storage `/storage/emulated/0/...`, app storage, and mounted USB drives `/storage/<UUID>/...`)
 * - SAF DocumentFile folders (USB OTG flash drives & SD cards mounted via SAF)
 *
 * Uses PBKDF2-HMAC-SHA256 key derivation + streaming chunked AES-256-GCM encryption so large videos
 * and documents are encrypted/decrypted without exhausting memory, while hiding real filenames on disk.
 */
class EncryptedFolderEngine(
    private val context: Context? = null,
    private val usbClient: UsbStorageClient? = null,
    private val sourceResolver: (String) -> MediaSourceConfig? = { null }
) {
    private val moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()
    private val manifestAdapter = moshi.adapter(VaultManifest::class.java)
    private val indexAdapter = moshi.adapter(VaultIndexPayload::class.java)
    private val secureRandom = SecureRandom()

    // In-memory unlocked vault keys only (cleared when user locks vault or closes app)
    private val unlockedKeys = ConcurrentHashMap<String, SecretKey>()

    fun isUnlocked(vaultFolderPathOrUri: String): Boolean = unlockedKeys.containsKey(vaultFolderPathOrUri)

    fun lockVault(vaultFolderPathOrUri: String) {
        unlockedKeys.remove(vaultFolderPathOrUri)
    }

    fun lockAllVaults() {
        unlockedKeys.clear()
    }

    fun isLocalVaultDirectory(dir: File): Boolean {
        return dir.isDirectory && File(dir, MANIFEST_FILE).isFile
    }

    suspend fun createLocalVault(
        parentDir: File,
        vaultName: String,
        password: String,
        sourceId: String = MediaSourceConfig.LOCAL_DEVICE_ID,
        storageLabel: String = "Dahili Depolama"
    ): VaultLocation = withContext(Dispatchers.IO) {
        val cleanName = sanitizeName(vaultName)
        validatePassword(password)
        if (!parentDir.exists() || !parentDir.isDirectory) {
            throw IOException("Hedef klasör bulunamadı.")
        }
        val vaultDir = resolveUniqueDir(parentDir, cleanName)
        if (!vaultDir.mkdirs()) {
            throw IOException("Şifreli klasör oluşturulamadı: $cleanName")
        }

        val (manifest, key) = buildNewManifestAndKey(cleanName, password)
        val manifestJson = manifestAdapter.toJson(manifest).toByteArray(Charsets.UTF_8)
        val emptyIndexEnc = encryptSmallPayload(
            indexAdapter.toJson(VaultIndexPayload(emptyList())).toByteArray(Charsets.UTF_8),
            key
        )

        File(vaultDir, MANIFEST_FILE).writeBytes(manifestJson)
        File(vaultDir, INDEX_FILE).writeBytes(emptyIndexEnc)
        runCatching { File(vaultDir, ".nomedia").createNewFile() }

        unlockedKeys[vaultDir.absolutePath] = key
        VaultLocation(
            id = manifest.vaultId,
            name = cleanName,
            sourceId = sourceId,
            sourceType = MediaSourceType.LOCAL_DEVICE_STORAGE,
            folderPathOrUri = vaultDir.absolutePath,
            storageLabel = storageLabel
        )
    }

    suspend fun createSafVault(
        source: MediaSourceConfig,
        parentFolderUri: String,
        vaultName: String,
        password: String
    ): VaultLocation = withContext(Dispatchers.IO) {
        val saf = usbClient ?: throw IOException("USB istemcisi hazır değil.")
        val cleanName = sanitizeName(vaultName)
        validatePassword(password)

        val vaultFolderUri = saf.createFolderReturningUri(source, parentFolderUri, cleanName)
        val (manifest, key) = buildNewManifestAndKey(cleanName, password)
        val manifestJson = manifestAdapter.toJson(manifest).toByteArray(Charsets.UTF_8)
        val emptyIndexEnc = encryptSmallPayload(
            indexAdapter.toJson(VaultIndexPayload(emptyList())).toByteArray(Charsets.UTF_8),
            key
        )

        saf.createDocument(source, vaultFolderUri, MANIFEST_FILE, "application/json", manifestJson)
        saf.createDocument(source, vaultFolderUri, INDEX_FILE, "application/octet-stream", emptyIndexEnc)
        runCatching {
            saf.createDocument(source, vaultFolderUri, ".nomedia", "application/octet-stream", ByteArray(0))
        }

        unlockedKeys[vaultFolderUri] = key
        VaultLocation(
            id = manifest.vaultId,
            name = cleanName,
            sourceId = source.id,
            sourceType = source.type,
            folderPathOrUri = vaultFolderUri,
            storageLabel = source.name
        )
    }

    suspend fun readManifest(location: VaultLocation): VaultManifest = withContext(Dispatchers.IO) {
        val bytes = readVaultChildBytes(location, MANIFEST_FILE)
            ?: throw IOException("Geçerli bir şifreli klasör bulunamadı.")
        manifestAdapter.fromJson(bytes.toString(Charsets.UTF_8))
            ?: throw IOException("Şifreli klasör üstverisi okunamadı.")
    }

    suspend fun unlockVault(
        location: VaultLocation,
        password: String
    ): Pair<VaultManifest, List<VaultEntryRecord>> = withContext(Dispatchers.IO) {
        val manifest = readManifest(location)
        val key = deriveKey(password, decodeBase64(manifest.saltBase64), manifest.iterations)
        verifyKeyAgainstManifest(manifest, key)
        unlockedKeys[location.folderPathOrUri] = key
        val entries = readIndexEntries(location, key)
        manifest to entries
    }

    suspend fun openAlreadyUnlockedVault(
        location: VaultLocation
    ): Pair<VaultManifest, List<VaultEntryRecord>>? = withContext(Dispatchers.IO) {
        val key = unlockedKeys[location.folderPathOrUri] ?: return@withContext null
        val manifest = readManifest(location)
        val entries = readIndexEntries(location, key)
        manifest to entries
    }

    suspend fun encryptStreamIntoVault(
        location: VaultLocation,
        originalName: String,
        mimeType: String,
        originalSizeBytes: Long,
        originalSourceId: String,
        originalSourceType: MediaSourceType,
        originalParentPath: String,
        originalFullPath: String,
        inputStream: InputStream
    ): VaultEntryRecord = withContext(Dispatchers.IO) {
        val key = unlockedKeys[location.folderPathOrUri]
            ?: throw IOException("Şifreli klasör kilitli. Önce şifre ile kilidi açın.")
        val entryId = UUID.randomUUID().toString().replace("-", "")
        val encryptedFileName = "$entryId$ENCRYPTED_FILE_EXT"

        writeVaultChildStream(location, encryptedFileName) { out ->
            encryptStreamChunked(inputStream, out, key)
        }

        val record = VaultEntryRecord(
            entryId = entryId,
            originalName = originalName,
            mimeType = mimeType,
            originalSizeBytes = originalSizeBytes,
            originalSourceId = originalSourceId,
            originalSourceType = originalSourceType,
            originalParentPath = originalParentPath,
            originalFullPath = originalFullPath,
            addedAtMs = System.currentTimeMillis()
        )
        val updatedEntries = readIndexEntries(location, key) + record
        writeIndexEntries(location, key, updatedEntries)
        record
    }

    suspend fun decryptEntryToStream(
        location: VaultLocation,
        entryId: String,
        outputStream: OutputStream
    ): Unit = withContext(Dispatchers.IO) {
        val key = unlockedKeys[location.folderPathOrUri]
            ?: throw IOException("Şifreli klasör kilitli. Önce şifre ile kilidi açın.")
        val encryptedFileName = "$entryId$ENCRYPTED_FILE_EXT"
        openVaultChildInputStream(location, encryptedFileName)?.use { input ->
            decryptStreamChunked(input, outputStream, key)
        } ?: throw IOException("Şifreli dosya bulunamadı.")
    }

    suspend fun decryptEntryToFile(
        location: VaultLocation,
        entry: VaultEntryRecord,
        destFile: File
    ): File = withContext(Dispatchers.IO) {
        destFile.parentFile?.mkdirs()
        BufferedOutputStream(FileOutputStream(destFile)).use { bos ->
            decryptEntryToStream(location, entry.entryId, bos)
        }
        destFile
    }

    suspend fun deleteEntry(
        location: VaultLocation,
        entryId: String
    ): List<VaultEntryRecord> = withContext(Dispatchers.IO) {
        val key = unlockedKeys[location.folderPathOrUri]
            ?: throw IOException("Şifreli klasör kilitli.")
        deleteVaultChild(location, "$entryId$ENCRYPTED_FILE_EXT")
        val remaining = readIndexEntries(location, key).filterNot { it.entryId == entryId }
        writeIndexEntries(location, key, remaining)
        remaining
    }

    /**
     * Quickly discovers encrypted folders across local internal storage and mounted removable USB drives.
     */
    suspend fun discoverLocalVaults(
        roots: List<Triple<File, String, String>>, // (rootDir, sourceId, storageLabel)
        maxDepth: Int = 3
    ): List<VaultLocation> = withContext(Dispatchers.IO) {
        val found = mutableListOf<VaultLocation>()
        val seen = mutableSetOf<String>()

        roots.forEach { (rootDir, sourceId, storageLabel) ->
            if (!rootDir.exists() || !rootDir.isDirectory) return@forEach
            val queue = ArrayDeque<Pair<File, Int>>()
            queue.add(rootDir to 0)
            while (queue.isNotEmpty()) {
                val (dir, depth) = queue.removeFirst()
                val canon = runCatching { dir.canonicalPath }.getOrElse { dir.absolutePath }
                if (!seen.add(canon)) continue

                if (isLocalVaultDirectory(dir)) {
                    val manifest = runCatching {
                        manifestAdapter.fromJson(File(dir, MANIFEST_FILE).readText(Charsets.UTF_8))
                    }.getOrNull()
                    found.add(
                        VaultLocation(
                            id = manifest?.vaultId ?: canon,
                            name = manifest?.name?.ifBlank { dir.name } ?: dir.name,
                            sourceId = sourceId,
                            sourceType = MediaSourceType.LOCAL_DEVICE_STORAGE,
                            folderPathOrUri = dir.absolutePath,
                            storageLabel = storageLabel
                        )
                    )
                    continue
                }

                if (depth < maxDepth) {
                    dir.listFiles().orEmpty()
                        .filter { it.isDirectory && !it.name.startsWith(".") && it.name != "Android" }
                        .forEach { child -> queue.add(child to (depth + 1)) }
                }
            }
        }
        found
    }

    private fun buildNewManifestAndKey(name: String, password: String): Pair<VaultManifest, SecretKey> {
        val salt = ByteArray(16).also { secureRandom.nextBytes(it) }
        val key = deriveKey(password, salt, VaultManifest.DEFAULT_PBKDF2_ITERATIONS)
        val iv = ByteArray(GCM_IV_LEN).also { secureRandom.nextBytes(it) }
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORM)
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        val verifierCipher = cipher.doFinal(KEY_VERIFIER_PLAINTEXT.toByteArray(Charsets.UTF_8))

        val manifest = VaultManifest(
            version = 1,
            vaultId = "vault_${UUID.randomUUID().toString().replace("-", "").take(12)}",
            name = name,
            saltBase64 = encodeBase64(salt),
            iterations = VaultManifest.DEFAULT_PBKDF2_ITERATIONS,
            verifierIvBase64 = encodeBase64(iv),
            verifierCipherBase64 = encodeBase64(verifierCipher),
            createdAtMs = System.currentTimeMillis()
        )
        return manifest to key
    }

    private fun deriveKey(password: String, salt: ByteArray, iterations: Int): SecretKey {
        val spec = PBEKeySpec(password.toCharArray(), salt, iterations, 256)
        return try {
            val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            SecretKeySpec(factory.generateSecret(spec).encoded, "AES")
        } finally {
            spec.clearPassword()
        }
    }

    private fun verifyKeyAgainstManifest(manifest: VaultManifest, key: SecretKey) {
        try {
            val iv = decodeBase64(manifest.verifierIvBase64)
            val cipherBytes = decodeBase64(manifest.verifierCipherBase64)
            val cipher = Cipher.getInstance(AES_GCM_TRANSFORM)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
            val plain = cipher.doFinal(cipherBytes).toString(Charsets.UTF_8)
            if (plain != KEY_VERIFIER_PLAINTEXT) {
                throw VaultWrongPasswordException()
            }
        } catch (e: VaultWrongPasswordException) {
            throw e
        } catch (_: GeneralSecurityException) {
            throw VaultWrongPasswordException()
        }
    }

    private fun encryptSmallPayload(plain: ByteArray, key: SecretKey): ByteArray {
        val iv = ByteArray(GCM_IV_LEN).also { secureRandom.nextBytes(it) }
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORM)
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        val encrypted = cipher.doFinal(plain)
        return ByteArray(iv.size + encrypted.size).apply {
            System.arraycopy(iv, 0, this, 0, iv.size)
            System.arraycopy(encrypted, 0, this, iv.size, encrypted.size)
        }
    }

    private fun decryptSmallPayload(data: ByteArray, key: SecretKey): ByteArray {
        if (data.size <= GCM_IV_LEN + 16) {
            throw IOException("Şifreli dizin dosyası bozuk.")
        }
        val iv = data.copyOfRange(0, GCM_IV_LEN)
        val ciphertext = data.copyOfRange(GCM_IV_LEN, data.size)
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORM)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        return try {
            cipher.doFinal(ciphertext)
        } catch (_: GeneralSecurityException) {
            throw VaultWrongPasswordException("Şifre doğrulaması başarısız veya dosya bozuk.")
        }
    }

    internal fun encryptStreamChunked(
        input: InputStream,
        output: OutputStream,
        key: SecretKey
    ) {
        val baseNonce = ByteArray(GCM_IV_LEN).also { secureRandom.nextBytes(it) }
        val dos = DataOutputStream(BufferedOutputStream(output))
        dos.write(FILE_MAGIC)
        dos.writeInt(STREAM_CHUNK_SIZE)
        dos.write(baseNonce)

        val buffer = ByteArray(STREAM_CHUNK_SIZE)
        var chunkIndex = 0L
        while (true) {
            val read = readFullChunk(input, buffer)
            if (read <= 0) break
            val chunkNonce = deriveChunkNonce(baseNonce, chunkIndex)
            val cipher = Cipher.getInstance(AES_GCM_TRANSFORM)
            cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, chunkNonce))
            cipher.updateAAD(longToBytes(chunkIndex))
            val encrypted = cipher.doFinal(buffer, 0, read)
            dos.writeInt(encrypted.size)
            dos.write(encrypted)
            chunkIndex++
        }
        // Write 0-length EOF sentinel to protect against silent truncation
        dos.writeInt(0)
        dos.flush()
    }

    internal fun decryptStreamChunked(
        input: InputStream,
        output: OutputStream,
        key: SecretKey
    ) {
        val dis = DataInputStream(BufferedInputStream(input))
        val magic = ByteArray(4)
        dis.readFully(magic)
        if (!magic.contentEquals(FILE_MAGIC)) {
            throw IOException("Geçersiz şifreli dosya biçimi.")
        }
        val chunkSize = dis.readInt()
        if (chunkSize <= 0 || chunkSize > 4 * 1024 * 1024) {
            throw IOException("Geçersiz şifreli blok boyutu.")
        }
        val baseNonce = ByteArray(GCM_IV_LEN)
        dis.readFully(baseNonce)

        var chunkIndex = 0L
        while (true) {
            val cipherLen = dis.readInt()
            if (cipherLen == 0) break
            if (cipherLen < 16 || cipherLen > chunkSize + 1024) {
                throw IOException("Bozuk şifreli veri bloğu.")
            }
            val encrypted = ByteArray(cipherLen)
            dis.readFully(encrypted)
            val chunkNonce = deriveChunkNonce(baseNonce, chunkIndex)
            val cipher = Cipher.getInstance(AES_GCM_TRANSFORM)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, chunkNonce))
            cipher.updateAAD(longToBytes(chunkIndex))
            val plain = try {
                cipher.doFinal(encrypted)
            } catch (_: GeneralSecurityException) {
                throw VaultWrongPasswordException("Dosya şifresi çözülemedi (hatalı şifre veya bozuk veri).")
            }
            output.write(plain)
            chunkIndex++
        }
        output.flush()
    }

    private fun readFullChunk(input: InputStream, buf: ByteArray): Int {
        var total = 0
        while (total < buf.size) {
            val n = input.read(buf, total, buf.size - total)
            if (n == -1) break
            total += n
        }
        return total
    }

    private fun deriveChunkNonce(baseNonce: ByteArray, chunkIndex: Long): ByteArray {
        val nonce = baseNonce.copyOf()
        val idxBytes = longToBytes(chunkIndex)
        for (i in 0 until 8) {
            nonce[4 + i] = (nonce[4 + i].toInt() xor idxBytes[i].toInt()).toByte()
        }
        return nonce
    }

    private fun longToBytes(value: Long): ByteArray {
        return ByteBuffer.allocate(8).putLong(value).array()
    }

    private suspend fun readIndexEntries(
        location: VaultLocation,
        key: SecretKey
    ): List<VaultEntryRecord> {
        val bytes = readVaultChildBytes(location, INDEX_FILE) ?: return emptyList()
        val plain = decryptSmallPayload(bytes, key).toString(Charsets.UTF_8)
        return indexAdapter.fromJson(plain)?.entries.orEmpty()
    }

    private suspend fun writeIndexEntries(
        location: VaultLocation,
        key: SecretKey,
        entries: List<VaultEntryRecord>
    ) {
        val json = indexAdapter.toJson(VaultIndexPayload(entries)).toByteArray(Charsets.UTF_8)
        val encrypted = encryptSmallPayload(json, key)
        writeVaultChildBytes(location, INDEX_FILE, encrypted)
    }

    private suspend fun readVaultChildBytes(location: VaultLocation, childName: String): ByteArray? {
        return if (location.isSafBacked) {
            val childUri = findSafChildUri(location, childName) ?: return null
            usbClient?.readDocumentBytes(childUri)
        } else {
            val file = File(location.folderPathOrUri, childName)
            if (file.isFile) file.readBytes() else null
        }
    }

    private suspend fun openVaultChildInputStream(location: VaultLocation, childName: String): InputStream? {
        return if (location.isSafBacked) {
            val ctx = context ?: return null
            val childUri = findSafChildUri(location, childName) ?: return null
            ctx.contentResolver.openInputStream(Uri.parse(childUri))
        } else {
            val file = File(location.folderPathOrUri, childName)
            if (file.isFile) FileInputStream(file) else null
        }
    }

    private suspend fun writeVaultChildBytes(location: VaultLocation, childName: String, bytes: ByteArray) {
        if (location.isSafBacked) {
            val saf = usbClient ?: throw IOException("USB istemcisi hazır değil.")
            val source = sourceResolver(location.sourceId) ?: throw IOException("USB kaynağı bulunamadı.")
            val existingUri = findSafChildUri(location, childName)
            if (existingUri != null) {
                saf.writeDocumentBytes(existingUri, bytes)
            } else {
                saf.createDocument(source, location.folderPathOrUri, childName, "application/octet-stream", bytes)
            }
        } else {
            val target = File(location.folderPathOrUri, childName)
            val tmp = File(location.folderPathOrUri, "$childName.tmp")
            tmp.writeBytes(bytes)
            if (!tmp.renameTo(target)) {
                target.writeBytes(bytes)
                tmp.delete()
            }
        }
    }

    private suspend fun writeVaultChildStream(
        location: VaultLocation,
        childName: String,
        writer: (OutputStream) -> Unit
    ) {
        if (location.isSafBacked) {
            val ctx = context ?: throw IOException("Context hazır değil.")
            val saf = usbClient ?: throw IOException("USB istemcisi hazır değil.")
            val source = sourceResolver(location.sourceId) ?: throw IOException("USB kaynağı bulunamadı.")
            val existingUri = findSafChildUri(location, childName)
            val targetUriStr = existingUri ?: saf.createDocument(
                source,
                location.folderPathOrUri,
                childName,
                "application/octet-stream",
                ByteArray(0)
            ).id
            val out = ctx.contentResolver.openOutputStream(Uri.parse(targetUriStr), "wt")
                ?: ctx.contentResolver.openOutputStream(Uri.parse(targetUriStr), "w")
                ?: throw IOException("USB şifreli klasörüne yazılamadı.")
            out.use { writer(it) }
        } else {
            val target = File(location.folderPathOrUri, childName)
            FileOutputStream(target).use { fos ->
                writer(fos)
            }
        }
    }

    private suspend fun deleteVaultChild(location: VaultLocation, childName: String) {
        if (location.isSafBacked) {
            val childUri = findSafChildUri(location, childName) ?: return
            runCatching { usbClient?.deleteDocument(childUri) }
        } else {
            val target = File(location.folderPathOrUri, childName)
            if (target.exists()) target.delete()
        }
    }

    private fun findSafChildUri(location: VaultLocation, childName: String): String? {
        val ctx = context ?: return null
        val source = sourceResolver(location.sourceId) ?: return null
        val rootTreeUri = Uri.parse(source.treeUri)
        val folderUri = Uri.parse(location.folderPathOrUri)
        val folderDocId = runCatching {
            if (folderUri == rootTreeUri) DocumentsContract.getTreeDocumentId(rootTreeUri)
            else if (DocumentsContract.isDocumentUri(ctx, folderUri)) DocumentsContract.getDocumentId(folderUri)
            else DocumentsContract.getTreeDocumentId(folderUri)
        }.getOrNull() ?: return null

        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(rootTreeUri, folderDocId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME
        )
        return runCatching {
            ctx.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                while (cursor.moveToNext()) {
                    val name = if (nameIdx >= 0) cursor.getString(nameIdx) else null
                    val docId = if (idIdx >= 0) cursor.getString(idIdx) else null
                    if (name == childName && !docId.isNullOrBlank()) {
                        return@use DocumentsContract.buildDocumentUriUsingTree(rootTreeUri, docId).toString()
                    }
                }
                null
            }
        }.getOrNull()
    }

    fun isSafFolderVault(source: MediaSourceConfig, folderUri: String): Boolean {
        val loc = VaultLocation(
            id = folderUri,
            name = "",
            sourceId = source.id,
            sourceType = source.type,
            folderPathOrUri = folderUri,
            storageLabel = source.name
        )
        return findSafChildUri(loc, MANIFEST_FILE) != null
    }

    private fun validatePassword(password: String) {
        if (password.length < 4) {
            throw IOException("Şifre en az 4 karakter olmalıdır.")
        }
    }

    private fun sanitizeName(raw: String): String {
        val cleaned = raw.trim().replace(Regex("[/\\\\:*?\"<>|]"), "_")
        if (cleaned.isBlank() || cleaned == "." || cleaned == "..") {
            throw IOException("Geçerli bir klasör adı girin.")
        }
        return cleaned
    }

    private fun resolveUniqueDir(parent: File, desiredName: String): File {
        var candidate = File(parent, desiredName)
        var counter = 1
        while (candidate.exists()) {
            candidate = File(parent, "$desiredName ($counter)")
            counter++
        }
        return candidate
    }

    private fun encodeBase64(bytes: ByteArray): String {
        val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
        val out = StringBuilder(((bytes.size + 2) / 3) * 4)
        var i = 0
        while (i < bytes.size) {
            val b0 = bytes[i].toInt() and 0xFF
            val hasB1 = i + 1 < bytes.size
            val hasB2 = i + 2 < bytes.size
            val b1 = if (hasB1) bytes[i + 1].toInt() and 0xFF else 0
            val b2 = if (hasB2) bytes[i + 2].toInt() and 0xFF else 0
            out.append(alphabet[b0 shr 2])
            out.append(alphabet[((b0 and 0x03) shl 4) or (b1 shr 4)])
            out.append(if (hasB1) alphabet[((b1 and 0x0F) shl 2) or (b2 shr 6)] else '=')
            out.append(if (hasB2) alphabet[b2 and 0x3F] else '=')
            i += 3
        }
        return out.toString()
    }

    private fun decodeBase64(text: String): ByteArray {
        val clean = text.filterNot { it.isWhitespace() }
        if (clean.isEmpty()) return ByteArray(0)
        val table = IntArray(128) { -1 }
        val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
        for (idx in alphabet.indices) table[alphabet[idx].code] = idx
        val out = ArrayList<Byte>((clean.length * 3) / 4)
        var i = 0
        while (i + 3 < clean.length) {
            val c0 = clean[i].code
            val c1 = clean[i + 1].code
            val c2 = clean[i + 2].code
            val c3 = clean[i + 3].code
            val v0 = if (c0 < 128) table[c0] else -1
            val v1 = if (c1 < 128) table[c1] else -1
            val v2 = if (c2 == '='.code) -2 else if (c2 < 128) table[c2] else -1
            val v3 = if (c3 == '='.code) -2 else if (c3 < 128) table[c3] else -1
            if (v0 < 0 || v1 < 0 || v2 == -1 || v3 == -1) {
                throw IOException("Geçersiz Base64 verisi.")
            }
            out.add(((v0 shl 2) or (v1 shr 4)).toByte())
            if (v2 >= 0) out.add((((v1 and 0x0F) shl 4) or (v2 shr 2)).toByte())
            if (v3 >= 0) out.add((((v2 and 0x03) shl 6) or v3).toByte())
            i += 4
        }
        return out.toByteArray()
    }

    companion object {
        const val MANIFEST_FILE = LocalDeviceStorageClient.VAULT_MANIFEST_FILE_NAME
        private const val INDEX_FILE = ".ddindex.enc"
        private const val ENCRYPTED_FILE_EXT = ".ddenc"
        private const val AES_GCM_TRANSFORM = "AES/GCM/NoPadding"
        private const val GCM_IV_LEN = 12
        private const val GCM_TAG_BITS = 128
        private const val STREAM_CHUNK_SIZE = 64 * 1024
        private val FILE_MAGIC = byteArrayOf('D'.code.toByte(), 'D'.code.toByte(), 'V'.code.toByte(), '1'.code.toByte())
        private const val KEY_VERIFIER_PLAINTEXT = "DRIVEDOC_VAULT_KEY_CHECK_V1"
    }
}
