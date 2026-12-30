package com.bendaai.babysentry.ui.family

import androidx.compose.ui.graphics.*
import androidx.compose.ui.text.*
import androidx.compose.ui.unit.*

// Shape complex scripts with the platform fonts. Keep each page at one bit per pixel.
private const val WIDTH = 1040
private const val HEIGHT = 1440

internal fun renderedPdf(rows: List<String>, measurer: TextMeasurer): ByteArray {
    val pages = mutableListOf<ByteArray>()
    val image = ImageBitmap(WIDTH, HEIGHT)
    val canvas = Canvas(image)
    val paper = Paint().apply { color = Color.White }
    val pixels = IntArray(WIDTH * HEIGHT)
    var y = 0f

    fun finishPage() {
        image.readPixels(pixels)
        pages.add(ByteArray(pixels.size / 8) { byte ->
            var packed = 0
            repeat(8) { bit ->
                val green = (pixels[byte * 8 + bit] ushr 8) and 255
                packed = (packed shl 1) or if (green > 160) 1 else 0
            }
            packed.toByte()
        })
        y = 0f
        canvas.drawRect(0f, 0f, WIDTH.toFloat(), HEIGHT.toFloat(), paper)
    }

    canvas.drawRect(0f, 0f, WIDTH.toFloat(), HEIGHT.toFloat(), paper)
    for (row in rows) {
        val layout = measurer.measure(
            AnnotatedString(row),
            style = TextStyle(fontSize = 20.sp, lineHeight = 30.sp),
            constraints = Constraints.fixedWidth(WIDTH),
            density = Density(1f)
        )
        var line = 0
        while (line < layout.lineCount) {
            val top = layout.getLineTop(line)
            if (y + layout.getLineBottom(line) - top > HEIGHT) finishPage()
            while (line + 1 < layout.lineCount && y + layout.getLineBottom(line + 1) - top <= HEIGHT) line++
            val height = layout.getLineBottom(line) - top
            canvas.save()
            canvas.clipRect(0f, y, WIDTH.toFloat(), y + height)
            canvas.translate(0f, y - top)
            layout.multiParagraph.paint(canvas, Color.Black)
            canvas.restore()
            y += height
            line++
        }
    }
    if (y > 0) finishPage()

    return with(PdfDocument()) {
        line("%PDF-1.7")
        obj("/Type /Catalog /Pages 2 0 R")
        val kids = pages.indices.joinToString(" ") { "${4 + it * 3} 0 R" }
        obj("/Type /Pages /Count ${pages.size} /Kids [$kids]")
        obj("/Type /Font /Subtype /Type1 /BaseFont /Helvetica")
        pages.forEachIndexed { index, bitmap ->
            val imageId = 5 + index * 3
            obj(
                "/Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] " +
                        "/Resources << /Font << /F 3 0 R >> /XObject << /PageImage $imageId 0 R >> >> " +
                        "/Contents ${imageId + 1} 0 R"
            )
            obj(
                "/Type /XObject /Subtype /Image /ColorSpace /DeviceGray /BitsPerComponent 1 " +
                        "/Width $WIDTH /Height $HEIGHT", bitmap
            )
            val content = """
                0.09 0.32 0.34 rg 0 780 595 62 re f
                BT /F 16 Tf 1 1 1 rg 36 805 Td (BabySentry    ${index + 1} / ${pages.size}) Tj ET
                q 520 0 0 720 36 36 cm /PageImage Do Q
            """.trimIndent()
            obj("", content.encodeToByteArray())
        }
        bytes()
    }
}
