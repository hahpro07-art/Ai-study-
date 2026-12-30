package com.example.ui.components.study

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.core.AppLanguage
import com.example.data.ai.ComparisonTableData
import com.example.data.ai.QaItem
import com.example.data.local.PdfChunkEntity
import com.example.data.local.PdfFileEntity
import com.example.data.local.PdfPageEntity
import com.example.domain.pdf.PdfSourceNavigator
import com.example.domain.rag.PdfSourceAnchor
import com.example.ui.components.AiSourceDot
import com.example.ui.components.AiSourceDotsRow
import com.example.ui.components.BilingualEducationalText
import com.example.ui.components.BilingualInlineText
import com.example.ui.theme.ScholarRadius
import com.example.ui.theme.ScholarSizes
import com.example.ui.theme.studioHairlineBorder

@Composable
fun QaStudyHeaderBar(
    count: Int,
    allExpanded: Boolean,
    onToggleExpandAll: () -> Unit,
    language: AppLanguage,
    modifier: Modifier = Modifier
) {
    val isAr = language == AppLanguage.AR
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = if (isAr) "$count أسئلة موثقة للمراجعة" else "$count ${com.example.core.uiLabel("Grounded Q&A Items")}",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary
        )
        TextButton(
            onClick = onToggleExpandAll,
            modifier = Modifier.heightIn(min = ScholarSizes.minTouchTarget)
        ) {
            Text(
                text = if (allExpanded) {
                    if (isAr) "طي الكل" else com.example.core.uiLabel("Collapse All")
                } else {
                    if (isAr) "عرض جميع الإجابات" else com.example.core.uiLabel("Expand All")
                },
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
fun ExpandableQaCard(
    index: Int,
    qa: QaItem,
    language: AppLanguage,
    forceExpandState: Boolean? = null,
    pdfFiles: List<PdfFileEntity> = emptyList(),
    pdfPages: List<PdfPageEntity> = emptyList(),
    pdfChunks: List<PdfChunkEntity> = emptyList(),
    onNavigateToSourceAnchor: (PdfSourceAnchor) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    LaunchedEffect(forceExpandState) {
        if (forceExpandState != null) {
            expanded = forceExpandState
        }
    }

    val qaAnchor = remember(qa, pdfFiles) {
        if (qa.fileName.isBlank()) null
        else PdfSourceNavigator.resolveAnchorAgainstMaterial(
            anchor = PdfSourceAnchor(
                documentName = qa.fileName,
                pageNumber = qa.pageNumber,
                exactQuote = qa.question,
                extractedText = qa.answer
            ),
            files = pdfFiles,
            pages = emptyList(),
            chunks = emptyList()
        )
    }

    Card(
        onClick = { expanded = !expanded },
        shape = RoundedCornerShape(ScholarRadius.lg),
        border = studioHairlineBorder(if (expanded) 1f else 0.7f),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = ScholarSizes.minTouchTarget)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(ScholarRadius.xs),
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Text(
                        text = "Q${index + 1}",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
                BilingualInlineText(
                    rawText = qa.question,
                    language = language,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                if (qaAnchor != null) {
                    AiSourceDot(
                        anchor = qaAnchor,
                        language = language,
                        onNavigateToSource = onNavigateToSourceAnchor
                    )
                }
                Icon(
                    imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            AnimatedVisibility(visible = expanded) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
                    BilingualEducationalText(
                        rawText = qa.answer,
                        language = language,
                        bodyStyle = MaterialTheme.typography.bodyMedium,
                        pdfFiles = pdfFiles,
                        pdfPages = pdfPages,
                        pdfChunks = pdfChunks,
                        fallbackAnchors = listOfNotNull(qaAnchor),
                        onNavigateToSourceAnchor = onNavigateToSourceAnchor
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ComparisonTableCard(
    table: ComparisonTableData,
    language: AppLanguage,
    pdfFiles: List<PdfFileEntity> = emptyList(),
    pdfPages: List<PdfPageEntity> = emptyList(),
    pdfChunks: List<PdfChunkEntity> = emptyList(),
    onNavigateToSourceAnchor: (PdfSourceAnchor) -> Unit
) {
    val resolvedAnchors = remember(table.citations, pdfFiles) {
        table.citations
            .mapNotNull { PdfSourceAnchor.fromStorageString(it) }
            .map { raw ->
                PdfSourceNavigator.resolveAnchorAgainstMaterial(
                    anchor = raw,
                    files = pdfFiles,
                    pages = emptyList(),
                    chunks = emptyList()
                )
            }
    }
    Card(
        shape = RoundedCornerShape(ScholarRadius.lg),
        border = studioHairlineBorder(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = table.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                if (resolvedAnchors.isNotEmpty()) {
                    AiSourceDotsRow(
                        anchors = resolvedAnchors,
                        language = language,
                        onNavigateToSource = onNavigateToSourceAnchor
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .clip(RoundedCornerShape(ScholarRadius.md))
                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
            ) {
                Row(
                    modifier = Modifier.background(MaterialTheme.colorScheme.primary)
                ) {
                    table.columns.forEach { col ->
                        Text(
                            text = col,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onPrimary,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .width(176.dp)
                                .padding(12.dp)
                        )
                    }
                }
                table.rows.forEachIndexed { rIdx, rowCells ->
                    Row(
                        modifier = Modifier.background(
                            if (rIdx % 2 == 0) MaterialTheme.colorScheme.surface
                            else MaterialTheme.colorScheme.surfaceContainerLow
                        )
                    ) {
                        rowCells.forEachIndexed { cIdx, cell ->
                            Text(
                                text = cell,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = if (cIdx == 0) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (cIdx == 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier
                                    .width(176.dp)
                                    .padding(12.dp)
                            )
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                }
            }

            if (table.takeaway.isNotBlank()) {
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                    shape = RoundedCornerShape(ScholarRadius.md),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = if (language == AppLanguage.AR) "الخلاصة الأساسية" else com.example.core.uiLabel("Key Takeaway", language),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                        Text(
                            text = table.takeaway,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }
    }
}
