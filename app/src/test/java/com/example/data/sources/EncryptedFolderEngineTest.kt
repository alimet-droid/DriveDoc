package com.example.data.sources

import com.example.data.model.MediaSourceConfig
import com.example.data.model.MediaSourceType
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.File
import kotlin.random.Random

class EncryptedFolderEngineTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun createVault_encryptMultiChunkFile_hideFilename_lockUnlock_andDecrypt() = runBlocking {
        val engine = EncryptedFolderEngine()
        val parentDir = tempFolder.newFolder("internal_root")
        val location = engine.createLocalVault(
            parentDir = parentDir,
            vaultName = "Gizli_Belgeler",
            password = "StrongPassword123!"
        )

        val vaultDir = File(location.folderPathOrUri)
        assertTrue(engine.isLocalVaultDirectory(vaultDir))
        assertTrue(engine.isUnlocked(location.folderPathOrUri))

        // Multi-chunk payload (> 64KB chunk size to test chunked streaming AES-256-GCM)
        val originalPayload = Random(42).nextBytes(150_000)
        val record = engine.encryptStreamIntoVault(
            location = location,
            originalName = "GizliRapor2026.pdf",
            mimeType = "application/pdf",
            originalSizeBytes = originalPayload.size.toLong(),
            originalSourceId = MediaSourceConfig.LOCAL_DEVICE_ID,
            originalSourceType = MediaSourceType.LOCAL_DEVICE_STORAGE,
            originalParentPath = parentDir.absolutePath,
            originalFullPath = File(parentDir, "GizliRapor2026.pdf").absolutePath,
            inputStream = ByteArrayInputStream(originalPayload)
        )

        // Verify plaintext filename is NOT visible on disk inside the vault directory
        val diskNames = vaultDir.listFiles()?.map { it.name }.orEmpty()
        assertFalse(diskNames.any { it.contains("GizliRapor2026") })
        assertTrue(diskNames.contains("${record.entryId}.ddenc"))

        // Lock vault and ensure wrong password is rejected
        engine.lockVault(location.folderPathOrUri)
        assertFalse(engine.isUnlocked(location.folderPathOrUri))

        try {
            engine.unlockVault(location, "WrongPassword999")
            fail("Expected VaultWrongPasswordException for wrong password")
        } catch (_: VaultWrongPasswordException) {
            // Expected
        }

        // Unlock with correct password and verify entries + full byte-for-byte decryption
        val (manifest, entries) = engine.unlockVault(location, "StrongPassword123!")
        assertEquals("Gizli_Belgeler", manifest.name)
        assertEquals(1, entries.size)
        assertEquals("GizliRapor2026.pdf", entries.first().originalName)

        val restoredFile = File(tempFolder.newFolder("restore_target"), "GizliRapor2026.pdf")
        engine.decryptEntryToFile(location, entries.first(), restoredFile)
        assertArrayEquals(originalPayload, restoredFile.readBytes())

        // Delete entry and confirm vault becomes empty
        val remaining = engine.deleteEntry(location, entries.first().entryId)
        assertTrue(remaining.isEmpty())
        assertFalse(File(vaultDir, "${record.entryId}.ddenc").exists())
    }

    @Test
    fun discoverLocalVaults_findsVaultsAcrossInternalAndUsbRoots() = runBlocking {
        val engine = EncryptedFolderEngine()
        val internalRoot = tempFolder.newFolder("internal")
        val usbRoot = tempFolder.newFolder("usb_drive")

        val v1 = engine.createLocalVault(internalRoot, "Kasa_Dahili", "pass1234", storageLabel = "Dahili Depolama")
        val v2 = engine.createLocalVault(usbRoot, "Kasa_USB", "pass5678", storageLabel = "USB Bellek")

        val discovered = engine.discoverLocalVaults(
            roots = listOf(
                Triple(internalRoot, MediaSourceConfig.LOCAL_DEVICE_ID, "Dahili Depolama"),
                Triple(usbRoot, MediaSourceConfig.LOCAL_DEVICE_ID, "USB Bellek")
            )
        )

        assertEquals(2, discovered.size)
        assertTrue(discovered.any { it.id == v1.id && it.name == "Kasa_Dahili" })
        assertTrue(discovered.any { it.id == v2.id && it.name == "Kasa_USB" })
    }

    @Test
    fun buildVaultKey_isDeterministicAndDistinctAcrossPaths() {
        val k1 = com.example.data.sources.usb.EncryptedDiskPasswordStore.buildVaultKey("/storage/emulated/0/Gizli_Kasa")
        val k1Trimmed = com.example.data.sources.usb.EncryptedDiskPasswordStore.buildVaultKey("  /storage/emulated/0/Gizli_Kasa  ")
        val k2 = com.example.data.sources.usb.EncryptedDiskPasswordStore.buildVaultKey("/storage/USB-1234/Gizli_Kasa")

        assertEquals(32, k1.length)
        assertEquals(k1, k1Trimmed)
        assertFalse(k1 == k2)
        assertTrue(k1.matches(Regex("^[0-9a-f]{32}$")))
    }
}
