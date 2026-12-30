package com.example.ui.components

import com.example.ui.components.KnowraAlert as AlertDialog
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.AppLanguage
import com.example.data.local.DuplicateInfoCategory
import com.example.data.local.PdfChunkEntity
import com.example.data.local.PdfFileEntity
import com.example.data.local.PdfPageEntity
import com.example.data.local.TeachingDuplicateInfoEntity
import com.example.data.local.TeachingLearningProgressEntity
import com.example.data.local.TeachingSectionProgressEntity
import com.example.data.local.TeachingSectionStatus
import com.example.data.local.TopicExplanationEntity
import com.example.data.local.TopicExplanationVersionEntity
import com.example.domain.intelligence.DeepTeachingStructureParser
import com.example.domain.intelligence.ParsedDeepExplanation
import com.example.domain.intelligence.ParsedTeachingBlock
import com.example.domain.intelligence.ParsedTeachingSection
import com.example.domain.intelligence.ParsedTeachingSubsection
import com.example.domain.intelligence.TeachingProgressResolver
import com.example.domain.rag.PdfSourceAnchor
import com.example.ui.theme.studioHairlineBorder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

private sealed interface DeepReaderListItem {
    val stableKey: String

    data class SectionHeader(
        val section: ParsedTeachingSection
    ) : DeepReaderListItem {
        override val stableKey: String = "sec_hdr_${section.sectionId}"
    }

    data class SubsectionHeader(
        val section: ParsedTeachingSection,
        val subsection: ParsedTeachingSubsection
    ) : DeepReaderListItem {
        override val stableKey: String = "sub_hdr_${subsection.subsectionId}"
    }

    data class ContentBlock(
        val section: ParsedTeachingSection,
        val subsection: ParsedTeachingSubsection,
        val block: ParsedTeachingBlock
    ) : DeepReaderListItem {
        override val stableKey: String = "blk_${block.blockId}"
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DeepTopicExplanationReaderView(
    explanation: TopicExplanationEntity,
    language: AppLanguage,
    includeExternalKnowledge: Boolean,
    isRegenerating: Boolean,
    pdfFiles: List<PdfFileEntity>,
    pdfPages: List<PdfPageEntity>,
    pdfChunks: List<PdfChunkEntity>,
    onToggleExternalKnowledge: (Boolean) -> Unit,
    onRegenerate: () -> Unit,
    onDismiss: () -> Unit,
    onNavigateToSourceAnchor: (PdfSourceAnchor) -> Unit,
    learningProgress: TeachingLearningProgressEntity? = null,
    sectionProgressBySectionId: Map<String, TeachingSectionProgressEntity> = emptyMap(),
    duplicateFindingsByBlockId: Map<String, TeachingDuplicateInfoEntity> = emptyMap(),
    hideRepeatedInformation: Boolean = false,
    isAnalyzingDuplicates: Boolean = false,
    readerActions: DeepTeachingReaderActions = DeepTeachingReaderActions(),
    versions: List<TopicExplanationVersionEntity> = emptyList(),
    selectedVersionNumber: Int? = null,
    onSelectVersion: (Int?) -> Unit = {},
    onReexplainWithReason: ((String) -> Unit)? = null,
    nextTopicTitle: String? = null,
    nextTopicHasSavedExplanation: Boolean = false,
    currentTopicPosition: Int? = null,
    totalTopicsCount: Int? = null,
    onOpenNextTopic: (() -> Unit)? = null,
    savedTopicPosition: com.example.data.local.TopicReadingPositionEntity? = null,
    onSaveTopicPosition: (
        firstVisibleItemIndex: Int,
        firstVisibleItemScrollOffset: Int,
        scrollProgressFraction: Float,
        sectionId: String,
        sectionTitle: String,
        sectionIndex: Int,
        immediate: Boolean
    ) -> Unit = { _, _, _, _, _, _, _ -> },
    onFlushTopicPosition: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val isAr = language == AppLanguage.AR
    val isTopic = explanation.workflowType == "TOPIC"
    val topicExport = rememberStudyExport("Topic", isAr, explanation.title)
    var showLessonDetails by rememberSaveable(explanation.explanationId) { mutableStateOf(false) }
    var showReexplainDialog by remember { mutableStateOf(false) }
    var reexplainCustomNote by remember { mutableStateOf("") }
    var selectedReexplainPreset by remember { mutableStateOf("") }
    val listState = androidx.compose.runtime.key(explanation.explanationId) { rememberLazyListState() }
    val coroutineScope = rememberCoroutineScope()
    val topicRestoreGuard = remember { com.example.data.local.ReadingPositionRestoreGuard() }
    val topicGuardKey = remember(explanation.documentId, explanation.topicId, explanation.explanationId) {
        com.example.data.local.TopicReadingPositionEntity.buildTopicKey(
            documentId = explanation.documentId,
            topicId = explanation.topicId,
            explanationId = explanation.explanationId
        )
    }
    val latestSavedTopicPos by androidx.compose.runtime.rememberUpdatedState(savedTopicPosition)
    val latestOnSaveTopicPosition by androidx.compose.runtime.rememberUpdatedState(onSaveTopicPosition)
    val latestOnFlushTopicPosition by androidx.compose.runtime.rememberUpdatedState(onFlushTopicPosition)
    val sourcePages = remember(explanation.sourcePageNumbersJson) { decodeJsonInts(explanation.sourcePageNumbersJson) }
    val retrievedBlocks = remember(explanation.retrievedBlockIdsJson) { decodeJsonStrings(explanation.retrievedBlockIdsJson) }
    val coveredBlocks = remember(explanation.coveredBlockIdsJson) { decodeJsonStrings(explanation.coveredBlockIdsJson) }
    val uncoveredReasons = remember(explanation.uncoveredReasonsJson) { decodeJsonStrings(explanation.uncoveredReasonsJson) }
    val targetDocName = remember(pdfFiles, explanation.documentId) {
        pdfFiles.firstOrNull { it.id == explanation.documentId }?.displayName
            ?: pdfFiles.firstOrNull()?.displayName.orEmpty()
    }

    val parsedExplanation by androidx.compose.runtime.produceState<ParsedDeepExplanation?>(
        initialValue = null,
        key1 = explanation.explanationId,
        key2 = explanation.fullMarkdown,
        key3 = explanation.sectionsJson
    ) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            DeepTeachingStructureParser.parse(explanation)
        }
    }

