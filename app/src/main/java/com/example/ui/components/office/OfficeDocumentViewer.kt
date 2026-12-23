package com.example.ui.components.office

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Article
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Slideshow
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.domain.office.DocxDocument
import com.example.domain.office.DocxVisualParser
import com.example.domain.office.OfficeExternalOpener
import com.example.domain.office.PptxPresentation
import com.example.domain.office.PptxVisualParser
import com.example.domain.office.XlsxVisualParser
import com.example.domain.office.XlsxWorkbook
import com.example.domain.pdf.MultiFormatDocumentExtractor
import com.example.ui.theme.ScholarRadius
import com.example.ui.theme.scholarColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

private sealed interface OfficeLoadState {
    data object Loading : OfficeLoadState
    data class PptxReady(val presentation: PptxPresentation) : OfficeLoadState
    data class DocxReady(val document: DocxDocument) : OfficeLoadState
    data class XlsxReady(val workbook: XlsxWorkbook) : OfficeLoadState
    data class TxtReady(val text: String, val lineCount: Int) : OfficeLoadState
    data class ImageReady(val file: File) : OfficeLoadState
    data class Failed(val message: String) : OfficeLoadState
}

/**
 * Unified offline visual viewer for PPTX, DOCX, XLSX, TXT/MD/CSV, and standalone IMAGE documents.
 * Renders real slides, styled Word pages, interactive spreadsheets, rich plain-text reader,
 * and adaptive high-res image/scan viewer with a one-tap "Open externally" button.
 */
