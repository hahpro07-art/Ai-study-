package com.example.ui.components.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.core.AppLanguage
import com.example.ui.theme.ScholarRadius
import com.example.ui.theme.ScholarSizes
import com.example.ui.theme.ScholarSpacing
import com.example.ui.theme.studioHairlineBorder

/**
 * Bottom sheet offering exactly the two supported application languages (Arabic and English)
 * with an explicit Save action. Dismissing without tapping Save leaves the persisted language unchanged.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LanguageSelectionBottomSheet(
    currentLanguage: AppLanguage,
    onSaveLanguage: (AppLanguage) -> Unit,
    onDismiss: () -> Unit
) {
    val isAr = currentLanguage == AppLanguage.AR
    var pendingSelection by remember(currentLanguage) { mutableStateOf(currentLanguage) }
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
            Text(
                text = if (isAr) "اختر اللغة" else "Choose Language",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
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

            Spacer(modifier = Modifier.height(ScholarSpacing.xxs))

            Button(
                onClick = {
                    onSaveLanguage(pendingSelection)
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
