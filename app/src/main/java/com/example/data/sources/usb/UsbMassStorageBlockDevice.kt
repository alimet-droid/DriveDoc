package com.example.data.sources.usb

import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbEndpoint
import android.hardware.usb.UsbInterface
import android.hardware.usb.UsbManager
import android.util.LruCache
import java.io.Closeable
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicInteger

/**
 * Random-access block device abstraction shared by USB Host Mass Storage, partition slices,
 * and decrypted BitLocker / APFS volume layers.
 */
interface BlockDevice : Closeable {
    val blockSize: Int
    val totalBlocks: Long
    val sizeBytes: Long get() = totalBlocks * blockSize.toLong()

    @Throws(IOException::class)
    fun readAt(byteOffset: Long, dst: ByteArray, dstOffset: Int, length: Int): Int

    @Throws(IOException::class)
    fun readExact(byteOffset: Long, length: Int): ByteArray {
        val out = ByteArray(length)
        var done = 0
        while (done < length) {
            val n = readAt(byteOffset + done, out, done, length - done)
            if (n <= 0) throw IOException("Disk sonuna erken ulaşıldı (okunan=$done, beklenen=$length)")
            done += n
        }
        return out
    }
}

/**
 * Zero-copy partition window over an underlying [BlockDevice].
 */
class PartitionSliceBlockDevice(
    private val parent: BlockDevice,
    val startByteOffset: Long,
    override val sizeBytes: Long,
    override val blockSize: Int = parent.blockSize
) : BlockDevice {
    override val totalBlocks: Long = sizeBytes / blockSize.toLong()

    override fun readAt(byteOffset: Long, dst: ByteArray, dstOffset: Int, length: Int): Int {
        if (byteOffset < 0L || byteOffset >= sizeBytes || length <= 0) return -1
        val toRead = minOf(length.toLong(), sizeBytes - byteOffset).toInt()
        return parent.readAt(startByteOffset + byteOffset, dst, dstOffset, toRead)
    }

    override fun close() {
        // Parent owns the USB handle lifecycle
    }
}

/**
 * Pure-Kotlin Android USB Host Mass Storage (Bulk-Only Transport / SCSI Transparent Command Set)
 * block device reader with LRU chunk caching for responsive filesystem browsing and video streaming.
 */
