package com.example.ui.screens.workspace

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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Quiz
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
import androidx.compose.runtime.Composable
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
import com.example.ui.components.CreationPlusDropdownMenu
import com.example.ui.components.WorkspaceSplitDisplayMode
import com.example.ui.theme.ScholarRadius
import com.example.ui.theme.scholarColors

/**
 * Compact single-row header used ONLY on portrait phones inside the Study / Tutor / Knowledge tabs
 * (since PdfViewerTopBar owns navigation when the PDF Document tab is active, and tablets merge
 * all chrome directly into the PDF and AI pane headers).
 */
@Composable
fun WorkspacePhoneAssistantHeader(
    subjectTitle: String,
    selectedPdf: PdfFileEntity?,
    pdfFiles: List<PdfFileEntity>,
    language: AppLanguage,
    keepScreenOn: Boolean,
    hasActiveAiMemory: Boolean,
    selectedModel: GeminiModelOption,
    aiUsageStats: AiUsageStats,
    backgroundTasks: List<BackgroundTaskEntity>,
    onBack: () -> Unit,
    onToggleFilesDrawer: () -> Unit,
    onOpenTaskCenter: () -> Unit,
    onCreateQuickNote: () -> Unit,
    onOpenWhiteboardCreator: () -> Unit,
    onOpenNotebookCreator: () -> Unit,
    onImportImages: () -> Unit,
    onImportPdfOnly: () -> Unit,
    onImportOfficeOrEpub: () -> Unit,
    isExportingAnnotatedPdf: Boolean = false,
    onExportAnnotatedPdf: (() -> Unit)? = null,
    onToggleKeepScreenOn: () -> Unit,
    onOpenBatchedExam: () -> Unit,
    onOpenAiMemory: () -> Unit,
    onOpenAiEngine: () -> Unit
) {
    val isAr = language == AppLanguage.AR
    var showCreateMenu by remember { mutableStateOf(false) }
    var showOverflowMenu by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 2.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.testTag("workspace_back_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = if (isAr) "رجوع" else "Back",
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(20.dp)
                )
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(ScholarRadius.xs))
                    .clickable(onClick = onToggleFilesDrawer)
                    .padding(horizontal = 4.dp, vertical = 4.dp)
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
                    val subtitle = remember(selectedPdf?.id, selectedPdf?.displayName, pdfFiles.size) {
                        when {
                            selectedPdf == null -> if (isAr) "اختر أو أضف ملفاً" else "Open or import a file"
                            pdfFiles.size > 1 -> {
                                val idx = (pdfFiles.indexOfFirst { it.id == selectedPdf.id }.takeIf { it >= 0 } ?: 0) + 1
                                "${selectedPdf.displayName} ($idx/${pdfFiles.size})"
                            }
                            else -> selectedPdf.displayName
                        }
                    }
                    Text(
                        text = subtitle,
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

            val hasTaskBadge = backgroundTasks.any { it.isActive || !it.isDismissedFromBanner }

            Box {
                IconButton(
                    onClick = { showCreateMenu = true },
                    modifier = Modifier.testTag("workspace_plus_create_button")
                ) {
                    Surface(
                        shape = RoundedCornerShape(ScholarRadius.sm),
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        modifier = Modifier.size(32.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = if (isAr) "إنشاء أو استيراد" else "Create or import",
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(18.dp)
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
                            modifier = Modifier.size(20.dp)
                        )
                        if (hasTaskBadge || hasActiveAiMemory) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (hasTaskBadge) MaterialTheme.colorScheme.error
                                        else MaterialTheme.colorScheme.secondary
                                    )
                            )
                        }
                    }
                }

                WorkspaceActionMenu(
                    expanded = showOverflowMenu,
                    isArabic = isAr,
                    isWideWorkspace = false,
                    keepScreenOn = keepScreenOn,
                    hasActiveAiMemory = hasActiveAiMemory,
                    selectedModel = selectedModel,
                    aiUsageStats = aiUsageStats,
                    splitDisplayMode = WorkspaceSplitDisplayMode.SPLIT,
                    splitRatio = 0.56f,
                    backgroundTasksCount = backgroundTasks.size,
                    isExportingAnnotatedPdf = isExportingAnnotatedPdf,
                    showFilesActionInMenu = false,
                    onDismiss = { showOverflowMenu = false },
                    onToggleFilesDrawer = onToggleFilesDrawer,
                    onOpenTaskCenter = onOpenTaskCenter,
                    onToggleKeepScreenOn = onToggleKeepScreenOn,
                    onSelectSplitMode = { _, _ -> },
                    onOpenBatchedExam = onOpenBatchedExam,
                    onExportAnnotatedPdf = onExportAnnotatedPdf,
                    onOpenAiMemory = onOpenAiMemory,
                    onOpenAiEngine = onOpenAiEngine
                )
            }
        }
        HorizontalDivider(color = MaterialTheme.scholarColors.hairlineBorder.copy(alpha = 0.55f))
    }
}

