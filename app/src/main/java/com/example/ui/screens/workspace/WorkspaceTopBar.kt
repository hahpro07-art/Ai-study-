package com.example.ui.screens.workspace

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.NavigateBefore
import androidx.compose.material.icons.automirrored.rounded.NavigateNext
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.VerticalSplit
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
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
import com.example.data.ai.AiUsageStats
import com.example.data.ai.GeminiModelOption
import com.example.data.local.BackgroundTaskEntity
import com.example.data.local.PdfFileEntity
import com.example.ui.components.ActiveBackgroundTasksPill
import com.example.ui.components.CreationPlusDropdownMenu
import com.example.ui.components.WorkspaceSplitDisplayMode
import com.example.ui.theme.ScholarRadius
import com.example.ui.theme.scholarColors

/**
 * Calm, streamlined Subject Workspace top bar.
 * Prioritizes: Back, Subject + Document switcher (single trigger), Create/Import (+), and secondary overflow menu.
 * Split/Document-Only/Assistant-Only controls appear only on wide/tablet layouts to keep phones focused on 4 tabs.
 */
@Composable
fun WorkspaceTopBar(
    subjectTitle: String,
    pdfFiles: List<PdfFileEntity>,
    selectedPdf: PdfFileEntity?,
    currentPageNumber: Int,
    language: AppLanguage,
    isWideWorkspace: Boolean,
    showFilesDrawer: Boolean,
    keepScreenOn: Boolean,
    hasActiveAiMemory: Boolean,
    selectedModel: GeminiModelOption,
    aiUsageStats: AiUsageStats,
    backgroundTasks: List<BackgroundTaskEntity>,
    splitDisplayMode: WorkspaceSplitDisplayMode,
    splitRatio: Float,
    onBack: () -> Unit,
    onToggleFilesDrawer: () -> Unit,
    onSelectFile: (String) -> Unit,
    onOpenTaskCenter: () -> Unit,
    onCreateQuickNote: () -> Unit,
    onOpenWhiteboardCreator: () -> Unit,
    onOpenNotebookCreator: () -> Unit,
    onImportImages: () -> Unit,
    onImportPdfOnly: () -> Unit,
    onImportOfficeOrEpub: () -> Unit,
    onToggleKeepScreenOn: () -> Unit,
    onSelectSplitMode: (WorkspaceSplitDisplayMode, Float?) -> Unit,
    onOpenBatchedExam: () -> Unit,
    onOpenAiMemory: () -> Unit,
    onOpenAiEngine: () -> Unit
) {
    val isAr = language == AppLanguage.AR
    var showCreateMenu by remember { mutableStateOf(false) }
    var showOverflowMenu by remember { mutableStateOf(false) }

    Surface(
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 0.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 4.dp, vertical = 4.dp)
                    .testTag("workspace_slim_top_bar"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("workspace_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = if (isAr) "رجوع" else "Back",
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(22.dp)
                    )
                }

                // Single clear Subject Identity + Active Document Switcher
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(ScholarRadius.xs))
                        .clickable { onToggleFilesDrawer() }
                        .padding(horizontal = 6.dp, vertical = 4.dp)
                        .testTag("workspace_document_switcher_button"),
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = subjectTitle,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.FolderOpen,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(13.dp)
                        )
                        val fileSubtitle = when {
                            selectedPdf == null -> if (isAr) "اختر أو أضف ملفاً" else "Open or import a file"
                            pdfFiles.size > 1 -> {
                                val idx = (pdfFiles.indexOf(selectedPdf).takeIf { it >= 0 } ?: 0) + 1
                                "${selectedPdf.displayName} ($idx/${pdfFiles.size})"
                            }
                            else -> selectedPdf.displayName
                        }
                        Text(
                            text = fileSubtitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Icon(
                            imageVector = Icons.Rounded.KeyboardArrowDown,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }

                ActiveBackgroundTasksPill(
                    tasks = backgroundTasks,
                    language = language,
                    onClick = onOpenTaskCenter
                )

                // Compact Create / Import Action (48dp touch target)
                Box {
                    IconButton(
                        onClick = { showCreateMenu = true },
                        modifier = Modifier.testTag("workspace_plus_create_button")
                    ) {
                        Surface(
                            shape = RoundedCornerShape(ScholarRadius.sm),
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            modifier = Modifier.size(34.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.Add,
                                    contentDescription = if (isAr) "إنشاء أو استيراد" else "Create or import",
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                    CreationPlusDropdownMenu(
                        expanded = showCreateMenu,
                        language = language,
                        onDismiss = { showCreateMenu = false },
                        onCreateQuickNote = onCreateQuickNote,
                        onCreateWhiteboard = onOpenWhiteboardCreator,
                        onCreateNotebook = onOpenNotebookCreator,
                        onCreateFolder = null,
                        onImportImages = onImportImages,
                        onImportPdf = onImportPdfOnly,
                        onImportOfficeOrEpub = onImportOfficeOrEpub
                    )
                }

                // Compact Secondary Overflow Menu (no duplicated file-toggle clutter)
                Box {
                    IconButton(
                        onClick = { showOverflowMenu = true },
                        modifier = Modifier.testTag("workspace_tools_menu_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.MoreVert,
                                contentDescription = if (isAr) "خيارات مساحة المادة" else "Workspace options",
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(22.dp)
                            )
                            if (hasActiveAiMemory || keepScreenOn) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.secondary)
                                )
                            }
                        }
                    }

                    WorkspaceActionMenu(
                        expanded = showOverflowMenu,
                        isArabic = isAr,
                        isWideWorkspace = isWideWorkspace,
                        keepScreenOn = keepScreenOn,
                        hasActiveAiMemory = hasActiveAiMemory,
                        selectedModel = selectedModel,
                        aiUsageStats = aiUsageStats,
                        splitDisplayMode = splitDisplayMode,
                        splitRatio = splitRatio,
                        onDismiss = { showOverflowMenu = false },
                        onToggleKeepScreenOn = onToggleKeepScreenOn,
                        onSelectSplitMode = onSelectSplitMode,
                        onOpenBatchedExam = onOpenBatchedExam,
                        onOpenAiMemory = onOpenAiMemory,
                        onOpenAiEngine = onOpenAiEngine
                    )
                }
            }

            HorizontalDivider(
                thickness = 0.75.dp,
                color = MaterialTheme.scholarColors.hairlineBorder
            )

            // Tablet/Landscape only: clean slim horizontal document switcher when multiple files exist
            if (isWideWorkspace && pdfFiles.size > 1) {
                WorkspaceQuickFileSwitcher(
                    pdfFiles = pdfFiles,
                    selectedFileId = selectedPdf?.id,
                    currentPageNumber = currentPageNumber,
                    showFilesDrawer = showFilesDrawer,
                    language = language,
                    onToggleDrawer = onToggleFilesDrawer,
                    onSelectFile = onSelectFile
                )
                HorizontalDivider(
                    thickness = 0.6.dp,
                    color = MaterialTheme.scholarColors.hairlineBorder.copy(alpha = 0.7f)
                )
            }
        }
    }
}

