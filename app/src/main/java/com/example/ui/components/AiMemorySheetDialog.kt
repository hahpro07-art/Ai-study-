package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.NoteAlt
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.core.AppLanguage
import com.example.domain.ai.AiInstructionPresets
import com.example.domain.ai.CustomMemoryNote
import com.example.domain.ai.DocumentAiMemory
import com.example.domain.ai.GlobalAiMemoryConfig
import com.example.ui.theme.ScholarRadius
import com.example.ui.theme.ScholarSizes
import com.example.ui.theme.studioHairlineBorder

/**
 * 4-Tier AI Memory & Custom Instructions Dialog:
 * - Tab 0: Global Memory & Custom Instructions (persisted across all files + 1-tap academic presets + Session Context toggle)
 * - Tab 1: Document Memory (strictly isolated to the currently opened PDF file)
 * - Tab 2: Custom Study Notes (add/delete document-bound notes referenced by the AI alongside PDF content)
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AiMemorySheetDialog(
    language: AppLanguage,
    globalMemory: GlobalAiMemoryConfig,
    activePdfFileId: String?,
    activePdfFileName: String?,
    currentPdfPageNumber: Int,
    documentMemory: DocumentAiMemory?,
    onUpdateGlobalMemory: (GlobalAiMemoryConfig) -> Unit,
    onUpdateDocumentMemory: (instructions: String, isEnabled: Boolean) -> Unit,
    onAddDocumentNote: (title: String, content: String, pageHint: Int?) -> Unit,
    onDeleteDocumentNote: (noteId: String) -> Unit,
    onDismiss: () -> Unit
) {
    val isAr = language == AppLanguage.AR
    var selectedTab by remember { mutableIntStateOf(0) }

    var globalDraft by remember(globalMemory.globalInstructions) {
        mutableStateOf(globalMemory.globalInstructions)
    }
    var docDraft by remember(activePdfFileId, documentMemory?.documentInstructions) {
        mutableStateOf(documentMemory?.documentInstructions.orEmpty())
    }
    var docEnabled by remember(activePdfFileId, documentMemory?.isEnabled) {
        mutableStateOf(documentMemory?.isEnabled ?: true)
    }

    var newNoteTitle by remember { mutableStateOf("") }
    var newNoteContent by remember { mutableStateOf("") }
    var attachCurrentPage by remember { mutableStateOf(true) }

    // Keep drafts synchronized when switching files while open
    LaunchedEffect(activePdfFileId) {
        docDraft = documentMemory?.documentInstructions.orEmpty()
        docEnabled = documentMemory?.isEnabled ?: true
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(ScholarRadius.xl),
            color = MaterialTheme.colorScheme.surface,
            border = studioHairlineBorder(0.85f),
            tonalElevation = 2.dp,
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .widthIn(max = 640.dp)
                .heightIn(max = 780.dp)
                .testTag("ai_memory_sheet_dialog")
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Psychology,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isAr) "ذاكرة وتعليمات الذكاء الاصطناعي" else "AI Memory & Custom Instructions",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (isAr) {
                                "تحكّم بأسلوب الشرح مع عزل تام لذاكرة كل ملف PDF"
                            } else {
                                "Control AI style with strict per-PDF document isolation"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .size(ScholarSizes.minTouchTarget)
                            .testTag("ai_memory_close_button")
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = if (isAr) "إغلاق" else "Close")
                    }
                }

                // 3 Clean Tabs
                TabRow(
                    selectedTabIndex = selectedTab,
                    containerColor = MaterialTheme.colorScheme.surface
                ) {
                    Tab(
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        text = {
                            Text(
                                text = if (isAr) "الذاكرة العامة" else "Global",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (selectedTab == 0) FontWeight.Bold else FontWeight.Medium
                            )
                        },
                        icon = { Icon(Icons.Rounded.Public, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        modifier = Modifier.testTag("ai_memory_tab_global")
                    )
                    Tab(
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        text = {
                            Text(
                                text = if (isAr) "ذاكرة هذا الملف" else "This PDF",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (selectedTab == 1) FontWeight.Bold else FontWeight.Medium
                            )
                        },
                        icon = { Icon(Icons.Rounded.Description, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        modifier = Modifier.testTag("ai_memory_tab_document")
                    )
                    val notesCount = documentMemory?.customNotes?.size ?: 0
                    Tab(
                        selected = selectedTab == 2,
                        onClick = { selectedTab = 2 },
                        text = {
                            Text(
                                text = if (isAr) "ملاحظاتي ($notesCount)" else "Notes ($notesCount)",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (selectedTab == 2) FontWeight.Bold else FontWeight.Medium
                            )
                        },
                        icon = { Icon(Icons.Rounded.NoteAlt, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        modifier = Modifier.testTag("ai_memory_tab_notes")
                    )
                }

                // Scrollable Body
                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    when (selectedTab) {
                        0 -> {
                            // Tier 1 + Master Memory Tier Switches
                            Card(
                                shape = RoundedCornerShape(ScholarRadius.md),
                                border = studioHairlineBorder(0.72f),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    MemoryToggleRow(
                                        title = if (isAr) "تفعيل التعليمات العامة (لكل الملفات)" else "Enable Global Instructions",
                                        subtitle = if (isAr) "تُطبق على أسلوب الشرح والملخصات في جميع المواد" else "Applies style & depth rules across all subjects",
                                        checked = globalMemory.globalMemoryEnabled,
                                        testTag = "ai_memory_global_switch",
                                        onCheckedChange = { enabled ->
                                            onUpdateGlobalMemory(globalMemory.copy(globalMemoryEnabled = enabled))
                                        }
                                    )
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                                    MemoryToggleRow(
                                        title = if (isAr) "تفعيل سياق الجلسة الحالية (Session Context)" else "Enable Session Context",
                                        subtitle = if (isAr) "يتذكر الذكاء الاصطناعي الأسئلة السابقة داخل نفس الجلسة" else "Keeps recent follow-up conversation context active",
                                        checked = globalMemory.sessionContextEnabled,
                                        testTag = "ai_memory_session_switch",
                                        onCheckedChange = { enabled ->
                                            onUpdateGlobalMemory(globalMemory.copy(sessionContextEnabled = enabled))
                                        }
                                    )
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                                    MemoryToggleRow(
                                        title = if (isAr) "تفعيل ذاكرة الملف الخاص + ملاحظاتي" else "Enable Per-PDF Memory & Notes",
                                        subtitle = if (isAr) "يربط الشرح بذاكرة وملاحظات الملف المفتوح حالياً فقط" else "Uses isolated document memory & custom notes",
                                        checked = globalMemory.documentMemoryEnabled && globalMemory.customNotesEnabled,
                                        testTag = "ai_memory_doc_master_switch",
                                        onCheckedChange = { enabled ->
                                            onUpdateGlobalMemory(
                                                globalMemory.copy(
                                                    documentMemoryEnabled = enabled,
                                                    customNotesEnabled = enabled
                                                )
                                            )
                                        }
                                    )
                                }
                            }

                            // 1-Tap Academic Presets
                            Text(
                                text = if (isAr) "قوالب تعليمات جاهزة (إضافة بضغطة واحدة):" else "1-Tap Study Instruction Presets:",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary
                            )

                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                AiInstructionPresets.ALL.forEach { preset ->
                                    val presetText = if (isAr) preset.instructionAr else preset.instructionEn
                                    val isIncluded = globalDraft.contains(presetText.take(24), ignoreCase = true)
                                    FilterChip(
                                        selected = isIncluded,
                                        onClick = {
                                            val updated = if (isIncluded) {
                                                globalDraft.lines()
                                                    .filterNot { it.contains(presetText.take(24), ignoreCase = true) }
                                                    .joinToString("\n")
                                                    .trim()
                                            } else {
                                                if (globalDraft.isBlank()) "- $presetText"
                                                else "${globalDraft.trim()}\n- $presetText"
                                            }
                                            globalDraft = updated
                                            onUpdateGlobalMemory(
                                                globalMemory.copy(
                                                    globalInstructions = updated,
                                                    globalMemoryEnabled = true
                                                )
                                            )
                                        },
                                        label = {
                                            Text(
                                                text = if (isAr) preset.labelAr else preset.labelEn,
                                                style = MaterialTheme.typography.labelSmall
                                            )
                                        },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = Icons.Rounded.AutoAwesome,
                                                contentDescription = null,
                                                modifier = Modifier.size(14.dp)
                                            )
                                        },
                                        modifier = Modifier.testTag("ai_memory_preset_${preset.id}")
                                    )
                                }
                            }

                            // Freeform Global Instructions Editor
                            OutlinedTextField(
                                value = globalDraft,
                                onValueChange = { globalDraft = it },
                                label = {
                                    Text(if (isAr) "تعليماتك الدائمة للذكاء الاصطناعي" else "Your Global Custom Instructions")
                                },
                                placeholder = {
                                    Text(
                                        if (isAr) {
                                            "مثال: اشرح بطريقة مبسطة، حافظ على المصطلحات الإنجليزية، ركّز على نقاط الامتحان..."
                                        } else {
                                            "e.g. Explain simply, preserve English scientific terms, highlight exam traps..."
                                        }
                                    )
                                },
                                minLines = 4,
                                maxLines = 7,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("ai_memory_global_input")
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (globalDraft.isNotBlank()) {
                                    TextButton(
                                        onClick = {
                                            globalDraft = ""
                                            onUpdateGlobalMemory(globalMemory.copy(globalInstructions = ""))
                                        }
                                    ) {
                                        Text(if (isAr) "مسح" else "Clear", color = MaterialTheme.colorScheme.error)
                                    }
                                    Spacer(Modifier.width(8.dp))
                                }
                                Button(
                                    onClick = {
                                        onUpdateGlobalMemory(
                                            globalMemory.copy(globalInstructions = globalDraft.trim())
                                        )
                                    },
                                    modifier = Modifier.testTag("ai_memory_save_global_button")
                                ) {
                                    Text(if (isAr) "حفظ التعليمات العامة" else "Save Global Instructions")
                                }
                            }
                        }

                        1 -> {
                            // Tier 2: Document-Isolated Memory
                            if (activePdfFileId.isNullOrBlank()) {
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = if (isAr) {
                                            "افتح ملف PDF أولاً لتخصيص ذاكرة معزولة لهذا الملف."
                                        } else {
                                            "Open a PDF file first to configure isolated Document Memory."
                                        },
                                        style = MaterialTheme.typography.bodyMedium,
                                        modifier = Modifier.padding(16.dp)
                                    )
                                }
                            } else {
                                // Isolation badge
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.3f)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Lock,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.secondary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = activePdfFileName?.ifBlank { activePdfFileId } ?: activePdfFileId,
                                                style = MaterialTheme.typography.labelLarge,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = if (isAr) {
                                                    "معزولة تماماً: تُستخدم مع هذا الملف فقط ولا تتداخل مع أي ملف PDF آخر."
                                                } else {
                                                    "Strictly isolated: applies ONLY to this PDF and never leaks into other files."
                                                },
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSecondaryContainer
                                            )
                                        }
                                    }
                                }

                                Card(
                                    shape = RoundedCornerShape(14.dp),
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                                ) {
                                    Box(modifier = Modifier.padding(12.dp)) {
                                        MemoryToggleRow(
                                            title = if (isAr) "تفعيل ذاكرة هذا الملف" else "Enable This Document's Memory",
                                            subtitle = if (isAr) "يقرأها الذكاء الاصطناعي مع محتوى صفحات هذا الـ PDF" else "Loaded alongside this PDF's pages",
                                            checked = docEnabled,
                                            testTag = "ai_memory_doc_enabled_switch",
                                            onCheckedChange = { enabled ->
                                                docEnabled = enabled
                                                onUpdateDocumentMemory(docDraft.trim(), enabled)
                                            }
                                        )
                                    }
                                }

                                OutlinedTextField(
                                    value = docDraft,
                                    onValueChange = { docDraft = it },
                                    label = {
                                        Text(if (isAr) "ذاكرة وتعليمات خاصة بهذا الملف" else "Document-Specific Memory & Context")
                                    },
                                    placeholder = {
                                        Text(
                                            if (isAr) {
                                                "مثال: هذه محاضرة الكيمياء الحيوية للأسبوع 3 — الدكتور يركز على المسارات الإنزيمية والجدول في صفحة 4..."
                                            } else {
                                                "e.g. Week 3 Biochemistry lecture — professor emphasizes enzyme pathways and table on p.4..."
                                            }
                                        )
                                    },
                                    minLines = 5,
                                    maxLines = 8,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("ai_memory_doc_input")
                                )

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.End
                                ) {
                                    if (docDraft.isNotBlank()) {
                                        TextButton(
                                            onClick = {
                                                docDraft = ""
                                                onUpdateDocumentMemory("", docEnabled)
                                            }
                                        ) {
                                            Text(if (isAr) "مسح" else "Clear", color = MaterialTheme.colorScheme.error)
                                        }
                                        Spacer(Modifier.width(8.dp))
                                    }
                                    Button(
                                        onClick = { onUpdateDocumentMemory(docDraft.trim(), docEnabled) },
                                        modifier = Modifier.testTag("ai_memory_save_doc_button")
                                    ) {
                                        Text(if (isAr) "حفظ ذاكرة الملف" else "Save Document Memory")
                                    }
                                }
                            }
                        }

                        2 -> {
                            // Tier 4: Custom Study Notes for Active PDF
                            if (activePdfFileId.isNullOrBlank()) {
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = if (isAr) {
                                            "افتح ملف PDF أولاً لإضافة ملاحظاتك الدراسية المرتبطة به."
                                        } else {
                                            "Open a PDF file first to add custom study notes for it."
                                        },
                                        style = MaterialTheme.typography.bodyMedium,
                                        modifier = Modifier.padding(16.dp)
                                    )
                                }
                            } else {
                                Card(
                                    shape = RoundedCornerShape(16.dp),
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = if (isAr) "إضافة ملاحظة جديدة يرجع لها الذكاء الاصطناعي" else "Add Study Note for AI Reference",
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Bold
                                        )
                                        OutlinedTextField(
                                            value = newNoteTitle,
                                            onValueChange = { newNoteTitle = it },
                                            label = { Text(if (isAr) "عنوان مختصر (اختياري)" else "Title (optional)") },
                                            singleLine = true,
                                            shape = RoundedCornerShape(12.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("ai_memory_note_title_input")
                                        )
                                        OutlinedTextField(
                                            value = newNoteContent,
                                            onValueChange = { newNoteContent = it },
                                            label = { Text(if (isAr) "نص الملاحظة أو تنبيه الدكتور" else "Note or professor remark") },
                                            minLines = 2,
                                            maxLines = 4,
                                            shape = RoundedCornerShape(12.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("ai_memory_note_content_input")
                                        )
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            FilterChip(
                                                selected = attachCurrentPage,
                                                onClick = { attachCurrentPage = !attachCurrentPage },
                                                label = {
                                                    Text(
                                                        text = if (isAr) "ربط بالصفحة $currentPdfPageNumber" else "Link to p.$currentPdfPageNumber",
                                                        style = MaterialTheme.typography.labelSmall
                                                    )
                                                }
                                            )
                                            Button(
                                                onClick = {
                                                    val body = newNoteContent.trim()
                                                    if (body.isNotEmpty()) {
                                                        onAddDocumentNote(
                                                            newNoteTitle.trim(),
                                                            body,
                                                            if (attachCurrentPage) currentPdfPageNumber else null
                                                        )
                                                        newNoteTitle = ""
                                                        newNoteContent = ""
                                                    }
                                                },
                                                enabled = newNoteContent.isNotBlank(),
                                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                                modifier = Modifier.testTag("ai_memory_add_note_button")
                                            ) {
                                                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                                Spacer(Modifier.width(4.dp))
                                                Text(if (isAr) "إضافة" else "Add")
                                            }
                                        }
                                    }
                                }

                                val notes = documentMemory?.customNotes.orEmpty()
                                if (notes.isEmpty()) {
                                    Text(
                                        text = if (isAr) {
                                            "لا توجد ملاحظات محفوظة لهذا الملف بعد. أضف تنبيهات الدكتور أو النقاط المهمة ليدمجها الذكاء الاصطناعي في الشرح."
                                        } else {
                                            "No custom notes for this PDF yet. Add key lecture takeaways so the AI integrates them."
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 4.dp)
                                    )
                                } else {
                                    notes.forEach { note ->
                                        CustomNoteRowCard(
                                            note = note,
                                            isAr = isAr,
                                            onDelete = { onDeleteDocumentNote(note.id) }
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

@Composable
private fun MemoryToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    testTag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.width(8.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag)
        )
    }
}

@Composable
private fun CustomNoteRowCard(
    note: CustomMemoryNote,
    isAr: Boolean,
    onDelete: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (note.title.isNotBlank()) {
                        Text(
                            text = note.title,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    if (note.pageHint != null) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.primaryContainer
                        ) {
                            Text(
                                text = if (isAr) "ص ${note.pageHint}" else "p.${note.pageHint}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                            )
                        }
                    }
                }
                Text(
                    text = note.content,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            IconButton(
                onClick = onDelete,
                modifier = Modifier
                    .size(ScholarSizes.minTouchTarget)
                    .testTag("ai_memory_delete_note_${note.id}")
            ) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = if (isAr) "حذف الملاحظة" else "Delete note",
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}
