package com.example.ui.components

import androidx.activity.compose.BackHandler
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
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.core.AppLanguage
import com.example.core.StudyStrings
import com.example.data.ai.KnowledgeBaseData
import com.example.data.local.PdfChunkEntity
import com.example.data.local.PdfFileEntity
import com.example.data.local.PdfPageEntity
import com.example.domain.pdf.PdfSourceNavigator
import com.example.domain.rag.PdfSourceAnchor
import com.example.ui.theme.studioHairlineBorder
import com.example.ui.viewmodel.DocumentIntelligenceUiState

private enum class KnowledgeSubTab { MAP, COVERAGE, SUMMARY }

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun KnowledgeBasePane(
    strings: StudyStrings,
    knowledgeBase: KnowledgeBaseData?,
    isBuilding: Boolean,
    errorMessage: String?,
    hasFiles: Boolean,
    onBuildClick: (forceRefresh: Boolean) -> Unit,
    onJumpToCitation: (fileName: String, pageNumber: Int) -> Unit,
    pdfFiles: List<PdfFileEntity> = emptyList(),
    pdfPages: List<PdfPageEntity> = emptyList(),
    pdfChunks: List<PdfChunkEntity> = emptyList(),
    onNavigateToSourceAnchor: ((PdfSourceAnchor) -> Unit)? = null,
    language: AppLanguage = AppLanguage.AR,
    onOpenAiEngineClick: (() -> Unit)? = null,
    documentIntelligenceState: DocumentIntelligenceUiState = DocumentIntelligenceUiState(),
    selectedPdfFileId: String? = null,
    currentPageNumber: Int = 1,
    isRunningOcr: Boolean = false,
    onBuildOrResumeKnowledgeMap: (pdfFileId: String?, forceRebuild: Boolean) -> Unit = { _, _ -> },
    onCancelKnowledgeMapIndexing: () -> Unit = {},
    onCancelTopicTeaching: () -> Unit = {},
    onTeachTopicDeeply: (topicQuery: String, topicId: String?, pdfFileId: String?, forceRegenerate: Boolean) -> Unit = { _, _, _, _ -> },
    onExplainPageCompletely: (pageNumber: Int, pdfFileId: String?, forceRegenerate: Boolean) -> Unit = { _, _, _ -> },
    onOpenCachedExplanation: (String) -> Unit = {},
    onDismissActiveExplanation: () -> Unit = {},
    onToggleExternalKnowledge: (Boolean) -> Unit = {},
    onRunRemainingOcr: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val isAr = language == AppLanguage.AR
    var activeSubTab by rememberSaveable { mutableStateOf(KnowledgeSubTab.MAP) }

    val effectiveNavigateToAnchor: (PdfSourceAnchor) -> Unit = remember(onNavigateToSourceAnchor, onJumpToCitation) {
        onNavigateToSourceAnchor ?: { anchor ->
            onJumpToCitation(anchor.documentName, anchor.pageNumber)
        }
    }

    // If a Deep Topic or Complete Page Explanation is open, render the full academic reader
    val activeExp = documentIntelligenceState.activeExplanation
    if (activeExp != null) {
        BackHandler(onBack = onDismissActiveExplanation)
        DeepTopicExplanationReaderView(
            explanation = activeExp,
            language = language,
            includeExternalKnowledge = documentIntelligenceState.includeExternalKnowledge,
            isRegenerating = documentIntelligenceState.isTeachingTopic,
            pdfFiles = pdfFiles,
            pdfPages = pdfPages,
            pdfChunks = pdfChunks,
            onToggleExternalKnowledge = onToggleExternalKnowledge,
            onRegenerate = {
                if (activeExp.workflowType == "PAGE") {
                    onExplainPageCompletely(activeExp.pageNumber, activeExp.documentId, true)
                } else {
                    onTeachTopicDeeply(
                        activeExp.topicQuery.ifBlank { activeExp.title },
                        activeExp.topicId.ifBlank { null },
                        activeExp.documentId.takeIf { !it.startsWith("SUBJECT::") },
                        true
                    )
                }
            },
            onDismiss = onDismissActiveExplanation,
            onNavigateToSourceAnchor = effectiveNavigateToAnchor,
            modifier = modifier
        )
        return
    }

    val hasCoverageGaps = documentIntelligenceState.coverages.any { !it.isTrulyComplete }

    Column(modifier = modifier.fillMaxSize()) {
        // Compact 3-pill switcher: Full Knowledge Map | Truthful Coverage | Summary & Glossary
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilterChip(
                selected = activeSubTab == KnowledgeSubTab.MAP,
                onClick = { activeSubTab = KnowledgeSubTab.MAP },
                label = { Text(if (isAr) "خريطة المعرفة" else "Knowledge Map") },
                leadingIcon = { Icon(Icons.Rounded.AccountTree, contentDescription = null, modifier = Modifier.size(16.dp)) },
                modifier = Modifier.testTag("knowledge_subtab_map")
            )
            FilterChip(
                selected = activeSubTab == KnowledgeSubTab.COVERAGE,
                onClick = { activeSubTab = KnowledgeSubTab.COVERAGE },
                label = { Text(if (isAr) "التغطية" else "Coverage") },
                leadingIcon = {
                    Icon(
                        if (hasCoverageGaps) Icons.Rounded.WarningAmber else Icons.Rounded.Verified,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                },
                modifier = Modifier.testTag("knowledge_subtab_coverage")
            )
            FilterChip(
                selected = activeSubTab == KnowledgeSubTab.SUMMARY,
                onClick = { activeSubTab = KnowledgeSubTab.SUMMARY },
                label = { Text(if (isAr) "الملخص" else "Glossary") },
                leadingIcon = { Icon(Icons.Rounded.MenuBook, contentDescription = null, modifier = Modifier.size(16.dp)) },
                modifier = Modifier.testTag("knowledge_subtab_summary")
            )
        }

        when (activeSubTab) {
            KnowledgeSubTab.MAP -> InteractiveKnowledgeMapSection(
                state = documentIntelligenceState,
                language = language,
                hasFiles = hasFiles,
                pdfFiles = pdfFiles,
                selectedPdfFileId = selectedPdfFileId,
                currentPageNumber = currentPageNumber,
                onBuildOrResumeMap = onBuildOrResumeKnowledgeMap,
                onCancelIndexing = onCancelKnowledgeMapIndexing,
                onCancelTeaching = onCancelTopicTeaching,
                onTeachTopic = onTeachTopicDeeply,
                onExplainCurrentPage = { page, fileId -> onExplainPageCompletely(page, fileId, false) },
                onOpenCachedExplanation = onOpenCachedExplanation,
                onJumpToPage = { docId, page ->
                    val fileName = pdfFiles.firstOrNull { it.id == docId }?.displayName
                        ?: pdfFiles.firstOrNull()?.displayName.orEmpty()
                    if (fileName.isNotBlank()) {
                        effectiveNavigateToAnchor(PdfSourceAnchor(documentName = fileName, pageNumber = page))
                    }
                },
                onOpenAiEngineClick = onOpenAiEngineClick,
                modifier = Modifier.weight(1f)
            )

            KnowledgeSubTab.COVERAGE -> DocumentCoverageDashboardSection(
                coverages = documentIntelligenceState.coverages,
                language = language,
                isIndexing = documentIntelligenceState.isIndexing,
                isRunningOcr = isRunningOcr,
                onRunRemainingOcr = onRunRemainingOcr,
                onResumeIndexing = { docId ->
                    activeSubTab = KnowledgeSubTab.MAP
                    onBuildOrResumeKnowledgeMap(docId, false)
                },
                modifier = Modifier.weight(1f)
            )

            KnowledgeSubTab.SUMMARY -> LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.weight(1f).fillMaxWidth()
            ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = strings.knowledgeBase,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                Button(
                    onClick = { onBuildClick(knowledgeBase != null) },
                    enabled = !isBuilding && hasFiles,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.testTag("build_knowledge_base_button")
                ) {
                    if (isBuilding) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            color = MaterialTheme.colorScheme.onPrimary,
                            strokeWidth = 2.dp
                        )
                    } else {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                    Spacer(Modifier.width(6.dp))
                    Text(
                        if (knowledgeBase == null) strings.buildKnowledgeBase
                        else strings.rebuildKnowledgeBase
                    )
                }
            }
        }

        if (!errorMessage.isNullOrBlank()) {
            item {
                AiActionableErrorCard(
                    message = errorMessage,
                    language = language,
                    onOpenAiEngineClick = onOpenAiEngineClick,
                    onRetry = if (hasFiles && !isBuilding) { { onBuildClick(false) } } else null
                )
            }
        }

        if (isBuilding) {
            item {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(18.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(24.dp))
                        Text(
                            text = strings.generatingWithAi,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }
        }

        if (knowledgeBase == null && !isBuilding) {
            item {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(18.dp),
                    border = studioHairlineBorder(),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            Icons.Rounded.AccountTree,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(44.dp)
                        )
                        Text(
                            text = strings.knowledgeBaseEmptyHint,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else if (knowledgeBase != null) {
            // Overview ("المفهوم العام" / النظرة العامة)
            if (knowledgeBase.overview.isNotBlank()) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = strings.savedOfflineBadge,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold
                            )
                            BilingualEducationalText(
                                rawText = knowledgeBase.overview,
                                language = language,
                                bodyStyle = MaterialTheme.typography.bodyLarge,
                                pdfFiles = pdfFiles,
                                pdfPages = pdfPages,
                                pdfChunks = pdfChunks,
                                onNavigateToSourceAnchor = effectiveNavigateToAnchor
                            )
                        }
                    }
                }
            }

            // Units & Chapters
            if (knowledgeBase.units.isNotEmpty()) {
                item { SectionHeader(Icons.Rounded.MenuBook, strings.unitsAndChapters) }
                items(knowledgeBase.units) { unit ->
                    val anchor = remember(unit, pdfFiles, pdfPages, pdfChunks) {
                        if (unit.fileName.isBlank()) null
                        else PdfSourceNavigator.resolveAnchorAgainstMaterial(
                            anchor = PdfSourceAnchor(
                                documentName = unit.fileName,
                                pageNumber = unit.pageNumber,
                                exactQuote = unit.unitTitle,
                                extractedText = unit.summary
                            ),
                            files = pdfFiles,
                            pages = pdfPages,
                            chunks = pdfChunks
                        )
                    }
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        border = studioHairlineBorder(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                BilingualInlineText(
                                    rawText = unit.unitTitle,
                                    language = language,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.weight(1f)
                                )
                                if (anchor != null) {
                                    AiSourceDot(
                                        anchor = anchor,
                                        onNavigateToSource = effectiveNavigateToAnchor
                                    )
                                }
                            }
                            BilingualInlineText(
                                rawText = unit.summary,
                                language = language,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                unit.topics.forEach { topic ->
                                    Surface(
                                        color = MaterialTheme.colorScheme.surfaceVariant,
                                        shape = RoundedCornerShape(8.dp)
                                    ) {
                                        BilingualInlineText(
                                            rawText = topic,
                                            language = language,
                                            style = MaterialTheme.typography.labelSmall,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Key Concepts & Definitions
            if (knowledgeBase.concepts.isNotEmpty()) {
                item { SectionHeader(Icons.Rounded.Bookmark, strings.keyConcepts) }
                items(knowledgeBase.concepts) { concept ->
                    val anchor = remember(concept, pdfFiles, pdfPages, pdfChunks) {
                        if (concept.fileName.isBlank()) null
                        else PdfSourceNavigator.resolveAnchorAgainstMaterial(
                            anchor = PdfSourceAnchor(
                                documentName = concept.fileName,
                                pageNumber = concept.pageNumber,
                                exactQuote = concept.term,
                                extractedText = concept.definition
                            ),
                            files = pdfFiles,
                            pages = pdfPages,
                            chunks = pdfChunks
                        )
                    }
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        border = studioHairlineBorder(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                BilingualInlineText(
                                    rawText = concept.term,
                                    language = language,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.weight(1f)
                                )
                                if (anchor != null) {
                                    AiSourceDot(
                                        anchor = anchor,
                                        onNavigateToSource = effectiveNavigateToAnchor
                                    )
                                }
                            }
                            BilingualInlineText(
                                rawText = concept.definition,
                                language = language,
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                }
            }

            // Cross-File Relations
            if (knowledgeBase.crossFileRelations.isNotEmpty()) {
                item { SectionHeader(Icons.Rounded.Hub, strings.crossFileRelations) }
                items(knowledgeBase.crossFileRelations) { rel ->
                    val anchors = remember(rel.sourceFiles, pdfFiles, pdfPages, pdfChunks) {
                        rel.sourceFiles.map { sf ->
                            PdfSourceNavigator.resolveAnchorAgainstMaterial(
                                anchor = PdfSourceAnchor(
                                    documentName = sf,
                                    pageNumber = 1,
                                    exactQuote = rel.title,
                                    extractedText = rel.explanation
                                ),
                                files = pdfFiles,
                                pages = pdfPages,
                                chunks = pdfChunks
                            )
                        }
                    }
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        border = studioHairlineBorder(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                BilingualInlineText(
                                    rawText = rel.title,
                                    language = language,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.weight(1f)
                                )
                                if (anchors.isNotEmpty()) {
                                    AiSourceDotsRow(
                                        anchors = anchors,
                                        onNavigateToSource = effectiveNavigateToAnchor
                                    )
                                }
                            }
                            BilingualInlineText(
                                rawText = rel.explanation,
                                language = language,
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                }
            }

            // Duplicates & Conflicts
            if (knowledgeBase.conflictsAndDuplicates.isNotEmpty()) {
                item { SectionHeader(Icons.Rounded.WarningAmber, strings.duplicatesAndConflicts) }
                items(knowledgeBase.conflictsAndDuplicates) { item ->
                    val isConflict = item.kind.equals("CONFLICT", ignoreCase = true)
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (isConflict) MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.5f)
                        else MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            BilingualInlineText(
                                rawText = "${item.kind} • ${item.topic}",
                                language = language,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            BilingualInlineText(
                                rawText = item.details,
                                language = language,
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                }
            }

            // Scientific Glossary
            if (knowledgeBase.glossary.isNotEmpty()) {
                item { SectionHeader(Icons.Rounded.Translate, strings.scientificGlossary) }
                items(knowledgeBase.glossary) { term ->
                    val anchor = remember(term, pdfFiles, pdfPages, pdfChunks) {
                        if (term.fileName.isBlank()) null
                        else PdfSourceNavigator.resolveAnchorAgainstMaterial(
                            anchor = PdfSourceAnchor(
                                documentName = term.fileName,
                                pageNumber = term.pageNumber,
                                exactQuote = term.termEnglish.ifBlank { term.termArabic },
                                extractedText = term.meaning
                            ),
                            files = pdfFiles,
                            pages = pdfPages,
                            chunks = pdfChunks
                        )
                    }
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        border = studioHairlineBorder(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    BilingualInlineText(
                                        rawText = term.termArabic,
                                        language = language,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                    if (anchor != null) {
                                        AiSourceDot(
                                            anchor = anchor,
                                            onNavigateToSource = effectiveNavigateToAnchor
                                        )
                                    }
                                }
                                BilingualInlineText(
                                    rawText = term.termEnglish,
                                    language = language,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            BilingualInlineText(
                                rawText = term.meaning,
                                language = language,
                                style = MaterialTheme.typography.bodyMedium
                            )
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
private fun SectionHeader(icon: ImageVector, title: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.padding(top = 6.dp)
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
        )
    }
}