@Composable
fun OfficeDocumentViewer(
    file: File?,
    docFormat: String,
    currentPageNumber: Int,
    isAr: Boolean,
    onSelectPage: (Int) -> Unit,
    initialDocxPaperTheme: com.example.domain.ecosystem.DocxPaperTheme = com.example.domain.ecosystem.DocxPaperTheme.AUTO,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val upperFormat = docFormat.uppercase()
    val fileKey = "${file?.absolutePath}_${file?.lastModified()}_$upperFormat"

    val state = produceState<OfficeLoadState>(initialValue = OfficeLoadState.Loading, fileKey) {
        if (file == null || !file.exists()) {
            value = OfficeLoadState.Failed(
                if (isAr) "الملف غير متوفر محلياً على الجهاز." else "File is not available locally on device."
            )
            return@produceState
        }
        value = when (upperFormat) {
            "PPTX" -> {
                val parsed = PptxVisualParser.parse(file)
                if (parsed.slides.isEmpty() && parsed.warningMessage != null) {
                    OfficeLoadState.Failed(parsed.warningMessage)
                } else {
                    OfficeLoadState.PptxReady(parsed)
                }
            }
            "DOCX" -> {
                val parsed = DocxVisualParser.parse(file)
                if (parsed.blocks.isEmpty() && parsed.warningMessage != null) {
                    OfficeLoadState.Failed(parsed.warningMessage)
                } else {
                    OfficeLoadState.DocxReady(parsed)
                }
            }
            "XLSX" -> {
                val parsed = XlsxVisualParser.parse(file)
                if (parsed.sheets.isEmpty() && parsed.warningMessage != null) {
                    OfficeLoadState.Failed(parsed.warningMessage)
                } else {
                    OfficeLoadState.XlsxReady(parsed)
                }
            }
            "TXT" -> {
                val content = withContext(Dispatchers.IO) {
                    MultiFormatDocumentExtractor.readTextPreservingEncoding(file)
                }
                OfficeLoadState.TxtReady(content, content.count { it == '\n' } + 1)
            }
            "IMAGE", "IMG" -> OfficeLoadState.ImageReady(file)
            else -> OfficeLoadState.Failed(if (isAr) "صيغة غير مدعومة للعرض المرئي." else "Unsupported visual document format.")
        }
    }.value

    val semantic = MaterialTheme.scholarColors
    val (formatIcon, formatLabel, formatTint) = when (upperFormat) {
        "PPTX" -> Triple(Icons.Rounded.Slideshow, if (isAr) "عرض PowerPoint" else "PowerPoint Deck", MaterialTheme.colorScheme.error)
        "XLSX" -> Triple(Icons.Rounded.TableChart, if (isAr) "جدول Excel" else "Excel Workbook", semantic.success)
        "TXT" -> Triple(Icons.Rounded.Article, if (isAr) "مستند نصي" else "Text Document", MaterialTheme.colorScheme.secondary)
        "IMAGE", "IMG" -> Triple(Icons.Rounded.Image, if (isAr) "صورة / مستند ممسوح" else "Image / Scan", MaterialTheme.colorScheme.tertiary)
        else -> Triple(Icons.Rounded.Description, if (isAr) "مستند Word" else "Word Document", MaterialTheme.colorScheme.primary)
    }

    val summaryText = when (state) {
        is OfficeLoadState.PptxReady -> if (isAr) "${state.presentation.slides.size} شريحة" else "${state.presentation.slides.size} slides"
        is OfficeLoadState.DocxReady -> if (isAr) "${state.document.blocks.size} عنصر منسّق" else "${state.document.blocks.size} styled blocks"
        is OfficeLoadState.XlsxReady -> if (isAr) "${state.workbook.sheets.size} ورقة" else "${state.workbook.sheets.size} sheets"
        is OfficeLoadState.TxtReady -> if (isAr) "${state.lineCount} سطر" else "${state.lineCount} lines"
        is OfficeLoadState.ImageReady -> if (isAr) "دقة أصلية كاملة" else "Original lossless quality"
        else -> if (isAr) "عرض دون إنترنت" else "Offline viewer"
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .testTag("office_document_viewer_$upperFormat")
    ) {
        // Slim visual viewer status bar with external app fallback
        Surface(
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(ScholarRadius.xs),
                    color = formatTint.copy(alpha = 0.12f)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = formatIcon,
                            contentDescription = null,
                            tint = formatTint,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = formatLabel,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = formatTint
                        )
                    }
                }
                Text(
                    text = summaryText,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                if (file != null && file.exists()) {
                    IconButton(
                        onClick = { OfficeExternalOpener.openExternally(context, file, docFormat, isAr) },
                        modifier = Modifier.testTag("office_open_external_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                            contentDescription = if (isAr) "فتح بتطبيق خارجي" else "Open in external app",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))

        when (state) {
            OfficeLoadState.Loading -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CircularProgressIndicator(strokeWidth = 2.5.dp, modifier = Modifier.size(32.dp))
                        Text(
                            text = if (isAr) "جارٍ تجهيز العرض المرئي للملف..." else "Preparing visual preview...",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            is OfficeLoadState.Failed -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Surface(
                        shape = RoundedCornerShape(ScholarRadius.md),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(
                            modifier = Modifier.padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = formatIcon,
                                contentDescription = null,
                                tint = formatTint,
                                modifier = Modifier.size(36.dp)
                            )
                            Text(
                                text = state.message,
                                style = MaterialTheme.typography.bodyMedium,
                                textAlign = TextAlign.Center,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            if (file != null && file.exists()) {
                                Spacer(modifier = Modifier.height(4.dp))
                                Button(
                                    onClick = { OfficeExternalOpener.openExternally(context, file, docFormat, isAr) },
                                    shape = RoundedCornerShape(ScholarRadius.sm)
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.size(8.dp))
                                    Text(if (isAr) "فتح بتطبيق خارجي" else "Open externally")
                                }
                            }
                        }
                    }
                }
            }

            is OfficeLoadState.PptxReady -> {
                PptxSlideDeckViewer(
                    presentation = state.presentation,
                    currentPageNumber = currentPageNumber,
                    isAr = isAr,
                    onSelectPage = onSelectPage,
                    modifier = Modifier.weight(1f)
                )
            }

            is OfficeLoadState.DocxReady -> {
                DocxStyledDocumentViewer(
                    document = state.document,
                    isAr = isAr,
                    initialPaperTheme = initialDocxPaperTheme,
                    modifier = Modifier.weight(1f)
                )
            }

            is OfficeLoadState.XlsxReady -> {
                XlsxSpreadsheetViewer(
                    workbook = state.workbook,
                    currentPageNumber = currentPageNumber,
                    isAr = isAr,
                    onSelectPage = onSelectPage,
                    modifier = Modifier.weight(1f)
                )
            }

            is OfficeLoadState.TxtReady -> {
                TxtDocumentViewer(
                    rawText = state.text,
                    fileName = file?.name.orEmpty(),
                    isAr = isAr,
                    initialPaperTheme = initialDocxPaperTheme,
                    modifier = Modifier.weight(1f)
                )
            }

            is OfficeLoadState.ImageReady -> {
                ImageAndScanViewer(
                    file = state.file,
                    isAr = isAr,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}
