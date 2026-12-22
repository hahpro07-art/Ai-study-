package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Functions
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.material3.ButtonDefaults
import com.example.R
import com.example.core.AppLanguage
import com.example.core.StudyStrings
import com.example.data.ai.HomeworkSolutionData
import com.example.data.ai.HomeworkSubjectTag
import com.example.data.local.HomeworkSolutionEntity
import com.example.ui.components.AiActionableErrorCard
import com.example.ui.components.BilingualEducationalText
import com.example.ui.components.MathExpressionParser
import com.example.ui.components.MathExpressionText
import com.example.ui.components.ScholarArchitecturalMasthead
import com.example.ui.components.ScholarBadgeTone
import com.example.ui.components.ScholarEmptyState
import com.example.ui.components.ScholarHairlineDivider
import com.example.ui.components.ScholarLoadingState
import com.example.ui.components.ScholarSectionHeader
import com.example.ui.components.ScholarStatusBadge
import com.example.ui.components.WhiteboardVectorCanvas
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.ScholarRadius
import com.example.ui.theme.ScholarSizes
import com.example.ui.theme.ScholarSpacing
import com.example.ui.theme.scholarColors
import com.example.ui.theme.studioHairlineBorder
import com.example.ui.viewmodel.HomeworkSolverUiState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun HomeworkSolverScreen(
    strings: StudyStrings,
    language: AppLanguage,
    solverState: HomeworkSolverUiState,
    history: List<HomeworkSolutionEntity>,
    onSolveProblem: (problemText: String, imageUri: Uri?, subjectTag: HomeworkSubjectTag) -> Unit,
    onAskFollowUp: (String) -> Unit,
    onLoadHistoryItem: (HomeworkSolutionEntity) -> Unit,
    onDeleteHistoryItem: (String) -> Unit,
    onClearSolution: () -> Unit,
    onOpenAiEngineClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var problemText by remember { mutableStateOf("") }
    var selectedSubject by remember { mutableStateOf(HomeworkSubjectTag.MATH) }
    var attachedImageUri by remember { mutableStateOf<Uri?>(null) }
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }
    var cameraError by remember { mutableStateOf<String?>(null) }
    var followUpInput by remember { mutableStateOf("") }

    // Zero-permission Android Photo Picker
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            attachedImageUri = uri
            cameraError = null
        }
    }

    // Camera capture launcher via FileProvider
    val takePictureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        if (success && pendingCameraUri != null) {
            attachedImageUri = pendingCameraUri
            cameraError = null
        }
    }

    fun launchCameraCapture() {
        val dir = File(context.cacheDir, "camera_captures").apply { mkdirs() }
        val photoFile = File(dir, "hw_${System.currentTimeMillis()}.jpg")
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", photoFile)
        pendingCameraUri = uri
        takePictureLauncher.launch(uri)
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            cameraError = null
            launchCameraCapture()
        } else {
            cameraError = strings.solverCameraDenied
        }
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            contentPadding = PaddingValues(horizontal = ScholarSpacing.md, vertical = ScholarSpacing.md),
            verticalArrangement = Arrangement.spacedBy(ScholarSpacing.md),
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = ScholarSizes.maxReadableWidth)
        ) {
            // Unified Problem Composer & Optical Capture Card (No separate banner + separate input card!)
            item {
                val semantic = MaterialTheme.scholarColors
                val isAr = language == AppLanguage.AR
                Surface(
                    shape = RoundedCornerShape(ScholarRadius.lg),
                    border = studioHairlineBorder(0.8f),
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(ScholarSpacing.md),
                        verticalArrangement = Arrangement.spacedBy(ScholarSpacing.sm)
                    ) {
                        // Clean Header
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = if (isAr) "مساعد حل الواجبات" else "HOMEWORK SOLVER",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.secondary
                            )
                            Text(
                                text = strings.solverTitle,
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = strings.solverSubtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        // Subject selector chips
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            HomeworkSubjectTag.entries.forEach { tag ->
                                val selected = selectedSubject == tag
                                FilterChip(
                                    selected = selected,
                                    onClick = { selectedSubject = tag },
                                    shape = RoundedCornerShape(ScholarRadius.xs),
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = MaterialTheme.colorScheme.primary,
                                        selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                                    ),
                                    label = {
                                        Text(
                                            text = if (isAr) tag.arLabel else tag.enLabel,
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                        )
                                    },
                                    modifier = Modifier.testTag("solver_subject_${tag.name.lowercase()}")
                                )
                            }
                        }

                        if (!cameraError.isNullOrBlank()) {
                            Text(
                                text = cameraError.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }

                        // Attached Photo Preview
                        val currentAttachedUri = attachedImageUri
                        if (currentAttachedUri != null) {
                            var previewBitmap by remember(currentAttachedUri) { mutableStateOf<Bitmap?>(null) }
                            LaunchedEffect(currentAttachedUri) {
                                previewBitmap = withContext(Dispatchers.IO) {
                                    runCatching {
                                        context.contentResolver.openInputStream(currentAttachedUri)?.use { stream ->
                                            val opts = BitmapFactory.Options().apply { inSampleSize = 2 }
                                            BitmapFactory.decodeStream(stream, null, opts)
                                        }
                                    }.getOrNull()
                                }
                            }
                            val previewImageBitmap = remember(previewBitmap) {
                                previewBitmap?.takeIf { !it.isRecycled }?.asImageBitmap()
                            }
                            Surface(
                                shape = RoundedCornerShape(ScholarRadius.md),
                                border = studioHairlineBorder(0.75f),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(176.dp)
                            ) {
                                Box(modifier = Modifier.fillMaxSize()) {
                                    if (previewImageBitmap != null) {
                                        Image(
                                            bitmap = previewImageBitmap,
                                            contentDescription = "Homework problem image",
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    } else {
                                        Box(
                                            modifier = Modifier.fillMaxSize(),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                                        }
                                    }
                                    Surface(
                                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                                        shape = CircleShape,
                                        border = studioHairlineBorder(0.6f),
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(8.dp)
                                    ) {
                                        IconButton(
                                            onClick = { attachedImageUri = null }
                                        ) {
                                            Icon(
                                                Icons.Rounded.Close,
                                                contentDescription = strings.solverClearPhoto,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // Problem Text Field
                        OutlinedTextField(
                            value = problemText,
                            onValueChange = { problemText = it },
                            placeholder = { Text(strings.solverProblemHint, style = MaterialTheme.typography.bodyMedium) },
                            minLines = 3,
                            maxLines = 6,
                            shape = RoundedCornerShape(ScholarRadius.sm),
                            colors = OutlinedTextFieldDefaults.colors(
                                unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                                focusedBorderColor = MaterialTheme.colorScheme.secondary
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("solver_problem_input")
                        )

                        // Two-tier responsive action controls (never cramped in Arabic RTL or small phones)
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                FilledTonalButton(
                                    onClick = {
                                        val granted = ContextCompat.checkSelfPermission(
                                            context,
                                            Manifest.permission.CAMERA
                                        ) == PackageManager.PERMISSION_GRANTED
                                        if (granted) {
                                            launchCameraCapture()
                                        } else {
                                            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                                        }
                                    },
                                    shape = RoundedCornerShape(ScholarRadius.sm),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("solver_camera_button")
                                ) {
                                    Icon(Icons.Rounded.CameraAlt, contentDescription = strings.solverTakePhoto, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = strings.solverTakePhoto,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                OutlinedButton(
                                    onClick = {
                                        photoPickerLauncher.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                        )
                                    },
                                    shape = RoundedCornerShape(ScholarRadius.sm),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("solver_gallery_button")
                                ) {
                                    Icon(Icons.Rounded.PhotoLibrary, contentDescription = strings.solverPickGallery, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = strings.solverPickGallery,
                                        style = MaterialTheme.typography.labelLarge,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            Button(
                                onClick = { onSolveProblem(problemText, attachedImageUri, selectedSubject) },
                                enabled = !solverState.isSolving && (problemText.isNotBlank() || attachedImageUri != null),
                                shape = RoundedCornerShape(ScholarRadius.sm),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 50.dp)
                                    .testTag("solver_submit_button")
                            ) {
                                if (solverState.isSolving) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp,
                                        color = MaterialTheme.colorScheme.onPrimary
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(strings.solverSolving, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                } else {
                                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = strings.solverSolveButton,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (solverState.isSolving && solverState.activeSolution == null) {
                item {
                    ScholarLoadingState(label = strings.solverSolving)
                }
            }

            // Error Banner
            if (!solverState.solverError.isNullOrBlank()) {
                item {
                    AiActionableErrorCard(
                        message = solverState.solverError,
                        language = language,
                        onOpenAiEngineClick = onOpenAiEngineClick,
                        onRetry = if (problemText.isNotBlank() || attachedImageUri != null) {
                            { onSolveProblem(problemText, attachedImageUri, selectedSubject) }
                        } else null
                    )
                }
            }

            // Active Step-by-Step Solution View
            solverState.activeSolution?.let { solution ->
                item {
                    HomeworkSolutionCard(
                        solution = solution,
                        strings = strings,
                        language = language,
                        onNewProblem = {
                            problemText = ""
                            attachedImageUri = null
                            onClearSolution()
                        }
                    )
                }

                // Follow-Up Q&A Thread
                item {
                    Surface(
                        shape = RoundedCornerShape(ScholarRadius.md),
                        border = studioHairlineBorder(0.72f),
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(ScholarSpacing.md),
                            verticalArrangement = Arrangement.spacedBy(ScholarSpacing.sm)
                        ) {
                            solverState.followUpTurns.forEach { turn ->
                                Surface(
                                    color = if (turn.isUser) {
                                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainerLow
                                    },
                                    shape = RoundedCornerShape(ScholarRadius.sm),
                                    border = if (turn.isUser) null else studioHairlineBorder(0.55f),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    if (turn.isUser) {
                                        Text(
                                            text = turn.text,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                                            modifier = Modifier.padding(ScholarSpacing.sm)
                                        )
                                    } else {
                                        BilingualEducationalText(
                                            rawText = turn.text,
                                            language = language,
                                            modifier = Modifier.padding(ScholarSpacing.sm)
                                        )
                                    }
                                }
                            }
                            if (solverState.isFollowUpResponding) {
                                ScholarLoadingState(
                                    label = if (language == AppLanguage.AR) "جاري تجهيز الشرح التفصيلي..."
                                    else "Preparing detailed follow-up...",
                                    showSkeletonLines = false
                                )
                            } else if (!solverState.streamingFollowUp.isNullOrBlank()) {
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    shape = RoundedCornerShape(ScholarRadius.sm),
                                    border = studioHairlineBorder(0.55f),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    BilingualEducationalText(
                                        rawText = solverState.streamingFollowUp,
                                        language = language,
                                        modifier = Modifier.padding(ScholarSpacing.sm)
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(ScholarSpacing.xs)
                            ) {
                                OutlinedTextField(
                                    value = followUpInput,
                                    onValueChange = { followUpInput = it },
                                    placeholder = { Text(strings.solverFollowUpHint, style = MaterialTheme.typography.bodySmall) },
                                    maxLines = 2,
                                    shape = RoundedCornerShape(ScholarRadius.sm),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("solver_followup_input")
                                )
                                FilledIconButton(
                                    onClick = {
                                        val q = followUpInput.trim()
                                        if (q.isNotEmpty()) {
                                            followUpInput = ""
                                            onAskFollowUp(q)
                                        }
                                    },
                                    enabled = followUpInput.isNotBlank() && !solverState.isFollowUpResponding,
                                    modifier = Modifier
                                        .size(ScholarSizes.minTouchTarget)
                                        .testTag("solver_followup_send")
                                ) {
                                    Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = strings.send)
                                }
                            }
                        }
                    }
                }
            }

            // Collapsible Solved Problems Archive (Auto-collapses when an active solution is open!)
            item {
                var historyExpanded by remember(solverState.activeSolution != null) {
                    mutableStateOf(solverState.activeSolution == null)
                }
                Surface(
                    shape = RoundedCornerShape(ScholarRadius.md),
                    color = MaterialTheme.colorScheme.surface,
                    border = studioHairlineBorder(0.7f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { historyExpanded = !historyExpanded }
                                .padding(horizontal = ScholarSpacing.md, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.History,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = strings.solverHistoryTitle,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                if (history.isNotEmpty()) {
                                    ScholarStatusBadge(
                                        label = "${history.size}",
                                        tone = ScholarBadgeTone.NEUTRAL
                                    )
                                }
                            }
                            Text(
                                text = if (historyExpanded) "▲" else "▼",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }

                        if (historyExpanded) {
                            ScholarHairlineDivider()
                            if (history.isEmpty()) {
                                Text(
                                    text = strings.solverNoHistory,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(ScholarSpacing.md)
                                )
                            } else {
                                history.forEachIndexed { idx, item ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { onLoadHistoryItem(item) }
                                            .padding(horizontal = ScholarSpacing.md, vertical = ScholarSpacing.sm)
                                            .testTag("solver_history_${item.id}"),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(ScholarSpacing.sm)
                                    ) {
                                        Column(
                                            modifier = Modifier.weight(1f),
                                            verticalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Text(
                                                text = item.problemText,
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.Medium,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            ScholarStatusBadge(
                                                label = item.subjectTag,
                                                tone = ScholarBadgeTone.PRIMARY
                                            )
                                        }
                                        IconButton(
                                            onClick = { onDeleteHistoryItem(item.id) },
                                            modifier = Modifier.size(ScholarSizes.minTouchTarget)
                                        ) {
                                            Icon(
                                                Icons.Rounded.DeleteOutline,
                                                contentDescription = strings.delete,
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                    if (idx < history.lastIndex) {
                                        ScholarHairlineDivider(horizontalInset = ScholarSpacing.md)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(ScholarSpacing.lg)) }
        }
    }
}

@Composable
private fun HomeworkSolutionCard(
    solution: HomeworkSolutionData,
    strings: StudyStrings,
    language: AppLanguage,
    onNewProblem: () -> Unit
) {
    val clipboardManager = LocalClipboardManager.current
    var copiedFeedback by remember(solution.recognizedProblem, solution.finalAnswer) { mutableStateOf(false) }
    val isAr = language == AppLanguage.AR
    Column(verticalArrangement = Arrangement.spacedBy(ScholarSpacing.sm)) {
        // Recognized Problem & Concept Card
        Surface(
            shape = RoundedCornerShape(ScholarRadius.md),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.24f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(ScholarSpacing.md),
                verticalArrangement = Arrangement.spacedBy(ScholarSpacing.sm)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ScholarStatusBadge(
                        label = strings.solverRecognizedLabel,
                        tone = ScholarBadgeTone.PRIMARY,
                        icon = Icons.Rounded.AutoAwesome
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        TextButton(
                            onClick = {
                                val formatted = formatHomeworkSolutionForClipboard(solution, isAr)
                                clipboardManager.setText(AnnotatedString(formatted))
                                copiedFeedback = true
                            },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("solver_copy_solution_button")
                        ) {
                            Icon(
                                imageVector = if (copiedFeedback) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                                contentDescription = if (isAr) "نسخ الحل" else "Copy solution",
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = when {
                                    copiedFeedback && isAr -> "تم النسخ"
                                    copiedFeedback -> "Copied"
                                    isAr -> "نسخ الحل"
                                    else -> "Copy"
                                },
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                        TextButton(
                            onClick = onNewProblem,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("solver_new_problem_button")
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(strings.solverNewProblem, style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
                if (MathExpressionParser.containsStructuredMath(solution.recognizedProblem)) {
                    MathExpressionText(
                        expression = solution.recognizedProblem,
                        textColor = MaterialTheme.colorScheme.onSurface,
                        fontSize = MaterialTheme.typography.bodyLarge.fontSize,
                        fontWeight = FontWeight.SemiBold
                    )
                } else {
                    Text(
                        text = solution.recognizedProblem,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                if (solution.conceptSummary.isNotBlank() || solution.keyFormula.isNotBlank()) {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                        shape = RoundedCornerShape(ScholarRadius.sm),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(ScholarSpacing.sm),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.Functions,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = strings.solverFormulaLabel,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.secondary
                                )
                            }
                            if (solution.keyFormula.isNotBlank()) {
                                MathExpressionText(
                                    expression = solution.keyFormula,
                                    textColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                    fontSize = MaterialTheme.typography.titleMedium.fontSize,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            if (solution.conceptSummary.isNotBlank()) {
                                BilingualEducationalText(
                                    rawText = solution.conceptSummary,
                                    language = language
                                )
                            }
                        }
                    }
                }

                // Visual Vector Diagram if generated
                if (solution.visualPrimitives.isNotEmpty()) {
                    WhiteboardVectorCanvas(
                        primitives = solution.visualPrimitives,
                        caption = solution.keyFormula.ifBlank { solution.detectedSubject },
                        drawProgress = 1f,
                        isActivelyDrawing = false,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        // Step-by-Step Academic Solution Ledger
        if (solution.steps.isNotEmpty()) {
            ScholarSectionHeader(title = strings.solverStepsLabel)
            solution.steps.forEach { step ->
                Surface(
                    shape = RoundedCornerShape(ScholarRadius.md),
                    border = studioHairlineBorder(0.85f),
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Min)
                    ) {
                        Box(
                            modifier = Modifier
                                .width(4.dp)
                                .fillMaxHeight()
                                .background(MaterialTheme.colorScheme.primary)
                        )
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(ScholarSpacing.md),
                            verticalArrangement = Arrangement.spacedBy(ScholarSpacing.xs)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(ScholarRadius.xs),
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(
                                            text = "%02d".format(step.stepNumber),
                                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                                            color = MaterialTheme.colorScheme.onPrimary,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                                Text(
                                    text = step.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            if (step.equation.isNotBlank()) {
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    shape = RoundedCornerShape(ScholarRadius.xs),
                                    border = studioHairlineBorder(0.65f),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    MathExpressionText(
                                        expression = step.equation,
                                        textColor = MaterialTheme.colorScheme.primary,
                                        fontSize = MaterialTheme.typography.bodyLarge.fontSize,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = ScholarSpacing.sm, vertical = 10.dp)
                                    )
                                }
                            }
                            if (step.reasoning.isNotBlank()) {
                                BilingualEducationalText(
                                    rawText = step.reasoning,
                                    language = language
                                )
                            }
                        }
                    }
                }
            }
        }

        // Final Answer Paper-First Signal Blue Highlight Callout
        Surface(
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
            shape = RoundedCornerShape(ScholarRadius.md),
            border = BorderStroke(1.25.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.48f)),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("solver_final_answer_card")
        ) {
            Row(
                modifier = Modifier.padding(ScholarSpacing.md),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(ScholarSpacing.sm)
            ) {
                Surface(
                    shape = RoundedCornerShape(ScholarRadius.xs),
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(38.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(21.dp)
                        )
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = strings.solverFinalAnswerLabel,
                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily),
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold
                    )
                    MathExpressionText(
                        expression = solution.finalAnswer,
                        textColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        fontSize = MaterialTheme.typography.titleMedium.fontSize,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }
        }

        // Alternative Method
        if (solution.alternativeMethod.isNotBlank()) {
            Surface(
                color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.5f),
                shape = RoundedCornerShape(ScholarRadius.md),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(ScholarSpacing.md),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(ScholarSpacing.sm)
                ) {
                    Icon(
                        Icons.Rounded.Lightbulb,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.size(20.dp)
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = strings.solverAltMethodLabel,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                            fontWeight = FontWeight.Bold
                        )
                        BilingualEducationalText(
                            rawText = solution.alternativeMethod,
                            language = language
                        )
                    }
                }
            }
        }
        ScholarHairlineDivider()
    }
}

internal fun formatHomeworkSolutionForClipboard(
    solution: HomeworkSolutionData,
    isArabic: Boolean
): String = buildString {
    appendLine(if (isArabic) "المسألة:" else "Problem:")
    appendLine(solution.recognizedProblem.trim())
    if (solution.keyFormula.isNotBlank()) {
        appendLine()
        appendLine(if (isArabic) "القانون الأساسي: ${solution.keyFormula}" else "Key Formula: ${solution.keyFormula}")
    }
    if (solution.steps.isNotEmpty()) {
        appendLine()
        appendLine(if (isArabic) "خطوات الحل:" else "Steps:")
        solution.steps.forEach { step ->
            appendLine("${step.stepNumber}. ${step.title}")
            if (step.equation.isNotBlank()) appendLine("   ${step.equation}")
            if (step.reasoning.isNotBlank()) appendLine("   ${step.reasoning}")
        }
    }
    if (solution.finalAnswer.isNotBlank()) {
        appendLine()
        appendLine(if (isArabic) "الإجابة النهائية: ${solution.finalAnswer}" else "Final Answer: ${solution.finalAnswer}")
    }
}.trim()
