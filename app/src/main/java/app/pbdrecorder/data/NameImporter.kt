package app.pbdrecorder.data

import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.util.zip.ZipInputStream

/**
 * Reads student names from a CSV / text file or an Excel .xlsx file.
 * Picks the column headed "Name" / "Nama" if there is one, otherwise the
 * first column that mostly holds text (so a "No." column is skipped).
 */
object NameImporter {

    class ImportException(message: String) : Exception(message)

    fun read(fileName: String, mime: String?, input: InputStream): List<String> {
        val bytes = input.readBytes()
        val isZip = bytes.size > 4 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte()
        val lower = fileName.lowercase()
        val rows = when {
            isZip -> readXlsx(bytes)
            lower.endsWith(".xls") || (bytes.size > 8 && bytes[0] == 0xD0.toByte() && bytes[1] == 0xCF.toByte()) ->
                throw ImportException("Old Excel (.xls) files aren't supported. In Excel or Google Sheets, save it as .xlsx or .csv and try again.")
            else -> readCsv(decode(bytes))
        }
        return pickNames(rows)
    }

    private fun decode(bytes: ByteArray): String {
        // UTF-16 (Excel "Unicode text") or UTF-8 with/without BOM.
        if (bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) return String(bytes, Charsets.UTF_16LE).drop(1)
        if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) return String(bytes, Charsets.UTF_16BE).drop(1)
        return String(bytes, Charsets.UTF_8).removePrefix("﻿")
    }

    fun readCsv(text: String): List<List<String>> {
        val firstLine = text.lineSequence().firstOrNull { it.isNotBlank() } ?: return emptyList()
        val sep = listOf(',', ';', '\t').maxBy { c -> firstLine.count { it == c } }
            .takeIf { c -> firstLine.count { it == c } > 0 } ?: ','
        val rows = ArrayList<List<String>>()
        var row = ArrayList<String>()
        val cell = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < text.length) {
            val ch = text[i]
            if (inQuotes) {
                if (ch == '"') {
                    if (i + 1 < text.length && text[i + 1] == '"') { cell.append('"'); i++ } else inQuotes = false
                } else cell.append(ch)
            } else when (ch) {
                '"' -> inQuotes = true
                sep -> { row.add(cell.toString().trim()); cell.clear() }
                '\r' -> {}
                '\n' -> { row.add(cell.toString().trim()); cell.clear(); rows.add(row); row = ArrayList() }
                else -> cell.append(ch)
            }
            i++
        }
        if (cell.isNotEmpty() || row.isNotEmpty()) { row.add(cell.toString().trim()); rows.add(row) }
        return rows.filter { r -> r.any { it.isNotBlank() } }
    }

    /** Minimal .xlsx reader: first worksheet, shared + inline strings, numbers. */
    fun readXlsx(bytes: ByteArray): List<List<String>> {
        var shared: ByteArray? = null
        var sheet: ByteArray? = null
        var sheetName: String? = null
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            while (true) {
                val e = zip.nextEntry ?: break
                val name = e.name
                when {
                    name == "xl/sharedStrings.xml" -> shared = zip.readBytes()
                    name.startsWith("xl/worksheets/sheet") && name.endsWith(".xml") -> {
                        // Use the lowest-numbered sheet (normally sheet1.xml = first tab).
                        if (sheetName == null || sheetNum(name) < sheetNum(sheetName!!)) {
                            sheetName = name; sheet = zip.readBytes()
                        }
                    }
                }
            }
        }
        val data = sheet ?: throw ImportException("This doesn't look like an Excel workbook (no worksheet found).")
        val strings = shared?.let { parseShared(it) } ?: emptyList()
        return parseSheet(data, strings).filter { r -> r.any { it.isNotBlank() } }
    }

    private fun sheetNum(name: String) = name.filter { it.isDigit() }.toIntOrNull() ?: Int.MAX_VALUE

    private fun parser(bytes: ByteArray): XmlPullParser =
        XmlPullParserFactory.newInstance().apply { isNamespaceAware = false }.newPullParser().apply {
            setInput(ByteArrayInputStream(bytes), "UTF-8")
        }

    private fun parseShared(bytes: ByteArray): List<String> {
        val p = parser(bytes)
        val out = ArrayList<String>()
        val sb = StringBuilder()
        var inSi = false
        var inT = false
        var inRph = false
        while (p.next() != XmlPullParser.END_DOCUMENT) {
            when (p.eventType) {
                XmlPullParser.START_TAG -> when (p.name) {
                    "si" -> { inSi = true; sb.clear() }
                    "t" -> inT = true
                    "rPh" -> inRph = true // phonetic hints, skip
                }
                XmlPullParser.TEXT -> if (inSi && inT && !inRph) sb.append(p.text)
                XmlPullParser.END_TAG -> when (p.name) {
                    "si" -> { out.add(sb.toString()); inSi = false }
                    "t" -> inT = false
                    "rPh" -> inRph = false
                }
            }
        }
        return out
    }

    private fun colIndex(ref: String): Int {
        var n = 0
        for (c in ref) {
            if (!c.isLetter()) break
            n = n * 26 + (c.uppercaseChar() - 'A' + 1)
        }
        return n - 1
    }

    private fun parseSheet(bytes: ByteArray, strings: List<String>): List<List<String>> {
        val p = parser(bytes)
        val rows = ArrayList<List<String>>()
        var row: MutableMap<Int, String>? = null
        var col = 0
        var type: String? = null
        val value = StringBuilder()
        var inValue = false
        var nextCol = 0
        while (p.next() != XmlPullParser.END_DOCUMENT) {
            when (p.eventType) {
                XmlPullParser.START_TAG -> when (p.name) {
                    "row" -> { row = HashMap(); nextCol = 0 }
                    "c" -> {
                        val r = p.getAttributeValue(null, "r")
                        col = if (r != null) colIndex(r) else nextCol
                        nextCol = col + 1
                        type = p.getAttributeValue(null, "t")
                        value.clear()
                    }
                    "v", "t" -> inValue = true
                }
                XmlPullParser.TEXT -> if (inValue) value.append(p.text)
                XmlPullParser.END_TAG -> when (p.name) {
                    "v", "t" -> inValue = false
                    "c" -> {
                        val raw = value.toString()
                        val text = when (type) {
                            "s" -> raw.trim().toIntOrNull()?.let { strings.getOrNull(it) } ?: ""
                            else -> raw
                        }
                        row?.put(col, text.trim())
                    }
                    "row" -> {
                        val r = row ?: continue
                        val max = r.keys.maxOrNull() ?: -1
                        rows.add((0..max).map { r[it] ?: "" })
                        row = null
                    }
                }
            }
        }
        return rows
    }

    private val headerWords = setOf("name", "names", "nama", "nama murid", "nama pelajar", "student", "student name", "students", "murid", "pelajar")

    fun pickNames(rows: List<List<String>>): List<String> {
        if (rows.isEmpty()) return emptyList()
        val width = rows.maxOf { it.size }
        // 1) A header cell that says "Name"/"Nama" in the first few rows.
        for ((ri, r) in rows.take(5).withIndex()) {
            val idx = r.indexOfFirst { it.trim().lowercase().trimEnd(':') in headerWords }
            if (idx >= 0) return clean(rows.drop(ri + 1).map { it.getOrElse(idx) { "" } })
        }
        // 2) Otherwise the first column that is mostly non-numeric text.
        val best = (0 until width).firstOrNull { c ->
            val cells = rows.map { it.getOrElse(c) { "" } }.filter { it.isNotBlank() }
            cells.isNotEmpty() && cells.count { it.any(Char::isLetter) } * 2 >= cells.size
        } ?: 0
        return clean(rows.map { it.getOrElse(best) { "" } })
    }

    private fun clean(names: List<String>) = names
        .map { it.trim().replace(Regex("\\s+"), " ") }
        .filter { it.isNotEmpty() && it.any(Char::isLetter) }
}