@Composable
private fun WorkspaceActionMenu(
    expanded: Boolean,
    isArabic: Boolean,
    isWideWorkspace: Boolean,
    keepScreenOn: Boolean,
    hasActiveAiMemory: Boolean,
    selectedModel: GeminiModelOption,
    aiUsageStats: AiUsageStats,
    splitDisplayMode: WorkspaceSplitDisplayMode,
    splitRatio: Float,
    onDismiss: () -> Unit,
    onToggleKeepScreenOn: () -> Unit,
    onSelectSplitMode: (WorkspaceSplitDisplayMode, Float?) -> Unit,
    onOpenBatchedExam: () -> Unit,
    onOpenAiMemory: () -> Unit,
    onOpenAiEngine: () -> Unit
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss
    ) {
        if (isWideWorkspace) {
            val pdfPct = (splitRatio.coerceIn(0.25f, 0.75f) * 100).toInt()
            DropdownMenuItem(
                text = {
                    Text(
                        if (splitDisplayMode == WorkspaceSplitDisplayMode.SPLIT) {
                            if (isArabic) "✓ عرض مقسّم ($pdfPct% / ${100 - pdfPct}%)" else "✓ Split View ($pdfPct% / ${100 - pdfPct}%)"
                        } else {
                            if (isArabic) "عرض مقسّم (مستند + مساعد)" else "Split View (Doc + Assistant)"
                        }
                    )
                },
                leadingIcon = { Icon(Icons.Rounded.VerticalSplit, contentDescription = null, modifier = Modifier.size(18.dp)) },
                onClick = {
                    onDismiss()
                    onSelectSplitMode(WorkspaceSplitDisplayMode.SPLIT, 0.56f)
                },
                modifier = Modifier.testTag("split_mode_restore_button")
            )
            DropdownMenuItem(
                text = {
                    Text(
                        if (splitDisplayMode == WorkspaceSplitDisplayMode.MAXIMIZE_PDF) {
                            if (isArabic) "✓ تركيز على المستند" else "✓ Focus on Document"
                        } else {
                            if (isArabic) "تركيز على المستند" else "Focus on Document"
                        }
                    )
                },
                leadingIcon = { Icon(Icons.Rounded.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp)) },
                onClick = {
                    onDismiss()
                    onSelectSplitMode(WorkspaceSplitDisplayMode.MAXIMIZE_PDF, null)
                },
                modifier = Modifier.testTag("split_mode_maximize_pdf_button")
            )
            DropdownMenuItem(
                text = {
                    Text(
                        if (splitDisplayMode == WorkspaceSplitDisplayMode.MAXIMIZE_AI) {
                            if (isArabic) "✓ تركيز على المساعد" else "✓ Focus on Assistant"
                        } else {
                            if (isArabic) "تركيز على المساعد" else "Focus on Assistant"
                        }
                    )
                },
                leadingIcon = { Icon(Icons.Rounded.School, contentDescription = null, modifier = Modifier.size(18.dp)) },
                onClick = {
                    onDismiss()
                    onSelectSplitMode(WorkspaceSplitDisplayMode.MAXIMIZE_AI, null)
                },
                modifier = Modifier.testTag("split_mode_maximize_ai_button")
            )
            HorizontalDivider()
        }

        DropdownMenuItem(
            text = {
                Text(
                    if (keepScreenOn) {
                        if (isArabic) "✓ إبقاء الشاشة مضاءة" else "✓ Keep Screen Awake"
                    } else {
                        if (isArabic) "إبقاء الشاشة مضاءة" else "Keep Screen Awake"
                    }
                )
            },
            leadingIcon = {
                Icon(
                    imageVector = if (keepScreenOn) Icons.Rounded.WbSunny else Icons.Rounded.Bedtime,
                    contentDescription = null,
                    tint = if (keepScreenOn) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            },
            onClick = {
                onDismiss()
                onToggleKeepScreenOn()
            },
            modifier = Modifier.testTag("keep_screen_on_toggle_button")
        )

        DropdownMenuItem(
            text = {
                Text(if (isArabic) "امتحان تفاعلي بالدفعات" else "Batched Interactive Exam")
            },
            leadingIcon = { Icon(Icons.Rounded.School, contentDescription = null, modifier = Modifier.size(18.dp)) },
            onClick = {
                onDismiss()
                onOpenBatchedExam()
            },
            modifier = Modifier.testTag("workspace_menu_batched_exam_button")
        )

        DropdownMenuItem(
            text = {
                Text(
                    if (hasActiveAiMemory) {
                        if (isArabic) "ذاكرة وتعليمات AI (مفعّلة ●)" else "AI Memory (Active ●)"
                    } else {
                        if (isArabic) "ذاكرة وتعليمات AI" else "AI Memory & Instructions"
                    }
                )
            },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Rounded.Psychology,
                    contentDescription = null,
                    tint = if (hasActiveAiMemory) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            },
            onClick = {
                onDismiss()
                onOpenAiMemory()
            },
            modifier = Modifier.testTag("top_bar_ai_memory_button")
        )

        DropdownMenuItem(
            text = {
                Column {
                    Text(if (isArabic) "محرك الذكاء الاصطناعي والاستهلاك" else "AI Engine & Usage")
                    Text(
                        text = "${selectedModel.shortLabel} • ${aiUsageStats.totalRequests}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.secondary
                    )
                }
            },
            leadingIcon = { Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp)) },
            onClick = {
                onDismiss()
                onOpenAiEngine()
            }
        )
    }
}

