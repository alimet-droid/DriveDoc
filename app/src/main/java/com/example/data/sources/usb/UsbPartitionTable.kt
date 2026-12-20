package com.example.data.sources.usb

import java.nio.charset.StandardCharsets

enum class UsbPartitionFormat {
    APFS_ENCRYPTED,
    APFS_UNENCRYPTED,
    BITLOCKER,
    EXFAT,
    FAT32,
    NTFS,
    UNKNOWN
}

data class UsbDiskPartition(
    val index: Int,
    val name: String,
    val startByteOffset: Long,
    val sizeBytes: Long,
    val format: UsbPartitionFormat,
    val requiresPassword: Boolean,
    val apfsVolumeIndex: Int = 0,
    val details: String = ""
)

/**
 * Parses GPT (`EFI PART`) and MBR partition tables from any [BlockDevice] and inspects
 * partition headers to detect APFS (Encrypted & Unencrypted), BitLocker / BitLocker To Go,
 * exFAT, FAT32, and NTFS volumes.
 */
object UsbPartitionTable {

    // Apple APFS GPT Type GUID: 7C3457EF-0000-11AA-AA11-00306543ECAC (mixed-endian bytes)
    private val APFS_GPT_TYPE_GUID = byteArrayOf(
        0xEF.toByte(), 0x57, 0x34, 0x7C,
        0x00, 0x00,
        0xAA.toByte(), 0x11,
        0xAA.toByte(), 0x11,
        0x00, 0x30, 0x65, 0x43, 0xEC.toByte(), 0xAC.toByte()
    )

    private val EFI_SYSTEM_GPT_GUID = byteArrayOf(
        0x28, 0x73, 0x2A, 0xC1.toByte(),
        0x1F, 0xF8.toByte(),
        0xD2.toByte(), 0x11,
        0xBA.toByte(), 0x4B,
        0x00, 0xA0.toByte(), 0xC9.toByte(), 0x3E, 0xC9.toByte(), 0x3B
    )

