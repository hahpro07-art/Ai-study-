package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PauseCircleOutline
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.core.AppLanguage
import com.example.data.local.BackgroundTaskEntity
import com.example.data.local.BackgroundTaskStatus
import com.example.ui.theme.ScholarRadius
import com.example.ui.theme.ScholarSizes
import com.example.ui.theme.scholarColors
import com.example.ui.theme.studioHairlineBorder

/**
 * Compact live status pill placed in the app & workspace top bars.
 * Always shows active/queued background tasks or recently finished tasks requiring attention.
 */
@Composable
fun ActiveBackgroundTasksPill(
    tasks: List<BackgroundTaskEntity>,
    language: AppLanguage,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false
) {
    val activeTasks = remember(tasks) { tasks.filter { it.isActive } }
    val failedCount = remember(tasks) {
        tasks.count {
            !it.isDismissedFromBanner && (
                it.status == BackgroundTaskStatus.FAILED ||
                    it.status == BackgroundTaskStatus.COMPLETED_WITH_WARNINGS
                )
        }
    }
    val completedBadgeCount = remember(tasks) {
        tasks.count { !it.isDismissedFromBanner && it.status == BackgroundTaskStatus.COMPLETED }
    }
    val isArabic = language == AppLanguage.AR

    val activeCount = activeTasks.size
    val containerColor = when {
        activeCount > 0 -> MaterialTheme.colorScheme.primaryContainer
        failedCount > 0 -> MaterialTheme.colorScheme.errorContainer
        completedBadgeCount > 0 -> MaterialTheme.colorScheme.secondaryContainer
        else -> MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val contentColor = when {
        activeCount > 0 -> MaterialTheme.colorScheme.onPrimaryContainer
        failedCount > 0 -> MaterialTheme.colorScheme.onErrorContainer
        completedBadgeCount > 0 -> MaterialTheme.colorScheme.onSecondaryContainer
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    val label = when {
        activeCount > 0 -> {
            val pct = (activeTasks.first().progressFraction * 100f).toInt().coerceIn(0, 99)
            if (compact) "$activeCount • $pct%"
            else if (isArabic) "المهام ($activeCount) • $pct%" else "Tasks ($activeCount) • $pct%"
        }
        failedCount > 0 -> {
            if (compact) {
                if (isArabic) "متوقفة ($failedCount)" else "Paused ($failedCount)"
            } else {
                if (isArabic) "مهام متوقفة ($failedCount)" else "Interrupted ($failedCount)"
            }
        }
        completedBadgeCount > 0 -> {
            if (isArabic) "مكتمل ($completedBadgeCount)" else "Done ($completedBadgeCount)"
        }
        else -> {
            if (isArabic) "المهام" else "Tasks"
        }
    }

    Surface(
        onClick = onClick,
        modifier = modifier
            .then(
                if (compact) Modifier.minimumInteractiveComponentSize()
                else Modifier
            )
            .heightIn(min = if (compact) 36.dp else 40.dp)
            .testTag("background_tasks_pill"),
        shape = RoundedCornerShape(999.dp),
        color = containerColor,
        contentColor = contentColor,
        border = BorderStroke(1.dp, contentColor.copy(alpha = 0.22f))
    ) {
        Row(
            modifier = Modifier.padding(
                horizontal = if (compact) 8.dp else 12.dp,
                vertical = if (compact) 4.dp else 6.dp
            ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 6.dp)
        ) {
            if (activeCount > 0) {
                CircularProgressIndicator(
                    modifier = Modifier.size(if (compact) 12.dp else 14.dp),
                    strokeWidth = 2.dp,
                    color = contentColor
                )
            } else if (failedCount > 0) {
                Icon(
                    imageVector = Icons.Rounded.ErrorOutline,
                    contentDescription = if (isArabic) "مهام متوقفة" else "Interrupted tasks",
                    modifier = Modifier.size(if (compact) 14.dp else 16.dp)
                )
            } else if (completedBadgeCount > 0) {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = if (isArabic) "مهام مكتملة" else "Completed tasks",
                    modifier = Modifier.size(if (compact) 14.dp else 16.dp)
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.CloudSync,
                    contentDescription = if (isArabic) "مركز المهام الخلفية" else "Background Task Center",
                    modifier = Modifier.size(if (compact) 14.dp else 16.dp)
                )
            }
            Text(
                text = label,
                style = if (compact) MaterialTheme.typography.labelSmall else MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Full Background Task Center dialog showing Active, Queued/Waiting/Retrying,
 * Interrupted/Failed (e.g., Force Stop), Completed, and Cancelled ScholarAI tasks.
 *
 * Actions:
 * - Tap card or "Open": navigates directly to the exact subject / PDF / page / cached explanation.
 * - Safe Cancel: stops WorkManager cleanly while preserving all saved Room checkpoints.
 * - Resume / Retry: resumes from saved checkpoints without spawning duplicate running tasks.
 * - Dismiss: hides terminal task card ONLY — NEVER cancels active work!
 */
@Composable
fun BackgroundTaskCenterDialog(
    tasks: List<BackgroundTaskEntity>,
    language: AppLanguage,
    onDismissDialog: () -> Unit,
    onOpenTask: (BackgroundTaskEntity) -> Unit,
    onCancelTask: (String) -> Unit,
    onRetryOrResumeTask: (String) -> Unit,
    onDismissTaskCard: (String) -> Unit,
    onRefreshReconciliation: () -> Unit
) {
    val isArabic = language == AppLanguage.AR
    val visibleTasks = remember(tasks) {
        tasks.filter { it.isActive || !it.isDismissedFromBanner }
    }
    val activeTasks = remember(visibleTasks) { visibleTasks.filter { it.isActive } }
    val interruptedTasks = remember(visibleTasks) {
        visibleTasks.filter {
            it.status == BackgroundTaskStatus.FAILED ||
                it.status == BackgroundTaskStatus.CANCELLED ||
                it.status == BackgroundTaskStatus.COMPLETED_WITH_WARNINGS
        }
    }
    val completedTasks = remember(visibleTasks) {
        visibleTasks.filter { it.status == BackgroundTaskStatus.COMPLETED }
    }

    Dialog(
        onDismissRequest = onDismissDialog,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .widthIn(max = 680.dp)
                .heightIn(max = 680.dp)
                .testTag("background_task_center_dialog"),
            shape = RoundedCornerShape(ScholarRadius.xl),
            color = MaterialTheme.colorScheme.surface,
            border = studioHairlineBorder(0.85f),
            tonalElevation = 2.dp
        ) {
            Column(
                modifier = Modifier.padding(20.dp)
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
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(24.dp)
                        )
                        Column {
                            Text(
                                text = if (isArabic) "مركز المهام الخلفية" else "Background Task Center",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = if (isArabic) {
                                    "تستمر المعالجة حتى بعد الخروج من التطبيق أو قفل الشاشة"
                                } else {
                                    "Tasks keep running when you leave ScholarAI or lock the screen"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = onRefreshReconciliation,
                            modifier = Modifier
                                .size(ScholarSizes.minTouchTarget)
                                .testTag("task_center_refresh_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = if (isArabic) "تحديث الحالة" else "Refresh status"
                            )
                        }
                        IconButton(
                            onClick = onDismissDialog,
                            modifier = Modifier
                                .size(ScholarSizes.minTouchTarget)
                                .testTag("task_center_close_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = if (isArabic) "إغلاق" else "Close"
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Honest OS constraint notice (Force Stop / battery optimization)
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Info,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = if (isArabic) {
                                "إغلاق هذه النافذة لا يوقف المهام الجارية. في حال الإيقاف الإجباري (Force Stop) من إعدادات Android، يُحفظ كل تقدم مكتمل لتستأنفه بنقرة واحدة عند العودة."
                            } else {
                                "Closing this panel never cancels running tasks. If Android Force Stop kills the app, saved checkpoints are preserved for one-tap Resume on return."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                if (visibleTasks.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 36.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CloudSync,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                modifier = Modifier.size(40.dp)
                            )
                            Text(
                                text = if (isArabic) "لا توجد مهام خلفية حالياً" else "No background tasks right now",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = if (isArabic) {
                                    "عند بناء خريطة المعرفة أو إضافة صفحات ناقصة أو توليد شرح كامل، ستظهر حالتها هنا بشكل حي."
                                } else {
                                    "Knowledge Map indexing, incremental page additions, OCR, and full study explanations appear live here."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(bottom = 8.dp)
                    ) {
                        if (activeTasks.isNotEmpty()) {
                            item(key = "hdr_active") {
                                SectionHeaderText(
                                    text = if (isArabic) "مهام نشطة (${activeTasks.size})" else "Active Tasks (${activeTasks.size})"
                                )
                            }
                            items(activeTasks, key = { it.taskId }) { task ->
                                BackgroundTaskRowCard(
                                    task = task,
                                    language = language,
                                    onOpen = { onOpenTask(task) },
                                    onCancel = { onCancelTask(task.taskId) },
                                    onRetryOrResume = { onRetryOrResumeTask(task.taskId) },
                                    onDismissCard = { onDismissTaskCard(task.taskId) }
                                )
                            }
                        }

                        if (interruptedTasks.isNotEmpty()) {
                            item(key = "hdr_interrupted") {
                                SectionHeaderText(
                                    text = if (isArabic) "متوقفة / قابلة للاستئناف (${interruptedTasks.size})" else "Interrupted / Resumable (${interruptedTasks.size})"
                                )
                            }
                            items(interruptedTasks, key = { it.taskId }) { task ->
                                BackgroundTaskRowCard(
                                    task = task,
                                    language = language,
                                    onOpen = { onOpenTask(task) },
                                    onCancel = { onCancelTask(task.taskId) },
                                    onRetryOrResume = { onRetryOrResumeTask(task.taskId) },
                                    onDismissCard = { onDismissTaskCard(task.taskId) }
                                )
                            }
                        }

                        if (completedTasks.isNotEmpty()) {
                            item(key = "hdr_completed") {
                                SectionHeaderText(
                                    text = if (isArabic) "مهام مكتملة (${completedTasks.size})" else "Completed (${completedTasks.size})"
                                )
                            }
                            items(completedTasks, key = { it.taskId }) { task ->
                                BackgroundTaskRowCard(
                                    task = task,
                                    language = language,
                                    onOpen = { onOpenTask(task) },
                                    onCancel = { onCancelTask(task.taskId) },
                                    onRetryOrResume = { onRetryOrResumeTask(task.taskId) },
                                    onDismissCard = { onDismissTaskCard(task.taskId) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionHeaderText(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 4.dp, bottom = 2.dp)
    )
}

@Composable
private fun BackgroundTaskRowCard(
    task: BackgroundTaskEntity,
    language: AppLanguage,
    onOpen: () -> Unit,
    onCancel: () -> Unit,
    onRetryOrResume: () -> Unit,
    onDismissCard: () -> Unit
) {
    val isArabic = language == AppLanguage.AR
    val title = if (isArabic) {
        task.titleAr.ifBlank { task.titleEn.ifBlank { task.documentName } }
    } else {
        task.titleEn.ifBlank { task.titleAr.ifBlank { task.documentName } }
    }
    val statusBadge = statusLabelAndColor(task.status, isArabic)
    val relativeTime = remember(task.updatedAtMillis, isArabic) {
        formatRelativeElapsed(task.updatedAtMillis, isArabic)
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onOpen)
            .testTag("background_task_card_${task.taskId}"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ),
        border = BorderStroke(
            width = 1.dp,
            color = if (task.isActive) MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
            else MaterialTheme.colorScheme.outlineVariant
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (task.documentName.isNotBlank()) {
                        Text(
                            text = buildString {
                                append(task.documentName)
                                if (task.pageRangeCsv.isNotBlank()) {
                                    append(" • ")
                                    append(if (isArabic) "ص ${task.pageRangeCsv}" else "p. ${task.pageRangeCsv}")
                                }
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Spacer(modifier = Modifier.width(8.dp))
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = statusBadge.second.copy(alpha = 0.14f)
                ) {
                    Text(
                        text = statusBadge.first,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = statusBadge.second,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            if (task.currentStage.isNotBlank()) {
                Text(
                    text = task.currentStage,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (task.isActive) {
                val pct = (task.progressFraction * 100f).toInt().coerceIn(0, 100)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    LinearProgressIndicator(
                        progress = { task.progressFraction.coerceIn(0.02f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(999.dp))
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        val counterText = if (task.totalItems > 0) {
                            "${task.completedItems} / ${task.totalItems}"
                        } else {
                            "$pct%"
                        }
                        Text(
                            text = counterText,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = relativeTime,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (task.totalItems > 0) {
                        Text(
                            text = "${task.completedItems}/${task.totalItems}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        Spacer(modifier = Modifier.width(1.dp))
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Schedule,
                            contentDescription = null,
                            modifier = Modifier.size(13.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = relativeTime,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            if (task.errorMessage.isNotBlank() && task.status != BackgroundTaskStatus.COMPLETED) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f)
                ) {
                    Text(
                        text = task.errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = onOpen,
                    modifier = Modifier
                        .heightIn(min = 42.dp)
                        .testTag("task_open_${task.taskId}"),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (isArabic) "فتح" else "Open",
                        style = MaterialTheme.typography.labelMedium
                    )
                }

                if (task.canCancel && task.isActive) {
                    OutlinedButton(
                        onClick = onCancel,
                        modifier = Modifier
                            .heightIn(min = 42.dp)
                            .testTag("task_cancel_${task.taskId}"),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = MaterialTheme.colorScheme.error
                        ),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Cancel,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (isArabic) "إيقاف آمن" else "Safe Cancel",
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }

                if (task.canResume || task.canRetry) {
                    Button(
                        onClick = onRetryOrResume,
                        modifier = Modifier
                            .heightIn(min = 42.dp)
                            .testTag("task_resume_${task.taskId}"),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (isArabic) "استئناف" else "Resume",
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }

                Spacer(modifier = Modifier.weight(1f))

                if (task.isTerminal) {
                    TextButton(
                        onClick = onDismissCard,
                        modifier = Modifier
                            .heightIn(min = 42.dp)
                            .testTag("task_dismiss_${task.taskId}")
                    ) {
                        Text(
                            text = if (isArabic) "إخفاء" else "Dismiss",
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                } else {
                    Icon(
                        imageVector = Icons.Rounded.PauseCircleOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun statusLabelAndColor(status: String, isArabic: Boolean): Pair<String, Color> {
    return when (status) {
        BackgroundTaskStatus.RUNNING -> (if (isArabic) "جارٍ التنفيذ" else "Running") to MaterialTheme.colorScheme.primary
        BackgroundTaskStatus.QUEUED -> (if (isArabic) "في الانتظار" else "Queued") to MaterialTheme.colorScheme.tertiary
        BackgroundTaskStatus.WAITING -> (if (isArabic) "بانتظار الاتصال" else "Waiting") to MaterialTheme.colorScheme.tertiary
        BackgroundTaskStatus.RETRYING -> (if (isArabic) "إعادة محاولة" else "Retrying") to MaterialTheme.colorScheme.tertiary
        BackgroundTaskStatus.COMPLETED -> (if (isArabic) "مكتمل" else "Completed") to MaterialTheme.scholarColors.success
        BackgroundTaskStatus.COMPLETED_WITH_WARNINGS -> (if (isArabic) "مكتمل مع تحذيرات" else "With warnings") to MaterialTheme.scholarColors.warning
        BackgroundTaskStatus.CANCELLED -> (if (isArabic) "موقوف بأمان" else "Paused") to MaterialTheme.colorScheme.secondary
        BackgroundTaskStatus.FAILED -> (if (isArabic) "متوقف" else "Interrupted") to MaterialTheme.colorScheme.error
        else -> status to MaterialTheme.colorScheme.onSurfaceVariant
    }
}

private fun formatRelativeElapsed(updatedAtMillis: Long, isArabic: Boolean): String {
    val diffSec = ((System.currentTimeMillis() - updatedAtMillis) / 1000L).coerceAtLeast(0L)
    return when {
        diffSec < 15L -> if (isArabic) "الآن" else "Just now"
        diffSec < 60L -> if (isArabic) "منذ $diffSec ث" else "${diffSec}s ago"
        diffSec < 3600L -> {
            val mins = diffSec / 60L
            if (isArabic) "منذ $mins د" else "${mins}m ago"
        }
        diffSec < 86400L -> {
            val hrs = diffSec / 3600L
            if (isArabic) "منذ $hrs س" else "${hrs}h ago"
        }
        else -> {
            val days = diffSec / 86400L
            if (isArabic) "منذ $days ي" else "${days}d ago"
        }
    }
}
