package com.example.ui.components.pdf

import com.example.ui.components.ReaderIcons
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.NavigateBefore
import androidx.compose.material.icons.automirrored.rounded.NavigateNext
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.ScholarRadius
import com.example.ui.theme.scholarColors
import com.example.ui.theme.studioHairlineBorder

/**
 * Calm, floating bottom reading capsule visible exclusively in READ mode
 * (hidden while drawing, selecting text, or viewing fullscreen).
 *
 * Uses AutoMirrored icons so Previous/Next match Arabic RTL and English LTR reading flow naturally.
 */
@Composable
fun PdfReadingControlsBar(
    currentPageNumber: Int,
    totalPages: Int,
    zoomScale: Float,
    isAr: Boolean,
    annotationCountOnCurrentPage: Int,
    onPreviousPage: () -> Unit,
    onNextPage: () -> Unit,
    onOpenPageNavigator: () -> Unit,
    onResetZoom: () -> Unit,
    onToggleFullscreen: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    val safeTotal = totalPages.coerceAtLeast(1)
    val safePage = currentPageNumber.coerceIn(1, safeTotal)

    Surface(
        shape = RoundedCornerShape(ScholarRadius.pill),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
        border = studioHairlineBorder(0.75f),
        shadowElevation = 4.dp,
        modifier = modifier.testTag("pdf_reading_controls_bar")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
        ) {
            IconButton(
                onClick = onPreviousPage,
                enabled = safePage > 1,
                modifier = Modifier.testTag("pdf_prev_page_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.NavigateBefore,
                    contentDescription = if (isAr) "الصفحة السابقة" else com.example.core.uiLabel("Previous page"),
                    modifier = Modifier.size(22.dp)
                )
            }

            // Tappable page indicator opens the Page Navigator Sheet (Thumbnails / Notes / Jump)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(ScholarRadius.sm))
                    .clickable(onClick = onOpenPageNavigator)
                    .padding(horizontal = 10.dp)
                    .testTag("pdf_page_navigator_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.GridView,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(16.dp)
                )
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Text(
                        text = "$safePage / $safeTotal",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                if (annotationCountOnCurrentPage > 0) {
                    Surface(
                        shape = RoundedCornerShape(ScholarRadius.pill),
                        color = MaterialTheme.colorScheme.secondaryContainer
                    ) {
                        Text(
                            text = annotationCountOnCurrentPage.toString(),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                        )
                    }
                }
            }

            IconButton(
                onClick = onNextPage,
                enabled = safePage < safeTotal,
                modifier = Modifier.testTag("pdf_next_page_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.NavigateNext,
                    contentDescription = if (isAr) "الصفحة التالية" else com.example.core.uiLabel("Next page"),
                    modifier = Modifier.size(22.dp)
                )
            }

            if (kotlin.math.abs(zoomScale - 1f) > .05f) {
                VerticalDivider(
                    modifier = Modifier
                        .height(22.dp)
                        .padding(horizontal = 2.dp),
                    color = MaterialTheme.scholarColors.hairlineBorder
                )
                Surface(
                    shape = RoundedCornerShape(ScholarRadius.pill),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(ScholarRadius.pill))
                        .clickable(onClick = onResetZoom)
                        .testTag("pdf_gesture_zoom_reset_chip")
                ) {
                    Text(
                        text = "${(zoomScale * 100).toInt()}%",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp)
                    )
                }
            }

            if (onToggleFullscreen != null) {
                VerticalDivider(
                    modifier = Modifier
                        .height(22.dp)
                        .padding(horizontal = 2.dp),
                    color = MaterialTheme.scholarColors.hairlineBorder
                )
                IconButton(
                    onClick = onToggleFullscreen,
                    modifier = Modifier.testTag("pdf_fullscreen_toggle_button")
                ) {
                    Icon(
                        imageVector = ReaderIcons.Maximize,
                        contentDescription = if (isAr) "قراءة بملء الشاشة" else com.example.core.uiLabel("Fullscreen reading"),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

/**
 * Clean, distraction-free extracted text reading mode with copyable selection and
 * one direct action to explain a pasted/selected snippet.
 */
@Composable
fun PdfExtractedTextView(
    pageNumber: Int,
    extractedText: String,
    isAr: Boolean,
    onOpenSnippetDialog: () -> Unit,
    onCloseTextView: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(ScholarRadius.md),
        border = BorderStroke(0.75.dp, MaterialTheme.scholarColors.hairlineBorder),
        modifier = modifier
            .fillMaxSize()
            .padding(12.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isAr) "النص المستخرج — ص $pageNumber" else "${com.example.core.uiLabel("Extracted Text — Page")} $pageNumber",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = if (isAr) "يمكنك تحديد النص ونسخه مباشرة" else com.example.core.uiLabel("Selectable and copyable page text"),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onCloseTextView) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = if (isAr) "العودة لعرض الصفحة" else com.example.core.uiLabel("Return to PDF page"),
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            FilledTonalButton(
                onClick = onOpenSnippetDialog,
                shape = RoundedCornerShape(ScholarRadius.sm),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("open_snippet_explainer_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.AutoAwesome,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = if (isAr) "اشرح جزءاً محدداً" else com.example.core.uiLabel("Explain a Snippet"),
                    style = MaterialTheme.typography.labelMedium
                )
            }

            HorizontalDivider(
                color = MaterialTheme.scholarColors.hairlineBorder,
                modifier = Modifier.padding(vertical = 12.dp)
            )

            if (extractedText.isBlank()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (isAr) {
                            "لا يوجد نص مستخرج مباشر في هذه الصفحة (قد تكون صورة أو مخططاً). استخدم تحليل OCR من قائمة أدوات المستند."
                        } else {
                            "${com.example.core.uiLabel("No direct extracted text on this page (it may be scanned or visual). Run OCR from the document tools menu")}."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                SelectionContainer(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                ) {
                    Text(
                        text = extractedText,
                        style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 26.sp),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
    }
}