    val readerItems = remember(parsedExplanation) {
        val parsed = parsedExplanation ?: return@remember emptyList<DeepReaderListItem>()
        buildList {
            parsed.sections.forEach { sec ->
                add(DeepReaderListItem.SectionHeader(sec))
                sec.subsections.forEach { sub ->
                    if (sub.title.isNotBlank()) {
                        add(DeepReaderListItem.SubsectionHeader(sec, sub))
                    }
                    sub.blocks.forEach { blk ->
                        add(DeepReaderListItem.ContentBlock(sec, sub, blk))
                    }
                }
            }
        }
    }

    val hasResumeBanner = learningProgress != null && learningProgress.lastSectionId.isNotBlank()
    val hasVersionStrip = versions.size > 1
    // Topic lessons open directly on content. Only history and resume can precede it.
    val bodyStartOffset = (if (isTopic) 0 else 3) +
        (if (hasVersionStrip) 1 else 0) + (if (hasResumeBanner) 1 else 0)

    val anchorToLazyIndex = remember(readerItems, bodyStartOffset) {
        buildMap<String, Int> {
            readerItems.forEachIndexed { idx, item ->
                val listIdx = bodyStartOffset + idx
                when (item) {
                    is DeepReaderListItem.SectionHeader -> put("sec:${item.section.sectionId}", listIdx)
                    is DeepReaderListItem.SubsectionHeader -> put("sub:${item.subsection.subsectionId}", listIdx)
                    is DeepReaderListItem.ContentBlock -> put("blk:${item.block.blockId}", listIdx)
                }
            }
        }
    }

    val temporarilyExpandedBlockIds = remember(explanation.explanationId) {
        mutableStateMapOf<String, Boolean>()
    }
    var highlightedTargetId by remember(explanation.explanationId) { mutableStateOf<String?>(null) }

    LaunchedEffect(highlightedTargetId) {
        if (highlightedTargetId != null) {
            delay(2400L)
            highlightedTargetId = null
        }
    }

    fun jumpToTarget(sectionId: String, subsectionId: String = "", blockId: String = "") {
        val targetIndex = listOfNotNull(
            blockId.takeIf { it.isNotBlank() }?.let { anchorToLazyIndex["blk:$it"] },
            subsectionId.takeIf { it.isNotBlank() }?.let { anchorToLazyIndex["sub:$it"] },
            sectionId.takeIf { it.isNotBlank() }?.let { anchorToLazyIndex["sec:$it"] }
        ).firstOrNull() ?: return
        val highlightKey = blockId.ifBlank { subsectionId.ifBlank { sectionId } }
        highlightedTargetId = highlightKey
        coroutineScope.launch {
            listState.animateScrollToItem(targetIndex)
        }
    }

