package com.example.ui.screens

import android.Manifest
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.ExpandLess
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Functions
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.example.core.AppLanguage
import com.example.core.StudyStrings
import com.example.data.ai.HomeworkSolutionData
import com.example.data.ai.HomeworkSubjectTag
import com.example.data.local.HomeworkSolutionEntity
import com.example.ui.components.AiActionableErrorCard
import com.example.ui.components.BilingualEducationalText
import com.example.domain.text.MathExpressionParser
import com.example.ui.components.MathExpressionText
import com.example.ui.components.ScholarBadgeTone
import com.example.ui.components.ScholarHairlineDivider
import com.example.ui.components.ScholarLoadingState
import com.example.ui.components.ScholarSectionHeader
import com.example.ui.components.ScholarStatusBadge
import com.example.ui.components.WhiteboardVectorCanvas
import com.example.ui.components.solver.SolverCompactQuestionBanner
import com.example.ui.components.solver.SolverFollowUpCard
import com.example.ui.components.solver.SolverHistorySection
import com.example.ui.components.solver.SolverProblemComposerCard
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.ScholarRadius
import com.example.ui.theme.ScholarSizes
import com.example.ui.theme.ScholarSpacing
import com.example.ui.theme.studioHairlineBorder
import com.example.ui.viewmodel.HomeworkSolverUiState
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
    val isAr = language == AppLanguage.AR
    var problemText by rememberSaveable { mutableStateOf("") }
    var selectedSubject by rememberSaveable { mutableStateOf(HomeworkSubjectTag.MATH) }
    var attachedImageUri by rememberSaveable { mutableStateOf<Uri?>(null) }
    var pendingCameraUri by rememberSaveable { mutableStateOf<Uri?>(null) }
    var cameraError by remember { mutableStateOf<String?>(null) }
    var followUpInput by rememberSaveable { mutableStateOf("") }
    var isComposerExpanded by remember(solverState.activeSolutionId, solverState.activeSolution != null) {
        mutableStateOf(solverState.activeSolution == null)
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            attachedImageUri = uri
            cameraError = null
        }
    }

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

    val resetForNewProblem: () -> Unit = {
        followUpInput = ""
        problemText = ""
        attachedImageUri = null
        cameraError = null
        isComposerExpanded = true
        onClearSolution()
    }

    val listState = rememberLazyListState()
    var historyOpen by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(solverState.activeSolutionId, solverState.activeSolution != null, isComposerExpanded) {
        listState.scrollToItem(0)
    }
    val archive: @Composable () -> Unit = {
        LazyColumn(
            contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxSize().testTag("solver_archive")
        ) {
            item {
                OutlinedTextField(
                    value = query, onValueChange = { query = it }, singleLine = true,
                    placeholder = { Text(if (isAr) "ابحث في المسائل" else com.example.core.uiLabel("Search", language)) },
                    shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth().testTag("solver_search")
                )
            }
            item {
                SolverHistorySection(
                    strings = strings,
                    history = history.filter { it.problemText.contains(query.trim(), ignoreCase = true) },
                    hasActiveSolution = false,
                    onLoadHistoryItem = { saved ->
                        if (!solverState.isSolving) {
                            problemText = saved.problemText
                            selectedSubject = HomeworkSubjectTag.entries.firstOrNull { it.key == saved.subjectTag }
                                ?: HomeworkSubjectTag.GENERAL
                            attachedImageUri = null
                            followUpInput = ""
                            cameraError = null
                            historyOpen = false
                            isComposerExpanded = false
                            onLoadHistoryItem(saved)
                        }
                    },
                    onDeleteHistoryItem = onDeleteHistoryItem
                )
            }
        }
    }
    BoxWithConstraints(modifier.fillMaxSize().imePadding().background(MaterialTheme.colorScheme.surfaceContainerLow)) {
        val wide = maxWidth >= 840.dp
        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.Center) {
            Column(Modifier.weight(1f).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
                Row(Modifier.widthIn(max = ScholarSizes.maxReadableWidth).fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.Functions, null, tint = MaterialTheme.colorScheme.primary)
                    Text(strings.navSolver, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f))
                    if (!wide) androidx.compose.material3.IconButton(
                        onClick = { historyOpen = true }, enabled = !solverState.isSolving,
                        modifier = Modifier.testTag("solver_show_history")
                    ) { Icon(Icons.Rounded.History, strings.solverHistoryTitle) }
                }
                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier.widthIn(max = ScholarSizes.maxReadableWidth).fillMaxSize()
                ) {
                    // Answer-First Problem Strip (collapses composer once solution arrives)
                    item {
                        val activeSol = solverState.activeSolution
                        if (activeSol != null && !isComposerExpanded) {
                            SolverCompactQuestionBanner(
                                language = language,
                                subjectLabel = activeSol.detectedSubject.ifBlank {
                                    if (isAr) selectedSubject.arLabel else selectedSubject.enLabel
                                },
                                problemPreview = activeSol.recognizedProblem.ifBlank { problemText },
                                hasAttachedImage = attachedImageUri != null,
                                onExpandComposer = { isComposerExpanded = true },
                                onNewProblem = resetForNewProblem
                            )
                        } else {
                            SolverProblemComposerCard(
                                strings = strings,
                                language = language,
                                problemText = problemText,
                                onProblemTextChange = { problemText = it },
                                selectedSubject = selectedSubject,
                                onSelectSubject = { selectedSubject = it },
                                attachedImageUri = attachedImageUri,
                                onClearImage = { attachedImageUri = null },
                                cameraError = cameraError,
                                isSolving = solverState.isSolving,
                                hasActiveSolution = activeSol != null,
                                onCollapseComposer = { isComposerExpanded = false },
                                onTakePhotoClick = {
                                    val granted = ContextCompat.checkSelfPermission(
                                        context,
                                        Manifest.permission.CAMERA
                                    ) == PackageManager.PERMISSION_GRANTED
                                    if (granted) launchCameraCapture()
                                    else cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                                },
                                onPickGalleryClick = {
                                    photoPickerLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                },
                                onSolveClick = {
                                    onSolveProblem(problemText, attachedImageUri, selectedSubject)
                                }
                            )
                        }
                    }

                    if (solverState.isSolving && solverState.activeSolution == null) {
                        item {
                            ScholarLoadingState(label = strings.solverSolving)
                        }
                    }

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

                    // Answer-First Solution Presentation
                    solverState.activeSolution?.let { solution ->
                        item {
                            HomeworkSolutionCard(
                                solution = solution,
                                strings = strings,
                                language = language,
                                onNewProblem = resetForNewProblem
                            )
                        }

                        item {
                            SolverFollowUpCard(
                                strings = strings,
                                language = language,
                                followUpTurns = solverState.followUpTurns,
                                isResponding = solverState.isFollowUpResponding,
                                streamingReply = solverState.streamingFollowUp,
                                followUpInput = followUpInput,
                                onFollowUpInputChange = { followUpInput = it },
                                onSendFollowUp = onAskFollowUp
                            )
                        }
                    }

                    item { Spacer(Modifier.height(ScholarSpacing.lg)) }
                }
            }
            if (wide) Surface(Modifier.width(320.dp).fillMaxHeight(), color = MaterialTheme.colorScheme.surface) {
                archive()
            }
        }
        if (!wide && historyOpen) {
            androidx.compose.ui.window.Dialog(onDismissRequest = { historyOpen = false }) {
                Surface(shape = RoundedCornerShape(22.dp), modifier = Modifier.fillMaxWidth().fillMaxHeight(.85f)) {
                    Column {
                        TextButton(onClick = { historyOpen = false }, modifier = Modifier.align(Alignment.End)) {
                            Text(if (isAr) "إغلاق" else com.example.core.uiLabel("Close", language))
                        }
                        Box(Modifier.weight(1f)) { archive() }
                    }
                }
            }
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
        // 1. Answer-First Final Result Highlight + Recognized Problem Card
        Surface(
            shape = RoundedCornerShape(ScholarRadius.lg),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)),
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
                                contentDescription = if (isAr) "نسخ الحل" else com.example.core.uiLabel("Copy solution"),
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

                if (solution.recognizedProblem.isNotBlank()) {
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
                }

                // Prominent Final Answer Right at Top of Solution (Answer-First Priority)
                if (solution.finalAnswer.isNotBlank()) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
                        shape = RoundedCornerShape(ScholarRadius.md),
                        border = BorderStroke(1.25.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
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

        // 2. Step-by-Step Academic Solution Ledger
        if (solution.steps.isNotEmpty()) {
            ScholarSectionHeader(
                title = strings.solverStepsLabel,
                countBadge = "${solution.steps.size}"
            )
            solution.steps.forEachIndexed { index, step ->
                var expanded by remember(solution, index) { mutableStateOf(true) }
                Surface(
                    onClick = { expanded = !expanded },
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
                                    modifier = Modifier.weight(1f),
                                    text = step.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Icon(if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                    contentDescription = if (expanded) com.example.core.uiLabel("Collapse", language)
                                        else com.example.core.uiLabel("Expand", language))
                            }
                            if (expanded && step.equation.isNotBlank()) {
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
                            if (expanded && step.reasoning.isNotBlank()) {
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

        // 3. Alternative Method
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
    appendLine(if (isArabic) "المسألة:" else "${com.example.core.uiLabel("Problem")}:")
    appendLine(solution.recognizedProblem.trim())
    if (solution.keyFormula.isNotBlank()) {
        appendLine()
        appendLine(if (isArabic) "القانون الأساسي: ${solution.keyFormula}" else "${com.example.core.uiLabel("Key Formula")}: ${solution.keyFormula}")
    }
    if (solution.steps.isNotEmpty()) {
        appendLine()
        appendLine(if (isArabic) "خطوات الحل:" else "${com.example.core.uiLabel("Steps")}:")
        solution.steps.forEach { step ->
            appendLine("${step.stepNumber}. ${step.title}")
            if (step.equation.isNotBlank()) appendLine("   ${step.equation}")
            if (step.reasoning.isNotBlank()) appendLine("   ${step.reasoning}")
        }
    }
    if (solution.finalAnswer.isNotBlank()) {
        appendLine()
        appendLine(if (isArabic) "الإجابة النهائية: ${solution.finalAnswer}" else "${com.example.core.uiLabel("Final Answer")}: ${solution.finalAnswer}")
    }
}.trim()
