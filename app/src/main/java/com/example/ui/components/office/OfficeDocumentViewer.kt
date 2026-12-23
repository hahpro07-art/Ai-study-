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
import androidx.compose.material.icons.automirrored.rounded.Article
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Slideshow
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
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
 * Maximizes viewport area with a single integrated reader toolbar per format and one-tap external app opening.
 */
@Composable
fun OfficeDocumentViewer(
    file: File?,
    docFormat: String,
    currentPageNumber: Int,
    isAr: Boolean,
    onSelectPage: (Int) -> Unit,
    initialDocxPaperTheme: com.example.domain.ecosystem.DocxPaperTheme = com.example.domain.ecosystem.DocxPaperTheme.AUTO,
    isFullscreen: Boolean = false,
    onToggleFullscreen: (() -> Unit)? = null,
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
    val (formatIcon, formatTint) = when (upperFormat) {
        "PPTX" -> Icons.Rounded.Slideshow to MaterialTheme.colorScheme.error
        "XLSX" -> Icons.Rounded.TableChart to semantic.success
        "TXT" -> Icons.AutoMirrored.Rounded.Article to MaterialTheme.colorScheme.secondary
        "IMAGE", "IMG" -> Icons.Rounded.Image to MaterialTheme.colorScheme.tertiary
        else -> Icons.Rounded.Description to MaterialTheme.colorScheme.primary
    }

    val openExternallyAction: (() -> Unit)? = file?.takeIf { it.exists() }?.let { localFile ->
        { OfficeExternalOpener.openExternally(context, localFile, docFormat, isAr) }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .testTag("office_document_viewer_$upperFormat")
    ) {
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
                            if (openExternallyAction != null) {
                                Spacer(modifier = Modifier.height(4.dp))
                                Button(
                                    onClick = openExternallyAction,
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
                    onOpenExternally = openExternallyAction,
                    isFullscreen = isFullscreen,
                    onToggleFullscreen = onToggleFullscreen,
                    modifier = Modifier.fillMaxSize()
                )
            }

            is OfficeLoadState.DocxReady -> {
                DocxStyledDocumentViewer(
                    document = state.document,
                    isAr = isAr,
                    initialPaperTheme = initialDocxPaperTheme,
                    onOpenExternally = openExternallyAction,
                    isFullscreen = isFullscreen,
                    onToggleFullscreen = onToggleFullscreen,
                    modifier = Modifier.fillMaxSize()
                )
            }

            is OfficeLoadState.XlsxReady -> {
                XlsxSpreadsheetViewer(
                    workbook = state.workbook,
                    currentPageNumber = currentPageNumber,
                    isAr = isAr,
                    onSelectPage = onSelectPage,
                    onOpenExternally = openExternallyAction,
                    isFullscreen = isFullscreen,
                    onToggleFullscreen = onToggleFullscreen,
                    modifier = Modifier.fillMaxSize()
                )
            }

            is OfficeLoadState.TxtReady -> {
                TxtDocumentViewer(
                    rawText = state.text,
                    fileName = file?.name.orEmpty(),
                    isAr = isAr,
                    initialPaperTheme = initialDocxPaperTheme,
                    onOpenExternally = openExternallyAction,
                    isFullscreen = isFullscreen,
                    onToggleFullscreen = onToggleFullscreen,
                    modifier = Modifier.fillMaxSize()
                )
            }

            is OfficeLoadState.ImageReady -> {
                ImageAndScanViewer(
                    file = state.file,
                    isAr = isAr,
                    onOpenExternally = openExternallyAction,
                    isFullscreen = isFullscreen,
                    onToggleFullscreen = onToggleFullscreen,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }
}
