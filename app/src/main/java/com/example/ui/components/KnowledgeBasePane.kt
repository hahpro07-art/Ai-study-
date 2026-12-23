package com.example.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.AppLanguage
import com.example.core.StudyStrings
import com.example.data.ai.KnowledgeBaseData
import com.example.data.local.KnowledgeTopicEntity
import com.example.data.local.PdfChunkEntity
import com.example.data.local.PdfFileEntity
import com.example.data.local.PdfPageEntity
import com.example.domain.pdf.PdfSourceNavigator
import com.example.domain.rag.PdfSourceAnchor
import com.example.ui.theme.studioHairlineBorder
import com.example.ui.viewmodel.DocumentIntelligenceUiState

private enum class KnowledgeSubTab { MAP, CONNECTED_IDEAS, COVERAGE, SUMMARY }

private data class QuadNextNav(
    val nextTitle: String?,
    val hasSaved: Boolean,
    val currentPos: Int?,
    val totalCount: Int?,
    val action: (() -> Unit)?
)

/**
 * Deterministic cross-file shared concept cluster extracted across multiple indexed files
 * inside the same subject. Rendered EXCLUSIVELY inside [KnowledgeSubTab.CONNECTED_IDEAS].
 */
data class AutoCrossFileIdeaOccurrence(
    val documentId: String,
    val fileName: String,
    val topicId: String,
    val topicTitle: String,
    val firstPage: Int,
    val summarySnippet: String
)

data class AutoCrossFileIdeaLink(
    val conceptTitle: String,
    val occurrences: List<AutoCrossFileIdeaOccurrence>
)

private val KbDiacriticsRegex = Regex("[\\u064B-\\u065F\\u0670]")
private val KbNonWordRegex = Regex("[^\\p{L}\\p{N}\\s]")
private val KbMultiSpaceRegex = Regex("\\s+")
private val KbFirstDigitRegex = Regex("\\d+")