@Composable
private fun WorkspaceQuickFileSwitcher(
    pdfFiles: List<PdfFileEntity>,
    selectedFileId: String?,
    currentPageNumber: Int,
    showFilesDrawer: Boolean,
    language: AppLanguage,
    onToggleDrawer: () -> Unit,
    onSelectFile: (String) -> Unit
) {
    val isAr = language == AppLanguage.AR
    val selectedIndex = remember(pdfFiles, selectedFileId) {
        pdfFiles.indexOfFirst { it.id == selectedFileId }.coerceAtLeast(0)
    }
    val listState = rememberLazyListState()

    LaunchedEffect(selectedIndex, pdfFiles.size) {
        if (pdfFiles.isNotEmpty() && selectedIndex in pdfFiles.indices) {
            listState.animateScrollToItem(selectedIndex)
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainerLowest)
            .padding(horizontal = 8.dp, vertical = 2.dp)
            .testTag("subject_quick_file_switcher_bar"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        val canGoPrev = selectedIndex > 0
        IconButton(
            onClick = { onSelectFile(pdfFiles[selectedIndex - 1].id) },
            enabled = canGoPrev,
            modifier = Modifier.testTag("quick_prev_file_button")
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.NavigateBefore,
                contentDescription = if (isAr) "الملف السابق" else "Previous file",
                modifier = Modifier.size(18.dp)
            )
        }

        LazyRow(
            state = listState,
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            itemsIndexed(pdfFiles, key = { _, f -> f.id }) { index, file ->
                val isSelected = file.id == selectedFileId || (selectedFileId == null && index == 0)
                val cleanName = remember(file.displayName) {
                    file.displayName
                        .removeSuffix(".pdf")
                        .removeSuffix(".PDF")
                        .removeSuffix(".docx")
                        .removeSuffix(".pptx")
                }
                val pageBadge = if (isSelected) {
                    "$currentPageNumber/${file.pageCount.coerceAtLeast(1)}"
                } else {
                    if (isAr) "${file.pageCount}ص" else "${file.pageCount}p"
                }

                Surface(
                    shape = RoundedCornerShape(ScholarRadius.sm),
                    color = if (isSelected) MaterialTheme.colorScheme.primaryContainer
                    else MaterialTheme.colorScheme.surfaceContainerHigh,
                    border = BorderStroke(
                        width = if (isSelected) 1.dp else 0.5.dp,
                        color = if (isSelected) MaterialTheme.colorScheme.primary
                        else MaterialTheme.scholarColors.hairlineBorder
                    ),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(ScholarRadius.sm))
                        .clickable { onSelectFile(file.id) }
                        .testTag("quick_file_tab_$index")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PictureAsPdf,
                            contentDescription = null,
                            tint = if (isSelected) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "${index + 1}. $cleanName",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer
                            else MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = 180.dp)
                        )
                        Text(
                            text = pageBadge,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isSelected) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        val canGoNext = selectedIndex < pdfFiles.lastIndex
        IconButton(
            onClick = { onSelectFile(pdfFiles[selectedIndex + 1].id) },
            enabled = canGoNext,
            modifier = Modifier.testTag("quick_next_file_button")
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.NavigateNext,
                contentDescription = if (isAr) "الملف التالي" else "Next file",
                modifier = Modifier.size(18.dp)
            )
        }
    }
}
