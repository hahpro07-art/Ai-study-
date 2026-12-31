package com.example.ui.components

import com.example.ui.components.KnowraDialog as Dialog
import com.example.ui.components.KnowraAlert as AlertDialog
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Quiz
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.example.data.local.PdfFileEntity
import com.example.domain.exam.BatchedInteractiveExamEngine
import com.example.domain.exam.ExamDifficultyPreset
import com.example.domain.exam.ExamGenerationStatus
import com.example.domain.exam.InteractiveExamSession
import com.example.ui.theme.ScholarRadius
import com.example.ui.theme.ScholarSpacing
import com.example.ui.theme.scholarColors
import com.example.ui.theme.studioHairlineBorder

import com.example.core.ExamLanguage
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem

@Composable
internal fun ExamLanguageButton(
    isArabic: Boolean,
    selected: ExamLanguage?,
    labels: com.example.core.StudyStrings,
    enabled: Boolean = true,
    onSelect: (ExamLanguage?) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    var query by remember(expanded) { mutableStateOf("") }
    val title = labels.questionLanguage
    val defaultLabel = ExamLanguage.SOURCE.label(isArabic)

    Box {
        androidx.compose.material3.OutlinedButton(
            onClick = { expanded = true },
            enabled = enabled,
            modifier = Modifier.fillMaxWidth().testTag("exam_language_button")
        ) {
            Text("$title · ${selected?.label(isArabic) ?: defaultLabel}")
            Spacer(Modifier.width(8.dp))
            Text("▾")
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false },
            modifier = Modifier.width(296.dp).heightIn(max = 392.dp)) {
            androidx.compose.material3.OutlinedTextField(
                value = query, onValueChange = { query = it }, singleLine = true,
                placeholder = { Text(if (isArabic) "ابحث عن لغة" else com.example.core.uiLabel("Search")) },
                modifier = Modifier.fillMaxWidth().padding(8.dp).testTag("exam_language_search")
            )
            val matches = (listOf<ExamLanguage?>(ExamLanguage.SOURCE) + ExamLanguage.entries.filter { it != ExamLanguage.SOURCE }).filter { option ->
                val term = query.trim()
                if (option == null) defaultLabel.contains(term, true)
                else listOf(option.code, option.label(true), option.label(false),
                    java.util.Locale.forLanguageTag(option.code).getDisplayLanguage(java.util.Locale.ENGLISH)
                ).any { it.contains(term, true) }
            }
            if (matches.isEmpty()) Text(if (isArabic) "لا توجد نتائج" else com.example.core.uiLabel("No results"), Modifier.padding(16.dp))
            matches.forEach { option ->
                DropdownMenuItem(
                    text = { Text(option?.label(isArabic) ?: defaultLabel) },
                    trailingIcon = { if (option == selected) Text("✓") },
                    modifier = Modifier.testTag("exam_language_${option?.code ?: "default"}"),
                    onClick = {
                        expanded = false
                        onSelect(option)
                    }
                )
            }
        }
    }
}

data class ExamCreationRequest(
    val requestedCount: Int,
    val scopeFileId: String?,
    val isExplicitAllFiles: Boolean,
    val allowedQuestionTypes: List<String>,
    val difficultyPreset: ExamDifficultyPreset,
    val examLanguage: ExamLanguage? = null,
    val bilingualPair: com.example.core.BilingualLanguagePair? = null
)

