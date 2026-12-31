package com.example.ui.components.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.core.AcademicLanguageConfig
import com.example.core.AppLanguage
import com.example.core.ExamExplanationLanguage
import com.example.core.ExamLanguage
import com.example.core.LearningLanguage
import com.example.core.settingsLabels
import com.example.ui.theme.ScholarRadius
import com.example.ui.theme.ScholarSizes
import com.example.ui.theme.ScholarSpacing

@OptIn(ExperimentalMaterial3Api::class)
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
    val locale = currentLanguage.resolved()
    val labels = com.example.core.stringsFor(locale)
    val copy = settingsLabels(locale)
    val displayNames = remember(locale) {
        val uiLocale = java.util.Locale.forLanguageTag(locale.code)
        AppLanguage.entries.filterNot { it == AppLanguage.SYSTEM }.associateWith { option ->
            if (option == locale) option.nativeName
            else java.util.Locale.forLanguageTag(option.code).getDisplayName(uiLocale)
                .takeIf { it.isNotBlank() && it != option.code } ?: option.nativeName
        }
    }
    fun name(value: Enum<*>): String = when (value.name) {
        "SYSTEM" -> labels.followSystem + " · " + displayNames.getValue(AppLanguage.SYSTEM.resolved())
        "BILINGUAL" -> displayNames.getValue(pendingAcademic.bilingualPair.primary) + " + " + displayNames.getValue(pendingAcademic.bilingualPair.secondary)
        "SOURCE" -> if (locale == AppLanguage.AR) "حسب لغة الملف" else com.example.core.uiLabel("File language", locale)
        "MATCH_EXAM" -> copy.match + " · " + name(pendingAcademic.examLanguage)
        else -> displayNames.getValue(AppLanguage.valueOf(value.name))
    }

    val direction = if (locale.isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr
    CompositionLocalProvider(LocalLayoutDirection provides direction) {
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
                        .testTag("unified_languages_preview")
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(ScholarSpacing.sm)
                ) {
                    Text(copy.languages, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    LanguageField(
                        copy.interfaceLanguage, listOf(AppLanguage.SYSTEM) + AppLanguage.entries.filter { it != AppLanguage.SYSTEM },
                        pendingSelection, "language_option", ::name
                    ) { pendingSelection = it }
                    LanguageField(
                        labels.aiTutor, LearningLanguage.entries,
                        pendingAcademic.learningLanguage, "learning_lang", ::name
                    ) { pendingAcademic = pendingAcademic.copy(learningLanguage = it) }
                    LanguageField(
                        labels.questionLanguage, ExamLanguage.entries,
                        pendingAcademic.examLanguage, "exam_lang", ::name
                    ) { pendingAcademic = pendingAcademic.copy(examLanguage = it) }
                    LanguageField(
                        copy.answers, ExamExplanationLanguage.entries,
                        pendingAcademic.examExplanationLanguage, "exam_explain_lang", ::name
                    ) { pendingAcademic = pendingAcademic.copy(examExplanationLanguage = it) }
                    if (pendingAcademic.learningLanguage == LearningLanguage.BILINGUAL ||
                        pendingAcademic.examLanguage == ExamLanguage.BILINGUAL ||
                        pendingAcademic.examExplanationLanguage == ExamExplanationLanguage.BILINGUAL) {
                        BilingualPairFields(pendingAcademic.bilingualPair, locale, "settings_bilingual") {
                            pendingAcademic = pendingAcademic.copy(bilingualPair = it)
                        }
                    }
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
                        text = labels.save,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold
                    )
                }

                Spacer(modifier = Modifier.height(ScholarSpacing.xs))
            }
        }
    }
}

@Composable
private fun <T : Enum<T>> LanguageField(
    title: String,
    options: List<T>,
    selectedValue: T,
    tagPrefix: String,
    label: (T) -> String,
    onSelect: (T) -> Unit
) {
    var open by remember { mutableStateOf(false) }
    androidx.compose.foundation.layout.Box {
        Surface(
            onClick = { open = true },
            shape = RoundedCornerShape(ScholarRadius.sm),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth().testTag("${tagPrefix}_more")
        ) {
            androidx.compose.foundation.layout.Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(label(selectedValue), style = MaterialTheme.typography.titleMedium)
                }
                Icon(Icons.Rounded.ArrowDropDown, contentDescription = null)
            }
        }
        androidx.compose.material3.DropdownMenu(
            expanded = open,
            onDismissRequest = { open = false },
            modifier = Modifier.heightIn(max = 360.dp)
        ) {
            options.forEach { value ->
                androidx.compose.material3.DropdownMenuItem(
                    text = {
                        val native = AppLanguage.entries.firstOrNull {
                            it != AppLanguage.SYSTEM && it.name == value.name
                        }?.nativeName
                        val translated = label(value)
                        Column {
                            Text(translated)
                            if (native != null && native != translated) {
                                Text(native, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    },
                    trailingIcon = { if (value == selectedValue) Text("✓") },
                    modifier = Modifier.semantics { selected = value == selectedValue }
                        .testTag("${tagPrefix}_${value.name.lowercase()}"),
                    onClick = {
                        open = false
                        onSelect(value)
                    }
                )
            }
        }
    }
}

/** Shared selector for default settings and per-exam overrides. */
@Composable
internal fun BilingualPairFields(pair: com.example.core.BilingualLanguagePair, language: AppLanguage,
    prefix: String, onChange: (com.example.core.BilingualLanguagePair) -> Unit) {
    val languages = AppLanguage.entries.filter { it != AppLanguage.SYSTEM }
    val ar = language == AppLanguage.AR
    LanguageField(if (ar) "اللغة الأساسية" else com.example.core.uiLabel("Primary language", language),
        languages.filter { it != pair.secondary }, pair.primary, "${prefix}_primary", { it.nativeName }) {
        onChange(pair.copy(primary = it))
    }
    LanguageField(if (ar) "لغة المصطلحات" else com.example.core.uiLabel("Secondary language", language),
        languages.filter { it != pair.primary }, pair.secondary, "${prefix}_secondary", { it.nativeName }) {
        onChange(pair.copy(secondary = it))
    }
}
