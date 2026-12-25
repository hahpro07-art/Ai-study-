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
import androidx.compose.material.icons.rounded.Translate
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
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
import com.example.core.PreferencesRepository
import com.example.ui.theme.ScholarRadius
import com.example.ui.theme.ScholarSizes
import com.example.ui.theme.ScholarSpacing
import com.example.ui.theme.studioHairlineBorder
import kotlinx.coroutines.launch

/**
 * Unified Languages sheet housing all four independent language preferences in one dedicated menu:
 * 1. App UI Language (Arabic / English)
 * 2. Learning & Smart Teacher Explanation Language
 * 3. Exam Questions Language
 * 4. Exam Answer Explanations Language
 *
 * All changes are staged locally and persisted ONLY when the user explicitly taps Save.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LanguageSelectionBottomSheet(
    currentLanguage: AppLanguage,
    onSaveLanguage: (AppLanguage) -> Unit,
    onDismiss: () -> Unit,
    initialAcademicConfig: AcademicLanguageConfig? = null,
    onSaveAcademicConfig: ((AcademicLanguageConfig) -> Unit)? = null
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefsRepo = remember(context) { PreferencesRepository(context.applicationContext) }
    val isAr = currentLanguage == AppLanguage.AR

    var pendingAppLanguage by remember(currentLanguage) { mutableStateOf(currentLanguage) }
    var pendingAcademicConfig by remember(initialAcademicConfig) {
        mutableStateOf(initialAcademicConfig ?: AcademicLanguageConfig())
    }

    LaunchedEffect(prefsRepo, initialAcademicConfig) {
        if (initialAcademicConfig == null) {
            pendingAcademicConfig = runCatching { prefsRepo.getAcademicLanguageConfigNow() }
                .getOrDefault(AcademicLanguageConfig())
        }
    }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(topStart = ScholarRadius.xl, topEnd = ScholarRadius.xl),
        modifier = Modifier.testTag("language_selection_bottom_sheet")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = ScholarSpacing.md, vertical = ScholarSpacing.xs),
            verticalArrangement = Arrangement.spacedBy(ScholarSpacing.sm)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(ScholarSpacing.xs)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Translate,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(ScholarSizes.iconLg)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isAr) "إعدادات اللغات" else "Language Settings",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = if (isAr) {
                            "كل لغة مستقلة عن الأخرى ولا تتغيّر تلقائياً"
                        } else {
                            "Each language preference is fully independent"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
                    .testTag("unified_languages_scroll_body"),
                verticalArrangement = Arrangement.spacedBy(ScholarSpacing.sm)
            ) {
                // 1. App UI Language
                Text(
                    text = if (isAr) "لغة واجهة التطبيق" else "App UI Language",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )

                LanguageChoiceRow(
                    label = "العربية",
                    directionLabel = "RTL",
                    selected = pendingAppLanguage == AppLanguage.AR,
                    onClick = { pendingAppLanguage = AppLanguage.AR },
                    testTag = "language_option_ar"
                )

                LanguageChoiceRow(
                    label = "English",
                    directionLabel = "LTR",
                    selected = pendingAppLanguage == AppLanguage.EN,
                    onClick = { pendingAppLanguage = AppLanguage.EN },
                    testTag = "language_option_en"
                )

                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                    modifier = Modifier.padding(vertical = 2.dp)
                )

                // 2. Learning & Smart Teacher Language
                UnifiedLangChipRow(
                    label = if (isAr) "لغة الشرح والمدرس الذكي" else "Learning & Explanation Language",
                    options = LearningLanguage.entries.map { it to it.shortLabel(isAr) },
                    selected = pendingAcademicConfig.learningLanguage,
                    tagPrefix = "learning_lang",
                    onSelect = { next ->
                        pendingAcademicConfig = pendingAcademicConfig.copy(learningLanguage = next)
                    }
                )

                // 3. Exam Questions Language
                UnifiedLangChipRow(
                    label = if (isAr) "لغة أسئلة الامتحان" else "Exam Questions Language",
                    options = ExamLanguage.entries.map { it to it.shortLabel(isAr) },
                    selected = pendingAcademicConfig.examLanguage,
                    tagPrefix = "exam_lang",
                    onSelect = { next ->
                        pendingAcademicConfig = pendingAcademicConfig.copy(examLanguage = next)
                    }
                )

                // 4. Exam Explanations Language
                UnifiedLangChipRow(
                    label = if (isAr) "لغة شرح إجابات الامتحان" else "Exam Explanations Language",
                    options = ExamExplanationLanguage.entries.map { it to it.shortLabel(isAr) },
                    selected = pendingAcademicConfig.examExplanationLanguage,
                    tagPrefix = "exam_explain_lang",
                    onSelect = { next ->
                        pendingAcademicConfig = pendingAcademicConfig.copy(examExplanationLanguage = next)
                    }
                )

                // Live Preview
                val preview = if (isAr) {
                    "المعاينة: واجهة ${if (pendingAppLanguage == AppLanguage.AR) "العربية" else "English"} • شرح ${pendingAcademicConfig.learningLanguage.shortLabel(true)} • أسئلة ${pendingAcademicConfig.examLanguage.shortLabel(true)} • شرح إجابات ${pendingAcademicConfig.effectiveExplanationLanguage.shortLabel(true)}"
                } else {
                    "Preview: UI ${if (pendingAppLanguage == AppLanguage.AR) "Arabic" else "English"} • Study ${pendingAcademicConfig.learningLanguage.shortLabel(false)} • Questions ${pendingAcademicConfig.examLanguage.shortLabel(false)} • Answers ${pendingAcademicConfig.effectiveExplanationLanguage.shortLabel(false)}"
                }
                Surface(
                    shape = RoundedCornerShape(ScholarRadius.sm),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = studioHairlineBorder(0.6f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("unified_languages_preview")
                ) {
                    Text(
                        text = preview,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(ScholarSpacing.xxs))

            Button(
                onClick = {
                    val academicSnapshot = pendingAcademicConfig
                    onSaveLanguage(pendingAppLanguage)
                    onSaveAcademicConfig?.invoke(academicSnapshot)
                    scope.launch {
                        prefsRepo.setLearningLanguage(academicSnapshot.learningLanguage)
                        prefsRepo.setExamLanguage(academicSnapshot.examLanguage)
                        prefsRepo.setExamExplanationLanguage(academicSnapshot.examExplanationLanguage)
                    }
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
            .heightIn(min = 52.dp)
            .semantics { this.selected = selected }
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = ScholarSpacing.md, vertical = ScholarSpacing.xs),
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T : Enum<T>> UnifiedLangChipRow(
    label: String,
    options: List<Pair<T, String>>,
    selected: T,
    tagPrefix: String,
    onSelect: (T) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.titleSmall,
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
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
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
