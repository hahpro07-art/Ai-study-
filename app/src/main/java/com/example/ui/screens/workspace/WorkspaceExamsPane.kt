package com.example.ui.screens.workspace

import com.example.ui.components.KnowraAlert as AlertDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Quiz
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.example.data.local.PdfFileEntity
import com.example.data.remote.QuizResult
import com.example.domain.exam.ExamGenerationStatus
import com.example.domain.exam.InteractiveExamSession
import com.example.ui.theme.ScholarRadius
import com.example.ui.theme.ScholarSpacing
import com.example.ui.theme.scholarColors
import com.example.ui.theme.studioHairlineBorder

/**
 * Independent Exams destination inside the Subject Workspace (Phase 6).
 * Displays active subject/source context, launch/configure CTA, and a strictly subject-scoped
 * exam library/history supporting open/resume, safe delete confirmation, and conditional regenerate.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WorkspaceExamsPane(
    isArabic: Boolean,
    subjectTitle: String,
    selectedPdf: PdfFileEntity?,
    savedSessions: List<InteractiveExamSession>,
    quizResults: List<QuizResult>,
    onStartExamClick: () -> Unit,
    onResumeSavedExam: (String) -> Unit,
    onChangeFileClick: () -> Unit,
    modifier: Modifier = Modifier,
    onDeleteSavedExam: ((String) -> Unit)? = null,
    onRegenerateSavedExam: ((String) -> Unit)? = null,
    canRegenerateExam: ((InteractiveExamSession) -> Boolean)? = null
) {
    var pendingDeleteId by remember { mutableStateOf<String?>(null) }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("workspace_exams_pane"),
        contentPadding = PaddingValues(ScholarSpacing.md),
        verticalArrangement = Arrangement.spacedBy(ScholarSpacing.md)
    ) {
        // Active file context bar (keeps current study material obvious across tools)
        item(key = "exams_file_context") {
            Surface(
                shape = RoundedCornerShape(ScholarRadius.md),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = studioHairlineBorder(0.6f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Description,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(18.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = selectedPdf?.displayName ?: if (isArabic) "لا يوجد ملف محدد" else com.example.core.uiLabel("No file selected"),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (selectedPdf != null) {
                            val pages = selectedPdf.pageCount.coerceAtLeast(1)
                            Text(
                                text = if (isArabic) "$subjectTitle · $pages صفحة" else "$subjectTitle · $pages ${com.example.core.uiLabel("pages")}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    TextButton(
                        onClick = onChangeFileClick,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("workspace_exams_file_context_button")
                    ) {
                        Text(
                            text = if (isArabic) "تغيير الملف" else com.example.core.uiLabel("Change file"),
                            maxLines = 1
                        )
                    }
                }
            }
        }

        // Primary Exam Creation Surface
        item(key = "exams_primary_action") {
            Surface(
                shape = RoundedCornerShape(ScholarRadius.lg),
                color = MaterialTheme.colorScheme.surface,
                border = studioHairlineBorder(0.75f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(ScholarSpacing.md),
                    verticalArrangement = Arrangement.spacedBy(ScholarSpacing.sm)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(ScholarRadius.sm))
                                .background(MaterialTheme.colorScheme.secondaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Quiz,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = if (isArabic) "الاختبارات" else com.example.core.uiLabel("Exams"),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = if (isArabic) "تدرّب وتابع اختبارات هذه المادة مباشرة من مساحة العمل." else "${com.example.core.uiLabel("Practice and track timed exams for this subject directly in the workspace")}.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Button(
                        onClick = onStartExamClick,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("workspace_exams_start_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = if (isArabic) "بدء اختبار" else com.example.core.uiLabel("Start Exam"),
                            modifier = Modifier.padding(start = 6.dp),
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }

        // Saved / in-progress / completed exams (strictly subject-scoped)
        if (savedSessions.isNotEmpty()) {
            item(key = "exams_saved_header") {
                Text(
                    text = if (isArabic) "الاختبارات المحفوظة" else com.example.core.uiLabel("Saved Exams"),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            items(savedSessions, key = { "saved_exam_${it.blueprint.examId}" }) { session ->
                val bp = session.blueprint
                val genStatus = bp.parsedGenerationStatus
                val isRegenerable = canRegenerateExam?.invoke(session) ?: false
                val statusLabel = when {
                    session.isSubmitted -> if (isArabic) {
                        val pct = if (session.questions.isNotEmpty()) (session.scoreCorrect * 100) / session.questions.size else 0
                        "مكتمل • ${session.scoreCorrect}/${session.questions.size} ($pct%)"
                    } else {
                        val pct = if (session.questions.isNotEmpty()) (session.scoreCorrect * 100) / session.questions.size else 0
                        "Completed • ${session.scoreCorrect}/${session.questions.size} ($pct%)"
                    }
                    genStatus == ExamGenerationStatus.GENERATING -> if (isArabic) "جارٍ التوليد..." else "${com.example.core.uiLabel("Generating")}..."
                    genStatus == ExamGenerationStatus.SOURCE_MISSING -> if (isArabic) "المصدر مفقود" else com.example.core.uiLabel("Source missing")
                    genStatus == ExamGenerationStatus.PAUSED_RETRYABLE -> if (isArabic) "متوقف مؤقتاً" else com.example.core.uiLabel("Paused • Retry")
                    else -> if (isArabic) "قيد التقدم" else com.example.core.uiLabel("In progress")
                }

                Surface(
                    shape = RoundedCornerShape(ScholarRadius.md),
                    color = MaterialTheme.colorScheme.surface,
                    border = studioHairlineBorder(0.6f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("workspace_exam_card_${bp.examId}")
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = bp.title.ifBlank { subjectTitle },
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (bp.sourceScopeLabel.isNotBlank()) {
                                    Text(
                                        text = bp.sourceScopeLabel,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.secondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Text(
                                    text = "$statusLabel · ${if (isArabic) "مجاب" else com.example.core.uiLabel("Answered")}: ${session.answeredCount}/${bp.totalTargetQuestions}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            FilledTonalButton(
                                onClick = { onResumeSavedExam(bp.examId) },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("workspace_exams_resume_${bp.examId}")
                            ) {
                                Text(
                                    text = if (session.isSubmitted) {
                                        if (isArabic) "مراجعة" else com.example.core.uiLabel("Review")
                                    } else {
                                        if (isArabic) "استئناف" else com.example.core.uiLabel("Resume")
                                    },
                                    maxLines = 1
                                )
                            }
                        }

                        if (genStatus == ExamGenerationStatus.GENERATING) {
                            Text(text = "${if (isArabic) "تم الإنشاء" else com.example.core.uiLabel("Generated")}: ${session.generatedCount}/${bp.totalTargetQuestions}", style = MaterialTheme.typography.labelMedium)
                            LinearProgressIndicator(
                                progress = {
                                    session.generatedFraction
                                },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        if (genStatus == ExamGenerationStatus.SOURCE_MISSING || bp.lastGenerationError.isNotBlank()) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.WarningAmber,
                                    contentDescription = null,
                                    tint = MaterialTheme.scholarColors.warning,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = bp.lastGenerationError.ifBlank {
                                        if (isArabic) "ملف المصدر الأصلي غير متاح حالياً." else "${com.example.core.uiLabel("Original source file is unavailable")}."
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.scholarColors.warning,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        if ((isRegenerable && onRegenerateSavedExam != null) || onDeleteSavedExam != null) {
                            HorizontalDivider(color = MaterialTheme.scholarColors.hairlineBorder.copy(alpha = 0.45f))
                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End,
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                if (isRegenerable && onRegenerateSavedExam != null) {
                                    TextButton(
                                        onClick = { onRegenerateSavedExam(bp.examId) },
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("workspace_exams_regen_${bp.examId}")
                                    ) {
                                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text(if (isArabic) "إعادة التوليد" else com.example.core.uiLabel("Regenerate"))
                                    }
                                }
                                if (onDeleteSavedExam != null) {
                                    TextButton(
                                        onClick = { pendingDeleteId = bp.examId },
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("workspace_exams_delete_${bp.examId}")
                                    ) {
                                        Icon(
                                            Icons.Rounded.DeleteOutline,
                                            contentDescription = if (isArabic) "حذف" else com.example.core.uiLabel("Delete"),
                                            tint = MaterialTheme.colorScheme.error,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(Modifier.width(4.dp))
                                        Text(
                                            if (isArabic) "حذف" else com.example.core.uiLabel("Delete"),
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

        // Recent completed results (real data only, calm empty state otherwise)
        item(key = "exams_history_header") {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.History,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = if (isArabic) "النتائج الأخيرة" else com.example.core.uiLabel("Recent Results"),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (quizResults.isEmpty()) {
            item(key = "exams_empty_history") {
                Surface(
                    shape = RoundedCornerShape(ScholarRadius.md),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = studioHairlineBorder(0.45f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = if (isArabic) "لا توجد نتائج اختبارات مكتملة بعد." else "${com.example.core.uiLabel("No completed exam results yet")}.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(ScholarSpacing.md)
                    )
                }
            }
        } else {
            items(quizResults.take(8), key = { it.id.ifBlank { "${it.quizTitle}_${it.score}_${it.totalQuestions}" } }) { result ->
                Surface(
                    shape = RoundedCornerShape(ScholarRadius.md),
                    color = MaterialTheme.colorScheme.surface,
                    border = studioHairlineBorder(0.55f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = result.quizTitle.ifBlank { subjectTitle },
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${result.score} / ${result.totalQuestions}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(ScholarRadius.sm),
                            color = MaterialTheme.scholarColors.hairlineBorder.copy(alpha = 0.25f)
                        ) {
                            Text(
                                text = "${result.percentage}%",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }
        }
    }

    pendingDeleteId?.let { examId ->
        AlertDialog(
            onDismissRequest = { pendingDeleteId = null },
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
                        pendingDeleteId = null
                        onDeleteSavedExam?.invoke(examId)
                    },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("workspace_exams_delete_confirm")
                ) {
                    Text(if (isArabic) "حذف" else com.example.core.uiLabel("Delete"))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { pendingDeleteId = null },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text(if (isArabic) "إلغاء" else com.example.core.uiLabel("Cancel"))
                }
            }
        )
    }
}
