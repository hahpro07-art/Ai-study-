package com.example.domain.office

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.core.content.FileProvider
import com.example.domain.pdf.DocumentFormat
import java.io.File

/**
 * Safely launches an external Office viewer (Microsoft Office, Google Slides/Docs/Sheets, WPS, etc.)
 * via FileProvider for rare files with complex animations, VBA, or SmartArt.
 */
object OfficeExternalOpener {

    fun openExternally(
        context: Context,
        file: File,
        docFormat: String,
        isAr: Boolean
    ): Boolean {
        if (!file.exists()) {
            Toast.makeText(
                context,
                if (isAr) "الملف غير متوفر على الجهاز." else "${com.example.core.uiLabel("File is missing on device")}.",
                Toast.LENGTH_SHORT
            ).show()
            return false
        }
        val format = DocumentFormat.fromStored(docFormat)
        val mime = when (format) {
            DocumentFormat.PPTX -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"
            DocumentFormat.DOCX -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
            DocumentFormat.XLSX -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
            DocumentFormat.PDF -> "application/pdf"
            DocumentFormat.EPUB -> "application/epub+zip"
            DocumentFormat.TXT -> "text/plain"
            DocumentFormat.IMAGE -> "image/*"
        }
        return try {
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )
            val viewIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mime)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val chooser = Intent.createChooser(
                viewIntent,
                if (isAr) "فتح بواسطة..." else "${com.example.core.uiLabel("Open with")}..."
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
            true
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(
                context,
                if (isAr) "لا يوجد تطبيق خارجي يدعم فتح هذا الملف." else "${com.example.core.uiLabel("No external app found to open this file")}.",
                Toast.LENGTH_SHORT
            ).show()
            false
        } catch (_: Exception) {
            Toast.makeText(
                context,
                if (isAr) "تعذّر فتح الملف بتطبيق خارجي." else "${com.example.core.uiLabel("Unable to open file externally")}.",
                Toast.LENGTH_SHORT
            ).show()
            false
        }
    }
}
