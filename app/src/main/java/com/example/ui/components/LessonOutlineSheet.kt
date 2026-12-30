package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.automirrored.rounded.CompareArrows
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Quiz
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.School
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.AppLanguage
import com.example.data.ai.ClassroomBoard
import com.example.data.ai.ClassroomBoardKind
import com.example.data.ai.ExamDifficulty
import com.example.data.ai.IdeaTeachingStatus
import com.example.data.ai.LessonPreparationPlan
import com.example.data.ai.ProfessorControlAction
import com.example.domain.tutor.LessonPreparationEngine
import com.example.ui.theme.SuccessGreen
import com.example.ui.theme.studioHairlineBorder

/**
 * Clean callback holder connecting the Interactive Multi-Board Classroom UI to StudyAppViewModel.
 */
data class ClassroomActions(
    val onPrepareFullLesson: (forceRebuild: Boolean) -> Unit = {},
    val onSwitchBoard: (boardId: String, autoSpeak: Boolean) -> Unit = { _, _ -> },
    val onJumpToOutlineIdea: (ideaIndex: Int) -> Unit = {},
    val onToggleProfessorInBoard: () -> Unit = {},
    val onFlipProfessorSide: () -> Unit = {},
    val onOpenVoicePicker: () -> Unit = {},
    val onRedrawActiveDiagram: () -> Unit = {},
    val onSetBoardFullscreen: (Boolean) -> Unit = {},
    val onSetOutlineVisible: (Boolean) -> Unit = {},
    val onRecordSegmentPosition: (boardId: String, segmentIndex: Int) -> Unit = { _, _ -> },
    val onMarkSegmentCompleted: (boardId: String, segmentIndex: Int) -> Unit = { _, _ -> },
    val onConfirmForceNextIdea: () -> Unit = {},
    val onDismissIncompleteGuard: () -> Unit = {},
    val onCompleteRemainingPoints: () -> Unit = {},
    val onProfessorControlAction: (action: ProfessorControlAction, currentSegmentText: String) -> Unit = { _, _ -> },
    val onSubmitBoardQuestionAnswer: (boardId: String, questionId: String, answer: String) -> Unit = { _, _, _ -> },
    val onRevealBoardQuestionHint: (boardId: String, questionId: String) -> Unit = { _, _ -> },
    val onRetryBoardQuestion: (boardId: String, questionId: String) -> Unit = { _, _ -> },
    val onUpdateQuizConfig: (count: Int, difficulty: ExamDifficulty, ideaIndices: List<Int>) -> Unit = { _, _, _ -> },
    val onGenerateMultiQuiz: () -> Unit = {},
    val onSelectQuizQuestion: (index: Int) -> Unit = {},
    val onSelectPendingQuizOption: (questionId: String, option: String) -> Unit = { _, _ -> },
    val onSubmitQuizAnswer: (questionId: String, answer: String) -> Unit = { _, _ -> },
    val onRevealQuizHint: (questionId: String) -> Unit = {},
    val onFinishMultiQuiz: () -> Unit = {},
    val onResetMultiQuiz: () -> Unit = {},
    val onRetestWeakQuizIdeas: () -> Unit = {}
)

