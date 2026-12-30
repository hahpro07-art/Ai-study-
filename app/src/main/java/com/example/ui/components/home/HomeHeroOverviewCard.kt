package com.example.ui.components.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.AppLanguage
import com.example.core.StudyStrings
import com.example.data.remote.StudySubject
import com.example.ui.components.ScholarFolioRingProgress
import com.example.ui.components.ScholarHairlineDivider
import com.example.ui.components.iconForKey
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.ScholarRadius
import com.example.ui.theme.ScholarSizes
import com.example.ui.theme.ScholarSpacing
import com.example.ui.theme.SubjectAccentColors
import com.example.ui.theme.scholarColors
import com.example.ui.theme.studioHairlineBorder
import java.util.Calendar

@Composable
fun HomeAcademicGreetingHeader(
    language: AppLanguage,
    subjectCount: Int,
    dueFlashcardsCount: Int,
    modifier: Modifier = Modifier
) {
    val isAr = language == AppLanguage.AR
    val hour = remember { Calendar.getInstance().get(Calendar.HOUR_OF_DAY) }
    val greeting = when {
        hour < 12 -> if (isAr) "صباح الخير" else com.example.core.uiLabel("Good morning")
        hour < 17 -> if (isAr) "طاب يومك" else com.example.core.uiLabel("Good afternoon")
        else -> if (isAr) "مساء الخير" else com.example.core.uiLabel("Good evening")
    }
    val contextualLine = when {
        subjectCount == 0 -> if (isAr) {
            "أنشئ مادتك الأولى للبدء."
        } else {
            "${com.example.core.uiLabel("Create your first subject to begin")}."
        }
        dueFlashcardsCount > 0 -> if (isAr) {
            "$dueFlashcardsCount بطاقة مستحقة اليوم."
        } else {
            "$dueFlashcardsCount ${com.example.core.uiLabel("flashcards due today")}."
        }
        else -> if (isAr) {
            "تابع من حيث توقفت."
        } else {
            "${com.example.core.uiLabel("Pick up where you left off")}."
        }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            text = if (isAr) "مساحة الدراسة" else com.example.core.uiLabel("STUDY WORKSPACE"),
            style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.secondary
        )
        Text(
            text = greeting,
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground
        )
        Text(
            text = contextualLine,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun HomePrimaryFocusCard(
    strings: StudyStrings,
    language: AppLanguage,
    subjectCount: Int,
    totalFiles: Int,
    overallProgress: Int,
    lastStudiedSubject: StudySubject?,
    onResumeSubject: (StudySubject) -> Unit,
    onAddSubjectClick: () -> Unit,
    onImportMaterialClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isAr = language == AppLanguage.AR
    val semantic = MaterialTheme.scholarColors

    Surface(
        shape = RoundedCornerShape(ScholarRadius.lg),
        color = MaterialTheme.colorScheme.surface,
        border = studioHairlineBorder(0.88f),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Top Accent Hairline
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.06f))
                    .padding(horizontal = ScholarSpacing.md, vertical = ScholarSpacing.md)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = if (isAr) "نظرة عامة على التقدّم" else com.example.core.uiLabel("ACADEMIC PROGRESS"),
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.secondary
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(20.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            HomeInlineStat(label = strings.subjects, value = "$subjectCount")
                            HomeInlineStat(
                                label = if (isAr) "الملفات" else com.example.core.uiLabel("Materials"),
                                value = "$totalFiles"
                            )
                            HomeInlineStat(
                                label = if (isAr) "الإتقان" else com.example.core.uiLabel("Mastery"),
                                value = "$overallProgress%",
                                highlight = true
                            )
                        }
                    }

                    ScholarFolioRingProgress(
                        progress = (overallProgress / 100f).coerceIn(0f, 1f),
                        accentColor = MaterialTheme.colorScheme.secondary,
                        size = 54.dp
                    )
                }
            }

            if (lastStudiedSubject != null) {
                val accent = SubjectAccentColors[
                    lastStudiedSubject.colorIndex.coerceIn(0, SubjectAccentColors.lastIndex)
                ]
                ScholarHairlineDivider()
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(ScholarSpacing.md),
                    verticalArrangement = Arrangement.spacedBy(ScholarSpacing.sm)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(ScholarRadius.sm))
                            .clickable { onResumeSubject(lastStudiedSubject) }
                            .padding(vertical = 4.dp)
                            .testTag("recent_subject_${lastStudiedSubject.id}"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(ScholarRadius.sm))
                                .background(accent.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = iconForKey(lastStudiedSubject.iconKey),
                                contentDescription = null,
                                tint = accent,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = strings.homeContinueLearning,
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.secondary
                            )
                            Text(
                                text = lastStudiedSubject.title,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val resumeMeta = if (lastStudiedSubject.lastFileName.isNotBlank() && lastStudiedSubject.lastPageRead > 0) {
                                strings.lastReadLabel(
                                    lastStudiedSubject.lastFileName.take(30),
                                    lastStudiedSubject.lastPageRead
                                )
                            } else {
                                strings.filesCount(lastStudiedSubject.fileCount) + "  •  " + strings.progressLabel(lastStudiedSubject.progressPercent)
                            }
                            Text(
                                text = resumeMeta,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    // Clear Primary CTA + Direct Import Material CTA (no competing duplicates)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Button(
                            onClick = { onResumeSubject(lastStudiedSubject) },
                            shape = RoundedCornerShape(ScholarRadius.sm),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            ),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                            modifier = Modifier
                                .weight(1.25f)
                                .heightIn(min = ScholarSizes.buttonHeight)
                                .testTag("home_continue_studying_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (isAr) "متابعة الدراسة" else com.example.core.uiLabel("Continue"),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        FilledTonalButton(
                            onClick = onImportMaterialClick,
                            shape = RoundedCornerShape(ScholarRadius.sm),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = ScholarSizes.buttonHeight)
                                .testTag("home_import_material_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.UploadFile,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (isAr) "إضافة ملف" else com.example.core.uiLabel("Add Material"),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            } else {
                ScholarHairlineDivider()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(ScholarSpacing.md),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onAddSubjectClick,
                        shape = RoundedCornerShape(ScholarRadius.sm),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = ScholarSizes.buttonHeight)
                            .testTag("home_primary_create_subject_button")
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = strings.addSubject,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeInlineStat(
    label: String,
    value: String,
    highlight: Boolean = false
) {
    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium.copy(fontFamily = MonoFontFamily),
            fontWeight = FontWeight.Bold,
            color = if (highlight) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
