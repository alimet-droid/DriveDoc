package com.example.data.sources.usb

import java.io.IOException
import java.nio.charset.StandardCharsets
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec

data class BitLockerHeaderInfo(
    val description: String,
    val cipherName: String,
    val hasPasswordProtector: Boolean,
    val hasRecoveryProtector: Boolean
)

/**
 * Pure-Kotlin Windows BitLocker & BitLocker To Go (`-FVE-FS-`) volume unlocker and
 * on-the-fly sector decryption [BlockDevice].
 *
 * Supports:
 * - User password & 48-digit BitLocker Recovery Password (`XXXXXX-XXXXXX-...`)
 * - 1,048,576-round SHA-256 key stretching + AES-CCM-256 VMK/FVEK unwrapping
 * - AES-128-XTS, AES-256-XTS, AES-128-CBC, AES-256-CBC, and legacy Elephant Diffuser
 * - Automatic boot-sector / metadata-area restoration so inner exFAT, FAT32, and NTFS
 *   filesystems mount transparently.
 */
object BitLockerVolume {

    private const val ENTRY_TYPE_VMK = 0x0002
    private const val ENTRY_TYPE_FVEK = 0x0003
    private const val ENTRY_TYPE_DESCRIPTION = 0x0007
    private const val ENTRY_TYPE_VOLUME_HEADER = 0x000B

    private const val DATUM_TYPE_STRETCH_KEY = 0x0003
    private const val DATUM_TYPE_AES_CCM = 0x0005
    private const val DATUM_TYPE_VMK = 0x0008

    private const val PROTECTION_RECOVERY_PASSWORD = 0x0800
    private const val PROTECTION_PASSWORD = 0x2000

    private const val CIPHER_AES_128_CBC_DIFFUSER = 0x8000
    private const val CIPHER_AES_256_CBC_DIFFUSER = 0x8001
    private const val CIPHER_AES_128_CBC = 0x8002
    private const val CIPHER_AES_256_CBC = 0x8003
    private const val CIPHER_AES_128_XTS = 0x8004
    private const val CIPHER_AES_256_XTS = 0x8005

    private data class FveMetadata(
        val sectorSize: Int,
        val encMethod: Int,
        val description: String,
        val backupHeaderOffset: Long,
        val backupHeaderSectorCount: Int,
        val metadataBlockOffsets: List<Long>,
        val metadataBlockSize: Int,
        val vmkProtectors: List<VmkProtector>,
        val encryptedFvek: AesCcmBlob?
    )

    private data class VmkProtector(
        val protectionType: Int,
        val salt16: ByteArray,
        val encryptedVmk: AesCcmBlob
    )

    private data class AesCcmBlob(
        val nonce12: ByteArray,
        val mac16: ByteArray,
        val ciphertext: ByteArray
    )

    fun inspectHeader(partition: BlockDevice): BitLockerHeaderInfo? {
        val meta = runCatching { readFveMetadata(partition) }.getOrNull() ?: return null
        return BitLockerHeaderInfo(
            description = meta.description,
            cipherName = cipherDisplayName(meta.encMethod),
            hasPasswordProtector = meta.vmkProtectors.any { it.protectionType == PROTECTION_PASSWORD },
            hasRecoveryProtector = meta.vmkProtectors.any { it.protectionType == PROTECTION_RECOVERY_PASSWORD }
        )
    }

