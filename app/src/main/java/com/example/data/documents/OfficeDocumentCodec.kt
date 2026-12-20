package com.example.data.documents

import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.StringReader
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

data class SpreadsheetSheet(
    val name: String,
    val rows: List<List<String>>
)

data class PresentationSlide(
    val number: Int,
    val paragraphs: List<String>
)

/**
 * Pure-Kotlin OOXML (Word .docx, Excel .xlsx, PowerPoint .pptx) codec built directly on
 * standard ZIP + XmlPullParser APIs with zero extra native/third-party dependencies.
 */
object OfficeDocumentCodec {

    private fun newXmlParser(): XmlPullParser {
        val factory = XmlPullParserFactory.newInstance()
        factory.isNamespaceAware = true
        return factory.newPullParser()
    }

    /**
     * Extracts readable plain text (paragraph-separated) from a `.docx` file.
     */
    fun extractDocxText(docxBytes: ByteArray): String {
        val entries = unzipEntries(docxBytes)
        val docXml = entries["word/document.xml"]
            ?: throw IllegalArgumentException("Geçerli bir Word (.docx) dosyası değil.")
        return parseWordDocumentXml(String(docXml, Charsets.UTF_8))
    }

    /**
     * Updates an existing `.docx` ZIP package with edited text (preserving styles/relationships)
     * or builds a brand-new valid `.docx` file from scratch when [originalDocxBytes] is null.
     */
    fun writeDocxBytes(plainText: String, originalDocxBytes: ByteArray? = null): ByteArray {
        val newDocumentXml = buildWordDocumentXml(plainText).toByteArray(Charsets.UTF_8)
        if (originalDocxBytes != null && originalDocxBytes.isNotEmpty()) {
            val entries = unzipEntries(originalDocxBytes)
            if (entries.containsKey("word/document.xml")) {
                val updated = LinkedHashMap(entries)
                updated["word/document.xml"] = newDocumentXml
                return zipEntries(updated)
            }
        }
        val freshEntries = linkedMapOf(
            "[Content_Types].xml" to MINIMAL_CONTENT_TYPES_XML.toByteArray(Charsets.UTF_8),
            "_rels/.rels" to MINIMAL_RELS_XML.toByteArray(Charsets.UTF_8),
            "word/_rels/document.xml.rels" to MINIMAL_DOC_RELS_XML.toByteArray(Charsets.UTF_8),
            "word/document.xml" to newDocumentXml
        )
        return zipEntries(freshEntries)
    }

    /**
     * Parses an Excel `.xlsx` workbook into named sheets with grid rows.
     */
    fun parseXlsxSheets(xlsxBytes: ByteArray, maxRowsPerSheet: Int = 500): List<SpreadsheetSheet> {
        val entries = unzipEntries(xlsxBytes)
        val sharedStrings = entries["xl/sharedStrings.xml"]?.let {
            parseSharedStrings(String(it, Charsets.UTF_8))
        } ?: emptyList()

        val sheetNames = entries["xl/workbook.xml"]?.let {
            parseWorkbookSheetNames(String(it, Charsets.UTF_8))
        } ?: emptyList()

        val sheetKeys = entries.keys
            .filter { it.startsWith("xl/worksheets/sheet") && it.endsWith(".xml") }
            .sortedBy { key ->
                key.removePrefix("xl/worksheets/sheet").removeSuffix(".xml").toIntOrNull() ?: Int.MAX_VALUE
            }

        return sheetKeys.mapIndexed { idx, key ->
            val xml = String(entries[key] ?: ByteArray(0), Charsets.UTF_8)
            val rows = parseWorksheetRows(xml, sharedStrings, maxRowsPerSheet)
            val name = sheetNames.getOrNull(idx)?.takeIf { it.isNotBlank() } ?: "Sayfa ${idx + 1}"
            SpreadsheetSheet(name = name, rows = rows)
        }
    }

    /**
     * Parses a PowerPoint `.pptx` file into ordered slides with extracted paragraph text.
     */
    fun parsePptxSlides(pptxBytes: ByteArray): List<PresentationSlide> {
        val entries = unzipEntries(pptxBytes)
        val slideKeys = entries.keys
            .filter { it.startsWith("ppt/slides/slide") && it.endsWith(".xml") }
            .sortedBy { key ->
                key.removePrefix("ppt/slides/slide").removeSuffix(".xml").toIntOrNull() ?: Int.MAX_VALUE
            }

        return slideKeys.mapIndexed { idx, key ->
            val xml = String(entries[key] ?: ByteArray(0), Charsets.UTF_8)
            val paragraphs = parseSlideParagraphs(xml)
            PresentationSlide(number = idx + 1, paragraphs = paragraphs)
        }
    }

