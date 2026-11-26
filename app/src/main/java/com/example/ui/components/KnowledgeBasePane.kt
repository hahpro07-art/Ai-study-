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
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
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
    modifier: Modifier = Modifier
) {
    val effectiveNavigateToAnchor: (PdfSourceAnchor) -> Unit = remember(onNavigateToSourceAnchor, onJumpToCitation) {
        onNavigateToSourceAnchor ?: { anchor ->
            onJumpToCitation(anchor.documentName, anchor.pageNumber)
        }
    }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = modifier.fillMaxSize()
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
            // Overview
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
                            Text(
                                text = knowledgeBase.overview,
                                style = MaterialTheme.typography.bodyLarge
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
                                Text(
                                    text = unit.unitTitle,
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
                            Text(
                                text = unit.summary,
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
                                        Text(
                                            text = topic,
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
                                Text(
                                    text = concept.term,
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
                            Text(text = concept.definition, style = MaterialTheme.typography.bodyMedium)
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
                                Text(
                                    text = rel.title,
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
                            Text(rel.explanation, style = MaterialTheme.typography.bodyMedium)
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
                            Text(
                                text = "${item.kind} • ${item.topic}",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(item.details, style = MaterialTheme.typography.bodyMedium)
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
                                    Text(
                                        text = term.termArabic,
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
                                Text(
                                    text = term.termEnglish,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            Text(term.meaning, style = MaterialTheme.typography.bodyMedium)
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
