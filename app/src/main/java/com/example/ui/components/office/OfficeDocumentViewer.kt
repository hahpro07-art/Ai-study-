package com.example.ui.components.office

import com.example.ui.components.KnowraMenuItem as DropdownMenuItem
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.core.AppLogger
import com.example.domain.ecosystem.DocxPaperTheme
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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

private sealed interface FormatLoadState<out T> {
    data object Loading : FormatLoadState<Nothing>
    data class Ready<T>(val data: T) : FormatLoadState<T>
    data class Failed(val message: String) : FormatLoadState<Nothing>
}

/**
 * Dispatcher routing each document format to its own strictly isolated viewer screen
 * keyed by `(upperFormat, fileKey)`. Switching between e.g. XLSX and PPTX immediately
 * disposes the previous screen and WebView so zero stale content ever flashes.
 */
@Composable
fun OfficeDocumentViewer(
    file: File?,
    docFormat: String,
    currentPageNumber: Int,
    isAr: Boolean,
    onSelectPage: (Int) -> Unit,
    initialDocxPaperTheme: DocxPaperTheme = DocxPaperTheme.AUTO,
    isFullscreen: Boolean = false,
    onToggleFullscreen: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val upperFormat = remember(docFormat, file?.name) {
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

    val openExternallyAction: (() -> Unit)? = file?.takeIf { it.exists() }?.let { localFile ->
        { OfficeExternalOpener.openExternally(context, localFile, docFormat, isAr) }
    }

    val semantic = MaterialTheme.scholarColors

    // Hard composition boundary: changing format or file tears down the previous viewer immediately
    key(upperFormat, fileKey) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surfaceContainer)
                .testTag("office_document_viewer_$upperFormat")
        ) {
            when (upperFormat) {
                "DOCX" -> DocxViewerScreen(
                    file = file,
                    fileKey = fileKey,
                    currentPageNumber = currentPageNumber,
                    isAr = isAr,
                    initialDocxPaperTheme = initialDocxPaperTheme,
                    isFullscreen = isFullscreen,
                    onToggleFullscreen = onToggleFullscreen,
                    onOpenExternally = openExternallyAction
                )

                "XLSX" -> XlsxViewerScreen(
                    file = file,
                    fileKey = fileKey,
                    currentPageNumber = currentPageNumber,
                    isAr = isAr,
                    onSelectPage = onSelectPage,
                    isFullscreen = isFullscreen,
                    onToggleFullscreen = onToggleFullscreen,
                    onOpenExternally = openExternallyAction,
                    tint = semantic.success
                )

                "PPTX" -> PptxViewerScreen(
                    file = file,
                    fileKey = fileKey,
                    currentPageNumber = currentPageNumber,
                    isAr = isAr,
                    onSelectPage = onSelectPage,
                    isFullscreen = isFullscreen,
                    onToggleFullscreen = onToggleFullscreen,
                    onOpenExternally = openExternallyAction
                )

                "TXT" -> TxtViewerScreen(
                    file = file,
                    fileKey = fileKey,
                    isAr = isAr,
                    initialDocxPaperTheme = initialDocxPaperTheme,
                    isFullscreen = isFullscreen,
                    onToggleFullscreen = onToggleFullscreen,
                    onOpenExternally = openExternallyAction
                )

                "IMAGE", "IMG" -> ImageViewerScreen(
                    file = file,
                    isAr = isAr,
                    isFullscreen = isFullscreen,
                    onToggleFullscreen = onToggleFullscreen,
                    onOpenExternally = openExternallyAction
                )

                "LEGACY_DOC", "LEGACY_PPT", "LEGACY_XLS" -> OfficeFormatErrorState(
                    icon = Icons.Rounded.Description,
                    tint = MaterialTheme.colorScheme.primary,
                    message = if (isAr) {
                        "هذا الملف بصيغة Office القديمة (${upperFormat.removePrefix("LEGACY_")}). يرجى تحويله إلى DOCX/PPTX/XLSX أو فتحه بتطبيق خارجي."
                    } else {
                        "This file uses a legacy binary Office format (${upperFormat.removePrefix("LEGACY_")}). Convert it to DOCX/PPTX/XLSX or open externally."
                    },
                    isAr = isAr,
                    onOpenExternally = openExternallyAction
                )

                else -> OfficeFormatErrorState(
                    icon = Icons.Rounded.Description,
                    tint = MaterialTheme.colorScheme.primary,
                    message = if (isAr) "صيغة غير مدعومة للعرض المرئي." else "${com.example.core.uiLabel("Unsupported visual document format")}.",
                    isAr = isAr,
                    onOpenExternally = openExternallyAction
                )
            }
        }
    }
}