    /**
     * Unlocks a BitLocker / BitLocker To Go partition using either the user's password or a
     * 48-digit BitLocker Recovery Password, then mounts the decrypted inner filesystem
     * (exFAT, FAT32, or NTFS).
     */
    @Throws(IOException::class)
    fun unlockAndMount(
        partition: BlockDevice,
        passwordOrRecoveryKey: String
    ): VirtualUsbFileSystem {
        val trimmed = passwordOrRecoveryKey.trim()
        if (trimmed.isEmpty()) {
            throw IOException("BitLocker parolasını veya 48 haneli kurtarma anahtarını girin.")
        }

        val meta = readFveMetadata(partition)
            ?: throw IOException("Geçerli BitLocker (-FVE-FS-) meta verisi okunamadı.")

        if (meta.vmkProtectors.isEmpty()) {
            throw IOException("Bu BitLocker diskinde parola veya kurtarma anahtarı koruyucusu bulunamadı (yalnızca TPM korumalı olabilir).")
        }
        val fvekBlob = meta.encryptedFvek
            ?: throw IOException("BitLocker FVEK şifreleme anahtarı meta veride bulunamadı.")

        // Determine whether input is a 48-digit recovery password or user password
        val recoveryHash = DiskCryptoEngine.bitLockerRecoveryPasswordInitialHash(trimmed)
        val passwordHash = DiskCryptoEngine.bitLockerPasswordInitialHash(trimmed)

        var unwrappedVmk: ByteArray? = null
        // 1. Try Recovery Password protectors first if input matches 48-digit BitLocker format
        if (recoveryHash != null) {
            for (prot in meta.vmkProtectors.filter { it.protectionType == PROTECTION_RECOVERY_PASSWORD }) {
                val stretched = DiskCryptoEngine.bitLockerStretchHash(recoveryHash, prot.salt16)
                val dec = DiskCryptoEngine.aesCcmDecrypt(
                    key = stretched,
                    nonce12 = prot.encryptedVmk.nonce12,
                    ciphertext = prot.encryptedVmk.ciphertext,
                    mac16 = prot.encryptedVmk.mac16
                )
                val vmk = extractKeyFromDatum(dec)
                if (vmk != null) {
                    unwrappedVmk = vmk
                    break
                }
            }
        }

        // 2. Try User Password protectors
        if (unwrappedVmk == null) {
            for (prot in meta.vmkProtectors.filter { it.protectionType == PROTECTION_PASSWORD }) {
                val stretched = DiskCryptoEngine.bitLockerStretchHash(passwordHash, prot.salt16)
                val dec = DiskCryptoEngine.aesCcmDecrypt(
                    key = stretched,
                    nonce12 = prot.encryptedVmk.nonce12,
                    ciphertext = prot.encryptedVmk.ciphertext,
                    mac16 = prot.encryptedVmk.mac16
                )
                val vmk = extractKeyFromDatum(dec)
                if (vmk != null) {
                    unwrappedVmk = vmk
                    break
                }
            }
        }

        val vmk = unwrappedVmk
            ?: throw IOException("BitLocker parolası veya 48 haneli kurtarma anahtarı hatalı.")

        // 3. Unwrap FVEK using VMK via AES-CCM-256
        val decFvekDatum = DiskCryptoEngine.aesCcmDecrypt(
            key = vmk,
            nonce12 = fvekBlob.nonce12,
            ciphertext = fvekBlob.ciphertext,
            mac16 = fvekBlob.mac16
        ) ?: throw IOException("BitLocker FVEK anahtarı çözülemedi.")

        val (fvekEncMethod, fvekRaw) = extractFvekFromDatum(decFvekDatum)
            ?: throw IOException("BitLocker FVEK anahtar yapısı geçersiz.")

        val effectiveCipher = if (fvekEncMethod in 0x8000..0x8006) fvekEncMethod else meta.encMethod
        val decryptedBlockDevice = BitLockerDecryptedBlockDevice(
            encryptedPartition = partition,
            sectorSize = meta.sectorSize,
            cipherMethod = effectiveCipher,
            fvekRaw = fvekRaw,
            backupHeaderOffset = meta.backupHeaderOffset,
            backupHeaderSectorCount = meta.backupHeaderSectorCount
        )

        val volTitle = meta.description.ifBlank { "BitLocker Disk" }
        return FatExfatNtfsReader.open(
            device = decryptedBlockDevice,
            fallbackName = volTitle,
            formatPrefix = "BitLocker • "
        )
    }

    private fun extractKeyFromDatum(decryptedDatum: ByteArray?): ByteArray? {
        if (decryptedDatum == null || decryptedDatum.size < 44) return null
        // Datum header is 8 bytes + 4 bytes (encMethod + flags) = 12 bytes before 32-byte key
        return decryptedDatum.copyOfRange(12, 44)
    }

    private fun extractFvekFromDatum(decryptedDatum: ByteArray): Pair<Int, ByteArray>? {
        if (decryptedDatum.size < 28) return null
        val encMethod = DiskCryptoEngine.readLeUShort(decryptedDatum, 8)
        val keyBytes = decryptedDatum.copyOfRange(12, decryptedDatum.size)
        return encMethod to keyBytes
    }

