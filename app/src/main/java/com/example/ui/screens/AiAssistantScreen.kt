package com.example.ui.screens

import android.net.Uri
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Book
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SmartToy
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.AppLanguage
import com.example.core.StudyStrings
import com.example.data.ai.HomeworkSubjectTag
import com.example.data.local.HomeworkSolutionEntity
import com.example.data.remote.StudySubject
import com.example.domain.rag.UnifiedKnowledgeSearchItem
import com.example.domain.rag.UnifiedKnowledgeSearchResult
import com.example.ui.components.KnowraHeroSurfaceCard
import com.example.ui.components.ScholarBadgeTone
import com.example.ui.components.ScholarEmptyState
import com.example.ui.components.ScholarGroupedContainer
import com.example.ui.components.ScholarHairlineDivider
import com.example.ui.components.ScholarSearchBar
import com.example.ui.components.ScholarSectionHeader
import com.example.ui.components.ScholarStatusBadge
import com.example.ui.components.iconForKey
import com.example.ui.theme.KnowraIceCyan
import com.example.ui.theme.KnowraMidnightNavy
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.ScholarRadius
import com.example.ui.theme.ScholarSizes
import com.example.ui.theme.ScholarSpacing
import com.example.ui.theme.SubjectAccentColors
import com.example.ui.viewmodel.HomeworkSolverUiState

enum class AiAssistantMode { ASK_KNOWLEDGE, HOMEWORK_SOLVER }

private enum class AssistantKnowledgeScope { ALL_SUBJECTS, SELECTED_SUBJECT, GENERAL_AI }