internal fun buildAutomaticCrossFileIdeaLinks(
    topics: List<KnowledgeTopicEntity>,
    pdfFiles: List<PdfFileEntity>
): List<AutoCrossFileIdeaLink> {
    if (topics.isEmpty() || pdfFiles.size < 2) return emptyList()
    val fileNamesById = pdfFiles.associate { it.id to it.displayName }

    fun normalizeConceptKey(raw: String): String =
        raw.lowercase()
            .replace(KbDiacriticsRegex, "")
            .replace(KbNonWordRegex, " ")
            .replace(KbMultiSpaceRegex, " ")
            .trim()

    fun firstPageFromJson(pagesJson: String): Int {
        val match = KbFirstDigitRegex.find(pagesJson)
        return match?.value?.toIntOrNull()?.coerceAtLeast(1) ?: 1
    }

    val groupedByNormalizedTitle = LinkedHashMap<String, MutableList<KnowledgeTopicEntity>>()
    topics.forEach { topic ->
        val key = normalizeConceptKey(topic.title)
        if (key.length >= 3) {
            groupedByNormalizedTitle.getOrPut(key) { mutableListOf() }.add(topic)
        }
    }

    val links = mutableListOf<AutoCrossFileIdeaLink>()
    val usedKeys = mutableSetOf<String>()

    // 1. Exact normalized concept/topic title matches across 2+ distinct files
    groupedByNormalizedTitle.forEach { (normKey, matchedTopics) ->
        val distinctDocs = matchedTopics.map { it.documentId }.distinct()
        if (distinctDocs.size >= 2) {
            usedKeys.add(normKey)
            val perDoc = distinctDocs.mapNotNull { docId ->
                val best = matchedTopics.firstOrNull { it.documentId == docId } ?: return@mapNotNull null
                AutoCrossFileIdeaOccurrence(
                    documentId = docId,
                    fileName = fileNamesById[docId] ?: docId,
                    topicId = best.topicId,
                    topicTitle = best.title,
                    firstPage = firstPageFromJson(best.pageNumbersJson),
                    summarySnippet = best.summary.trim().take(160)
                )
            }
            if (perDoc.size >= 2) {
                links.add(
                    AutoCrossFileIdeaLink(
                        conceptTitle = perDoc.first().topicTitle,
                        occurrences = perDoc
                    )
                )
            }
        }
    }

    // 2. Strong keyword overlap across distinct files for top-level / subtopic headings
    val stopWords = setOf(
        "the", "and", "for", "with", "from", "into", "about", "chapter", "lecture", "unit", "section", "part", "overview", "introduction",
        "في", "من", "على", "إلى", "عن", "مع", "هذا", "هذه", "التي", "الذي", "الفصل", "المحاضرة", "الوحدة", "مقدمة", "ملخص"
    )
    val topicsByToken = LinkedHashMap<String, MutableList<KnowledgeTopicEntity>>()
    topics.forEach { topic ->
        val norm = normalizeConceptKey(topic.title)
        if (norm in usedKeys) return@forEach
        val tokens = norm.split(" ").filter { it.length >= 4 && it !in stopWords }.distinct()
        tokens.forEach { tok ->
            topicsByToken.getOrPut(tok) { mutableListOf() }.add(topic)
        }
    }

    val seenDocPairs = mutableSetOf<String>()
    topicsByToken.entries
        .sortedByDescending { it.value.map { t -> t.documentId }.distinct().size }
        .forEach { (token, list) ->
            val distinctDocs = list.map { it.documentId }.distinct()
            if (distinctDocs.size >= 2 && links.size < 18) {
                val perDoc = distinctDocs.take(5).mapNotNull { docId ->
                    val best = list.firstOrNull { it.documentId == docId } ?: return@mapNotNull null
                    AutoCrossFileIdeaOccurrence(
                        documentId = docId,
                        fileName = fileNamesById[docId] ?: docId,
                        topicId = best.topicId,
                        topicTitle = best.title,
                        firstPage = firstPageFromJson(best.pageNumbersJson),
                        summarySnippet = best.summary.trim().take(160)
                    )
                }
                val signature = perDoc.map { "${it.documentId}:${it.topicId}" }.sorted().joinToString("|")
                if (perDoc.size >= 2 && signature !in seenDocPairs) {
                    seenDocPairs.add(signature)
                    val displayTitle = perDoc.first().topicTitle.ifBlank { token }
                    links.add(
                        AutoCrossFileIdeaLink(
                            conceptTitle = displayTitle,
                            occurrences = perDoc
                        )
                    )
                }
            }
        }

    return links.sortedByDescending { it.occurrences.size }
}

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
    onTeachAllFileTopics: (pdfFileId: String?, forceRegenerate: Boolean) -> Unit = { _, _ -> },
    onGenerateOrOpenDocumentSummary: (pdfFileId: String?, forceRegenerate: Boolean, reason: String) -> Unit = { _, _, _ -> },
    onExplainPageCompletely: (pageNumber: Int, pdfFileId: String?, forceRegenerate: Boolean) -> Unit = { _, _, _ -> },
    onOpenCachedExplanation: (String) -> Unit = {},
    onDismissActiveExplanation: () -> Unit = {},
    onToggleExternalKnowledge: (Boolean) -> Unit = {},
    onRunRemainingOcr: () -> Unit = {},
    onAddMissingPagesIncrementally: (pdfFileId: String, missingPages: List<Int>) -> Unit = { _, _ -> },
    deepTeachingReaderActions: DeepTeachingReaderActions = DeepTeachingReaderActions(),
    onSelectPdfFile: ((String) -> Unit)? = null,
    onSelectExplanationVersion: (Int?) -> Unit = {},
    onReexplainTopic: ((topicQuery: String, topicId: String?, pdfFileId: String?, reason: String) -> Unit)? = null,
    subjectId: String = "",
    kbPositionsByScope: Map<String, com.example.data.local.KnowledgeBasePositionEntity> = emptyMap(),
    topicPositionsByKey: Map<String, com.example.data.local.TopicReadingPositionEntity> = emptyMap(),
    onKnowledgeBasePositionChanged: (
        subjectId: String,
        documentId: String?,
        subTabKey: String,
        listPageNumber: Int,
        firstVisibleItemIndex: Int,
        firstVisibleItemScrollOffset: Int,
        lastOpenedTopicId: String,
        lastOpenedExplanationId: String,
        zoomScale: Float,
        immediate: Boolean
    ) -> Unit = { _, _, _, _, _, _, _, _, _, _ -> },
    onTopicReadingPositionChanged: (
        subjectId: String,
        documentId: String,
        topicId: String,
        explanationId: String,
        firstVisibleItemIndex: Int,
        firstVisibleItemScrollOffset: Int,
        scrollProgressFraction: Float,
        sectionId: String,
        sectionTitle: String,
        sectionIndex: Int,
        zoomScale: Float,
        immediate: Boolean
    ) -> Unit = { _, _, _, _, _, _, _, _, _, _, _, _ -> },
    onFlushReadingPositions: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val isAr = language == AppLanguage.AR
    var activeSubTab by rememberSaveable { mutableStateOf(KnowledgeSubTab.MAP) }
    val resolvedKbScopeKey = remember(subjectId, selectedPdfFileId) {
        com.example.data.local.KnowledgeBasePositionEntity.buildScopeKey(subjectId, selectedPdfFileId)
    }
    val fallbackSubjectScopeKey = remember(subjectId) {
        com.example.data.local.KnowledgeBasePositionEntity.buildScopeKey(subjectId, null)
    }
    val savedKbPosition = kbPositionsByScope[resolvedKbScopeKey] ?: kbPositionsByScope[fallbackSubjectScopeKey]
    var lastRestoredTabScope by remember { mutableStateOf("") }

    LaunchedEffect(resolvedKbScopeKey, savedKbPosition?.subTabKey) {
        val savedTabKey = savedKbPosition?.subTabKey
        if (!savedTabKey.isNullOrBlank() && lastRestoredTabScope != resolvedKbScopeKey) {
            lastRestoredTabScope = resolvedKbScopeKey
            val parsedTab = KnowledgeSubTab.entries.firstOrNull { it.name.equals(savedTabKey, ignoreCase = true) }
            if (parsedTab != null) {
                activeSubTab = parsedTab
            }
        }
    }

    fun selectKbSubTab(nextTab: KnowledgeSubTab) {
        activeSubTab = nextTab
        lastRestoredTabScope = resolvedKbScopeKey
        if (subjectId.isNotBlank()) {
            onKnowledgeBasePositionChanged(
                subjectId,
                selectedPdfFileId,
                nextTab.name,
                savedKbPosition?.listPageNumber ?: 1,
                savedKbPosition?.firstVisibleItemIndex ?: 0,
                savedKbPosition?.firstVisibleItemScrollOffset ?: 0,
                savedKbPosition?.lastOpenedTopicId.orEmpty(),
                savedKbPosition?.lastOpenedExplanationId.orEmpty(),
                savedKbPosition?.zoomScale ?: 1f,
                true
            )
        }
    }

    val effectiveNavigateToAnchor: (PdfSourceAnchor) -> Unit = remember(onNavigateToSourceAnchor, onJumpToCitation) {
        onNavigateToSourceAnchor ?: { anchor ->
            onJumpToCitation(anchor.documentName, anchor.pageNumber)
        }
    }

    // If a Deep Topic or Complete Page Explanation is open, render the full academic reader
    // showing either the latest version or whichever historical version the student picked.
    val activeExp = documentIntelligenceState.displayedActiveExplanation()
    if (activeExp != null) {
        BackHandler(onBack = onDismissActiveExplanation)
        val nextNavInfo = remember(
            activeExp.explanationId,
            activeExp.documentId,
            activeExp.topicId,
            activeExp.title,
            activeExp.topicQuery,
            activeExp.workflowType,
            activeExp.pageNumber,
            documentIntelligenceState.knowledgeTopics,
            documentIntelligenceState.knowledgeMaps,
            documentIntelligenceState.cachedExplanations,
            pdfFiles,
            isAr
        ) {
            if (activeExp.workflowType == "PAGE") {
                val doc = pdfFiles.firstOrNull { it.id == activeExp.documentId }
                val totalPages = doc?.pageCount ?: 0
                if (doc != null && activeExp.pageNumber in 1 until totalPages) {
                    val nextPage = activeExp.pageNumber + 1
                    val savedNextPage = documentIntelligenceState.explanationsForDocument(activeExp.documentId)
                        .firstOrNull { it.workflowType == "PAGE" && it.pageNumber == nextPage && it.fullMarkdown.isNotBlank() }
                    QuadNextNav(
                        nextTitle = if (isAr) "الصفحة $nextPage" else "Page $nextPage",
                        hasSaved = savedNextPage != null,
                        currentPos = activeExp.pageNumber,
                        totalCount = totalPages,
                        action = {
                            if (savedNextPage != null) {
                                onOpenCachedExplanation(savedNextPage.explanationId)
                            } else {
                                onExplainPageCompletely(nextPage, activeExp.documentId, false)
                            }
                        }
                    )
                } else {
                    QuadNextNav(
                        nextTitle = null,
                        hasSaved = false,
                        currentPos = activeExp.pageNumber.takeIf { it > 0 },
                        totalCount = totalPages.takeIf { it > 0 },
                        action = null
                    )
                }
            } else if (activeExp.workflowType == com.example.domain.intelligence.DocumentSummaryEngine.WORKFLOW_DOCUMENT_SUMMARY) {
                val scopedTopics = documentIntelligenceState.topicsForDocument(activeExp.documentId)
                val rootTopics = scopedTopics.filter { it.level == 0 || it.parentTopicId.isBlank() }
                val orderedTopics = (if (rootTopics.isNotEmpty()) rootTopics else scopedTopics)
                    .sortedBy { it.orderIndex }
                val firstTopic = orderedTopics.firstOrNull()
                val savedFirst = firstTopic?.let { ft ->
                    documentIntelligenceState.savedExplanationForTopic(activeExp.documentId, ft.topicId, ft.title)
                }
                val targetDocId = activeExp.documentId.takeIf { it.isNotBlank() && !it.startsWith("SUBJECT::") }
                QuadNextNav(
                    nextTitle = firstTopic?.title,
                    hasSaved = savedFirst != null,
                    currentPos = null,
                    totalCount = null,
                    action = firstTopic?.let { ft ->
                        {
                            if (savedFirst != null) {
                                onOpenCachedExplanation(savedFirst.explanationId)
                            } else {
                                onTeachTopicDeeply(ft.title, ft.topicId, targetDocId, false)
                            }
                        }
                    }
                )
            } else {
                val scopedTopics = documentIntelligenceState.topicsForDocument(activeExp.documentId)
                val rootTopics = scopedTopics.filter { it.level == 0 || it.parentTopicId.isBlank() }
                val orderedTopics = (if (rootTopics.isNotEmpty()) rootTopics else scopedTopics)
                    .sortedBy { it.orderIndex }

                val cleanTitle = activeExp.title.trim()
                val cleanQuery = activeExp.topicQuery.trim()
                var currentIdx = orderedTopics.indexOfFirst { topic ->
                    (activeExp.topicId.isNotBlank() && topic.topicId == activeExp.topicId) ||
                        (cleanTitle.isNotBlank() && topic.title.trim().equals(cleanTitle, ignoreCase = true)) ||
                        (cleanQuery.isNotBlank() && topic.title.trim().equals(cleanQuery, ignoreCase = true))
                }
                // If active topic is a nested subtopic, locate it in the full scoped list
                val effectiveList = if (currentIdx < 0 && scopedTopics.size > orderedTopics.size) {
                    val flatSorted = scopedTopics.sortedBy { it.orderIndex }
                    currentIdx = flatSorted.indexOfFirst { topic ->
                        (activeExp.topicId.isNotBlank() && topic.topicId == activeExp.topicId) ||
                            (cleanTitle.isNotBlank() && topic.title.trim().equals(cleanTitle, ignoreCase = true)) ||
                            (cleanQuery.isNotBlank() && topic.title.trim().equals(cleanQuery, ignoreCase = true))
                    }
                    flatSorted
                } else {
                    orderedTopics
                }

                val nextTopic = if (currentIdx in effectiveList.indices && currentIdx + 1 < effectiveList.size) {
                    effectiveList[currentIdx + 1]
                } else {
                    null
                }
                val savedNext = nextTopic?.let { nt ->
                    documentIntelligenceState.savedExplanationForTopic(activeExp.documentId, nt.topicId, nt.title)
                }
                val targetDocId = activeExp.documentId.takeIf { it.isNotBlank() && !it.startsWith("SUBJECT::") }
                QuadNextNav(
                    nextTitle = nextTopic?.title,
                    hasSaved = savedNext != null,
                    currentPos = if (currentIdx >= 0) currentIdx + 1 else null,
                    totalCount = effectiveList.size.takeIf { it > 0 },
                    action = nextTopic?.let { nt ->
                        {
                            if (savedNext != null) {
                                onOpenCachedExplanation(savedNext.explanationId)
                            } else {
                                onTeachTopicDeeply(nt.title, nt.topicId, targetDocId, false)
                            }
                        }
                    }
                )
            }
        }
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
                if (activeExp.workflowType == com.example.domain.intelligence.DocumentSummaryEngine.WORKFLOW_DOCUMENT_SUMMARY) {
                    onGenerateOrOpenDocumentSummary(
                        activeExp.documentId.takeIf { !it.startsWith("SUBJECT::") },
                        true,
                        ""
                    )
                } else if (activeExp.workflowType == "PAGE") {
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
            onReexplainWithReason = { reason ->
                if (activeExp.workflowType == com.example.domain.intelligence.DocumentSummaryEngine.WORKFLOW_DOCUMENT_SUMMARY) {
                    onGenerateOrOpenDocumentSummary(
                        activeExp.documentId.takeIf { !it.startsWith("SUBJECT::") },
                        true,
                        reason
                    )
                } else if (activeExp.workflowType == "PAGE") {
                    onExplainPageCompletely(activeExp.pageNumber, activeExp.documentId, true)
                } else if (onReexplainTopic != null) {
                    onReexplainTopic(
                        activeExp.topicQuery.ifBlank { activeExp.title },
                        activeExp.topicId.ifBlank { null },
                        activeExp.documentId.takeIf { !it.startsWith("SUBJECT::") },
                        reason
                    )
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
            learningProgress = documentIntelligenceState.activeLearningProgress,
            sectionProgressBySectionId = documentIntelligenceState.activeSectionProgressBySectionId,
            duplicateFindingsByBlockId = documentIntelligenceState.activeDuplicateFindingsByBlockId,
            hideRepeatedInformation = documentIntelligenceState.hideRepeatedInformation,
            isAnalyzingDuplicates = documentIntelligenceState.isAnalyzingDuplicates,
            readerActions = deepTeachingReaderActions,
            versions = documentIntelligenceState.activeExplanationVersions,
            selectedVersionNumber = documentIntelligenceState.selectedVersionNumber,
            onSelectVersion = onSelectExplanationVersion,
            nextTopicTitle = nextNavInfo.nextTitle,
            nextTopicHasSavedExplanation = nextNavInfo.hasSaved,
            currentTopicPosition = nextNavInfo.currentPos,
            totalTopicsCount = nextNavInfo.totalCount,
            onOpenNextTopic = nextNavInfo.action,
            savedTopicPosition = remember(activeExp.documentId, activeExp.topicId, activeExp.explanationId, topicPositionsByKey) {
                val primaryKey = com.example.data.local.TopicReadingPositionEntity.buildTopicKey(
                    documentId = activeExp.documentId,
                    topicId = activeExp.topicId,
                    explanationId = activeExp.explanationId
                )
                topicPositionsByKey[primaryKey]
                    ?: topicPositionsByKey.values.firstOrNull { it.explanationId == activeExp.explanationId }
                    ?: activeExp.topicId.takeIf { it.isNotBlank() }?.let { tid ->
                        topicPositionsByKey.values.firstOrNull {
                            it.documentId == activeExp.documentId && it.topicId == tid
                        }
                    }
            },
            onSaveTopicPosition = { firstIdx, firstOffset, progressFrac, secId, secTitle, secIdx, immediate ->
                onTopicReadingPositionChanged(
                    subjectId.ifBlank { activeExp.subjectId },
                    activeExp.documentId,
                    activeExp.topicId,
                    activeExp.explanationId,
                    firstIdx,
                    firstOffset,
                    progressFrac,
                    secId,
                    secTitle,
                    secIdx,
                    1f,
                    immediate
                )
            },
            onFlushTopicPosition = onFlushReadingPositions,
            modifier = modifier
        )
        return
    }

    val hasCoverageGaps = documentIntelligenceState.coverages.any { !it.isTrulyComplete }
    val aiCrossFileRelations = knowledgeBase?.crossFileRelations.orEmpty()
    val autoCrossFileLinks = remember(documentIntelligenceState.knowledgeTopics, pdfFiles) {
        buildAutomaticCrossFileIdeaLinks(documentIntelligenceState.knowledgeTopics, pdfFiles)
    }
    val totalConnectedIdeasCount = aiCrossFileRelations.size + autoCrossFileLinks.size

    Column(modifier = modifier.fillMaxSize()) {
        val subTabs = listOf(
            Triple(KnowledgeSubTab.MAP, if (isAr) "خريطة المعرفة" else "Map", "knowledge_subtab_map" to Icons.Rounded.AccountTree),
            Triple(
                KnowledgeSubTab.CONNECTED_IDEAS,
                if (totalConnectedIdeasCount > 0) {
                    if (isAr) "مترابطة ($totalConnectedIdeasCount)" else "Links ($totalConnectedIdeasCount)"
                } else {
                    if (isAr) "الأفكار المترابطة" else "Connected"
                },
                "knowledge_subtab_connected_ideas" to Icons.Rounded.Hub
            ),
            Triple(
                KnowledgeSubTab.COVERAGE,
                if (isAr) "التغطية" else "Coverage",
                "knowledge_subtab_coverage" to if (hasCoverageGaps) Icons.Rounded.WarningAmber else Icons.Rounded.Verified
            ),
            Triple(KnowledgeSubTab.SUMMARY, if (isAr) "الملخص" else "Glossary", "knowledge_subtab_summary" to Icons.AutoMirrored.Rounded.MenuBook)
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            subTabs.forEach { (tab, label, tagAndIcon) ->
                val isSelected = activeSubTab == tab
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = if (isSelected) MaterialTheme.colorScheme.secondaryContainer
                    else MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(
                        width = if (isSelected) 1.dp else 0.6.dp,
                        color = if (isSelected) MaterialTheme.colorScheme.secondary
                        else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)
                    ),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(999.dp))
                        .clickable { selectKbSubTab(tab) }
                        .testTag(tagAndIcon.first)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = tagAndIcon.second,
                            contentDescription = null,
                            tint = if (isSelected) MaterialTheme.colorScheme.secondary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            color = if (isSelected) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                }
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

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
                onTeachAllFileTopics = onTeachAllFileTopics,
                onGenerateOrOpenDocumentSummary = onGenerateOrOpenDocumentSummary,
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
                onSelectPdfFile = onSelectPdfFile,
                subjectId = subjectId,
                kbPositionsByScope = kbPositionsByScope,
                onSaveKbPosition = { docId, listPage, firstIdx, firstOffset, immediate ->
                    if (subjectId.isNotBlank()) {
                        val scopeKey = com.example.data.local.KnowledgeBasePositionEntity.buildScopeKey(subjectId, docId)
                        val existing = kbPositionsByScope[scopeKey]
                        onKnowledgeBasePositionChanged(
                            subjectId,
                            docId,
                            KnowledgeSubTab.MAP.name,
                            listPage,
                            firstIdx,
                            firstOffset,
                            existing?.lastOpenedTopicId.orEmpty(),
                            existing?.lastOpenedExplanationId.orEmpty(),
                            existing?.zoomScale ?: 1f,
                            immediate
                        )
                    }
                },
                onFlushKbPosition = onFlushReadingPositions,
                modifier = Modifier.weight(1f)
            )

            // EXCLUSIVE HOME FOR ALL CROSS-FILE INTERCONNECTED IDEAS ("وفقط في هذا المكان")
            KnowledgeSubTab.CONNECTED_IDEAS -> CrossFileConnectedIdeasSection(
                language = language,
                pdfFiles = pdfFiles,
                pdfPages = pdfPages,
                pdfChunks = pdfChunks,
                aiCrossFileRelations = aiCrossFileRelations,
                autoCrossFileLinks = autoCrossFileLinks,
                hasExistingKnowledgeBase = knowledgeBase != null,
                isBuilding = isBuilding,
                errorMessage = errorMessage,
                onAnalyzeCrossFileIdeas = { onBuildClick(knowledgeBase != null) },
                onNavigateToSourceAnchor = effectiveNavigateToAnchor,
                onTeachSharedTopic = { title -> onTeachTopicDeeply(title, null, null, false) },
                onOpenAiEngineClick = onOpenAiEngineClick,
                modifier = Modifier.weight(1f)
            )

            KnowledgeSubTab.COVERAGE -> DocumentCoverageDashboardSection(
                coverages = documentIntelligenceState.coverages,
                language = language,
                isIndexing = documentIntelligenceState.isIndexing || documentIntelligenceState.isAddingPagesIncrementally,
                isRunningOcr = isRunningOcr,
                onRunRemainingOcr = onRunRemainingOcr,
                onResumeIndexing = { docId ->
                    activeSubTab = KnowledgeSubTab.MAP
                    onBuildOrResumeKnowledgeMap(docId, false)
                },
                missingPagesByDocumentId = documentIntelligenceState.missingPagesByDocumentId,
                onAddMissingPagesIncrementally = onAddMissingPagesIncrementally,
                modifier = Modifier.weight(1f)
            )

            KnowledgeSubTab.SUMMARY -> {
                var selectedSummaryFilter by remember { mutableStateOf("ALL") }
                LazyColumn(
                    contentPadding = PaddingValues(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.weight(1f).fillMaxWidth()
                ) {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = strings.knowledgeBase,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Button(
                                    onClick = { onBuildClick(knowledgeBase != null) },
                                    enabled = !isBuilding && hasFiles,
                                    shape = RoundedCornerShape(16.dp),
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                    modifier = Modifier
                                        .height(36.dp)
                                        .testTag("build_knowledge_base_button")
                                ) {
                                    if (isBuilding) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(14.dp),
                                            color = MaterialTheme.colorScheme.onPrimary,
                                            strokeWidth = 2.dp
                                        )
                                    } else {
                                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                                    }
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = if (knowledgeBase == null) strings.buildKnowledgeBase
                                        else strings.rebuildKnowledgeBase,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }

                            // 1-Tap Category Filter Strip for Organized Idea Presentation
                            if (knowledgeBase != null) {
                                val filterItems = buildList {
                                    add("ALL" to (if (isAr) "الكل" else "All"))
                                    if (knowledgeBase.overview.isNotBlank()) {
                                        add("OVERVIEW" to (if (isAr) "نظرة عامة" else "Overview"))
                                    }
                                    if (knowledgeBase.units.isNotEmpty()) {
                                        add("UNITS" to "${strings.unitsAndChapters} (${knowledgeBase.units.size})")
                                    }
                                    if (knowledgeBase.concepts.isNotEmpty()) {
                                        add("CONCEPTS" to "${strings.keyConcepts} (${knowledgeBase.concepts.size})")
                                    }
                                    if (knowledgeBase.glossary.isNotEmpty()) {
                                        add("GLOSSARY" to "${strings.scientificGlossary} (${knowledgeBase.glossary.size})")
                                    }
                                    if (knowledgeBase.conflictsAndDuplicates.isNotEmpty()) {
                                        add("CONFLICTS" to "${strings.duplicatesAndConflicts} (${knowledgeBase.conflictsAndDuplicates.size})")
                                    }
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    filterItems.forEach { (key, label) ->
                                        val isSelected = selectedSummaryFilter == key
                                        Surface(
                                            onClick = { selectedSummaryFilter = key },
                                            shape = RoundedCornerShape(8.dp),
                                            color = if (isSelected) MaterialTheme.colorScheme.primary
                                            else MaterialTheme.colorScheme.surfaceContainerHigh,
                                            contentColor = if (isSelected) MaterialTheme.colorScheme.onPrimary
                                            else MaterialTheme.colorScheme.onSurfaceVariant
                                        ) {
                                            Text(
                                                text = label,
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                            )
                                        }
                                    }
                                }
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
                        if (knowledgeBase.overview.isNotBlank() &&
                            (selectedSummaryFilter == "ALL" || selectedSummaryFilter == "OVERVIEW")
                        ) {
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
                        if (knowledgeBase.units.isNotEmpty() &&
                            (selectedSummaryFilter == "ALL" || selectedSummaryFilter == "UNITS")
                        ) {
                            item { SectionHeader(Icons.AutoMirrored.Rounded.MenuBook, "${strings.unitsAndChapters} (${knowledgeBase.units.size})") }
                            itemsIndexed(
                                items = knowledgeBase.units,
                                key = { idx, unit -> "kb_unit_${idx}_${unit.fileName}_${unit.pageNumber}_${unit.unitTitle.hashCode()}" }
                            ) { _, unit ->
                                val anchor = remember(unit, pdfFiles) {
                                    if (unit.fileName.isBlank()) null
                                    else PdfSourceNavigator.resolveAnchorAgainstMaterial(
                                        anchor = PdfSourceAnchor(
                                            documentName = unit.fileName,
                                            pageNumber = unit.pageNumber,
                                            exactQuote = unit.unitTitle,
                                            extractedText = unit.summary
                                        ),
                                        files = pdfFiles,
                                        pages = emptyList(),
                                        chunks = emptyList()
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
                        if (knowledgeBase.concepts.isNotEmpty() &&
                            (selectedSummaryFilter == "ALL" || selectedSummaryFilter == "CONCEPTS")
                        ) {
                            item { SectionHeader(Icons.Rounded.Bookmark, "${strings.keyConcepts} (${knowledgeBase.concepts.size})") }
                            itemsIndexed(
                                items = knowledgeBase.concepts,
                                key = { idx, concept -> "kb_concept_${idx}_${concept.fileName}_${concept.pageNumber}_${concept.term.hashCode()}" }
                            ) { _, concept ->
                                val anchor = remember(concept, pdfFiles) {
                                    if (concept.fileName.isBlank()) null
                                    else PdfSourceNavigator.resolveAnchorAgainstMaterial(
                                        anchor = PdfSourceAnchor(
                                            documentName = concept.fileName,
                                            pageNumber = concept.pageNumber,
                                            exactQuote = concept.term,
                                            extractedText = concept.definition
                                        ),
                                        files = pdfFiles,
                                        pages = emptyList(),
                                        chunks = emptyList()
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

                        // Duplicates & Conflicts
                        if (knowledgeBase.conflictsAndDuplicates.isNotEmpty() &&
                            (selectedSummaryFilter == "ALL" || selectedSummaryFilter == "CONFLICTS")
                        ) {
                            item { SectionHeader(Icons.Rounded.WarningAmber, "${strings.duplicatesAndConflicts} (${knowledgeBase.conflictsAndDuplicates.size})") }
                            itemsIndexed(
                                items = knowledgeBase.conflictsAndDuplicates,
                                key = { idx, item -> "kb_conflict_${idx}_${item.kind}_${item.topic.hashCode()}" }
                            ) { _, item ->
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
                        if (knowledgeBase.glossary.isNotEmpty() &&
                            (selectedSummaryFilter == "ALL" || selectedSummaryFilter == "GLOSSARY")
                        ) {
                            item { SectionHeader(Icons.Rounded.Translate, "${strings.scientificGlossary} (${knowledgeBase.glossary.size})") }
                            itemsIndexed(
                                items = knowledgeBase.glossary,
                                key = { idx, term -> "kb_gloss_${idx}_${term.fileName}_${term.pageNumber}_${term.termEnglish.hashCode()}" }
                            ) { _, term ->
                                val anchor = remember(term, pdfFiles) {
                                    if (term.fileName.isBlank()) null
                                    else PdfSourceNavigator.resolveAnchorAgainstMaterial(
                                        anchor = PdfSourceAnchor(
                                            documentName = term.fileName,
                                            pageNumber = term.pageNumber,
                                            exactQuote = term.termEnglish.ifBlank { term.termArabic },
                                            extractedText = term.meaning
                                        ),
                                        files = pdfFiles,
                                        pages = emptyList(),
                                        chunks = emptyList()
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
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CrossFileConnectedIdeasSection(
    language: AppLanguage,
    pdfFiles: List<PdfFileEntity>,
    pdfPages: List<PdfPageEntity>,
    pdfChunks: List<PdfChunkEntity>,
    aiCrossFileRelations: List<com.example.data.ai.CrossFileRelation>,
    autoCrossFileLinks: List<AutoCrossFileIdeaLink>,
    hasExistingKnowledgeBase: Boolean,
    isBuilding: Boolean,
    errorMessage: String?,
    onAnalyzeCrossFileIdeas: () -> Unit,
    onNavigateToSourceAnchor: (PdfSourceAnchor) -> Unit,
    onTeachSharedTopic: (String) -> Unit,
    onOpenAiEngineClick: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    val isAr = language == AppLanguage.AR
    val hasMultipleFiles = pdfFiles.size >= 2

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier
            .fillMaxWidth()
            .testTag("connected_ideas_exclusive_section")
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f)
                ),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.25f))
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                Icons.Rounded.Hub,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(22.dp)
                            )
                            Text(
                                text = if (isAr) "الأفكار المترابطة بين الملفات" else "Interconnected Ideas Across Files",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Surface(
                            color = MaterialTheme.colorScheme.secondary.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(
                                text = if (isAr) "${pdfFiles.size} ملفات" else "${pdfFiles.size} files",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }

                    Text(
                        text = if (isAr) {
                            "القسم المخصص والحصري لتجميع المفاهيم والأفكار المشتركة والمترابطة بين ملفات هذه المادة مع الانتقال المباشر لكل ملف وصفحة."
                        } else {
                            "The dedicated, exclusive hub collecting shared and interconnected ideas across all files in this subject with 1-tap navigation to every source file."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    if (hasMultipleFiles) {
                        Button(
                            onClick = onAnalyzeCrossFileIdeas,
                            enabled = !isBuilding,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.testTag("analyze_cross_file_ideas_button")
                        ) {
                            if (isBuilding) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    strokeWidth = 2.dp
                                )
                            } else {
                                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(17.dp))
                            }
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (isAr) {
                                    if (hasExistingKnowledgeBase) "تحديث روابط الأفكار بين الملفات" else "تحليل وربط الأفكار بين الملفات"
                                } else {
                                    if (hasExistingKnowledgeBase) "Refresh Cross-File Connections" else "Analyze Cross-File Connections"
                                }
                            )
                        }
                    }
                }
            }
        }

        if (!errorMessage.isNullOrBlank()) {
            item {
                AiActionableErrorCard(
                    message = errorMessage,
                    language = language,
                    onOpenAiEngineClick = onOpenAiEngineClick,
                    onRetry = if (hasMultipleFiles && !isBuilding) onAnalyzeCrossFileIdeas else null
                )
            }
        }

        if (!hasMultipleFiles) {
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
                            Icons.Rounded.Hub,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(38.dp)
                        )
                        Text(
                            text = if (isAr) {
                                "أضف ملفين أو أكثر داخل هذه المادة ليتم تجميع الأفكار المترابطة بينها هنا."
                            } else {
                                "Add two or more files to this subject to collect interconnected ideas across them here."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            return@LazyColumn
        }

        // 1. AI-Synthesized Cross-File Connections
        if (aiCrossFileRelations.isNotEmpty()) {
            item {
                SectionHeader(
                    icon = Icons.Rounded.AutoAwesome,
                    title = if (isAr) "روابط ذكية مستخرجة بين الملفات (${aiCrossFileRelations.size})"
                    else "AI-Synthesized Cross-File Connections (${aiCrossFileRelations.size})"
                )
            }
            itemsIndexed(
                items = aiCrossFileRelations,
                key = { idx, rel -> "${rel.title}:${rel.sourceFiles.joinToString(",")}:$idx" }
            ) { _, rel ->
                val anchors = remember(rel.sourceFiles, pdfFiles) {
                    rel.sourceFiles.map { sf ->
                        PdfSourceNavigator.resolveAnchorAgainstMaterial(
                            anchor = PdfSourceAnchor(
                                documentName = sf,
                                pageNumber = 1,
                                exactQuote = rel.title,
                                extractedText = rel.explanation
                            ),
                            files = pdfFiles,
                            pages = emptyList(),
                            chunks = emptyList()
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
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        BilingualInlineText(
                            rawText = rel.title,
                            language = language,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        BilingualInlineText(
                            rawText = rel.explanation,
                            language = language,
                            style = MaterialTheme.typography.bodyMedium
                        )
                        if (anchors.isNotEmpty()) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                anchors.forEach { anchor ->
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(10.dp))
                                            .clickable { onNavigateToSourceAnchor(anchor) }
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Icon(
                                                Icons.Rounded.PictureAsPdf,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(14.dp)
                                            )
                                            Text(
                                                text = "${anchor.documentName.removeSuffix(".pdf")} • ${if (isAr) "ص ${anchor.pageNumber}" else "p.${anchor.pageNumber}"}",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.onPrimaryContainer,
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
            }
        }

        // 2. Automatically Detected Shared Topics Across Indexed Files
        if (autoCrossFileLinks.isNotEmpty()) {
            item {
                SectionHeader(
                    icon = Icons.Rounded.Hub,
                    title = if (isAr) "مواضيع مشتركة مكتشفة تلقائياً عبر الملفات (${autoCrossFileLinks.size})"
                    else "Auto-Linked Shared Topics Across Files (${autoCrossFileLinks.size})"
                )
            }
            itemsIndexed(
                items = autoCrossFileLinks,
                key = { idx, link -> "kb_crosslink_${idx}_${link.conceptTitle.hashCode()}" }
            ) { _, link ->
                Card(
                    shape = RoundedCornerShape(16.dp),
                    border = studioHairlineBorder(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            BilingualInlineText(
                                rawText = link.conceptTitle,
                                language = language,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.weight(1f)
                            )
                            Surface(
                                color = MaterialTheme.colorScheme.tertiaryContainer,
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Text(
                                    text = if (isAr) "${link.occurrences.size} ملفات" else "${link.occurrences.size} files",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                )
                            }
                        }

                        link.occurrences.forEach { occ ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        onNavigateToSourceAnchor(
                                            PdfSourceAnchor(
                                                documentName = occ.fileName,
                                                pageNumber = occ.firstPage,
                                                exactQuote = occ.topicTitle,
                                                extractedText = occ.summarySnippet
                                            )
                                        )
                                    }
                            ) {
                                Column(
                                    modifier = Modifier.padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            Icons.Rounded.PictureAsPdf,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(15.dp)
                                        )
                                        Text(
                                            text = occ.fileName.removeSuffix(".pdf"),
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Text(
                                            text = if (isAr) "ص ${occ.firstPage}" else "p.${occ.firstPage}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    if (occ.summarySnippet.isNotBlank()) {
                                        BilingualInlineText(
                                            rawText = occ.summarySnippet,
                                            language = language,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }

                        OutlinedButton(
                            onClick = { onTeachSharedTopic(link.conceptTitle) },
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Icon(Icons.Rounded.School, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (isAr) "شرح الفكرة المترابطة بعمق" else "Teach Connected Idea Deeply")
                        }
                    }
                }
            }
        }

        if (aiCrossFileRelations.isEmpty() && autoCrossFileLinks.isEmpty() && !isBuilding) {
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
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            Icons.Rounded.Hub,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(40.dp)
                        )
                        Text(
                            text = if (isAr) {
                                "لا توجد روابط محللة بين ملفات المادة بعد. اضغط على «تحليل وربط الأفكار بين الملفات» لاكتشاف كل الأفكار المترابطة بين الملفات وربطها بالصفحات."
                            } else {
                                "No cross-file connections analyzed yet. Tap «Analyze Cross-File Connections» above to discover and link shared ideas across your subject files."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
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