    fun scanPartitions(device: BlockDevice): List<UsbDiskPartition> {
        val rawSlices = mutableListOf<RawPartitionSlice>()
        val blockSize = device.blockSize.toLong()

        // 1. Check GPT header at LBA 1
        val gptHeader = runCatching { device.readExact(blockSize, 512) }.getOrNull()
        val hasGpt = gptHeader != null &&
            gptHeader.size >= 92 &&
            String(gptHeader, 0, 8, StandardCharsets.US_ASCII) == "EFI PART"

        if (hasGpt && gptHeader != null) {
            val entriesLba = DiskCryptoEngine.readLeLong(gptHeader, 72)
            val entryCount = DiskCryptoEngine.readLeInt(gptHeader, 80).coerceIn(0, 128)
            val entrySize = DiskCryptoEngine.readLeInt(gptHeader, 84).coerceIn(128, 512)
            val tableBytes = runCatching {
                device.readExact(entriesLba * blockSize, entryCount * entrySize)
            }.getOrNull()

            if (tableBytes != null) {
                for (i in 0 until entryCount) {
                    val off = i * entrySize
                    if (off + 128 > tableBytes.size) break
                    val typeGuid = tableBytes.copyOfRange(off, off + 16)
                    if (typeGuid.all { it == 0.toByte() }) continue
                    if (typeGuid.contentEquals(EFI_SYSTEM_GPT_GUID)) continue

                    val firstLba = DiskCryptoEngine.readLeLong(tableBytes, off + 32)
                    val lastLba = DiskCryptoEngine.readLeLong(tableBytes, off + 40)
                    if (firstLba <= 0L || lastLba <= firstLba) continue

                    val gptName = readUtf16LeNullTerminated(tableBytes, off + 56, 72)
                    rawSlices.add(
                        RawPartitionSlice(
                            startOffset = firstLba * blockSize,
                            sizeBytes = (lastLba - firstLba + 1L) * blockSize,
                            label = gptName,
                            isApfsGuid = typeGuid.contentEquals(APFS_GPT_TYPE_GUID)
                        )
                    )
                }
            }
        }

        // 2. Fallback to MBR at LBA 0 (if no GPT partitions found)
        if (rawSlices.isEmpty()) {
            val mbr = runCatching { device.readExact(0L, 512) }.getOrNull()
            if (mbr != null && mbr.size == 512 &&
                (mbr[510].toInt() and 0xFF) == 0x55 &&
                (mbr[511].toInt() and 0xFF) == 0xAA
            ) {
                val bootSig = String(mbr, 3, 8, StandardCharsets.US_ASCII)
                val isSuperFloppy = bootSig == "-FVE-FS-" || bootSig == "EXFAT   " ||
                    bootSig == "NTFS    " || String(mbr, 82, 8, StandardCharsets.US_ASCII).startsWith("FAT32")

                if (isSuperFloppy) {
                    rawSlices.add(RawPartitionSlice(0L, device.sizeBytes, "USB Disk", false))
                } else {
                    for (p in 0 until 4) {
                        val off = 446 + p * 16
                        val type = mbr[off + 4].toInt() and 0xFF
                        if (type == 0 || type == 0xEE) continue
                        val startLba = DiskCryptoEngine.readLeUInt(mbr, off + 8)
                        val sectorCount = DiskCryptoEngine.readLeUInt(mbr, off + 12)
                        if (startLba > 0L && sectorCount > 0L) {
                            rawSlices.add(
                                RawPartitionSlice(
                                    startOffset = startLba * blockSize,
                                    sizeBytes = sectorCount * blockSize,
                                    label = "Bölüm ${p + 1}",
                                    isApfsGuid = false
                                )
                            )
                        }
                    }
                }
            }
        }

        // 3. Superfloppy raw APFS container check (if entire disk has no partition table)
        if (rawSlices.isEmpty()) {
            rawSlices.add(RawPartitionSlice(0L, device.sizeBytes, "USB Disk", false))
        }

        // 4. Inspect each slice's filesystem / encryption signature
        val results = mutableListOf<UsbDiskPartition>()
        rawSlices.forEachIndexed { idx, slice ->
            val partDevice = PartitionSliceBlockDevice(device, slice.startOffset, slice.sizeBytes)
            val inspected = inspectSlice(idx, slice, partDevice)
            results.addAll(inspected)
        }
        return results
    }

