package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Functions
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import com.example.core.AppLanguage
import com.example.data.local.DocumentCoverageEntity
import com.example.data.local.DuplicateInfoCategory
import com.example.data.local.KnowledgeMapEntity
import com.example.data.local.KnowledgeTopicEntity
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
import com.example.ui.viewmodel.DocumentIntelligenceUiState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import org.json.JSONArray

private fun decodeJsonStrings(raw: String): List<String> {
    if (raw.isBlank()) return emptyList()
    return runCatching {
        val arr = JSONArray(raw)
        buildList {
            for (i in 0 until arr.length()) {
                val s = arr.optString(i).trim()
                if (s.isNotEmpty()) add(s)
            }
        }
    }.getOrDefault(emptyList())
}

private fun decodeJsonInts(raw: String): List<Int> {
    if (raw.isBlank()) return emptyList()
    return runCatching {
        val arr = JSONArray(raw)
        buildList {
            for (i in 0 until arr.length()) {
                val v = arr.optInt(i, -1)
                if (v > 0) add(v)
            }
        }
    }.getOrDefault(emptyList())
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun InteractiveKnowledgeMapSection(
    state: DocumentIntelligenceUiState,
    language: AppLanguage,
    hasFiles: Boolean,
    pdfFiles: List<PdfFileEntity>,
    selectedPdfFileId: String?,
    currentPageNumber: Int,
    onBuildOrResumeMap: (pdfFileId: String?, forceRebuild: Boolean) -> Unit,
    onCancelIndexing: () -> Unit,
    onCancelTeaching: () -> Unit = {},
    onTeachTopic: (topicQuery: String, topicId: String?, pdfFileId: String?, forceRegenerate: Boolean) -> Unit,
    onTeachAllFileTopics: (pdfFileId: String?, forceRegenerate: Boolean) -> Unit = { _, _ -> },
    onGenerateOrOpenDocumentSummary: (pdfFileId: String?, forceRegenerate: Boolean, reason: String) -> Unit = { _, _, _ -> },
    onExplainCurrentPage: (pageNumber: Int, pdfFileId: String?) -> Unit,
    onOpenCachedExplanation: (String) -> Unit,
    onJumpToPage: (documentId: String, pageNumber: Int) -> Unit,
    onOpenAiEngineClick: (() -> Unit)? = null,
    onSelectPdfFile: ((String) -> Unit)? = null,
    subjectId: String = "",
    kbPositionsByScope: Map<String, com.example.data.local.KnowledgeBasePositionEntity> = emptyMap(),
    onSaveKbPosition: (documentId: String?, listPageNumber: Int, firstVisibleItemIndex: Int, firstVisibleItemScrollOffset: Int, immediate: Boolean) -> Unit = { _, _, _, _, _ -> },
    onFlushKbPosition: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val isAr = language == AppLanguage.AR
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var showAllSavedExplanations by rememberSaveable { mutableStateOf(false) }
    var savedExplanationsExpanded by rememberSaveable { mutableStateOf(false) }
    var showKbFilePickerMenu by remember { mutableStateOf(false) }
    val expandedTopicIds = remember { mutableStateMapOf<String, Boolean>() }
    var localSelectedFileId by rememberSaveable(selectedPdfFileId) { mutableStateOf(selectedPdfFileId) }

    val activeFile = remember(pdfFiles, localSelectedFileId, selectedPdfFileId) {
        val targetId = localSelectedFileId ?: selectedPdfFileId
        pdfFiles.firstOrNull { it.id == targetId } ?: pdfFiles.firstOrNull()
    }
    // STRICT PER-FILE ISOLATION: NEVER fall back to another document's map, topics, or explanations!
    val activeMap: KnowledgeMapEntity? = remember(state.knowledgeMaps, activeFile?.id) {
        state.knowledgeMapForDocument(activeFile?.id)
    }
    val activeCoverage: DocumentCoverageEntity? = remember(state.coverages, activeFile?.id) {
        state.coverageForDocument(activeFile?.id)
    }
    val activeDocExplanations = remember(state.cachedExplanations, activeFile?.id) {
        state.explanationsForDocument(activeFile?.id)
            .filter { it.workflowType != com.example.domain.intelligence.DocumentSummaryEngine.WORKFLOW_DOCUMENT_SUMMARY }
    }
    val activeDocumentSummary = remember(state.cachedExplanations, activeFile?.id) {
        state.documentSummaryForDocument(activeFile?.id)
    }
    val activeTopics = remember(state.knowledgeTopics, state.knowledgeMaps, activeFile?.id, searchQuery) {
        val scoped = state.topicsForDocument(activeFile?.id)
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) scoped
        else scoped.filter { t ->
            t.title.lowercase().contains(q) ||
                t.summary.lowercase().contains(q) ||
                t.definitionsJson.lowercase().contains(q) ||
                t.terminologyJson.lowercase().contains(q) ||
                t.equationsJson.lowercase().contains(q) ||
                t.pageNumbersJson.contains(q)
        }
    }

    val childrenByParent = remember(activeTopics) {
        activeTopics.groupBy { it.parentTopicId }
    }
    val rootTopics = remember(activeTopics, searchQuery) {
        if (searchQuery.isNotBlank()) activeTopics
        else activeTopics.filter { it.level == 0 || it.parentTopicId.isBlank() }
    }
    val allFileBatchTopics = remember(state.knowledgeTopics, state.knowledgeMaps, activeFile?.id) {
        val scoped = state.topicsForDocument(activeFile?.id)
        val roots = scoped.filter { it.level == 0 || it.parentTopicId.isBlank() }
        (if (roots.isNotEmpty()) roots else scoped).sortedBy { it.orderIndex }
    }
    val unexplainedBatchTopicCount = remember(allFileBatchTopics, activeDocExplanations, activeFile?.id) {
        val docId = activeFile?.id ?: return@remember 0
        allFileBatchTopics.count { topic ->
            state.savedExplanationForTopic(docId, topic.topicId, topic.title) == null
        }
    }

    val mapListState = rememberLazyListState()
    val kbRestoreGuard = remember { com.example.data.local.ReadingPositionRestoreGuard() }
    val activeDocId = activeFile?.id
    val kbTargetKey = remember(subjectId, activeDocId) {
        com.example.data.local.KnowledgeBasePositionEntity.buildScopeKey(subjectId, activeDocId)
    }
    val savedKbPos = kbPositionsByScope[kbTargetKey]
    val latestOnSaveKbPosition by androidx.compose.runtime.rememberUpdatedState(onSaveKbPosition)
    val latestOnFlushKbPosition by androidx.compose.runtime.rememberUpdatedState(onFlushKbPosition)
    val latestSavedKbPos by androidx.compose.runtime.rememberUpdatedState(savedKbPos)

    // Safe guarded restoration of Knowledge Base scroll & logical page (waits for items to be ready)
    LaunchedEffect(kbTargetKey, rootTopics.size > 0, savedKbPos?.firstVisibleItemIndex) {
        val gen = kbRestoreGuard.beginRestore(kbTargetKey)
        val target = latestSavedKbPos
        if (target != null && (target.firstVisibleItemIndex > 0 || target.firstVisibleItemScrollOffset > 0)) {
            // Wait up to a few frames for LazyColumn layout items to populate
            var attempts = 0
            while (attempts < 10 && mapListState.layoutInfo.totalItemsCount <= target.firstVisibleItemIndex) {
                delay(24L)
                attempts++
            }
            if (!kbRestoreGuard.isGenerationCurrent(kbTargetKey, gen)) return@LaunchedEffect
            val totalItems = mapListState.layoutInfo.totalItemsCount.coerceAtLeast(1)
            val clamped = com.example.data.local.ReadingPositionValidator.clampKbPosition(target, totalItems)
            mapListState.scrollToItem(clamped.firstVisibleItemIndex, clamped.firstVisibleItemScrollOffset)
        } else if (target == null) {
            if (!kbRestoreGuard.isGenerationCurrent(kbTargetKey, gen)) return@LaunchedEffect
            mapListState.scrollToItem(0, 0)
        }
        kbRestoreGuard.markRestoreCompleted(kbTargetKey, gen)
    }

    // Debounced auto-save during KB list scrolling (blocked while restore is in flight)
    LaunchedEffect(kbTargetKey, activeDocId) {
        snapshotFlow {
            Triple(
                mapListState.firstVisibleItemIndex,
                mapListState.firstVisibleItemScrollOffset,
                mapListState.layoutInfo.totalItemsCount
            )
        }
            .distinctUntilChanged()
            .collect { (firstIdx, firstOffset, totalItems) ->
                if (totalItems > 0 && kbRestoreGuard.canPersistUpdate(kbTargetKey)) {
                    val logicalPage = com.example.data.local.ReadingPositionValidator.computeKbLogicalPage(firstIdx)
                    latestOnSaveKbPosition(activeDocId, logicalPage, firstIdx, firstOffset, false)
                }
            }
    }

    // Immediate flush when leaving KB screen or switching to another file's KB
    androidx.compose.runtime.DisposableEffect(kbTargetKey, activeDocId) {
        onDispose {
            if (kbRestoreGuard.canPersistUpdate(kbTargetKey, postRestoreSettleMs = 0L)) {
                val idx = mapListState.firstVisibleItemIndex
                val off = mapListState.firstVisibleItemScrollOffset
                val logicalPage = com.example.data.local.ReadingPositionValidator.computeKbLogicalPage(idx)
                latestOnSaveKbPosition(activeDocId, logicalPage, idx, off, true)
                latestOnFlushKbPosition()
            }
        }
    }

    val lastOpenedExplanation = remember(savedKbPos?.lastOpenedExplanationId, activeDocExplanations, activeDocumentSummary) {
        val expId = savedKbPos?.lastOpenedExplanationId?.takeIf { it.isNotBlank() } ?: return@remember null
        activeDocExplanations.firstOrNull { it.explanationId == expId }
            ?: activeDocumentSummary?.takeIf { it.explanationId == expId }
    }

    LazyColumn(
        state = mapListState,
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier
            .fillMaxSize()
            .testTag("kb_map_lazy_column")
    ) {
        if (lastOpenedExplanation != null) {
            item(key = "kb_resume_last_topic_banner") {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.35f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenCachedExplanation(lastOpenedExplanation.explanationId) }
                        .testTag("kb_resume_last_topic_card")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            Icons.Rounded.Bookmark,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(20.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (isAr) "متابعة آخر موضوع مفتوح" else "Resume Last Opened Topic",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.secondary
                            )
                            Text(
                                text = lastOpenedExplanation.title,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Icon(
                            Icons.AutoMirrored.Rounded.ArrowForward,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
        // 0. Compact Single-Line File Knowledge Base Switcher (when 2+ files exist in this subject)
        if (pdfFiles.size > 1 && activeFile != null) {
            item(key = "per_file_kb_switcher") {
                Box(modifier = Modifier.fillMaxWidth()) {
                    val activeExplainedCount = state.explanationsForDocument(activeFile.id).size
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = studioHairlineBorder(0.6f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .clickable { showKbFilePickerMenu = true }
                            .testTag("per_file_kb_switcher_row")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                Icons.Rounded.PictureAsPdf,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(17.dp)
                            )
                            Text(
                                text = activeFile.displayName,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            if (activeExplainedCount > 0) {
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = MaterialTheme.colorScheme.secondaryContainer
                                ) {
                                    Text(
                                        text = if (isAr) "$activeExplainedCount شرح" else "$activeExplainedCount saved",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            Text(
                                text = "${pdfFiles.indexOf(activeFile).coerceAtLeast(0) + 1}/${pdfFiles.size}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Icon(
                                Icons.Rounded.KeyboardArrowDown,
                                contentDescription = if (isAr) "اختيار ملف آخر" else "Switch file",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    DropdownMenu(
                        expanded = showKbFilePickerMenu,
                        onDismissRequest = { showKbFilePickerMenu = false }
                    ) {
                        pdfFiles.forEach { file ->
                            val isSelected = file.id == activeFile.id
                            val explainedCount = state.explanationsForDocument(file.id).size
                            DropdownMenuItem(
                                text = {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = file.displayName,
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        if (explainedCount > 0) {
                                            Text(
                                                text = "($explainedCount)",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.secondary
                                            )
                                        }
                                    }
                                },
                                leadingIcon = {
                                    Icon(
                                        if (isSelected) Icons.Rounded.CheckCircle else Icons.Rounded.Description,
                                        contentDescription = null,
                                        tint = if (isSelected) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(17.dp)
                                    )
                                },
                                trailingIcon = if (isSelected) {
                                    {
                                        Icon(
                                            Icons.Rounded.Check,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                } else null,
                                onClick = {
                                    localSelectedFileId = file.id
                                    onSelectPdfFile?.invoke(file.id)
                                    showKbFilePickerMenu = false
                                },
                                modifier = Modifier.testTag("kb_file_chip_${file.id}")
                            )
                        }
                    }
                }
            }
        }

        // 1. Indexing Control & Resumable Progress Card
        item {
            KnowledgeMapHeaderCard(
                activeFile = activeFile,
                activeMap = activeMap,
                activeCoverage = activeCoverage,
                state = state,
                isAr = isAr,
                hasFiles = hasFiles,
                onBuildOrResumeMap = onBuildOrResumeMap,
                onCancelIndexing = onCancelIndexing
            )
        }

        // Indexing or Teaching Error (including persisted map.lastError so errors are NEVER hidden!)
        val errMsg = state.indexingError
            ?: state.teachingError
            ?: activeMap?.lastError?.takeIf { it.isNotBlank() && !state.isIndexing }
        if (!errMsg.isNullOrBlank()) {
            item {
                AiActionableErrorCard(
                    message = errMsg,
                    language = language,
                    onOpenAiEngineClick = onOpenAiEngineClick,
                    onRetry = if (hasFiles && !state.isIndexing) {
                        { onBuildOrResumeMap(activeFile?.id, false) }
                    } else null
                )
            }
        }

        // Active Teaching Progress Banner with instant Cancel button
        if (state.isTeachingTopic) {
            item {
                val prog = state.teachingProgress
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.5.dp)
                            Text(
                                text = prog?.statusLabel ?: if (isAr) "جارٍ تجميع كل المعرفة وتوليد الشرح العميق..." else "Assembling full-document knowledge & generating deep teaching...",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedButton(
                                onClick = onCancelTeaching,
                                shape = RoundedCornerShape(16.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                modifier = Modifier.testTag("cancel_deep_teaching_button")
                            ) {
                                Icon(Icons.Rounded.Stop, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = if (isAr) "إيقاف" else "Cancel",
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                        }
                        if (prog != null && prog.totalSections > 1) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                LinearProgressIndicator(
                                    progress = { (prog.currentSection.toFloat() / prog.totalSections.coerceAtLeast(1)).coerceIn(0f, 1f) },
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = "${prog.currentSection}/${prog.totalSections}",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                            }
                        }
                    }
                }
            }
        }

        // 2. Compact Search + Quick Study Action Row
        if (hasFiles) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = {
                            Text(
                                if (isAr) "ابحث في الخريطة أو اكتب موضوعاً..."
                                else "Search map or enter a topic...",
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                        trailingIcon = {
                            if (searchQuery.isNotEmpty()) {
                                IconButton(onClick = { searchQuery = "" }) {
                                    Icon(
                                        Icons.Rounded.Clear,
                                        contentDescription = if (isAr) "مسح البحث" else "Clear search",
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("knowledge_map_search_input")
                    )

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (searchQuery.trim().length >= 2) {
                            Button(
                                onClick = {
                                    onTeachTopic(searchQuery.trim(), null, activeFile?.id, false)
                                },
                                enabled = !state.isTeachingTopic,
                                shape = RoundedCornerShape(16.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                modifier = Modifier.testTag("teach_searched_topic_button")
                            ) {
                                Icon(Icons.Rounded.School, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(5.dp))
                                Text(
                                    text = if (isAr) "شرح: ${searchQuery.trim().take(20)}"
                                    else "Explain: ${searchQuery.trim().take(20)}",
                                    style = MaterialTheme.typography.labelMedium
                                )
                            }
                        }
                        if (activeFile != null && allFileBatchTopics.isNotEmpty()) {
                            val totalTopicsCount = allFileBatchTopics.size
                            val alreadyExplainedCount = (totalTopicsCount - unexplainedBatchTopicCount).coerceAtLeast(0)
                            if (unexplainedBatchTopicCount > 0) {
                                FilledTonalButton(
                                    onClick = { onTeachAllFileTopics(activeFile.id, false) },
                                    enabled = !state.isTeachingTopic && !state.isIndexing,
                                    shape = RoundedCornerShape(16.dp),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                    modifier = Modifier.testTag("teach_all_file_topics_button")
                                ) {
                                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(5.dp))
                                    Text(
                                        text = if (isAr) {
                                            if (alreadyExplainedCount == 0) "شرح كل المواضيع ($totalTopicsCount)"
                                            else "إكمال الشرح ($unexplainedBatchTopicCount/$totalTopicsCount)"
                                        } else {
                                            if (alreadyExplainedCount == 0) "Explain All ($totalTopicsCount)"
                                            else "Explain Rest ($unexplainedBatchTopicCount/$totalTopicsCount)"
                                        },
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                }
                            } else {
                                OutlinedButton(
                                    onClick = { onTeachAllFileTopics(activeFile.id, true) },
                                    enabled = !state.isTeachingTopic && !state.isIndexing,
                                    shape = RoundedCornerShape(16.dp),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                    modifier = Modifier.testTag("reexplain_all_file_topics_button")
                                ) {
                                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(5.dp))
                                    Text(
                                        text = if (isAr) "إعادة الشرح ($totalTopicsCount)" else "Re-explain ($totalTopicsCount)",
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                }
                            }
                        }
                        if (activeFile != null) {
                            FilledTonalButton(
                                onClick = { onExplainCurrentPage(currentPageNumber, activeFile.id) },
                                enabled = !state.isTeachingTopic,
                                shape = RoundedCornerShape(16.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                modifier = Modifier.testTag("explain_current_page_workflow_a_button")
                            ) {
                                Icon(Icons.Rounded.Description, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(5.dp))
                                Text(
                                    text = if (isAr) "شرح ص $currentPageNumber" else "Explain p.$currentPageNumber",
                                    style = MaterialTheme.typography.labelMedium
                                )
                            }
                        }
                    }
                }
            }
        }

        // 3. Quick Resume Banner (scoped STRICTLY to the active file's saved explanations)
        val latestResumablePair = activeDocExplanations
            .mapNotNull { exp ->
                state.learningProgressByExplanationId[exp.explanationId]?.let { prog -> exp to prog }
            }
            .maxByOrNull { it.second.updatedAtMillis }
        if (latestResumablePair != null) {
            item(key = "knowledge_map_latest_resume") {
                DeepTopicResumeBanner(
                    progress = latestResumablePair.second,
                    language = language,
                    onResumeClick = { onOpenCachedExplanation(latestResumablePair.first.explanationId) }
                )
            }
        }

        // 4. Collapsible Cached Deep Explanations for THIS FILE ONLY
        if (activeDocExplanations.isNotEmpty()) {
            item {
                val isExpandedNow = savedExplanationsExpanded || activeDocExplanations.size <= 3
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = studioHairlineBorder(0.55f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .clickable(enabled = activeDocExplanations.size > 3) {
                                savedExplanationsExpanded = !savedExplanationsExpanded
                            }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                Icons.Rounded.History,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(17.dp)
                            )
                            Text(
                                text = if (isAr) "الشروحات المحفوظة (${activeDocExplanations.size})"
                                else "Saved Explanations (${activeDocExplanations.size})",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.weight(1f)
                            )
                            if (activeDocExplanations.size > 3) {
                                Icon(
                                    imageVector = if (isExpandedNow) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                    contentDescription = if (isAr) "إظهار أو إخفاء الشروحات" else "Toggle saved explanations",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                    AnimatedVisibility(visible = isExpandedNow) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            val displayedExplanations = if (showAllSavedExplanations || activeDocExplanations.size <= 10) {
                                activeDocExplanations
                            } else {
                                activeDocExplanations.take(10)
                            }
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                displayedExplanations.forEach { exp ->
                                    val hasStopPoint = state.learningProgressByExplanationId.containsKey(exp.explanationId)
                                    val versionTag = if (exp.totalVersions > 1) " • v${exp.versionNumber}" else ""
                                    FilterChip(
                                        selected = state.activeExplanation?.explanationId == exp.explanationId,
                                        onClick = { onOpenCachedExplanation(exp.explanationId) },
                                        label = {
                                            Text(
                                                text = "${exp.title.take(26)}$versionTag",
                                                style = MaterialTheme.typography.labelSmall,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        },
                                        leadingIcon = {
                                            Icon(
                                                if (hasStopPoint) Icons.Rounded.Bookmark
                                                else if (exp.workflowType == "PAGE") Icons.Rounded.Description
                                                else Icons.Rounded.CheckCircle,
                                                contentDescription = null,
                                                modifier = Modifier.size(15.dp)
                                            )
                                        },
                                        modifier = Modifier.testTag("cached_explanation_chip_${exp.explanationId}")
                                    )
                                }
                            }
                            if (activeDocExplanations.size > 10) {
                                TextButton(
                                    onClick = { showAllSavedExplanations = !showAllSavedExplanations },
                                    modifier = Modifier.testTag("toggle_all_saved_explanations_button")
                                ) {
                                    Text(
                                        if (showAllSavedExplanations) {
                                            if (isAr) "عرض أقل" else "Show less"
                                        } else {
                                            if (isAr) "عرض جميع الشروحات (${activeDocExplanations.size})"
                                            else "Show all explanations (${activeDocExplanations.size})"
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // 4. Document Overview if available
        if (activeMap != null && activeMap.overview.isNotBlank()) {
            item {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = if (isAr) "نظرة شاملة على بنية المستند" else "Document Structural Overview",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold
                        )
                        BilingualEducationalText(
                            rawText = activeMap.overview,
                            language = language,
                            bodyStyle = MaterialTheme.typography.bodyMedium,
                            pdfFiles = pdfFiles,
                            onNavigateToSourceAnchor = { anchor ->
                                onJumpToPage(activeMap.documentId, anchor.pageNumber)
                            }
                        )
                    }
                }
            }
        }

        // 4.5 Compact Independent Whole-Document Summary ("ملخص الملف")
        if (activeFile != null) {
            item(key = "independent_document_summary_card_${activeFile.id}") {
                val summaryPages = remember(activeDocumentSummary?.sourcePageNumbersJson) {
                    activeDocumentSummary?.let { decodeJsonInts(it.sourcePageNumbersJson) }.orEmpty()
                }
                Surface(
                    onClick = {
                        if (activeDocumentSummary != null) {
                            onOpenCachedExplanation(activeDocumentSummary.explanationId)
                        } else if (!state.isTeachingTopic && !state.isIndexing) {
                            onGenerateOrOpenDocumentSummary(activeFile.id, false, "")
                        }
                    },
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(
                        width = 0.85.dp,
                        color = if (activeDocumentSummary != null) {
                            MaterialTheme.colorScheme.tertiary.copy(alpha = 0.5f)
                        } else {
                            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)
                        }
                    ),
                    color = if (activeDocumentSummary != null) {
                        MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.30f)
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerLow
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("document_summary_entry_card")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Surface(
                            color = MaterialTheme.colorScheme.tertiaryContainer,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.size(34.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.MenuBook,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(1.dp)
                        ) {
                            Text(
                                text = if (isAr) "ملخص الملف للامتحان" else "Exam Study Summary",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (activeDocumentSummary != null) {
                                    val count = summaryPages.size.takeIf { it > 0 } ?: activeFile.pageCount
                                    if (isAr) "جاهز ($count ص • v${activeDocumentSummary.versionNumber})"
                                    else "Ready (${count}p • v${activeDocumentSummary.versionNumber})"
                                } else {
                                    if (isAr) "الأولويات، المقارنات والأسئلة المتوقعة"
                                    else "Priorities, comparisons & exam Q&A"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (activeDocumentSummary != null) {
                            IconButton(
                                onClick = { onGenerateOrOpenDocumentSummary(activeFile.id, true, "") },
                                enabled = !state.isTeachingTopic && !state.isIndexing,
                                modifier = Modifier.testTag("refresh_document_summary_button")
                            ) {
                                Icon(
                                    Icons.Rounded.Refresh,
                                    contentDescription = if (isAr) "تحديث ملخص الملف" else "Refresh Document Summary",
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            FilledTonalButton(
                                onClick = { onOpenCachedExplanation(activeDocumentSummary.explanationId) },
                                shape = RoundedCornerShape(16.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                modifier = Modifier.testTag("open_document_summary_button")
                            ) {
                                Text(
                                    text = if (isAr) "فتح" else "Open",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        } else {
                            FilledTonalButton(
                                onClick = { onGenerateOrOpenDocumentSummary(activeFile.id, false, "") },
                                enabled = !state.isTeachingTopic && !state.isIndexing,
                                shape = RoundedCornerShape(16.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                modifier = Modifier.testTag("generate_document_summary_button")
                            ) {
                                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = if (isAr) "إنشاء" else "Create",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }
        }

        // 5. Hierarchical Knowledge Map Tree
        if (rootTopics.isEmpty() && !state.isIndexing) {
            item {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(18.dp),
                    border = studioHairlineBorder(),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(22.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            Icons.Rounded.AccountTree,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(42.dp)
                        )
                        Text(
                            text = if (searchQuery.isNotBlank()) {
                                if (isAr) "لا توجد مواضيع مطابقة للبحث في الخريطة. يمكنك الضغط على «شرح عميق» للبحث في كامل المستند."
                                else "No matching topics in the map yet. Tap 'Teach Deeply' above to assemble blocks across the entire document."
                            } else {
                                if (isAr) "اضغط «بناء خريطة المعرفة الكاملة» لفهرسة كامل صفحات الـ PDF على دفعات قابلة للاستئناف وبناء شجرة المفاهيم والمعادلات والجداول."
                                else "Tap 'Build Full Knowledge Map' to index every page of your PDF in resumable batches into a persistent topic, equation, table, and concept tree."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            items(rootTopics, key = { it.topicId }) { root ->
                val isExpanded = expandedTopicIds[root.topicId] ?: (searchQuery.isNotBlank())
                val subtopics = childrenByParent[root.topicId].orEmpty()
                KnowledgeTopicNodeCard(
                    topic = root,
                    subtopics = subtopics,
                    childrenByParent = childrenByParent,
                    isExpanded = isExpanded,
                    isAr = isAr,
                    isTeaching = state.isTeachingTopic,
                    resolveSavedExplanation = { t ->
                        state.savedExplanationForTopic(t.documentId, t.topicId, t.title)
                    },
                    onToggleExpand = { expandedTopicIds[root.topicId] = !isExpanded },
                    onTeachTopic = { t -> onTeachTopic(t.title, t.topicId, t.documentId, false) },
                    onOpenSavedExplanation = onOpenCachedExplanation,
                    onJumpToPage = { page -> onJumpToPage(root.documentId, page) }
                )
            }
        }
    }
}

@Composable
private fun KnowledgeMapHeaderCard(
    activeFile: PdfFileEntity?,
    activeMap: KnowledgeMapEntity?,
    activeCoverage: DocumentCoverageEntity?,
    state: DocumentIntelligenceUiState,
    isAr: Boolean,
    hasFiles: Boolean,
    onBuildOrResumeMap: (pdfFileId: String?, forceRebuild: Boolean) -> Unit,
    onCancelIndexing: () -> Unit
) {
    val status = activeMap?.status ?: "PENDING"
    val pendingOcr = (activeCoverage?.ocrPendingPages ?: 0) + (activeCoverage?.failedPages ?: 0)
    val extractedPages = activeCoverage?.extractedPages ?: 0
    val totalPages = activeCoverage?.totalPages?.takeIf { it > 0 } ?: (activeFile?.pageCount ?: 0)
    val canResume = status == "PARTIAL" || status == "FAILED" || pendingOcr > 0 ||
        (activeMap != null && activeMap.completedBatches < activeMap.totalBatches && activeMap.totalBatches > 0)

    Card(
        shape = RoundedCornerShape(18.dp),
        border = studioHairlineBorder(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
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
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = if (isAr) "خريطة المعرفة الكاملة" else "Full Document Knowledge Map",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = activeFile?.displayName ?: if (isAr) "لا يوجد ملف محدد" else "No document selected",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (activeMap != null || pendingOcr > 0) {
                    val statusColor = when {
                        status == "COMPLETED" && pendingOcr == 0 -> MaterialTheme.colorScheme.primary
                        status == "IN_PROGRESS" || state.isIndexing -> MaterialTheme.colorScheme.secondary
                        status == "PARTIAL" || pendingOcr > 0 -> MaterialTheme.colorScheme.tertiary
                        else -> MaterialTheme.colorScheme.error
                    }
                    val badgeLabel = when {
                        state.isIndexing || status == "IN_PROGRESS" ->
                            if (isAr) "جارٍ الفهرسة..." else "Indexing..."
                        status == "COMPLETED" && pendingOcr == 0 ->
                            if (isAr) "مفهرس (${activeMap?.totalTopics ?: 0})" else "Indexed (${activeMap?.totalTopics ?: 0})"
                        pendingOcr > 0 && totalPages > 0 ->
                            if (isAr) "مقروء $extractedPages/$totalPages • OCR ($pendingOcr)"
                            else "Read $extractedPages/$totalPages • $pendingOcr OCR"
                        status == "PARTIAL" && (activeMap?.totalBatches ?: 0) > 0 ->
                            if (isAr) "جزئي ${activeMap!!.completedBatches}/${activeMap.totalBatches}"
                            else "Partial ${activeMap!!.completedBatches}/${activeMap.totalBatches}"
                        status == "PARTIAL" ->
                            if (isAr) "بانتظار OCR" else "Awaiting OCR"
                        status == "FAILED" ->
                            if (isAr) "متوقف (قابل للاستئناف)" else "Paused (Resumable)"
                        else ->
                            if (isAr) "بانتظار الفهرسة" else "Pending"
                    }
                    Surface(
                        color = statusColor.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text(
                            text = badgeLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = statusColor,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            if (!state.isIndexing && pendingOcr > 0 && totalPages > 0) {
                Surface(
                    color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.35f),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = if (isAr)
                            "تمت قراءة $extractedPages من $totalPages صفحة — يتبقى $pendingOcr صفحة مصوّرة. اضغط «استئناف OCR والفهرسة» لقراءتها وفهرستها تلقائياً على دفعات."
                        else
                            "$extractedPages of $totalPages pages extracted — $pendingOcr scanned pages remain. Tap 'Resume OCR & Indexing' to read and index them in resumable waves.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                    )
                }
            }

            if (state.isIndexing) {
                val prog = state.indexingProgress
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = prog?.phaseLabel ?: if (isAr) "جارٍ تحليل دفعات المستند..." else "Analyzing document batches...",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.weight(1f)
                        )
                        if (prog != null && prog.totalBatches > 0) {
                            Text(
                                text = "${prog.currentBatch}/${prog.totalBatches}",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    LinearProgressIndicator(
                        progress = { prog?.fraction?.coerceIn(0.05f, 1f) ?: 0.15f },
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedButton(
                        onClick = onCancelIndexing,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.testTag("cancel_knowledge_map_indexing_button")
                    ) {
                        Icon(Icons.Rounded.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (isAr) "إيقاف مؤقت (حفظ التقدم)" else "Pause (Save Progress)")
                    }
                }
            } else {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(
                        onClick = { onBuildOrResumeMap(activeFile?.id, false) },
                        enabled = hasFiles,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.testTag("build_full_knowledge_map_button")
                    ) {
                        Icon(
                            if (pendingOcr > 0) Icons.Rounded.DocumentScanner
                            else if (canResume) Icons.Rounded.PlayArrow
                            else Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            when {
                                pendingOcr > 0 -> if (isAr) "استئناف OCR والفهرسة" else "Resume OCR & Indexing"
                                canResume -> if (isAr) "استئناف الفهرسة" else "Resume Indexing"
                                activeMap == null -> if (isAr) "بناء خريطة المعرفة الكاملة" else "Build Full Knowledge Map"
                                else -> if (isAr) "تحديث الخريطة" else "Verify / Update Map"
                            }
                        )
                    }
                    if (activeMap != null) {
                        OutlinedButton(
                            onClick = { onBuildOrResumeMap(activeFile?.id, true) },
                            enabled = hasFiles,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.testTag("rebuild_full_knowledge_map_button")
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(if (isAr) "إعادة بناء" else "Rebuild")
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun KnowledgeTopicNodeCard(
    topic: KnowledgeTopicEntity,
    subtopics: List<KnowledgeTopicEntity>,
    childrenByParent: Map<String, List<KnowledgeTopicEntity>>,
    isExpanded: Boolean,
    isAr: Boolean,
    isTeaching: Boolean,
    resolveSavedExplanation: (KnowledgeTopicEntity) -> TopicExplanationEntity?,
    onToggleExpand: () -> Unit,
    onTeachTopic: (KnowledgeTopicEntity) -> Unit,
    onOpenSavedExplanation: (String) -> Unit,
    onJumpToPage: (Int) -> Unit
) {
    val savedExplanation = resolveSavedExplanation(topic)
    val pages = remember(topic.pageNumbersJson) { decodeJsonInts(topic.pageNumbersJson) }
    val definitions = remember(topic.definitionsJson) { decodeJsonStrings(topic.definitionsJson) }
    val terminology = remember(topic.terminologyJson) { decodeJsonStrings(topic.terminologyJson) }
    val mechanisms = remember(topic.mechanismsJson) { decodeJsonStrings(topic.mechanismsJson) }
    val equations = remember(topic.equationsJson) { decodeJsonStrings(topic.equationsJson) }
    val tables = remember(topic.tablesJson) { decodeJsonStrings(topic.tablesJson) }
    val figures = remember(topic.figuresJson) { decodeJsonStrings(topic.figuresJson) }
    val clinicalApps = remember(topic.clinicalAppsJson) { decodeJsonStrings(topic.clinicalAppsJson) }
    val crossRefs = remember(topic.crossReferencesJson) { decodeJsonStrings(topic.crossReferencesJson) }

    Card(
        shape = RoundedCornerShape(16.dp),
        border = studioHairlineBorder(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("knowledge_topic_card_${topic.topicId}")
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggleExpand),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    if (isExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = if (isAr) "توسيع أو طي الموضوع" else "Expand or collapse topic",
                    tint = MaterialTheme.colorScheme.primary
                )
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    val lang = if (isAr) AppLanguage.AR else AppLanguage.EN
                    BilingualInlineText(
                        rawText = topic.title,
                        language = lang,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    if (topic.summary.isNotBlank()) {
                        BilingualInlineText(
                            rawText = topic.summary,
                            language = lang,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = if (isExpanded) 8 else 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (savedExplanation != null) {
                    val versionSuffix = if (savedExplanation.totalVersions > 1) " • v${savedExplanation.versionNumber}" else ""
                    Button(
                        onClick = { onOpenSavedExplanation(savedExplanation.explanationId) },
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        modifier = Modifier.testTag("explained_topic_button_${topic.topicId}")
                    ) {
                        Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = if (isAr) "تم شرحه$versionSuffix" else "Explained$versionSuffix",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                } else {
                    FilledTonalButton(
                        onClick = { onTeachTopic(topic) },
                        enabled = !isTeaching,
                        shape = RoundedCornerShape(16.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        modifier = Modifier.testTag("teach_topic_button_${topic.topicId}")
                    ) {
                        Icon(Icons.Rounded.School, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = if (isAr) "شرح عميق" else "Deep Explain",
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }
            }

            // Clickable page reference chips + academic artifact counts
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                pages.take(10).forEach { p ->
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier
                            .clickable { onJumpToPage(p) }
                            .testTag("topic_page_chip_${topic.topicId}_$p")
                    ) {
                        Text(
                            text = if (isAr) "ص $p" else "p.$p",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
                if (pages.size > 10) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            text = "+${pages.size - 10}",
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)
                        )
                    }
                }
                if (equations.isNotEmpty()) {
                    MiniBadge(Icons.Rounded.Functions, "${equations.size}", MaterialTheme.colorScheme.tertiary)
                }
                if (tables.isNotEmpty()) {
                    MiniBadge(Icons.Rounded.TableChart, "${tables.size}", MaterialTheme.colorScheme.secondary)
                }
                if (figures.isNotEmpty()) {
                    MiniBadge(Icons.Rounded.Image, "${figures.size}", MaterialTheme.colorScheme.primary)
                }
                if (subtopics.isNotEmpty()) {
                    MiniBadge(Icons.Rounded.AccountTree, "${subtopics.size}", MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            AnimatedVisibility(visible = isExpanded) {
                val lang = if (isAr) AppLanguage.AR else AppLanguage.EN
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(top = 4.dp)
                ) {
                    HorizontalDivider()
                    if (definitions.isNotEmpty()) {
                        DetailBulletGroup(
                            title = if (isAr) "التعريفات الدقيقة" else "Key Definitions",
                            items = definitions,
                            language = lang
                        )
                    }
                    if (terminology.isNotEmpty()) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            terminology.take(12).forEach { term ->
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    shape = RoundedCornerShape(8.dp)
                                ) {
                                    BilingualInlineText(
                                        rawText = term,
                                        language = lang,
                                        style = MaterialTheme.typography.labelSmall,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }
                    }
                    if (mechanisms.isNotEmpty()) {
                        DetailBulletGroup(
                            title = if (isAr) "الآليات والمسارات" else "Mechanisms & Processes",
                            items = mechanisms,
                            language = lang
                        )
                    }
                    if (equations.isNotEmpty()) {
                        DetailBulletGroup(
                            title = if (isAr) "المعادلات والصيغ" else "Equations & Formulas",
                            items = equations,
                            language = lang
                        )
                    }
                    if (tables.isNotEmpty()) {
                        DetailBulletGroup(
                            title = if (isAr) "الجداول" else "Tables",
                            items = tables,
                            language = lang
                        )
                    }
                    if (figures.isNotEmpty()) {
                        DetailBulletGroup(
                            title = if (isAr) "الأشكال والرسوم" else "Figures & Diagrams",
                            items = figures,
                            language = lang
                        )
                    }
                    if (clinicalApps.isNotEmpty()) {
                        DetailBulletGroup(
                            title = if (isAr) "التطبيقات السريرية والعملية" else "Clinical & Practical Applications",
                            items = clinicalApps,
                            language = lang
                        )
                    }
                    if (crossRefs.isNotEmpty()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                Icons.Rounded.Hub,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = if (isAr) "روابط عبر الفصول:" else "Cross-Chapter Links:",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.secondary,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        crossRefs.take(6).forEach { ref ->
                            BilingualInlineText(
                                rawText = "• $ref",
                                language = lang,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    // Nested Subtopics & Concepts
                    if (subtopics.isNotEmpty()) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(start = 10.dp, top = 4.dp)
                        ) {
                            subtopics.forEach { sub ->
                                val subPages = remember(sub.pageNumbersJson) { decodeJsonInts(sub.pageNumbersJson) }
                                val concepts = childrenByParent[sub.topicId].orEmpty()
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(10.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            BilingualInlineText(
                                                rawText = sub.title,
                                                language = lang,
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier.weight(1f)
                                            )
                                            val subSaved = resolveSavedExplanation(sub)
                                            if (subSaved != null) {
                                                Button(
                                                    onClick = { onOpenSavedExplanation(subSaved.explanationId) },
                                                    shape = RoundedCornerShape(16.dp),
                                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                                    modifier = Modifier.testTag("explained_subtopic_button_${sub.topicId}")
                                                ) {
                                                    Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(14.dp))
                                                    Spacer(Modifier.width(4.dp))
                                                    Text(
                                                        if (isAr) "تم شرحه" else "Explained",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        fontWeight = FontWeight.Bold
                                                    )
                                                }
                                            } else {
                                                OutlinedButton(
                                                    onClick = { onTeachTopic(sub) },
                                                    enabled = !isTeaching,
                                                    shape = RoundedCornerShape(16.dp),
                                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                                    modifier = Modifier.testTag("teach_subtopic_button_${sub.topicId}")
                                                ) {
                                                    Text(
                                                        if (isAr) "شرح عميق" else "Explain",
                                                        style = MaterialTheme.typography.labelSmall
                                                    )
                                                }
                                            }
                                        }
                                        if (sub.summary.isNotBlank()) {
                                            BilingualInlineText(
                                                rawText = sub.summary,
                                                language = lang,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        if (subPages.isNotEmpty()) {
                                            FlowRow(
                                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                                verticalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                subPages.take(8).forEach { sp ->
                                                    Surface(
                                                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                                                        shape = RoundedCornerShape(6.dp),
                                                        modifier = Modifier.clickable { onJumpToPage(sp) }
                                                    ) {
                                                        Text(
                                                            text = if (isAr) "ص $sp" else "p.$sp",
                                                            style = MaterialTheme.typography.labelSmall,
                                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                        if (concepts.isNotEmpty()) {
                                            concepts.forEach { concept ->
                                                BilingualInlineText(
                                                    rawText = "↳ ${concept.title}",
                                                    language = lang,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier
                                                        .clickable { onTeachTopic(concept) }
                                                        .padding(top = 2.dp)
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
        }
    }
}

@Composable
private fun MiniBadge(icon: ImageVector, label: String, tint: Color) {
    Surface(
        color = tint.copy(alpha = 0.12f),
        shape = RoundedCornerShape(8.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(13.dp))
            Text(label, style = MaterialTheme.typography.labelSmall, color = tint, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun DetailBulletGroup(
    title: String,
    items: List<String>,
    language: AppLanguage = AppLanguage.AR
) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.Bold
        )
        items.take(8).forEach { entry ->
            BilingualInlineText(
                rawText = "• $entry",
                language = language,
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}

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
                            else "Upload a PDF to track truthful page, block, table, figure, and equation coverage.",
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
                                            if (isAr) "مكتمل 100%" else "Truly Complete"
                                        } else {
                                            if (isAr) "غير مكتمل (${cov.blockCoveragePercent}%)" else "Incomplete (${cov.blockCoveragePercent}%)"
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
                                label = if (isAr) "الصفحات المستخرجة" else "Extracted Pages",
                                value = "${cov.extractedPages} / ${cov.totalPages}"
                            )
                            CoverageMetricTile(
                                label = if (isAr) "بانتظار OCR" else "OCR Pending",
                                value = "${cov.ocrPendingPages}",
                                highlightWarning = cov.ocrPendingPages > 0
                            )
                            CoverageMetricTile(
                                label = if (isAr) "الكتل المفهرسة" else "Indexed Blocks",
                                value = "${cov.indexedBlocks} / ${cov.totalBlocks}"
                            )
                            CoverageMetricTile(
                                label = if (isAr) "كتل غير مفهرسة" else "Unprocessed Blocks",
                                value = "${cov.unprocessedBlocks}",
                                highlightWarning = cov.unprocessedBlocks > 0
                            )
                            CoverageMetricTile(
                                label = if (isAr) "الجداول" else "Tables",
                                value = "${cov.tablesProcessed}"
                            )
                            CoverageMetricTile(
                                label = if (isAr) "المعادلات" else "Equations",
                                value = "${cov.equationsProcessed}"
                            )
                            CoverageMetricTile(
                                label = if (isAr) "الأشكال" else "Figures",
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
                                        text = if (isAr) "تقرير الفجوات الشفاف:" else "Truthful Coverage Gaps:",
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
                                            if (isAr) "جارٍ تشغيل OCR..." else "Running OCR..."
                                        } else {
                                            if (isAr) "تشغيل OCR للصفحات المتبقية (${cov.ocrPendingPages})"
                                            else "Run Vision OCR (${cov.ocrPendingPages} pending)"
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
                                        else "Add Missing Pages Only ($preview)"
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
                                    Text(if (isAr) "استئناف فهرسة المستند" else "Resume Document Indexing")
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
    var showReexplainDialog by remember { mutableStateOf(false) }
    var reexplainCustomNote by remember { mutableStateOf("") }
    var selectedReexplainPreset by remember { mutableStateOf("") }
    val listState = rememberLazyListState()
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
    // Fixed items preceding readerItems: Header (0), [VersionStrip?], [ResumeBanner?], Progress+DuplicateBar, CoverageCard
    val bodyStartOffset = 3 + (if (hasVersionStrip) 1 else 0) + (if (hasResumeBanner) 1 else 0)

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
                    text = if (isAr) "إعادة الشرح (نسخة جديدة)" else "Re-explain (New Version)",
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = if (isAr) {
                            "سيتم إنشاء نسخة جديدة (${explanation.totalVersions + 1}) مع الاحتفاظ الكامل بجميع النسخ السابقة للرجوع إليها في أي وقت."
                        } else {
                            "This creates a new version (v${explanation.totalVersions + 1}) while safely preserving all previous versions in history."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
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
                                else "Optional note (e.g., focus on equations)..."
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
                    Text(if (isAr) "إعادة الشرح الآن" else "Re-explain Now")
                }
            },
            dismissButton = {
                TextButton(onClick = { showReexplainDialog = false }) {
                    Text(if (isAr) "إلغاء" else "Cancel")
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
                            contentDescription = if (isAr) "الخروج إلى قاعدة المعرفة" else "Back to Knowledge Base",
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (isAr) "قاعدة المعرفة" else "Knowledge Base",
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
                                text = if (isAr) "الموضوع $currentTopicPosition من $totalTopicsCount" else "Topic $currentTopicPosition of $totalTopicsCount",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1
                            )
                        }
                    }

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
                                contentDescription = if (isAr) "إعادة الشرح" else "Re-explain",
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
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .testTag("deep_topic_explanation_reader")
        ) {
        // 0. Header bar with full Title + Provider/Model/Version badge
        item(key = "deep_exp_header") {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    val isDocumentSummary = explanation.workflowType ==
                        com.example.domain.intelligence.DocumentSummaryEngine.WORKFLOW_DOCUMENT_SUMMARY
                    Text(
                        text = when {
                            isDocumentSummary -> if (isAr) {
                                "ملخص الملف الشامل • مستقل ومحفوظ"
                            } else {
                                "Comprehensive Document Summary • Independent & Saved"
                            }
                            explanation.workflowType == "PAGE" -> if (isAr) {
                                "شرح كامل للصفحة • محفوظ"
                            } else {
                                "Complete Page Teaching • Saved"
                            }
                            else -> if (isAr) {
                                "شرح أكاديمي عميق • محفوظ"
                            } else {
                                "Deep Topic Teaching • Saved"
                            }
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isDocumentSummary) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = explanation.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }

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
                            else "Version ${explanation.versionNumber} of ${explanation.totalVersions.coerceAtLeast(1)}",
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
                            text = if (isAr) "سجل النسخ السابقة (${versions.size})" else "Explanation Version History (${versions.size})",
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
        item(key = "deep_exp_progress_and_dup_bar") {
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
        item(key = "deep_exp_coverage_card") {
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
                                else "Verified Source Coverage: ${coveredBlocks.size}/${retrievedBlocks.size} blocks (${explanation.coveragePercent}%)",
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
                                        text = if (isAr) "ص $p" else "p.$p",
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
                            label = if (isAr) "A • حقائق من المستند" else "A • Document Facts",
                            color = MaterialTheme.colorScheme.primary
                        )
                        ProvenancePill(
                            label = if (isAr) "B • شرح أكاديمي" else "B • AI Explanation",
                            color = MaterialTheme.colorScheme.secondary
                        )
                        ProvenancePill(
                            label = if (isAr) "C • إثراء خارجي" else "C • External Knowledge",
                            color = MaterialTheme.colorScheme.tertiary
                        )
                    }

                    // Optional External Knowledge Toggle (for Workflow B)
                    if (explanation.workflowType == "TOPIC") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = if (isAr) "تضمين معلومات إضافية خارجية (C) بوضوح" else "Include clearly labeled External Knowledge (C)",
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
                            text = if (isAr) "جارٍ تحميل الشرح الجامعي العميق..." else "Loading deep university explanation...",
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
                        val finding = duplicateFindingsByBlockId[blk.blockId]
                        val isTempExpanded = temporarilyExpandedBlockIds[blk.blockId] == true

                        DeepTeachingContentBlockCard(
                            block = blk,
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
                                if (isAr) "ابدأ دراسة أول موضوع في الملف" else "Start First Extracted Topic"
                            } else {
                                if (isAr) "الموضوع التالي في الملف" else "Next Topic in This File"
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
                            enabled = !isRegenerating,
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
                                if (isAr) "انتهى ملخص الملف الشامل" else "End of Document Summary"
                            } else {
                                if (isAr) "وصلت إلى نهاية الشرح ومواضيع هذا الملف" else "You've reached the end of this file's topics"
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
                        Text(if (isAr) "العودة إلى قاعدة المعرفة" else "Return to Knowledge Base")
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
