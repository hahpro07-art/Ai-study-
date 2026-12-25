package com.example.ui.components.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.core.AcademicLanguageConfig
import com.example.core.ExamExplanationLanguage
import com.example.core.ExamLanguage
import com.example.core.LearningLanguage
import com.example.core.PreferencesRepository
import com.example.ui.theme.ScholarRadius
import com.example.ui.theme.ScholarSpacing
import com.example.ui.theme.studioHairlineBorder
import kotlinx.coroutines.launch

/**
 * Independent selectors for Learning Language, Exam Questions Language, and Exam Explanation
 * Language — persisted via DataStore without mutating the App UI Language.
 */
@Composable
fun AcademicLanguagesPreferenceSection(
    isUiAr: Boolean,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefsRepo = remember(context) { PreferencesRepository(context.applicationContext) }
    var config by remember { mutableStateOf(AcademicLanguageConfig()) }

    LaunchedEffect(prefsRepo) {
        config = runCatching { prefsRepo.getAcademicLanguageConfigNow() }
            .getOrDefault(AcademicLanguageConfig())
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(ScholarSpacing.md)
            .testTag("academic_languages_section"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = if (isUiAr) "لغات التعلّم والامتحانات (مستقلة عن الواجهة)" else "Learning & Exam Languages (Independent)",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = if (isUiAr) {
                    "تعديل أي خيار هنا لا يغيّر لغة واجهة التطبيق."
                } else {
                    "Changing these settings never alters the App UI language."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        // Layer 2: Learning / Explanation Language
        IndependentLangChipRow(
            label = if (isUiAr) "لغة الشرح والمدرس الذكي" else "Learning & Explanation Language",
            options = LearningLanguage.entries.map { it to it.shortLabel(isUiAr) },
            selected = config.learningLanguage,
            tagPrefix = "learning_lang",
            onSelect = { next ->
                config = config.copy(learningLanguage = next)
                scope.launch { prefsRepo.setLearningLanguage(next) }
            }
        )

        // Layer 3a: Exam Question Language
        IndependentLangChipRow(
            label = if (isUiAr) "لغة أسئلة الامتحان" else "Exam Questions Language",
            options = ExamLanguage.entries.map { it to it.shortLabel(isUiAr) },
            selected = config.examLanguage,
            tagPrefix = "exam_lang",
            onSelect = { next ->
                config = config.copy(examLanguage = next)
                scope.launch { prefsRepo.setExamLanguage(next) }
            }
        )

        // Layer 3b: Exam Explanation Language
        IndependentLangChipRow(
            label = if (isUiAr) "لغة شرح إجابات الامتحان" else "Exam Explanations Language",
            options = ExamExplanationLanguage.entries.map { it to it.shortLabel(isUiAr) },
            selected = config.examExplanationLanguage,
            tagPrefix = "exam_explain_lang",
            onSelect = { next ->
                config = config.copy(examExplanationLanguage = next)
                scope.launch { prefsRepo.setExamExplanationLanguage(next) }
            }
        )

        val preview = if (isUiAr) {
            "المعاينة: أسئلة ${config.examLanguage.shortLabel(true)} • شرح ${config.effectiveExplanationLanguage.shortLabel(true)}"
        } else {
            "Preview: ${config.examLanguage.shortLabel(false)} questions • ${config.effectiveExplanationLanguage.shortLabel(false)} explanations"
        }
        Surface(
            shape = RoundedCornerShape(ScholarRadius.sm),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = studioHairlineBorder(0.6f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = preview,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
            )
        }
    }
}

@Composable
private fun <T : Enum<T>> IndependentLangChipRow(
    label: String,
    options: List<Pair<T, String>>,
    selected: T,
    tagPrefix: String,
    onSelect: (T) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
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