@Composable
private fun DocxViewerScreen(
    file: File?,
    fileKey: String,
    currentPageNumber: Int,
    isAr: Boolean,
    initialDocxPaperTheme: DocxPaperTheme,
    isFullscreen: Boolean,
    onToggleFullscreen: (() -> Unit)?,
    onOpenExternally: (() -> Unit)?
) {
    val fileExists = file != null && file.exists()
    val initial = remember(fileKey) {
        if (file != null && fileExists) OfficeDocumentCache.peekDocx(file)?.let { FormatLoadState.Ready(it) }
        else null
    } ?: FormatLoadState.Loading

    val state = produceState<FormatLoadState<DocxDocument>>(initialValue = initial, fileKey) {
        if (file == null || !fileExists) {
            value = FormatLoadState.Failed(
                if (isAr) "الملف غير متوفر محلياً على الجهاز." else "${com.example.core.uiLabel("File is not available locally on device")}."
            )
            return@produceState
        }
        if (initial is FormatLoadState.Ready) return@produceState
        value = try {
            val parsed = DocxVisualParser.parse(file)
            if (parsed.blocks.isEmpty()) {
                FormatLoadState.Failed(
                    parsed.warningMessage ?: if (isAr) "تعذّر عرض مستند Word. افتحه بتطبيق خارجي." else "${com.example.core.uiLabel("Unable to render Word document. Try opening externally")}."
                )
            } else {
                FormatLoadState.Ready(parsed)
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Throwable) {
            AppLogger.e("OfficeDocumentViewer", "Failed rendering DOCX", e)
            FormatLoadState.Failed(
                if (isAr) "حدث خطأ أثناء عرض الملف. يمكنك فتحه بتطبيق خارجي." else "${com.example.core.uiLabel("An error occurred while rendering this file. You can open it externally")}."
            )
        }
    }.value

    when (state) {
        FormatLoadState.Loading -> OfficeFormatLoadingState(isAr = isAr, labelAr = "جارٍ فتح مستند Word...", labelEn = "Opening Word document...")
        is FormatLoadState.Failed -> OfficeFormatErrorState(Icons.Rounded.Description, MaterialTheme.colorScheme.primary, state.message, isAr, onOpenExternally)
        is FormatLoadState.Ready -> Column(modifier = Modifier.fillMaxSize()) {
            state.data.warningMessage?.takeIf { it.isNotBlank() }?.let { note ->
                PartialPreviewNoticeBanner(message = note, modifier = Modifier.fillMaxWidth())
            }
            DocxStyledDocumentViewer(
                currentPageNumber = currentPageNumber,
                document = state.data,
                isAr = isAr,
                initialPaperTheme = initialDocxPaperTheme,
                onOpenExternally = onOpenExternally,
                isFullscreen = isFullscreen,
                onToggleFullscreen = onToggleFullscreen,
                docKey = fileKey,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            )
        }
    }
}

@Composable
private fun XlsxViewerScreen(
    file: File?,
    fileKey: String,
    currentPageNumber: Int,
    isAr: Boolean,
    onSelectPage: (Int) -> Unit,
    isFullscreen: Boolean,
    onToggleFullscreen: (() -> Unit)?,
    onOpenExternally: (() -> Unit)?,
    tint: Color
) {
    val fileExists = file != null && file.exists()
    val initial = remember(fileKey) {
        if (file != null && fileExists) OfficeDocumentCache.peekXlsx(file)?.let { FormatLoadState.Ready(it) }
        else null
    } ?: FormatLoadState.Loading

    val state = produceState<FormatLoadState<XlsxWorkbook>>(initialValue = initial, fileKey) {
        if (file == null || !fileExists) {
            value = FormatLoadState.Failed(
                if (isAr) "الملف غير متوفر محلياً على الجهاز." else "${com.example.core.uiLabel("File is not available locally on device")}."
            )
            return@produceState
        }
        if (initial is FormatLoadState.Ready) return@produceState
        value = try {
            val parsed = XlsxVisualParser.parse(file)
            if (parsed.sheets.isEmpty()) {
                FormatLoadState.Failed(
                    parsed.warningMessage ?: if (isAr) "تعذّر عرض جدول Excel. افتحه بتطبيق خارجي." else "${com.example.core.uiLabel("Unable to render Excel workbook. Try opening externally")}."
                )
            } else {
                FormatLoadState.Ready(parsed)
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Throwable) {
            AppLogger.e("OfficeDocumentViewer", "Failed rendering XLSX", e)
            FormatLoadState.Failed(
                if (isAr) "حدث خطأ أثناء عرض الملف. يمكنك فتحه بتطبيق خارجي." else "${com.example.core.uiLabel("An error occurred while rendering this file. You can open it externally")}."
            )
        }
    }.value

    when (state) {
        FormatLoadState.Loading -> OfficeFormatLoadingState(isAr = isAr, labelAr = "جارٍ فتح جدول Excel...", labelEn = "Opening Excel workbook...")
        is FormatLoadState.Failed -> OfficeFormatErrorState(Icons.Rounded.TableChart, tint, state.message, isAr, onOpenExternally)
        is FormatLoadState.Ready -> XlsxSpreadsheetViewer(
            workbook = state.data,
            currentPageNumber = currentPageNumber,
            isAr = isAr,
            onSelectPage = onSelectPage,
            onOpenExternally = onOpenExternally,
            isFullscreen = isFullscreen,
            onToggleFullscreen = onToggleFullscreen,
            docKey = fileKey,
            modifier = Modifier.fillMaxSize()
        )
    }
}

@Composable
private fun PptxViewerScreen(
    file: File?,
    fileKey: String,
    currentPageNumber: Int,
    isAr: Boolean,
    onSelectPage: (Int) -> Unit,
    isFullscreen: Boolean,
    onToggleFullscreen: (() -> Unit)?,
    onOpenExternally: (() -> Unit)?
) {
    val fileExists = file != null && file.exists()
    val initial = remember(fileKey) {
        if (file != null && fileExists) OfficeDocumentCache.peekPptx(file)?.let { FormatLoadState.Ready(it) }
        else null
    } ?: FormatLoadState.Loading

    val state = produceState<FormatLoadState<PptxPresentation>>(initialValue = initial, fileKey) {
        if (file == null || !fileExists) {
            value = FormatLoadState.Failed(
                if (isAr) "الملف غير متوفر محلياً على الجهاز." else "${com.example.core.uiLabel("File is not available locally on device")}."
            )
            return@produceState
        }
        if (initial is FormatLoadState.Ready) return@produceState
        value = try {
            val parsed = PptxVisualParser.parse(file)
            if (parsed.slides.isEmpty()) {
                FormatLoadState.Failed(
                    parsed.warningMessage ?: if (isAr) "تعذّر قراءة شرائح العرض التقديمي. افتحه بتطبيق خارجي." else "${com.example.core.uiLabel("Unable to read presentation slides. Try opening externally")}."
                )
            } else {
                FormatLoadState.Ready(parsed)
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Throwable) {
            AppLogger.e("OfficeDocumentViewer", "Failed rendering PPTX", e)
            FormatLoadState.Failed(
                if (isAr) "حدث خطأ أثناء عرض الملف. يمكنك فتحه بتطبيق خارجي." else "${com.example.core.uiLabel("An error occurred while rendering this file. You can open it externally")}."
            )
        }
    }.value

    when (state) {
        FormatLoadState.Loading -> OfficeFormatLoadingState(isAr = isAr, labelAr = "جارٍ فتح عرض PowerPoint...", labelEn = "Opening PowerPoint deck...")
        is FormatLoadState.Failed -> OfficeFormatErrorState(Icons.Rounded.Slideshow, MaterialTheme.colorScheme.error, state.message, isAr, onOpenExternally)
        is FormatLoadState.Ready -> Column(modifier = Modifier.fillMaxSize()) {
            state.data.warningMessage?.takeIf { it.isNotBlank() }?.let { note ->
                PartialPreviewNoticeBanner(message = note, modifier = Modifier.fillMaxWidth())
            }
            PptxSlideDeckViewer(
                presentation = state.data,
                currentPageNumber = currentPageNumber,
                isAr = isAr,
                onSelectPage = onSelectPage,
                onOpenExternally = onOpenExternally,
                isFullscreen = isFullscreen,
                onToggleFullscreen = onToggleFullscreen,
                docKey = fileKey,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            )
        }
    }
}

@Composable
private fun TxtViewerScreen(
    file: File?,
    fileKey: String,
    isAr: Boolean,
    initialDocxPaperTheme: DocxPaperTheme,
    isFullscreen: Boolean,
    onToggleFullscreen: (() -> Unit)?,
    onOpenExternally: (() -> Unit)?
) {
    val fileExists = file != null && file.exists()
    val initial = remember(fileKey) {
        if (file != null && fileExists) OfficeDocumentCache.peekTxt(file)?.let { FormatLoadState.Ready(it) }
        else null
    } ?: FormatLoadState.Loading

    val state = produceState<FormatLoadState<String>>(initialValue = initial, fileKey) {
        if (file == null || !fileExists) {
            value = FormatLoadState.Failed(
                if (isAr) "الملف غير متوفر محلياً على الجهاز." else "${com.example.core.uiLabel("File is not available locally on device")}."
            )
            return@produceState
        }
        if (initial is FormatLoadState.Ready) return@produceState
        value = try {
            val cached = OfficeDocumentCache.getTxt(file)
            val content = cached ?: withContext(Dispatchers.IO) {
                MultiFormatDocumentExtractor.readTextPreservingEncoding(file).also {
                    OfficeDocumentCache.putTxt(file, it)
                }
            }
            FormatLoadState.Ready(content)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Throwable) {
            AppLogger.e("OfficeDocumentViewer", "Failed rendering TXT", e)
            FormatLoadState.Failed(
                if (isAr) "حدث خطأ أثناء عرض الملف. يمكنك فتحه بتطبيق خارجي." else "${com.example.core.uiLabel("An error occurred while rendering this file. You can open it externally")}."
            )
        }
    }.value

    when (state) {
        FormatLoadState.Loading -> OfficeFormatLoadingState(isAr = isAr, labelAr = "جارٍ فتح الملف النصي...", labelEn = "Opening text file...")
        is FormatLoadState.Failed -> OfficeFormatErrorState(Icons.AutoMirrored.Rounded.Article, MaterialTheme.colorScheme.secondary, state.message, isAr, onOpenExternally)
        is FormatLoadState.Ready -> TxtDocumentViewer(
            rawText = state.data,
            fileName = file?.name.orEmpty(),
            isAr = isAr,
            initialPaperTheme = initialDocxPaperTheme,
            onOpenExternally = onOpenExternally,
            isFullscreen = isFullscreen,
            onToggleFullscreen = onToggleFullscreen,
            modifier = Modifier.fillMaxSize()
        )
    }
}

@Composable
private fun ImageViewerScreen(
    file: File?,
    isAr: Boolean,
    isFullscreen: Boolean,
    onToggleFullscreen: (() -> Unit)?,
    onOpenExternally: (() -> Unit)?
) {
    if (file == null || !file.exists()) {
        OfficeFormatErrorState(
            icon = Icons.Rounded.Image,
            tint = MaterialTheme.colorScheme.tertiary,
            message = if (isAr) "الملف غير متوفر محلياً على الجهاز." else "${com.example.core.uiLabel("File is not available locally on device")}.",
            isAr = isAr,
            onOpenExternally = onOpenExternally
        )
    } else {
        ImageAndScanViewer(
            file = file,
            isAr = isAr,
            onOpenExternally = onOpenExternally,
            isFullscreen = isFullscreen,
            onToggleFullscreen = onToggleFullscreen,
            modifier = Modifier.fillMaxSize()
        )
    }
}

@Composable
private fun OfficeFormatLoadingState(
    isAr: Boolean,
    labelAr: String,
    labelEn: String
) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            CircularProgressIndicator(strokeWidth = 2.5.dp, modifier = Modifier.size(32.dp))
            Text(
                text = if (isAr) labelAr else com.example.core.uiLabel(labelEn),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun OfficeFormatErrorState(
    icon: ImageVector,
    tint: Color,
    message: String,
    isAr: Boolean,
    onOpenExternally: (() -> Unit)?
) {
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
                    imageVector = icon,
                    contentDescription = null,
                    tint = tint,
                    modifier = Modifier.size(36.dp)
                )
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (onOpenExternally != null) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Button(
                        onClick = onOpenExternally,
                        shape = RoundedCornerShape(ScholarRadius.sm)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.size(8.dp))
                        Text(if (isAr) "فتح بتطبيق خارجي" else com.example.core.uiLabel("Open externally"))
                    }
                }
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
    DropdownMenuItem(
        text = {
            Text(
                if (original) {
                    if (isAr) "عرض $alternateAr" else "$alternateEn ${com.example.core.uiLabel("view")}"
                } else if (isAr) "التنسيق الأصلي" else com.example.core.uiLabel("Original layout")
            )
        },
        modifier = Modifier.testTag("${format}_wps_mode_toggle_button"),
        onClick = onClick
    )
}
