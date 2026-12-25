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
import com.example.domain.background.DocumentPipelineSnapshot
import com.example.domain.intelligence.KnowledgeBaseViewModels
import com.example.domain.pdf.PdfSourceNavigator
import com.example.domain.rag.PdfSourceAnchor
import com.example.ui.components.knowledge.KnowledgeBaseScopeBar
import com.example.ui.components.knowledge.KnowledgeCoverageSection
import com.example.ui.components.knowledge.KnowledgeRelatedSection
import com.example.ui.components.knowledge.KnowledgeSummaryTreeSection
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
    pipelineSnapshots: List<DocumentPipelineSnapshot> = emptyList(),
    isExplicitAllFilesScope: Boolean = false,
    onSelectScopeFile: ((String?) -> Unit)? = null,
    onOpenSmartTeacher: (() -> Unit)? = null,
    onOpenExams: (() -> Unit)? = null,
    onAskSmartTeacherForTopic: ((topicTitle: String, pageNumber: Int?) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val isAr = language == AppLanguage.AR
    var activeSubTab by rememberSaveable { mutableStateOf(KnowledgeSubTab.CONNECTED_IDEAS) }
    var localScopeFileId by rememberSaveable(subjectId, selectedPdfFileId) { mutableStateOf(selectedPdfFileId) }
    var localExplicitAllFiles by rememberSaveable(subjectId, isExplicitAllFilesScope) { mutableStateOf(isExplicitAllFilesScope) }
    val effectiveScopeFileId = if (onSelectScopeFile != null) {
        if (isExplicitAllFilesScope) null else selectedPdfFileId
    } else {
        if (localExplicitAllFiles) null else localScopeFileId
    }
    val effectiveIsAllFiles = if (onSelectScopeFile != null) isExplicitAllFilesScope else localExplicitAllFiles
    val handleSelectScopeFile: (String?) -> Unit = { nextFileId ->
        if (onSelectScopeFile != null) {
            onSelectScopeFile(nextFileId)
        } else {
            if (nextFileId == null) {
                localExplicitAllFiles = true
                localScopeFileId = null
            } else {
                localExplicitAllFiles = false
                localScopeFileId = nextFileId
                onSelectPdfFile?.invoke(nextFileId)
            }
        }
    }
    val resolvedKbScopeKey = remember(subjectId, effectiveScopeFileId) {
        com.example.data.local.KnowledgeBasePositionEntity.buildScopeKey(subjectId, effectiveScopeFileId)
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
                effectiveScopeFileId,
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

    val subjectScopedFiles = remember(subjectId, pdfFiles) {
        if (subjectId.isBlank()) pdfFiles else pdfFiles.filter { it.subjectId == subjectId }
    }
    val scopedFiles = remember(subjectId, pdfFiles, effectiveScopeFileId, effectiveIsAllFiles) {
        KnowledgeBaseViewModels.filterScopedFiles(
            subjectId = subjectId,
            pdfFiles = pdfFiles,
            scopeFileId = effectiveScopeFileId,
            isExplicitAllFiles = effectiveIsAllFiles
        )
    }
    val scopedFileIds = remember(scopedFiles) { scopedFiles.map { it.id }.toSet() }
    val relationGraph = remember(
        subjectId,
        pdfFiles,
        documentIntelligenceState.knowledgeTopics,
        knowledgeBase,
        effectiveScopeFileId,
        effectiveIsAllFiles
    ) {
        KnowledgeBaseViewModels.buildRelationGraph(
            subjectId = subjectId,
            pdfFiles = pdfFiles,
            topics = documentIntelligenceState.knowledgeTopics,
            knowledgeBase = knowledgeBase,
            scopeFileId = effectiveScopeFileId,
            isExplicitAllFiles = effectiveIsAllFiles
        )
    }
    val summaryConceptTree = remember(
        subjectId,
        knowledgeBase,
        documentIntelligenceState.knowledgeTopics,
        pdfFiles,
        effectiveScopeFileId,
        effectiveIsAllFiles
    ) {
        KnowledgeBaseViewModels.buildSummaryConceptTree(
            subjectId = subjectId,
            knowledgeBase = knowledgeBase,
            topics = documentIntelligenceState.knowledgeTopics,
            pdfFiles = pdfFiles,
            scopeFileId = effectiveScopeFileId,
            isExplicitAllFiles = effectiveIsAllFiles
        )
    }
    val coverageSummaries = remember(
        subjectId,
        pdfFiles,
        documentIntelligenceState.coverages,
        pipelineSnapshots,
        effectiveScopeFileId,
        effectiveIsAllFiles
    ) {
        KnowledgeBaseViewModels.buildCoverageSummaries(
            subjectId = subjectId,
            pdfFiles = pdfFiles,
            coverages = documentIntelligenceState.coverages,
            pipelineSnapshots = pipelineSnapshots,
            scopeFileId = effectiveScopeFileId,
            isExplicitAllFiles = effectiveIsAllFiles
        )
    }
    val hasCoverageGaps = remember(coverageSummaries) {
        coverageSummaries.any {
            it.status != com.example.domain.intelligence.CoverageFileStatus.COMPLETED
        }
    }
    val relatedEdgesCount = relationGraph.edges.size
    val askTeacherHandler: (String, Int?) -> Unit = remember(onAskSmartTeacherForTopic, onTeachTopicDeeply, effectiveScopeFileId) {
        { topicTitle, pageNumber ->
            if (onAskSmartTeacherForTopic != null) {
                onAskSmartTeacherForTopic(topicTitle, pageNumber)
            } else {
                onTeachTopicDeeply(topicTitle, null, effectiveScopeFileId, false)
            }
        }
    }

    val totalTopicsCount = remember(summaryConceptTree, documentIntelligenceState.knowledgeTopics, subjectId, scopedFileIds) {
        val scopedTopics = documentIntelligenceState.knowledgeTopics.count {
            (subjectId.isBlank() || it.subjectId == subjectId) &&
                (scopedFileIds.isEmpty() || it.documentId in scopedFileIds)
        }
        if (scopedTopics > 0) scopedTopics else summaryConceptTree.sumOf { 1 + it.children.size }
    }
    val completedCoverageCount = remember(coverageSummaries) {
        coverageSummaries.count { it.status == com.example.domain.intelligence.CoverageFileStatus.COMPLETED }
    }

    Column(modifier = modifier.fillMaxSize()) {
        // Unified Knowledge Base | قاعدة المعرفة header strip consolidating all 4 pillars
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("knowledge_base_unified_header")
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Hub,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isAr) "قاعدة المعرفة الموحّدة" else "Knowledge Base",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (isAr) {
                            "${scopedFiles.size} ملف · $totalTopicsCount موضوع · $relatedEdgesCount رابط · تغطية $completedCoverageCount/${coverageSummaries.size}"
                        } else {
                            "${scopedFiles.size} files · $totalTopicsCount topics · $relatedEdgesCount links · $completedCoverageCount/${coverageSummaries.size} covered"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))

        // Canonical 4-area Knowledge Base navigation: Related, Summary, Knowledge Map, Coverage
        val subTabs = listOf(
            Triple(
                KnowledgeSubTab.CONNECTED_IDEAS,
                if (relatedEdgesCount > 0) {
                    if (isAr) "مترابطة ($relatedEdgesCount)" else "Related ($relatedEdgesCount)"
                } else {
                    if (isAr) "مترابطة" else "Related"
                },
                "knowledge_subtab_connected_ideas" to Icons.Rounded.Hub
            ),
            Triple(
                KnowledgeSubTab.SUMMARY,
                if (totalTopicsCount > 0) {
                    if (isAr) "الملخص ($totalTopicsCount)" else "Summary ($totalTopicsCount)"
                } else {
                    if (isAr) "الملخص" else "Summary"
                },
                "knowledge_subtab_summary" to Icons.AutoMirrored.Rounded.MenuBook
            ),
            Triple(
                KnowledgeSubTab.MAP,
                if (isAr) "خريطة المعرفة" else "Knowledge Map",
                "knowledge_subtab_map" to Icons.Rounded.AccountTree
            ),
            Triple(
                KnowledgeSubTab.COVERAGE,
                if (coverageSummaries.isNotEmpty()) {
                    if (isAr) "التغطية ($completedCoverageCount/${coverageSummaries.size})" else "Coverage ($completedCoverageCount/${coverageSummaries.size})"
                } else {
                    if (isAr) "التغطية" else "Coverage"
                },
                "knowledge_subtab_coverage" to if (hasCoverageGaps) Icons.Rounded.WarningAmber else Icons.Rounded.Verified
            )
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

        // Shared scope filter + cross-destination links visible across all 4 Knowledge Base areas
        KnowledgeBaseScopeBar(
            isArabic = isAr,
            subjectFiles = subjectScopedFiles,
            selectedScopeFileId = effectiveScopeFileId,
            isExplicitAllFiles = effectiveIsAllFiles,
            onSelectScopeFile = handleSelectScopeFile,
            onOpenSmartTeacher = onOpenSmartTeacher,
            onOpenExams = onOpenExams
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f))

        when (activeSubTab) {
            KnowledgeSubTab.MAP -> InteractiveKnowledgeMapSection(
                state = documentIntelligenceState,
                language = language,
                hasFiles = hasFiles,
                pdfFiles = subjectScopedFiles.ifEmpty { pdfFiles },
                selectedPdfFileId = effectiveScopeFileId ?: selectedPdfFileId,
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
                onSelectPdfFile = { nextId -> handleSelectScopeFile(nextId) },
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

            // Area 1: RELATED — Interactive relationship graph + list fallback
            KnowledgeSubTab.CONNECTED_IDEAS -> KnowledgeRelatedSection(
                isArabic = isAr,
                graph = relationGraph,
                isBuilding = isBuilding,
                hasMultipleFiles = subjectScopedFiles.size >= 2,
                onAnalyzeRelations = { onBuildClick(knowledgeBase != null) },
                onOpenSource = { fileName, page -> onJumpToCitation(fileName, page) },
                onAskSmartTeacher = askTeacherHandler,
                modifier = Modifier.weight(1f)
            )

            // Area 2: SUMMARY — Hierarchical expandable concept tree
            KnowledgeSubTab.SUMMARY -> KnowledgeSummaryTreeSection(
                isArabic = isAr,
                treeNodes = summaryConceptTree,
                isBuilding = isBuilding,
                hasFiles = subjectScopedFiles.isNotEmpty(),
                onBuildOrRebuild = { onBuildClick(knowledgeBase != null) },
                onOpenSource = { fileName, page -> onJumpToCitation(fileName, page) },
                onAskSmartTeacher = askTeacherHandler,
                modifier = Modifier.weight(1f)
            )

            // Area 4: COVERAGE — Truthful per-file indexing transparency
            KnowledgeSubTab.COVERAGE -> KnowledgeCoverageSection(
                isArabic = isAr,
                summaries = coverageSummaries,
                isRunningOcr = isRunningOcr,
                onResumeIndexing = { docId ->
                    activeSubTab = KnowledgeSubTab.MAP
                    onBuildOrResumeKnowledgeMap(docId, false)
                },
                onReprocessFile = { docId ->
                    activeSubTab = KnowledgeSubTab.MAP
                    onBuildOrResumeKnowledgeMap(docId, true)
                },
                onRunRemainingOcr = onRunRemainingOcr,
                modifier = Modifier.weight(1f)
            )
        }
    }
}
