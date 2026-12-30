package com.example.ui.components

import com.example.ui.components.KnowraDialog as Dialog
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.GpsFixed
import androidx.compose.material.icons.rounded.LocationSearching
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.AppLanguage
import com.example.domain.rag.PdfSourceAnchor

/**
 * Compact, tactile clickable source reference dot `[●]` replacing verbose filename/page labels.
 *
 * - Single tap: Navigates directly to the exact document ID, page, and normalized bounding box
 *   inside the split-screen PDF panel without interrupting the AI conversation.
 * - Long press: Opens a rich source preview tooltip showing the exact PDF quote, page number,
 *   and coordinate precision status.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AiSourceDot(
    anchor: PdfSourceAnchor,
    language: AppLanguage = AppLanguage.AR,
    indexBadge: Int? = null,
    onNavigateToAnchor: ((PdfSourceAnchor) -> Unit)? = null,
    onNavigateToSource: ((PdfSourceAnchor) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val effectiveOnNavigate = onNavigateToAnchor ?: onNavigateToSource ?: {}
    var showPreviewDialog by remember { mutableStateOf(false) }
    val isPrecise = anchor.hasExactRegion
    val dotColor = if (isPrecise) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.tertiary
    }
    val containerColor = if (isPrecise) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f)
    } else {
        MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.85f)
    }

    val a11yDescription = if (language == AppLanguage.AR) {
        "مرجع المصدر: ${anchor.documentName} صفحة ${anchor.pageNumber}"
    } else {
        "${com.example.core.uiLabel("Source reference", language)}: ${anchor.documentName} ${com.example.core.uiLabel("page", language)} ${anchor.pageNumber}"
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .sizeIn(minWidth = 40.dp, minHeight = 36.dp)
            .clip(RoundedCornerShape(999.dp))
            .combinedClickable(
                role = Role.Button,
                onClick = { effectiveOnNavigate(anchor) },
                onLongClick = { showPreviewDialog = true }
            )
            .semantics { contentDescription = a11yDescription }
            .testTag("ai_source_dot_${anchor.pageNumber}")
    ) {
        Surface(
            color = containerColor,
            shape = RoundedCornerShape(com.example.ui.theme.ScholarRadius.pill),
            border = BorderStroke(1.dp, dotColor.copy(alpha = 0.55f))
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(dotColor)
                )
                val badgeText = when {
                    indexBadge != null -> "$indexBadge·${anchor.pageNumber}"
                    else -> if (language == AppLanguage.AR) "ص ${anchor.pageNumber}" else "${com.example.core.uiLabel("Page")} ${anchor.pageNumber}"
                }
                Text(
                    text = badgeText,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = dotColor,
                    maxLines = 1
                )
            }
        }
    }

    if (showPreviewDialog) {
        AiSourcePreviewDialog(
            anchor = anchor,
            language = language,
            onDismiss = { showPreviewDialog = false },
            onJumpToSource = {
                showPreviewDialog = false
                effectiveOnNavigate(anchor)
            }
        )
    }
}

/**
 * Compact row of clickable `[●]` source dots for an explanation block, QA answer, or chat message.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AiSourceDotsRow(
    anchors: List<PdfSourceAnchor>,
    language: AppLanguage = AppLanguage.AR,
    onNavigateToAnchor: ((PdfSourceAnchor) -> Unit)? = null,
    onNavigateToSource: ((PdfSourceAnchor) -> Unit)? = null,
    deduplicateByPage: Boolean = false,
    modifier: Modifier = Modifier
) {
    if (anchors.isEmpty()) return
    val effectiveOnNavigate = onNavigateToAnchor ?: onNavigateToSource ?: {}
    val distinctAnchors = remember(anchors, deduplicateByPage) {
        if (deduplicateByPage) {
            anchors.distinctBy { "${it.documentId.ifBlank { it.documentName }}:${it.pageNumber}" }
        } else {
            anchors.distinctBy { "${it.documentId}:${it.documentName}:${it.pageNumber}:${it.exactQuote.take(40)}" }
        }
    }
    FlowRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        distinctAnchors.forEachIndexed { idx, anchor ->
            AiSourceDot(
                anchor = anchor,
                language = language,
                indexBadge = if (distinctAnchors.size > 1) idx + 1 else null,
                onNavigateToAnchor = effectiveOnNavigate
            )
        }
    }
}

@Composable
private fun AiSourcePreviewDialog(
    anchor: PdfSourceAnchor,
    language: AppLanguage,
    onDismiss: () -> Unit,
    onJumpToSource: () -> Unit
) {
    val isAr = language == AppLanguage.AR
    Dialog(onDismissRequest = onDismiss) {
        Card(
            shape = com.example.ui.components.KnowraDialogShape,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.size(36.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Rounded.PictureAsPdf,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = anchor.documentName.ifBlank { if (isAr) "مستند PDF" else com.example.core.uiLabel("PDF Document") },
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (isAr) "صفحة ${anchor.pageNumber}" else "${com.example.core.uiLabel("Page")} ${anchor.pageNumber}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                // Precision / Fallback Status Pill
                val isPrecise = anchor.hasExactRegion
                Surface(
                    color = if (isPrecise) {
                        MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f)
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant
                    },
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = if (isPrecise) Icons.Rounded.GpsFixed else Icons.Rounded.LocationSearching,
                            contentDescription = null,
                            tint = if (isPrecise) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = if (isAr) anchor.anchorType.arBadge else anchor.anchorType.enBadge,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isPrecise) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                val quoteText = anchor.exactQuote.ifBlank { anchor.extractedText }.trim()
                if (quoteText.isNotEmpty()) {
                    HorizontalDivider()
                    Text(
                        text = if (isAr) "الاقتباس من المستند الأصلي:" else "${com.example.core.uiLabel("Verified Quote from Source PDF")}:",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = FontWeight.SemiBold
                    )
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "“${quoteText.take(320)}”",
                            style = MaterialTheme.typography.bodySmall,
                            fontStyle = FontStyle.Italic,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = onDismiss) {
                        Text(if (isAr) "إغلاق" else com.example.core.uiLabel("Close"))
                    }
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = onJumpToSource,
                        modifier = Modifier.testTag("source_preview_jump_button")
                    ) {
                        Icon(
                            Icons.AutoMirrored.Rounded.OpenInNew,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(if (isAr) "انتقال للموضع في PDF" else com.example.core.uiLabel("Locate in PDF"))
                    }
                }
            }
        }
    }
}
