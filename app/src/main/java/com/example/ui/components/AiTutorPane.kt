package com.example.ui.components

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
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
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
    val listState = rememberLazyListState()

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
        // Scope Selector Row (Unified All Files vs Specific PDF)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilterChip(
                selected = scopeFileId == null,
                onClick = { onSelectScopeFile(null) },
                label = { Text(strings.allFilesUnified, style = MaterialTheme.typography.labelMedium) }
            )
            pdfFiles.forEach { file ->
                FilterChip(
                    selected = scopeFileId == file.id,
                    onClick = { onSelectScopeFile(file.id) },
                    label = {
                        Text(
                            text = file.displayName,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                )
            }
        }

        // AI & PDF Context Synchronization Banner: shows currently visible PDF & page with 1-tap "Ask about visible page"
        if (activePdfFile != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                AssistChip(
                    onClick = {
                        if (!isResponding) {
                            onAskAboutVisiblePdfPage()
                        }
                    },
                    enabled = !isResponding,
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Visibility,
                            contentDescription = "Visible PDF Page Context",
                            modifier = Modifier.size(15.dp)
                        )
                    },
                    label = {
                        val labelText = if (language == AppLanguage.AR) {
                            "الصفحة المعروضة الآن: ${activePdfFile.displayName.take(22)} (ص $currentPdfPageNumber) • اسأل عنها"
                        } else {
                            "Visible page: ${activePdfFile.displayName.take(22)} (p.$currentPdfPageNumber) • Ask about page"
                        }
                        Text(
                            text = labelText,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    colors = AssistChipDefaults.assistChipColors(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                        labelColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        leadingIconContentColor = MaterialTheme.colorScheme.onSecondaryContainer
                    ),
                    modifier = Modifier.testTag("tutor_ask_visible_pdf_page_chip")
                )
            }
        }

        // Teaching Style Selector Row (Simple / Detailed Academic / Step-by-Step / Exam-Focused)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = "${strings.tutorStyleLabel}:",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = FontWeight.SemiBold
            )
            TutorTeachingStyle.entries.forEach { style ->
                FilterChip(
                    selected = teachingStyle == style,
                    onClick = { onSelectTeachingStyle(style) },
                    label = {
                        Text(
                            text = if (language == AppLanguage.AR) style.arLabel else style.enLabel,
                            style = MaterialTheme.typography.labelSmall
                        )
                    },
                    modifier = Modifier.testTag("tutor_style_${style.name.lowercase()}")
                )
            }
        }

        // Chat Stream
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.weight(1f)
        ) {
            if (messages.isEmpty() && streamingReply == null) {
                item {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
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

        // Quick Prompt Chips
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf(
                strings.quickPromptSimplify,
                strings.quickPromptExample,
                strings.quickPromptCompare,
                strings.quickPromptKeyPoints
            ).forEach { prompt ->
                AssistChip(
                    onClick = { if (!isResponding) onSendQuestion(prompt) },
                    label = { Text(prompt, style = MaterialTheme.typography.labelSmall) }
                )
            }
        }

        // Selected PDF Snippet Banner
        if (selectedSnippet.isNotBlank()) {
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp)
            ) {
                Row(
                    modifier = Modifier.padding(10.dp),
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
                        Icon(Icons.Rounded.Close, contentDescription = strings.clearSnippet)
                    }
                }
            }
        }

        // Input Composer
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = inputText,
                onValueChange = { inputText = it },
                placeholder = { Text(strings.tutorInputHint) },
                maxLines = 3,
                shape = RoundedCornerShape(16.dp),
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
