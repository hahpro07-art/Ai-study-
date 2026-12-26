package com.example.ui.components.office

import androidx.compose.material.icons.rounded.MoreVert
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
import com.example.domain.office.OfficeDocumentCache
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
    val upperFormat = androidx.compose.runtime.remember(docFormat, file?.name) {
        val raw = docFormat.trim().uppercase()
        val ext = file?.extension?.trim()?.lowercase().orEmpty()
        when {
            raw in setOf("PPTX", "DOCX", "XLSX", "TXT", "IMAGE", "IMG") -> raw
            ext in setOf("pptx", "ppsx", "potx") -> "PPTX"
            ext in setOf("docx", "docm", "dotx") -> "DOCX"
            ext in setOf("xlsx", "xlsm") -> "XLSX"
            ext in setOf("txt", "md", "csv", "tsv", "log", "json") -> "TXT"
            ext in setOf("png", "jpg", "jpeg", "webp", "bmp") -> "IMAGE"
            ext in setOf("ppt", "doc", "xls") -> "LEGACY_${ext.uppercase()}"
            else -> raw
        }
    }
    val fileExists = file != null && file.exists()
    val fileMod = if (fileExists) file.lastModified() else 0L
    val fileLen = if (fileExists) file.length() else 0L
    val fileKey = "${file?.absolutePath}_${fileMod}_${fileLen}_$upperFormat"

    // Synchronous cache peek avoids flashing a loading spinner when returning to a cached document
    val cachedInitialState = androidx.compose.runtime.remember(fileKey) {
        if (file == null || !fileExists) return@remember OfficeLoadState.Loading
        when (upperFormat) {
            "PPTX" -> OfficeDocumentCache.peekPptx(file)?.let { OfficeLoadState.PptxReady(it) }
            "DOCX" -> OfficeDocumentCache.peekDocx(file)?.let { OfficeLoadState.DocxReady(it) }
            "XLSX" -> OfficeDocumentCache.peekXlsx(file)?.let { OfficeLoadState.XlsxReady(it) }
            "TXT" -> OfficeDocumentCache.peekTxt(file)?.let {
                OfficeLoadState.TxtReady(it, it.count { ch -> ch == '\n' } + 1)
            }
            "IMAGE", "IMG" -> OfficeLoadState.ImageReady(file)
            else -> null
        } ?: OfficeLoadState.Loading
    }

    val state = produceState<OfficeLoadState>(initialValue = cachedInitialState, fileKey) {
        if (file == null || !fileExists) {
            value = OfficeLoadState.Failed(
                if (isAr) "الملف غير متوفر محلياً على الجهاز." else "File is not available locally on device."
            )
            return@produceState
        }
        if (cachedInitialState !is OfficeLoadState.Loading) {
            value = cachedInitialState
            return@produceState
        }
        value = try {
            when (upperFormat) {
                "PPTX" -> {
                    val parsed = PptxVisualParser.parse(file)
                    if (parsed.slides.isEmpty()) {
                        OfficeLoadState.Failed(
                            parsed.warningMessage ?: if (isAr) "تعذّر قراءة شرائح العرض التقديمي. افتحه بتطبيق خارجي." else "Unable to read presentation slides. Try opening externally."
                        )
                    } else {
                        OfficeLoadState.PptxReady(parsed)
                    }
                }
                "DOCX" -> {
                    val parsed = DocxVisualParser.parse(file)
                    if (parsed.blocks.isEmpty()) {
                        OfficeLoadState.Failed(
                            parsed.warningMessage ?: if (isAr) "تعذّر عرض مستند Word. افتحه بتطبيق خارجي." else "Unable to render Word document. Try opening externally."
                        )
                    } else {
                        OfficeLoadState.DocxReady(parsed)
                    }
                }
                "XLSX" -> {
                    val parsed = XlsxVisualParser.parse(file)
                    if (parsed.sheets.isEmpty()) {
                        OfficeLoadState.Failed(
                            parsed.warningMessage ?: if (isAr) "تعذّر عرض جدول Excel. افتحه بتطبيق خارجي." else "Unable to render Excel workbook. Try opening externally."
                        )
                    } else {
                        OfficeLoadState.XlsxReady(parsed)
                    }
                }
                "TXT" -> {
                    val cached = OfficeDocumentCache.getTxt(file)
                    val content = if (cached != null) {
                        cached
                    } else {
                        withContext(Dispatchers.IO) {
                            MultiFormatDocumentExtractor.readTextPreservingEncoding(file).also {
                                OfficeDocumentCache.putTxt(file, it)
                            }
                        }
                    }
                    OfficeLoadState.TxtReady(content, content.count { it == '\n' } + 1)
                }
                "IMAGE", "IMG" -> OfficeLoadState.ImageReady(file)
                "LEGACY_DOC", "LEGACY_PPT", "LEGACY_XLS" -> OfficeLoadState.Failed(
                    if (isAr) {
                        "هذا الملف بصيغة Office القديمة (${upperFormat.removePrefix("LEGACY_")}). يرجى تحويله إلى DOCX/PPTX/XLSX أو فتحه بتطبيق خارجي."
                    } else {
                        "This file uses a legacy binary Office format (${upperFormat.removePrefix("LEGACY_")}). Convert it to DOCX/PPTX/XLSX or open externally."
                    }
                )
                else -> OfficeLoadState.Failed(if (isAr) "صيغة غير مدعومة للعرض المرئي." else "Unsupported visual document format.")
            }
        } catch (ce: kotlinx.coroutines.CancellationException) {
            throw ce
        } catch (e: Throwable) {
            com.example.core.AppLogger.e("OfficeDocumentViewer", "Failed rendering $upperFormat", e)
            OfficeLoadState.Failed(
                if (isAr) "حدث خطأ أثناء عرض الملف. يمكنك فتحه بتطبيق خارجي." else "An error occurred while rendering this file. You can open it externally."
            )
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
                Column(modifier = Modifier.fillMaxSize()) {
                    state.presentation.warningMessage?.takeIf { it.isNotBlank() }?.let { note ->
                        PartialPreviewNoticeBanner(
                            message = note,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    PptxSlideDeckViewer(
                        presentation = state.presentation,
                        currentPageNumber = currentPageNumber,
                        isAr = isAr,
                        onSelectPage = onSelectPage,
                        onOpenExternally = openExternallyAction,
                        isFullscreen = isFullscreen,
                        onToggleFullscreen = onToggleFullscreen,
                        docKey = fileKey,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                    )
                }
            }

            is OfficeLoadState.DocxReady -> {
                Column(modifier = Modifier.fillMaxSize()) {
                    state.document.warningMessage?.takeIf { it.isNotBlank() }?.let { note ->
                        PartialPreviewNoticeBanner(
                            message = note,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    DocxStyledDocumentViewer(
                        currentPageNumber = currentPageNumber,
                        document = state.document,
                        isAr = isAr,
                        initialPaperTheme = initialDocxPaperTheme,
                        onOpenExternally = openExternallyAction,
                        isFullscreen = isFullscreen,
                        onToggleFullscreen = onToggleFullscreen,
                        docKey = fileKey,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                    )
                }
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
                    docKey = fileKey,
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

@Composable
private fun PartialPreviewNoticeBanner(
    message: String,
    modifier: Modifier = Modifier
) {
    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
        modifier = modifier.testTag("office_partial_preview_banner")
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
        )
    }
}

@Composable
internal fun ReaderLayoutItem(
    isAr: Boolean,
    original: Boolean,
    format: String,
    alternateAr: String,
    alternateEn: String,
    onClick: () -> Unit
) {
    androidx.compose.material3.DropdownMenuItem(
        text = {
            Text(if (original) {
                if (isAr) "عرض $alternateAr" else "$alternateEn view"
            } else if (isAr) "التنسيق الأصلي" else "Original layout")
        },
        modifier = Modifier.testTag("${format}_wps_mode_toggle_button"),
        onClick = onClick
    )
}

/** Standalone viewers need a trigger only when the workspace has no document menu. */
@Composable
internal fun StandaloneViewOptions(tag: String, isAr: Boolean, open: () -> Unit) {
    if (LocalOfficeOptions.current != null) return
    androidx.compose.material3.IconButton(onClick = open, modifier = Modifier.testTag(tag)) {
        androidx.compose.material3.Icon(
            androidx.compose.material.icons.Icons.Rounded.MoreVert,
            contentDescription = if (isAr) "خيارات العرض" else "View options"
        )
    }
}
