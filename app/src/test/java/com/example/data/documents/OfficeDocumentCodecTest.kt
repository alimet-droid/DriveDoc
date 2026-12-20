package com.example.data.documents

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class OfficeDocumentCodecTest {

    @Test
    fun docxCreateAndExtractRoundTripPreservesSpecialXmlCharacters() {
        val originalText = "Merhaba DriveDoc!\nSatır 2: A < B & C > D \"tırnak\"\n\nSon paragraf"
        val docxBytes = OfficeDocumentCodec.writeDocxBytes(originalText)
        val extracted = OfficeDocumentCodec.extractDocxText(docxBytes)
        assertEquals(originalText, extracted)
    }

    @Test
    fun docxEditPreservesExistingZipEntriesSuchAsStyles() {
        val baseZip = ByteArrayOutputStream().use { out ->
            ZipOutputStream(out).use { zos ->
                zos.putNextEntry(ZipEntry("word/document.xml"))
                zos.write("<w:document xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\"><w:body><w:p><w:r><w:t>Eski metin</w:t></w:r></w:p></w:body></w:document>".toByteArray())
                zos.closeEntry()

                zos.putNextEntry(ZipEntry("word/styles.xml"))
                zos.write("<w:styles><w:style w:styleId=\"CustomHeading\"/></w:styles>".toByteArray())
                zos.closeEntry()
            }
            out.toByteArray()
        }

        val updatedBytes = OfficeDocumentCodec.writeDocxBytes("Yeni içerik satırı", baseZip)
        assertEquals("Yeni içerik satırı", OfficeDocumentCodec.extractDocxText(updatedBytes))

        val entryNames = mutableSetOf<String>()
        ZipInputStream(ByteArrayInputStream(updatedBytes)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                entryNames.add(entry.name)
                entry = zis.nextEntry
            }
        }
        assertTrue("word/styles.xml should be preserved", entryNames.contains("word/styles.xml"))
        assertTrue("word/document.xml should exist", entryNames.contains("word/document.xml"))
    }

    @Test
    fun xlsxParsesSharedStringsWorkbookSheetNamesAndCellGrid() {
        val xlsxBytes = ByteArrayOutputStream().use { out ->
            ZipOutputStream(out).use { zos ->
                zos.putNextEntry(ZipEntry("xl/sharedStrings.xml"))
                zos.write(
                    """<?xml version="1.0" encoding="UTF-8"?>
                    <sst xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
                      <si><t>Ürün</t></si>
                      <si><t>Fiyat</t></si>
                      <si><t>Kalem</t></si>
                    </sst>""".toByteArray()
                )
                zos.closeEntry()

                zos.putNextEntry(ZipEntry("xl/workbook.xml"))
                zos.write(
                    """<?xml version="1.0" encoding="UTF-8"?>
                    <workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
                      <sheets>
                        <sheet name="Bütçe" sheetId="1" r:id="rId1" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"/>
                      </sheets>
                    </workbook>""".toByteArray()
                )
                zos.closeEntry()

                zos.putNextEntry(ZipEntry("xl/worksheets/sheet1.xml"))
                zos.write(
                    """<?xml version="1.0" encoding="UTF-8"?>
                    <worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
                      <sheetData>
                        <row r="1">
                          <c r="A1" t="s"><v>0</v></c>
                          <c r="B1" t="s"><v>1</v></c>
                        </row>
                        <row r="2">
                          <c r="A2" t="s"><v>2</v></c>
                          <c r="B2"><v>45</v></c>
                        </row>
                      </sheetData>
                    </worksheet>""".toByteArray()
                )
                zos.closeEntry()
            }
            out.toByteArray()
        }

        val sheets = OfficeDocumentCodec.parseXlsxSheets(xlsxBytes)
        assertEquals(1, sheets.size)
        assertEquals("Bütçe", sheets[0].name)
        assertEquals(2, sheets[0].rows.size)
        assertEquals(listOf("Ürün", "Fiyat"), sheets[0].rows[0])
        assertEquals(listOf("Kalem", "45"), sheets[0].rows[1])
    }

    @Test
    fun pptxParsesOrderedSlidesText() {
        val pptxBytes = ByteArrayOutputStream().use { out ->
            ZipOutputStream(out).use { zos ->
                zos.putNextEntry(ZipEntry("ppt/slides/slide2.xml"))
                zos.write(
                    """<p:sld xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main" xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main">
                      <p:cSld><p:spTree><p:sp><p:txBody><a:p><a:r><a:t>İkinci Slayt</a:t></a:r></a:p></p:txBody></p:sp></p:spTree></p:cSld>
                    </p:sld>""".toByteArray()
                )
                zos.closeEntry()

                zos.putNextEntry(ZipEntry("ppt/slides/slide1.xml"))
                zos.write(
                    """<p:sld xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main" xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main">
                      <p:cSld><p:spTree><p:sp><p:txBody>
                        <a:p><a:r><a:t>Başlık</a:t></a:r></a:p>
                        <a:p><a:r><a:t>Alt metin</a:t></a:r></a:p>
                      </p:txBody></p:sp></p:spTree></p:cSld>
                    </p:sld>""".toByteArray()
                )
                zos.closeEntry()
            }
            out.toByteArray()
        }

        val slides = OfficeDocumentCodec.parsePptxSlides(pptxBytes)
        assertEquals(2, slides.size)
        assertEquals(1, slides[0].number)
        assertEquals(listOf("Başlık", "Alt metin"), slides[0].paragraphs)
        assertEquals(2, slides[1].number)
        assertEquals(listOf("İkinci Slayt"), slides[1].paragraphs)
    }
}
