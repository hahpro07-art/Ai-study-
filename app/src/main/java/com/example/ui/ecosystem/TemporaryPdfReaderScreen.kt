package com.example.ui.ecosystem

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Print
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.AppLanguage
import com.example.data.local.PdfFileEntity
import com.example.domain.ecosystem.IncomingFileMetadata
import com.example.domain.pdf.PdfPageRenderer
import com.example.ui.components.PdfViewerPane
import java.io.File

/**
 * Full-fidelity temporary PDF viewer for files opened directly from other apps via ACTION_VIEW.
 * Preserves the original document bytes, restores reading position when the same SHA-256 file is
 * already known in the library, and offers one-tap permanent import without forcing it.
 */
@Composable
fun TemporaryPdfReaderScreen(
    fileMeta: IncomingFileMetadata,
    pageRenderer: PdfPageRenderer,
    language: AppLanguage,
    onClose: () -> Unit,
    onImportToMaterials: (IncomingFileMetadata) -> Unit,
    onSharePdf: (File, String) -> Unit,
    onPrintPdf: (File, String) -> Unit
) {
    BackHandler { onClose() }
    val isAr = language == AppLanguage.AR
    val context = LocalContext.current
    val tempFile = fileMeta.stagedTempFile

    val syntheticEntity = remember(fileMeta) {
        PdfFileEntity(
            id = "temp_${fileMeta.contentHash.take(16)}",
            subjectId = "__temp__",
            displayName = fileMeta.displayName,
            localPath = tempFile?.absolutePath.orEmpty(),
            pageCount = fileMeta.pageCount.coerceAtLeast(1),
            fileSizeBytes = fileMeta.sizeBytes,
            sortOrder = 0,
            lastReadPage = (fileMeta.duplicateKnownPage ?: 1).coerceAtLeast(1),
            docFormat = "PDF",
            contentHash = fileMeta.contentHash,
            addedAtMillis = System.currentTimeMillis()
        )
    }

    var currentPage by remember(fileMeta.contentHash) {
        mutableIntStateOf((fileMeta.duplicateKnownPage ?: 1).coerceIn(1, syntheticEntity.pageCount.coerceAtLeast(1)))
    }
    var isFullscreen by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .testTag("temporary_pdf_reader_screen")
    ) {
        if (!isFullscreen) {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 1.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = onClose,
                            modifier = Modifier.testTag("temp_pdf_back_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = if (isAr) "إغلاق" else com.example.core.uiLabel("Close")
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = fileMeta.displayName,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (fileMeta.duplicateKnownPage != null && fileMeta.duplicateKnownPage > 1) {
                                    if (isAr) "عرض مؤقت • تم استعادة ص ${fileMeta.duplicateKnownPage}"
                                    else "${com.example.core.uiLabel("Temporary view • Restored p")}.${fileMeta.duplicateKnownPage}"
                                } else {
                                    if (isAr) "عرض مؤقت • ${syntheticEntity.pageCount} صفحة"
                                    else "${com.example.core.uiLabel("Temporary view")} • ${syntheticEntity.pageCount} ${com.example.core.uiLabel("pages")}"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (tempFile != null && tempFile.exists()) {
                            IconButton(
                                onClick = { onSharePdf(tempFile, fileMeta.displayName) },
                                modifier = Modifier.testTag("temp_pdf_share_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Share,
                                    contentDescription = if (isAr) "مشاركة" else com.example.core.uiLabel("Share")
                                )
                            }
                            IconButton(
                                onClick = { onPrintPdf(tempFile, fileMeta.displayName) },
                                modifier = Modifier.testTag("temp_pdf_print_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Print,
                                    contentDescription = if (isAr) "طباعة" else com.example.core.uiLabel("Print")
                                )
                            }
                        }
                    }
                    if (fileMeta.isDuplicateOfFileId == null) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f))
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = if (isAr) "مفتوح بشكل مؤقت من تطبيق خارجي" else com.example.core.uiLabel("Opened temporarily from another app"),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(Modifier.width(8.dp))
                            FilledTonalButton(
                                onClick = { onImportToMaterials(fileMeta) },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("temp_pdf_import_button")
                            ) {
                                Icon(Icons.Rounded.BookmarkAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(if (isAr) "استيراد للمواد" else com.example.core.uiLabel("Import"))
                            }
                        }
                    }
                    HorizontalDivider(thickness = 0.75.dp, color = MaterialTheme.colorScheme.outlineVariant)
                }
            }
        }

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            if (tempFile == null || !tempFile.exists()) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = if (isAr) "تعذر تحميل الملف المؤقت" else com.example.core.uiLabel("Could not load temporary PDF"),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Button(
                        onClick = onClose,
                        modifier = Modifier
                            .padding(top = 12.dp)
                            .heightIn(min = 48.dp)
                    ) {
                        Text(if (isAr) "رجوع" else com.example.core.uiLabel("Back"))
                    }
                }
            } else {
                PdfViewerPane(
                    selectedFile = syntheticEntity,
                    currentPageNumber = currentPage,
                    totalPages = syntheticEntity.pageCount.coerceAtLeast(1),
                    currentPageEntity = null,
                    renderedBitmap = null,
                    isRendering = false,
                    language = language,
                    pdfLocalFile = tempFile,
                    pdfPageRenderer = pageRenderer,
                    onPreviousPage = { if (currentPage > 1) currentPage -= 1 },
                    onNextPage = { if (currentPage < syntheticEntity.pageCount) currentPage += 1 },
                    onSelectPage = { currentPage = it },
                    onExplainThisPage = {},
                    onExplainSelectedSnippet = {},
                    isFullscreen = isFullscreen,
                    onToggleFullscreen = { isFullscreen = !isFullscreen },
                    onExportAnnotatedPdf = { onSharePdf(tempFile, fileMeta.displayName) },
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }
}
