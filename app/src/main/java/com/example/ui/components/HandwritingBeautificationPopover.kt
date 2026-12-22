package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.AppLanguage
import com.example.domain.pdf.HandwritingBeautificationSettings
import com.example.domain.pdf.HandwritingLanguageMode
import com.example.domain.pdf.HandwritingStylePreset

/**
 * Floating contextual popover for Real-time Handwriting Beautification (`تحسين الخط الفوري`).
 * Gives direct 1-tap control over:
 * - Master Enable/Disable switch
 * - Writing font style preset (`SimpleNote`, `Calligraphic Naskh`, `Neat Print`, `Cursive Flow`)
 * - Dynamic Bold (directional calligraphic pressure modulation)
 * - Writing language profile (`Auto`, `Arabic` with dot preservation, `English`)
 * - Unify Font Size & Line Spacing
 * - Snapping Intensity slider (`Weak` / `Standard` / `Strong`) with info tooltip
 */
@Composable
fun HandwritingBeautificationPopover(
    settings: HandwritingBeautificationSettings,
    language: AppLanguage,
    onUpdateSettings: (HandwritingBeautificationSettings) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isAr = language == AppLanguage.AR
    var showFontPicker by remember { mutableStateOf(false) }
    var showLanguagePicker by remember { mutableStateOf(false) }
    var showSnappingHelp by remember { mutableStateOf(false) }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .widthIn(max = 420.dp)
            .testTag("handwriting_beautification_popover"),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
        tonalElevation = 4.dp,
        shadowElevation = 4.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoFixHigh,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = if (isAr) "تحسين الخط الفوري" else "Real-time handwriting beautification",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("beautify_popover_close")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = if (isAr) "إغلاق" else "Close",
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            // Card 1: Master Switch
            Surface(
                shape = RoundedCornerShape(com.example.ui.theme.ScholarRadius.md),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            onUpdateSettings(settings.copy(enabled = !settings.enabled))
                        }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isAr) "تفعيل تحسين الخط الفوري" else "Real-time handwriting beautification",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = if (isAr) {
                                "ينعّم الخط ويحافظ على النقاط والتشكيل تلقائياً"
                            } else {
                                "Smooths strokes & preserves dots automatically"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Switch(
                        checked = settings.enabled,
                        onCheckedChange = { onUpdateSettings(settings.copy(enabled = it)) },
                        modifier = Modifier.testTag("beautify_master_switch")
                    )
                }
            }

            // Secondary Controls Container
            val controlsAlpha = if (settings.enabled) 1f else 0.52f
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .alpha(controlsAlpha),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Card 2: Writing Font + Dynamic Bold
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { showFontPicker = !showFontPicker }
                                .padding(horizontal = 12.dp, vertical = 11.dp)
                                .testTag("beautify_writing_font_row"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = if (isAr) "نمط الخط" else "Writing font",
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = if (isAr) settings.writingFont.titleAr else settings.writingFont.titleEn,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Medium
                                )
                                Icon(
                                    imageVector = if (showFontPicker) {
                                        Icons.Rounded.KeyboardArrowDown
                                    } else {
                                        Icons.AutoMirrored.Rounded.KeyboardArrowRight
                                    },
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }

                        AnimatedVisibility(visible = showFontPicker) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 10.dp, end = 10.dp, bottom = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                HandwritingStylePreset.entries.forEach { preset ->
                                    val selected = preset == settings.writingFont
                                    Surface(
                                        onClick = {
                                            onUpdateSettings(settings.copy(enabled = true, writingFont = preset))
                                            showFontPicker = false
                                        },
                                        shape = RoundedCornerShape(9.dp),
                                        color = if (selected) {
                                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
                                        } else {
                                            MaterialTheme.colorScheme.surfaceContainerLow
                                        },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("beautify_font_${preset.name.lowercase()}")
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 10.dp, vertical = 7.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = if (isAr) preset.titleAr else preset.titleEn,
                                                    style = MaterialTheme.typography.labelMedium,
                                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                                )
                                                Text(
                                                    text = if (isAr) preset.subtitleAr else preset.subtitleEn,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    fontSize = 11.sp
                                                )
                                            }
                                            if (selected) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Check,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        HorizontalDivider(
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                            modifier = Modifier.padding(horizontal = 12.dp)
                        )

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onUpdateSettings(
                                        settings.copy(enabled = true, dynamicBold = !settings.dynamicBold)
                                    )
                                }
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (isAr) "سماكة ديناميكية (Dynamic Bold)" else "Dynamic Bold",
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                Text(
                                    text = if (isAr) {
                                        "تباين أنيق بين الخطوط الهابطة والرفيعة كقلم الخط"
                                    } else {
                                        "Expressive calligraphic downstroke weight contrast"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontSize = 11.sp
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Switch(
                                checked = settings.dynamicBold,
                                onCheckedChange = {
                                    onUpdateSettings(settings.copy(enabled = true, dynamicBold = it))
                                },
                                modifier = Modifier.testTag("beautify_dynamic_bold_switch")
                            )
                        }
                    }
                }

                // Card 3: Writing Language
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { showLanguagePicker = !showLanguagePicker }
                                .padding(horizontal = 12.dp, vertical = 11.dp)
                                .testTag("beautify_writing_language_row"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = if (isAr) "لغة الكتابة" else "Writing language",
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = if (isAr) settings.writingLanguage.titleAr else settings.writingLanguage.titleEn,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Medium
                                )
                                Icon(
                                    imageVector = if (showLanguagePicker) {
                                        Icons.Rounded.KeyboardArrowDown
                                    } else {
                                        Icons.AutoMirrored.Rounded.KeyboardArrowRight
                                    },
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }

                        AnimatedVisibility(visible = showLanguagePicker) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 10.dp, end = 10.dp, bottom = 10.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                HandwritingLanguageMode.entries.forEach { mode ->
                                    val selected = mode == settings.writingLanguage
                                    Surface(
                                        onClick = {
                                            onUpdateSettings(settings.copy(enabled = true, writingLanguage = mode))
                                            showLanguagePicker = false
                                        },
                                        shape = RoundedCornerShape(9.dp),
                                        color = if (selected) {
                                            MaterialTheme.colorScheme.primaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.surfaceContainerLow
                                        },
                                        border = if (selected) {
                                            BorderStroke(1.dp, MaterialTheme.colorScheme.primary)
                                        } else null,
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("beautify_lang_${mode.name.lowercase()}")
                                    ) {
                                        Text(
                                            text = when (mode) {
                                                HandwritingLanguageMode.AUTO -> if (isAr) "تلقائي" else "Auto"
                                                HandwritingLanguageMode.ARABIC -> if (isAr) "العربية" else "Arabic"
                                                HandwritingLanguageMode.ENGLISH -> "English"
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                            color = if (selected) {
                                                MaterialTheme.colorScheme.onPrimaryContainer
                                            } else {
                                                MaterialTheme.colorScheme.onSurface
                                            },
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Card 4: Unify Font Size & Line Spacing
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                onUpdateSettings(
                                    settings.copy(
                                        enabled = true,
                                        unifySizeAndSpacing = !settings.unifySizeAndSpacing
                                    )
                                )
                            }
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (isAr) "توحيد الحجم ومحاذاة الأسطر" else "Unify Font Size & Line Spacing",
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Text(
                                text = if (isAr) {
                                    "يوازن ارتفاع الكلمات ويثبتها على نفس السطر"
                                } else {
                                    "Aligns baseline drift & balances word height along each line"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 11.sp
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Switch(
                            checked = settings.unifySizeAndSpacing,
                            onCheckedChange = {
                                onUpdateSettings(settings.copy(enabled = true, unifySizeAndSpacing = it))
                            },
                            modifier = Modifier.testTag("beautify_unify_size_switch")
                        )
                    }
                }

                // Card 5: Snapping Intensity (Weak / Standard / Strong)
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = if (isAr) "شدة التحسين والتثبيت" else "Snapping Intensity",
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.HelpOutline,
                                    contentDescription = if (isAr) "شرح شدة التحسين" else "Snapping intensity help",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .clip(RoundedCornerShape(com.example.ui.theme.ScholarRadius.xs))
                                        .clickable { showSnappingHelp = !showSnappingHelp }
                                        .padding(4.dp)
                                        .size(16.dp)
                                        .testTag("beautify_snapping_help_button")
                                )
                            }
                            Text(
                                text = settings.intensityLabel(isAr),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }

                        AnimatedVisibility(visible = showSnappingHelp) {
                            Text(
                                text = if (isAr) {
                                    "ضعيف: يحافظ على طابع خطك الطبيعي مع تنعيم خفيف. قياسي: توازن مثالي للكتابة الدراسية. قوي: إزالة أعلى للاهتزاز ومحاذاة أوضح للخطوط."
                                } else {
                                    "Weak: preserves natural character with light smoothing. Standard: balanced neatness for notes. Strong: maximum tremor removal & crisp alignment."
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 4.dp, bottom = 2.dp)
                            )
                        }

                        Spacer(Modifier.height(2.dp))

                        Slider(
                            value = settings.clampedIntensity,
                            onValueChange = { value ->
                                onUpdateSettings(settings.copy(enabled = true, snappingIntensity = value))
                            },
                            valueRange = HandwritingBeautificationSettings.MIN_SNAPPING..HandwritingBeautificationSettings.MAX_SNAPPING,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("beautify_snapping_slider")
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            val stops = listOf(
                                Triple(
                                    if (isAr) "ضعيف" else "Weak",
                                    HandwritingBeautificationSettings.SNAP_WEAK,
                                    settings.clampedIntensity < 0.38f
                                ),
                                Triple(
                                    if (isAr) "قياسي" else "Standard",
                                    HandwritingBeautificationSettings.SNAP_STANDARD,
                                    settings.clampedIntensity in 0.38f..0.72f
                                ),
                                Triple(
                                    if (isAr) "قوي" else "Strong",
                                    HandwritingBeautificationSettings.SNAP_STRONG,
                                    settings.clampedIntensity > 0.72f
                                )
                            )
                            stops.forEach { (label, targetVal, active) ->
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                                    color = if (active) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .clickable {
                                            onUpdateSettings(
                                                settings.copy(enabled = true, snappingIntensity = targetVal)
                                            )
                                        }
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