class UsbMassStorageBlockDevice private constructor(
    val usbDevice: UsbDevice,
    private val connection: UsbDeviceConnection,
    private val usbInterface: UsbInterface,
    private val bulkIn: UsbEndpoint,
    private val bulkOut: UsbEndpoint,
    override val blockSize: Int,
    override val totalBlocks: Long
) : BlockDevice {

    private val lock = Any()
    private val tagGenerator = AtomicInteger(1)
    private val chunkSize = 65536 // 64 KiB read-ahead cache chunks
    private val chunkCache = object : LruCache<Long, ByteArray>(96) {} // ~6 MiB cache
    @Volatile
    private var closed = false

    override fun readAt(byteOffset: Long, dst: ByteArray, dstOffset: Int, length: Int): Int {
        if (closed) throw IOException("USB disk bağlantısı kapatıldı.")
        if (byteOffset < 0L || byteOffset >= sizeBytes) return -1
        if (length <= 0) return 0

        val totalToRead = minOf(length.toLong(), sizeBytes - byteOffset).toInt()
        var copied = 0
        var pos = byteOffset

        while (copied < totalToRead) {
            val chunkIndex = pos / chunkSize
            val chunkStart = chunkIndex * chunkSize
            val offsetInChunk = (pos - chunkStart).toInt()
            val chunk = getOrReadChunk(chunkIndex, chunkStart)
            val available = (chunk.size - offsetInChunk).coerceAtLeast(0)
            if (available == 0) break
            val take = minOf(available, totalToRead - copied)
            System.arraycopy(chunk, offsetInChunk, dst, dstOffset + copied, take)
            copied += take
            pos += take
        }
        return copied
    }

    private fun getOrReadChunk(chunkIndex: Long, chunkStartByte: Long): ByteArray {
        chunkCache.get(chunkIndex)?.let { return it }
        synchronized(lock) {
            if (closed) throw IOException("USB disk bağlantısı kapatıldı.")
            chunkCache.get(chunkIndex)?.let { return it }

            val startLba = chunkStartByte / blockSize.toLong()
            val maxBlocks = ((sizeBytes - chunkStartByte) / blockSize.toLong()).coerceAtLeast(1L)
            val blocksPerChunk = (chunkSize / blockSize).coerceAtLeast(1)
            val count = minOf(blocksPerChunk.toLong(), maxBlocks).toInt()
            val data = readBlocksLocked(startLba, count)
            chunkCache.put(chunkIndex, data)
            return data
        }
    }

    private fun readBlocksLocked(startLba: Long, blockCount: Int): ByteArray {
        val totalBytes = blockCount * blockSize
        val useRead16 = startLba > 0xFFFFFFFFL || blockCount > 0xFFFF
        val cdb = if (useRead16) {
            ByteArray(16).apply {
                this[0] = 0x88.toByte() // SCSI READ(16)
                ByteBuffer.wrap(this, 2, 8).order(ByteOrder.BIG_ENDIAN).putLong(startLba)
                ByteBuffer.wrap(this, 10, 4).order(ByteOrder.BIG_ENDIAN).putInt(blockCount)
            }
        } else {
            ByteArray(10).apply {
                this[0] = 0x28.toByte() // SCSI READ(10)
                ByteBuffer.wrap(this, 2, 4).order(ByteOrder.BIG_ENDIAN).putInt(startLba.toInt())
                ByteBuffer.wrap(this, 7, 2).order(ByteOrder.BIG_ENDIAN).putShort(blockCount.toShort())
            }
        }
        return executeScsiRead(connection, bulkIn, bulkOut, tagGenerator, cdb, totalBytes)
    }

    override fun close() {
        synchronized(lock) {
            if (closed) return
            closed = true
            chunkCache.evictAll()
            runCatching { connection.releaseInterface(usbInterface) }
            runCatching { connection.close() }
        }
    }

    companion object {
        private const val CBW_SIGNATURE = 0x43425355
        private const val CSW_SIGNATURE = 0x53425355
        private const val BOT_PROTOCOL = 0x50
        private const val SCSI_SUBCLASS = 0x06
        private const val TRANSFER_TIMEOUT_MS = 6000

        fun findMassStorageDevices(usbManager: UsbManager): List<UsbDevice> {
            return usbManager.deviceList.values.filter { findBotInterface(it) != null }
        }

        fun findBotInterface(device: UsbDevice): UsbInterface? {
            for (i in 0 until device.interfaceCount) {
                val iface = device.getInterface(i)
                if (iface.interfaceClass == UsbConstants.USB_CLASS_MASS_STORAGE &&
                    iface.interfaceSubclass == SCSI_SUBCLASS &&
                    iface.interfaceProtocol == BOT_PROTOCOL
                ) {
                    return iface
                }
            }
            // Fallback: any mass storage interface that exposes both a Bulk-IN and Bulk-OUT endpoint
            for (i in 0 until device.interfaceCount) {
                val iface = device.getInterface(i)
                if (iface.interfaceClass == UsbConstants.USB_CLASS_MASS_STORAGE &&
                    findBulkEndpoints(iface) != null
                ) {
                    return iface
                }
            }
            return null
        }

        private fun findBulkEndpoints(iface: UsbInterface): Pair<UsbEndpoint, UsbEndpoint>? {
            var epIn: UsbEndpoint? = null
            var epOut: UsbEndpoint? = null
            for (i in 0 until iface.endpointCount) {
                val ep = iface.getEndpoint(i)
                if (ep.type == UsbConstants.USB_ENDPOINT_XFER_BULK) {
                    if (ep.direction == UsbConstants.USB_DIR_IN) epIn = ep
                    else if (ep.direction == UsbConstants.USB_DIR_OUT) epOut = ep
                }
            }
            return if (epIn != null && epOut != null) epIn to epOut else null
        }

        @Throws(IOException::class)
        fun open(usbManager: UsbManager, device: UsbDevice): UsbMassStorageBlockDevice {
            if (!usbManager.hasPermission(device)) {
                throw IOException("USB cihaz erişim izni verilmemiş.")
            }
            val iface = findBotInterface(device)
                ?: throw IOException("Bu USB cihazı Bulk-Only (BOT) depolama protokolünü desteklemiyor.")
            val (epIn, epOut) = findBulkEndpoints(iface)
                ?: throw IOException("USB depolama veri uç noktaları (Bulk IN/OUT) bulunamadı.")

            val conn = usbManager.openDevice(device)
                ?: throw IOException("USB cihazı açılamadı. Kabloyu kontrol edip tekrar deneyin.")

            if (!conn.claimInterface(iface, true)) {
                conn.close()
                throw IOException("USB depolama arayüzü kilitlenemedi (sistem veya başka bir uygulama kullanıyor olabilir).")
            }

            val tagGen = AtomicInteger(1)
            try {
                // Spin-up / Test Unit Ready retries (external HDDs/SSDs often return Unit Attention once)
                repeat(4) {
                    try {
                        val turCdb = ByteArray(6) // 0x00 TEST UNIT READY
                        executeScsiNoData(conn, epIn, epOut, tagGen, turCdb)
                    } catch (_: IOException) {
                        val senseCdb = ByteArray(6).apply {
                            this[0] = 0x03 // REQUEST SENSE
                            this[4] = 18
                        }
                        runCatching { executeScsiRead(conn, epIn, epOut, tagGen, senseCdb, 18) }
                        Thread.sleep(150)
                    }
                }

                // READ CAPACITY (10)
                val cap10Cdb = ByteArray(10).apply { this[0] = 0x25 }
                val cap10 = executeScsiRead(conn, epIn, epOut, tagGen, cap10Cdb, 8)
                val bb10 = ByteBuffer.wrap(cap10).order(ByteOrder.BIG_ENDIAN)
                val lastLba32 = bb10.int.toLong() and 0xFFFFFFFFL
                var blockSize = bb10.int
                var totalBlocks = lastLba32 + 1L

                // If > 2TB (lastLba32 == 0xFFFFFFFF), query READ CAPACITY (16)
                if (lastLba32 == 0xFFFFFFFFL) {
                    val cap16Cdb = ByteArray(16).apply {
                        this[0] = 0x9E.toByte()
                        this[1] = 0x10 // SERVICE ACTION: READ CAPACITY(16)
                        ByteBuffer.wrap(this, 10, 4).order(ByteOrder.BIG_ENDIAN).putInt(32)
                    }
                    val cap16 = executeScsiRead(conn, epIn, epOut, tagGen, cap16Cdb, 32)
                    val bb16 = ByteBuffer.wrap(cap16).order(ByteOrder.BIG_ENDIAN)
                    val lastLba64 = bb16.long
                    blockSize = bb16.int
                    totalBlocks = lastLba64 + 1L
                }

                if (blockSize <= 0 || blockSize > 65536 || totalBlocks <= 0L) {
                    throw IOException("Geçersiz USB disk sektör boyutu ($blockSize) veya kapasitesi.")
                }

                return UsbMassStorageBlockDevice(
                    usbDevice = device,
                    connection = conn,
                    usbInterface = iface,
                    bulkIn = epIn,
                    bulkOut = epOut,
                    blockSize = blockSize,
                    totalBlocks = totalBlocks
                )
            } catch (e: Exception) {
                runCatching { conn.releaseInterface(iface) }
                runCatching { conn.close() }
                if (e is IOException) throw e
                throw IOException("USB disk başlatılamadı: ${e.localizedMessage}", e)
            }
        }

        private fun buildCbw(tag: Int, transferLength: Int, flags: Byte, cdb: ByteArray): ByteArray {
            val cbw = ByteArray(31)
            val bb = ByteBuffer.wrap(cbw).order(ByteOrder.LITTLE_ENDIAN)
            bb.putInt(CBW_SIGNATURE)
            bb.putInt(tag)
            bb.putInt(transferLength)
            cbw[12] = flags
            cbw[13] = 0 // LUN 0
            cbw[14] = cdb.size.toByte()
            System.arraycopy(cdb, 0, cbw, 15, cdb.size.coerceAtMost(16))
            return cbw
        }

        private fun executeScsiNoData(
            conn: UsbDeviceConnection,
            epIn: UsbEndpoint,
            epOut: UsbEndpoint,
            tagGen: AtomicInteger,
            cdb: ByteArray
        ) {
            val tag = tagGen.getAndIncrement()
            val cbw = buildCbw(tag, 0, 0x00, cdb)
            val sent = conn.bulkTransfer(epOut, cbw, cbw.size, TRANSFER_TIMEOUT_MS)
            if (sent != cbw.size) {
                clearEndpointHalt(conn, epOut)
                throw IOException("SCSI komutu gönderilemedi (sent=$sent)")
            }
            readAndVerifyCsw(conn, epIn, tag)
        }

        private fun executeScsiRead(
            conn: UsbDeviceConnection,
            epIn: UsbEndpoint,
            epOut: UsbEndpoint,
            tagGen: AtomicInteger,
            cdb: ByteArray,
            expectedBytes: Int
        ): ByteArray {
            val tag = tagGen.getAndIncrement()
            val cbw = buildCbw(tag, expectedBytes, 0x80.toByte(), cdb)
            val sent = conn.bulkTransfer(epOut, cbw, cbw.size, TRANSFER_TIMEOUT_MS)
            if (sent != cbw.size) {
                clearEndpointHalt(conn, epOut)
                throw IOException("SCSI okuma komutu gönderilemedi")
            }

            val data = ByteArray(expectedBytes)
            var received = 0
            while (received < expectedBytes) {
                val chunkLen = minOf(16384, expectedBytes - received)
                val tmp = ByteArray(chunkLen)
                val n = conn.bulkTransfer(epIn, tmp, chunkLen, TRANSFER_TIMEOUT_MS)
                if (n < 0) {
                    clearEndpointHalt(conn, epIn)
                    break
                }
                if (n == 0) break
                System.arraycopy(tmp, 0, data, received, n)
                received += n
            }

            readAndVerifyCsw(conn, epIn, tag)
            return if (received == expectedBytes) data else data.copyOf(received)
        }

        private fun readAndVerifyCsw(conn: UsbDeviceConnection, epIn: UsbEndpoint, expectedTag: Int) {
            val csw = ByteArray(13)
            var n = conn.bulkTransfer(epIn, csw, csw.size, TRANSFER_TIMEOUT_MS)
            if (n < 0) {
                clearEndpointHalt(conn, epIn)
                n = conn.bulkTransfer(epIn, csw, csw.size, TRANSFER_TIMEOUT_MS)
            }
            if (n != 13) throw IOException("USB CSW yanıtı okunamadı (len=$n)")
            val bb = ByteBuffer.wrap(csw).order(ByteOrder.LITTLE_ENDIAN)
            val sig = bb.int
            val tag = bb.int
            bb.int // residue
            val status = csw[12].toInt() and 0xFF
            if (sig != CSW_SIGNATURE || tag != expectedTag) {
                throw IOException("USB CSW imza/etiket uyuşmazlığı")
            }
            if (status != 0) {
                throw IOException("USB SCSI komutu hata döndürdü (status=$status)")
            }
        }

        private fun clearEndpointHalt(conn: UsbDeviceConnection, ep: UsbEndpoint) {
            runCatching {
                conn.controlTransfer(
                    0x02, // USB_RECIP_ENDPOINT
                    0x01, // CLEAR_FEATURE
                    0x00, // ENDPOINT_HALT
                    ep.address,
                    null,
                    0,
                    2000
                )
            }
        }
    }
}
