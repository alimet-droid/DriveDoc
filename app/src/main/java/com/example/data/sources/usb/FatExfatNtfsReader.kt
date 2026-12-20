package com.example.data.sources.usb

import java.io.IOException
import java.nio.charset.StandardCharsets

/**
 * Pure-Kotlin read-only exFAT, FAT32, and NTFS filesystem readers operating over any [BlockDevice]
 * (including decrypted BitLocker To Go partitions and raw USB Host Mass Storage partitions).
 */
object FatExfatNtfsReader {

    @Throws(IOException::class)
    fun open(
        device: BlockDevice,
        fallbackName: String,
        formatPrefix: String = ""
    ): VirtualUsbFileSystem {
        val boot = device.readExact(0L, 512)
        val oem = String(boot, 3, 8, StandardCharsets.US_ASCII)
        return when {
            oem == "EXFAT   " -> ExFatFileSystem(device, boot, fallbackName, "${formatPrefix}exFAT")
            oem == "NTFS    " -> NtfsFileSystem(device, boot, fallbackName, "${formatPrefix}NTFS")
            String(boot, 82, 5, StandardCharsets.US_ASCII) == "FAT32" -> {
                Fat32FileSystem(device, boot, fallbackName, "${formatPrefix}FAT32")
            }
            else -> throw IOException("Çözülen diskte desteklenen bir dosya sistemi (exFAT / FAT32 / NTFS) bulunamadı.")
        }
    }