/**
 * Unified KNOWRA AI Assistant hub combining:
 * 1) Scoped Knowledge Search & Subject AI launcher (explicitly showing source scope)
 * 2) Step-by-Step Camera/Photo/Text Homework Solver
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiAssistantScreen(
    strings: StudyStrings,
    language: AppLanguage,
    subjects: List<StudySubject>,
    globalSearchResults: UnifiedKnowledgeSearchResult?,
    isGlobalSearching: Boolean,
    solverState: HomeworkSolverUiState,
    homeworkHistory: List<HomeworkSolutionEntity>,
    initialMode: AiAssistantMode = AiAssistantMode.ASK_KNOWLEDGE,
    onGlobalSearchQueryChanged: (String) -> Unit,
    onOpenSearchResult: (UnifiedKnowledgeSearchItem) -> Unit,
    onOpenSubjectTutor: (StudySubject) -> Unit,
    onSolveProblem: (problemText: String, imageUri: Uri?, subjectTag: HomeworkSubjectTag) -> Unit,
    onAskFollowUp: (String) -> Unit,
    onLoadHistoryItem: (HomeworkSolutionEntity) -> Unit,
    onDeleteHistoryItem: (String) -> Unit,
    onClearSolution: () -> Unit,
    onOpenAiEngineClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val isAr = language == AppLanguage.AR
    var activeMode by rememberSaveable(initialMode) { mutableStateOf(initialMode) }
    var activeScope by rememberSaveable { mutableStateOf(AssistantKnowledgeScope.ALL_SUBJECTS) }
    var selectedSubjectId by rememberSaveable { mutableStateOf(subjects.firstOrNull()?.id.orEmpty()) }
    var query by rememberSaveable { mutableStateOf("") }

    val selectedSubject = remember(subjects, selectedSubjectId) {
        subjects.firstOrNull { it.id == selectedSubjectId } ?: subjects.firstOrNull()
    }

    val filteredItems = remember(globalSearchResults, activeScope, selectedSubject?.id) {
        val raw = globalSearchResults?.items.orEmpty()
        if (activeScope == AssistantKnowledgeScope.SELECTED_SUBJECT && selectedSubject != null) {
            raw.filter { it.subjectId == selectedSubject.id }
        } else {
            raw
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // Unified segmented mode bar constrained comfortably for wide tablets
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = ScholarSpacing.md, vertical = ScholarSpacing.sm),
            contentAlignment = Alignment.Center
        ) {
            SingleChoiceSegmentedButtonRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 720.dp)
            ) {
                val segColors = SegmentedButtonDefaults.colors(
                    activeContainerColor = MaterialTheme.colorScheme.primary,
                    activeContentColor = MaterialTheme.colorScheme.onPrimary,
                    inactiveContainerColor = MaterialTheme.colorScheme.surface,
                    inactiveContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    activeBorderColor = MaterialTheme.colorScheme.primary,
                    inactiveBorderColor = MaterialTheme.colorScheme.outlineVariant
                )
                SegmentedButton(
                    selected = activeMode == AiAssistantMode.ASK_KNOWLEDGE,
                    onClick = { activeMode = AiAssistantMode.ASK_KNOWLEDGE },
                    shape = SegmentedButtonDefaults.itemShape(0, 2),
                    colors = segColors,
                    icon = {
                        Icon(
                            imageVector = Icons.Rounded.SmartToy,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    },
                    modifier = Modifier.testTag("assistant_mode_knowledge")
                ) {
                    Text(
                        text = if (isAr) "المعرفة والأسئلة" else "Ask & Search",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                SegmentedButton(
                    selected = activeMode == AiAssistantMode.HOMEWORK_SOLVER,
                    onClick = { activeMode = AiAssistantMode.HOMEWORK_SOLVER },
                    shape = SegmentedButtonDefaults.itemShape(1, 2),
                    colors = segColors,
                    icon = {
                        Icon(
                            imageVector = Icons.Rounded.DocumentScanner,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    },
                    modifier = Modifier.testTag("assistant_mode_solver")
                ) {
                    Text(
                        text = if (isAr) "حل المسائل" else "Photo Solver",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        AnimatedContent(
            targetState = activeMode,
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            modifier = Modifier.weight(1f),
            label = "assistant_mode_switch"
        ) { mode ->
            when (mode) {
                AiAssistantMode.ASK_KNOWLEDGE -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.TopCenter
                    ) {
                        LazyColumn(
                            contentPadding = PaddingValues(
                                horizontal = ScholarSpacing.md,
                                vertical = ScholarSpacing.sm
                            ),
                            verticalArrangement = Arrangement.spacedBy(ScholarSpacing.md),
                            modifier = Modifier
                                .fillMaxSize()
                                .widthIn(max = 840.dp)
                        ) {
                            // Branded KNOWRA AI Hero Card
                            item(key = "assistant_hero") {
                                KnowraHeroSurfaceCard(contentPadding = ScholarSpacing.md) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(44.dp)
                                                .clip(RoundedCornerShape(ScholarRadius.sm))
                                                .background(KnowraIceCyan.copy(alpha = 0.18f)),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.AutoAwesome,
                                                contentDescription = null,
                                                tint = KnowraIceCyan,
                                                modifier = Modifier.size(22.dp)
                                            )
                                        }
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = if (isAr) "مساعد المعرفة الموحّد" else "UNIFIED KNOWLEDGE ASSISTANT",
                                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                                                fontWeight = FontWeight.Bold,
                                                color = KnowraIceCyan
                                            )
                                            Text(
                                                text = if (isAr) {
                                                    "ابحث في جميع موادك بمصادر موثقة، أو اسأل سؤالاً عاماً."
                                                } else {
                                                    "Search across all subjects with page citations, or ask anything."
                                                },
                                                style = MaterialTheme.typography.bodySmall,
                                                color = Color.White.copy(alpha = 0.9f),
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                    Spacer(Modifier.height(12.dp))

                                    // Explicit scope selector chips
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        val scopes = listOf(
                                            Triple(
                                                AssistantKnowledgeScope.ALL_SUBJECTS,
                                                if (isAr) "جميع المواد" else "All Subjects",
                                                Icons.Rounded.MenuBook
                                            ),
                                            Triple(
                                                AssistantKnowledgeScope.SELECTED_SUBJECT,
                                                if (isAr) "مادة محددة" else "Selected Subject",
                                                Icons.Rounded.Book
                                            ),
                                            Triple(
                                                AssistantKnowledgeScope.GENERAL_AI,
                                                if (isAr) "ذكاء اصطناعي عام" else "General AI",
                                                Icons.Rounded.Public
                                            )
                                        )
                                        scopes.forEach { (scope, label, icon) ->
                                            val selected = activeScope == scope
                                            FilterChip(
                                                selected = selected,
                                                onClick = { activeScope = scope },
                                                label = {
                                                    Text(
                                                        text = label,
                                                        style = MaterialTheme.typography.labelMedium,
                                                        color = if (selected) KnowraMidnightNavy else Color.White
                                                    )
                                                },
                                                leadingIcon = {
                                                    Icon(
                                                        imageVector = icon,
                                                        contentDescription = null,
                                                        tint = if (selected) KnowraMidnightNavy else KnowraIceCyan,
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                },
                                                colors = androidx.compose.material3.FilterChipDefaults.filterChipColors(
                                                    containerColor = Color.White.copy(alpha = 0.12f),
                                                    selectedContainerColor = KnowraIceCyan
                                                ),
                                                modifier = Modifier
                                                    .heightIn(min = ScholarSizes.minTouchTarget)
                                                    .testTag("assistant_scope_${scope.name.lowercase()}")
                                            )
                                        }
                                    }
                                }
                            }

                            // Optional Subject picker row when scoped to one subject
                            if (activeScope == AssistantKnowledgeScope.SELECTED_SUBJECT && subjects.isNotEmpty()) {
                                item(key = "assistant_subject_picker") {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        subjects.forEach { subject ->
                                            val isSelected = selectedSubject?.id == subject.id
                                            FilterChip(
                                                selected = isSelected,
                                                onClick = { selectedSubjectId = subject.id },
                                                label = {
                                                    Text(
                                                        text = subject.title,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                },
                                                modifier = Modifier.heightIn(min = ScholarSizes.minTouchTarget)
                                            )
                                        }
                                    }
                                }
                            }

                            // Search / Ask Bar
                            item(key = "assistant_search_input") {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    ScholarSearchBar(
                                        value = query,
                                        onValueChange = {
                                            query = it
                                            if (activeScope != AssistantKnowledgeScope.GENERAL_AI) {
                                                onGlobalSearchQueryChanged(it)
                                            }
                                        },
                                        placeholder = when (activeScope) {
                                            AssistantKnowledgeScope.GENERAL_AI ->
                                                if (isAr) "اكتب سؤالك لحله خطوة بخطوة..." else "Type any question to solve step-by-step..."
                                            AssistantKnowledgeScope.SELECTED_SUBJECT ->
                                                if (isAr) "ابحث داخل ${selectedSubject?.title.orEmpty()}..." else "Search inside ${selectedSubject?.title.orEmpty()}..."
                                            AssistantKnowledgeScope.ALL_SUBJECTS ->
                                                if (isAr) "ابحث عبر جميع الملفات والمفاهيم..." else "Search across all indexed materials..."
                                        },
                                        testTag = "assistant_unified_search_input"
                                    )

                                    val scopeLabel = when (activeScope) {
                                        AssistantKnowledgeScope.ALL_SUBJECTS ->
                                            if (isAr) "النطاق: مصادرك المحلية في جميع المواد" else "Scope: Grounded across all subject materials"
                                        AssistantKnowledgeScope.SELECTED_SUBJECT ->
                                            if (isAr) "النطاق: ${selectedSubject?.title ?: "غير محدد"}" else "Scope: ${selectedSubject?.title ?: "None selected"}"
                                        AssistantKnowledgeScope.GENERAL_AI ->
                                            if (isAr) "النطاق: ذكاء اصطناعي عام (يفتح الحل التفصيلي)" else "Scope: General AI reasoning (opens step-by-step solver)"
                                    }
                                    ScholarStatusBadge(
                                        label = scopeLabel,
                                        tone = if (activeScope == AssistantKnowledgeScope.GENERAL_AI) {
                                            ScholarBadgeTone.WARNING
                                        } else {
                                            ScholarBadgeTone.SECONDARY
                                        }
                                    )

                                    if (activeScope == AssistantKnowledgeScope.GENERAL_AI && query.isNotBlank()) {
                                        Button(
                                            onClick = {
                                                onSolveProblem(query.trim(), null, HomeworkSubjectTag.GENERAL)
                                                activeMode = AiAssistantMode.HOMEWORK_SOLVER
                                            },
                                            shape = RoundedCornerShape(ScholarRadius.sm),
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = MaterialTheme.colorScheme.primary,
                                                contentColor = MaterialTheme.colorScheme.onPrimary
                                            ),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(min = ScholarSizes.buttonHeight)
                                                .testTag("assistant_send_general_ai_button")
                                        ) {
                                            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.width(8.dp))
                                            Text(
                                                text = if (isAr) "حل السؤال خطوة بخطوة" else "Solve Step-by-Step",
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                }
                            }

                            // Grounded search results
                            if (activeScope != AssistantKnowledgeScope.GENERAL_AI && query.trim().length >= 2) {
                                if (isGlobalSearching) {
                                    item(key = "assistant_searching_loader") {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(vertical = 24.dp),
                                            horizontalArrangement = Arrangement.Center,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(22.dp),
                                                strokeWidth = 2.5.dp
                                            )
                                            Spacer(Modifier.width(12.dp))
                                            Text(
                                                text = if (isAr) "جارٍ البحث في ملفاتك المفهرسة..." else "Searching indexed knowledge...",
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                } else if (filteredItems.isNotEmpty()) {
                                    item(key = "assistant_results_header") {
                                        ScholarSectionHeader(
                                            title = if (isAr) "نتائج موثّقة من ملفاتك" else "Grounded Results",
                                            icon = Icons.Rounded.Search,
                                            countBadge = "${filteredItems.size}"
                                        )
                                    }
                                    items(
                                        items = filteredItems,
                                        key = { "${it.subjectId}_${it.fileId}_${it.pageNumber}_${it.snippet.hashCode()}" }
                                    ) { hit ->
                                        Surface(
                                            onClick = { onOpenSearchResult(hit) },
                                            shape = RoundedCornerShape(ScholarRadius.md),
                                            color = MaterialTheme.colorScheme.surface,
                                            border = androidx.compose.foundation.BorderStroke(
                                                0.75.dp,
                                                MaterialTheme.colorScheme.outlineVariant
                                            ),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(min = ScholarSizes.minTouchTarget)
                                                .testTag("assistant_result_${hit.fileId}_${hit.pageNumber}")
                                        ) {
                                            Column(
                                                modifier = Modifier.padding(ScholarSpacing.md),
                                                verticalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Text(
                                                        text = hit.fileName,
                                                        style = MaterialTheme.typography.titleSmall,
                                                        fontWeight = FontWeight.Bold,
                                                        color = MaterialTheme.colorScheme.onSurface,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                        modifier = Modifier.weight(1f)
                                                    )
                                                    Spacer(Modifier.width(8.dp))
                                                    ScholarStatusBadge(
                                                        label = if (isAr) "ص ${hit.pageNumber}" else "p. ${hit.pageNumber}",
                                                        tone = ScholarBadgeTone.PRIMARY
                                                    )
                                                }
                                                Text(
                                                    text = hit.subjectTitle,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.secondary
                                                )
                                                if (hit.snippet.isNotBlank()) {
                                                    Text(
                                                        text = hit.snippet,
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        maxLines = 3,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                            }
                                        }
                                    }
                                } else {
                                    item(key = "assistant_no_results") {
                                        ScholarEmptyState(
                                            icon = Icons.Rounded.Search,
                                            title = if (isAr) "لا توجد نتائج مطابقة" else "No matching passages",
                                            subtitle = if (isAr) {
                                                "جرّب كلمات مفتاحية أخرى أو بدّل النطاق إلى «ذكاء اصطناعي عام»."
                                            } else {
                                                "Try different keywords or switch scope to General AI."
                                            },
                                            actionLabel = if (isAr) "اسأل الذكاء الاصطناعي" else "Ask General AI",
                                            onActionClick = { activeScope = AssistantKnowledgeScope.GENERAL_AI }
                                        )
                                    }
                                }
                            }

                            // Subject AI Tutors quick directory
                            if (subjects.isNotEmpty()) {
                                item(key = "assistant_tutors_header") {
                                    ScholarSectionHeader(
                                        title = if (isAr) "محادثة المعلم الذكي حسب المادة" else "Open Subject AI Tutor",
                                        icon = Icons.Rounded.SmartToy,
                                        countBadge = "${subjects.size}"
                                    )
                                }
                                item(key = "assistant_tutors_list") {
                                    ScholarGroupedContainer {
                                        subjects.take(8).forEachIndexed { idx, subject ->
                                            val accent = SubjectAccentColors[
                                                subject.colorIndex.coerceIn(0, SubjectAccentColors.lastIndex)
                                            ]
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clickable { onOpenSubjectTutor(subject) }
                                                    .padding(horizontal = ScholarSpacing.md, vertical = 12.dp)
                                                    .heightIn(min = ScholarSizes.minTouchTarget)
                                                    .testTag("assistant_open_tutor_${subject.id}"),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(38.dp)
                                                        .clip(RoundedCornerShape(ScholarRadius.sm))
                                                        .background(accent.copy(alpha = 0.14f)),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Icon(
                                                        imageVector = iconForKey(subject.iconKey),
                                                        contentDescription = null,
                                                        tint = accent,
                                                        modifier = Modifier.size(20.dp)
                                                    )
                                                }
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = subject.title,
                                                        style = MaterialTheme.typography.titleSmall,
                                                        fontWeight = FontWeight.SemiBold,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    Text(
                                                        text = strings.filesCount(subject.fileCount),
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                                Icon(
                                                    imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                                                    contentDescription = if (isAr) "فتح المعلم" else "Open tutor",
                                                    tint = MaterialTheme.colorScheme.secondary,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                            if (idx < minOf(subjects.size, 8) - 1) {
                                                ScholarHairlineDivider(horizontalInset = 16.dp)
                                            }
                                        }
                                    }
                                }
                            } else {
                                item(key = "assistant_empty_subjects") {
                                    ScholarEmptyState(
                                        icon = Icons.Rounded.MenuBook,
                                        title = if (isAr) "أضف مادتك الأولى للبحث الموثق" else "Add a subject for grounded answers",
                                        subtitle = if (isAr) {
                                            "يمكنك أيضاً استخدام «حل المسائل» مباشرة بالصورة أو النص."
                                        } else {
                                            "You can also switch to Photo Solver anytime for step-by-step solutions."
                                        },
                                        actionLabel = if (isAr) "فتح حل المسائل" else "Open Photo Solver",
                                        onActionClick = { activeMode = AiAssistantMode.HOMEWORK_SOLVER }
                                    )
                                }
                            }
                        }
                    }
                }

                AiAssistantMode.HOMEWORK_SOLVER -> {
                    HomeworkSolverScreen(
                        strings = strings,
                        language = language,
                        solverState = solverState,
                        history = homeworkHistory,
                        onSolveProblem = onSolveProblem,
                        onAskFollowUp = onAskFollowUp,
                        onLoadHistoryItem = onLoadHistoryItem,
                        onDeleteHistoryItem = onDeleteHistoryItem,
                        onClearSolution = onClearSolution,
                        onOpenAiEngineClick = onOpenAiEngineClick
                    )
                }
            }
        }
    }
}