    private fun readFveMetadata(partition: BlockDevice): FveMetadata? {
        val boot = partition.readExact(0L, 512)
        if (String(boot, 3, 8, StandardCharsets.US_ASCII) != "-FVE-FS-") return null

        val sectorSize = DiskCryptoEngine.readLeUShort(boot, 11).takeIf { it in 512..4096 } ?: 512

        // BitLocker To Go / Windows 7+ stores 3 FVE metadata offsets in the boot sector:
        // Standard NTFS/FAT32 BitLocker: offsets at 0xB0, 0xB8, 0xC0 (v2) or 0x1A0, 0x1A8, 0x1B0 (exFAT/To Go)
        val candidateOffsets = mutableListOf<Long>()
        val offsetPositions = listOf(0xB0, 0xB8, 0xC0, 0x1A0, 0x1A8, 0x1B0, 0x190, 0x198)
        for (pos in offsetPositions) {
            if (pos + 8 <= boot.size) {
                val off = DiskCryptoEngine.readLeLong(boot, pos)
                if (off > 0L && off < partition.sizeBytes - 64 && off % sectorSize == 0L) {
                    candidateOffsets.add(off)
                }
            }
        }

        // Also check Windows 7/8/10 NTFS standard pointer at offset 0x0E0/0x100 if needed
        for (metaOffset in candidateOffsets.distinct()) {
            val parsed = runCatching { parseMetadataBlockAt(partition, metaOffset, sectorSize) }.getOrNull()
            if (parsed != null) return parsed
        }
        return null
    }

    private fun parseMetadataBlockAt(
        partition: BlockDevice,
        metaOffset: Long,
        sectorSize: Int
    ): FveMetadata? {
        val header = partition.readExact(metaOffset, 128)
        if (String(header, 0, 8, StandardCharsets.US_ASCII) != "-FVE-FS-") return null

        val version = DiskCryptoEngine.readLeUShort(header, 10)
        val metaBlockSize = if (version >= 2) {
            DiskCryptoEngine.readLeUShort(header, 8) * 16
        } else {
            DiskCryptoEngine.readLeUShort(header, 8)
        }.coerceIn(512, 65536)

        val block1 = DiskCryptoEngine.readLeLong(header, 0x20)
        val block2 = DiskCryptoEngine.readLeLong(header, 0x28)
        val block3 = DiskCryptoEngine.readLeLong(header, 0x30)

        // FVE Metadata header starts at offset 0x40 (64 bytes after block header)
        val fullMeta = partition.readExact(metaOffset, metaBlockSize)
        val fveHeaderOff = 64
        if (fveHeaderOff + 48 > fullMeta.size) return null

        val usedMetaSize = DiskCryptoEngine.readLeInt(fullMeta, fveHeaderOff).coerceIn(48, fullMeta.size - fveHeaderOff)
        val encMethod = DiskCryptoEngine.readLeUShort(fullMeta, fveHeaderOff + 32)

        val vmkProtectors = mutableListOf<VmkProtector>()
        var encryptedFvek: AesCcmBlob? = null
        var description = ""
        var backupHeaderOffset = 0L
        var backupHeaderSectors = 16

        var pos = fveHeaderOff + 48
        val endPos = (fveHeaderOff + usedMetaSize).coerceAtMost(fullMeta.size)
        while (pos + 8 <= endPos) {
            val entrySize = DiskCryptoEngine.readLeUShort(fullMeta, pos)
            val entryType = DiskCryptoEngine.readLeUShort(fullMeta, pos + 2)
            val valueType = DiskCryptoEngine.readLeUShort(fullMeta, pos + 4)
            if (entrySize < 8 || pos + entrySize > endPos) break

            when (entryType) {
                ENTRY_TYPE_VMK -> {
                    if (valueType == DATUM_TYPE_VMK && entrySize >= 36) {
                        val protType = DiskCryptoEngine.readLeUShort(fullMeta, pos + 34)
                        val nested = parseVmkSubDatums(fullMeta, pos + 36, pos + entrySize)
                        if (nested != null) {
                            vmkProtectors.add(
                                VmkProtector(
                                    protectionType = protType,
                                    salt16 = nested.first,
                                    encryptedVmk = nested.second
                                )
                            )
                        }
                    }
                }
                ENTRY_TYPE_FVEK -> {
                    if (valueType == DATUM_TYPE_AES_CCM && entrySize >= 36) {
                        encryptedFvek = parseAesCcmDatum(fullMeta, pos, entrySize)
                    }
                }
                ENTRY_TYPE_DESCRIPTION -> {
                    if (entrySize > 8) {
                        description = String(fullMeta, pos + 8, entrySize - 8, Charsets.UTF_16LE)
                            .trim('\u0000', ' ')
                    }
                }
                ENTRY_TYPE_VOLUME_HEADER -> {
                    if (entrySize >= 24) {
                        backupHeaderOffset = DiskCryptoEngine.readLeLong(fullMeta, pos + 8)
                        backupHeaderSectors = DiskCryptoEngine.readLeLong(fullMeta, pos + 16)
                            .toInt().coerceIn(1, 64)
                    }
                }
            }
            pos += entrySize
        }

        return FveMetadata(
            sectorSize = sectorSize,
            encMethod = encMethod,
            description = description,
            backupHeaderOffset = backupHeaderOffset,
            backupHeaderSectorCount = backupHeaderSectors,
            metadataBlockOffsets = listOf(block1, block2, block3).filter { it > 0L },
            metadataBlockSize = metaBlockSize,
            vmkProtectors = vmkProtectors,
            encryptedFvek = encryptedFvek
        )
    }