    // -------------------------------------------------------------------------
    // exFAT Read-Only Filesystem
    // -------------------------------------------------------------------------
    private class ExFatFileSystem(
        private val device: BlockDevice,
        boot: ByteArray,
        fallbackName: String,
        override val formatLabel: String
    ) : VirtualUsbFileSystem {
        private val bytesPerSector = 1 shl (boot[108].toInt() and 0xFF).coerceIn(9, 12)
        private val sectorsPerCluster = 1 shl (boot[109].toInt() and 0xFF).coerceIn(0, 20)
        private val clusterSize = bytesPerSector * sectorsPerCluster
        private val fatOffsetBytes = DiskCryptoEngine.readLeUInt(boot, 80) * bytesPerSector.toLong()
        private val clusterHeapOffsetBytes = DiskCryptoEngine.readLeUInt(boot, 88) * bytesPerSector.toLong()
        private val rootCluster = DiskCryptoEngine.readLeInt(boot, 96)

        override val volumeName: String = fallbackName
        override val rootDirectoryId: String = "c:$rootCluster:0:0"

        private fun clusterByteOffset(cluster: Int): Long {
            return clusterHeapOffsetBytes + (cluster.toLong() - 2L) * clusterSize.toLong()
        }

        private fun nextFatCluster(cluster: Int): Int {
            val entry = device.readExact(fatOffsetBytes + cluster.toLong() * 4L, 4)
            return DiskCryptoEngine.readLeInt(entry, 0)
        }

        private fun collectClusterChain(startCluster: Int, contiguous: Boolean, maxBytes: Long): IntArray {
            if (startCluster < 2) return IntArray(0)
            val maxClusters = if (maxBytes > 0L) ((maxBytes + clusterSize - 1L) / clusterSize).toInt().coerceAtLeast(1) else 4096
            if (contiguous) {
                return IntArray(maxClusters) { startCluster + it }
            }
            val list = ArrayList<Int>(minOf(maxClusters, 256))
            var cur = startCluster
            while (cur >= 2 && cur < 0x7FFFFFF0 && list.size < maxClusters) {
                list.add(cur)
                cur = nextFatCluster(cur)
            }
            return list.toIntArray()
        }

        private fun readDirectoryBytes(startCluster: Int, contiguous: Boolean, sizeHint: Long): ByteArray {
            val chain = collectClusterChain(startCluster, contiguous, sizeHint)
            val total = chain.size * clusterSize
            val out = ByteArray(total)
            chain.forEachIndexed { i, cl ->
                val chunk = device.readExact(clusterByteOffset(cl), clusterSize)
                System.arraycopy(chunk, 0, out, i * clusterSize, clusterSize)
            }
            return out
        }

        override fun listDirectory(directoryId: String): List<VirtualUsbEntry> {
            val parts = directoryId.split(":")
            val startCluster = parts.getOrNull(1)?.toIntOrNull() ?: rootCluster
            val contiguous = parts.getOrNull(2) == "1"
            val sizeHint = parts.getOrNull(3)?.toLongOrNull() ?: 0L
            val raw = readDirectoryBytes(startCluster, contiguous, sizeHint)

            val entries = mutableListOf<VirtualUsbEntry>()
            var pos = 0
            while (pos + 32 <= raw.size) {
                val entryType = raw[pos].toInt() and 0xFF
                if (entryType == 0x00) break
                if (entryType == 0x85) { // File directory entry
                    val secondaryCount = raw[pos + 1].toInt() and 0xFF
                    val attrs = DiskCryptoEngine.readLeUShort(raw, pos + 4)
                    val isDir = (attrs and 0x10) != 0
                    val setEnd = pos + (1 + secondaryCount) * 32
                    if (setEnd <= raw.size && secondaryCount >= 2) {
                        val streamOff = pos + 32
                        if ((raw[streamOff].toInt() and 0xFF) == 0xC0) {
                            val generalFlags = raw[streamOff + 1].toInt() and 0xFF
                            val noFatChain = (generalFlags and 0x02) != 0
                            val nameLen = raw[streamOff + 3].toInt() and 0xFF
                            val firstCluster = DiskCryptoEngine.readLeInt(raw, streamOff + 20)
                            val dataLength = DiskCryptoEngine.readLeLong(raw, streamOff + 24)

                            val nameSb = StringBuilder(nameLen)
                            var secOff = pos + 64
                            while (secOff < setEnd && nameSb.length < nameLen) {
                                if ((raw[secOff].toInt() and 0xFF) == 0xC1) {
                                    for (c in 0 until 15) {
                                        if (nameSb.length >= nameLen) break
                                        val ch = DiskCryptoEngine.readLeUShort(raw, secOff + 2 + c * 2)
                                        if (ch != 0) nameSb.append(ch.toChar())
                                    }
                                }
                                secOff += 32
                            }
                            val name = nameSb.toString()
                            if (name.isNotBlank() && !name.startsWith("._")) {
                                entries.add(
                                    VirtualUsbEntry(
                                        id = "c:$firstCluster:${if (noFatChain) 1 else 0}:$dataLength",
                                        name = name,
                                        isDirectory = isDir,
                                        sizeBytes = dataLength,
                                        modifiedEpochMs = 0L,
                                        parentId = directoryId
                                    )
                                )
                            }
                        }
                    }
                    pos = setEnd
                } else {
                    pos += 32
                }
            }
            return entries
        }

        override fun openFile(entryId: String): VirtualUsbFileHandle {
            val parts = entryId.split(":")
            val startCluster = parts.getOrNull(1)?.toIntOrNull() ?: 0
            val contiguous = parts.getOrNull(2) == "1"
            val fileSize = parts.getOrNull(3)?.toLongOrNull() ?: 0L
            val chain = collectClusterChain(startCluster, contiguous, fileSize)
            return ClusterChainFileHandle(device, chain, clusterSize, fileSize) { cl -> clusterByteOffset(cl) }
        }

        override fun close() = Unit
    }

