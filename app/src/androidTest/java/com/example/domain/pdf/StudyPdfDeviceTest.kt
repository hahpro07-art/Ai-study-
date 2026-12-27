package com.example.domain.pdf

import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StudyPdfDeviceTest {
    @Test fun opensLongBilingualDocumentAndSeparateReply() {
        val dir = InstrumentationRegistry.getInstrumentation().targetContext.cacheDir
        val files = listOf(
            StudyTextPdf("شرح الموضوع", "## الوحدة الأولى\n" + "السرعة Velocity = 30 m/s\n".repeat(150), true),
            StudyTextPdf("Teacher reply", "A short reply", false)
        )
        files.forEachIndexed { index, item ->
            val file = File.createTempFile("study", ".pdf", dir)
            try {
                runBlocking { file.outputStream().use { item.write(it) } }
                val fd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
                PdfRenderer(fd).use { reader ->
                    if (index == 0) assertTrue(reader.pageCount > 1) else assertEquals(1, reader.pageCount)
                    reader.openPage(reader.pageCount - 1).use { page ->
                        assertEquals(595, page.width)
                        assertEquals(842, page.height)
                    }
                }
            } finally {
                file.delete()
            }
        }
    }
}
