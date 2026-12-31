package com.example.domain.pdf

import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Edits a new file, never overwriting the source or changing existing page numbers. */
internal object PdfPageEditing {
    suspend fun append(
        source: File, output: File, expectedPageCount: Int,
        template: NotebookPaperTemplate, color: NotebookPaperColor, templateFile: File
    ): Int = withContext(Dispatchers.IO) {
        PDDocument.load(source).use { document ->
            require(document.numberOfPages == expectedPageCount && expectedPageCount > 0)
            require(!document.isEncrypted) { "Encrypted PDF cannot be edited" }
            val last = document.getPage(expectedPageCount - 1)
            val crop = last.cropBox
            val rotated = last.rotation.mod(180) == 90
            val width = (if (rotated) crop.height else crop.width).toInt().coerceIn(72, 4000)
            val height = (if (rotated) crop.width else crop.height).toInt().coerceIn(72, 4000)
            NotebookPdfGenerator.createNotebookPdf(templateFile, template, color, 1, width, height)
            PDDocument.load(templateFile).use { blank -> appendPreparedPage(document, blank, output) }
        }
    }

    // Keep the donor open until save: its page content/resources may be referenced by importPage.
    internal fun appendPreparedPage(document: PDDocument, blank: PDDocument, output: File): Int {
        require(blank.numberOfPages == 1)
        val imported = document.importPage(blank.getPage(0))
        imported.resources = blank.getPage(0).resources
        document.save(output)
        return document.numberOfPages
    }

    /** Enlarges a single page in a separate copy, adding space to its displayed right side. */
    suspend fun expandCopy(source: File, output: File, page: Int, fraction: Float) = withContext(Dispatchers.IO) {
        PDDocument.load(source).use { doc ->
            require(!doc.isEncrypted)
            require(page in 1..doc.numberOfPages)
            val target = doc.getPage(page - 1)
            val box = target.cropBox
            val newBox = expandedBounds(box, target.rotation, fraction)
            target.mediaBox = newBox
            target.cropBox = newBox
            doc.save(output)
        }
    }

    internal fun expandedBounds(box: PDRectangle, rotation: Int, fraction: Float): PDRectangle {
        val amount = fraction.coerceIn(.15f, .75f)
        val l = box.lowerLeftX
        val b = box.lowerLeftY
        val w = box.width
        val h = box.height
        require(w > 0 && h > 0)
        return when (rotation.mod(360)) {
            90 -> PDRectangle(l, b, w, h * (1f + amount))
            180 -> PDRectangle(l - w * amount, b, w * (1f + amount), h)
            270 -> PDRectangle(l, b - h * amount, w, h * (1f + amount))
            else -> PDRectangle(l, b, w * (1f + amount), h)
        }
    }
}