    // -------------------------------------------------------------------------
    // FAT32 Read-Only Filesystem
    // -------------------------------------------------------------------------
    private class Fat32FileSystem(
        private val device: BlockDevice,
        boot: ByteArray,
        fallbackName: String,
        override val formatLabel: String
    ) : VirtualUsbFileSystem {
        private val bytesPerSector = DiskCryptoEngine.readLeUShort(boot, 11).coerceAtLeast(512)
        private val sectorsPerCluster = (boot[13].toInt() and 0xFF).coerceAtLeast(1)
        private val clusterSize = bytesPerSector * sectorsPerCluster
        private val reservedSectors = DiskCryptoEngine.readLeUShort(boot, 14)
        private val numFats = boot[16].toInt() and 0xFF
        private val fatSizeSectors = DiskCryptoEngine.readLeUInt(boot, 36)
        private val rootCluster = DiskCryptoEngine.readLeInt(boot, 44)
        private val fatStartBytes = reservedSectors.toLong() * bytesPerSector.toLong()
        private val dataStartBytes = (reservedSectors.toLong() + numFats.toLong() * fatSizeSectors) * bytesPerSector.toLong()

        override val volumeName: String = String(boot, 71, 11, StandardCharsets.US_ASCII)
            .trim().takeIf { it.isNotBlank() && it != "NO NAME" } ?: fallbackName
        override val rootDirectoryId: String = "f:$rootCluster:0"

        private fun clusterByteOffset(cluster: Int): Long {
            return dataStartBytes + (cluster.toLong() - 2L) * clusterSize.toLong()
        }

        private fun collectChain(startCluster: Int, maxBytes: Long): IntArray {
            if (startCluster < 2) return IntArray(0)
            val limit = if (maxBytes > 0L) ((maxBytes + clusterSize - 1L) / clusterSize).toInt().coerceAtLeast(1) else 2048
            val list = ArrayList<Int>(minOf(limit, 256))
            var cur = startCluster and 0x0FFFFFFF
            while (cur in 2 until 0x0FFFFFF8 && list.size < limit) {
                list.add(cur)
                val entry = device.readExact(fatStartBytes + cur.toLong() * 4L, 4)
                cur = DiskCryptoEngine.readLeInt(entry, 0) and 0x0FFFFFFF
            }
            return list.toIntArray()
        }

        override fun listDirectory(directoryId: String): List<VirtualUsbEntry> {
            val parts = directoryId.split(":")
            val cluster = parts.getOrNull(1)?.toIntOrNull() ?: rootCluster
            val chain = collectChain(cluster, 0L)
            val raw = ByteArray(chain.size * clusterSize)
            chain.forEachIndexed { idx, cl ->
                val chunk = device.readExact(clusterByteOffset(cl), clusterSize)
                System.arraycopy(chunk, 0, raw, idx * clusterSize, clusterSize)
            }

            val entries = mutableListOf<VirtualUsbEntry>()
            val lfnParts = mutableListOf<String>()
            var pos = 0
            while (pos + 32 <= raw.size) {
                val first = raw[pos].toInt() and 0xFF
                if (first == 0x00) break
                if (first == 0xE5) {
                    lfnParts.clear()
                    pos += 32
                    continue
                }
                val attr = raw[pos + 11].toInt() and 0xFF
                if (attr == 0x0F) {
                    // Long File Name entry
                    lfnParts.add(0, readFatLfnChunk(raw, pos))
                } else if ((attr and 0x08) == 0) { // Skip volume label
                    val name = if (lfnParts.isNotEmpty()) {
                        lfnParts.joinToString("").trimEnd('\u0000', '\uFFFF')
                    } else {
                        val base = String(raw, pos, 8, StandardCharsets.US_ASCII).trim()
                        val ext = String(raw, pos + 8, 3, StandardCharsets.US_ASCII).trim()
                        if (ext.isNotEmpty()) "$base.$ext" else base
                    }
                    lfnParts.clear()
                    if (name.isNotBlank() && name != "." && name != ".." && !name.startsWith("._")) {
                        val clHigh = DiskCryptoEngine.readLeUShort(raw, pos + 20)
                        val clLow = DiskCryptoEngine.readLeUShort(raw, pos + 26)
                        val startCl = (clHigh shl 16) or clLow
                        val fileSize = DiskCryptoEngine.readLeUInt(raw, pos + 28)
                        val isDir = (attr and 0x10) != 0
                        entries.add(
                            VirtualUsbEntry(
                                id = "f:$startCl:$fileSize",
                                name = name,
                                isDirectory = isDir,
                                sizeBytes = fileSize,
                                modifiedEpochMs = 0L,
                                parentId = directoryId
                            )
                        )
                    }
                } else {
                    lfnParts.clear()
                }
                pos += 32
            }
            return entries
        }

        override fun openFile(entryId: String): VirtualUsbFileHandle {
            val parts = entryId.split(":")
            val startCl = parts.getOrNull(1)?.toIntOrNull() ?: 0
            val fileSize = parts.getOrNull(2)?.toLongOrNull() ?: 0L
            val chain = collectChain(startCl, fileSize)
            return ClusterChainFileHandle(device, chain, clusterSize, fileSize) { cl -> clusterByteOffset(cl) }
        }

        override fun close() = Unit

        private fun readFatLfnChunk(raw: ByteArray, off: Int): String {
            val offsets = intArrayOf(1, 3, 5, 7, 9, 14, 16, 18, 20, 22, 24, 28, 30)
            val sb = StringBuilder(13)
            for (o in offsets) {
                val ch = DiskCryptoEngine.readLeUShort(raw, off + o)
                if (ch == 0 || ch == 0xFFFF) break
                sb.append(ch.toChar())
            }
            return sb.toString()
        }
    }