@Composable
fun WorkspaceActionMenu(
    expanded: Boolean,
    isArabic: Boolean,
    isWideWorkspace: Boolean,
    keepScreenOn: Boolean,
    hasActiveAiMemory: Boolean,
    selectedModel: GeminiModelOption,
    aiUsageStats: AiUsageStats,
    splitDisplayMode: WorkspaceSplitDisplayMode,
    splitRatio: Float,
    backgroundTasksCount: Int = 0,
    isExportingAnnotatedPdf: Boolean = false,
    showFilesActionInMenu: Boolean = true,
    onDismiss: () -> Unit,
    onToggleFilesDrawer: (() -> Unit)? = null,
    onOpenTaskCenter: (() -> Unit)? = null,
    onToggleKeepScreenOn: () -> Unit,
    onSelectSplitMode: (WorkspaceSplitDisplayMode, Float?) -> Unit,
    onOpenBatchedExam: () -> Unit,
    onExportAnnotatedPdf: (() -> Unit)? = null,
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

        // Group 2: Document & Tasks
        if (showFilesActionInMenu && onToggleFilesDrawer != null) {
            DropdownMenuItem(
                text = {
                    Text(if (isArabic) "الملفات والفصول" else "Files & Chapters")
                },
                leadingIcon = { Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp)) },
                onClick = {
                    onDismiss()
                    onToggleFilesDrawer()
                }
            )
        }

        if (onExportAnnotatedPdf != null) {
            DropdownMenuItem(
                text = {
                    Text(
                        if (isExportingAnnotatedPdf) {
                            if (isArabic) "جارٍ تصدير المستند..." else "Exporting PDF..."
                        } else {
                            if (isArabic) "تصدير PDF مع الشروح" else "Export Annotated PDF"
                        }
                    )
                },
                enabled = !isExportingAnnotatedPdf,
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.IosShare,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                },
                onClick = {
                    onDismiss()
                    onExportAnnotatedPdf()
                },
                modifier = Modifier.testTag("pdf_export_annotated_button")
            )
        }

        if (onOpenTaskCenter != null) {
            DropdownMenuItem(
                text = {
                    Text(
                        if (backgroundTasksCount > 0) {
                            if (isArabic) "مركز المهام الخلفية ($backgroundTasksCount)" else "Background Tasks ($backgroundTasksCount)"
                        } else {
                            if (isArabic) "مركز المهام الخلفية" else "Background Tasks"
                        }
                    )
                },
                leadingIcon = { Icon(Icons.Rounded.CloudSync, contentDescription = null, modifier = Modifier.size(18.dp)) },
                onClick = {
                    onDismiss()
                    onOpenTaskCenter()
                }
            )
        }

        HorizontalDivider()

        // Group 3: Study & Display Controls (restored previously unwired actions)
        DropdownMenuItem(
            text = {
                Text(if (isArabic) "اختبار شامل متدرّج" else "Interactive Batched Exam")
            },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Rounded.Quiz,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(18.dp)
                )
            },
            onClick = {
                onDismiss()
                onOpenBatchedExam()
            },
            modifier = Modifier.testTag("workspace_menu_batched_exam_button")
        )

        DropdownMenuItem(
            text = {
                Text(
                    if (keepScreenOn) {
                        if (isArabic) "✓ إبقاء الشاشة مضاءة" else "✓ Keep Screen On"
                    } else {
                        if (isArabic) "إبقاء الشاشة مضاءة" else "Keep Screen On"
                    }
                )
            },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Rounded.WbSunny,
                    contentDescription = null,
                    tint = if (keepScreenOn) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            },
            onClick = {
                onDismiss()
                onToggleKeepScreenOn()
            },
            modifier = Modifier.testTag("workspace_menu_keep_screen_on_button")
        )

        HorizontalDivider()

        // Group 4: AI Memory & Engine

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