    private fun parseWordDocumentXml(xml: String): String {
        val parser = newXmlParser()
        parser.setInput(StringReader(xml))
        val paragraphs = mutableListOf<String>()
        var currentParagraph: StringBuilder? = null
        var insideText = false

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    when (parser.name) {
                        "p" -> currentParagraph = StringBuilder()
                        "t" -> insideText = true
                        "tab" -> currentParagraph?.append('\t')
                        "br", "cr" -> currentParagraph?.append('\n')
                    }
                }
                XmlPullParser.TEXT -> {
                    if (insideText) {
                        currentParagraph?.append(parser.text.orEmpty())
                    }
                }
                XmlPullParser.END_TAG -> {
                    when (parser.name) {
                        "t" -> insideText = false
                        "p" -> {
                            currentParagraph?.let { paragraphs.add(it.toString()) }
                            currentParagraph = null
                        }
                    }
                }
            }
            event = parser.next()
        }
        return paragraphs.joinToString("\n")
    }

    private fun buildWordDocumentXml(plainText: String): String {
        val lines = plainText.replace("\r\n", "\n").replace("\r", "\n").split("\n")
        val sb = StringBuilder()
        sb.append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        sb.append(
            """<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"><w:body>"""
        )
        for (line in lines) {
            sb.append("<w:p>")
            if (line.isNotEmpty()) {
                sb.append("""<w:r><w:t xml:space="preserve">""")
                sb.append(escapeXml(line))
                sb.append("</w:t></w:r>")
            }
            sb.append("</w:p>")
        }
        sb.append("<w:sectPr/></w:body></w:document>")
        return sb.toString()
    }

    private fun parseSharedStrings(xml: String): List<String> {
        val parser = newXmlParser()
        parser.setInput(StringReader(xml))
        val results = mutableListOf<String>()
        var current: StringBuilder? = null
        var insideT = false

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    when (parser.name) {
                        "si" -> current = StringBuilder()
                        "t" -> insideT = true
                    }
                }
                XmlPullParser.TEXT -> {
                    if (insideT) current?.append(parser.text.orEmpty())
                }
                XmlPullParser.END_TAG -> {
                    when (parser.name) {
                        "t" -> insideT = false
                        "si" -> {
                            results.add(current?.toString().orEmpty())
                            current = null
                        }
                    }
                }
            }
            event = parser.next()
        }
        return results
    }

    private fun parseWorkbookSheetNames(xml: String): List<String> {
        val parser = newXmlParser()
        parser.setInput(StringReader(xml))
        val names = mutableListOf<String>()
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG && parser.name == "sheet") {
                val n = parser.getAttributeValue(null, "name")
                if (!n.isNullOrBlank()) names.add(n)
            }
            event = parser.next()
        }
        return names
    }

    private fun parseWorksheetRows(
        xml: String,
        sharedStrings: List<String>,
        maxRows: Int
    ): List<List<String>> {
        val parser = newXmlParser()
        parser.setInput(StringReader(xml))
        val rows = mutableListOf<List<String>>()
        var currentRow: MutableList<String>? = null
        var cellType: String? = null
        var cellColIndex = 0
        var insideV = false
        var insideInlineT = false
        val valueBuf = StringBuilder()

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT && rows.size < maxRows) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    when (parser.name) {
                        "row" -> currentRow = mutableListOf()
                        "c" -> {
                            cellType = parser.getAttributeValue(null, "t")
                            val ref = parser.getAttributeValue(null, "r")
                            cellColIndex = if (!ref.isNullOrBlank()) {
                                columnRefToIndex(ref)
                            } else {
                                currentRow?.size ?: 0
                            }
                            valueBuf.setLength(0)
                        }
                        "v" -> insideV = true
                        "t" -> if (cellType == "inlineStr") insideInlineT = true
                    }
                }
                XmlPullParser.TEXT -> {
                    if (insideV || insideInlineT) {
                        valueBuf.append(parser.text.orEmpty())
                    }
                }
                XmlPullParser.END_TAG -> {
                    when (parser.name) {
                        "v" -> insideV = false
                        "t" -> insideInlineT = false
                        "c" -> {
                            val raw = valueBuf.toString()
                            val resolved = when (cellType) {
                                "s" -> raw.toIntOrNull()?.let { sharedStrings.getOrNull(it) } ?: raw
                                "b" -> if (raw == "1") "TRUE" else "FALSE"
                                else -> raw
                            }
                            val row = currentRow
                            if (row != null) {
                                while (row.size < cellColIndex && row.size < 64) {
                                    row.add("")
                                }
                                if (cellColIndex < 64) {
                                    if (cellColIndex < row.size) {
                                        row[cellColIndex] = resolved
                                    } else {
                                        row.add(resolved)
                                    }
                                }
                            }
                            cellType = null
                        }
                        "row" -> {
                            currentRow?.let { row ->
                                if (row.any { it.isNotBlank() }) {
                                    rows.add(row)
                                }
                            }
                            currentRow = null
                        }
                    }
                }
            }
            event = parser.next()
        }
        return rows
    }

    private fun parseSlideParagraphs(xml: String): List<String> {
        val parser = newXmlParser()
        parser.setInput(StringReader(xml))
        val paragraphs = mutableListOf<String>()
        var current: StringBuilder? = null
        var insideT = false

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    when (parser.name) {
                        "p" -> current = StringBuilder()
                        "t" -> insideT = true
                        "br" -> current?.append('\n')
                    }
                }
                XmlPullParser.TEXT -> {
                    if (insideT) current?.append(parser.text.orEmpty())
                }
                XmlPullParser.END_TAG -> {
                    when (parser.name) {
                        "t" -> insideT = false
                        "p" -> {
                            val text = current?.toString()?.trim().orEmpty()
                            if (text.isNotEmpty()) paragraphs.add(text)
                            current = null
                        }
                    }
                }
            }
            event = parser.next()
        }
        return paragraphs
    }

    private fun columnRefToIndex(ref: String): Int {
        var col = 0
        for (ch in ref) {
            if (ch in 'A'..'Z') {
                col = col * 26 + (ch - 'A' + 1)
            } else if (ch in 'a'..'z') {
                col = col * 26 + (ch - 'a' + 1)
            } else {
                break
            }
        }
        return (col - 1).coerceAtLeast(0)
    }

    private fun escapeXml(text: String): String {
        val out = StringBuilder(text.length + 16)
        for (c in text) {
            when (c) {
                '&' -> out.append("&amp;")
                '<' -> out.append("&lt;")
                '>' -> out.append("&gt;")
                '"' -> out.append("&quot;")
                '\'' -> out.append("&apos;")
                else -> out.append(c)
            }
        }
        return out.toString()
    }

    private fun unzipEntries(bytes: ByteArray): Map<String, ByteArray> {
        val map = LinkedHashMap<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
            var entry = zis.nextEntry
            var totalBytes = 0
            while (entry != null) {
                if (!entry.isDirectory && !entry.name.contains("..")) {
                    val out = ByteArrayOutputStream()
                    val buf = ByteArray(8192)
                    var n = zis.read(buf)
                    while (n > 0) {
                        totalBytes += n
                        if (totalBytes > MAX_UNCOMPRESSED_BYTES) {
                            throw IllegalArgumentException("Office dosyası çok büyük (en fazla 32 MB).")
                        }
                        out.write(buf, 0, n)
                        n = zis.read(buf)
                    }
                    map[entry.name] = out.toByteArray()
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
        return map
    }

    private fun zipEntries(entries: Map<String, ByteArray>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zos ->
            entries.forEach { (name, data) ->
                zos.putNextEntry(ZipEntry(name))
                zos.write(data)
                zos.closeEntry()
            }
        }
        return out.toByteArray()
    }

    private const val MAX_UNCOMPRESSED_BYTES = 32 * 1024 * 1024

    private const val MINIMAL_CONTENT_TYPES_XML =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
  <Default Extension="xml" ContentType="application/xml"/>
  <Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>
</Types>"""

    private const val MINIMAL_RELS_XML =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/>
</Relationships>"""

    private const val MINIMAL_DOC_RELS_XML =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"/>"""
}