/**
 * Full-screen adaptive host dialog for creating, running, resuming, regenerating, and deleting
 * subject-scoped interactive batched exams (5..100+ questions in 20-question persisted batches).
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun BatchedInteractiveExamDialog(
    isArabic: Boolean,
    subjectTitle: String,
    activeSession: InteractiveExamSession?,
    savedSessions: List<InteractiveExamSession>,
    isGeneratingBatch: Boolean,
    batchError: String?,
    onStartExam: (requestedCount: Int, language: ExamLanguage?) -> Unit,
    onGenerateNextBatch: () -> Unit,
    onSelectAnswer: (questionIndex: Int, selected: Set<Int>) -> Unit,
    onToggleFlag: (questionIndex: Int) -> Unit,
    onNavigateToIndex: (Int) -> Unit,
    onSubmitExam: () -> Unit,
    onRetestWeakTopics: () -> Unit,
    onResumeSavedExam: (examId: String) -> Unit,
    onJumpToSource: (fileName: String, pageNumber: Int) -> Unit,
    onClose: () -> Unit,
    subjectFiles: List<PdfFileEntity> = emptyList(),
    defaultSelectedFileId: String? = null,
    onConfigureAndStartExam: ((ExamCreationRequest) -> Unit)? = null,
    onDeleteSavedExam: ((examId: String) -> Unit)? = null,
    onRegenerateSavedExam: ((examId: String) -> Unit)? = null,
    uiLanguage: com.example.core.AppLanguage = if (isArabic) com.example.core.AppLanguage.AR else com.example.core.AppLanguage.EN,
    canRegenerateExam: ((InteractiveExamSession) -> Boolean)? = null,
    onStartExamWithPair: ((Int, ExamLanguage, com.example.core.BilingualLanguagePair) -> Unit)? = null,
    embedded: Boolean = false
) {
    val labels = com.example.core.stringsFor(uiLanguage)
    val translated = !isArabic && uiLanguage != com.example.core.AppLanguage.EN
    var examLanguage by rememberSaveable(subjectTitle) { mutableStateOf<ExamLanguage?>(com.example.core.AcademicLanguageRuntime.currentExamLanguage) }
    var pairCode by rememberSaveable(subjectTitle) { mutableStateOf(com.example.core.AcademicLanguageRuntime.currentBilingualPair.code) }
    val bilingualPair = com.example.core.BilingualLanguagePair.fromCode(pairCode)
    var selectedQuestionCount by rememberSaveable { mutableIntStateOf(20) }
    var useAllFilesExplicitly by rememberSaveable(defaultSelectedFileId, subjectFiles.map { it.id }) {
        mutableStateOf(defaultSelectedFileId == null && subjectFiles.isEmpty())
    }
    var selectedScopeFileId by rememberSaveable(defaultSelectedFileId, subjectFiles.map { it.id }) {
        mutableStateOf(defaultSelectedFileId ?: subjectFiles.firstOrNull()?.id)
    }
    var includeMcq by rememberSaveable { mutableStateOf(true) }
    var includeTrueFalse by rememberSaveable { mutableStateOf(true) }
    var selectedDifficulty by rememberSaveable { mutableStateOf(ExamDifficultyPreset.MIXED) }
    var pendingDeleteExamId by remember { mutableStateOf<String?>(null) }

    val countChoices = remember { listOf(5, 10, 20, 40, 60, 100) }
    val selectedFileEntity = remember(selectedScopeFileId, subjectFiles) {
        subjectFiles.firstOrNull { it.id == selectedScopeFileId }
    }
    val hasValidSource = if (useAllFilesExplicitly) {
        subjectFiles.isNotEmpty() || onConfigureAndStartExam == null
    } else {
        selectedFileEntity != null || subjectFiles.isEmpty()
    }
    val sourceSummaryText = when {
        useAllFilesExplicitly && subjectFiles.isEmpty() && onConfigureAndStartExam == null ->
            if (isArabic) "كل ملفات هذه المادة" else com.example.core.uiLabel("All files in this subject")
        useAllFilesExplicitly && subjectFiles.isNotEmpty() ->
            if (isArabic) "كل ملفات هذه المادة (${subjectFiles.size})" else "${com.example.core.uiLabel("All files in this subject")} (${subjectFiles.size})"
        selectedFileEntity != null -> selectedFileEntity.displayName
        subjectFiles.isEmpty() -> if (isArabic) "لا توجد ملفات مضافة بعد" else com.example.core.uiLabel("No files added yet")
        else -> if (isArabic) "اختر ملفاً" else com.example.core.uiLabel("Select a file")
    }

    val examContent: @Composable () -> Unit = {
        if (!embedded) BackHandler { onClose() }
        Scaffold(
            contentWindowInsets = if (embedded) WindowInsets(0, 0, 0, 0) else ScaffoldDefaults.contentWindowInsets,
            modifier = if (embedded) Modifier.fillMaxSize() else if (activeSession == null) Modifier.widthIn(max = 760.dp).fillMaxWidth()
                .heightIn(max = 800.dp) else Modifier.widthIn(max = 960.dp).fillMaxWidth().fillMaxHeight()
                .clip(RoundedCornerShape(ScholarRadius.lg)),
            topBar = {
                TopAppBar(
                    windowInsets = if (embedded) WindowInsets(0, 0, 0, 0) else TopAppBarDefaults.windowInsets,
                    title = {
                        Text(
                            text = if (isArabic) "الامتحانات • $subjectTitle" else if (translated) "${labels.modeQuiz} • $subjectTitle" else "Exams • $subjectTitle",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    navigationIcon = {
                        IconButton(
                            onClick = onClose,
                            modifier = Modifier.testTag("batched_exam_close_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = if (isArabic) "إغلاق" else com.example.core.uiLabel("Close")
                            )
                        }
                    }
                )
            }
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (activeSession == null) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(ScholarSpacing.md),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(ScholarRadius.lg),
                            color = MaterialTheme.colorScheme.surface,
                            border = studioHairlineBorder(0.75f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(ScholarSpacing.md),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Quiz,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = if (isArabic) "إعداد امتحان جديد" else if (translated) labels.modeQuiz else "Create New Exam",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                }

                                // Source scope selector (selected file default, explicit All Files opt-in)
                                if (subjectFiles.isNotEmpty()) {
                                    Text(
                                        text = if (isArabic) "المصدر" else com.example.core.uiLabel("Source"),
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        subjectFiles.forEach { file ->
                                            FilterChip(
                                                selected = !useAllFilesExplicitly && selectedScopeFileId == file.id,
                                                onClick = {
                                                    useAllFilesExplicitly = false
                                                    selectedScopeFileId = file.id
                                                },
                                                leadingIcon = {
                                                    Icon(Icons.Rounded.Description, contentDescription = null, modifier = Modifier.size(16.dp))
                                                },
                                                label = {
                                                    Text(
                                                        text = file.displayName,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                },
                                                modifier = Modifier
                                                    .heightIn(min = 48.dp)
                                                    .testTag("exam_source_file_${file.id}")
                                            )
                                        }
                                        FilterChip(
                                            selected = useAllFilesExplicitly,
                                            onClick = { useAllFilesExplicitly = true },
                                            leadingIcon = {
                                                Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                                            },
                                            label = {
                                                Text(
                                                    text = if (isArabic) "كل ملفات هذه المادة" else com.example.core.uiLabel("All files in this subject")
                                                )
                                            },
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
                                                .testTag("exam_source_all_files")
                                        )
                                    }
                                }

                                ExamLanguageButton(isArabic, examLanguage ?: ExamLanguage.SOURCE, labels) { examLanguage = it ?: ExamLanguage.SOURCE }
                                if (examLanguage == ExamLanguage.BILINGUAL) {
                                    com.example.ui.components.settings.BilingualPairFields(bilingualPair, uiLanguage, "exam_bilingual") {
                                        pairCode = it.code
                                    }
                                }

                                // Question count
                                Text(
                                    text = if (isArabic) "عدد الأسئلة" else if (translated) labels.quizQuestionCount else "Question Count",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold
                                )
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    countChoices.forEach { count ->
                                        FilterChip(
                                            selected = selectedQuestionCount == count,
                                            onClick = { selectedQuestionCount = count },
                                            label = {
                                                Text(
                                                    if (isArabic) "$count سؤال" else "$count Q",
                                                    fontWeight = if (selectedQuestionCount == count) FontWeight.Bold else FontWeight.Normal
                                                )
                                            },
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
                                                .testTag("batched_exam_count_$count")
                                        )
                                    }
                                }

                                // Supported question types
                                Text(
                                    text = if (isArabic) "أنواع الأسئلة" else com.example.core.uiLabel("Question Types"),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold
                                )
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    FilterChip(
                                        selected = includeMcq,
                                        onClick = {
                                            if (!includeMcq || includeTrueFalse) includeMcq = !includeMcq
                                        },
                                        label = { Text(if (isArabic) "اختيار من متعدد" else if (translated) labels.multipleChoice else "Multiple Choice") },
                                        modifier = Modifier.heightIn(min = 48.dp).testTag("exam_type_mcq")
                                    )
                                    FilterChip(
                                        selected = includeTrueFalse,
                                        onClick = {
                                            if (!includeTrueFalse || includeMcq) includeTrueFalse = !includeTrueFalse
                                        },
                                        label = { Text(if (isArabic) "صح / خطأ" else if (translated) "${uiLanguage.yes} / ${uiLanguage.no}" else "True / False") },
                                        modifier = Modifier.heightIn(min = 48.dp).testTag("exam_type_tf")
                                    )
                                }

                                // Difficulty preset
                                Text(
                                    text = if (isArabic) "مستوى الصعوبة" else if (translated) labels.examDifficultyLabel else "Difficulty",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold
                                )
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    ExamDifficultyPreset.entries.forEach { preset ->
                                        FilterChip(
                                            selected = selectedDifficulty == preset,
                                            onClick = { selectedDifficulty = preset },
                                            label = { Text(if (isArabic) preset.arLabel else when (preset) {
                                                ExamDifficultyPreset.EASY -> labels.sm2Easy
                                                ExamDifficultyPreset.MEDIUM -> labels.mediumLevel
                                                ExamDifficultyPreset.HARD -> labels.sm2Hard
                                                ExamDifficultyPreset.MIXED -> labels.mixedLevel
                                            }) },
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
                                                .testTag("exam_difficulty_${preset.storageKey.lowercase()}")
                                        )
                                    }
                                }

                                // Pre-generation context confirmation strip
                                Surface(
                                    shape = RoundedCornerShape(ScholarRadius.md),
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    border = studioHairlineBorder(0.55f),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("exam_pre_generation_summary")
                                ) {
                                    Column(
                                        modifier = Modifier.padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text(
                                            text = if (isArabic) "ملخص قبل التوليد" else if (translated) labels.modeSummary else "Summary before generation",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        Text(
                                            text = if (isArabic) {
                                                "المادة: $subjectTitle • المصدر: $sourceSummaryText • الأسئلة: $selectedQuestionCount (دفعات من 20)"
                                            } else {
                                                "${com.example.core.uiLabel("Subject")}: $subjectTitle • ${com.example.core.uiLabel("Source")}: $sourceSummaryText • ${com.example.core.uiLabel("Questions")}: $selectedQuestionCount (${com.example.core.uiLabel("batches of 20")})"
                                            },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }

                                if (onConfigureAndStartExam != null && subjectFiles.isEmpty()) {
                                    Surface(
                                        shape = RoundedCornerShape(ScholarRadius.sm),
                                        color = MaterialTheme.scholarColors.warningContainer,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(10.dp),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(Icons.Rounded.WarningAmber, contentDescription = null, tint = MaterialTheme.scholarColors.warning, modifier = Modifier.size(18.dp))
                                            Text(
                                                text = if (isArabic) {
                                                    "أضف ملفات إلى هذه المادة أولاً لتوليد امتحان مسند بالمصادر."
                                                } else {
                                                    "${com.example.core.uiLabel("Add files to this subject first to generate a source-grounded exam")}."
                                                },
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.scholarColors.warning
                                            )
                                        }
                                    }
                                }

                                Button(
                                    onClick = {
                                        val chosenTypes = buildList {
                                            if (includeMcq) add("MCQ")
                                            if (includeTrueFalse) add("TRUE_FALSE")
                                        }.ifEmpty { listOf("MCQ", "TRUE_FALSE") }
                                        if (onConfigureAndStartExam != null) {
                                            onConfigureAndStartExam(
                                                ExamCreationRequest(
                                                    requestedCount = selectedQuestionCount,
                                                    scopeFileId = if (useAllFilesExplicitly) null else selectedScopeFileId,
                                                    isExplicitAllFiles = useAllFilesExplicitly,
                                                    allowedQuestionTypes = chosenTypes,
                                                    difficultyPreset = selectedDifficulty,
                                                    examLanguage = examLanguage ?: ExamLanguage.SOURCE,
                                                    bilingualPair = bilingualPair
                                                )
                                            )
                                        } else if (onStartExamWithPair != null) {
                                            onStartExamWithPair(selectedQuestionCount, examLanguage ?: ExamLanguage.SOURCE, bilingualPair)
                                        } else {
                                            onStartExam(selectedQuestionCount, examLanguage ?: ExamLanguage.SOURCE)
                                        }
                                    },
                                    enabled = hasValidSource && (subjectFiles.isNotEmpty() || onConfigureAndStartExam == null),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag("batched_exam_start_button")
                                ) {
                                    Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        if (isArabic) "ابدأ امتحان ($selectedQuestionCount سؤال)"
                                        else if (translated) "${labels.examStartTimed} ($selectedQuestionCount)" else "Start $selectedQuestionCount-Question Exam"
                                    )
                                }
                            }
                        }

                        if (savedSessions.isNotEmpty()) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.History,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = if (isArabic) "سجل امتحانات هذه المادة" else if (translated) labels.quizHistory else "Exam History",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                                savedSessions.forEach { saved ->
                                    val canRegen = canRegenerateExam?.invoke(saved) ?: false
                                    Surface(
                                        shape = RoundedCornerShape(ScholarRadius.md),
                                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                                        border = studioHairlineBorder(0.7f),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("saved_exam_${saved.blueprint.examId}")
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(14.dp),
                                            verticalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = saved.blueprint.title,
                                                        style = MaterialTheme.typography.bodyMedium,
                                                        fontWeight = FontWeight.SemiBold,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    if (saved.blueprint.sourceScopeLabel.isNotBlank()) {
                                                        Text(
                                                            text = saved.blueprint.sourceScopeLabel,
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = MaterialTheme.colorScheme.secondary,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                    }
                                                    Text(
                                                        text = if (saved.isSubmitted) {
                                                            if (isArabic) "مكتمل • ${saved.scoreCorrect}/${saved.questions.size}"
                                                            else "${com.example.core.uiLabel("Submitted")} • ${saved.scoreCorrect}/${saved.questions.size}"
                                                        } else {
                                                            if (isArabic) "تم توليد ${saved.questions.size}/${saved.blueprint.totalTargetQuestions} • مجاب: ${saved.answeredCount}"
                                                            else "${com.example.core.uiLabel("Generated")} ${saved.questions.size}/${saved.blueprint.totalTargetQuestions} • ${com.example.core.uiLabel("Answered")}: ${saved.answeredCount}"
                                                        },
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                                TextButton(
                                                    onClick = { onResumeSavedExam(saved.blueprint.examId) },
                                                    modifier = Modifier
                                                        .heightIn(min = 48.dp)
                                                        .testTag("saved_exam_open_${saved.blueprint.examId}")
                                                ) {
                                                    Text(if (isArabic) "فتح" else com.example.core.uiLabel("Open"), fontWeight = FontWeight.SemiBold)
                                                }
                                            }
                                            if ((canRegen && onRegenerateSavedExam != null) || onDeleteSavedExam != null) {
                                                HorizontalDivider(color = MaterialTheme.scholarColors.hairlineBorder.copy(alpha = 0.45f))
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.End,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    if (canRegen && onRegenerateSavedExam != null) {
                                                        TextButton(
                                                            onClick = { onRegenerateSavedExam(saved.blueprint.examId) },
                                                            modifier = Modifier
                                                                .heightIn(min = 48.dp)
                                                                .testTag("saved_exam_regen_${saved.blueprint.examId}")
                                                        ) {
                                                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                                            Spacer(Modifier.width(4.dp))
                                                            Text(if (isArabic) "إعادة التوليد" else com.example.core.uiLabel("Regenerate"))
                                                        }
                                                    }
                                                    if (onDeleteSavedExam != null) {
                                                        TextButton(
                                                            onClick = { pendingDeleteExamId = saved.blueprint.examId },
                                                            modifier = Modifier
                                                                .heightIn(min = 48.dp)
                                                                .testTag("saved_exam_delete_${saved.blueprint.examId}")
                                                        ) {
                                                            Icon(
                                                                Icons.Rounded.DeleteOutline,
                                                                contentDescription = if (isArabic) "حذف الامتحان" else com.example.core.uiLabel("Delete exam"),
                                                                tint = MaterialTheme.colorScheme.error,
                                                                modifier = Modifier.size(16.dp)
                                                            )
                                                            Spacer(Modifier.width(4.dp))
                                                            Text(
                                                                if (isArabic) "حذف" else if (translated) labels.delete else "Delete",
                                                                color = MaterialTheme.colorScheme.error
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
                } else {
                    val nextRange = BatchedInteractiveExamEngine.nextBatchRange(activeSession)
                    val isBusy = isGeneratingBatch || activeSession.blueprint.parsedGenerationStatus == ExamGenerationStatus.GENERATING
                    // Batch status / retry / next batch bar
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(0.65.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (isArabic) {
                                        "التوليد: ${activeSession.questions.size} / ${activeSession.blueprint.totalTargetQuestions} • محفوظ تلقائياً"
                                    } else {
                                        "${com.example.core.uiLabel("Generated")}: ${activeSession.questions.size} / ${activeSession.blueprint.totalTargetQuestions} • ${com.example.core.uiLabel("Auto-saved")}"
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(1f)
                                )
                                if (nextRange != null && !activeSession.isSubmitted) {
                                    OutlinedButton(
                                        onClick = onGenerateNextBatch,
                                        enabled = !isBusy,
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("batched_exam_next_batch_button")
                                    ) {
                                        if (isBusy) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(16.dp),
                                                strokeWidth = 2.dp
                                            )
                                        } else {
                                            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                                        }
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            if (isArabic) "دفعة ${nextRange.first}-${nextRange.last}"
                                            else "${com.example.core.uiLabel("Batch")} ${nextRange.first}-${nextRange.last}"
                                        )
                                    }
                                }
                            }
                            if (isBusy) {
                                if (!activeSession.blueprint.coverageSufficient) {
                                    Text(
                                        text = com.example.core.studyProgressCopy(uiLanguage).examAdvisory,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.testTag("exam_coverage_advisory")
                                    )
                                }
                                LinearProgressIndicator(
                                    progress = { activeSession.generatedFraction },
                                    modifier = Modifier.fillMaxWidth().testTag("exam_generation_progress")
                                )
                            }
                            val errorMsg = batchError ?: activeSession.blueprint.lastGenerationError.takeIf { it.isNotBlank() }
                            if (!errorMsg.isNullOrBlank()) {
                                Text(
                                    text = errorMsg,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (activeSession.blueprint.parsedGenerationStatus == ExamGenerationStatus.PARTIAL_WARNING && activeSession.questions.isNotEmpty()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }

                    if (isBusy) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .padding(32.dp),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text("${activeSession.generatedCount} / ${activeSession.blueprint.totalTargetQuestions}", style = MaterialTheme.typography.headlineMedium)
                            Spacer(Modifier.height(14.dp))
                            Text(
                                text = if (isArabic) "جارٍ إعداد أسئلة الامتحان في الخلفية..." else "${com.example.core.uiLabel("Preparing exam questions in the background")}...",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else {
                        Column(modifier = Modifier.weight(1f)) {
                            BatchedInteractiveExamScreen(
                                session = activeSession,
                                isArabic = isArabic,
                                onSelectAnswer = onSelectAnswer,
                                onToggleFlag = onToggleFlag,
                                onNavigateToIndex = onNavigateToIndex,
                                onSubmitExam = onSubmitExam,
                                onJumpToSource = onJumpToSource,
                                onClose = onClose,
                                modifier = Modifier.weight(1f)
                            )

                            if (activeSession.isSubmitted && activeSession.weakTopicWrongCounts.isNotEmpty()) {
                                Surface(
                                    color = MaterialTheme.scholarColors.warningContainer,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 10.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = if (isArabic) "ركّز على نقاط الضعف التي أخطأت فيها" else com.example.core.uiLabel("Retest topics you missed"),
                                            style = MaterialTheme.typography.labelLarge,
                                            color = MaterialTheme.scholarColors.warning,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Button(
                                            onClick = onRetestWeakTopics,
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
                                                .testTag("batched_exam_retest_weak_button")
                                        ) {
                                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text(if (isArabic) "إعادة اختبار الضعف" else com.example.core.uiLabel("Retest Weak"))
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

    if (embedded) {
        examContent()
    } else {
        Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            examContent()
        }
    }

    pendingDeleteExamId?.let { examId ->
        AlertDialog(
            onDismissRequest = { pendingDeleteExamId = null },
            title = { Text(if (isArabic) "حذف الامتحان؟" else "${com.example.core.uiLabel("Delete Exam")}?") },
            text = {
                Text(
                    if (isArabic) "سيتم حذف هذا الامتحان المحفوظ وإجاباته نهائياً من هذه المادة."
                    else "${com.example.core.uiLabel("This saved exam and its answers will be permanently deleted from this subject")}."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        pendingDeleteExamId = null
                        onDeleteSavedExam?.invoke(examId)
                    },
                    modifier = Modifier.heightIn(min = 48.dp).testTag("exam_delete_confirm_button")
                ) {
                    Text(if (isArabic) "حذف" else if (translated) labels.delete else "Delete")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { pendingDeleteExamId = null },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text(if (isArabic) "إلغاء" else if (translated) labels.cancel else "Cancel")
                }
            }
        )
    }
}