    // Restore this topic's independent saved reading position once parsed reader items are ready
    LaunchedEffect(topicGuardKey, parsedExplanation != null) {
        if (parsedExplanation == null) return@LaunchedEffect
        val gen = topicRestoreGuard.beginRestore(topicGuardKey)
        val saved = latestSavedTopicPos
        if (saved != null) {
            val expectedMinItems = (bodyStartOffset + readerItems.size).coerceAtLeast(1)
            var attempts = 0
            while (attempts < 10 && listState.layoutInfo.totalItemsCount < expectedMinItems.coerceAtMost(saved.firstVisibleItemIndex + 1)) {
                delay(24L)
                attempts++
            }
            if (!topicRestoreGuard.isGenerationCurrent(topicGuardKey, gen)) return@LaunchedEffect
            val totalCount = listState.layoutInfo.totalItemsCount.coerceAtLeast(expectedMinItems)
            val clamped = com.example.data.local.ReadingPositionValidator.clampTopicPosition(saved, totalCount)
            val targetIdx = if (clamped.firstVisibleItemIndex > 0) {
                clamped.firstVisibleItemIndex
            } else if (clamped.sectionId.isNotBlank()) {
                anchorToLazyIndex["sec:${clamped.sectionId}"] ?: 0
            } else {
                0
            }
            val targetOffset = if (targetIdx == clamped.firstVisibleItemIndex) {
                clamped.firstVisibleItemScrollOffset
            } else {
                0
            }
            listState.scrollToItem(targetIdx.coerceAtLeast(0), targetOffset.coerceAtLeast(0))
        } else {
            if (!topicRestoreGuard.isGenerationCurrent(topicGuardKey, gen)) return@LaunchedEffect
            listState.scrollToItem(0, 0)
        }
        topicRestoreGuard.markRestoreCompleted(topicGuardKey, gen)
    }

    fun resolveCurrentSectionForIndex(firstIdx: Int): Triple<String, String, Int> {
        val relIdx = (firstIdx - bodyStartOffset).coerceIn(0, (readerItems.size - 1).coerceAtLeast(0))
        if (readerItems.isEmpty() || relIdx !in readerItems.indices) return Triple("", "", 0)
        val sec = when (val item = readerItems[relIdx]) {
            is DeepReaderListItem.SectionHeader -> item.section
            is DeepReaderListItem.SubsectionHeader -> item.section
            is DeepReaderListItem.ContentBlock -> item.section
        }
        return Triple(sec.sectionId, sec.title, sec.sectionIndex)
    }

    // Auto-save per-topic reading position during scrolling (debounced in repository; blocked during restore)
    LaunchedEffect(topicGuardKey, readerItems, bodyStartOffset) {
        if (readerItems.isEmpty()) return@LaunchedEffect
        snapshotFlow {
            Triple(
                listState.firstVisibleItemIndex,
                listState.firstVisibleItemScrollOffset,
                listState.layoutInfo.totalItemsCount
            )
        }
            .distinctUntilChanged()
            .collect { (firstIdx, firstOffset, totalItems) ->
                if (totalItems > 0 && topicRestoreGuard.canPersistUpdate(topicGuardKey)) {
                    val maxIdx = (totalItems - 1).coerceAtLeast(1)
                    val progressFrac = (firstIdx.toFloat() / maxIdx.toFloat()).coerceIn(0f, 1f)
                    val (secId, secTitle, secIdx) = resolveCurrentSectionForIndex(firstIdx)
                    latestOnSaveTopicPosition(
                        firstIdx,
                        firstOffset,
                        progressFrac,
                        secId,
                        secTitle,
                        secIdx,
                        false
                    )
                }
            }
    }

    // Immediate save & flush when exiting topic or switching to another topic
    androidx.compose.runtime.DisposableEffect(topicGuardKey, readerItems.size, bodyStartOffset) {
        onDispose {
            if (topicRestoreGuard.canPersistUpdate(topicGuardKey, postRestoreSettleMs = 0L)) {
                val firstIdx = listState.firstVisibleItemIndex
                val firstOffset = listState.firstVisibleItemScrollOffset
                val totalItems = listState.layoutInfo.totalItemsCount.coerceAtLeast(bodyStartOffset + readerItems.size)
                val maxIdx = (totalItems - 1).coerceAtLeast(1)
                val progressFrac = (firstIdx.toFloat() / maxIdx.toFloat()).coerceIn(0f, 1f)
                val (secId, secTitle, secIdx) = resolveCurrentSectionForIndex(firstIdx)
                latestOnSaveTopicPosition(
                    firstIdx,
                    firstOffset,
                    progressFrac,
                    secId,
                    secTitle,
                    secIdx,
                    true
                )
                latestOnFlushTopicPosition()
            }
        }
    }

