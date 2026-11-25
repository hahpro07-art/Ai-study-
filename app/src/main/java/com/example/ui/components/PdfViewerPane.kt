package com.example.ui.components

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.NavigateBefore
import androidx.compose.material.icons.automirrored.rounded.NavigateNext
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.ImageSearch
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material.icons.rounded.ZoomOut
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.StudyStrings
import com.example.data.local.PdfFileEntity
import com.example.data.local.PdfPageEntity
import com.example.ui.theme.studioHairlineBorder

@Composable
fun PdfViewerPane(
    strings: StudyStrings,
    selectedFile: PdfFileEntity?,
    currentPageNumber: Int,
    renderedBitmap: Bitmap?,
    isRendering: Boolean,
    pageEntity: PdfPageEntity?,
    isRunningOcr: Boolean,
    onPageChange: (Int) -> Unit,
    onUploadPdfs: () -> Unit,
    onRunVisionOcr: () -> Unit,
    onAskTutorWithSnippet: (snippet: String, autoPrompt: String) -> Unit,
    modifier: Modifier = Modifier
) {
    var zoomFactor by remember { mutableFloatStateOf(1f) }
    var showTextDrawer by remember { mutableStateOf(false) }
    var editableSnippet by remember { mutableStateOf("") }
    var wasRunningOcr by remember { mutableStateOf(false) }

    LaunchedEffect(pageEntity?.extractedText, currentPageNumber, selectedFile?.id) {
        editableSnippet = pageEntity?.extractedText?.take(1200).orEmpty()
    }

    LaunchedEffect(isRunningOcr, pageEntity?.extractedText, pageEntity?.ocrProcessed) {
        if (isRunningOcr) {
            wasRunningOcr = true
        } else if (wasRunningOcr) {
            wasRunningOcr = false
            if (pageEntity?.ocrProcessed == true && pageEntity.extractedText.isNotBlank()) {
                showTextDrawer = true
            }
        }
    }

    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
        shape = RoundedCornerShape(18.dp),
        border = studioHairlineBorder(),
        modifier = modifier.fillMaxSize()
    ) {
        if (selectedFile == null) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(28.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(
                    imageVector = Icons.Rounded.PictureAsPdf,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(56.dp)
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    text = strings.noPdfsYet,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = strings.noPdfsHint,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(16.dp))
                Button(
                    onClick = onUploadPdfs,
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("pdf_empty_upload_button")
                ) {
                    Icon(Icons.Rounded.UploadFile, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(strings.uploadPdfs)
                }
            }
        } else {
            val totalPages = selectedFile.pageCount.coerceAtLeast(1)
            val isDiagramPage = pageEntity?.hasDiagramOrImage == true ||
                currentPageNumber in selectedFile.diagramPages()

            Column(modifier = Modifier.fillMaxSize()) {
                // Top PDF Toolbar
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 1.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(
                                Icons.Rounded.PictureAsPdf,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Surface(
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                shape = RoundedCornerShape(6.dp)
                            ) {
                                Text(
                                    text = selectedFile.docFormat.ifBlank { "PDF" },
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                            Text(
                                text = selectedFile.displayName,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = { zoomFactor = (zoomFactor - 0.25f).coerceAtLeast(0.75f) },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(Icons.Rounded.ZoomOut, contentDescription = "Zoom out", modifier = Modifier.size(18.dp))
                            }
                            Text(
                                text = "${(zoomFactor * 100).toInt()}%",
                                style = MaterialTheme.typography.labelSmall
                            )
                            IconButton(
                                onClick = { zoomFactor = (zoomFactor + 0.25f).coerceAtMost(2.25f) },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(Icons.Rounded.ZoomIn, contentDescription = "Zoom in", modifier = Modifier.size(18.dp))
                            }
                        }

                        // Badges + Quick actions row
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (isDiagramPage) {
                                Surface(
                                    color = MaterialTheme.colorScheme.secondaryContainer,
                                    shape = RoundedCornerShape(8.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            Icons.Rounded.ImageSearch,
                                            contentDescription = null,
                                            modifier = Modifier.size(14.dp),
                                            tint = MaterialTheme.colorScheme.onSecondaryContainer
                                        )
                                        Text(
                                            text = strings.diagramDetectedBadge,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSecondaryContainer
                                        )
                                    }
                                }
                            }
                            if (pageEntity?.ocrProcessed == true) {
                                Surface(
                                    color = MaterialTheme.colorScheme.primaryContainer,
                                    shape = RoundedCornerShape(8.dp)
                                ) {
                                    Text(
                                        text = strings.ocrAppliedBadge,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }

                            OutlinedButton(
                                onClick = { showTextDrawer = !showTextDrawer },
                                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("toggle_extracted_text_button")
                            ) {
                                Icon(Icons.Rounded.TextFields, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(strings.extractedTextDrawer, style = MaterialTheme.typography.labelSmall)
                            }

                            FilledTonalButton(
                                onClick = onRunVisionOcr,
                                enabled = !isRunningOcr,
                                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("run_page_ocr_button")
                            ) {
                                if (isRunningOcr) {
                                    CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                                } else {
                                    Icon(Icons.Rounded.DocumentScanner, contentDescription = null, modifier = Modifier.size(15.dp))
                                }
                                Spacer(Modifier.width(4.dp))
                                Text(strings.runVisionOcr, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }

                // Expandable Extracted Text & Snippet Selector
                AnimatedVisibility(visible = showTextDrawer) {
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        tonalElevation = 2.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = editableSnippet,
                                onValueChange = { editableSnippet = it },
                                label = { Text(strings.pasteOrSelectSnippetHint) },
                                maxLines = 5,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 90.dp, max = 160.dp)
                                    .testTag("pdf_snippet_editor")
                            )
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Button(
                                    onClick = {
                                        val snippet = editableSnippet.trim()
                                        if (snippet.isNotEmpty()) {
                                            onAskTutorWithSnippet(
                                                snippet,
                                                "${strings.explainSelection} (${selectedFile.displayName} - p.$currentPageNumber)"
                                            )
                                        }
                                    },
                                    enabled = editableSnippet.isNotBlank(),
                                    modifier = Modifier.testTag("explain_selected_snippet_button")
                                ) {
                                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(strings.explainSelection)
                                }
                            }
                        }
                    }
                }

                HorizontalDivider()

                // PDF Page Canvas
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    when {
                        isRendering -> CircularProgressIndicator()
                        renderedBitmap != null -> {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .verticalScroll(rememberScrollState())
                                    .horizontalScroll(rememberScrollState()),
                                contentAlignment = Alignment.TopCenter
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    shadowElevation = 2.dp,
                                    border = studioHairlineBorder(0.6f),
                                    color = Color.White,
                                    modifier = Modifier
                                        .width((520f * zoomFactor).dp)
                                        .clip(RoundedCornerShape(10.dp))
                                ) {
                                    Image(
                                        bitmap = renderedBitmap.asImageBitmap(),
                                        contentDescription = strings.pageIndicator(currentPageNumber, totalPages),
                                        contentScale = ContentScale.FillWidth,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }
                        }
                        else -> {
                            val pageText = pageEntity?.extractedText.orEmpty()
                            if (selectedFile.docFormat != "PDF" && pageText.isNotBlank()) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .verticalScroll(rememberScrollState()),
                                    contentAlignment = Alignment.TopCenter
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        shadowElevation = 2.dp,
                                        color = MaterialTheme.colorScheme.surface,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(20.dp),
                                            verticalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            if (!pageEntity?.headings.isNullOrBlank()) {
                                                Text(
                                                    text = pageEntity!!.headings,
                                                    style = MaterialTheme.typography.titleMedium,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                                HorizontalDivider()
                                            }
                                            Text(
                                                text = pageText,
                                                style = MaterialTheme.typography.bodyLarge
                                            )
                                        }
                                    }
                                }
                            } else {
                                Text(
                                    text = strings.corruptedPdfError,
                                    color = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }
                }

                // Bottom Page Navigation Bar
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 2.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        IconButton(
                            onClick = { onPageChange(currentPageNumber - 1) },
                            enabled = currentPageNumber > 1,
                            modifier = Modifier.testTag("pdf_prev_page_button")
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.NavigateBefore, contentDescription = "Previous Page")
                        }

                        Text(
                            text = strings.pageIndicator(currentPageNumber, totalPages),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold
                        )

                        IconButton(
                            onClick = { onPageChange(currentPageNumber + 1) },
                            enabled = currentPageNumber < totalPages,
                            modifier = Modifier.testTag("pdf_next_page_button")
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.NavigateNext, contentDescription = "Next Page")
                        }

                        FilledTonalButton(
                            onClick = {
                                val text = pageEntity?.extractedText.orEmpty().take(1000)
                                onAskTutorWithSnippet(
                                    text,
                                    "${strings.askTutorAboutPage}: ${selectedFile.displayName} (p.$currentPageNumber)"
                                )
                            },
                            modifier = Modifier.testTag("explain_current_page_button")
                        ) {
                            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(strings.askTutorAboutPage, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        }
    }
}