    private fun inspectSlice(
        index: Int,
        slice: RawPartitionSlice,
        partDevice: BlockDevice
    ): List<UsbDiskPartition> {
        val header = runCatching { partDevice.readExact(0L, minOf(4096, partDevice.sizeBytes.toInt())) }
            .getOrNull() ?: return emptyList()

        // Check APFS Container Superblock ("NXSB" at offset 32)
        val isApfsMagic = header.size >= 40 && String(header, 32, 4, StandardCharsets.US_ASCII) == "NXSB"
        if (slice.isApfsGuid || isApfsMagic) {
            val apfsVolumes = runCatching { ApfsEncryptedVolume.inspectContainer(partDevice) }
                .getOrNull()
            if (!apfsVolumes.isNullOrEmpty()) {
                return apfsVolumes.mapIndexed { volIdx, vol ->
                    UsbDiskPartition(
                        index = index * 16 + volIdx,
                        name = vol.volumeName.ifBlank { slice.label.ifBlank { "APFS Disk" } },
                        startByteOffset = slice.startOffset,
                        sizeBytes = slice.sizeBytes,
                        format = if (vol.isEncrypted) UsbPartitionFormat.APFS_ENCRYPTED else UsbPartitionFormat.APFS_UNENCRYPTED,
                        requiresPassword = vol.isEncrypted,
                        apfsVolumeIndex = volIdx,
                        details = if (vol.isEncrypted) "APFS (Şifreli • AES-XTS)" else "APFS (Şifresiz)"
                    )
                }
            }
            return listOf(
                UsbDiskPartition(
                    index = index,
                    name = slice.label.ifBlank { "APFS Disk" },
                    startByteOffset = slice.startOffset,
                    sizeBytes = slice.sizeBytes,
                    format = UsbPartitionFormat.APFS_ENCRYPTED,
                    requiresPassword = true,
                    details = "APFS Container"
                )
            )
        }

        // Check BitLocker / BitLocker To Go ("-FVE-FS-" at offset 3)
        if (header.size >= 512 && String(header, 3, 8, StandardCharsets.US_ASCII) == "-FVE-FS-") {
            val info = runCatching { BitLockerVolume.inspectHeader(partDevice) }.getOrNull()
            val desc = info?.description?.ifBlank { null } ?: slice.label.ifBlank { "BitLocker Disk" }
            val cipherLabel = info?.cipherName ?: "BitLocker Şifreli"
            return listOf(
                UsbDiskPartition(
                    index = index,
                    name = desc,
                    startByteOffset = slice.startOffset,
                    sizeBytes = slice.sizeBytes,
                    format = UsbPartitionFormat.BITLOCKER,
                    requiresPassword = true,
                    details = cipherLabel
                )
            )
        }

        // Check exFAT ("EXFAT   " at offset 3)
        if (header.size >= 512 && String(header, 3, 8, StandardCharsets.US_ASCII) == "EXFAT   ") {
            return listOf(
                UsbDiskPartition(
                    index = index,
                    name = slice.label.ifBlank { "exFAT Disk" },
                    startByteOffset = slice.startOffset,
                    sizeBytes = slice.sizeBytes,
                    format = UsbPartitionFormat.EXFAT,
                    requiresPassword = false,
                    details = "exFAT"
                )
            )
        }

        // Check NTFS ("NTFS    " at offset 3)
        if (header.size >= 512 && String(header, 3, 8, StandardCharsets.US_ASCII) == "NTFS    ") {
            return listOf(
                UsbDiskPartition(
                    index = index,
                    name = slice.label.ifBlank { "NTFS Disk" },
                    startByteOffset = slice.startOffset,
                    sizeBytes = slice.sizeBytes,
                    format = UsbPartitionFormat.NTFS,
                    requiresPassword = false,
                    details = "NTFS"
                )
            )
        }

        // Check FAT32 ("FAT32" at offset 82)
        if (header.size >= 512 && String(header, 82, 5, StandardCharsets.US_ASCII) == "FAT32") {
            val volLabel = String(header, 71, 11, StandardCharsets.US_ASCII).trim()
                .takeIf { it.isNotBlank() && it != "NO NAME" }
            return listOf(
                UsbDiskPartition(
                    index = index,
                    name = volLabel ?: slice.label.ifBlank { "FAT32 Disk" },
                    startByteOffset = slice.startOffset,
                    sizeBytes = slice.sizeBytes,
                    format = UsbPartitionFormat.FAT32,
                    requiresPassword = false,
                    details = "FAT32"
                )
            )
        }

        return listOf(
            UsbDiskPartition(
                index = index,
                name = slice.label.ifBlank { "Bilinmeyen Bölüm" },
                startByteOffset = slice.startOffset,
                sizeBytes = slice.sizeBytes,
                format = UsbPartitionFormat.UNKNOWN,
                requiresPassword = false,
                details = "Desteklenmeyen dosya sistemi"
            )
        )
    }

    private fun readUtf16LeNullTerminated(data: ByteArray, offset: Int, maxBytes: Int): String {
        var len = 0
        while (len + 1 < maxBytes) {
            if (data[offset + len] == 0.toByte() && data[offset + len + 1] == 0.toByte()) break
            len += 2
        }
        if (len == 0) return ""
        return String(data, offset, len, Charsets.UTF_16LE).trim()
    }

    private data class RawPartitionSlice(
        val startOffset: Long,
        val sizeBytes: Long,
        val label: String,
        val isApfsGuid: Boolean
    )
}
