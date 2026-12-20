package com.example.data.sources

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ArchiveEngineTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun createZip_inspect_addRemoveEntries_extract_andRepackWithPassword() = runBlocking {
        val engine = ArchiveEngine()
        val srcDir = tempFolder.newFolder("sources")
        val fileA = File(srcDir, "notlar.txt").apply { writeText("Merhaba DriveDoc Arşiv!") }
        val subDir = File(srcDir, "alt").apply { mkdirs() }
        File(subDir, "veri.csv").writeText("a,b,c\n1,2,3\n")

        val zipFile = File(tempFolder.root, "paket.zip")
        engine.createZipArchive(
            sources = listOf(fileA, subDir),
            destZipFile = zipFile,
            password = null,
            compressionLevel = ArchiveCompressionLevel.NORMAL
        )
        assertTrue(zipFile.exists())

        val initialInspect = engine.inspectArchive(zipFile)
        assertEquals(ArchiveFormat.ZIP, initialInspect.format)
        assertTrue(initialInspect.isModifiable)
        assertFalse(initialInspect.isEncrypted)
        assertTrue(initialInspect.entries.any { it.fullPath.endsWith("notlar.txt") })
        assertTrue(initialInspect.entries.any { it.fullPath.endsWith("alt/veri.csv") })

        // Add another file to existing ZIP
        val extraFile = File(srcDir, "ekstra.md").apply { writeText("# Başlık\nİçerik") }
        engine.addFilesToZip(zipFile, listOf(extraFile))
        val afterAdd = engine.inspectArchive(zipFile)
        assertTrue(afterAdd.entries.any { it.fullPath.endsWith("ekstra.md") })

        // Remove original file from ZIP
        engine.removeEntriesFromZip(zipFile, listOf("notlar.txt"))
        val afterRemove = engine.inspectArchive(zipFile)
        assertFalse(afterRemove.entries.any { it.fullPath == "notlar.txt" })
        assertTrue(afterRemove.entries.any { it.fullPath.endsWith("ekstra.md") })

        // Repack into a fresh AES-256 password-protected ZIP
        val repackedZip = File(tempFolder.root, "paket_sifreli.zip")
        engine.repackArchiveToZip(
            sourceArchive = zipFile,
            destZipFile = repackedZip,
            newPassword = "ZipSecret42!",
            compressionLevel = ArchiveCompressionLevel.MAXIMUM
        )
        val repackedInspect = engine.inspectArchive(repackedZip)
        assertTrue(repackedInspect.isEncrypted)

        // Extracting without password must raise ArchivePasswordRequiredException
        val outDir = tempFolder.newFolder("extract_out")
        try {
            engine.extractArchive(repackedZip, outDir, password = null)
            fail("Expected ArchivePasswordRequiredException")
        } catch (_: ArchivePasswordRequiredException) {
            // Expected
        }

        // Extracting with correct password succeeds
        val extractedRoot = engine.extractArchive(repackedZip, outDir, password = "ZipSecret42!")
        assertEquals("# Başlık\nİçerik", File(extractedRoot, "ekstra.md").readText())
        assertEquals("a,b,c\n1,2,3\n", File(extractedRoot, "alt/veri.csv").readText())
    }

    @Test
    fun createTarGz_inspect_andExtract() = runBlocking {
        val engine = ArchiveEngine()
        val srcDir = tempFolder.newFolder("tar_src")
        val doc = File(srcDir, "rapor.txt").apply { writeText("TAR.GZ test içeriği") }
        val tarGz = File(tempFolder.root, "arsiv.tar.gz")

        engine.createTarGzArchive(listOf(doc), tarGz)
        assertTrue(tarGz.exists())

        val inspect = engine.inspectArchive(tarGz)
        assertEquals(ArchiveFormat.TAR_GZ, inspect.format)
        assertEquals(1, inspect.fileCount)
        assertEquals("rapor.txt", inspect.entries.first().name)

        val outDir = tempFolder.newFolder("tar_out")
        val extractedDir = engine.extractArchive(tarGz, outDir)
        assertEquals("TAR.GZ test içeriği", File(extractedDir, "rapor.txt").readText())
    }

    @Test
    fun extractZip_blocksZipSlipPathTraversal() = runBlocking {
        val engine = ArchiveEngine()
        val evilZip = File(tempFolder.root, "evil.zip")
        ZipOutputStream(FileOutputStream(evilZip)).use { zos ->
            zos.putNextEntry(ZipEntry("../../escaped_evil.txt"))
            zos.write("malicious".toByteArray())
            zos.closeEntry()
        }

        val destDir = tempFolder.newFolder("safe_dest")
        try {
            engine.extractArchive(evilZip, destDir, createSubfolder = false)
            fail("Expected IOException blocking Zip-Slip traversal")
        } catch (_: IOException) {
            // Expected
        }
        assertFalse(File(tempFolder.root, "escaped_evil.txt").exists())
    }
}