    // Gently mark scrolled-into sections as IN_PROGRESS (NEVER auto-completed!)
    val visitedSectionIds = remember(explanation.explanationId) { mutableStateListOf<String>() }
    LaunchedEffect(readerItems, bodyStartOffset, explanation.explanationId) {
        if (readerItems.isEmpty()) return@LaunchedEffect
        snapshotFlow { listState.firstVisibleItemIndex }
            .distinctUntilChanged()
            .collect { firstIdx ->
                val relIdx = firstIdx - bodyStartOffset
                if (relIdx in readerItems.indices) {
                    val sec = when (val item = readerItems[relIdx]) {
                        is DeepReaderListItem.SectionHeader -> item.section
                        is DeepReaderListItem.SubsectionHeader -> item.section
                        is DeepReaderListItem.ContentBlock -> item.section
                    }
                    if (sec.sectionId !in visitedSectionIds) {
                        visitedSectionIds.add(sec.sectionId)
                        readerActions.onMarkSectionVisited(
                            explanation,
                            sec.sectionId,
                            sec.title,
                            sec.sectionIndex
                        )
                    }
                }
            }
    }

    val progressSummary = remember(parsedExplanation, sectionProgressBySectionId, learningProgress) {
        TeachingProgressResolver.computeSummary(
            sections = parsedExplanation?.sections.orEmpty(),
            sectionProgressById = sectionProgressBySectionId,
            activeStoppingPoint = learningProgress
        )
    }

    val visibleDuplicateFindings = remember(duplicateFindingsByBlockId) {
        duplicateFindingsByBlockId.values.filter { DuplicateInfoCategory.isVisibleIndicator(it.duplicateType) }
    }
    val autoHideableCount = remember(visibleDuplicateFindings) {
        visibleDuplicateFindings.count { DuplicateInfoCategory.isAutoHideEligible(it.duplicateType, it.confidence) }
    }

    val formattedTimestamp = remember(explanation.updatedAtMillis, isAr) {
        runCatching {
            val locale = if (isAr) Locale.forLanguageTag("ar") else Locale.US
            SimpleDateFormat("dd MMM • HH:mm", locale).format(Date(explanation.updatedAtMillis))
        }.getOrDefault("")
    }

