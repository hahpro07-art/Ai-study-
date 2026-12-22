package com.example.ui.components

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
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Quiz
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.domain.exam.BatchedInteractiveExamEngine
import com.example.domain.exam.InteractiveExamSession
import com.example.ui.theme.ScholarRadius
import com.example.ui.theme.ScholarSpacing
import com.example.ui.theme.scholarColors
import com.example.ui.theme.studioHairlineBorder

/**
 * Full-screen adaptive host dialog for ScholarAI's batched interactive exam workflow (10..100+ questions).
 * Connects setup, saved-session resume, live batch generation, [BatchedInteractiveExamScreen],
 * and weak-topic retesting into one real, crash-safe user flow.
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
    onStartExam: (requestedCount: Int) -> Unit,
    onGenerateNextBatch: () -> Unit,
    onSelectAnswer: (questionIndex: Int, selected: Set<Int>) -> Unit,
    onToggleFlag: (questionIndex: Int) -> Unit,
    onNavigateToIndex: (Int) -> Unit,
    onSubmitExam: () -> Unit,
    onRetestWeakTopics: () -> Unit,
    onResumeSavedExam: (examId: String) -> Unit,
    onJumpToSource: (fileName: String, pageNumber: Int) -> Unit,
    onClose: () -> Unit
) {
    var selectedQuestionCount by remember { mutableIntStateOf(20) }
    val countChoices = remember { listOf(10, 20, 50, 100) }

    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        BackHandler { onClose() }
        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        Text(
                            text = if (isArabic) "الامتحان التفاعلي • $subjectTitle" else "Interactive Exam • $subjectTitle",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    },
                    navigationIcon = {
                        IconButton(
                            onClick = onClose,
                            modifier = Modifier.testTag("batched_exam_close_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = if (isArabic) "إغلاق" else "Close"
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
                        verticalArrangement = Arrangement.spacedBy(16.dp)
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
                                        text = if (isArabic) "إعداد امتحان جديد بالدفعات" else "Configure Batched Exam",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Text(
                                    text = if (isArabic) {
                                        "توليد دفعات ذكية (10 أسئلة لكل دفعة) مع حفظ تلقائي فوري، ومنع التكرار، وإظهار صريح عند نقص تغطية المادة."
                                    } else {
                                        "Generates in resumable 10-question batches with auto-save, deduplication, and explicit coverage disclosure."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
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
                                Button(
                                    onClick = { onStartExam(selectedQuestionCount) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag("batched_exam_start_button")
                                ) {
                                    Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        if (isArabic) "ابدأ امتحان ($selectedQuestionCount سؤال)"
                                        else "Start $selectedQuestionCount-Question Exam"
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
                                        text = if (isArabic) "امتحانات محفوظة قابلة للاستئناف" else "Saved Exams (Resume)",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                                savedSessions.forEach { saved ->
                                    Surface(
                                        onClick = { onResumeSavedExam(saved.blueprint.examId) },
                                        shape = RoundedCornerShape(ScholarRadius.md),
                                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                                        border = studioHairlineBorder(0.7f),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 48.dp)
                                            .testTag("saved_exam_${saved.blueprint.examId}")
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(14.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = saved.blueprint.title,
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                                Text(
                                                    text = if (saved.isSubmitted) {
                                                        if (isArabic) "مكتمل • ${saved.scoreCorrect}/${saved.questions.size}"
                                                        else "Submitted • ${saved.scoreCorrect}/${saved.questions.size}"
                                                    } else {
                                                        if (isArabic) "تم توليد ${saved.questions.size}/${saved.blueprint.totalTargetQuestions} • مجاب: ${saved.answeredCount}"
                                                        else "Generated ${saved.questions.size}/${saved.blueprint.totalTargetQuestions} • Answered: ${saved.answeredCount}"
                                                    },
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            Text(
                                                text = if (isArabic) "فتح" else "Open",
                                                style = MaterialTheme.typography.labelLarge,
                                                color = MaterialTheme.colorScheme.primary,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    val nextRange = BatchedInteractiveExamEngine.nextBatchRange(activeSession)
                    // Batch status / next batch bar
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
                                        "Generated: ${activeSession.questions.size} / ${activeSession.blueprint.totalTargetQuestions} • Auto-saved"
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(1f)
                                )
                                if (nextRange != null && !activeSession.isSubmitted) {
                                    OutlinedButton(
                                        onClick = onGenerateNextBatch,
                                        enabled = !isGeneratingBatch,
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("batched_exam_next_batch_button")
                                    ) {
                                        if (isGeneratingBatch) {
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
                                            else "Batch ${nextRange.first}-${nextRange.last}"
                                        )
                                    }
                                }
                            }
                            if (isGeneratingBatch) {
                                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            }
                            if (!batchError.isNullOrBlank()) {
                                Text(
                                    text = batchError,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }

                    if (activeSession.questions.isEmpty() && isGeneratingBatch) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .padding(32.dp),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            CircularProgressIndicator()
                            Spacer(Modifier.height(14.dp))
                            Text(
                                text = if (isArabic) "جارٍ إعداد الدفعة الأولى من الأسئلة المسندة بالمادة..." else "Generating first batch of grounded questions...",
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
                                            text = if (isArabic) "ركّز على نقاط الضعف التي أخطأت فيها" else "Retest topics you missed",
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
                                            Text(if (isArabic) "إعادة اختبار الضعف" else "Retest Weak")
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
}
