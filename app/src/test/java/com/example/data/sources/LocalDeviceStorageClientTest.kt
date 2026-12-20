package com.example.data.sources

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.SortOrder
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LocalDeviceStorageClientTest {

    private lateinit var client: LocalDeviceStorageClient

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val root = context.getExternalFilesDir(null) ?: File(context.filesDir, "storage")
        root.deleteRecursively()
        client = LocalDeviceStorageClient(context)
    }

    @Test
    fun `seeds default folders and respects hidden file visibility`() = runBlocking {
        val root = client.rootPath
        client.createDocument(root, ".secret.txt", "hidden".toByteArray(), "text/plain")
        client.createDocument(root, "notes.txt", "visible".toByteArray(), "text/plain")

        val visibleListing = client.listDirectory(root, SortOrder.NAME_ASC, showHidden = false)
        assertTrue(visibleListing.folders.any { it.name == "Belgeler" })
        assertTrue(visibleListing.documents.any { it.name == "notes.txt" })
        assertFalse(visibleListing.documents.any { it.name == ".secret.txt" })

        val allListing = client.listDirectory(root, SortOrder.NAME_ASC, showHidden = true)
        assertTrue(allListing.documents.any { it.name == ".secret.txt" })
    }

    @Test
    fun `copy move rename duplicate and delete work reliably`() = runBlocking {
        val root = client.rootPath
        val subDir = client.createFolder(root, "Proje")
        val doc = client.createDocument(root, "rapor.txt", "Merhaba".toByteArray(), "text/plain")

        val copied = client.copyLocal(doc.id, subDir.absolutePath)
        assertTrue(copied.exists())
        assertEquals("Merhaba", copied.readText())

        val duplicated = client.duplicateLocal(copied.absolutePath)
        assertTrue(duplicated.exists())
        assertTrue(duplicated.name != copied.name)

        val renamed = client.renameItem(duplicated.absolutePath, "final_rapor.txt")
        assertEquals("final_rapor.txt", renamed.name)
        assertTrue(renamed.exists())

        val moved = client.moveLocal(renamed.absolutePath, root)
        assertTrue(moved.exists())
        assertFalse(renamed.exists())

        client.deleteItem(moved.absolutePath)
        assertFalse(moved.exists())
    }

    @Test
    fun `compresses files and extracts zip archive cleanly`() = runBlocking {
        val root = client.rootPath
        val srcFolder = client.createFolder(root, "Kaynak")
        val f1 = client.createDocument(srcFolder.absolutePath, "a.txt", "Alpha".toByteArray(), "text/plain")
        val f2 = client.createDocument(srcFolder.absolutePath, "b.md", "# Beta".toByteArray(), "text/markdown")

        val zipFile = client.compressToZip(
            sourcePaths = listOf(f1.id, f2.id),
            destDirPath = root,
            zipName = "yedek"
        )
        assertTrue(zipFile.exists())
        assertEquals("yedek.zip", zipFile.name)

        val extractedDir = client.extractZip(zipFile.absolutePath, root)
        assertTrue(extractedDir.isDirectory)
        assertEquals("Alpha", File(extractedDir, "a.txt").readText())
        assertEquals("# Beta", File(extractedDir, "b.md").readText())
    }

    @Test
    fun `rejects zip slip traversal entries during extraction`() = runBlocking {
        val root = client.rootPath
        val maliciousZip = File(root, "malicious.zip")
        ZipOutputStream(FileOutputStream(maliciousZip)).use { zos ->
            zos.putNextEntry(ZipEntry("../../outside.txt"))
            zos.write("pwn".toByteArray())
            zos.closeEntry()
        }

        try {
            client.extractZip(maliciousZip.absolutePath, root)
            fail("Expected IOException for Zip-Slip traversal entry")
        } catch (expected: IOException) {
            assertTrue(expected.message.orEmpty().isNotBlank())
        }
    }
}
