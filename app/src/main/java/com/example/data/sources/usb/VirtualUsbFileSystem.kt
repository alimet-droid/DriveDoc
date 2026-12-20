package com.example.data.sources.usb

import java.io.Closeable
import java.io.IOException

/**
 * Unified read-only directory entry produced by direct USB Host filesystem drivers
 * (APFS Unencrypted/Encrypted, BitLocker To Go, exFAT, FAT32, NTFS).
 */
data class VirtualUsbEntry(
    val id: String,
    val name: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val modifiedEpochMs: Long,
    val parentId: String
)

/**
 * Random-access file handle backed by direct USB sectors (with transparent on-the-fly
 * AES-XTS / AES-CBC decryption for APFS Encrypted and BitLocker volumes).
 */
interface VirtualUsbFileHandle : Closeable {
    val sizeBytes: Long

    @Throws(IOException::class)
    fun readAt(offset: Long, dst: ByteArray, dstOffset: Int, length: Int): Int
}

/**
 * Unified read-only filesystem abstraction mounted in memory over a USB Host [BlockDevice].
 */
interface VirtualUsbFileSystem : Closeable {
    val volumeName: String
    val formatLabel: String
    val rootDirectoryId: String

    @Throws(IOException::class)
    fun listDirectory(directoryId: String): List<VirtualUsbEntry>

    @Throws(IOException::class)
    fun openFile(entryId: String): VirtualUsbFileHandle
}
