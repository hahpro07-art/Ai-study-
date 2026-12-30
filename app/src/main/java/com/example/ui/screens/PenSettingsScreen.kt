package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.AppLanguage
import com.example.domain.pdf.HandwritingToolSettings
import com.example.ui.components.HandwritingToolSettingsContent
import com.example.ui.theme.ScholarSizes
import com.example.ui.theme.ScholarSpacing
import com.example.ui.theme.studioHairlineBorder

/**
 * Dedicated Pen & Stylus Settings screen, separated from AI settings.
 * Surfaces only real, supported pen preferences already backed by DataStore and the drawing pipeline,
 * without automatic M-Pencil test/diagnostic launches.
 */
@Composable
fun PenSettingsScreen(
    language: AppLanguage,
    settings: HandwritingToolSettings,
    onUpdateSettings: (HandwritingToolSettings) -> Unit,
    onBack: (() -> Unit)? = null,
    embeddedInParentScroll: Boolean = (onBack == null),
    modifier: Modifier = Modifier
) {
    val isAr = language == AppLanguage.AR

    if (onBack != null) {
        BackHandler(onBack = onBack)
    }

    val containerModifier = if (embeddedInParentScroll) {
        modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background)
            .testTag("pen_settings_screen")
    } else {
        modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("pen_settings_screen")
    }

    Column(modifier = containerModifier) {
        if (onBack != null) {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                border = studioHairlineBorder(0.6f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = ScholarSpacing.xs, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(ScholarSpacing.xxs)
                ) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("pen_settings_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = if (isAr) "رجوع" else com.example.core.uiLabel("Back")
                        )
                    }
                    Text(
                        text = if (isAr) "إعدادات القلم" else com.example.core.uiLabel("Pen Settings"),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        onClick = { onUpdateSettings(HandwritingToolSettings()) },
                        modifier = Modifier
                            .heightIn(min = ScholarSizes.minTouchTarget)
                            .testTag("pen_settings_reset_button")
                    ) {
                        Text(if (isAr) "إعادة ضبط" else com.example.core.uiLabel("Reset"))
                    }
                }
            }
        }

        val contentColumnModifier = if (embeddedInParentScroll) {
            Modifier
                .fillMaxWidth()
                .padding(
                    horizontal = if (onBack != null) ScholarSpacing.md else 0.dp,
                    vertical = if (onBack != null) ScholarSpacing.sm else 0.dp
                )
        } else {
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(
                    horizontal = if (onBack != null) ScholarSpacing.md else 0.dp,
                    vertical = if (onBack != null) ScholarSpacing.sm else 0.dp
                )
        }

        Column(
            modifier = contentColumnModifier,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            HandwritingToolSettingsContent(
                settings = settings,
                language = language,
                onUpdateSettings = onUpdateSettings,
                embedded = true,
                showHeader = onBack == null,
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = ScholarSizes.maxReadableWidth)
            )
            Spacer(modifier = Modifier.height(ScholarSpacing.lg))
        }
    }
}
