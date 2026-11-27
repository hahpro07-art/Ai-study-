package com.example.ui.components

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
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import com.example.core.AppLanguage
import com.example.core.StudyStrings
import com.example.data.ai.TutorTeachingStyle
import com.example.data.local.PdfChunkEntity
import com.example.data.local.PdfFileEntity
import com.example.data.local.PdfPageEntity
import com.example.data.remote.TutorChatMessage
import com.example.domain.pdf.PdfSourceNavigator
import com.example.domain.rag.PdfSourceAnchor
import com.example.ui.theme.studioHairlineBorder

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
    onAskAboutVisiblePdfPage: () -> Unit = {},
    onJumpToCitation: (fileName: String, pageNumber: Int) -> Unit,
    onNavigateToSourceAnchor: ((PdfSourceAnchor) -> Unit)? = null,
    onOpenAiEngineClick: (() -> Unit)? = null,
    onRetryLastQuestion: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    var inputText by remember { mutableStateOf("") }
    var showScopeMenu by remember { mutableStateOf(false) }
    var showStyleMenu by remember { mutableStateOf(false) }
    var showQuickPrompts by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()

    val isAr = language == AppLanguage.AR
    val selectedScopeName = remember(scopeFileId, pdfFiles, strings.allFilesUnified) {
        if (scopeFileId == null) {
            if (isAr) "كل الملفات" else "All Files"
        } else {
            pdfFiles.firstOrNull { it.id == scopeFileId }?.displayName ?: strings.allFilesUnified
        }
    }

    val effectiveNavigateToAnchor: (PdfSourceAnchor) -> Unit = remember(onNavigateToSourceAnchor, onJumpToCitation) {
        onNavigateToSourceAnchor ?: { anchor ->
            onJumpToCitation(anchor.documentName, anchor.pageNumber)
        }
    }

    LaunchedEffect(messages.size, streamingReply) {
        val target = (messages.size + if (streamingReply != null) 1 else 0).coerceAtLeast(0)
        if (target > 0) {
            runCatching { listState.animateScrollToItem(target) }
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        // SINGLE SLIM COMPACT CONTEXT BAR (Scope dropdown + Style dropdown + 1-tap Page Explain)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // 1. Scope Picker Dropdown Pill
            Box {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    border = studioHairlineBorder(0.6f),
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { showScopeMenu = true }
                        .testTag("tutor_scope_dropdown_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.FolderOpen,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = selectedScopeName.take(18),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Icon(
                            imageVector = Icons.Rounded.KeyboardArrowDown,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }
                DropdownMenu(
                    expanded = showScopeMenu,
                    onDismissRequest = { showScopeMenu = false }
                ) {
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = strings.allFilesUnified,
                                fontWeight = if (scopeFileId == null) FontWeight.Bold else FontWeight.Normal
                            )
                        },
                        trailingIcon = if (scopeFileId == null) {
                            { Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                        } else null,
                        onClick = {
                            onSelectScopeFile(null)
                            showScopeMenu = false
                        }
                    )
                    pdfFiles.forEach { file ->
                        val isSelected = scopeFileId == file.id
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = file.displayName,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                                )
                            },
                            trailingIcon = if (isSelected) {
                                { Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                            } else null,
                            onClick = {
                                onSelectScopeFile(file.id)
                                showScopeMenu = false
                            }
                        )
                    }
                }
            }

            // 2. Teaching Style Dropdown Pill
            Box {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    border = studioHairlineBorder(0.6f),
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { showStyleMenu = true }
                        .testTag("tutor_style_dropdown_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Tune,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = if (isAr) teachingStyle.arLabel else teachingStyle.enLabel,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                        Icon(
                            imageVector = Icons.Rounded.KeyboardArrowDown,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }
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
                                { Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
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

            // 3. Compact 1-tap Explain Current Visible PDF Page Pill
            if (activePdfFile != null) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.85f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.35f)),
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(enabled = !isResponding) { onAskAboutVisiblePdfPage() }
                        .testTag("tutor_ask_visible_pdf_page_chip")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Visibility,
                            contentDescription = "Visible PDF Page Context",
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = if (isAr) "اشرح ص $currentPdfPageNumber" else "Explain p.$currentPdfPageNumber",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            maxLines = 1
                        )
                    }
                }
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

        // Unobstructed Chat Reading Stream
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.weight(1f)
        ) {
            if (messages.isEmpty() && streamingReply == null) {
                item {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.50f),
                        shape = RoundedCornerShape(18.dp),
                        border = studioHairlineBorder(0.65f),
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
                                    Icons.Rounded.AutoAwesome,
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
                                text = strings.tutorWelcome,
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                }
            }

            items(messages, key = { it.id.ifBlank { "${it.createdAt}_${it.content.hashCode()}" } }) { msg ->
                TutorMessageBubble(
                    message = msg,
                    language = language,
                    pdfFiles = pdfFiles,
                    pdfPages = pdfPages,
                    pdfChunks = pdfChunks,
                    onNavigateToSourceAnchor = effectiveNavigateToAnchor
                )
            }

            if (streamingReply != null) {
                item {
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
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                if (isResponding) {
                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                }
                                Text(
                                    text = strings.aiTutor,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (isResponding) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                                )
                            }
                            BilingualEducationalText(
                                rawText = streamingReply.ifBlank { strings.generatingWithAi },
                                language = language,
                                bodyStyle = MaterialTheme.typography.bodyMedium,
                                pdfFiles = pdfFiles,
                                pdfPages = pdfPages,
                                pdfChunks = pdfChunks,
                                onNavigateToSourceAnchor = effectiveNavigateToAnchor
                            )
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
                        onRetry = if (!isResponding && messages.any { it.senderRole == "USER" }) onRetryLastQuestion else null
                    )
                }
            }
        }

        // Collapsible Quick Prompts (shown automatically only when chat is empty, or toggled via ✨ icon)
        AnimatedVisibility(visible = messages.isEmpty() || showQuickPrompts) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf(
                    strings.quickPromptSimplify,
                    strings.quickPromptExample,
                    strings.quickPromptCompare,
                    strings.quickPromptKeyPoints
                ).forEach { prompt ->
                    AssistChip(
                        onClick = {
                            if (!isResponding) {
                                showQuickPrompts = false
                                onSendQuestion(prompt)
                            }
                        },
                        label = { Text(prompt, style = MaterialTheme.typography.labelSmall) }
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
                    IconButton(onClick = onClearSnippet, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Rounded.Close, contentDescription = strings.clearSnippet, modifier = Modifier.size(16.dp))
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
            if (messages.isNotEmpty()) {
                IconButton(
                    onClick = { showQuickPrompts = !showQuickPrompts },
                    modifier = Modifier
                        .size(40.dp)
                        .testTag("tutor_toggle_quick_prompts_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = if (isAr) "اقتراحات سريعة" else "Quick prompts",
                        tint = if (showQuickPrompts) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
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
                color = if (inputText.isNotBlank() && !isResponding) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.surfaceVariant
            ) {
                IconButton(
                    onClick = {
                        val q = inputText.trim()
                        if (q.isNotEmpty() && !isResponding) {
                            inputText = ""
                            onSendQuestion(q)
                        }
                    },
                    enabled = inputText.isNotBlank() && !isResponding,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("tutor_send_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Send,
                        contentDescription = strings.send,
                        tint = if (inputText.isNotBlank() && !isResponding) MaterialTheme.colorScheme.onPrimary
                        else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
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
    val parsedAnchors = remember(message.citations, pdfFiles, pdfPages, pdfChunks) {
        message.citations
            .mapNotNull { PdfSourceAnchor.fromStorageString(it) }
            .map { rawAnchor ->
                PdfSourceNavigator.resolveAnchorAgainstMaterial(
                    anchor = rawAnchor,
                    files = pdfFiles,
                    pages = pdfPages,
                    chunks = pdfChunks
                )
            }
            .distinctBy { "${it.documentId.ifBlank { it.documentName }}_${it.pageNumber}_${it.exactQuote.take(30)}" }
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start
    ) {
        Surface(
            color = if (isUser) MaterialTheme.colorScheme.primaryContainer
            else MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(16.dp),
            border = if (isUser) null else studioHairlineBorder(0.8f),
            modifier = Modifier.fillMaxWidth(if (isUser) 0.88f else 0.96f)
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (isUser) {
                    Text(
                        text = message.content,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                } else {
                    BilingualEducationalText(
                        rawText = message.content,
                        language = language,
                        bodyStyle = MaterialTheme.typography.bodyMedium,
                        textColor = MaterialTheme.colorScheme.onSurface,
                        pdfFiles = pdfFiles,
                        pdfPages = pdfPages,
                        pdfChunks = pdfChunks,
                        fallbackAnchors = parsedAnchors,
                        onNavigateToSourceAnchor = onNavigateToSourceAnchor
                    )
                }

                // Compact source dots footer if message has saved anchors not already inline
                if (!isUser && parsedAnchors.isNotEmpty()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        AiSourceDotsRow(
                            anchors = parsedAnchors,
                            onNavigateToSource = onNavigateToSourceAnchor
                        )
                    }
                }
            }
        }
    }
}