    if (showReexplainDialog) {
        val quickReasons = if (isAr) {
            listOf(
                "شرح أوضح وأبسط خطوة بخطوة",
                "الشرح السابق مختصر — أريد تفصيلاً أعمق",
                "أمثلة عملية وتطبيقات أكثر",
                "ربط الأسباب والنتائج (لماذا وكيف)"
            )
        } else {
            listOf(
                "Clearer step-by-step explanation",
                "Previous version was too brief — go deeper",
                "More concrete examples & applications",
                "Focus more on why & how mechanisms work"
            )
        }
        AlertDialog(
            onDismissRequest = { showReexplainDialog = false },
            title = {
                Text(
                    text = if (isAr) "إعادة الشرح (نسخة جديدة)" else "${com.example.core.uiLabel("Re-explain (New Version")})",
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = if (isAr) {
                            "سيتم إنشاء نسخة جديدة (${explanation.totalVersions + 1}) مع الاحتفاظ الكامل بجميع النسخ السابقة للرجوع إليها في أي وقت."
                        } else {
                            "${com.example.core.uiLabel("This creates a new version (v")}${explanation.totalVersions + 1}) ${com.example.core.uiLabel("while safely preserving all previous versions in history")}."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    // Optional External Knowledge Toggle (for Workflow B)
                    if (isTopic) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = if (isAr) "تضمين معلومات إضافية خارجية (C) بوضوح" else "${com.example.core.uiLabel("Include clearly labeled External Knowledge (C")})",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f)
                            )
                            Switch(
                                checked = includeExternalKnowledge,
                                onCheckedChange = onToggleExternalKnowledge
                            )
                        }
                    }

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        quickReasons.forEach { preset ->
                            FilterChip(
                                selected = selectedReexplainPreset == preset,
                                onClick = {
                                    selectedReexplainPreset = if (selectedReexplainPreset == preset) "" else preset
                                },
                                label = { Text(preset, style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }
                    OutlinedTextField(
                        value = reexplainCustomNote,
                        onValueChange = { reexplainCustomNote = it },
                        placeholder = {
                            Text(
                                if (isAr) "ملاحظة اختيارية (مثلاً: ركّز على المعادلات)..."
                                else "${com.example.core.uiLabel("Optional note (e.g., focus on equations")})..."
                            )
                        },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("reexplain_reason_input")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val combinedReason = listOf(selectedReexplainPreset, reexplainCustomNote.trim())
                            .filter { it.isNotBlank() }
                            .joinToString(" • ")
                        showReexplainDialog = false
                        selectedReexplainPreset = ""
                        reexplainCustomNote = ""
                        if (onReexplainWithReason != null) {
                            onReexplainWithReason(combinedReason)
                        } else {
                            onRegenerate()
                        }
                    },
                    modifier = Modifier.testTag("confirm_reexplain_button")
                ) {
                    Text(if (isAr) "إعادة الشرح الآن" else com.example.core.uiLabel("Re-explain Now"))
                }
            },
            dismissButton = {
                TextButton(onClick = { showReexplainDialog = false }) {
                    Text(if (isAr) "إلغاء" else com.example.core.uiLabel("Cancel"))
                }
            }
        )
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .testTag("deep_topic_explanation_reader_container")
    ) {
        // Always-visible sticky navigation bar so the student can exit to the Knowledge Base at any moment
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 3.dp,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("deep_explanation_sticky_bar")
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilledTonalButton(
                        onClick = onDismiss,
                        shape = RoundedCornerShape(16.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        modifier = Modifier.testTag("close_deep_explanation_button")
                    ) {
                        Icon(
                            Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = if (isAr) "الخروج إلى المواضيع" else com.example.core.uiLabel("Back to Topics"),
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (isAr) "المواضيع" else com.example.core.uiLabel("Topics"),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = explanation.title,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (currentTopicPosition != null && totalTopicsCount != null && totalTopicsCount > 1) {
                            Text(
                                text = if (isAr) "الموضوع $currentTopicPosition من $totalTopicsCount" else "${com.example.core.uiLabel("Topic")} $currentTopicPosition ${com.example.core.uiLabel("of")} $totalTopicsCount",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1
                            )
                        }
                    }

                    TextButton(
                        enabled = topicExport.enabled && !isRegenerating,
                        modifier = Modifier.testTag("topic_export_pdf").semantics {
                            contentDescription = if (isAr) "حفظ الشرح بصيغة PDF" else com.example.core.uiLabel("Save explanation as PDF")
                        },
                        onClick = {
                            val chosen = explanation
                            val document = pdfFiles.firstOrNull { it.id == chosen.documentId }?.displayName.orEmpty()
                            topicExport.launch {
                                val sections = DeepTeachingStructureParser.parse(chosen).sections
                                val body = sections.joinToString("\n\n") { section ->
                                    buildString {
                                        if (section.title.isNotBlank() && section.title != chosen.title) {
                                            appendLine("## " + section.title)
                                        }
                                        if (section.pageRangeLabel.isNotBlank()) appendLine(section.pageRangeLabel)
                                        append(section.rawMarkdown)
                                    }
                                }.ifBlank { chosen.fullMarkdown }
                                val pages = sourcePages.filter { it > 0 }.distinct().sorted()
                                val reference = buildString {
                                    append(document)
                                    if (pages.isNotEmpty()) {
                                        if (isNotEmpty()) append(" · ")
                                        append(if (isAr) "الصفحات " else "${com.example.core.uiLabel("Pages")} ")
                                        append(pages.joinToString(", "))
                                    }
                                }
                                com.example.domain.pdf.StudyTextPdf(
                                    chosen.title.ifBlank { if (isAr) "شرح الموضوع" else com.example.core.uiLabel("Topic explanation") },
                                    com.example.domain.assistant.AcademicResponseFormatter.studentTopic(body), isAr, listOf(reference)
                                )
                            }
                        }
                    ) { Text("PDF", fontWeight = FontWeight.Bold) }
                    IconButton(
                        onClick = { showReexplainDialog = true },
                        enabled = !isRegenerating,
                        modifier = Modifier.testTag("regenerate_deep_explanation_button")
                    ) {
                        if (isRegenerating) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(
                                Icons.Rounded.Refresh,
                                contentDescription = if (isAr) "إعادة الشرح" else com.example.core.uiLabel("Re-explain"),
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
            }
        }

        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(if (isTopic) 7.dp else 12.dp),
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .testTag("deep_topic_explanation_reader")
        ) {
        if (!isTopic) item(key = "deep_exp_header") {
            Column {
                TextButton(
                    onClick = { showLessonDetails = !showLessonDetails },
                    modifier = Modifier.testTag("lesson_details_toggle")
                ) {
                    Text(when {
                        showLessonDetails -> if (isAr) "إخفاء التفاصيل" else com.example.core.uiLabel("Hide details")
                        uncoveredReasons.isNotEmpty() -> if (isAr) "تغطية جزئية · عرض المصادر" else com.example.core.uiLabel("Partial coverage · View sources")
                        else -> if (isAr) "المصادر والتفاصيل" else com.example.core.uiLabel("Sources and details")
                    })
                }
                if (showLessonDetails) {
                    // Transparent Provider, Model, Version & File Provenance Strip
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.padding(start = 8.dp)
                    ) {
                        Surface(
                            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(
                                text = "${explanation.providerUsed.ifBlank { "GEMINI" }} • ${explanation.modelUsed.ifBlank { "gemini" }}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(
                                text = if (isAr) "النسخة ${explanation.versionNumber} من ${explanation.totalVersions.coerceAtLeast(1)}"
                                else "${com.example.core.uiLabel("Version")} ${explanation.versionNumber} ${com.example.core.uiLabel("of")} ${explanation.totalVersions.coerceAtLeast(1)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                        if (formattedTimestamp.isNotBlank()) {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Text(
                                    text = formattedTimestamp,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }
                        if (explanation.regenerationReason.isNotBlank()) {
                            Surface(
                                color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.5f),
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Text(
                                    text = explanation.regenerationReason,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // 0.5 Non-Destructive Version History Selector (when 2+ versions exist)
        if (hasVersionStrip) {
            item(key = "deep_exp_version_history") {
                val activeVerNum = selectedVersionNumber ?: explanation.versionNumber
                val latestVerNum = versions.maxOfOrNull { it.versionNumber } ?: explanation.versionNumber
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            Icons.Rounded.History,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = if (isAr) "سجل النسخ السابقة (${versions.size})" else "${com.example.core.uiLabel("Explanation Version History")} (${versions.size})",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("explanation_version_history_row")
                    ) {
                        items(versions, key = { it.versionId }) { ver ->
                            val isSelected = ver.versionNumber == activeVerNum
                            val isLatest = ver.versionNumber == latestVerNum
                            val verDate = runCatching {
                                val locale = if (isAr) Locale.forLanguageTag("ar") else Locale.US
                                SimpleDateFormat("dd/MM HH:mm", locale).format(Date(ver.createdAtMillis))
                            }.getOrDefault("")
                            FilterChip(
                                selected = isSelected,
                                onClick = {
                                    onSelectVersion(if (isLatest) null else ver.versionNumber)
                                },
                                label = {
                                    val base = if (isAr) {
                                        if (isLatest) "النسخة ${ver.versionNumber} (الأحدث)" else "النسخة ${ver.versionNumber}"
                                    } else {
                                        if (isLatest) "v${ver.versionNumber} (Latest)" else "v${ver.versionNumber}"
                                    }
                                    Text(
                                        text = "$base • $verDate",
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                },
                                modifier = Modifier.testTag("explanation_version_chip_${ver.versionNumber}")
                            )
                        }
                    }
                }
            }
        }

        // 1. Optional "Continue Where You Left Off" / "أكمل من حيث توقفت" Banner
        if (hasResumeBanner) {
            item(key = "deep_exp_resume_banner") {
                DeepTopicResumeBanner(
                    progress = learningProgress,
                    language = language,
                    onResumeClick = {
                        jumpToTarget(
                            sectionId = learningProgress.lastSectionId,
                            subsectionId = learningProgress.lastSubsectionId,
                            blockId = learningProgress.lastContentBlockId
                        )
                    }
                )
            }
        }

        // 2. Learning Progress Summary + Hide Repeated Information Toggle
        if (!isTopic) item(key = "deep_exp_progress_and_dup_bar") {
            DeepTeachingProgressAndDuplicateBar(
                summary = progressSummary,
                detectedRepeatCount = visibleDuplicateFindings.size,
                autoHideableCount = autoHideableCount,
                hideRepeatedInformation = hideRepeatedInformation,
                isAnalyzingDuplicates = isAnalyzingDuplicates,
                language = language,
                onToggleHideRepeatedInformation = readerActions.onToggleHideRepeatedInformation
            )
        }

        // 3. Truthful Coverage Verification & Provenance Legend Card
        if (!isTopic) item(key = "deep_exp_coverage_card") {
            if (showLessonDetails || uncoveredReasons.isNotEmpty()) {
            Card(
                shape = RoundedCornerShape(16.dp),
                border = studioHairlineBorder(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                Icons.Rounded.Verified,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = if (isAr) "التغطية المصدرية: ${coveredBlocks.size}/${retrievedBlocks.size} كتلة (${explanation.coveragePercent}%)"
                                else "${com.example.core.uiLabel("Verified Source Coverage")}: ${coveredBlocks.size}/${retrievedBlocks.size} ${com.example.core.uiLabel("blocks")} (${explanation.coveragePercent}%)",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    // Clickable source page chips
                    if (sourcePages.isNotEmpty() && targetDocName.isNotBlank()) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            sourcePages.forEach { p ->
                                Surface(
                                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
                                    shape = RoundedCornerShape(8.dp),
                                    modifier = Modifier.clickable {
                                        onNavigateToSourceAnchor(
                                            PdfSourceAnchor(
                                                documentName = targetDocName,
                                                pageNumber = p,
                                                exactQuote = explanation.title
                                            )
                                        )
                                    }
                                ) {
                                    Text(
                                        text = if (isAr) "ص $p" else "${com.example.core.uiLabel("Page")} $p",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }
                    }

                    // Provenance Legend (A / B / C)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        ProvenancePill(
                            label = if (isAr) "A • حقائق من المستند" else com.example.core.uiLabel("A • Document Facts"),
                            color = MaterialTheme.colorScheme.primary
                        )
                        ProvenancePill(
                            label = if (isAr) "B • شرح أكاديمي" else com.example.core.uiLabel("B • AI Explanation"),
                            color = MaterialTheme.colorScheme.secondary
                        )
                        ProvenancePill(
                            label = if (isAr) "C • إثراء خارجي" else com.example.core.uiLabel("C • External Knowledge"),
                            color = MaterialTheme.colorScheme.tertiary
                        )
                    }

                    if (uncoveredReasons.isNotEmpty()) {
                        Surface(
                            color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.35f),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(8.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                uncoveredReasons.forEach { reason ->
                                    Text(
                                        text = "• $reason",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onErrorContainer
                                    )
                                }
                            }
                        }
                    }
                }
            }
            }
        }

        // 4. Structured Section/Subsection/Block Explanation Body with Stopping-Point Markers & Duplicate Management
        if (parsedExplanation == null) {
            item(key = "deep_exp_loading") {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    border = studioHairlineBorder(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        Text(
                            text = if (isAr) "جارٍ تحميل الشرح الجامعي العميق..." else "${com.example.core.uiLabel("Loading deep university explanation")}...",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            items(
                items = readerItems,
                key = { item -> "${explanation.explanationId}_${item.stableKey}" }
            ) { item ->
                when (item) {
                    is DeepReaderListItem.SectionHeader -> {
                        val sec = item.section
                        val secProg = sectionProgressBySectionId[sec.sectionId]
                        val effectiveState = TeachingProgressResolver.resolveEffectiveSectionState(
                            sectionId = sec.sectionId,
                            sectionProgress = secProg,
                            activeStoppingPoint = learningProgress
                        )
                        val isStop = learningProgress?.lastSectionId == sec.sectionId &&
                            learningProgress.lastSubsectionId.isBlank()
                        val isCompleted = secProg?.status == TeachingSectionStatus.COMPLETED
                        val firstBlockId = sec.allBlocks.firstOrNull()?.blockId.orEmpty()

                        DeepTeachingSectionHeaderCard(
                            section = sec,
                            effectiveState = effectiveState,
                            isManuallyCompleted = isCompleted,
                            isActiveStoppingPoint = isStop || learningProgress?.lastSectionId == sec.sectionId,
                            isHighlighted = highlightedTargetId == sec.sectionId,
                            language = language,
                            onToggleCompleted = { nextCompleted ->
                                readerActions.onToggleSectionCompleted(
                                    explanation,
                                    sec.sectionId,
                                    sec.title,
                                    sec.sectionIndex,
                                    nextCompleted
                                )
                            },
                            onMarkStoppingPoint = {
                                readerActions.onMarkStoppingPoint(
                                    explanation,
                                    sec.sectionId,
                                    sec.title,
                                    sec.sectionIndex,
                                    "",
                                    "",
                                    firstBlockId,
                                    sec.title,
                                    sec.sectionIndex
                                )
                            }
                        )
                    }

                    is DeepReaderListItem.SubsectionHeader -> {
                        val sec = item.section
                        val sub = item.subsection
                        val isSubStop = learningProgress?.lastSectionId == sec.sectionId &&
                            learningProgress.lastSubsectionId == sub.subsectionId
                        val firstBlockId = sub.blocks.firstOrNull()?.blockId.orEmpty()

                        DeepTeachingSubsectionHeaderRow(
                            subsection = sub,
                            isActiveStoppingPoint = isSubStop,
                            isHighlighted = highlightedTargetId == sub.subsectionId,
                            language = language,
                            onMarkStoppingPoint = {
                                readerActions.onMarkStoppingPoint(
                                    explanation,
                                    sec.sectionId,
                                    sec.title,
                                    sec.sectionIndex,
                                    sub.subsectionId,
                                    sub.title,
                                    firstBlockId,
                                    "${sec.title} • ${sub.title}",
                                    sub.blocks.firstOrNull()?.globalOrder ?: sec.sectionIndex
                                )
                            }
                        )
                    }

                    is DeepReaderListItem.ContentBlock -> {
                        val blk = item.block
                        val finding = if (isTopic) null else duplicateFindingsByBlockId[blk.blockId]
                        val isTempExpanded = temporarilyExpandedBlockIds[blk.blockId] == true

                        DeepTeachingContentBlockCard(
                            block = blk,
                            renderTopicTables = isTopic,
                            duplicateFinding = finding,
                            hideRepeatedInformation = hideRepeatedInformation,
                            isTemporarilyExpanded = isTempExpanded,
                            isHighlighted = highlightedTargetId == blk.blockId,
                            language = language,
                            pdfFiles = pdfFiles,
                            pdfPages = pdfPages,
                            pdfChunks = pdfChunks,
                            onToggleTempExpand = {
                                temporarilyExpandedBlockIds[blk.blockId] = !isTempExpanded
                            },
                            onJumpToOriginalSection = { origSectionId, origBlockId ->
                                jumpToTarget(sectionId = origSectionId, blockId = origBlockId)
                            },
                            onNavigateToSourceAnchor = onNavigateToSourceAnchor
                        )
                        val section = item.section
                        val practice = section.practice
                        if (practice != null && section.subsections.lastOrNull { it.blocks.isNotEmpty() }
                                ?.blocks?.lastOrNull()?.blockId == blk.blockId
                        ) {
                            var expanded by rememberSaveable(practice.id) { mutableStateOf(false) }
                            Column(modifier = Modifier.fillMaxWidth()) {
                                TextButton(onClick = { expanded = !expanded }) {
                                    Text(
                                        when {
                                            expanded -> if (isAr) "إخفاء السؤال" else com.example.core.uiLabel("Hide question")
                                            practice.options.size == 2 -> if (isAr) "اختبر فهمك · صح أم خطأ؟" else "${com.example.core.uiLabel("Quick check · True or false")}?"
                                            else -> if (isAr) "اختبر فهمك · اختر الإجابة" else com.example.core.uiLabel("Quick check · Multiple choice")
                                        }
                                    )
                                }
                                if (expanded) {
                                    com.example.ui.components.tutor.InteractivePracticeMcqCard(
                                        question = practice,
                                        questionNumber = section.sectionIndex + 1,
                                        isArabic = isAr,
                                        onSaveAsFlashcard = null
                                    )
                                    Text(
                                        text = if (isAr) "المصدر · صفحة ${practice.sourcePage}" else "${com.example.core.uiLabel("Source · Page")} ${practice.sourcePage}",
                                        style = MaterialTheme.typography.labelSmall,
                                        modifier = Modifier.padding(8.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // 5. End-of-Explanation Navigation Card: Jump straight to the Next Topic or return to Knowledge Base
        item(key = "deep_exp_next_topic_footer") {
            Card(
                shape = RoundedCornerShape(16.dp),
                border = studioHairlineBorder(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.28f)
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (nextTopicTitle != null && onOpenNextTopic != null) {
                        val isDocSummary = explanation.workflowType ==
                            com.example.domain.intelligence.DocumentSummaryEngine.WORKFLOW_DOCUMENT_SUMMARY
                        Text(
                            text = if (isDocSummary) {
                                if (isAr) "ابدأ دراسة أول موضوع في الملف" else com.example.core.uiLabel("Start First Extracted Topic")
                            } else {
                                if (isAr) "الموضوع التالي في الملف" else com.example.core.uiLabel("Next Topic in This File")
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = nextTopicTitle,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Button(
                            onClick = onOpenNextTopic,
                            enabled = nextTopicHasSavedExplanation || !isRegenerating,
                            shape = RoundedCornerShape(16.dp),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("next_topic_deep_explanation_button")
                        ) {
                            Text(
                                text = if (isDocSummary) {
                                    if (isAr) {
                                        if (nextTopicHasSavedExplanation) "فتح أول موضوع (جاهز)"
                                        else "بدء الشرح العميق لأول موضوع"
                                    } else {
                                        if (nextTopicHasSavedExplanation) "Open First Topic (Ready)"
                                        else "Deep Explain First Topic"
                                    }
                                } else if (isAr) {
                                    if (nextTopicHasSavedExplanation) "الانتقال إلى الموضوع التالي (جاهز)"
                                    else "الانتقال وشرح الموضوع التالي بعمق"
                                } else {
                                    if (nextTopicHasSavedExplanation) "Continue to Next Topic (Ready)"
                                    else "Deep Explain Next Topic"
                                },
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(Modifier.width(8.dp))
                            Icon(
                                Icons.AutoMirrored.Rounded.ArrowForward,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    } else {
                        Text(
                            text = if (explanation.workflowType == com.example.domain.intelligence.DocumentSummaryEngine.WORKFLOW_DOCUMENT_SUMMARY) {
                                if (isAr) "انتهى ملخص الملف الشامل" else com.example.core.uiLabel("End of Document Summary")
                            } else {
                                if (isAr) "وصلت إلى نهاية الشرح ومواضيع هذا الملف" else com.example.core.uiLabel("You've reached the end of this file's topics")
                            },
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    OutlinedButton(
                        onClick = onDismiss,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("footer_back_to_kb_button")
                    ) {
                        Icon(
                            Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(if (isAr) "العودة إلى المواضيع" else com.example.core.uiLabel("Return to Topics"))
                    }
                }
            }
        }

        item(key = "deep_exp_footer_spacer") { Spacer(Modifier.height(24.dp)) }
        }
    }
}

@Composable
private fun ProvenancePill(label: String, color: Color) {
    Surface(
        color = color.copy(alpha = 0.13f),
        shape = RoundedCornerShape(8.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = color,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}
