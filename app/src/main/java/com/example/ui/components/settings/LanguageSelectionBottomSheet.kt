package com.example.ui.components.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.core.AcademicLanguageConfig
import com.example.core.AppLanguage
import com.example.core.ExamExplanationLanguage
import com.example.core.ExamLanguage
import com.example.core.LearningLanguage
import com.example.ui.theme.ScholarRadius
import com.example.ui.theme.ScholarSizes
import com.example.ui.theme.ScholarSpacing
import com.example.ui.theme.studioHairlineBorder

/**
 * Unified language configuration bottom sheet hosting all four independent language layers:
 * 1) App UI language (AR / EN)
 * 2) Learning & Smart Teacher explanation language
 * 3) Exam questions language
 * 4) Exam answer explanations language
 *
 * Stages all choices locally and commits only when the user explicitly taps Save.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun LanguageSelectionBottomSheet(
    currentLanguage: AppLanguage,
    onSaveLanguage: (AppLanguage) -> Unit,
    onDismiss: () -> Unit,
    initialAcademicConfig: AcademicLanguageConfig = AcademicLanguageConfig(),
    onSaveAcademicConfig: ((AcademicLanguageConfig) -> Unit)? = null
) {
    var pendingSelection by remember(currentLanguage) { mutableStateOf(currentLanguage) }
    var pendingAcademic by remember(initialAcademicConfig) { mutableStateOf(initialAcademicConfig) }
    val isAr = pendingSelection == AppLanguage.AR
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        shape = com.example.ui.components.KnowraSheetShape,
        dragHandle = { com.example.ui.components.KnowraSheetGrip() },
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = com.example.ui.components.readerSurface,
        modifier = Modifier.testTag("language_selection_bottom_sheet")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = ScholarSpacing.md, vertical = ScholarSpacing.xs),
            verticalArrangement = Arrangement.spacedBy(ScholarSpacing.sm)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(ScholarSpacing.sm)
            ) {
                Text(
                    text = if (isAr) "إعدادات اللغات" else "Language Settings",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )

                Text(
                    text = if (isAr) "1. لغة واجهة التطبيق" else "1. App Interface Language",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )

                LanguageChoiceRow(
                    label = "العربية",
                    directionLabel = "RTL",
                    selected = pendingSelection == AppLanguage.AR,
                    onClick = { pendingSelection = AppLanguage.AR },
                    testTag = "language_option_ar"
                )

                LanguageChoiceRow(
                    label = "English",
                    directionLabel = "LTR",
                    selected = pendingSelection == AppLanguage.EN,
                    onClick = { pendingSelection = AppLanguage.EN },
                    testTag = "language_option_en"
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                UnifiedLanguageChipGroup(
                    label = if (isAr) "2. لغة الشرح والمدرس الذكي" else "2. Learning & Explanation Language",
                    options = LearningLanguage.entries.map { it to it.shortLabel(isAr) },
                    selected = pendingAcademic.learningLanguage,
                    tagPrefix = "learning_lang",
                    onSelect = { pendingAcademic = pendingAcademic.copy(learningLanguage = it) }
                )

                UnifiedLanguageChipGroup(
                    label = if (isAr) "3. لغة أسئلة الامتحان" else "3. Exam Questions Language",
                    options = ExamLanguage.entries.map { it to it.shortLabel(isAr) },
                    selected = pendingAcademic.examLanguage,
                    tagPrefix = "exam_lang",
                    onSelect = { pendingAcademic = pendingAcademic.copy(examLanguage = it) }
                )

                UnifiedLanguageChipGroup(
                    label = if (isAr) "4. لغة شرح إجابات الامتحان" else "4. Exam Explanations Language",
                    options = ExamExplanationLanguage.entries.map { it to it.shortLabel(isAr) },
                    selected = pendingAcademic.examExplanationLanguage,
                    tagPrefix = "exam_explain_lang",
                    onSelect = { pendingAcademic = pendingAcademic.copy(examExplanationLanguage = it) }
                )

                Surface(
                    shape = RoundedCornerShape(ScholarRadius.sm),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = studioHairlineBorder(0.65f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("unified_languages_preview")
                ) {
                    val uiLabel = if (pendingSelection == AppLanguage.AR) "العربية" else "English"
                    val previewText = if (isAr) {
                        "المعاينة: الواجهة $uiLabel • الشرح ${pendingAcademic.learningLanguage.shortLabel(true)} • الأسئلة ${pendingAcademic.examLanguage.shortLabel(true)} • التفسير ${pendingAcademic.effectiveExplanationLanguage.shortLabel(true)}"
                    } else {
                        "Preview: UI $uiLabel • Study ${pendingAcademic.learningLanguage.shortLabel(false)} • Questions ${pendingAcademic.examLanguage.shortLabel(false)} • Rationale ${pendingAcademic.effectiveExplanationLanguage.shortLabel(false)}"
                    }
                    Text(
                        text = previewText,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }

                Spacer(modifier = Modifier.height(ScholarSpacing.xxs))
            }

            Button(
                onClick = {
                    onSaveLanguage(pendingSelection)
                    onSaveAcademicConfig?.invoke(pendingAcademic)
                    onDismiss()
                },
                shape = RoundedCornerShape(ScholarRadius.sm),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = ScholarSizes.buttonHeight)
                    .testTag("language_sheet_save_button")
            ) {
                Text(
                    text = if (isAr) "حفظ" else "Save",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold
                )
            }

            Spacer(modifier = Modifier.height(ScholarSpacing.xs))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T : Enum<T>> UnifiedLanguageChipGroup(
    label: String,
    options: List<Pair<T, String>>,
    selected: T,
    tagPrefix: String,
    onSelect: (T) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface
        )
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            options.forEach { (value, text) ->
                val isSelected = value == selected
                Surface(
                    shape = RoundedCornerShape(ScholarRadius.pill),
                    color = if (isSelected) MaterialTheme.colorScheme.primaryContainer
                    else MaterialTheme.colorScheme.surfaceContainerLow,
                    border = if (isSelected) BorderStroke(1.2.dp, MaterialTheme.colorScheme.primary)
                    else studioHairlineBorder(0.65f),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(ScholarRadius.pill))
                        .semantics { this.selected = isSelected }
                        .clickable { onSelect(value) }
                        .testTag("${tagPrefix}_${value.name.lowercase()}")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = text,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer
                            else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LanguageChoiceRow(
    label: String,
    directionLabel: String,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(ScholarRadius.sm),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer
        else MaterialTheme.colorScheme.surfaceContainerLow,
        border = if (selected) BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
        else studioHairlineBorder(0.65f),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .semantics { this.selected = selected }
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = ScholarSpacing.md, vertical = ScholarSpacing.sm),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(ScholarSpacing.sm)
        ) {
            Icon(
                imageVector = if (selected) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                contentDescription = null,
                tint = if (selected) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(ScholarSizes.iconLg)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer
                else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = directionLabel,
                style = MaterialTheme.typography.labelSmall,
                color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
