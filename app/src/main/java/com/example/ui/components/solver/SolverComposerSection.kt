package com.example.ui.components.solver

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.AppLanguage
import com.example.core.StudyStrings
import com.example.data.ai.HomeworkSubjectTag
import com.example.ui.components.ScholarBadgeTone
import com.example.ui.components.ScholarStatusBadge
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.ScholarRadius
import com.example.ui.theme.ScholarSizes
import com.example.ui.theme.ScholarSpacing
import com.example.ui.theme.studioHairlineBorder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun SolverCompactQuestionBanner(
    language: AppLanguage,
    subjectLabel: String,
    problemPreview: String,
    hasAttachedImage: Boolean,
    onExpandComposer: () -> Unit,
    onNewProblem: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isAr = language == AppLanguage.AR
    Surface(
        shape = RoundedCornerShape(ScholarRadius.md),
        color = MaterialTheme.colorScheme.surface,
        border = studioHairlineBorder(0.78f),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = ScholarSpacing.md, vertical = ScholarSpacing.xs),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ScholarStatusBadge(
                        label = subjectLabel,
                        tone = ScholarBadgeTone.SECONDARY
                    )
                    if (hasAttachedImage) {
                        ScholarStatusBadge(
                            label = if (isAr) "صورة مرفقة" else com.example.core.uiLabel("Photo"),
                            tone = ScholarBadgeTone.NEUTRAL
                        )
                    }
                }
                Text(
                    text = problemPreview.ifBlank {
                        if (isAr) "مسألة مصوّرة" else com.example.core.uiLabel("Captured problem")
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            TextButton(
                onClick = onExpandComposer,
                modifier = Modifier
                    .heightIn(min = ScholarSizes.minTouchTarget)
                    .testTag("solver_edit_problem_button")
            ) {
                Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text(
                    text = if (isAr) "تعديل" else com.example.core.uiLabel("Edit"),
                    style = MaterialTheme.typography.labelLarge
                )
            }
            FilledTonalButton(
                onClick = onNewProblem,
                shape = RoundedCornerShape(ScholarRadius.sm),
                modifier = Modifier.heightIn(min = ScholarSizes.minTouchTarget)
            ) {
                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text(
                    text = if (isAr) "جديد" else com.example.core.uiLabel("New"),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

@Composable
fun SolverProblemComposerCard(
    strings: StudyStrings,
    language: AppLanguage,
    problemText: String,
    onProblemTextChange: (String) -> Unit,
    selectedSubject: HomeworkSubjectTag,
    onSelectSubject: (HomeworkSubjectTag) -> Unit,
    attachedImageUri: Uri?,
    onClearImage: () -> Unit,
    cameraError: String?,
    isSolving: Boolean,
    hasActiveSolution: Boolean,
    onCollapseComposer: () -> Unit,
    onTakePhotoClick: () -> Unit,
    onPickGalleryClick: () -> Unit,
    onSolveClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isAr = language == AppLanguage.AR

    Surface(
        shape = RoundedCornerShape(ScholarRadius.lg),
        border = studioHairlineBorder(0.85f),
        color = MaterialTheme.colorScheme.surface,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(ScholarSpacing.md),
            verticalArrangement = Arrangement.spacedBy(ScholarSpacing.sm)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = if (hasActiveSolution) (if (isAr) "تعديل المسألة" else com.example.core.uiLabel("Edit", language))
                            else strings.solverNewProblem,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = strings.solverSubtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (hasActiveSolution) {
                    IconButton(
                        onClick = onCollapseComposer,
                        modifier = Modifier.size(ScholarSizes.minTouchTarget)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = if (isAr) "إخفاء" else com.example.core.uiLabel("Collapse")
                        )
                    }
                }
            }

            // Subject domain selector chips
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
                        onClick = { onSelectSubject(tag) }, enabled = !isSolving,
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
                        modifier = Modifier
                            .heightIn(min = ScholarSizes.minTouchTarget)
                            .testTag("solver_subject_${tag.name.lowercase()}")
                    )
                }
            }

            if (!cameraError.isNullOrBlank()) {
                Text(
                    text = cameraError,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            // Attached image preview
            if (attachedImageUri != null) {
                var previewBitmap by remember(attachedImageUri) { mutableStateOf<Bitmap?>(null) }
                LaunchedEffect(attachedImageUri) {
                    previewBitmap = withContext(Dispatchers.IO) {
                        runCatching {
                            context.contentResolver.openInputStream(attachedImageUri)?.use { stream ->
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
                        .height(168.dp)
                ) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        if (previewImageBitmap != null) {
                            Image(
                                bitmap = previewImageBitmap,
                                contentDescription = if (isAr) "صورة المسألة" else com.example.core.uiLabel("Homework problem image"),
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
                                onClick = onClearImage,
                                modifier = Modifier.size(ScholarSizes.minTouchTarget)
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

            var editor by remember { mutableStateOf(androidx.compose.ui.text.input.TextFieldValue(
                problemText, androidx.compose.ui.text.TextRange(problemText.length))) }
            LaunchedEffect(problemText) {
                if (editor.text != problemText) editor = androidx.compose.ui.text.input.TextFieldValue(
                    problemText, androidx.compose.ui.text.TextRange(problemText.length))
            }
            OutlinedTextField(
                value = editor,
                onValueChange = { editor = it; onProblemTextChange(it.text) },
                enabled = !isSolving,
                placeholder = { Text(strings.solverProblemHint, style = MaterialTheme.typography.bodyMedium) },
                minLines = 4,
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

            if (selectedSubject != HomeworkSubjectTag.BIOLOGY) {
                val symbols = when (selectedSubject) {
                    HomeworkSubjectTag.CHEMISTRY -> listOf("→", "⇌", "₂", "₃", "₄", "⁺", "⁻", "Δ")
                    HomeworkSubjectTag.PHYSICS -> listOf("Δ", "θ", "λ", "μ", "Ω", "²", "×", "÷", "π", "√")
                    else -> listOf("²", "√", "π", "×", "÷", "±", "≤", "≥", "∫", "∞")
                }
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    symbols.forEach { symbol ->
                        Surface(
                            onClick = {
                                val from = editor.selection.min
                                val updated = editor.text.replaceRange(from, editor.selection.max, symbol)
                                editor = androidx.compose.ui.text.input.TextFieldValue(updated,
                                    androidx.compose.ui.text.TextRange(from + symbol.length))
                                onProblemTextChange(updated)
                            },
                            enabled = !isSolving,
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.size(44.dp).testTag("solver_symbol_$symbol")
                        ) { Box(contentAlignment = Alignment.Center) { Text(symbol, style = MaterialTheme.typography.titleMedium) } }
                    }
                }
            }

            // Input capture options + Primary Solve action
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilledTonalButton(
                        onClick = onTakePhotoClick, enabled = !isSolving,
                        shape = RoundedCornerShape(ScholarRadius.sm),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = ScholarSizes.minTouchTarget)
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
                        onClick = onPickGalleryClick, enabled = !isSolving,
                        shape = RoundedCornerShape(ScholarRadius.sm),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = ScholarSizes.minTouchTarget)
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
                    onClick = onSolveClick,
                    enabled = !isSolving && (problemText.isNotBlank() || attachedImageUri != null),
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
                    if (isSolving) {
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
