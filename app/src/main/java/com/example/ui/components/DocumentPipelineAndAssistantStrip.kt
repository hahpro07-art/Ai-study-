package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.HourglassTop
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Quiz
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.ViewInAr
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.background.DocumentPipelineSnapshot
import com.example.domain.core.ProcessingLifecycleStatus
import com.example.ui.theme.ScholarRadius
import com.example.ui.theme.scholarColors

/**
 * Calm, truthful document pipeline readiness strip showing real page counts and exact
 * 8-state processing status (including partial search readiness before full completion).
 */
@Composable
fun DocumentPipelineStatusStrip(
    snapshot: DocumentPipelineSnapshot?,
    isArabic: Boolean,
    modifier: Modifier = Modifier
) {
    if (snapshot == null) return
    val colors = MaterialTheme.scholarColors
    val (bg, fg, icon) = when (snapshot.lifecycleStatus) {
        ProcessingLifecycleStatus.COMPLETED ->
            Triple(colors.successContainer, colors.success, Icons.Rounded.CheckCircle)
        ProcessingLifecycleStatus.COMPLETED_WITH_WARNINGS ->
            Triple(colors.warningContainer, colors.warning, Icons.Rounded.WarningAmber)
        ProcessingLifecycleStatus.FAILED_RESUMABLE ->
            Triple(MaterialTheme.colorScheme.errorContainer, MaterialTheme.colorScheme.onErrorContainer, Icons.Rounded.ErrorOutline)
        ProcessingLifecycleStatus.PARTIALLY_READY,
        ProcessingLifecycleStatus.ANALYZING,
        ProcessingLifecycleStatus.INDEXING ->
            Triple(MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer, Icons.Rounded.Sync)
        ProcessingLifecycleStatus.EXTRACTING,
        ProcessingLifecycleStatus.WAITING ->
            Triple(MaterialTheme.colorScheme.surfaceContainerHigh, MaterialTheme.colorScheme.onSurfaceVariant, Icons.Rounded.HourglassTop)
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 4.dp)
            .testTag("pipeline_status_strip"),
        shape = RoundedCornerShape(ScholarRadius.md),
        color = bg,
        border = BorderStroke(0.65.dp, fg.copy(alpha = 0.24f))
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = snapshot.lifecycleStatus.label(isArabic),
                    tint = fg,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = snapshot.truthfulProgressSummary(isArabic),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Medium,
                    color = fg,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (!snapshot.lifecycleStatus.isTerminal && snapshot.totalPages > 0) {
                LinearProgressIndicator(
                    progress = { snapshot.truthfulFraction },
                    modifier = Modifier.fillMaxWidth(),
                    color = fg,
                    trackColor = fg.copy(alpha = 0.16f)
                )
            }
        }
    }
}

/**
 * Contextual smart-actions bar consolidating Whiteboard, 3D Explanation, Autonomous Tutor,
 * Interactive Exam, and Knowledge Map as one-tap actions from INSIDE the Central Assistant
 * without losing any existing engine or cluttering primary navigation.
 */
@Composable
fun CentralAssistantSmartActionsStrip(
    isArabic: Boolean,
    onOpenWhiteboard: () -> Unit,
    onOpen3DScene: () -> Unit,
    onOpenAutonomousTutor: () -> Unit,
    onOpenInteractiveExam: () -> Unit,
    onOpenKnowledgeMap: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 8.dp, vertical = 4.dp)
            .testTag("central_assistant_smart_actions_strip"),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AssistChip(
            onClick = onOpenWhiteboard,
            label = { Text(if (isArabic) "السبورة التفاعلية" else "Whiteboard", maxLines = 1) },
            leadingIcon = { Icon(Icons.Rounded.Draw, contentDescription = null, modifier = Modifier.size(16.dp)) },
            modifier = Modifier.heightIn(min = 48.dp).testTag("workspace_smart_whiteboard")
        )
        AssistChip(
            onClick = onOpen3DScene,
            label = { Text(if (isArabic) "عرض 3D" else "3D View", maxLines = 1) },
            leadingIcon = { Icon(Icons.Rounded.ViewInAr, contentDescription = null, modifier = Modifier.size(16.dp)) },
            modifier = Modifier.heightIn(min = 48.dp).testTag("workspace_smart_3d")
        )
        AssistChip(
            onClick = onOpenAutonomousTutor,
            label = { Text(if (isArabic) "المدرس الذاتي" else "Auto Tutor", maxLines = 1) },
            leadingIcon = { Icon(Icons.Rounded.Psychology, contentDescription = null, modifier = Modifier.size(16.dp)) },
            modifier = Modifier.heightIn(min = 48.dp).testTag("workspace_smart_tutor")
        )
        AssistChip(
            onClick = onOpenInteractiveExam,
            label = { Text(if (isArabic) "امتحان تفاعلي" else "Exam", maxLines = 1) },
            leadingIcon = { Icon(Icons.Rounded.Quiz, contentDescription = null, modifier = Modifier.size(16.dp)) },
            modifier = Modifier.heightIn(min = 48.dp).testTag("workspace_smart_exam")
        )
        AssistChip(
            onClick = onOpenKnowledgeMap,
            label = { Text(if (isArabic) "خريطة المعرفة" else "Knowledge Map", maxLines = 1) },
            leadingIcon = { Icon(Icons.Rounded.AccountTree, contentDescription = null, modifier = Modifier.size(16.dp)) },
            modifier = Modifier.heightIn(min = 48.dp).testTag("workspace_smart_map")
        )
    }
}
