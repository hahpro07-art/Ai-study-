package com.example.ui.components

import com.example.ui.components.KnowraMenuItem as DropdownMenuItem
import com.example.ui.components.KnowraMenu as DropdownMenu
import com.example.ui.components.KnowraAlert as AlertDialog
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Functions
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.AppLanguage
import com.example.data.local.DocumentCoverageEntity
import com.example.data.local.KnowledgeMapEntity
import com.example.data.local.KnowledgeTopicEntity
import com.example.data.local.PdfFileEntity
import com.example.data.local.TopicExplanationEntity
import com.example.data.local.TopicGrouping
import com.example.data.local.TopicRemoval
import com.example.ui.theme.studioHairlineBorder
import com.example.ui.viewmodel.DocumentIntelligenceUiState
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import org.json.JSONArray

internal fun decodeJsonStrings(raw: String): List<String> {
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

internal fun decodeJsonInts(raw: String): List<Int> {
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
    onGroupTopics: (TopicGrouping) -> Unit = {},
    onRemoveTopic: (TopicRemoval) -> Unit = {},
    onOpenCachedExplanation: (String) -> Unit,
    onJumpToPage: (documentId: String, pageNumber: Int) -> Unit,
    onOpenAiEngineClick: (() -> Unit)? = null,
    onSelectPdfFile: ((String) -> Unit)? = null,
    subjectId: String = "",
    showFilePicker: Boolean = true,
    kbPositionsByScope: Map<String, com.example.data.local.KnowledgeBasePositionEntity> = emptyMap(),
    onSaveKbPosition: (documentId: String?, listPageNumber: Int, firstVisibleItemIndex: Int, firstVisibleItemScrollOffset: Int, immediate: Boolean) -> Unit = { _, _, _, _, _ -> },
    onFlushKbPosition: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val isAr = language == AppLanguage.AR
    var searchQuery by rememberSaveable(selectedPdfFileId) { mutableStateOf("") }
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

    var grouping by remember(activeDocId) { mutableStateOf(false) }
    val canGroup = !state.isTeachingTopic && !state.isIndexing && allFileBatchTopics.size >= 2
    if (grouping && canGroup) {
        var name by remember { mutableStateOf("") }
        var picked by remember { mutableStateOf(emptySet<String>()) }
        val selected = allFileBatchTopics.filter { it.topicId in picked }
        val normalized = com.example.domain.rag.RagRetriever.normalizeForSearch(name.trim())
        val duplicate = normalized.isNotBlank() && state.topicsForDocument(activeDocId).any { it.normalizedTitle == normalized }
        AlertDialog(
            onDismissRequest = { grouping = false },
            title = { Text(if (isAr) "دمج المواضيع" else com.example.core.uiLabel("Group topics")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(if (isAr) "اختر موضوعين أو أكثر. ستبقى شروحاتها محفوظة، ويمكنك طلب شرح واحد للعنوان الجديد."
                         else "${com.example.core.uiLabel("Select at least two topics. Existing lessons stay available. Open the new title for a combined lesson")}.")
                    OutlinedTextField(
                        value = name, onValueChange = { name = it.take(120) }, singleLine = true,
                        label = { Text(if (isAr) "العنوان الجامع" else com.example.core.uiLabel("Group title")) }, isError = duplicate
                    )
                    if (duplicate) Text(if (isAr) "هذا العنوان مستخدم" else com.example.core.uiLabel("Title already in use"),
                        color = MaterialTheme.colorScheme.error)
                    LazyColumn(Modifier.heightIn(max = 300.dp)) {
                        items(allFileBatchTopics, key = { it.topicId }) { topic ->
                            val checked = topic.topicId in picked
                            Row(Modifier.fillMaxWidth().clickable {
                                picked = if (checked) picked - topic.topicId else picked + topic.topicId
                            }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                androidx.compose.material3.Checkbox(checked = checked, onCheckedChange = null)
                                Text(topic.title)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(enabled = selected.size >= 2 && normalized.isNotBlank() && !duplicate, onClick = {
                    grouping = false
                    searchQuery = ""
                    onGroupTopics(TopicGrouping(name.trim(), selected))
                }) { Text((if (isAr) "دمج" else com.example.core.uiLabel("Group")) + " (" + selected.size + ")") }
            },
            dismissButton = {
                TextButton(onClick = { grouping = false }) { Text(if (isAr) "إلغاء" else com.example.core.uiLabel("Cancel")) }
            }
        )
    }

    var pendingDelete by remember(subjectId, activeDocId) { mutableStateOf<TopicRemoval?>(null) }
    pendingDelete?.let { request ->
        val indexed = request.topic
        val canDelete = !state.isTeachingTopic && !state.isIndexing &&
            (indexed == null || indexed in activeTopics) &&
            (request.lesson == null || request.lesson in activeDocExplanations)
        val action = if (indexed != null) {
            if (isAr) "حذف الموضوع" else com.example.core.uiLabel("Delete topic")
        } else if (isAr) "حذف الشرح" else com.example.core.uiLabel("Delete explanation")
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text(action) },
            text = {
                val title = indexed?.title ?: request.lesson?.title.orEmpty()
                Text(when {
                    indexed != null && isAr -> "سيُحذف «$title» من الفهرس مع شروحاته ونسخها وتقدّمها. ستبقى المواضيع الفرعية في المستوى الأعلى. لن يتأثر الملف أو ملخّصه."
                    indexed != null -> "Remove “$title” from the index with its explanations, versions and progress? Subtopics move up one level. The file and summary stay intact."
                    isAr -> "سيُحذف شرح «$title» وكل نسخه وتقدّم دراسته. سيبقى الموضوع في الفهرس ويمكنك شرحه مجددًا."
                    else -> "Delete the explanation for “$title”, its versions and progress? The topic stays in the index."
                })
            },
            confirmButton = {
                TextButton(enabled = canDelete, onClick = {
                    pendingDelete = null
                    onRemoveTopic(request)
                }, modifier = Modifier.testTag("confirm_delete_saved_topic")) {
                    Text(action, color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text(if (isAr) "إلغاء" else com.example.core.uiLabel("Cancel")) }
            }
        )
    }
    var toolsOpen by rememberSaveable(activeDocId) { mutableStateOf(false) }
    val showTools = toolsOpen || state.isIndexing || allFileBatchTopics.isEmpty()
    LazyColumn(
        state = mapListState,
        contentPadding = PaddingValues(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier
            .fillMaxSize()
            .testTag("kb_map_lazy_column")
    ) {
        // 0. Compact Single-Line File Knowledge Base Switcher (when 2+ files exist in this subject)
        if (showFilePicker && pdfFiles.size > 1 && activeFile != null) {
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
                                        text = if (isAr) "$activeExplainedCount شرح" else "$activeExplainedCount ${com.example.core.uiLabel("saved")}",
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
                                contentDescription = if (isAr) "اختيار ملف آخر" else com.example.core.uiLabel("Switch file"),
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
                                    searchQuery = ""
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
                                text = if (isAr) "ملخص الملف" else com.example.core.uiLabel("File summary"),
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
                                    else "${com.example.core.uiLabel("Ready")} (${count}${com.example.core.uiLabel("p • v")}${activeDocumentSummary.versionNumber})"
                                } else {
                                    if (isAr) "الأولويات، المقارنات والأسئلة المتوقعة"
                                    else com.example.core.uiLabel("Priorities, comparisons & exam Q&A")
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
                                    contentDescription = if (isAr) "تحديث ملخص الملف" else com.example.core.uiLabel("Refresh Document Summary"),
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
                                    text = if (isAr) "فتح" else com.example.core.uiLabel("Open"),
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
                                    text = if (isAr) "إنشاء" else com.example.core.uiLabel("Create"),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }
        }

        item(key = "topic_search") {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (allFileBatchTopics.size >= 2) {
                    TextButton(enabled = canGroup, onClick = { grouping = true },
                        modifier = Modifier.testTag("group_file_topics")) {
                        Icon(Icons.Rounded.AccountTree, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text(if (isAr) "دمج مواضيع تحت عنوان واحد" else com.example.core.uiLabel("Group topics under one title"))
                    }
                }
                if (hasFiles) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = {
                            Text(
                                if (isAr) "ابحث في المواضيع"
                                else com.example.core.uiLabel("Search topics"),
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
                                        contentDescription = if (isAr) "مسح البحث" else com.example.core.uiLabel("Clear search"),
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("knowledge_map_search_input")
                    )
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (searchQuery.isNotBlank()) {
                            if (isAr) "النتائج (${rootTopics.size})" else "${com.example.core.uiLabel("Results")} (${rootTopics.size})"
                        } else if (isAr) "العناوين الرئيسية (${rootTopics.size})" else "${com.example.core.uiLabel("Main topics")} (${rootTopics.size})",
                        modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleSmall
                    )
                    TextButton(onClick = { toolsOpen = !toolsOpen }, modifier = Modifier.testTag("topic_tools")) {
                        Text(if (isAr) "أدوات الملف" else com.example.core.uiLabel("File tools"))
                        Icon(if (toolsOpen) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null)
                    }
                }
                if (hasFiles && searchQuery.trim().length >= 2) {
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
                            else "${com.example.core.uiLabel("Explain")}: ${searchQuery.trim().take(20)}",
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }
            }
        }
        if (showTools) item(key = "topic_index") {
            KnowledgeMapHeaderCard(
                activeFile = activeFile,
                activeMap = activeMap,
                activeCoverage = activeCoverage,
                state = state,
                isAr = isAr,
                hasFiles = hasFiles,
                onBuildOrResumeMap = onBuildOrResumeMap,
                onCancelIndexing = onCancelIndexing,
                actions = {
                    if (hasFiles && toolsOpen) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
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
                                            text = if (isAr) "إعادة الشرح ($totalTopicsCount)" else "${com.example.core.uiLabel("Re-explain")} ($totalTopicsCount)",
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
                                        text = if (isAr) "شرح ص $currentPageNumber" else "${com.example.core.uiLabel("Explain p")}.$currentPageNumber",
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                }
                            }
                        }
                    }
                }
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
                                text = prog?.statusLabel ?: if (isAr) "جارٍ تجميع كل المعرفة وتوليد الشرح العميق..." else "${com.example.core.uiLabel("Assembling full-document knowledge & generating deep teaching")}...",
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
                                    text = if (isAr) "إيقاف" else com.example.core.uiLabel("Cancel"),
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

        if (lastOpenedExplanation != null && toolsOpen) {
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
                                text = if (isAr) "متابعة آخر موضوع مفتوح" else com.example.core.uiLabel("Resume Last Opened Topic"),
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
        // 3. Quick Resume Banner (scoped STRICTLY to the active file's saved explanations)
        val latestResumablePair = activeDocExplanations
            .mapNotNull { exp ->
                state.learningProgressByExplanationId[exp.explanationId]?.let { prog -> exp to prog }
            }
            .maxByOrNull { it.second.updatedAtMillis }
        if (toolsOpen && lastOpenedExplanation == null && latestResumablePair != null) {
            item(key = "knowledge_map_latest_resume") {
                DeepTopicResumeBanner(
                    progress = latestResumablePair.second,
                    language = language,
                    onResumeClick = { onOpenCachedExplanation(latestResumablePair.first.explanationId) }
                )
            }
        }

        // 4. Collapsible Cached Deep Explanations for THIS FILE ONLY
        if (toolsOpen && activeDocExplanations.isNotEmpty()) {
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
                                else "${com.example.core.uiLabel("Saved Explanations")} (${activeDocExplanations.size})",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.weight(1f)
                            )
                            if (activeDocExplanations.size > 3) {
                                Icon(
                                    imageVector = if (isExpandedNow) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                    contentDescription = if (isAr) "إظهار أو إخفاء الشروحات" else com.example.core.uiLabel("Toggle saved explanations"),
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
                                        trailingIcon = if (exp.workflowType == "TOPIC") {
                                            { TopicDeleteMenu(null, exp, isAr, state.isTeachingTopic || state.isIndexing) { pendingDelete = it } }
                                        } else null,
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
                                            if (isAr) "عرض أقل" else com.example.core.uiLabel("Show less")
                                        } else {
                                            if (isAr) "عرض جميع الشروحات (${activeDocExplanations.size})"
                                            else "${com.example.core.uiLabel("Show all explanations")} (${activeDocExplanations.size})"
                                        }
                                    )
                                }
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
                                if (isAr) "لا توجد مواضيع مطابقة. جرّب كلمة أخرى." else "${com.example.core.uiLabel("No matching topics. Try another keyword")}."
                            } else {
                                if (isAr) "ابدأ بفهرسة الملف لعرض مواضيعه هنا." else "${com.example.core.uiLabel("Index this file to see its topics here")}."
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
                    isTeaching = state.isTeachingTopic || state.isIndexing,
                    resolveSavedExplanation = { t ->
                        state.savedExplanationForTopic(t.documentId, t.topicId, t.title)
                    },
                    onToggleExpand = { expandedTopicIds[root.topicId] = !isExpanded },
                    onTeachTopic = { t -> onTeachTopic(t.title, t.topicId, t.documentId, false) },
                    onOpenSavedExplanation = onOpenCachedExplanation,
                    onRequestDelete = { pendingDelete = it },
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
    onCancelIndexing: () -> Unit,
    actions: @Composable () -> Unit = {}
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
                        text = if (isAr) "فهرسة الملف" else com.example.core.uiLabel("File indexing"),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
                if ((activeMap != null || pendingOcr > 0) && (status != "COMPLETED" || pendingOcr > 0 || state.isIndexing)) {
                    val statusColor = when {
                        status == "COMPLETED" && pendingOcr == 0 -> MaterialTheme.colorScheme.primary
                        status == "IN_PROGRESS" || state.isIndexing -> MaterialTheme.colorScheme.secondary
                        status == "PARTIAL" || pendingOcr > 0 -> MaterialTheme.colorScheme.tertiary
                        else -> MaterialTheme.colorScheme.error
                    }
                    val badgeLabel = when {
                        state.isIndexing || status == "IN_PROGRESS" ->
                            if (isAr) "جارٍ الفهرسة..." else "${com.example.core.uiLabel("Indexing")}..."
                        status == "COMPLETED" && pendingOcr == 0 ->
                            if (isAr) "مفهرس (${activeMap?.totalTopics ?: 0})" else "${com.example.core.uiLabel("Indexed")} (${activeMap?.totalTopics ?: 0})"
                        pendingOcr > 0 && totalPages > 0 ->
                            if (isAr) "مقروء $extractedPages/$totalPages • OCR ($pendingOcr)"
                            else "${com.example.core.uiLabel("Read")} $extractedPages/$totalPages • $pendingOcr OCR"
                        status == "PARTIAL" && (activeMap?.totalBatches ?: 0) > 0 ->
                            if (isAr) "جزئي ${activeMap!!.completedBatches}/${activeMap.totalBatches}"
                            else "${com.example.core.uiLabel("Partial")} ${activeMap!!.completedBatches}/${activeMap.totalBatches}"
                        status == "PARTIAL" ->
                            if (isAr) "بانتظار OCR" else com.example.core.uiLabel("Awaiting OCR")
                        status == "FAILED" ->
                            if (isAr) "متوقف (قابل للاستئناف)" else "${com.example.core.uiLabel("Paused (Resumable")})"
                        else ->
                            if (isAr) "بانتظار الفهرسة" else com.example.core.uiLabel("Pending")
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
                            "$extractedPages ${com.example.core.uiLabel("of")} $totalPages ${com.example.core.uiLabel("pages extracted")} — $pendingOcr ${com.example.core.uiLabel("scanned pages remain. Tap 'Resume OCR & Indexing' to read and index them in resumable waves")}.",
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
                            text = prog?.phaseLabel ?: if (isAr) "جارٍ تحليل دفعات المستند..." else "${com.example.core.uiLabel("Analyzing document batches")}...",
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
                        Text(if (isAr) "إيقاف مؤقت (حفظ التقدم)" else "${com.example.core.uiLabel("Pause (Save Progress")})")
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
                                pendingOcr > 0 -> if (isAr) "استئناف OCR والفهرسة" else com.example.core.uiLabel("Resume OCR & Indexing")
                                canResume -> if (isAr) "استئناف الفهرسة" else com.example.core.uiLabel("Resume Indexing")
                                activeMap == null -> if (isAr) "بناء خريطة المعرفة الكاملة" else com.example.core.uiLabel("Build Full Knowledge Map")
                                else -> if (isAr) "تحديث الخريطة" else com.example.core.uiLabel("Verify / Update Map")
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
                            Text(if (isAr) "إعادة بناء" else com.example.core.uiLabel("Rebuild"))
                        }
                    }
                }
            }
            actions()
            var showSourceLegend by remember { mutableStateOf(false) }
            TextButton(modifier = Modifier.tourAnchor(StudyTour.SOURCE, isAr), onClick = { showSourceLegend = !showSourceLegend }) {
                Text(if (isAr) "معنى رموز المصادر (A–C)" else "${com.example.core.uiLabel("Source labels (A–C")})")
            }
            if (showSourceLegend) Text(
                if (isAr) "A: حقائق من المستند • B: شرح المعلّم • C: إثراء من خارج الملف. لا يوجد تصنيف D معتمد."
                else "${com.example.core.uiLabel("A: document facts • B: AI explanation • C: external context. D is not a defined category")}.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun TopicDeleteMenu(
    topic: KnowledgeTopicEntity?,
    saved: TopicExplanationEntity?,
    isAr: Boolean,
    busy: Boolean,
    onRequest: (TopicRemoval) -> Unit
) {
    var open by remember(topic?.topicId, saved?.explanationId) { mutableStateOf(false) }
    val key = topic?.topicId ?: saved?.explanationId.orEmpty()
    val title = topic?.title ?: saved?.title.orEmpty()
    Box {
        IconButton(
            enabled = !busy,
            onClick = { open = true },
            modifier = Modifier.testTag("topic_delete_menu_$key")
        ) {
            Icon(Icons.Rounded.DeleteOutline,
                contentDescription = if (isAr) "خيارات حذف $title" else "${com.example.core.uiLabel("Delete options for")} $title",
                modifier = Modifier.size(19.dp))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            if (saved != null) DropdownMenuItem(
                text = { Text(if (isAr) "حذف الشرح فقط" else com.example.core.uiLabel("Delete explanation only")) },
                onClick = { open = false; onRequest(TopicRemoval(null, saved)) }
            )
            if (topic != null) DropdownMenuItem(
                text = { Text(if (isAr) "حذف الموضوع من الفهرس" else com.example.core.uiLabel("Delete topic from index"),
                    color = MaterialTheme.colorScheme.error) },
                onClick = { open = false; onRequest(TopicRemoval(topic, saved)) }
            )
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
    onRequestDelete: (TopicRemoval) -> Unit,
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
                    contentDescription = if (isAr) "توسيع أو طي الموضوع" else com.example.core.uiLabel("Expand or collapse topic"),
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
                    if (isExpanded && topic.summary.isNotBlank()) {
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
                TopicDeleteMenu(topic, savedExplanation, isAr, isTeaching, onRequestDelete)
                if (savedExplanation != null) {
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
                            text = if (isAr) "فتح" else com.example.core.uiLabel("Open"),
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
                            text = if (isAr) "شرح" else com.example.core.uiLabel("Explain"),
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }
            }

            // Clickable page reference chips + academic artifact counts
            if (isExpanded) FlowRow(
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
                            text = if (isAr) "ص $p" else "${com.example.core.uiLabel("Page")} $p",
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
                            title = if (isAr) "التعريفات الدقيقة" else com.example.core.uiLabel("Key Definitions"),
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
                            title = if (isAr) "الآليات والمسارات" else com.example.core.uiLabel("Mechanisms & Processes"),
                            items = mechanisms,
                            language = lang
                        )
                    }
                    if (equations.isNotEmpty()) {
                        DetailBulletGroup(
                            title = if (isAr) "المعادلات والصيغ" else com.example.core.uiLabel("Equations & Formulas"),
                            items = equations,
                            language = lang
                        )
                    }
                    if (tables.isNotEmpty()) {
                        DetailBulletGroup(
                            title = if (isAr) "الجداول" else com.example.core.uiLabel("Tables"),
                            items = tables,
                            language = lang
                        )
                    }
                    if (figures.isNotEmpty()) {
                        DetailBulletGroup(
                            title = if (isAr) "الأشكال والرسوم" else com.example.core.uiLabel("Figures & Diagrams"),
                            items = figures,
                            language = lang
                        )
                    }
                    if (clinicalApps.isNotEmpty()) {
                        DetailBulletGroup(
                            title = if (isAr) "التطبيقات السريرية والعملية" else com.example.core.uiLabel("Clinical & Practical Applications"),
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
                                text = if (isAr) "روابط عبر الفصول:" else "${com.example.core.uiLabel("Cross-Chapter Links")}:",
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
                                            TopicDeleteMenu(sub, subSaved, isAr, isTeaching, onRequestDelete)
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
                                                        if (isAr) "تم شرحه" else com.example.core.uiLabel("Explained"),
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
                                                        if (isAr) "شرح عميق" else com.example.core.uiLabel("Explain"),
                                                        style = MaterialTheme.typography.labelSmall
                                                    )
                                                }
                                            }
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
                                                            text = if (isAr) "ص $sp" else "${com.example.core.uiLabel("Page")} $sp",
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
