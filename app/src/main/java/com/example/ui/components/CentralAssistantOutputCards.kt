package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.automirrored.rounded.FactCheck
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Functions
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Quiz
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material.icons.rounded.ViewInAr
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AssistChip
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.assistant.AcademicResponseFormatter
import com.example.domain.assistant.AssistantSmartActionKind
import com.example.domain.assistant.CentralAssistantResponse
import com.example.domain.assistant.CentralAssistantSourceCitation
import com.example.domain.assistant.SmartTeacherEngine
import com.example.domain.assistant.StructuredComparisonTable
import com.example.domain.assistant.StructuredEquationItem
import com.example.domain.assistant.StructuredQaItem
import com.example.domain.core.AnswerSourceProvenance
import com.example.ui.components.tutor.InteractivePracticeMcqCard
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.ScholarRadius
import com.example.ui.theme.ScholarSpacing
import com.example.ui.theme.scholarColors
import com.example.ui.theme.studioHairlineBorder

/**
 * Explicit source provenance banner disclosing whether an answer is grounded in user files,
 * general Gemini knowledge, mixed sources, or contains a detected conflict.
 * Never relies on color alone (always pairs icon + explicit text label + disclosure).
 */
@Composable
fun SourceProvenanceBanner(
    provenance: AnswerSourceProvenance,
    isArabic: Boolean,
    conflictNote: String = "",
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.scholarColors
    val (container, content, icon) = when (provenance) {
        AnswerSourceProvenance.DOCUMENT_GROUNDED ->
            Triple(colors.successContainer, colors.success, Icons.Rounded.Verified)
        AnswerSourceProvenance.GENERAL_MODEL_KNOWLEDGE ->
            Triple(colors.warningContainer, colors.warning, Icons.Rounded.AutoAwesome)
        AnswerSourceProvenance.MIXED_CONTENT ->
            Triple(MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.colorScheme.onSecondaryContainer, Icons.AutoMirrored.Rounded.FactCheck)
        AnswerSourceProvenance.CONFLICT_DETECTED ->
            Triple(MaterialTheme.colorScheme.errorContainer, MaterialTheme.colorScheme.onErrorContainer, Icons.Rounded.WarningAmber)
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("provenance_banner_${provenance.storageKey.lowercase()}"),
        shape = RoundedCornerShape(ScholarRadius.md),
        color = container,
        border = BorderStroke(0.75.dp, content.copy(alpha = 0.28f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = provenance.badge(isArabic),
                tint = content,
                modifier = Modifier.size(18.dp).padding(top = 1.dp)
            )
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = provenance.badge(isArabic),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = content
                )
                Text(
                    text = conflictNote.ifBlank { provenance.disclosure(isArabic) },
                    style = MaterialTheme.typography.bodySmall,
                    color = content.copy(alpha = 0.90f)
                )
            }
        }
    }
}