/**
 * Interactive "مخطط الشرح" (Lesson Outline) sheet showing the full lesson structure,
 * main ideas, sub-points, explained vs unexplained indicators, linked questions,
 * real progress percentage, and instant one-tap jumping to any idea without restarting.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun LessonOutlineSheet(
    plan: LessonPreparationPlan,
    boards: List<ClassroomBoard>,
    activeBoardId: String,
    progressPercent: Int,
    language: AppLanguage,
    onJumpToIdea: (Int) -> Unit,
    onSwitchBoard: (String) -> Unit,
    onPrepareLesson: () -> Unit,
    onDismiss: () -> Unit
) {
    val isAr = language == AppLanguage.AR
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        shape = com.example.ui.components.KnowraSheetShape,
        dragHandle = { com.example.ui.components.KnowraSheetGrip() },
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = com.example.ui.components.readerSurface,
        modifier = Modifier.testTag("lesson_outline_sheet")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(
                            Icons.Rounded.School,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                    Column {
                        Text(
                            text = if (isAr) "مخطط الشرح التفاعلي" else com.example.core.uiLabel("Interactive Lesson Outline"),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = plan.lessonTitle.ifBlank {
                                if (isAr) "اضغط على أي فكرة للانتقال الفوري إليها" else com.example.core.uiLabel("Tap any idea to jump immediately")
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("close_lesson_outline_button")
                ) {
                    Icon(
                        Icons.Rounded.Close,
                        contentDescription = if (isAr) "إغلاق المخطط" else com.example.core.uiLabel("Close outline")
                    )
                }
            }

            // Progress summary card
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = RoundedCornerShape(14.dp),
                border = studioHairlineBorder(),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val explainedCount = plan.mainIdeas.count { node ->
                        node.isExplained || boards.firstOrNull { it.conceptIndex == node.ideaIndex }?.isExplained == true
                    }
                    val totalIdeas = plan.mainIdeas.size
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (isAr) {
                                "التقدم في الدرس: $progressPercent% ($explainedCount/$totalIdeas أفكار مشروحة)"
                            } else {
                                "${com.example.core.uiLabel("Lesson Progress")}: $progressPercent% ($explainedCount/$totalIdeas ${com.example.core.uiLabel("ideas explained")})"
                            },
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        if (plan.totalIdeasCount > 0) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.Schedule,
                                    contentDescription = null,
                                    modifier = Modifier.size(14.dp),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = if (isAr) "~${(plan.totalIdeasCount * 2).coerceAtLeast(5)} د" else "~${(plan.totalIdeasCount * 2).coerceAtLeast(5)} min",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                    LinearProgressIndicator(
                        progress = { (progressPercent / 100f).coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(7.dp)
                            .clip(RoundedCornerShape(4.dp))
                    )
                }
            }

            // Quick jump pills for utility boards
            if (boards.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    boards.filter { it.kind != ClassroomBoardKind.CONCEPT }.forEach { board ->
                        val icon = when (board.kind) {
                            ClassroomBoardKind.COMPARISON -> Icons.AutoMirrored.Rounded.CompareArrows
                            ClassroomBoardKind.PRACTICE_QA -> Icons.AutoMirrored.Rounded.HelpOutline
                            ClassroomBoardKind.QUIZ -> Icons.Rounded.Quiz
                            else -> Icons.Rounded.AutoAwesome
                        }
                        AssistChip(
                            onClick = { onSwitchBoard(board.id) },
                            leadingIcon = { Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            label = { Text(board.title, style = MaterialTheme.typography.labelMedium) },
                            modifier = Modifier.testTag("outline_jump_${board.id}")
                        )
                    }
                }
            }

            HorizontalDivider()

            if (plan.mainIdeas.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = if (isAr) "لم يُبنَ مخطط الأفكار التفصيلي بعد لهذا الدرس."
                        else "${com.example.core.uiLabel("Detailed idea outline has not been prepared for this lesson yet")}.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(
                        onClick = {
                            onDismiss()
                            onPrepareLesson()
                        },
                        modifier = Modifier.testTag("outline_prepare_lesson_button")
                    ) {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(if (isAr) "تحضير مخطط الدرس والألواح الآن" else com.example.core.uiLabel("Prepare Lesson Outline & Boards"))
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(plan.mainIdeas, key = { it.ideaIndex }) { idea ->
                        val matchingBoard = boards.firstOrNull {
                            it.id == LessonPreparationEngine.conceptBoardId(idea.ideaIndex)
                        }
                        val isActive = activeBoardId == LessonPreparationEngine.conceptBoardId(idea.ideaIndex)
                        val isExplained = idea.isExplained || matchingBoard?.isExplained == true
                        val isPrepared = idea.isPrepared || matchingBoard?.isPrepared == true
                        val questionsCount = matchingBoard?.questions?.size ?: idea.questionCount

                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = if (isActive) {
                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerLowest
                                }
                            ),
                            border = BorderStroke(
                                width = if (isActive) 1.5.dp else 1.dp,
                                color = if (isActive) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.outlineVariant
                            ),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onJumpToIdea(idea.ideaIndex) }
                                .testTag("outline_idea_item_${idea.ideaIndex}")
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(30.dp)
                                            .clip(CircleShape)
                                            .background(
                                                if (isExplained) SuccessGreen.copy(alpha = 0.16f)
                                                else MaterialTheme.colorScheme.surfaceContainerHigh
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = if (isExplained) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                                            contentDescription = null,
                                            tint = if (isExplained) SuccessGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "${idea.ideaIndex + 1}. ${idea.title}",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold
                                        )
                                        if (idea.relationsNote.isNotBlank()) {
                                            Text(
                                                text = idea.relationsNote,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                    Surface(
                                        color = if (isActive) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.secondaryContainer,
                                        shape = RoundedCornerShape(999.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                                        ) {
                                            Icon(
                                                Icons.Rounded.PlayArrow,
                                                contentDescription = null,
                                                modifier = Modifier.size(14.dp),
                                                tint = if (isActive) MaterialTheme.colorScheme.onPrimary
                                                else MaterialTheme.colorScheme.onSecondaryContainer
                                            )
                                            Text(
                                                text = if (isActive) (if (isAr) "الحالية" else com.example.core.uiLabel("Active"))
                                                else (if (isAr) "انتقل" else com.example.core.uiLabel("Jump")),
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = if (isActive) MaterialTheme.colorScheme.onPrimary
                                                else MaterialTheme.colorScheme.onSecondaryContainer
                                            )
                                        }
                                    }
                                }

                                if (idea.subPoints.isNotEmpty()) {
                                    Column(
                                        modifier = Modifier.padding(start = 40.dp),
                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        idea.subPoints.take(4).forEach { sp ->
                                            Text(
                                                text = "• $sp",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }

                                // 5-state lifecycle & completeness status badges row
                                val resolvedStatus = matchingBoard?.teachingStatus ?: idea.status
                                val totalReq = matchingBoard?.checklist?.requiredPoints?.size?.takeIf { it > 0 } ?: idea.subPoints.size
                                val coveredReq = matchingBoard?.checklist?.coveredPoints?.size ?: 0
                                FlowRow(
                                    modifier = Modifier.padding(start = 40.dp),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    OutlineTinyPill(
                                        label = if (isAr) resolvedStatus.arLabel else resolvedStatus.enLabel,
                                        highlight = resolvedStatus == IdeaTeachingStatus.COMPLETED
                                    )
                                    if (totalReq > 0) {
                                        OutlineTinyPill(
                                            label = if (isAr) "تغطية النقاط: $coveredReq/$totalReq" else "${com.example.core.uiLabel("Points")}: $coveredReq/$totalReq",
                                            highlight = coveredReq >= totalReq && totalReq > 0
                                        )
                                    }
                                    if (questionsCount > 0) {
                                        OutlineTinyPill(
                                            label = if (isAr) "$questionsCount أسئلة" else "$questionsCount ${com.example.core.uiLabel("Qs")}",
                                            highlight = false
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
private fun OutlineTinyPill(label: String, highlight: Boolean) {
    Surface(
        color = if (highlight) SuccessGreen.copy(alpha = 0.14f)
        else MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(999.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (highlight) SuccessGreen else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
        )
    }
}