    private fun parseVmkSubDatums(
        buf: ByteArray,
        start: Int,
        end: Int
    ): Pair<ByteArray, AesCcmBlob>? {
        var salt: ByteArray? = null
        var ccm: AesCcmBlob? = null
        var pos = start
        while (pos + 8 <= end) {
            val size = DiskCryptoEngine.readLeUShort(buf, pos)
            val valType = DiskCryptoEngine.readLeUShort(buf, pos + 4)
            if (size < 8 || pos + size > end) break
            when (valType) {
                DATUM_TYPE_STRETCH_KEY -> {
                    // Stretch key datum: 8-byte header + 4-byte encMethod/flags + 16-byte salt + nested AES-CCM datum
                    if (size >= 28) {
                        salt = buf.copyOfRange(pos + 12, pos + 28)
                        if (size > 28) {
                            val inner = parseVmkSubDatums(buf, pos + 28, pos + size)
                            if (inner != null && ccm == null) ccm = inner.second
                        }
                    }
                }
                DATUM_TYPE_AES_CCM -> {
                    ccm = parseAesCcmDatum(buf, pos, size)
                }
            }
            pos += size
        }
        return if (salt != null && ccm != null) salt to ccm else null
    }

    private fun parseAesCcmDatum(buf: ByteArray, pos: Int, size: Int): AesCcmBlob? {
        // 8-byte datum header + 12-byte nonce + 16-byte MAC + ciphertext
        if (size < 36) return null
        val nonce = buf.copyOfRange(pos + 8, pos + 20)
        val mac = buf.copyOfRange(pos + 20, pos + 36)
        val ciphertext = buf.copyOfRange(pos + 36, pos + size)
        return AesCcmBlob(nonce, mac, ciphertext)
    }

    private fun cipherDisplayName(method: Int): String = when (method) {
        CIPHER_AES_128_XTS -> "BitLocker (AES-128-XTS)"
        CIPHER_AES_256_XTS -> "BitLocker (AES-256-XTS)"
        CIPHER_AES_128_CBC -> "BitLocker To Go (AES-128-CBC)"
        CIPHER_AES_256_CBC -> "BitLocker To Go (AES-256-CBC)"
        CIPHER_AES_128_CBC_DIFFUSER -> "BitLocker (AES-128-CBC + Diffuser)"
        CIPHER_AES_256_CBC_DIFFUSER -> "BitLocker (AES-256-CBC + Diffuser)"
        else -> "BitLocker Şifreli Disk"
    }