/**
 * Unified dynamic output card rendered inside the Central Assistant stream.
 * Adapts cleanly to comparison tables, equations, Q&A, structured explanations/summaries,
 * clickable source citations, and contextual smart actions (Whiteboard / 3D / Autonomous Tutor / Exam).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CentralAssistantDynamicOutputCard(
    response: CentralAssistantResponse,
    isArabic: Boolean,
    onJumpToCitation: (CentralAssistantSourceCitation) -> Unit,
    onSaveQaAsFlashcard: (StructuredQaItem) -> Unit,
    onSmartAction: (AssistantSmartActionKind, CentralAssistantResponse) -> Unit,
    onSaveAllFlashcards: ((List<StructuredQaItem>) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val interactiveMcqs = remember(response.id, response.bodyMarkdown, response.citations) {
        SmartTeacherEngine.parseInteractiveMcqFromMarkdown(response.bodyMarkdown, response.citations)
    }
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("central_assistant_output_card"),
        shape = RoundedCornerShape(ScholarRadius.lg),
        color = MaterialTheme.colorScheme.surface,
        border = studioHairlineBorder(0.75f),
        tonalElevation = 1.dp
    ) {
        Column(
            modifier = Modifier.padding(ScholarSpacing.md),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = response.title.ifBlank { response.intent.label(isArabic) },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Surface(
                    shape = RoundedCornerShape(ScholarRadius.pill),
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Text(
                        text = response.intent.label(isArabic),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            SourceProvenanceBanner(
                provenance = response.provenance,
                isArabic = isArabic,
                conflictNote = response.conflictNote
            )

            if (response.comparisonTable != null) {
                ComparisonTableBlock(table = response.comparisonTable)
            }

            if (response.equations.isNotEmpty()) {
                EquationsListBlock(equations = response.equations, isArabic = isArabic)
            }

            if (interactiveMcqs.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    interactiveMcqs.forEachIndexed { idx, mcq ->
                        InteractivePracticeMcqCard(
                            question = mcq,
                            questionNumber = idx + 1,
                            isArabic = isArabic,
                            onSaveAsFlashcard = onSaveQaAsFlashcard
                        )
                    }
                }
            } else if (response.qaItems.isNotEmpty()) {
                QaListBlock(
                    items = response.qaItems,
                    isArabic = isArabic,
                    onSaveAsFlashcard = onSaveQaAsFlashcard,
                    onSaveAll = onSaveAllFlashcards
                )
            }

            val proseMarkdown = remember(response.bodyMarkdown, interactiveMcqs.isNotEmpty()) {
                if (interactiveMcqs.isNotEmpty()) {
                    AcademicResponseFormatter.stripInteractiveMcqBlocks(response.bodyMarkdown)
                } else {
                    response.bodyMarkdown
                }
            }
            val formattedBody = remember(proseMarkdown, isArabic) {
                AcademicResponseFormatter.format(proseMarkdown, isArabic = isArabic)
            }
            if (formattedBody.blocks.isNotEmpty()) {
                FormattedAcademicBody(formatted = formattedBody)
            }

            val fullExtractedRefs = remember(response.bodyMarkdown, isArabic) {
                AcademicResponseFormatter.format(response.bodyMarkdown, isArabic = isArabic).extractedReferences
            }
            val combinedCitations = remember(response.citations, fullExtractedRefs, isArabic) {
                val resolved = response.citations
                val seen = HashSet<Pair<Int, String>>()
                resolved.forEach { seen.add(it.pageNumber to it.fileName.lowercase()) }
                val unresolved = fullExtractedRefs.mapNotNull { ref ->
                    val page = ref.pageNumber ?: return@mapNotNull null
                    val file = ref.fileName.ifBlank { if (isArabic) "المصدر" else com.example.core.uiLabel("Source") }
                    val matchesResolved = resolved.any {
                        it.pageNumber == page && (ref.fileName.isBlank() || it.fileName.equals(file, ignoreCase = true))
                    }
                    if (matchesResolved || !seen.add(page to file.lowercase())) {
                        null
                    } else {
                        CentralAssistantSourceCitation(
                            subjectId = "",
                            subjectTitle = "",
                            fileId = "",
                            fileName = file,
                            pageNumber = page,
                            sectionTitle = "",
                            versionFingerprint = "",
                            snippet = ""
                        )
                    }
                }
                resolved + unresolved
            }
            if (combinedCitations.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    var showReferences by remember(response.id) { mutableStateOf(false) }
                    TextButton(onClick = { showReferences = !showReferences }, modifier = Modifier.testTag("response_sources")) {
                        Text(if (isArabic) {
                            if (showReferences) "إخفاء المصادر" else "المصادر (${combinedCitations.size})"
                        } else if (showReferences) "Hide sources" else "Sources (${combinedCitations.size})")
                    }
                    if (showReferences) FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        combinedCitations.forEach { citation ->
                            val isResolved = citation.fileId.isNotBlank()
                            if (isResolved) {
                                AssistChip(
                                    onClick = { onJumpToCitation(citation) },
                                    label = {
                                        Text(
                                            text = "${citation.fileName} • p.${citation.pageNumber}",
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Rounded.MenuBook,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    },
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("citation_chip_p${citation.pageNumber}")
                                )
                            } else {
                                Surface(
                                    shape = RoundedCornerShape(ScholarRadius.sm),
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    border = studioHairlineBorder(0.6f),
                                    modifier = Modifier.testTag("citation_badge_p${citation.pageNumber}")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Rounded.MenuBook,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text(
                                            text = "${citation.fileName} • p.${citation.pageNumber}",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            val visibleSmartActions = remember(response.smartActions) {
                response.smartActions.filterNot {
                    it == AssistantSmartActionKind.OPEN_WHITEBOARD ||
                        it == AssistantSmartActionKind.OPEN_3D_SCENE ||
                        it == AssistantSmartActionKind.OPEN_AUTONOMOUS_TUTOR
                }
            }
            if (visibleSmartActions.isNotEmpty()) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    visibleSmartActions.forEach { action ->
                        val icon = when (action) {
                            AssistantSmartActionKind.OPEN_WHITEBOARD -> Icons.Rounded.Draw
                            AssistantSmartActionKind.OPEN_3D_SCENE -> Icons.Rounded.ViewInAr
                            AssistantSmartActionKind.OPEN_AUTONOMOUS_TUTOR -> Icons.Rounded.Psychology
                            AssistantSmartActionKind.START_INTERACTIVE_EXAM -> Icons.Rounded.Quiz
                            AssistantSmartActionKind.OPEN_SOURCE_PAGE -> Icons.AutoMirrored.Rounded.MenuBook
                            AssistantSmartActionKind.SAVE_AS_FLASHCARD -> Icons.Rounded.BookmarkAdd
                        }
                        AssistChip(
                            onClick = { onSmartAction(action, response) },
                            label = { Text(action.label(isArabic), maxLines = 1) },
                            leadingIcon = {
                                Icon(
                                    imageVector = icon,
                                    contentDescription = action.label(isArabic),
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("smart_action_${action.name.lowercase()}")
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ComparisonTableBlock(table: StructuredComparisonTable) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.TableChart,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = table.title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )
        }
        Surface(
            shape = RoundedCornerShape(ScholarRadius.md),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = studioHairlineBorder(0.75f),
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
        ) {
            Column {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    table.headers.forEach { header ->
                        Text(
                            text = header,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.width(136.dp)
                        )
                    }
                }
                table.rows.forEachIndexed { rowIdx, row ->
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                    Surface(
                        color = if (rowIdx % 2 == 0) {
                            MaterialTheme.colorScheme.surface
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerLowest
                        }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            table.headers.indices.forEach { colIdx ->
                                Text(
                                    text = row.getOrNull(colIdx).orEmpty(),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.width(136.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
        if (table.summary.isNotBlank()) {
            Text(
                text = table.summary,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun EquationsListBlock(equations: List<StructuredEquationItem>, isArabic: Boolean) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Functions,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = if (isArabic) "المعادلات وتعريف الرموز" else com.example.core.uiLabel("Equations & Symbols"),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )
        }
        equations.forEach { eq ->
            Surface(
                shape = RoundedCornerShape(ScholarRadius.md),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = studioHairlineBorder(0.75f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(eq.title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                    Text(
                        text = eq.formula,
                        fontFamily = MonoFontFamily,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    if (eq.symbolsExplanation.isNotBlank()) {
                        Text(eq.symbolsExplanation, style = MaterialTheme.typography.bodySmall)
                    }
                    if (eq.units.isNotBlank() || eq.sourcePage != null) {
                        Text(
                            text = listOfNotNull(
                                eq.units.takeIf { it.isNotBlank() }?.let { if (isArabic) "الوحدة: $it" else "${com.example.core.uiLabel("Units")}: $it" },
                                eq.sourcePage?.let { "p.$it" }
                            ).joinToString(" • "),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun QaListBlock(
    items: List<StructuredQaItem>,
    isArabic: Boolean,
    onSaveAsFlashcard: (StructuredQaItem) -> Unit,
    onSaveAll: ((List<StructuredQaItem>) -> Unit)? = null
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (items.size > 1 && onSaveAll != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(
                    onClick = { onSaveAll(items) },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("smart_action_save_all_flashcards")
                ) {
                    Icon(Icons.Rounded.BookmarkAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        if (isArabic) "حفظ الكل كبطاقات (${items.size})" else "${com.example.core.uiLabel("Save all as flashcards")} (${items.size})"
                    )
                }
            }
        }
        items.forEachIndexed { idx, item ->
            var expanded by remember(idx) { mutableStateOf(idx == 0) }
            Surface(
                shape = RoundedCornerShape(ScholarRadius.md),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = studioHairlineBorder(0.7f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = item.question,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            onClick = { expanded = !expanded },
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Icon(
                                imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                contentDescription = if (expanded) "Collapse" else "Expand"
                            )
                        }
                    }
                    AnimatedVisibility(visible = expanded) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Spacer(Modifier.height(4.dp))
                            Text(item.answer, style = MaterialTheme.typography.bodySmall)
                            TextButton(
                                onClick = { onSaveAsFlashcard(item) },
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Icon(Icons.Rounded.BookmarkAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(if (isArabic) "حفظ كبطاقة مراجعة" else com.example.core.uiLabel("Save as Flashcard"))
                            }
                        }
                    }
                }
            }
        }
    }
}
