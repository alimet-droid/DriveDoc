package com.example.data.sources.usb

import java.io.IOException
import java.nio.charset.StandardCharsets
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec

data class ApfsVolumeSummary(
    val index: Int,
    val volumeOid: Long,
    val volumeName: String,
    val isEncrypted: Boolean,
    val volumeUuid: ByteArray
)

/**
 * Pure-Kotlin read-only Apple APFS & APFS (Encrypted) container and volume reader.
 * Supports GPT/raw APFS containers, latest checkpoint discovery, Container & Volume Keybag
 * AES-128-XTS decryption, PBKDF2-HMAC-SHA256 + RFC 3394 KEK/VEK unwrapping, Object Map B-trees,
 * FS Root B-tree directory listing, and random-access encrypted file extent streaming.
 */
class ApfsEncryptedVolume private constructor(
    private val device: BlockDevice,
    private val blockSize: Int,
    override val volumeName: String,
    private val isEncrypted: Boolean,
    private val volOmapRootPaddr: Long,
    private val fsRootTreeOid: Long,
    private val xtsKey1: ByteArray?,
    private val xtsKey2: ByteArray?,
    private val oneKeyMode: Boolean,
    private val useHashedDirRecs: Boolean,
    private val xtsUnitSize: Int = 512
) : VirtualUsbFileSystem {

    override val formatLabel: String = if (isEncrypted) "APFS (Şifreli)" else "APFS"
    override val rootDirectoryId: String = "2" // APFS root directory inode is always 2

    private val csFactor: Long = (blockSize / xtsUnitSize).coerceAtLeast(1).toLong()

    private val decCipher: Cipher? = xtsKey1?.let { k1 ->
        Cipher.getInstance("AES/ECB/NoPadding").apply {
            init(Cipher.DECRYPT_MODE, SecretKeySpec(k1, "AES"))
        }
    }
    private val tweakCipher: Cipher? = xtsKey2?.let { k2 ->
        Cipher.getInstance("AES/ECB/NoPadding").apply {
            init(Cipher.ENCRYPT_MODE, SecretKeySpec(k2, "AES"))
        }
    }
    private val cryptoLock = Any()

    override fun listDirectory(directoryId: String): List<VirtualUsbEntry> {
        val parentInode = directoryId.toLongOrNull() ?: 2L
        val entries = mutableListOf<VirtualUsbEntry>()
        val dirRecords = findFsRecordsForObject(parentInode, APFS_TYPE_DIR_REC)

        for (rec in dirRecords) {
            val childName = parseDirRecName(rec.key) ?: continue
            if (childName.startsWith("._") || childName == ".DS_Store") continue
            if (rec.value.size < 18) continue

            val fileId = DiskCryptoEngine.readLeLong(rec.value, 0)
            val dateAddedNs = DiskCryptoEngine.readLeLong(rec.value, 8)
            val flags = DiskCryptoEngine.readLeUShort(rec.value, 16)
            val fileType = flags and 0x0F
            val isDir = fileType == DT_DIR
            val isReg = fileType == DT_REG
            if (!isDir && !isReg) continue

            var fileSize = 0L
            var modMs = dateAddedNs / 1_000_000L
            if (isReg) {
                val inodeRec = findFsRecordsForObject(fileId, APFS_TYPE_INODE).firstOrNull()
                if (inodeRec != null && inodeRec.value.size >= 92) {
                    modMs = DiskCryptoEngine.readLeLong(inodeRec.value, 24) / 1_000_000L
                    fileSize = parseInodeFileSize(inodeRec.value)
                }
            }

            entries.add(
                VirtualUsbEntry(
                    id = fileId.toString(),
                    name = childName,
                    isDirectory = isDir,
                    sizeBytes = fileSize,
                    modifiedEpochMs = modMs,
                    parentId = directoryId
                )
            )
        }
        return entries
    }

    override fun openFile(entryId: String): VirtualUsbFileHandle {
        val inodeId = entryId.toLongOrNull()
            ?: throw IOException("Geçersiz APFS dosya kimliği: $entryId")

        val inodeRec = findFsRecordsForObject(inodeId, APFS_TYPE_INODE).firstOrNull()
            ?: throw IOException("APFS dosya kaydı (inode $inodeId) bulunamadı.")

        val privateId = DiskCryptoEngine.readLeLong(inodeRec.value, 8)
        val fileSize = parseInodeFileSize(inodeRec.value)
        val extentObjId = if (privateId > 0L) privateId else inodeId
        val extentRecords = findFsRecordsForObject(extentObjId, APFS_TYPE_FILE_EXTENT)
            .ifEmpty { if (extentObjId != inodeId) findFsRecordsForObject(inodeId, APFS_TYPE_FILE_EXTENT) else emptyList() }

        val extents = extentRecords.mapNotNull { rec ->
            if (rec.key.size < 16 || rec.value.size < 24) return@mapNotNull null
            val logicalOffset = DiskCryptoEngine.readLeLong(rec.key, 8)
            val lenAndFlags = DiskCryptoEngine.readLeLong(rec.value, 0)
            val lengthBytes = lenAndFlags and 0x00FFFFFFFFFFFFFFL
            val physBlock = DiskCryptoEngine.readLeLong(rec.value, 8)
            val cryptoId = DiskCryptoEngine.readLeLong(rec.value, 16)
            ApfsExtent(logicalOffset, lengthBytes, physBlock, cryptoId)
        }.sortedBy { it.logicalOffset }

        return object : VirtualUsbFileHandle {
            override val sizeBytes: Long = fileSize

            override fun readAt(offset: Long, dst: ByteArray, dstOffset: Int, length: Int): Int {
                if (offset < 0L || offset >= fileSize || length <= 0) return -1
                val toRead = minOf(length.toLong(), fileSize - offset).toInt()
                var copied = 0
                var pos = offset

                while (copied < toRead) {
                    val ext = extents.firstOrNull { pos >= it.logicalOffset && pos < it.logicalOffset + it.lengthBytes }
                    if (ext == null) {
                        // Sparse hole — fill zeroes up to next extent or EOF
                        val nextStart = extents.firstOrNull { it.logicalOffset > pos }?.logicalOffset ?: fileSize
                        val zeroLen = minOf((nextStart - pos), (toRead - copied).toLong()).toInt()
                        if (zeroLen <= 0) break
                        dst.fill(0, dstOffset + copied, dstOffset + copied + zeroLen)
                        copied += zeroLen
                        pos += zeroLen
                        continue
                    }

                    val offsetInExtent = pos - ext.logicalOffset
                    val blockIndexInExtent = offsetInExtent / blockSize
                    val offsetInBlock = (offsetInExtent % blockSize).toInt()
                    val physBlock = ext.physBlock + blockIndexInExtent

                    val blockBytes = if (ext.physBlock == 0L) {
                        ByteArray(blockSize)
                    } else if (isEncrypted && xtsKey1 != null && xtsKey2 != null) {
                        val cryptoBaseBlock = if (ext.cryptoId != 0L && ext.cryptoId != 4L) {
                            ext.cryptoId + blockIndexInExtent
                        } else {
                            physBlock
                        }
                        readAndDecryptBlock(physBlock, cryptoBaseBlock)
                    } else {
                        readRawBlock(device, blockSize, physBlock)
                    }

                    val availInBlock = blockSize - offsetInBlock
                    val availInExtent = (ext.lengthBytes - offsetInExtent).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
                    val take = minOf(availInBlock, availInExtent, toRead - copied)
                    if (take <= 0) break
                    System.arraycopy(blockBytes, offsetInBlock, dst, dstOffset + copied, take)
                    copied += take
                    pos += take
                }
                return copied
            }

            override fun close() = Unit
        }
    }

    override fun close() = Unit

    private fun decryptRawBlock(raw: ByteArray, cryptoBlockId: Long): ByteArray {
        val dCipher = decCipher ?: return raw
        val tCipher = tweakCipher ?: return raw
        val out = ByteArray(raw.size)
        val unitSize = xtsUnitSize.coerceIn(512, raw.size)
        val unitCount = raw.size / unitSize
        val baseTweak = cryptoBlockId * csFactor
        synchronized(cryptoLock) {
            for (s in 0 until unitCount) {
                val dec = DiskCryptoEngine.aesXtsDecryptUnitWithCiphers(
                    decDataCipher = dCipher,
                    encTweakCipher = tCipher,
                    tweakValue = baseTweak + s.toLong(),
                    ciphertext = raw,
                    offset = s * unitSize,
                    length = unitSize
                )
                System.arraycopy(dec, 0, out, s * unitSize, unitSize)
            }
        }
        return out
    }

    private fun readAndDecryptBlock(physBlock: Long, cryptoBlockId: Long): ByteArray {
        val raw = readRawBlock(device, blockSize, physBlock)
        return decryptRawBlock(raw, cryptoBlockId)
    }

    /**
     * On macOS APFS (Encrypted) volumes, Volume OMAP nodes are often stored unencrypted while
     * FS Root B-tree nodes are encrypted with the VEK. Checking Fletcher-64 on the raw block first
     * handles both mixed (plaintext OMAP + encrypted FS tree) and fully-encrypted metadata seamlessly
     * with only a single USB read per block.
     */
    private fun readVolumeMetadataBlock(physBlock: Long): ByteArray {
        val raw = readRawBlock(device, blockSize, physBlock)
        if (!isEncrypted || decCipher == null || tweakCipher == null) {
            return raw
        }
        if (DiskCryptoEngine.verifyApfsFletcher64(raw)) {
            return raw
        }
        val decrypted = decryptRawBlock(raw, physBlock)
        return if (DiskCryptoEngine.verifyApfsFletcher64(decrypted)) decrypted else raw
    }

    private fun resolveVolumeVirtualOid(oid: Long): Long? {
        return lookupOmapBTree(volOmapRootPaddr, oid) { paddr -> readVolumeMetadataBlock(paddr) }
    }

    private fun findFsRecordsForObject(objectId: Long, expectedType: Int): List<BTreeKv> {
        val rootPaddr = resolveVolumeVirtualOid(fsRootTreeOid) ?: return emptyList()
        val targetPrefix = (expectedType.toLong() shl 60) or (objectId and 0x0FFFFFFFFFFFFFFFL)
        val collected = mutableListOf<BTreeKv>()
        searchFsBTree(rootPaddr, targetPrefix, collected, depth = 0)
        return collected
    }

    private fun searchFsBTree(
        nodePaddr: Long,
        targetObjIdAndType: Long,
        out: MutableList<BTreeKv>,
        depth: Int
    ) {
        if (depth > 16) return
        val block = readVolumeMetadataBlock(nodePaddr)
        val node = parseBTreeNode(block, blockSize) ?: return

        if (node.isLeaf) {
            for (kv in node.entries) {
                if (kv.key.size < 8) continue
                val keyObjAndType = DiskCryptoEngine.readLeLong(kv.key, 0)
                if (keyObjAndType == targetObjIdAndType) {
                    out.add(kv)
                }
            }
        } else {
            // Internal index node: descend into every child whose key range can contain targetObjIdAndType
            val entries = node.entries
            for (i in entries.indices) {
                if (entries[i].key.size < 8 || entries[i].value.size < 8) continue
                val curKey = compareApfsObjId(DiskCryptoEngine.readLeLong(entries[i].key, 0), targetObjIdAndType)
                val nextKey = if (i + 1 < entries.size && entries[i + 1].key.size >= 8) {
                    compareApfsObjId(DiskCryptoEngine.readLeLong(entries[i + 1].key, 0), targetObjIdAndType)
                } else {
                    1
                }
                if (curKey <= 0 && nextKey >= 0) {
                    val childOid = DiskCryptoEngine.readLeLong(entries[i].value, 0)
                    val childPaddr = resolveVolumeVirtualOid(childOid) ?: continue
                    searchFsBTree(childPaddr, targetObjIdAndType, out, depth + 1)
                }
            }
        }
    }

    private fun compareApfsObjId(a: Long, b: Long): Int {
        val idA = a and 0x0FFFFFFFFFFFFFFFL
        val idB = b and 0x0FFFFFFFFFFFFFFFL
        val cmpId = java.lang.Long.compareUnsigned(idA, idB)
        if (cmpId != 0) return cmpId
        val typeA = (a ushr 60) and 0x0FL
        val typeB = (b ushr 60) and 0x0FL
        return java.lang.Long.compareUnsigned(typeA, typeB)
    }

    private fun parseDirRecName(keyBytes: ByteArray): String? {
        return parseDirRecKeyName(keyBytes, useHashedDirRecs)
    }

    private fun parseInodeFileSize(valBytes: ByteArray): Long {
        if (valBytes.size < 92) return 0L
        val fallbackUncompressed = DiskCryptoEngine.readLeLong(valBytes, 84).coerceAtLeast(0L)
        if (valBytes.size < 96) return fallbackUncompressed
        val xfBase = 92
        val numExts = DiskCryptoEngine.readLeUShort(valBytes, xfBase)
        val xfHeaderEnd = xfBase + 4 + numExts * 4
        if (numExts <= 0 || xfHeaderEnd > valBytes.size) return fallbackUncompressed

        var dataPos = xfHeaderEnd
        for (i in 0 until numExts) {
            val fieldOff = xfBase + 4 + i * 4
            val xType = valBytes[fieldOff].toInt() and 0xFF
            val xSize = DiskCryptoEngine.readLeUShort(valBytes, fieldOff + 2)
            if (xType == INO_EXT_TYPE_DSTREAM && xSize >= 8 && dataPos + 8 <= valBytes.size) {
                return DiskCryptoEngine.readLeLong(valBytes, dataPos)
            }
            // Extended field payloads are 8-byte aligned
            dataPos += ((xSize + 7) / 8) * 8
        }
        return fallbackUncompressed
    }

    private data class ApfsExtent(
        val logicalOffset: Long,
        val lengthBytes: Long,
        val physBlock: Long,
        val cryptoId: Long
    )

    companion object {
        private const val APFS_TYPE_INODE = 3
        private const val APFS_TYPE_FILE_EXTENT = 8
        private const val APFS_TYPE_DIR_REC = 9
        private const val DT_DIR = 4
        private const val DT_REG = 8
        private const val INO_EXT_TYPE_DSTREAM = 8
        private const val APFS_FS_UNENCRYPTED = 0x00000001L
        private const val APFS_FS_ONEKEY = 0x00000008L
        private const val APFS_INCOMPAT_CASE_INSENSITIVE = 0x00000001L
        private const val APFS_INCOMPAT_NORMALIZATION_INSENSITIVE = 0x00000008L
        private const val APSB_OFFSET_INCOMPAT_FEATURES = 56
        private const val APSB_OFFSET_OMAP_OID = 128
        private const val APSB_OFFSET_ROOT_TREE_OID = 136
        private const val APSB_OFFSET_VOL_UUID = 240
        private const val APSB_OFFSET_FS_FLAGS = 264 // 0x108 in apfs_superblock_t
        private const val APSB_OFFSET_VOLNAME = 704 // 0x2C0 in apfs_superblock_t
        private const val BTNODE_ROOT = 0x0001
        private const val BTNODE_LEAF = 0x0002
        private const val BTNODE_FIXED_KV_SIZE = 0x0004
        private const val KB_TAG_VOLUME_KEY = 2
        private const val KB_TAG_VOLUME_UNLOCK_RECORDS = 3

        /**
         * Determines whether an APFS volume superblock (`APSB`) represents an encrypted volume.
         * `apfs_fs_flags` lives at byte offset 264 (0x108) — NOT offset 56 (`apfs_incompatible_features`).
         * Bit 0 (`APFS_FS_UNENCRYPTED`) is 1 for unencrypted volumes and 0 for encrypted volumes.
         */
        fun isVolumeEncryptedFromApsb(apsb: ByteArray): Boolean {
            if (apsb.size < APSB_OFFSET_FS_FLAGS + 8) return false
            val fsFlags = DiskCryptoEngine.readLeLong(apsb, APSB_OFFSET_FS_FLAGS)
            return (fsFlags and APFS_FS_UNENCRYPTED) == 0L
        }

        /**
         * Parses both `j_drec_hashed_key_t` (name at offset 12, used on case/normalization-insensitive
         * volumes) and `j_drec_key_t` (2-byte name length at offset 8, name at offset 10, used on
         * case-sensitive volumes).
         */
        fun parseDirRecKeyName(keyBytes: ByteArray, preferHashed: Boolean): String? {
            if (keyBytes.size < 10) return null
            val hashedNameLen = if (keyBytes.size >= 12) DiskCryptoEngine.readLeInt(keyBytes, 8) and 0x3FF else -1
            val unhashedNameLen = DiskCryptoEngine.readLeUShort(keyBytes, 8)
            val useHashed = when {
                keyBytes.size >= 12 && hashedNameLen > 0 && 12 + hashedNameLen == keyBytes.size -> true
                unhashedNameLen > 0 && 10 + unhashedNameLen == keyBytes.size -> false
                else -> preferHashed && keyBytes.size >= 12
            }
            val start = if (useHashed) 12 else 10
            val declaredLen = if (useHashed) hashedNameLen else unhashedNameLen
            val available = (keyBytes.size - start).coerceAtLeast(0)
            val effectiveLen = minOf(declaredLen, available)
            if (effectiveLen <= 0) return null
            val end = if (keyBytes[start + effectiveLen - 1] == 0.toByte()) effectiveLen - 1 else effectiveLen
            return if (end > 0) String(keyBytes, start, end, StandardCharsets.UTF_8) else null
        }

        private data class ContainerInfo(
            val blockSize: Int,
            val nxUuid: ByteArray,
            val omapTreePaddr: Long,
            val keylockerStart: Long,
            val keylockerCount: Long,
            val fsOids: List<Long>
        )

        private data class BTreeKv(val key: ByteArray, val value: ByteArray)
        private data class BTreeNode(val isLeaf: Boolean, val entries: List<BTreeKv>)

        fun inspectContainer(device: BlockDevice): List<ApfsVolumeSummary> {
            val container = readLatestContainerSuperblock(device) ?: return emptyList()
            val volumes = mutableListOf<ApfsVolumeSummary>()
            container.fsOids.forEachIndexed { idx, fsOid ->
                val apsbPaddr = lookupOmapBTree(container.omapTreePaddr, fsOid) { p ->
                    readRawBlock(device, container.blockSize, p)
                } ?: return@forEachIndexed
                val apsb = readRawBlock(device, container.blockSize, apsbPaddr)
                if (String(apsb, 32, 4, StandardCharsets.US_ASCII) != "APSB") return@forEachIndexed

                val isEncrypted = isVolumeEncryptedFromApsb(apsb)
                val volUuid = apsb.copyOfRange(APSB_OFFSET_VOL_UUID, APSB_OFFSET_VOL_UUID + 16)
                val volName = readCString(apsb, APSB_OFFSET_VOLNAME, 256)
                volumes.add(
                    ApfsVolumeSummary(
                        index = idx,
                        volumeOid = fsOid,
                        volumeName = volName.ifBlank { "APFS Bölüm ${idx + 1}" },
                        isEncrypted = isEncrypted,
                        volumeUuid = volUuid
                    )
                )
            }
            return volumes
        }

        @Throws(IOException::class)
        fun mountVolume(
            device: BlockDevice,
            volumeIndex: Int,
            password: String?
        ): ApfsEncryptedVolume {
            val container = readLatestContainerSuperblock(device)
                ?: throw IOException("Geçerli bir APFS Container (NXSB) bulunamadı.")
            val fsOid = container.fsOids.getOrNull(volumeIndex)
                ?: throw IOException("APFS bölümü (#$volumeIndex) bulunamadı.")
            val apsbPaddr = lookupOmapBTree(container.omapTreePaddr, fsOid) { p ->
                readRawBlock(device, container.blockSize, p)
            } ?: throw IOException("APFS bölüm süper bloğu (APSB) çözülemedi.")

            val apsb = readRawBlock(device, container.blockSize, apsbPaddr)
            if (String(apsb, 32, 4, StandardCharsets.US_ASCII) != "APSB") {
                throw IOException("Bozuk APFS bölüm başlığı (APSB imzası yok).")
            }

            val incompatFeatures = DiskCryptoEngine.readLeLong(apsb, APSB_OFFSET_INCOMPAT_FEATURES)
            val fsFlags = DiskCryptoEngine.readLeLong(apsb, APSB_OFFSET_FS_FLAGS)
            val isEncrypted = (fsFlags and APFS_FS_UNENCRYPTED) == 0L
            val oneKeyMode = (fsFlags and APFS_FS_ONEKEY) != 0L
            val useHashedDirRecs = (incompatFeatures and (APFS_INCOMPAT_CASE_INSENSITIVE or APFS_INCOMPAT_NORMALIZATION_INSENSITIVE)) != 0L
            val omapOid = DiskCryptoEngine.readLeLong(apsb, APSB_OFFSET_OMAP_OID)
            val rootTreeOid = DiskCryptoEngine.readLeLong(apsb, APSB_OFFSET_ROOT_TREE_OID)
            val volUuid = apsb.copyOfRange(APSB_OFFSET_VOL_UUID, APSB_OFFSET_VOL_UUID + 16)
            val volName = readCString(apsb, APSB_OFFSET_VOLNAME, 256).ifBlank { "APFS Disk" }

            var xtsK1: ByteArray? = null
            var xtsK2: ByteArray? = null
            var detectedXtsUnitSize = 512
            var omapBlock = readRawBlock(device, container.blockSize, omapOid)

            if (isEncrypted) {
                if (password.isNullOrEmpty()) {
                    throw IOException("Bu APFS bölümü şifreli. Kilidi açmak için parolanızı girin.")
                }
                val unlocked = unlockApfsVek(device, container, volUuid, password)
                val vek = unlocked.vek
                detectedXtsUnitSize = unlocked.xtsUnitSize
                // Standard APFS AES-128-XTS uses 32-byte split VEK (K1 = VEK[0..15], K2 = VEK[16..31])
                // or 16-byte VEK (K1 = VEK[0..15], K2 = SHA256(K1)[0..15]). Verify via Fletcher-64!
                val candidatePairs = buildList {
                    if (vek.size >= 32) {
                        add(vek.copyOfRange(0, 16) to vek.copyOfRange(16, 32))
                        val k1 = vek.copyOfRange(0, 16)
                        add(k1 to DiskCryptoEngine.sha256(k1).copyOfRange(0, 16))
                        add(k1 to k1)
                    } else if (vek.size >= 16) {
                        val k1 = vek.copyOfRange(0, 16)
                        add(k1 to DiskCryptoEngine.sha256(k1).copyOfRange(0, 16))
                        add(k1 to k1)
                    }
                }
                if (candidatePairs.isEmpty()) {
                    throw IOException("Çözülen APFS VEK anahtarı geçersiz uzunlukta (${vek.size} bayt).")
                }

                // 1. Check whether the volume OMAP block itself is encrypted
                var verifiedPair: Pair<ByteArray, ByteArray>? = null
                if (!DiskCryptoEngine.verifyApfsFletcher64(omapBlock)) {
                    for (pair in candidatePairs) {
                        val dec = decryptBlockWithKeys(omapBlock, container.blockSize, omapOid, pair.first, pair.second, detectedXtsUnitSize)
                        if (DiskCryptoEngine.verifyApfsFletcher64(dec)) {
                            verifiedPair = pair
                            omapBlock = dec
                            break
                        }
                    }
                }

                val volOmapTreePaddr = DiskCryptoEngine.readLeLong(omapBlock, 48)

                // 2. If OMAP was unencrypted (common on macOS APFS Encrypted drives), verify the VEK
                //    key pair directly against the encrypted FS Root B-tree block via Fletcher-64!
                if (verifiedPair == null && volOmapTreePaddr > 0L) {
                    val fsRootPaddr = lookupOmapBTree(volOmapTreePaddr, rootTreeOid) { p ->
                        val rawNode = readRawBlock(device, container.blockSize, p)
                        if (DiskCryptoEngine.verifyApfsFletcher64(rawNode)) {
                            rawNode
                        } else {
                            candidatePairs.firstNotNullOfOrNull { (k1, k2) ->
                                val d = decryptBlockWithKeys(rawNode, container.blockSize, p, k1, k2, detectedXtsUnitSize)
                                if (DiskCryptoEngine.verifyApfsFletcher64(d)) {
                                    verifiedPair = k1 to k2
                                    d
                                } else null
                            } ?: rawNode
                        }
                    }
                    if (verifiedPair == null && fsRootPaddr != null) {
                        val rawFsRoot = readRawBlock(device, container.blockSize, fsRootPaddr)
                        if (!DiskCryptoEngine.verifyApfsFletcher64(rawFsRoot)) {
                            verifiedPair = candidatePairs.firstOrNull { (k1, k2) ->
                                val dec = decryptBlockWithKeys(rawFsRoot, container.blockSize, fsRootPaddr, k1, k2, detectedXtsUnitSize)
                                DiskCryptoEngine.verifyApfsFletcher64(dec)
                            }
                        }
                    }
                }

                val chosen = verifiedPair ?: candidatePairs.first()
                xtsK1 = chosen.first
                xtsK2 = chosen.second
            }

            val volOmapTreePaddr = DiskCryptoEngine.readLeLong(omapBlock, 48)

            return ApfsEncryptedVolume(
                device = device,
                blockSize = container.blockSize,
                volumeName = volName,
                isEncrypted = isEncrypted,
                volOmapRootPaddr = volOmapTreePaddr,
                fsRootTreeOid = rootTreeOid,
                xtsKey1 = xtsK1,
                xtsKey2 = xtsK2,
                oneKeyMode = oneKeyMode,
                useHashedDirRecs = useHashedDirRecs,
                xtsUnitSize = detectedXtsUnitSize
            )
        }

        private data class UnlockedVekResult(
            val vek: ByteArray,
            val xtsUnitSize: Int
        )

        private data class DecryptedKeybag(
            val bytes: ByteArray,
            val xtsUnitSize: Int,
            val checksumValid: Boolean
        )

        private fun unlockApfsVek(
            device: BlockDevice,
            container: ContainerInfo,
            volUuid: ByteArray,
            password: String
        ): UnlockedVekResult {
            if (container.keylockerStart <= 0L || container.keylockerCount <= 0L) {
                throw IOException("APFS Container Keybag (nx_keylocker) bulunamadı.")
            }

            // 1. Decrypt Container Keybag using AES-128-XTS with (nx_uuid, nx_uuid), verifying Fletcher-64
            val containerKb = decryptKeybagRange(
                device = device,
                blockSize = container.blockSize,
                startPaddr = container.keylockerStart,
                blockCount = container.keylockerCount,
                uuid16 = container.nxUuid
            )
            val containerEntries = parseKeybagEntries(containerKb.bytes)

            val wrappedVekBlob = containerEntries.firstOrNull {
                it.uuid.contentEquals(volUuid) && it.tag == KB_TAG_VOLUME_KEY
            }?.data ?: containerEntries.singleOrNull {
                it.tag == KB_TAG_VOLUME_KEY && container.fsOids.size == 1
            }?.data ?: run {
                val kbVer = if (containerKb.bytes.size >= 34) DiskCryptoEngine.readLeUShort(containerKb.bytes, 32) else -1
                val kbNKeys = if (containerKb.bytes.size >= 36) DiskCryptoEngine.readLeUShort(containerKb.bytes, 34) else -1
                val tagList = containerEntries.joinToString(",") { it.tag.toString() }
                throw IOException(
                    "APFS bölüm anahtarı (VEK) konteyner keybag içinde bulunamadı " +
                        "(chk=${containerKb.checksumValid}, v=$kbVer, n=$kbNKeys, tags=[$tagList], u=${containerKb.xtsUnitSize})."
                )
            }

            val volKeybagPrange = containerEntries.firstOrNull {
                it.uuid.contentEquals(volUuid) && it.tag == KB_TAG_VOLUME_UNLOCK_RECORDS
            }?.data ?: containerEntries.singleOrNull {
                it.tag == KB_TAG_VOLUME_UNLOCK_RECORDS && container.fsOids.size == 1
            }?.data ?: throw IOException("APFS bölüm kilit açma kaydı (Volume Keybag) bulunamadı.")

            if (volKeybagPrange.size < 16) {
                throw IOException("Geçersiz APFS Volume Keybag adres aralığı.")
            }
            val volKbStart = DiskCryptoEngine.readLeLong(volKeybagPrange, 0)
            val volKbCount = DiskCryptoEngine.readLeLong(volKeybagPrange, 8)

            // 2. Decrypt Volume Keybag using AES-128-XTS with (volUuid, volUuid)
            val volKb = decryptKeybagRange(
                device = device,
                blockSize = container.blockSize,
                startPaddr = volKbStart,
                blockCount = volKbCount,
                uuid16 = volUuid,
                preferredUnitSize = containerKb.xtsUnitSize
            )
            val volEntries = parseKeybagEntries(volKb.bytes)
                .filter { it.tag == KB_TAG_VOLUME_UNLOCK_RECORDS }

            if (volEntries.isEmpty()) {
                throw IOException("APFS parola koruyucusu bulunamadı (yalnızca parola ile korunan APFS diskleri açılabilir).")
            }

            // 3. Extract wrapped VEK (24 or 40-byte RFC 3394 blob) from DER container blob
            val wrappedVek = extractDerTagBytes(wrappedVekBlob, 0x83)
                ?: extractDerTagBytes(wrappedVekBlob, 0x81)
                ?: throw IOException("APFS şifreli VEK yapısı çözümlenemedi.")

            // 4. Try each password KEK record in Volume Keybag
            val passChars = password.toCharArray()
            try {
                for (entry in volEntries) {
                    val wrappedKek = extractDerTagBytes(entry.data, 0x83) ?: continue
                    val iterBytes = extractDerTagBytes(entry.data, 0x84) ?: continue
                    val salt = extractDerTagBytes(entry.data, 0x85) ?: continue
                    val iterations = bytesToBigEndianInt(iterBytes)
                    if (iterations <= 0 || iterations > 5_000_000 || salt.size < 8) continue

                    val derivedKey = DiskCryptoEngine.pbkdf2HmacSha256(
                        password = passChars,
                        salt = salt,
                        iterations = iterations,
                        keyLengthBytes = 32
                    )
                    val unwrappedKek = DiskCryptoEngine.aesKeyUnwrapRfc3394(derivedKey, wrappedKek)
                        ?: DiskCryptoEngine.aesKeyUnwrapRfc3394(derivedKey.copyOfRange(0, 16), wrappedKek)
                        ?: continue

                    val unwrappedVek = DiskCryptoEngine.aesKeyUnwrapRfc3394(unwrappedKek, wrappedVek)
                        ?: if (unwrappedKek.size > 16) {
                            DiskCryptoEngine.aesKeyUnwrapRfc3394(unwrappedKek.copyOfRange(0, 16), wrappedVek)
                        } else null

                    if (unwrappedVek != null) {
                        return UnlockedVekResult(
                            vek = unwrappedVek,
                            xtsUnitSize = containerKb.xtsUnitSize
                        )
                    }
                }
            } finally {
                passChars.fill('\u0000')
            }

            throw IOException("APFS parolası hatalı. Lütfen parolanızı kontrol edip tekrar deneyin.")
        }

        private fun decryptKeybagRange(
            device: BlockDevice,
            blockSize: Int,
            startPaddr: Long,
            blockCount: Long,
            uuid16: ByteArray,
            preferredUnitSize: Int = 512
        ): DecryptedKeybag {
            val count = blockCount.coerceIn(1L, 16L).toInt()
            val raw0 = readRawBlock(device, blockSize, startPaddr)

            // Auto-detect exact XTS encryption unit size (512B standard vs 4KB native vs plaintext)
            // using the 64-bit APFS Fletcher-64 checksum and kb_locker_t version == 2.
            val candidateModes = buildList {
                add(preferredUnitSize to true)
                if (preferredUnitSize != 512) add(512 to true)
                if (blockSize > 512 && preferredUnitSize != blockSize) add(blockSize to true)
                add(512 to false) // unencrypted fallback
            }

            var chosenUnitSize = preferredUnitSize
            var chosenEncrypted = true
            var checksumValid = false
            var firstBlockDec: ByteArray? = null

            for ((unitSize, encrypted) in candidateModes) {
                val cand = if (encrypted) {
                    decryptBlockWithKeys(raw0, blockSize, startPaddr, uuid16, uuid16, unitSize)
                } else {
                    raw0
                }
                val fletcherOk = DiskCryptoEngine.verifyApfsFletcher64(cand)
                val verOk = cand.size >= 34 && DiskCryptoEngine.readLeUShort(cand, 32) == 2
                if (fletcherOk && verOk) {
                    chosenUnitSize = unitSize
                    chosenEncrypted = encrypted
                    checksumValid = true
                    firstBlockDec = cand
                    break
                }
                if (firstBlockDec == null) {
                    firstBlockDec = cand
                }
            }

            val out = ByteArray(count * blockSize)
            System.arraycopy(firstBlockDec ?: raw0, 0, out, 0, blockSize)
            for (b in 1 until count) {
                val paddr = startPaddr + b.toLong()
                val raw = readRawBlock(device, blockSize, paddr)
                val dec = if (chosenEncrypted) {
                    decryptBlockWithKeys(raw, blockSize, paddr, uuid16, uuid16, chosenUnitSize)
                } else {
                    raw
                }
                System.arraycopy(dec, 0, out, b * blockSize, blockSize)
            }
            return DecryptedKeybag(
                bytes = out,
                xtsUnitSize = chosenUnitSize,
                checksumValid = checksumValid
            )
        }

        private fun decryptBlockWithKeys(
            raw: ByteArray,
            blockSize: Int,
            cryptoBlockId: Long,
            k1: ByteArray,
            k2: ByteArray,
            xtsUnitSize: Int = 512
        ): ByteArray {
            val decCipher = Cipher.getInstance("AES/ECB/NoPadding").apply {
                init(Cipher.DECRYPT_MODE, SecretKeySpec(k1, "AES"))
            }
            val tweakCipher = Cipher.getInstance("AES/ECB/NoPadding").apply {
                init(Cipher.ENCRYPT_MODE, SecretKeySpec(k2, "AES"))
            }
            val unitSize = xtsUnitSize.coerceIn(512, raw.size)
            val csFactor = (blockSize / unitSize).coerceAtLeast(1).toLong()
            val out = ByteArray(raw.size)
            val units = raw.size / unitSize
            val baseTweak = cryptoBlockId * csFactor
            for (s in 0 until units) {
                val dec = DiskCryptoEngine.aesXtsDecryptUnitWithCiphers(
                    decDataCipher = decCipher,
                    encTweakCipher = tweakCipher,
                    tweakValue = baseTweak + s.toLong(),
                    ciphertext = raw,
                    offset = s * unitSize,
                    length = unitSize
                )
                System.arraycopy(dec, 0, out, s * unitSize, unitSize)
            }
            return out
        }

        internal data class KeybagEntry(val uuid: ByteArray, val tag: Int, val data: ByteArray)

        internal fun parseKeybagEntries(kbBlock: ByteArray): List<KeybagEntry> {
            if (kbBlock.size < 48) return emptyList()
            // Skip 32-byte obj_phys_t header -> kb_locker_t starts at offset 32
            val version = DiskCryptoEngine.readLeUShort(kbBlock, 32)
            if (version != 2) return emptyList()
            val nKeys = DiskCryptoEngine.readLeUShort(kbBlock, 34)
            var pos = 48 // 32 (obj_phys_t) + 16 (kb_locker_t header)
            val entries = mutableListOf<KeybagEntry>()

            for (i in 0 until nKeys) {
                if (pos + 24 > kbBlock.size) break
                val uuid = kbBlock.copyOfRange(pos, pos + 16)
                val tag = DiskCryptoEngine.readLeUShort(kbBlock, pos + 16)
                val keyLen = DiskCryptoEngine.readLeUShort(kbBlock, pos + 18)
                val dataStart = pos + 24
                if (dataStart + keyLen > kbBlock.size) break
                val data = kbBlock.copyOfRange(dataStart, dataStart + keyLen)
                entries.add(KeybagEntry(uuid, tag, data))
                // Every keybag_entry_t MUST start on a 16-byte boundary:
                // header is 24 bytes (not a multiple of 16), so align (dataStart + keyLen) to 16 bytes!
                val entryEnd = dataStart + keyLen
                pos = ((entryEnd + 15) / 16) * 16
            }
            return entries
        }

        /**
         * Recursively searches an Apple DER-encoded ASN.1 blob for a context-specific tag (e.g. 0x83, 0x84, 0x85).
         */
        fun extractDerTagBytes(der: ByteArray, targetTag: Int, start: Int = 0, end: Int = der.size): ByteArray? {
            var pos = start
            while (pos + 2 <= end) {
                val tag = der[pos].toInt() and 0xFF
                pos++
                val lenByte = der[pos].toInt() and 0xFF
                pos++
                val len = if ((lenByte and 0x80) == 0) {
                    lenByte
                } else {
                    val numBytes = lenByte and 0x7F
                    if (numBytes == 0 || numBytes > 4 || pos + numBytes > end) return null
                    var acc = 0
                    repeat(numBytes) {
                        acc = (acc shl 8) or (der[pos++].toInt() and 0xFF)
                    }
                    acc
                }
                if (len < 0 || pos + len > end) return null
                if (tag == targetTag) {
                    return der.copyOfRange(pos, pos + len)
                }
                // Constructed tag (bit 5 set, e.g. SEQUENCE 0x30 or constructed [n] 0xA0..0xAF) -> recurse
                if ((tag and 0x20) != 0) {
                    val nested = extractDerTagBytes(der, targetTag, pos, pos + len)
                    if (nested != null) return nested
                }
                pos += len
            }
            return null
        }

        private fun bytesToBigEndianInt(bytes: ByteArray): Int {
            var v = 0
            for (b in bytes) {
                v = (v shl 8) or (b.toInt() and 0xFF)
            }
            return v
        }

        private fun readLatestContainerSuperblock(device: BlockDevice): ContainerInfo? {
            val block0 = runCatching { device.readExact(0L, 4096) }.getOrNull() ?: return null
            if (block0.size < 1320 || String(block0, 32, 4, StandardCharsets.US_ASCII) != "NXSB") {
                return null
            }
            val blockSize = DiskCryptoEngine.readLeInt(block0, 36).takeIf { it in 4096..65536 } ?: 4096
            var bestBlock = if (blockSize == 4096) block0 else readRawBlock(device, blockSize, 0L)
            var bestXid = DiskCryptoEngine.readLeLong(bestBlock, 16)

            // Scan checkpoint descriptor area for the latest NXSB with highest o_xid
            val xpDescBlocks = DiskCryptoEngine.readLeInt(bestBlock, 104)
            val xpDescBase = DiskCryptoEngine.readLeLong(bestBlock, 112)
            if ((xpDescBlocks and Int.MIN_VALUE) == 0 && xpDescBlocks in 1..4096 && xpDescBase > 0L) {
                for (i in 0 until minOf(xpDescBlocks, 256)) {
                    val cand = runCatching { readRawBlock(device, blockSize, xpDescBase + i.toLong()) }.getOrNull()
                        ?: continue
                    if (cand.size >= 1320 &&
                        String(cand, 32, 4, StandardCharsets.US_ASCII) == "NXSB" &&
                        DiskCryptoEngine.verifyApfsFletcher64(cand)
                    ) {
                        val xid = DiskCryptoEngine.readLeLong(cand, 16)
                        if (xid >= bestXid) {
                            bestXid = xid
                            bestBlock = cand
                        }
                    }
                }
            }

            val nxUuid = bestBlock.copyOfRange(72, 88)
            val nxOmapPaddr = DiskCryptoEngine.readLeLong(bestBlock, 160)
            val omapBlock = readRawBlock(device, blockSize, nxOmapPaddr)
            val omapTreePaddr = DiskCryptoEngine.readLeLong(omapBlock, 48)

            val fsOids = mutableListOf<Long>()
            for (i in 0 until 100) {
                val oid = DiskCryptoEngine.readLeLong(bestBlock, 184 + i * 8)
                if (oid != 0L) fsOids.add(oid)
            }
            val keylockerStart = DiskCryptoEngine.readLeLong(bestBlock, 1296)
            val keylockerCount = DiskCryptoEngine.readLeLong(bestBlock, 1304)

            return ContainerInfo(
                blockSize = blockSize,
                nxUuid = nxUuid,
                omapTreePaddr = omapTreePaddr,
                keylockerStart = keylockerStart,
                keylockerCount = keylockerCount,
                fsOids = fsOids
            )
        }

        private fun lookupOmapBTree(
            rootPaddr: Long,
            targetOid: Long,
            readNode: (Long) -> ByteArray
        ): Long? {
            var currentPaddr = rootPaddr
            repeat(16) {
                val block = readNode(currentPaddr)
                val node = parseBTreeNode(block, block.size) ?: return null
                if (node.isLeaf) {
                    var bestPaddr: Long? = null
                    var bestXid = -1L
                    for (kv in node.entries) {
                        if (kv.key.size < 16 || kv.value.size < 16) continue
                        val oid = DiskCryptoEngine.readLeLong(kv.key, 0)
                        val xid = DiskCryptoEngine.readLeLong(kv.key, 8)
                        if (oid == targetOid && xid >= bestXid) {
                            bestXid = xid
                            bestPaddr = DiskCryptoEngine.readLeLong(kv.value, 8)
                        }
                    }
                    return bestPaddr
                } else {
                    var chosenChild: Long? = null
                    for (kv in node.entries) {
                        if (kv.key.size < 8 || kv.value.size < 8) continue
                        val oid = DiskCryptoEngine.readLeLong(kv.key, 0)
                        if (java.lang.Long.compareUnsigned(oid, targetOid) <= 0) {
                            chosenChild = DiskCryptoEngine.readLeLong(kv.value, 0)
                        } else {
                            break
                        }
                    }
                    currentPaddr = chosenChild ?: return null
                }
            }
            return null
        }

        private fun parseBTreeNode(block: ByteArray, blockSize: Int): BTreeNode? {
            if (block.size < 64) return null
            val flags = DiskCryptoEngine.readLeUShort(block, 32)
            val nKeys = DiskCryptoEngine.readLeInt(block, 36)
            val tocOff = DiskCryptoEngine.readLeUShort(block, 40)
            val tocLen = DiskCryptoEngine.readLeUShort(block, 42)
            val isRoot = (flags and BTNODE_ROOT) != 0
            val isLeaf = (flags and BTNODE_LEAF) != 0
            val fixedKv = (flags and BTNODE_FIXED_KV_SIZE) != 0

            val tocStart = 56 + tocOff
            val keyAreaStart = tocStart + tocLen
            val valAreaEnd = if (isRoot) blockSize - 40 else blockSize

            val fixedKeySize = if (fixedKv) 16 else 0
            val fixedValSize = if (fixedKv) (if (isLeaf) 16 else 8) else 0

            val entries = ArrayList<BTreeKv>(nKeys.coerceIn(0, 512))
            for (i in 0 until nKeys) {
                if (fixedKv) {
                    val entryOff = tocStart + i * 4
                    if (entryOff + 4 > block.size) break
                    val kOff = DiskCryptoEngine.readLeUShort(block, entryOff)
                    val vOff = DiskCryptoEngine.readLeUShort(block, entryOff + 2)
                    val kStart = keyAreaStart + kOff
                    val vStart = valAreaEnd - vOff
                    if (kStart + fixedKeySize > block.size || vStart < 0 || vStart + fixedValSize > block.size) continue
                    entries.add(
                        BTreeKv(
                            key = block.copyOfRange(kStart, kStart + fixedKeySize),
                            value = block.copyOfRange(vStart, vStart + fixedValSize)
                        )
                    )
                } else {
                    val entryOff = tocStart + i * 8
                    if (entryOff + 8 > block.size) break
                    val kOff = DiskCryptoEngine.readLeUShort(block, entryOff)
                    val kLen = DiskCryptoEngine.readLeUShort(block, entryOff + 2)
                    val vOff = DiskCryptoEngine.readLeUShort(block, entryOff + 4)
                    val vLen = DiskCryptoEngine.readLeUShort(block, entryOff + 6)
                    val kStart = keyAreaStart + kOff
                    val vStart = valAreaEnd - vOff
                    if (kStart + kLen > block.size || vStart < 0 || vStart + vLen > block.size) continue
                    entries.add(
                        BTreeKv(
                            key = block.copyOfRange(kStart, kStart + kLen),
                            value = block.copyOfRange(vStart, vStart + vLen)
                        )
                    )
                }
            }
            return BTreeNode(isLeaf = isLeaf, entries = entries)
        }

        private fun readRawBlock(device: BlockDevice, blockSize: Int, paddr: Long): ByteArray {
            return device.readExact(paddr * blockSize.toLong(), blockSize)
        }

        private fun readCString(data: ByteArray, offset: Int, maxLen: Int): String {
            var len = 0
            while (len < maxLen && offset + len < data.size && data[offset + len] != 0.toByte()) {
                len++
            }
            return String(data, offset, len, StandardCharsets.UTF_8).trim()
        }
    }
}