    // -------------------------------------------------------------------------
    // NTFS Read-Only Filesystem (MFT + Index Root/Allocation + Non-Resident Data Runs)
    // -------------------------------------------------------------------------
    private class NtfsFileSystem(
        private val device: BlockDevice,
        boot: ByteArray,
        fallbackName: String,
        override val formatLabel: String
    ) : VirtualUsbFileSystem {
        private val bytesPerSector = DiskCryptoEngine.readLeUShort(boot, 11).coerceAtLeast(512)
        private val sectorsPerCluster = (boot[13].toInt() and 0xFF).coerceAtLeast(1)
        private val clusterSize = bytesPerSector * sectorsPerCluster
        private val mftStartCluster = DiskCryptoEngine.readLeLong(boot, 48)
        private val rawRecordSize = boot[64].toInt()
        private val mftRecordSize = if (rawRecordSize > 0) rawRecordSize * clusterSize else (1 shl (-rawRecordSize))
        private val mftBaseOffset = mftStartCluster * clusterSize.toLong()

        override val volumeName: String = fallbackName
        override val rootDirectoryId: String = "5" // NTFS root directory MFT record is always 5

        private data class DataRun(val lcn: Long, val clusterCount: Long)

        private fun readMftRecord(recordNumber: Long): ByteArray {
            val rec = device.readExact(mftBaseOffset + recordNumber * mftRecordSize.toLong(), mftRecordSize)
            if (String(rec, 0, 4, StandardCharsets.US_ASCII) != "FILE") {
                throw IOException("Geçersiz NTFS MFT kaydı (#$recordNumber)")
            }
            applyUpdateSequenceFixup(rec, bytesPerSector)
            return rec
        }

        private fun applyUpdateSequenceFixup(buf: ByteArray, sectorSize: Int) {
            val usaOffset = DiskCryptoEngine.readLeUShort(buf, 4)
            val usaCount = DiskCryptoEngine.readLeUShort(buf, 6)
            if (usaOffset <= 0 || usaCount <= 1 || usaOffset + usaCount * 2 > buf.size) return
            for (i in 1 until usaCount) {
                val secEnd = i * sectorSize - 2
                if (secEnd + 2 <= buf.size) {
                    buf[secEnd] = buf[usaOffset + i * 2]
                    buf[secEnd + 1] = buf[usaOffset + i * 2 + 1]
                }
            }
        }

        override fun listDirectory(directoryId: String): List<VirtualUsbEntry> {
            val dirMft = directoryId.toLongOrNull() ?: 5L
            val rec = readMftRecord(dirMft)
            val childMap = LinkedHashMap<Long, VirtualUsbEntry>()

            // Parse $INDEX_ROOT (0x90) and $INDEX_ALLOCATION (0xA0)
            iterateAttributes(rec) { type, nonResident, attrOff, attrLen ->
                when (type) {
                    0x90 -> if (!nonResident) {
                        val contentOff = attrOff + DiskCryptoEngine.readLeUShort(rec, attrOff + 20)
                        val entriesStart = contentOff + 16 + DiskCryptoEngine.readLeInt(rec, contentOff + 16)
                        val entriesEnd = contentOff + 16 + DiskCryptoEngine.readLeInt(rec, contentOff + 20)
                        parseIndexEntries(rec, entriesStart, entriesEnd.coerceAtMost(attrOff + attrLen), directoryId, childMap)
                    }
                    0xA0 -> if (nonResident) {
                        val runsOff = attrOff + DiskCryptoEngine.readLeUShort(rec, attrOff + 32)
                        val runs = decodeDataRuns(rec, runsOff, attrOff + attrLen)
                        val blockSize = 4096
                        for (run in runs) {
                            if (run.lcn <= 0L) continue
                            val runBytes = device.readExact(run.lcn * clusterSize.toLong(), (run.clusterCount * clusterSize).toInt())
                            var blkPos = 0
                            while (blkPos + blockSize <= runBytes.size) {
                                val blk = runBytes.copyOfRange(blkPos, blkPos + blockSize)
                                if (String(blk, 0, 4, StandardCharsets.US_ASCII) == "INDX") {
                                    applyUpdateSequenceFixup(blk, bytesPerSector)
                                    val entriesStart = 24 + DiskCryptoEngine.readLeInt(blk, 24)
                                    val entriesEnd = 24 + DiskCryptoEngine.readLeInt(blk, 28)
                                    parseIndexEntries(blk, entriesStart, entriesEnd.coerceAtMost(blk.size), directoryId, childMap)
                                }
                                blkPos += blockSize
                            }
                        }
                    }
                }
            }
            return childMap.values.toList()
        }

        private fun parseIndexEntries(
            buf: ByteArray,
            start: Int,
            end: Int,
            parentDirId: String,
            out: MutableMap<Long, VirtualUsbEntry>
        ) {
            var pos = start
            while (pos + 16 <= end) {
                val mftRef = DiskCryptoEngine.readLeLong(buf, pos) and 0x0000FFFFFFFFFFFFL
                val entryLen = DiskCryptoEngine.readLeUShort(buf, pos + 8)
                val keyLen = DiskCryptoEngine.readLeUShort(buf, pos + 10)
                val flags = DiskCryptoEngine.readLeInt(buf, pos + 12)
                if (entryLen < 16 || pos + entryLen > end) break
                if ((flags and 0x02) != 0) break // Last entry marker

                if (keyLen >= 66 && mftRef >= 16L) {
                    val fnOff = pos + 16
                    val fileSize = DiskCryptoEngine.readLeLong(buf, fnOff + 48)
                    val fileAttrs = DiskCryptoEngine.readLeInt(buf, fnOff + 56)
                    val nameLen = buf[fnOff + 64].toInt() and 0xFF
                    val nameSpace = buf[fnOff + 65].toInt() and 0xFF
                    if (fnOff + 66 + nameLen * 2 <= pos + entryLen) {
                        val name = String(buf, fnOff + 66, nameLen * 2, Charsets.UTF_16LE)
                        if (!name.startsWith("$") && !name.startsWith("._") && name != "." && name != "..") {
                            val isDir = (fileAttrs and 0x10000000) != 0
                            // Prefer Win32/POSIX long names over DOS 8.3 names (namespace == 2)
                            if (nameSpace != 2 || !out.containsKey(mftRef)) {
                                out[mftRef] = VirtualUsbEntry(
                                    id = mftRef.toString(),
                                    name = name,
                                    isDirectory = isDir,
                                    sizeBytes = fileSize,
                                    modifiedEpochMs = 0L,
                                    parentId = parentDirId
                                )
                            }
                        }
                    }
                }
                pos += entryLen
            }
        }

        override fun openFile(entryId: String): VirtualUsbFileHandle {
            val mftNum = entryId.toLongOrNull() ?: throw IOException("Geçersiz NTFS MFT kaydı.")
            val rec = readMftRecord(mftNum)

            var residentBytes: ByteArray? = null
            var nonResidentSize = 0L
            var dataRuns: List<DataRun> = emptyList()

            iterateAttributes(rec) { type, nonResident, attrOff, attrLen ->
                val nameLen = rec[attrOff + 9].toInt() and 0xFF
                if (type == 0x80 && nameLen == 0) { // Unnamed $DATA attribute
                    if (!nonResident) {
                        val valLen = DiskCryptoEngine.readLeInt(rec, attrOff + 16)
                        val valOff = attrOff + DiskCryptoEngine.readLeUShort(rec, attrOff + 20)
                        if (valOff + valLen <= rec.size) {
                            residentBytes = rec.copyOfRange(valOff, valOff + valLen)
                        }
                    } else {
                        nonResidentSize = DiskCryptoEngine.readLeLong(rec, attrOff + 48)
                        val runsOff = attrOff + DiskCryptoEngine.readLeUShort(rec, attrOff + 32)
                        dataRuns = decodeDataRuns(rec, runsOff, attrOff + attrLen)
                    }
                }
            }

            residentBytes?.let { bytes ->
                return object : VirtualUsbFileHandle {
                    override val sizeBytes: Long = bytes.size.toLong()
                    override fun readAt(offset: Long, dst: ByteArray, dstOffset: Int, length: Int): Int {
                        if (offset < 0L || offset >= sizeBytes || length <= 0) return -1
                        val take = minOf(length.toLong(), sizeBytes - offset).toInt()
                        System.arraycopy(bytes, offset.toInt(), dst, dstOffset, take)
                        return take
                    }
                    override fun close() = Unit
                }
            }

            return object : VirtualUsbFileHandle {
                override val sizeBytes: Long = nonResidentSize
                override fun readAt(offset: Long, dst: ByteArray, dstOffset: Int, length: Int): Int {
                    if (offset < 0L || offset >= sizeBytes || length <= 0) return -1
                    val toRead = minOf(length.toLong(), sizeBytes - offset).toInt()
                    var copied = 0
                    var pos = offset

                    while (copied < toRead) {
                        var runStart = 0L
                        var found: DataRun? = null
                        for (r in dataRuns) {
                            val rBytes = r.clusterCount * clusterSize.toLong()
                            if (pos >= runStart && pos < runStart + rBytes) {
                                found = r
                                break
                            }
                            runStart += rBytes
                        }
                        val run = found ?: break
                        val offInRun = pos - runStart
                        val avail = (run.clusterCount * clusterSize.toLong() - offInRun)
                            .coerceAtMost((toRead - copied).toLong()).toInt()
                        if (run.lcn < 0L) {
                            dst.fill(0, dstOffset + copied, dstOffset + copied + avail)
                            copied += avail
                            pos += avail
                        } else {
                            val n = device.readAt(run.lcn * clusterSize.toLong() + offInRun, dst, dstOffset + copied, avail)
                            if (n <= 0) break
                            copied += n
                            pos += n
                        }
                    }
                    return copied
                }
                override fun close() = Unit
            }
        }

        private fun iterateAttributes(
            rec: ByteArray,
            block: (type: Int, nonResident: Boolean, attrOff: Int, attrLen: Int) -> Unit
        ) {
            var pos = DiskCryptoEngine.readLeUShort(rec, 20)
            while (pos + 16 <= rec.size) {
                val type = DiskCryptoEngine.readLeInt(rec, pos)
                if (type == -1 || type == 0) break
                val len = DiskCryptoEngine.readLeInt(rec, pos + 4)
                if (len <= 0 || pos + len > rec.size) break
                val nonResident = rec[pos + 8].toInt() != 0
                block(type, nonResident, pos, len)
                pos += len
            }
        }

        private fun decodeDataRuns(buf: ByteArray, start: Int, end: Int): List<DataRun> {
            val runs = mutableListOf<DataRun>()
            var pos = start
            var currentLcn = 0L
            while (pos < end) {
                val header = buf[pos++].toInt() and 0xFF
                if (header == 0) break
                val lenBytes = header and 0x0F
                val offBytes = (header ushr 4) and 0x0F
                if (pos + lenBytes + offBytes > end) break

                var clusterCount = 0L
                for (i in 0 until lenBytes) {
                    clusterCount = clusterCount or ((buf[pos++].toLong() and 0xFFL) shl (i * 8))
                }
                if (offBytes == 0) {
                    runs.add(DataRun(-1L, clusterCount)) // Sparse run
                } else {
                    var delta = 0L
                    for (i in 0 until offBytes) {
                        delta = delta or ((buf[pos++].toLong() and 0xFFL) shl (i * 8))
                    }
                    // Sign-extend delta
                    val signBit = 1L shl (offBytes * 8 - 1)
                    if ((delta and signBit) != 0L) {
                        delta = delta or (-1L shl (offBytes * 8))
                    }
                    currentLcn += delta
                    runs.add(DataRun(currentLcn, clusterCount))
                }
            }
            return runs
        }

        override fun close() = Unit
    }

    private class ClusterChainFileHandle(
        private val device: BlockDevice,
        private val chain: IntArray,
        private val clusterSize: Int,
        override val sizeBytes: Long,
        private val clusterToByteOffset: (Int) -> Long
    ) : VirtualUsbFileHandle {
        override fun readAt(offset: Long, dst: ByteArray, dstOffset: Int, length: Int): Int {
            if (offset < 0L || offset >= sizeBytes || length <= 0) return -1
            val toRead = minOf(length.toLong(), sizeBytes - offset).toInt()
            var copied = 0
            var pos = offset
            while (copied < toRead) {
                val clusterIndex = (pos / clusterSize).toInt()
                if (clusterIndex !in chain.indices) break
                val offInCluster = (pos % clusterSize).toInt()
                val take = minOf(clusterSize - offInCluster, toRead - copied)
                val n = device.readAt(
                    byteOffset = clusterToByteOffset(chain[clusterIndex]) + offInCluster.toLong(),
                    dst = dst,
                    dstOffset = dstOffset + copied,
                    length = take
                )
                if (n <= 0) break
                copied += n
                pos += n
            }
            return copied
        }

        override fun close() = Unit
    }
}
