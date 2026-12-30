package com.bendaai.babysentry.ui.family

import androidx.compose.ui.text.TextMeasurer
import babysentry.shared.generated.resources.Res
import com.bendaai.babysentry.domain.sleep.FamilyReport

// Embedded monospaced TrueType subset. Use glyph IDs as CIDs and supply
// ToUnicode so Cyrillic text remains searchable and selectable on every platform.
internal suspend fun FamilyReport.pdf(measurer: TextMeasurer? = null): ByteArray {
    val font = Res.readBytes("files/Report.ttf")
    val glyphs = Res.readBytes("files/Report.map").decodeToString().lines().associate {
        it.substringBefore(' ').toInt().toChar() to it.substringAfter(' ').toInt()
    }
    val rows = printable()
    if (measurer != null && rows.any { row -> row.any { it !in glyphs && it != '\n' } }) {
        return renderedPdf(rows, measurer)
    }
    fun Int.hex() = toString(16).padStart(4, '0')
    fun encode(line: String) =
        line.map { glyphs[it] ?: glyphs.getValue('?') }.joinToString("") { it.hex() }

    val mapping = buildString {
        appendLine("/CIDInit /ProcSet findresource begin 12 dict begin begincmap")
        appendLine("/CIDSystemInfo << /Registry (Adobe) /Ordering (UCS) /Supplement 0 >> def")
        appendLine("/CMapName /BabySentry def /CMapType 2 def")
        appendLine("1 begincodespacerange <0000> <FFFF> endcodespacerange")
        glyphs.entries.distinctBy { it.value }.chunked(90).forEach { part ->
            appendLine("${part.size} beginbfchar")
            part.forEach { appendLine("<${it.value.hex()}> <${it.key.code.hex()}>") }
            appendLine("endbfchar")
        }
        appendLine("endcmap CMapName currentdict /CMap defineresource pop end end")
    }
    val pages =
        rows.flatMap { row -> row.lines().flatMap { it.chunked(85).ifEmpty { listOf("") } } }
            .chunked(48)
    val document = PdfDocument()
    with(document) {
        line("%PDF-1.7")
        obj("/Type /Catalog /Pages 2 0 R")
        obj("/Type /Pages /Count ${pages.size} /Kids [${pages.indices.joinToString(" ") { "${8 + it * 2} 0 R" }}]")
        obj("/Type /Font /Subtype /Type0 /BaseFont /DejaVuSansMono /Encoding /Identity-H /DescendantFonts [4 0 R] /ToUnicode 7 0 R")
        obj("/Type /Font /Subtype /CIDFontType2 /BaseFont /DejaVuSansMono /CIDSystemInfo << /Registry (Adobe) /Ordering (Identity) /Supplement 0 >> /FontDescriptor 5 0 R /DW 602 /CIDToGIDMap /Identity")
        obj("/Type /FontDescriptor /FontName /DejaVuSansMono /Flags 33 /FontBBox [-560 -375 720 1050] /ItalicAngle 0 /Ascent 928 /Descent -236 /CapHeight 730 /StemV 80 /FontFile2 6 0 R")
        obj("/Length1 ${font.size}", font)
        obj("", mapping.encodeToByteArray())
        pages.forEachIndexed { index, rows ->
            obj("/Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] /Resources << /Font << /F 3 0 R >> >> /Contents ${9 + 2 * index} 0 R")
            val content = buildString {
                appendLine("0.09 0.32 0.34 rg 0 780 595 62 re f")
                appendLine("BT /F 16 Tf 1 1 1 rg 36 805 Td <${encode("BabySentry    ${index + 1} / ${pages.size}")}> Tj ET")
                appendLine("BT /F 10 Tf 0.10 0.14 0.23 rg 36 754 Td 15 TL")
                rows.forEach { appendLine("<${encode(it)}> Tj T*") }
                appendLine("ET")
            }
            obj("", content.encodeToByteArray())
        }
    }
    return document.bytes()
}

internal class PdfDocument {
    private val chunks = mutableListOf<ByteArray>()
    private val offsets = mutableListOf<Int>()
    private var offset = 0
    private fun write(data: ByteArray) {
        chunks.add(data); offset += data.size
    }

    fun line(value: String) = write((value + "\n").encodeToByteArray())
    fun obj(value: String, stream: ByteArray? = null) {
        offsets.add(offset)
        line("${offsets.size} 0 obj")
        if (stream == null) line("<< $value >>") else {
            line("<< $value /Length ${stream.size} >>\nstream")
            write(stream)
            line("\nendstream")
        }
        line("endobj")
    }

    fun bytes(): ByteArray {
        val xref = offset
        line("xref\n0 ${offsets.size + 1}\n0000000000 65535 f ")
        offsets.forEach { line(it.toString().padStart(10, '0') + " 00000 n ") }
        line("trailer\n<< /Size ${offsets.size + 1} /Root 1 0 R >>\nstartxref\n$xref\n%%EOF")
        val result = ByteArray(offset)
        var cursor = 0
        chunks.forEach { it.copyInto(result, cursor); cursor += it.size }
        return result
    }
}
