package com.example.ui.components

import androidx.compose.ui.draw.rotate
import com.example.ui.components.KnowraAlert as AlertDialog
import kotlinx.coroutines.launch
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.material.icons.rounded.Image
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.History
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import com.example.ui.components.KnowraMenu as DropdownMenu
import com.example.ui.components.KnowraMenuItem as DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.TextButton
import com.example.core.AppLanguage
import com.example.core.StudyStrings
import com.example.data.ai.GeminiModelOption
import com.example.data.ai.TutorTeachingStyle
import com.example.data.local.PdfChunkEntity
import com.example.data.local.PdfFileEntity
import com.example.data.local.PdfPageEntity
import com.example.data.local.TutorConversation
import com.example.data.remote.StudyFlashcard
import com.example.data.remote.TutorChatMessage
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Style
import androidx.compose.material3.minimumInteractiveComponentSize
import com.example.domain.assistant.AssistantSmartActionKind
import com.example.domain.assistant.CentralAssistantOrchestrator
import com.example.domain.assistant.CentralAssistantRequest
import com.example.domain.assistant.CentralAssistantResponse
import com.example.domain.assistant.CentralAssistantSourceCitation
import com.example.domain.assistant.EvidenceSufficiencyAssessment
import com.example.domain.assistant.SmartTeacherAction
import com.example.domain.assistant.SmartTeacherEngine
import com.example.domain.assistant.StructuredQaItem
import com.example.domain.core.AssistantIntentKind
import com.example.domain.core.KnowledgeQueryScope
import com.example.domain.pdf.PdfSourceNavigator
import com.example.domain.rag.PdfSourceAnchor
import com.example.domain.study.RecallQuality
import com.example.ui.components.tutor.SmartTeacherFlashcardReviewDialog
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.ScholarRadius
import com.example.ui.theme.ScholarSizes
import com.example.ui.theme.scholarColors
import com.example.ui.theme.studioHairlineBorder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Reading-first AI Study Tutor Pane.
 *
 * Decluttered Layout:
 * - Single slim top control bar consolidating Scope picker dropdown, Teaching Style dropdown,
 *   and 1-tap "Explain Page X" pill (replacing 3 stacked chip rows).
 * - Unobstructed, generous vertical chat stream for comfortable reading.
 * - Quick prompt suggestions collapsed into a compact `✨` toggle in the composer
 *   (auto-visible only when the conversation is empty).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AiTutorPane(
    strings: StudyStrings,
    language: AppLanguage = AppLanguage.AR,
    teachingStyle: TutorTeachingStyle = TutorTeachingStyle.SIMPLE,
    onSelectTeachingStyle: (TutorTeachingStyle) -> Unit = {},
    pdfFiles: List<PdfFileEntity>,
    pdfPages: List<PdfPageEntity> = emptyList(),
    pdfChunks: List<PdfChunkEntity> = emptyList(),
    activePdfFile: PdfFileEntity? = null,
    currentPdfPageNumber: Int = 1,
    scopeFileId: String?,
    selectedSnippet: String,
    messages: List<TutorChatMessage>,
    streamingReply: String?,
    isResponding: Boolean,
    errorMessage: String?,
    onSelectScopeFile: (String?) -> Unit,
    onClearSnippet: () -> Unit,
    onSendQuestion: (String) -> Unit,
    onSendImage: ((String, ByteArray) -> Unit)? = null,
    onAskAboutVisiblePdfPage: () -> Unit = {},
    onJumpToCitation: (fileName: String, pageNumber: Int) -> Unit,
    onNavigateToSourceAnchor: ((PdfSourceAnchor) -> Unit)? = null,
    onOpenAiEngineClick: (() -> Unit)? = null,
    onRetryLastQuestion: (() -> Unit)? = null,
    onClearChat: (() -> Unit)? = null,
    hasActiveAiMemory: Boolean = false,
    onOpenAiMemoryClick: (() -> Unit)? = null,
    conversations: List<TutorConversation> = emptyList(),
    activeConversationId: String? = null,
    hasOlderMessages: Boolean = false,
    onSelectConversation: (String) -> Unit = {},
    onNewConversation: () -> Unit = {},
    onRenameConversation: (String, String) -> Unit = { _, _ -> },
    onTogglePinConversation: (String, Boolean) -> Unit = { _, _ -> },
    onDeleteConversation: (String) -> Unit = {},
    onLoadOlderMessages: () -> Unit = {},
    structuredResponsesByMsgKey: Map<String, CentralAssistantResponse> = emptyMap(),
    onSaveQaAsFlashcard: (StructuredQaItem) -> Unit = {},
    onSmartAction: (AssistantSmartActionKind, CentralAssistantResponse) -> Unit = { _, _ -> },
    isExplicitAllFilesScope: Boolean = false,
    flashcards: List<StudyFlashcard> = emptyList(),
    weakTopicsCount: Int = 0,
    onSendSmartTeacherPrompt: (prompt: String, intent: AssistantIntentKind, styleOverride: TutorTeachingStyle?) -> Unit = { q, _, _ ->
        onSendQuestion(q)
    },
    onSaveAllFlashcards: ((List<StructuredQaItem>) -> Unit)? = null,
    onRateFlashcardSm2: (cardId: String, quality: RecallQuality) -> Unit = { _, _ -> },
    modifier: Modifier = Modifier
) {
    val photoContext = androidx.compose.ui.platform.LocalContext.current
    val photoScope = androidx.compose.runtime.rememberCoroutineScope()
    var attached by remember { mutableStateOf<ByteArray?>(null) }
    var loadingPhoto by remember { mutableStateOf(false) }
    val arPhoto = language == AppLanguage.AR
    val picker = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) photoScope.launch {
            loadingPhoto = true
            try {
                attached = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    readTutorPhoto(photoContext, uri)
                }
                if (attached == null) android.widget.Toast.makeText(photoContext,
                    if (arPhoto) "تعذر فتح الصورة" else com.example.core.uiLabel("Could not open image"), android.widget.Toast.LENGTH_SHORT).show()
            } finally { loadingPhoto = false }
        }
    }
    var inputText by remember { mutableStateOf("") }
    var showScopeMenu by remember { mutableStateOf(false) }
    var showStyleMenu by remember { mutableStateOf(false) }
    var showQuickPrompts by remember { mutableStateOf(false) }
    var showFlashcardReviewDialog by remember { mutableStateOf(false) }
    var showClearChatDialog by remember { mutableStateOf(false) }
    var showConversationsDialog by remember { mutableStateOf(false) }
    // Keep long page-by-page study sessions silky smooth by rendering the latest window first
    var visibleMessageWindow by remember(activeConversationId) { mutableIntStateOf(DEFAULT_VISIBLE_CHAT_WINDOW) }
    val listState = rememberLazyListState()
    val activeConversation = remember(conversations, activeConversationId) {
        conversations.firstOrNull { it.id == activeConversationId } ?: conversations.firstOrNull()
    }

    val isAr = language == AppLanguage.AR
    val replyExport = rememberStudyExport("Teacher", isAr)
    val subjectIdForScope = remember(pdfFiles, activePdfFile) {
        activePdfFile?.subjectId ?: pdfFiles.firstOrNull()?.subjectId.orEmpty()
    }
    val effectiveScopeFileId = remember(scopeFileId, activePdfFile?.id, isExplicitAllFilesScope, pdfFiles) {
        SmartTeacherEngine.resolveEffectiveScopeFileId(
            scopeFileId = scopeFileId,
            selectedPdfFileId = activePdfFile?.id,
            isExplicitAllFilesScope = isExplicitAllFilesScope,
            subjectFileIds = pdfFiles.map { it.id }.toSet()
        )
    }
    val effectiveScopeFile = remember(effectiveScopeFileId, pdfFiles) {
        effectiveScopeFileId?.let { id -> pdfFiles.firstOrNull { it.id == id } }
    }
    val selectedScopeName = remember(effectiveScopeFile, isExplicitAllFilesScope, isAr) {
        when {
            isExplicitAllFilesScope -> if (isAr) "كل ملفات المادة" else com.example.core.uiLabel("All files")
            effectiveScopeFile != null -> effectiveScopeFile.displayName
            else -> if (isAr) "لا يوجد ملف" else com.example.core.uiLabel("No file")
        }
    }
    val indexCoverage = remember(pdfFiles, pdfPages, effectiveScopeFileId, subjectIdForScope) {
        if (subjectIdForScope.isBlank()) null
        else SmartTeacherEngine.assessDocumentIndexCoverage(
            files = pdfFiles,
            pages = pdfPages,
            effectiveScopeFileId = effectiveScopeFileId,
            subjectId = subjectIdForScope
        )
    }
    val unmasteredCardsCount = remember(flashcards) { flashcards.count { !it.mastered } }
    val lastTutorIntent = remember(messages, structuredResponsesByMsgKey) {
        val lastTutor = messages.lastOrNull { it.senderRole == "TUTOR" }
        lastTutor?.let { msg ->
            structuredResponsesByMsgKey[msg.content.trim().take(120)]?.intent
                ?: CentralAssistantOrchestrator.classifyIntent(msg.content)
        }
    }
    val contextualFollowUps = remember(
        language,
        lastTutorIntent,
        effectiveScopeFile?.displayName,
        currentPdfPageNumber,
        indexCoverage?.isPartial,
        unmasteredCardsCount,
        weakTopicsCount
    ) {
        SmartTeacherEngine.buildContextualFollowUps(
            language = language,
            lastIntent = lastTutorIntent,
            activeFileName = effectiveScopeFile?.displayName,
            currentPageNumber = currentPdfPageNumber,
            isPartialCoverage = indexCoverage?.isPartial == true,
            dueFlashcardsCount = unmasteredCardsCount,
            weakTopicsCount = weakTopicsCount
        )
    }

    val effectiveNavigateToAnchor: (PdfSourceAnchor) -> Unit = remember(onNavigateToSourceAnchor, onJumpToCitation) {
        onNavigateToSourceAnchor ?: { anchor ->
            onJumpToCitation(anchor.documentName, anchor.pageNumber)
        }
    }

    val hiddenEarlierCount = (messages.size - visibleMessageWindow).coerceAtLeast(0)
    val visibleMessages = remember(messages, visibleMessageWindow) {
        if (messages.size <= visibleMessageWindow) messages
        else messages.subList(messages.size - visibleMessageWindow, messages.size)
    }

    // Keep parsed cards across lazy row disposal, scoped to this conversation and file list.
    val historyCards = remember(activeConversationId, language, pdfFiles) {
        android.util.LruCache<TutorChatMessage, Pair<TutorChatMessage, CentralAssistantResponse?>>(32)
    }
    val newestMessageKey = messages.lastOrNull()?.id
    LaunchedEffect(newestMessageKey, isResponding) {
        val totalItems = visibleMessages.size +
            (if (hiddenEarlierCount > 0 || hasOlderMessages) 1 else 0) +
            (if (isResponding || !streamingReply.isNullOrBlank()) 1 else 0)
        if (totalItems > 0 && !listState.isScrollInProgress) {
            val target = totalItems - 1
            if (kotlin.math.abs(target - listState.firstVisibleItemIndex) > 4) listState.scrollToItem(target)
            else listState.animateScrollToItem(target)
        }
    }

    LaunchedEffect(activeConversationId, hiddenEarlierCount, hasOlderMessages, messages.size) {
        if (hiddenEarlierCount > 0 || hasOlderMessages) {
            androidx.compose.runtime.snapshotFlow {
                listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0 &&
                    listState.isScrollInProgress
            }.collect { atTop ->
                if (atTop) {
                    visibleMessageWindow += DEFAULT_VISIBLE_CHAT_WINDOW
                    if (hiddenEarlierCount == 0) onLoadOlderMessages()
                }
            }
        }
    }

    var showAiOptionsMenu by remember { mutableStateOf(false) }

    Column(modifier = modifier.fillMaxSize()) {
        // ULTRA-SLIM AI CONTEXT BAR (Conversations switcher + Options + 1-tap Explain Page pill)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 2.dp).readerEntrance(activeConversation?.title),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Conversation History Switcher + New Chat Quick Action
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = readerSurface,
                border = studioHairlineBorder(0.6f),
                modifier = Modifier
                    .weight(1f, fill = false)
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(16.dp))
                    .clickable { showConversationsDialog = true }
                    .testTag("tutor_conversations_button")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = ReaderIcons.Chat,
                        contentDescription = if (isAr) "سجل المحادثات" else com.example.core.uiLabel("Conversations"),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(19.dp)
                    )
                    Text(
                        text = activeConversation?.title?.takeIf { it.isNotBlank() }
                            ?: if (isAr) "محادثة جديدة" else com.example.core.uiLabel("New Chat"),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (conversations.size > 1) {
                        Text(
                            text = "(${conversations.size})",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(16.dp))
                    .clickable(enabled = !isResponding) { onNewConversation() }
                    .testTag("tutor_new_conversation_button")
            ) {
                Icon(
                    imageVector = ReaderIcons.NewChat,
                    contentDescription = if (isAr) "محادثة جديدة" else com.example.core.uiLabel("New Conversation"),
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(6.dp).size(16.dp)
                )
            }

            // Grouped AI Options Button (Scope + Teaching Style + AI Memory + Clear Chat)
            Box {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = readerSurface,
                    border = studioHairlineBorder(0.6f),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { showAiOptionsMenu = true }
                        .testTag("tutor_options_menu_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = ReaderIcons.Tune,
                            contentDescription = if (isAr) "خيارات المساعد الذكي" else com.example.core.uiLabel("AI Options"),
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(19.dp)
                        )
                        if (hasActiveAiMemory) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primary)
                            )
                        }
                    }
                }

                DropdownMenu(
                    expanded = showAiOptionsMenu,
                    onDismissRequest = { showAiOptionsMenu = false }
                ) {
                    DropdownMenuItem(
                        text = { Text(if (isAr) "مراجعة البطاقات ($unmasteredCardsCount)" else "${com.example.core.uiLabel("Review cards")} ($unmasteredCardsCount)") },
                        leadingIcon = { Icon(ReaderIcons.Copy, contentDescription = null) },
                        onClick = { showAiOptionsMenu = false; showFlashcardReviewDialog = true },
                        modifier = Modifier.testTag("tutor_flashcard_review_chip")
                    )
                    DropdownMenuItem(
                        text = {
                            Column {
                                Text(if (isAr) "أسلوب الشرح" else com.example.core.uiLabel("Teaching Style"), fontWeight = FontWeight.SemiBold)
                                Text(
                                    if (isAr) teachingStyle.arLabel else teachingStyle.enLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.secondary
                                )
                            }
                        },
                        leadingIcon = { Icon(ReaderIcons.Tune, contentDescription = null, modifier = Modifier.size(18.dp)) },
                        onClick = {
                            showAiOptionsMenu = false
                            showStyleMenu = true
                        },
                        modifier = Modifier.testTag("tutor_style_dropdown_button")
                    )
                    if (messages.isNotEmpty() && onClearChat != null) {
                        HorizontalDivider()
                        DropdownMenuItem(
                            text = {
                                Text(
                                    if (isAr) "مسح المحادثة الحالية" else com.example.core.uiLabel("Clear Chat"),
                                    color = MaterialTheme.colorScheme.error
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    ReaderIcons.Trash,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(18.dp)
                                )
                            },
                            enabled = !isResponding,
                            onClick = {
                                showAiOptionsMenu = false
                                showClearChatDialog = true
                            },
                            modifier = Modifier.testTag("tutor_clear_chat_button")
                        )
                    }
                }

                // Style sub-menu anchored to AI Options button
                DropdownMenu(
                    expanded = showStyleMenu,
                    onDismissRequest = { showStyleMenu = false }
                ) {
                    TutorTeachingStyle.entries.forEach { style ->
                        val isSelected = teachingStyle == style
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = if (isAr) style.arLabel else style.enLabel,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                                )
                            },
                            trailingIcon = if (isSelected) {
                                { Icon(ReaderIcons.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                            } else null,
                            onClick = {
                                onSelectTeachingStyle(style)
                                showStyleMenu = false
                            },
                            modifier = Modifier.testTag("tutor_style_${style.name.lowercase()}")
                        )
                    }
                }
            }

            // 1-Tap Explain Visible PDF Page Pill
            if (activePdfFile != null) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.85f),
                    border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.35f)),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(16.dp))
                        .clickable(enabled = !isResponding) { onAskAboutVisiblePdfPage() }
                        .testTag("tutor_ask_visible_pdf_page_chip")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = ReaderIcons.ScanText,
                            contentDescription = if (isAr) "محتوى الصفحة الظاهرة" else com.example.core.uiLabel("Visible PDF Page Context"),
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = if (isAr) "اشرح ص $currentPdfPageNumber" else "${com.example.core.uiLabel("Explain p")}.$currentPdfPageNumber",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            maxLines = 1
                        )
                    }
                }
            }
        }

        ScholarHairlineDivider()

        // Explicit File Scope + Flashcards Review bar (single glanceable context strip)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(modifier = Modifier.weight(1f)) {
                Surface(
                    shape = RoundedCornerShape(ScholarRadius.sm),
                    color = if (isExplicitAllFilesScope) {
                        MaterialTheme.colorScheme.secondaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerLow
                    },
                    border = studioHairlineBorder(0.6f),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(ScholarRadius.sm))
                        .clickable { showScopeMenu = true }
                        .testTag("tutor_scope_chip")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = ReaderIcons.FolderOpen,
                            contentDescription = if (isAr) "نطاق الملفات" else com.example.core.uiLabel("File Scope"),
                            tint = if (isExplicitAllFilesScope) MaterialTheme.colorScheme.onSecondaryContainer
                            else MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = selectedScopeName,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isExplicitAllFilesScope) MaterialTheme.colorScheme.onSecondaryContainer
                            else MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Icon(
                            imageVector = Icons.Rounded.KeyboardArrowDown,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                DropdownMenu(
                    expanded = showScopeMenu,
                    onDismissRequest = { showScopeMenu = false }
                ) {
                    pdfFiles.forEach { file ->
                        val isSelected = !isExplicitAllFilesScope && effectiveScopeFileId == file.id
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = file.displayName,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.Description,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                            },
                            trailingIcon = if (isSelected) {
                                { Icon(ReaderIcons.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                            } else null,
                            onClick = {
                                onSelectScopeFile(file.id)
                                showScopeMenu = false
                            },
                            modifier = Modifier.testTag("tutor_scope_file_${file.id}")
                        )
                    }
                    if (pdfFiles.isNotEmpty()) {
                        HorizontalDivider()
                    }
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = if (isAr) "كل ملفات هذه المادة" else com.example.core.uiLabel("All files in this subject"),
                                fontWeight = if (isExplicitAllFilesScope) FontWeight.Bold else FontWeight.Normal
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = ReaderIcons.FolderOpen,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        trailingIcon = if (isExplicitAllFilesScope) {
                            { Icon(ReaderIcons.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                        } else null,
                        onClick = {
                            onSelectScopeFile(null)
                            showScopeMenu = false
                        },
                        modifier = Modifier.testTag("tutor_scope_all_files_item")
                    )
                }
            }

        }

        // Honest Extraction/Indexing Coverage Notice (shown only when partial or empty)
        if (indexCoverage != null && (indexCoverage.isEmpty || indexCoverage.isPartial)) {
            Surface(
                shape = RoundedCornerShape(ScholarRadius.sm),
                color = MaterialTheme.scholarColors.warningContainer,
                border = BorderStroke(0.6.dp, MaterialTheme.scholarColors.warning.copy(alpha = 0.35f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 2.dp)
                    .testTag("tutor_coverage_warning_banner")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Info,
                        contentDescription = null,
                        tint = MaterialTheme.scholarColors.warning,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = indexCoverage.notice(isAr),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.scholarColors.warning,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        // Unobstructed Chat Reading Stream (windowed so long page-by-page chats stay ultra-fast!)
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.weight(1f)
        ) {
            if (messages.isEmpty() && !isResponding && streamingReply.isNullOrBlank()) {
                item(key = "tutor_welcome_card") {
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(ScholarRadius.lg),
                        border = studioHairlineBorder(0.78f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    ReaderIcons.Prompt,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = strings.aiTutor,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Text(
                            text = if (isAr) "اسأل عن الملف أو اختر صفحة لشرحها." else "${com.example.core.uiLabel("Ask about the file or pick a page to explain")}.",
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                }
            }

            if (hiddenEarlierCount > 0 || hasOlderMessages) {
                item(key = "load_earlier_messages_pill") {
                    Box(
                        modifier = Modifier.fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            border = studioHairlineBorder(0.6f),
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .clickable {
                                    if (hiddenEarlierCount > 0) {
                                        visibleMessageWindow += DEFAULT_VISIBLE_CHAT_WINDOW
                                    } else {
                                        visibleMessageWindow += DEFAULT_VISIBLE_CHAT_WINDOW
                                        onLoadOlderMessages()
                                    }
                                }
                                .testTag("tutor_show_earlier_messages_button")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.History,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(15.dp)
                                )
                                Text(
                                    text = if (hiddenEarlierCount > 0) {
                                        if (isAr) "عرض الرسائل الأقدم (+$hiddenEarlierCount)"
                                        else "${com.example.core.uiLabel("Show earlier messages")} (+$hiddenEarlierCount)"
                                    } else {
                                        if (isAr) "تحميل رسائل أقدم من السجل"
                                        else com.example.core.uiLabel("Load earlier history")
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            }

            items(visibleMessages, contentType = { it.senderRole }, key = { it.id.ifBlank { "${it.createdAt}_${it.content.hashCode()}" } }) { stored ->
                val (msg, structured) = remember(historyCards, stored) {
                    if (stored.senderRole != "TUTOR") stored to null
                    else historyCards.get(stored) ?: run {
                        val formatted = stored.copy(
                            content = com.example.domain.assistant.AcademicResponseFormatter.directOpening(stored.content)
                        )
                        (formatted to hydrateStructuredCardFromHistory(formatted, language, pdfFiles))
                            .also { historyCards.put(stored, it) }
                    }
                }
                var collapsed by rememberSaveable(msg.id) { mutableStateOf(false) }
                if (msg.senderRole == "TUTOR" && msg.content.isNotBlank()) Row(
                    Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(strings.aiTutor, style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
                    TextButton(
                        enabled = replyExport.enabled,
                        modifier = Modifier.testTag("tutor_export_pdf_${msg.id}"),
                        onClick = {
                            val answer = msg.content
                            val citations = msg.citations
                            replyExport.launch {
                                val references = citations.mapNotNull { PdfSourceAnchor.fromStorageString(it) }
                                    .filter { it.pageNumber > 0 }
                                    .map { it.documentName + (if (isAr) " · ص " else " · p. ") + it.pageNumber }
                                com.example.domain.pdf.StudyTextPdf(
                                    if (isAr) "رد المعلّم" else com.example.core.uiLabel("Teacher reply"), answer, isAr, references
                                )
                            }
                        }
                    ) { Text(if (isAr) "حفظ PDF" else com.example.core.uiLabel("Save PDF")) }
                    if (msg.content.length > 450 || msg.content.count { it == '\n' } >= 6) {
                        IconButton(onClick = { collapsed = !collapsed },
                            modifier = Modifier.size(48.dp).testTag("tutor_fold_${msg.id}")) {
                            Icon(if (collapsed) Icons.Rounded.KeyboardArrowDown else Icons.Rounded.KeyboardArrowUp,
                                if (collapsed) (if (isAr) "توسيع الرسالة" else com.example.core.uiLabel("Expand message"))
                                else (if (isAr) "طي الرسالة" else com.example.core.uiLabel("Collapse message")))
                        }
                    }
                }
                if (collapsed) {
                    Text(msg.content.replace('\n', ' '), maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp))
                } else {
                if (structured != null) {
                    CentralAssistantDynamicOutputCard(
                        response = structured,
                        isArabic = isAr,
                        onJumpToCitation = { cite ->
                            effectiveNavigateToAnchor(
                                PdfSourceAnchor(documentName = cite.fileName, pageNumber = cite.pageNumber)
                            )
                        },
                        onSaveQaAsFlashcard = onSaveQaAsFlashcard,
                        onSmartAction = onSmartAction,
                        onSaveAllFlashcards = onSaveAllFlashcards
                    )
                } else {
                    TutorMessageBubble(
                        message = msg,
                        language = language,
                        pdfFiles = pdfFiles,
                        pdfPages = pdfPages,
                        pdfChunks = pdfChunks,
                        onNavigateToSourceAnchor = effectiveNavigateToAnchor
                    )
                }
            }

            }
            // Lightweight single-shot progress card while Gemini generates the complete answer in background
            if (isResponding) {
                item(key = "tutor_generating_card") {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        shape = RoundedCornerShape(16.dp),
                        border = studioHairlineBorder(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("tutor_generating_indicator_card")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.2.dp
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = strings.aiTutor,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = if (isAr) {
                                        "جيميناي يجهّز الشرح الكامل في الخلفية وسيعرضه لك دفعة واحدة..."
                                    } else {
                                        "${com.example.core.uiLabel("Gemini is preparing the complete response and will display it all at once")}..."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            } else if (!streamingReply.isNullOrBlank()) {
                // Only displayed if a response was interrupted mid-way so user keeps any partial fallback text
                item(key = "tutor_partial_fallback_card") {
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(16.dp),
                        border = studioHairlineBorder(),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = strings.aiTutor,
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.error
                            )
                            BilingualEducationalText(
                                rawText = streamingReply,
                                language = language,
                                bodyStyle = MaterialTheme.typography.bodyMedium,
                                pdfFiles = pdfFiles,
                                pdfPages = pdfPages,
                                pdfChunks = pdfChunks,
                                groupSources = true,
                                onNavigateToSourceAnchor = effectiveNavigateToAnchor
                            )
                        }
                    }
                }
            }

            if (!errorMessage.isNullOrBlank()) {
                item(key = "tutor_error_card") {
                    AiActionableErrorCard(
                        message = errorMessage,
                        language = language,
                        onOpenAiEngineClick = onOpenAiEngineClick,
                        onRetry = if (!isResponding && messages.any { it.senderRole == "USER" }) onRetryLastQuestion else null
                    )
                }
            }
        }

        // Collapsible Contextual Learning Tools (replaces separate Study Methods tab)
        AnimatedVisibility(visible = showQuickPrompts && !isResponding) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 2.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                // Coherent integrated Study Methods actions (compact horizontal strip, never a wall of buttons)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    SmartTeacherAction.entries.filterNot { it == SmartTeacherAction.EXPLAIN_PAGE && activePdfFile != null }.forEach { action ->
                        AssistChip(
                            onClick = {
                                if (!isResponding) {
                                    showQuickPrompts = false
                                        val prompt = SmartTeacherEngine.buildActionPrompt(
                                            action = action,
                                            language = language,
                                            activeFileName = effectiveScopeFile?.displayName,
                                            currentPageNumber = currentPdfPageNumber,
                                            isExplicitAllFiles = isExplicitAllFilesScope
                                        )
                                        onSendSmartTeacherPrompt(prompt, action.intent, action.preferredStyle)
                                }
                            },
                            label = {
                                Text(
                                    text = action.label(isAr),
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1
                                )
                            },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("smart_teacher_action_${action.name.lowercase()}")
                        )
                    }
                }
            }
        }

        // Material-aware Follow-up Suggestions (compact, non-generic, only when chatting)
        if (messages.isNotEmpty() && !isResponding && contextualFollowUps.isNotEmpty() && showQuickPrompts) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 2.dp)
                    .testTag("tutor_followup_row"),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                contextualFollowUps.take(3).forEach { fu ->
                    AssistChip(
                        onClick = {
                            if (!isResponding) {
                                onSendSmartTeacherPrompt(fu.prompt, fu.intent, fu.styleOverride)
                            }
                        },
                        label = {
                            Text(
                                text = fu.label,
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1
                            )
                        },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("tutor_followup_${fu.id}")
                    )
                }
            }
        }

        // Selected PDF Snippet Banner
        if (selectedSnippet.isNotBlank()) {
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = strings.selectedSnippetLabel,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = selectedSnippet,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(onClick = onClearSnippet) {
                        Icon(Icons.Rounded.Close, contentDescription = strings.clearSnippet, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }

        // Clean Input Composer with subtle ✨ Quick Prompts toggle
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
                IconButton(
                    onClick = { showQuickPrompts = !showQuickPrompts },
                    modifier = Modifier
                        .size(ScholarSizes.minTouchTarget)
                        .testTag("tutor_toggle_quick_prompts_button")
                ) {
                    Icon(
                        imageVector = ReaderIcons.Prompt,
                        contentDescription = if (isAr) "اقتراحات سريعة" else com.example.core.uiLabel("Quick prompts"),
                        tint = if (showQuickPrompts) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
            if (onSendImage != null) {
                IconButton(enabled = !isResponding && !loadingPhoto, onClick = {
                    if (attached != null) attached = null else picker.launch("image/*")
                }, modifier = Modifier.testTag("tutor_attach_image")) {
                    if (loadingPhoto) androidx.compose.material3.CircularProgressIndicator(Modifier.size(18.dp))
                    else if (attached == null) Icon(ReaderIcons.Image, if (isAr) "إرفاق صورة" else com.example.core.uiLabel("Attach image"))
                    else {
                        val preview = remember(attached) {
                            val data = requireNotNull(attached)
                            android.graphics.BitmapFactory.decodeByteArray(data, 0, data.size,
                                android.graphics.BitmapFactory.Options().apply { inSampleSize = 8 })
                        }
                        if (preview != null) androidx.compose.foundation.Image(preview.asImageBitmap(),
                            if (isAr) "إزالة الصورة" else com.example.core.uiLabel("Remove photo"), Modifier.size(38.dp))
                    }
                }
            }
            OutlinedTextField(
                value = inputText,
                onValueChange = { inputText = it },
                placeholder = { Text(strings.tutorInputHint, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                maxLines = 3,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .weight(1f)
                    .testTag("tutor_question_input")
            )
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = if ((inputText.isNotBlank() || attached != null) && !loadingPhoto && !isResponding) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.surfaceVariant
            ) {
                IconButton(
                    onClick = {
                        val q = inputText.trim()
                        val photo = attached
                        if (photo != null && onSendImage != null && !isResponding) {
                            onSendImage(q.ifBlank { if (isAr) "اشرح الصورة المرفقة" else com.example.core.uiLabel("Explain the attached image") }, photo)
                            attached = null
                            inputText = ""
                        } else if (q.isNotEmpty() && !isResponding) {
                            inputText = ""
                            onSendQuestion(q)
                        }
                    },
                    enabled = (inputText.isNotBlank() || attached != null) && !loadingPhoto && !isResponding,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("tutor_send_button")
                ) {
                    Icon(
                        imageVector = ReaderIcons.Send,
                        modifier = Modifier.rotate(if (isAr) 180f else 0f).size(21.dp),
                        contentDescription = strings.send,
                        tint = if ((inputText.isNotBlank() || attached != null) && !loadingPhoto && !isResponding) MaterialTheme.colorScheme.onPrimary
                        else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }

    if (showClearChatDialog) {
        AlertDialog(
            onDismissRequest = { showClearChatDialog = false },
            shape = RoundedCornerShape(ScholarRadius.xl),
            containerColor = MaterialTheme.colorScheme.surface,
            title = {
                Text(if (isAr) "مسح رسائل المحادثة الحالية؟" else "${com.example.core.uiLabel("Clear Current Conversation")}?")
            },
            text = {
                Text(
                    if (isAr) {
                        "سيتم حذف رسائل هذه المحادثة فقط دون المساس بالمحادثات الأخرى أو ملفات الـ PDF."
                    } else {
                        "${com.example.core.uiLabel("This clears messages in the active conversation only without touching other conversations or your PDFs")}."
                    }
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showClearChatDialog = false
                        visibleMessageWindow = DEFAULT_VISIBLE_CHAT_WINDOW
                        onClearChat?.invoke()
                    },
                    modifier = Modifier.testTag("confirm_clear_tutor_chat_button")
                ) {
                    Text(if (isAr) "مسح المحادثة" else com.example.core.uiLabel("Clear Chat"))
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { showClearChatDialog = false }) {
                    Text(if (isAr) "إلغاء" else com.example.core.uiLabel("Cancel"))
                }
            }
        )
    }

    if (showConversationsDialog) {
        ConversationHistoryDialog(
            conversations = conversations,
            activeConversationId = activeConversationId,
            isAr = isAr,
            onDismiss = { showConversationsDialog = false },
            onSelect = { convId ->
                showConversationsDialog = false
                onSelectConversation(convId)
            },
            onCreateNew = {
                showConversationsDialog = false
                onNewConversation()
            },
            onRename = onRenameConversation,
            onTogglePin = onTogglePinConversation,
            onDelete = onDeleteConversation
        )
    }

    if (showFlashcardReviewDialog) {
        SmartTeacherFlashcardReviewDialog(
            flashcards = flashcards,
            isArabic = isAr,
            onRateCard = onRateFlashcardSm2,
            onDismiss = { showFlashcardReviewDialog = false }
        )
    }
}

private const val DEFAULT_VISIBLE_CHAT_WINDOW = 5

@Composable
private fun ConversationHistoryDialog(
    conversations: List<TutorConversation>,
    activeConversationId: String?,
    isAr: Boolean,
    onDismiss: () -> Unit,
    onSelect: (String) -> Unit,
    onCreateNew: () -> Unit,
    onRename: (String, String) -> Unit,
    onTogglePin: (String, Boolean) -> Unit,
    onDelete: (String) -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    var renameTarget by remember { mutableStateOf<TutorConversation?>(null) }
    var renameInput by remember { mutableStateOf("") }
    var deleteTarget by remember { mutableStateOf<TutorConversation?>(null) }

    val filtered = remember(conversations, searchQuery) {
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) conversations
        else conversations.filter { c ->
            c.title.lowercase().contains(q) ||
                c.lastMessagePreview.lowercase().contains(q) ||
                c.linkedDocumentName.lowercase().contains(q)
        }
    }

    val dateFormatter = remember { SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()) }

    AlertDialog(
        shape = RoundedCornerShape(24.dp),
        onDismissRequest = onDismiss,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (isAr) "سجل المحادثات" else com.example.core.uiLabel("Conversations"),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Button(
                    onClick = onCreateNew,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier.testTag("dialog_new_conversation_button")
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(if (isAr) "محادثة جديدة" else com.example.core.uiLabel("New Chat"), style = MaterialTheme.typography.labelMedium)
                }
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text(if (isAr) "ابحث في المحادثات..." else "${com.example.core.uiLabel("Search conversations")}...") },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("conversation_search_input")
                )

                if (filtered.isEmpty()) {
                    Text(
                        text = if (isAr) "لا توجد محادثات مطابقة بعد." else "${com.example.core.uiLabel("No matching conversations yet")}.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 12.dp)
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 360.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(filtered, key = { it.id }) { conv ->
                            val isActive = conv.id == activeConversationId
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (isActive) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                                else MaterialTheme.colorScheme.surfaceContainerLow,
                                border = if (isActive) BorderStroke(1.2.dp, MaterialTheme.colorScheme.primary)
                                else studioHairlineBorder(0.6f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { onSelect(conv.id) }
                                    .testTag("conversation_item_${conv.id}")
                            ) {
                                Column(
                                    modifier = Modifier.padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        if (conv.isPinned) {
                                            Icon(
                                                imageVector = Icons.Rounded.PushPin,
                                                contentDescription = if (isAr) "مثبّتة" else com.example.core.uiLabel("Pinned"),
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(14.dp)
                                            )
                                        }
                                        Text(
                                            text = conv.title.ifBlank { if (isAr) "محادثة بدون عنوان" else com.example.core.uiLabel("Untitled Conversation") },
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Text(
                                            text = dateFormatter.format(Date(conv.updatedAtMillis)),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    if (conv.lastMessagePreview.isNotBlank()) {
                                        Text(
                                            text = conv.lastMessagePreview,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = buildString {
                                                append(if (isAr) "${conv.messageCount} رسالة" else "${conv.messageCount} ${com.example.core.uiLabel("msgs")}")
                                                if (conv.linkedDocumentName.isNotBlank()) {
                                                    append(" • ")
                                                    append(conv.linkedDocumentName.take(24))
                                                }
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Row(horizontalArrangement = Arrangement.spacedBy(0.dp)) {
                                            IconButton(
                                                onClick = { onTogglePin(conv.id, !conv.isPinned) }
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.PushPin,
                                                    contentDescription = if (isAr) "تثبيت" else com.example.core.uiLabel("Pin"),
                                                    tint = if (conv.isPinned) MaterialTheme.colorScheme.primary
                                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                            IconButton(
                                                onClick = {
                                                    renameTarget = conv
                                                    renameInput = conv.title
                                                }
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Edit,
                                                    contentDescription = if (isAr) "إعادة تسمية" else com.example.core.uiLabel("Rename"),
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                            IconButton(
                                                onClick = { deleteTarget = conv }
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Delete,
                                                    contentDescription = if (isAr) "حذف" else com.example.core.uiLabel("Delete"),
                                                    tint = MaterialTheme.colorScheme.error,
                                                    modifier = Modifier.size(18.dp)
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
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(if (isAr) "إغلاق" else com.example.core.uiLabel("Close"))
            }
        }
    )

    renameTarget?.let { target ->
        AlertDialog(
            shape = RoundedCornerShape(24.dp),
            onDismissRequest = { renameTarget = null },
            title = { Text(if (isAr) "إعادة تسمية المحادثة" else com.example.core.uiLabel("Rename Conversation")) },
            text = {
                OutlinedTextField(
                    value = renameInput,
                    onValueChange = { renameInput = it },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val updated = renameInput.trim()
                        if (updated.isNotEmpty()) onRename(target.id, updated)
                        renameTarget = null
                    }
                ) {
                    Text(if (isAr) "حفظ" else com.example.core.uiLabel("Save"))
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { renameTarget = null }) {
                    Text(if (isAr) "إلغاء" else com.example.core.uiLabel("Cancel"))
                }
            }
        )
    }

    deleteTarget?.let { target ->
        AlertDialog(
            shape = RoundedCornerShape(24.dp),
            onDismissRequest = { deleteTarget = null },
            title = { Text(if (isAr) "حذف المحادثة؟" else "${com.example.core.uiLabel("Delete Conversation")}?") },
            text = {
                Text(
                    if (isAr) "سيتم حذف «${target.title}» وجميع رسائلها نهائياً."
                    else "${com.example.core.uiLabel("This permanently deletes")} \"${target.title}\" ${com.example.core.uiLabel("and all its messages")}."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDelete(target.id)
                        deleteTarget = null
                    }
                ) {
                    Text(if (isAr) "حذف" else com.example.core.uiLabel("Delete"))
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { deleteTarget = null }) {
                    Text(if (isAr) "إلغاء" else com.example.core.uiLabel("Cancel"))
                }
            }
        )
    }
}

@Composable
internal fun TutorQuestion(content: String, isAr: Boolean) {
    val pageLabel = remember(content) { SmartTeacherEngine.pageActionLabel(content) }
    if (pageLabel != null) {
        Text(pageLabel, modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            style = MaterialTheme.typography.bodyLarge)
        return
    }
    // Stored selections follow the question in TutorConversations.
    val split = content.lastIndexOf("\n\n> \"")
    val hasQuote = split > 0 && content.endsWith('"')
    val question = if (hasQuote) content.take(split) else content
    var expanded by rememberSaveable(content) { mutableStateOf(false) }
    var clipped by remember(content) { mutableStateOf(false) }
    Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
        Text(
            text = if (expanded) content else question,
            style = MaterialTheme.typography.bodyLarge,
            maxLines = if (expanded) Int.MAX_VALUE else 4,
            overflow = TextOverflow.Ellipsis,
            onTextLayout = { if (!expanded) clipped = it.hasVisualOverflow }
        )
        if (hasQuote || clipped || expanded) {
            TextButton(onClick = { expanded = !expanded }, modifier = Modifier.testTag("question_details")) {
                Text(
                    when {
                        expanded -> if (isAr) "عرض أقل" else com.example.core.uiLabel("Show less")
                        hasQuote && !clipped -> if (isAr) "عرض المقتطف" else com.example.core.uiLabel("Show excerpt")
                        else -> if (isAr) "عرض الكل" else com.example.core.uiLabel("Show more")
                    },
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
        }
    }
}

@Composable
private fun TutorMessageBubble(
    message: TutorChatMessage,
    language: AppLanguage,
    pdfFiles: List<PdfFileEntity>,
    pdfPages: List<PdfPageEntity>,
    pdfChunks: List<PdfChunkEntity>,
    onNavigateToSourceAnchor: (PdfSourceAnchor) -> Unit
) {
    val isUser = message.senderRole == "USER"
    val parsedAnchors = remember(message.id, message.citations, pdfFiles) {
        if (isUser || message.citations.isEmpty()) {
            emptyList()
        } else {
            message.citations
                .mapNotNull { PdfSourceAnchor.fromStorageString(it) }
                .map { rawAnchor ->
                    PdfSourceNavigator.resolveAnchorAgainstMaterial(
                        anchor = rawAnchor,
                        files = pdfFiles,
                        pages = emptyList(),
                        chunks = emptyList()
                    )
                }
                .distinctBy { "${it.documentId.ifBlank { it.documentName }}_${it.pageNumber}_${it.exactQuote.take(30)}" }
        }
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start
    ) {
        if (isUser) {
            BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    shape = RoundedCornerShape(20.dp, 20.dp, 6.dp, 20.dp),
                    modifier = Modifier.widthIn(max = minOf(maxWidth * 0.86f, 540.dp))
                ) {
                    TutorQuestion(message.content, language == AppLanguage.AR)
                }
            }
        } else {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(20.dp),
                border = studioHairlineBorder(0.65f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    BilingualEducationalText(
                        rawText = message.content,
                        language = language,
                        bodyStyle = MaterialTheme.typography.bodyLarge,
                        textColor = MaterialTheme.colorScheme.onSurface,
                        pdfFiles = pdfFiles,
                        pdfPages = pdfPages,
                        pdfChunks = pdfChunks,
                        fallbackAnchors = parsedAnchors,
                        groupSources = true,
                        onNavigateToSourceAnchor = onNavigateToSourceAnchor
                    )
                    if (message.modelUsed.isNotBlank()) {
                        val actualShort = GeminiModelOption.findExactOrNull(message.modelUsed)?.displayName
                            ?: message.modelUsed
                        val reqShort = message.requestedModelId.takeIf { it.isNotBlank() && it != message.modelUsed }
                            ?.let { GeminiModelOption.findExactOrNull(it)?.displayName ?: it }
                        Text(
                            text = if (reqShort != null) "$reqShort → $actualShort" else actualShort,
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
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

/**
 * Reconstructs a rich [CentralAssistantResponse] on-the-fly for restored `TUTOR` history messages
 * that contain Markdown comparison tables, block equations (`$$...$$`), or Q&A pairs — keeping
 * structured visual output across app restarts with zero Room v15 schema changes.
 */
internal fun hydrateStructuredCardFromHistory(
    message: TutorChatMessage,
    language: AppLanguage,
    pdfFiles: List<PdfFileEntity>
): CentralAssistantResponse? {
    val content = message.content.trim()
    if (content.length < 20) return null
    val hasTable = content.contains("|") && Regex("""\|\s*-{3,}""").containsMatchIn(content)
    val hasBlockMath = content.contains("$$")
    val hasQaMarkers = Regex("""(?m)^\s*\*{0,2}(?:س|سؤال|Q\d*|Question\s*\d*)[:.)\-]\s+""", RegexOption.IGNORE_CASE)
        .containsMatchIn(content)
    if (!hasTable && !hasBlockMath && !hasQaMarkers) return null

    val intent = when {
        hasTable -> AssistantIntentKind.COMPARE
        hasBlockMath -> AssistantIntentKind.EQUATIONS
        else -> AssistantIntentKind.QA
    }
    val parsedAnchors = message.citations.mapNotNull { PdfSourceAnchor.fromStorageString(it) }
    val citations = parsedAnchors.map { anchor ->
        val matchedFile = pdfFiles.firstOrNull { it.displayName.equals(anchor.documentName, ignoreCase = true) }
        CentralAssistantSourceCitation(
            subjectId = message.subjectId,
            subjectTitle = "",
            fileId = matchedFile?.id.orEmpty(),
            fileName = anchor.documentName,
            pageNumber = anchor.pageNumber,
            sectionTitle = "",
            versionFingerprint = "",
            snippet = ""
        )
    }
    val isAr = language == AppLanguage.AR
    val title = when (intent) {
        AssistantIntentKind.COMPARE -> if (isAr) "جدول مقارنة محفوظ" else com.example.core.uiLabel("Saved Comparison")
        AssistantIntentKind.EQUATIONS -> if (isAr) "معادلات مستخرجة" else com.example.core.uiLabel("Extracted Equations")
        else -> if (isAr) "أسئلة وأجوبة للمراجعة" else com.example.core.uiLabel("Study Q&A")
    }
    val request = CentralAssistantRequest(
        query = title,
        scope = KnowledgeQueryScope.SubjectOnly(subjectId = message.subjectId),
        subjectTitle = "",
        language = language,
        allowGeneralKnowledge = true
    )
    val sufficiency = EvidenceSufficiencyAssessment(
        isSufficient = citations.isNotEmpty(),
        strongHitCount = citations.size,
        averageScore = if (citations.isNotEmpty()) 1.0 else 0.0,
        hasMixedSubjects = false,
        missingReasonAr = if (citations.isEmpty()) "لا توجد مراجع ملفات مرتبطة بهذه الرسالة المحفوظة." else "",
        missingReasonEn = if (citations.isEmpty()) "No file citations were attached to this restored message." else ""
    )
    return CentralAssistantOrchestrator.buildStructuredResponse(
        id = message.id.ifBlank { "hist_${content.hashCode()}" },
        request = request,
        intent = intent,
        sufficiency = sufficiency,
        citations = citations,
        generatedMarkdown = content
    )
}

private fun readTutorPhoto(context: android.content.Context, uri: android.net.Uri): ByteArray? = runCatching {
    val resolver = context.contentResolver
    val type = resolver.getType(uri)
    require(type == null || type.startsWith("image/") || type == "application/octet-stream")
    val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
    resolver.openInputStream(uri)?.use { android.graphics.BitmapFactory.decodeStream(it, null, bounds) }
    require(bounds.outWidth > 0 && bounds.outHeight > 0)
    val opts = android.graphics.BitmapFactory.Options().apply {
        inSampleSize = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / inSampleSize > 1600) inSampleSize *= 2
    }
    val bitmap = requireNotNull(resolver.openInputStream(uri)?.use {
        android.graphics.BitmapFactory.decodeStream(it, null, opts)
    })
    try {
        java.io.ByteArrayOutputStream().use {
            check(bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, 85, it))
            it.toByteArray()
        }
    } finally { bitmap.recycle() }
}.getOrNull()
