package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.AppLanguage
import com.example.domain.voice.AudioDiagnostics
import com.example.domain.voice.LocalTtsEngineSummary
import com.example.domain.voice.LocalTtsVoiceInfo
import com.example.ui.theme.ScholarRadius
import com.example.ui.theme.ScholarSizes
import com.example.ui.theme.scholarColors
import com.example.ui.theme.studioHairlineBorder
import kotlin.math.roundToInt

/**
 * Offline System TTS Voice Picker Sheet:
 * Displays real discovered Android system TTS engines & offline voices with live audition,
 * speed (0.7x..1.5x) & pitch (0.8x..1.2x) sliders.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun VoicePickerSheet(
    diagnostics: AudioDiagnostics,
    availableVoices: List<LocalTtsVoiceInfo>,
    installedEngines: List<LocalTtsEngineSummary>,
    selectedVoiceId: String,
    speechRate: Float,
    speechPitch: Float,
    language: AppLanguage,
    onSelectVoice: (LocalTtsVoiceInfo) -> Unit,
    onAuditionVoice: (LocalTtsVoiceInfo) -> Unit,
    onSpeechRateChange: (Float) -> Unit,
    onSpeechPitchChange: (Float) -> Unit,
    onRefreshEngines: () -> Unit,
    onOpenSystemTtsSettings: () -> Unit,
    onDismiss: () -> Unit
) {
    val isAr = language == AppLanguage.AR
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val arabicVoices = availableVoices.filter { it.language == AppLanguage.AR }
    val englishVoices = availableVoices.filter { it.language == AppLanguage.EN }
    val orderedSystemVoices = arabicVoices + englishVoices

    val activeEngineText = if (isAr) {
        "محرك الجهاز: ${diagnostics.localEngineLabel.ifBlank { diagnostics.localEnginePackage.ifBlank { "Android TTS" } }}"
    } else {
        "Device Engine: ${diagnostics.localEngineLabel.ifBlank { diagnostics.localEnginePackage.ifBlank { "Android TTS" } }}"
    }

    ModalBottomSheet(
        shape = com.example.ui.components.KnowraSheetShape,
        dragHandle = { com.example.ui.components.KnowraSheetGrip() },
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = com.example.ui.components.readerSurface,
        modifier = Modifier.testTag("offline_voice_picker_sheet")
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header
            item(key = "header") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(
                                Icons.Rounded.GraphicEq,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                        Column {
                            Text(
                                text = if (isAr) "أصوات الأستاذ (محرك الجهاز)" else com.example.core.uiLabel("Professor Voice Studio"),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = activeEngineText,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .size(ScholarSizes.minTouchTarget)
                            .testTag("close_voice_picker_button")
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = if (isAr) "إغلاق" else com.example.core.uiLabel("Close"))
                    }
                }
            }

            // Speed & Pitch Controls
            item(key = "speed_pitch") {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = RoundedCornerShape(14.dp),
                    border = studioHairlineBorder(),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (isAr) "سرعة النطق" else com.example.core.uiLabel("Speech Speed"),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "${((speechRate * 100).roundToInt() / 100f)}x",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        com.example.ui.components.KnowraSlider(
                            value = speechRate.coerceIn(0.7f, 1.5f),
                            onValueChange = onSpeechRateChange,
                            valueRange = 0.7f..1.5f,
                            steps = 7,
                            modifier = Modifier.testTag("voice_speed_slider")
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (isAr) "نبرة صوت النظام (Android TTS)" else com.example.core.uiLabel("System TTS Pitch"),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "${((speechPitch * 100).roundToInt() / 100f)}x",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.secondary,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        com.example.ui.components.KnowraSlider(
                            value = speechPitch.coerceIn(0.8f, 1.2f),
                            onValueChange = onSpeechPitchChange,
                            valueRange = 0.8f..1.2f,
                            steps = 7,
                            modifier = Modifier.testTag("voice_pitch_slider")
                        )
                    }
                }
            }

            // Divider + System TTS Engines Section
            item(key = "system_tts_header") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ScholarHairlineDivider()
                    Text(
                        text = if (isAr) "أصوات النظام المثبتة على الجهاز" else com.example.core.uiLabel("Installed System Android TTS Voices"),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilledTonalButton(
                            onClick = onRefreshEngines,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("rescan_tts_engines_button")
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                if (isAr) "إعادة فحص المحركات" else com.example.core.uiLabel("Re-scan Engines"),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        OutlinedButton(
                            onClick = onOpenSystemTtsSettings,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("open_android_tts_settings_button")
                        ) {
                            Icon(Icons.Rounded.Settings, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                if (isAr) "إعدادات الصوت بالجهاز" else com.example.core.uiLabel("Device TTS Settings"),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    if (installedEngines.isNotEmpty()) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            installedEngines.forEach { eng ->
                                AssistChip(
                                    onClick = onRefreshEngines,
                                    leadingIcon = {
                                        Icon(
                                            imageVector = if (eng.hasNeuralCandidate) Icons.Rounded.AutoAwesome else Icons.AutoMirrored.Rounded.VolumeUp,
                                            contentDescription = null,
                                            modifier = Modifier.size(15.dp)
                                        )
                                    },
                                    label = {
                                        Text(
                                            text = "${eng.label} (AR:${eng.arabicVoiceCount} / EN:${eng.englishVoiceCount})",
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                    }
                                )
                            }
                        }
                    }
                }
            }

            if (orderedSystemVoices.isEmpty()) {
                item(key = "no_system_voices") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = if (isAr) {
                                "لا توجد حزم أصوات مثبتة حالياً — يمكنك تثبيت حزمة الصوت من إعدادات الصوت بالجهاز."
                            } else {
                                "${com.example.core.uiLabel("No system voices detected — install a voice pack from Device TTS Settings")}."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                items(orderedSystemVoices, key = { it.id }) { voice ->
                    val isSelected = voice.id == selectedVoiceId
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = if (isSelected) {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerLowest
                            }
                        ),
                        border = BorderStroke(
                            width = if (isSelected) 1.5.dp else 1.dp,
                            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                        ),
                        shape = RoundedCornerShape(ScholarRadius.md),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelectVoice(voice) }
                            .testTag("voice_option_${voice.id}")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = if (isSelected) Icons.Rounded.CheckCircle else Icons.AutoMirrored.Rounded.VolumeUp,
                                contentDescription = null,
                                tint = if (isSelected) MaterialTheme.scholarColors.success else MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(22.dp)
                            )
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = voice.displayName,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${voice.genderHint} • ${voice.localeTag} • ${if (isAr) "الجودة" else com.example.core.uiLabel("Quality")} ${voice.qualityScore}/100",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            FilledTonalButton(
                                onClick = { onAuditionVoice(voice) },
                                modifier = Modifier.testTag("audition_voice_${voice.id}")
                            ) {
                                Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(3.dp))
                                Text(if (isAr) "جرّب" else com.example.core.uiLabel("Test"), style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
            }
        }
    }
}