    /**
     * Random-access decrypted [BlockDevice] over a BitLocker-encrypted partition.
     */
    private class BitLockerDecryptedBlockDevice(
        private val encryptedPartition: BlockDevice,
        private val sectorSize: Int,
        private val cipherMethod: Int,
        private val fvekRaw: ByteArray,
        private val backupHeaderOffset: Long,
        private val backupHeaderSectorCount: Int
    ) : BlockDevice {
        override val blockSize: Int = sectorSize
        override val totalBlocks: Long = encryptedPartition.sizeBytes / sectorSize.toLong()

        private val backupAreaByteLen: Long = backupHeaderSectorCount.toLong() * sectorSize.toLong()
        private val xtsLock = Any()

        private val xtsDecCipher: Cipher?
        private val xtsTweakCipher: Cipher?
        private val cbcKey: ByteArray
        private val diffuserKey: ByteArray?

        init {
            when (cipherMethod) {
                CIPHER_AES_128_XTS -> {
                    val k1 = fvekRaw.copyOfRange(0, 16)
                    val k2 = if (fvekRaw.size >= 48) fvekRaw.copyOfRange(32, 48) else fvekRaw.copyOfRange(16, 32)
                    xtsDecCipher = Cipher.getInstance("AES/ECB/NoPadding").apply {
                        init(Cipher.DECRYPT_MODE, SecretKeySpec(k1, "AES"))
                    }
                    xtsTweakCipher = Cipher.getInstance("AES/ECB/NoPadding").apply {
                        init(Cipher.ENCRYPT_MODE, SecretKeySpec(k2, "AES"))
                    }
                    cbcKey = k1
                    diffuserKey = null
                }
                CIPHER_AES_256_XTS -> {
                    val k1 = fvekRaw.copyOfRange(0, 32)
                    val k2 = fvekRaw.copyOfRange(32, 64)
                    xtsDecCipher = Cipher.getInstance("AES/ECB/NoPadding").apply {
                        init(Cipher.DECRYPT_MODE, SecretKeySpec(k1, "AES"))
                    }
                    xtsTweakCipher = Cipher.getInstance("AES/ECB/NoPadding").apply {
                        init(Cipher.ENCRYPT_MODE, SecretKeySpec(k2, "AES"))
                    }
                    cbcKey = k1
                    diffuserKey = null
                }
                CIPHER_AES_128_CBC_DIFFUSER -> {
                    xtsDecCipher = null
                    xtsTweakCipher = null
                    cbcKey = fvekRaw.copyOfRange(0, 16)
                    diffuserKey = if (fvekRaw.size >= 64) fvekRaw.copyOfRange(32, 64) else null
                }
                CIPHER_AES_256_CBC_DIFFUSER -> {
                    xtsDecCipher = null
                    xtsTweakCipher = null
                    cbcKey = fvekRaw.copyOfRange(0, 32)
                    diffuserKey = if (fvekRaw.size >= 64) fvekRaw.copyOfRange(32, 64) else null
                }
                CIPHER_AES_128_CBC -> {
                    xtsDecCipher = null
                    xtsTweakCipher = null
                    cbcKey = fvekRaw.copyOfRange(0, 16)
                    diffuserKey = null
                }
                else -> {
                    xtsDecCipher = null
                    xtsTweakCipher = null
                    cbcKey = fvekRaw.copyOfRange(0, minOf(32, fvekRaw.size))
                    diffuserKey = null
                }
            }
        }

        override fun readAt(byteOffset: Long, dst: ByteArray, dstOffset: Int, length: Int): Int {
            if (byteOffset < 0L || byteOffset >= sizeBytes || length <= 0) return -1
            val toRead = minOf(length.toLong(), sizeBytes - byteOffset).toInt()
            var copied = 0
            var pos = byteOffset

            while (copied < toRead) {
                val sectorIdx = pos / sectorSize.toLong()
                val sectorLogicalOffset = sectorIdx * sectorSize.toLong()
                val offsetInSector = (pos - sectorLogicalOffset).toInt()

                // BitLocker relocates the original boot sectors to `backupHeaderOffset`
                val physicalReadOffset = if (backupHeaderOffset > 0L && sectorLogicalOffset < backupAreaByteLen) {
                    backupHeaderOffset + sectorLogicalOffset
                } else {
                    sectorLogicalOffset
                }

                val encSector = encryptedPartition.readExact(physicalReadOffset, sectorSize)
                val decSector = decryptSector(sectorLogicalOffset, encSector)

                val take = minOf(sectorSize - offsetInSector, toRead - copied)
                System.arraycopy(decSector, offsetInSector, dst, dstOffset + copied, take)
                copied += take
                pos += take
            }
            return copied
        }

        private fun decryptSector(logicalByteOffset: Long, encSector: ByteArray): ByteArray {
            val dCipher = xtsDecCipher
            val tCipher = xtsTweakCipher
            return when {
                dCipher != null && tCipher != null -> {
                    val sectorNumber = logicalByteOffset / sectorSize.toLong()
                    synchronized(xtsLock) {
                        DiskCryptoEngine.aesXtsDecryptUnitWithCiphers(
                            decDataCipher = dCipher,
                            encTweakCipher = tCipher,
                            tweakValue = sectorNumber,
                            ciphertext = encSector
                        )
                    }
                }
                diffuserKey != null -> {
                    DiskCryptoEngine.bitLockerElephantDecryptSector(
                        fvek = cbcKey,
                        diffuserKey = diffuserKey,
                        sectorByteOffset = logicalByteOffset,
                        ciphertext = encSector
                    )
                }
                else -> {
                    DiskCryptoEngine.bitLockerCbcDecryptSector(
                        fvek = cbcKey,
                        sectorByteOffset = logicalByteOffset,
                        ciphertext = encSector
                    )
                }
            }
        }

        override fun close() = Unit
    }
}
