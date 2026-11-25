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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.AppLanguage
import com.example.domain.voice.AudioDiagnostics
import com.example.domain.voice.AudioEngineBackend
import com.example.domain.voice.LocalTtsEngineSummary
import com.example.domain.voice.LocalTtsVoiceInfo
import com.example.domain.voice.SherpaModelDownloadState
import com.example.domain.voice.SherpaModelStatus
import com.example.domain.voice.SherpaVoiceCatalog
import com.example.domain.voice.SherpaVoiceModelSpec
import com.example.ui.theme.SuccessGreen
import com.example.ui.theme.studioHairlineBorder
import kotlin.math.roundToInt

/**
 * Real Offline Voice & Neural Engine Picker Sheet:
 * 1. Built-in Sherpa-ONNX Neural TTS Studio (k2-fsa/sherpa-onnx VITS Piper models) — download once,
 *    speak 100% offline with natural Arabic & English neural voices and zero cloud calls.
 * 2. Real discovered Android/Huawei system TTS engines & offline voices with live audition,
 *    speed (0.7x..1.5x) & pitch (0.8x..1.2x) sliders.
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
    sherpaModelsState: Map<String, SherpaModelDownloadState> = emptyMap(),
    selectedSherpaModelId: String = "",
    onDownloadSherpaModel: (String) -> Unit = {},
    onCancelSherpaDownload: (String) -> Unit = {},
    onSelectSherpaModel: (String) -> Unit = {},
    onAuditionSherpaModel: (String, AppLanguage) -> Unit = { _, _ -> },
    onDeleteSherpaModel: (String) -> Unit = {},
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

    val activeEngineText = when (diagnostics.activeBackend) {
        AudioEngineBackend.SHERPA_ONNX_NEURAL_TTS ->
            if (isAr) "Sherpa-ONNX العصبي المدمج • 100% بدون إنترنت"
            else "Built-in Sherpa-ONNX Neural TTS • 100% Offline"
        else ->
            if (isAr) {
                "محرك الجهاز: ${diagnostics.localEngineLabel.ifBlank { diagnostics.localEnginePackage.ifBlank { "Android TTS" } }} • بدون Gemini"
            } else {
                "Device Engine: ${diagnostics.localEngineLabel.ifBlank { diagnostics.localEnginePackage }} • 100% Offline"
            }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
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
                                text = if (isAr) "أصوات الأستاذ (Sherpa-ONNX + محلي)" else "Professor Offline Voice Studio",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = activeEngineText,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (diagnostics.activeBackend == AudioEngineBackend.SHERPA_ONNX_NEURAL_TTS) {
                                    SuccessGreen
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                fontWeight = if (diagnostics.activeBackend == AudioEngineBackend.SHERPA_ONNX_NEURAL_TTS) {
                                    FontWeight.SemiBold
                                } else {
                                    FontWeight.Normal
                                },
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("close_voice_picker_button")
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = if (isAr) "إغلاق" else "Close")
                    }
                }
            }

            // Built-in Sherpa-ONNX Neural TTS Section Header
            item(key = "sherpa_header") {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.32f),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(
                            Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(
                                text = if (isAr) {
                                    "محرك Sherpa-ONNX العصبي المدمج (k2-fsa/sherpa-onnx)"
                                } else {
                                    "Built-in Sherpa-ONNX Neural TTS (k2-fsa/sherpa-onnx)"
                                },
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = if (isAr) {
                                    "حمّل حزمة الصوت العصبي مرة واحدة داخل التطبيق ليتحدث الأستاذ بصوت بشري طبيعي جداً بدون إنترنت وبدون استهلاك Gemini أو حزم Huawei."
                                } else {
                                    "Download a neural voice model once inside the app for natural, ultra-clear offline professor speech with zero cloud calls."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // Built-in Sherpa-ONNX Model Cards
            items(SherpaVoiceCatalog.MODELS, key = { "sherpa_${it.id}" }) { spec ->
                val modelState = sherpaModelsState[spec.id] ?: SherpaModelDownloadState(spec.id)
                SherpaModelCard(
                    spec = spec,
                    state = modelState,
                    isSelected = selectedSherpaModelId == spec.id && modelState.status == SherpaModelStatus.INSTALLED,
                    isAr = isAr,
                    onDownload = { onDownloadSherpaModel(spec.id) },
                    onCancelDownload = { onCancelSherpaDownload(spec.id) },
                    onSelect = { onSelectSherpaModel(spec.id) },
                    onAudition = { onAuditionSherpaModel(spec.id, spec.language) },
                    onDelete = { onDeleteSherpaModel(spec.id) }
                )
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
                                text = if (isAr) "سرعة النطق" else "Speech Speed",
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
                        Slider(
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
                                text = if (isAr) "نبرة صوت النظام (Android TTS)" else "System TTS Pitch",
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
                        Slider(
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
                    HorizontalDivider()
                    Text(
                        text = if (isAr) "أصوات النظام الاحتياطية المثبتة على الجهاز" else "Fallback System Android TTS Voices",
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
                                if (isAr) "إعادة فحص المحركات" else "Re-scan Engines",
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
                                if (isAr) "إعدادات الصوت بالجهاز" else "Device TTS Settings",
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
                                "لا توجد حزم أصوات نظام إضافية حالياً — يمكنك تحميل صوت Sherpa-ONNX العصبي أعلاه مباشرة."
                            } else {
                                "No extra system voices detected — download a Sherpa-ONNX neural voice above."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                items(orderedSystemVoices, key = { it.id }) { voice ->
                    val isSelected = voice.id == selectedVoiceId &&
                        diagnostics.activeBackend != AudioEngineBackend.SHERPA_ONNX_NEURAL_TTS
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
                        shape = RoundedCornerShape(14.dp),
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
                                tint = if (isSelected) SuccessGreen else MaterialTheme.colorScheme.primary,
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
                                    text = "${voice.genderHint} • ${voice.localeTag} • ${if (isAr) "الجودة" else "Quality"} ${voice.qualityScore}/100",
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
                                Text(if (isAr) "جرّب" else "Test", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SherpaModelCard(
    spec: SherpaVoiceModelSpec,
    state: SherpaModelDownloadState,
    isSelected: Boolean,
    isAr: Boolean,
    onDownload: () -> Unit,
    onCancelDownload: () -> Unit,
    onSelect: () -> Unit,
    onAudition: () -> Unit,
    onDelete: () -> Unit
) {
    val isInstalled = state.status == SherpaModelStatus.INSTALLED
    val isBusy = state.status == SherpaModelStatus.DOWNLOADING || state.status == SherpaModelStatus.EXTRACTING

    Card(
        colors = CardDefaults.cardColors(
            containerColor = when {
                isSelected -> SuccessGreen.copy(alpha = 0.14f)
                isInstalled -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.28f)
                else -> MaterialTheme.colorScheme.surfaceContainerLowest
            }
        ),
        border = BorderStroke(
            width = if (isSelected) 1.6.dp else 1.dp,
            color = when {
                isSelected -> SuccessGreen
                isInstalled -> MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
                else -> MaterialTheme.colorScheme.outlineVariant
            }
        ),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .then(if (isInstalled) Modifier.clickable { onSelect() } else Modifier)
            .testTag("sherpa_model_card_${spec.id}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = when {
                        isSelected -> Icons.Rounded.CheckCircle
                        isInstalled -> Icons.Rounded.AutoAwesome
                        else -> Icons.Rounded.Download
                    },
                    contentDescription = null,
                    tint = when {
                        isSelected -> SuccessGreen
                        isInstalled -> MaterialTheme.colorScheme.primary
                        else -> MaterialTheme.colorScheme.secondary
                    },
                    modifier = Modifier.size(22.dp)
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = if (isAr) spec.displayNameAr else spec.displayNameEn,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${if (isAr) spec.subtitleAr else spec.subtitleEn} • ~${spec.approxSizeMb} MB",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (isBusy) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    val statusLine = when (state.status) {
                        SherpaModelStatus.EXTRACTING ->
                            if (isAr) "جاري فك ضغط وتجهيز النموذج العصبي..." else "Extracting & verifying neural model..."
                        else -> {
                            val pct = (state.progress * 100f).roundToInt().coerceIn(0, 100)
                            val dlMb = (state.bytesDownloaded / (1024f * 1024f))
                            val totMb = (state.totalBytes.coerceAtLeast(1L) / (1024f * 1024f))
                            if (state.totalBytes > 0L) {
                                if (isAr) "جاري التحميل... $pct% (${"%.1f".format(dlMb)} / ${"%.1f".format(totMb)} MB)"
                                else "Downloading... $pct% (${"%.1f".format(dlMb)} / ${"%.1f".format(totMb)} MB)"
                            } else {
                                if (isAr) "جاري الاتصال بـ GitHub Releases..." else "Connecting to GitHub Releases..."
                            }
                        }
                    }
                    Text(
                        text = statusLine,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (state.status == SherpaModelStatus.EXTRACTING) {
                        LinearProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(5.dp)
                                .clip(RoundedCornerShape(999.dp))
                        )
                    } else {
                        LinearProgressIndicator(
                            progress = { state.progress.coerceIn(0.02f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(5.dp)
                                .clip(RoundedCornerShape(999.dp))
                        )
                    }
                }
            }

            if (state.status == SherpaModelStatus.ERROR && !state.errorMessage.isNullOrBlank()) {
                Text(
                    text = if (isAr) "تعذّر التحميل: ${state.errorMessage}" else "Download error: ${state.errorMessage}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                when {
                    isInstalled -> {
                        if (isSelected) {
                            Surface(
                                color = SuccessGreen.copy(alpha = 0.18f),
                                shape = RoundedCornerShape(999.dp)
                            ) {
                                Text(
                                    text = if (isAr) "مفعّل كصوت أساسي ✓" else "Active Primary ✓",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = SuccessGreen,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                )
                            }
                        } else {
                            Button(
                                onClick = onSelect,
                                modifier = Modifier
                                    .heightIn(min = 40.dp)
                                    .testTag("select_sherpa_${spec.id}")
                            ) {
                                Text(if (isAr) "تفعيل هذا الصوت" else "Activate", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                        FilledTonalButton(
                            onClick = onAudition,
                            modifier = Modifier
                                .heightIn(min = 40.dp)
                                .testTag("audition_sherpa_${spec.id}")
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(if (isAr) "جرّب النطق" else "Audition", style = MaterialTheme.typography.labelSmall)
                        }
                        Spacer(Modifier.weight(1f))
                        IconButton(
                            onClick = onDelete,
                            modifier = Modifier.testTag("delete_sherpa_${spec.id}")
                        ) {
                            Icon(
                                Icons.Rounded.DeleteOutline,
                                contentDescription = if (isAr) "حذف النموذج" else "Delete Model",
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                    }

                    isBusy -> {
                        OutlinedButton(
                            onClick = onCancelDownload,
                            modifier = Modifier
                                .heightIn(min = 40.dp)
                                .testTag("cancel_sherpa_${spec.id}")
                        ) {
                            Icon(Icons.Rounded.Stop, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(if (isAr) "إلغاء التحميل" else "Cancel", style = MaterialTheme.typography.labelSmall)
                        }
                        Spacer(Modifier.weight(1f))
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                    }

                    else -> {
                        Button(
                            onClick = onDownload,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 44.dp)
                                .testTag("download_sherpa_${spec.id}")
                        ) {
                            Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (isAr) "تحميل وتفعيل صوت Sherpa-ONNX (~${spec.approxSizeMb} MB)"
                                else "Download & Enable Sherpa-ONNX (~${spec.approxSizeMb} MB)",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }
}
