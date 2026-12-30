package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.AppLanguage
import com.example.data.local.DocumentCoverageEntity
import com.example.ui.theme.studioHairlineBorder

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DocumentCoverageDashboardSection(
    coverages: List<DocumentCoverageEntity>,
    language: AppLanguage,
    isIndexing: Boolean,
    isRunningOcr: Boolean,
    onRunRemainingOcr: () -> Unit,
    onResumeIndexing: (documentId: String) -> Unit,
    missingPagesByDocumentId: Map<String, List<Int>> = emptyMap(),
    onAddMissingPagesIncrementally: ((documentId: String, missingPages: List<Int>) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val isAr = language == AppLanguage.AR

    LazyColumn(
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier.fillMaxSize()
    ) {
        if (coverages.isEmpty()) {
            item {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(16.dp),
                    border = studioHairlineBorder(),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(22.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            Icons.Rounded.Verified,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(40.dp)
                        )
                        Text(
                            text = if (isAr) "ارفع ملف PDF لبدء تتبع التغطية الحقيقية لكل صفحة وكتلة وجدول ومعادلة."
                            else "${com.example.core.uiLabel("Upload a PDF to track truthful page, block, table, figure, and equation coverage")}.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            items(coverages, key = { it.coverageId }) { cov ->
                val reasons = remember(cov.incompleteReasonsJson) { decodeJsonStrings(cov.incompleteReasonsJson) }
                Card(
                    shape = RoundedCornerShape(18.dp),
                    border = studioHairlineBorder(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("coverage_card_${cov.documentId}")
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = cov.documentName,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(Modifier.width(8.dp))
                            val badgeColor = if (cov.isTrulyComplete) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.error
                            Surface(
                                color = badgeColor.copy(alpha = 0.14f),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        if (cov.isTrulyComplete) Icons.Rounded.CheckCircle else Icons.Rounded.WarningAmber,
                                        contentDescription = null,
                                        tint = badgeColor,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Text(
                                        text = if (cov.isTrulyComplete) {
                                            if (isAr) "مكتمل 100%" else com.example.core.uiLabel("Truly Complete")
                                        } else {
                                            if (isAr) "غير مكتمل (${cov.blockCoveragePercent}%)" else "${com.example.core.uiLabel("Incomplete")} (${cov.blockCoveragePercent}%)"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = badgeColor,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }

                        LinearProgressIndicator(
                            progress = { (cov.blockCoveragePercent / 100f).coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth()
                        )

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            CoverageMetricTile(
                                label = if (isAr) "الصفحات المستخرجة" else com.example.core.uiLabel("Extracted Pages"),
                                value = "${cov.extractedPages} / ${cov.totalPages}"
                            )
                            CoverageMetricTile(
                                label = if (isAr) "بانتظار OCR" else com.example.core.uiLabel("OCR Pending"),
                                value = "${cov.ocrPendingPages}",
                                highlightWarning = cov.ocrPendingPages > 0
                            )
                            CoverageMetricTile(
                                label = if (isAr) "الكتل المفهرسة" else com.example.core.uiLabel("Indexed Blocks"),
                                value = "${cov.indexedBlocks} / ${cov.totalBlocks}"
                            )
                            CoverageMetricTile(
                                label = if (isAr) "كتل غير مفهرسة" else com.example.core.uiLabel("Unprocessed Blocks"),
                                value = "${cov.unprocessedBlocks}",
                                highlightWarning = cov.unprocessedBlocks > 0
                            )
                            CoverageMetricTile(
                                label = if (isAr) "الجداول" else com.example.core.uiLabel("Tables"),
                                value = "${cov.tablesProcessed}"
                            )
                            CoverageMetricTile(
                                label = if (isAr) "المعادلات" else com.example.core.uiLabel("Equations"),
                                value = "${cov.equationsProcessed}"
                            )
                            CoverageMetricTile(
                                label = if (isAr) "الأشكال" else com.example.core.uiLabel("Figures"),
                                value = "${cov.figuresProcessed}"
                            )
                        }

                        if (reasons.isNotEmpty()) {
                            Surface(
                                color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.35f),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = if (isAr) "تقرير الفجوات الشفاف:" else "${com.example.core.uiLabel("Truthful Coverage Gaps")}:",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.error,
                                        fontWeight = FontWeight.Bold
                                    )
                                    reasons.forEach { reason ->
                                        Text(
                                            text = "• $reason",
                                            style = MaterialTheme.typography.bodySmall
                                        )
                                    }
                                }
                            }
                        }

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (cov.ocrPendingPages > 0) {
                                Button(
                                    onClick = onRunRemainingOcr,
                                    enabled = !isRunningOcr,
                                    shape = RoundedCornerShape(16.dp),
                                    modifier = Modifier.testTag("coverage_run_ocr_button")
                                ) {
                                    Icon(Icons.Rounded.DocumentScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        if (isRunningOcr) {
                                            if (isAr) "جارٍ تشغيل OCR..." else "${com.example.core.uiLabel("Running OCR")}..."
                                        } else {
                                            if (isAr) "تشغيل OCR للصفحات المتبقية (${cov.ocrPendingPages})"
                                            else "${com.example.core.uiLabel("Run Vision OCR")} (${cov.ocrPendingPages} ${com.example.core.uiLabel("pending")})"
                                        }
                                    )
                                }
                            }
                            val missingPages = missingPagesByDocumentId[cov.documentId].orEmpty()
                            if (missingPages.isNotEmpty() && onAddMissingPagesIncrementally != null) {
                                FilledTonalButton(
                                    onClick = { onAddMissingPagesIncrementally(cov.documentId, missingPages) },
                                    enabled = !isIndexing,
                                    shape = RoundedCornerShape(16.dp),
                                    modifier = Modifier.testTag("coverage_add_missing_pages_button_${cov.documentId}")
                                ) {
                                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    val preview = missingPages.take(4).joinToString(",") +
                                        if (missingPages.size > 4) "…" else ""
                                    Text(
                                        if (isAr) "إضافة الصفحات الناقصة فقط ($preview)"
                                        else "${com.example.core.uiLabel("Add Missing Pages Only")} ($preview)"
                                    )
                                }
                            }
                            if (cov.unprocessedBlocks > 0 || !cov.isTrulyComplete) {
                                FilledTonalButton(
                                    onClick = { onResumeIndexing(cov.documentId) },
                                    enabled = !isIndexing,
                                    shape = RoundedCornerShape(16.dp),
                                    modifier = Modifier.testTag("coverage_resume_indexing_button_${cov.documentId}")
                                ) {
                                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(if (isAr) "استئناف فهرسة المستند" else com.example.core.uiLabel("Resume Document Indexing"))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CoverageMetricTile(
    label: String,
    value: String,
    highlightWarning: Boolean = false
) {
    Surface(
        color = if (highlightWarning) MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.4f)
        else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        shape = RoundedCornerShape(12.dp)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = value,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = if (highlightWarning) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
            )
        }
    }
}
