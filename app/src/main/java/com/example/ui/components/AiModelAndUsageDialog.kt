package com.example.ui.components

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DataUsage
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.launch
import com.example.core.AiFallbackPolicy
import com.example.core.AppCheckDiagnosticReport
import com.example.core.AppCheckDiagnosticStatus
import com.example.core.AppLanguage
import com.example.core.StudyErrorFormatter
import com.example.core.StudyStrings
import com.example.core.checkLiveAppCheckToken
import com.example.core.inspectAppCheckState
import com.example.data.ai.AiProvider
import com.example.data.ai.AiUsageStats
import com.example.data.ai.ExternalAiProvidersClient
import com.example.data.ai.GeminiBillingTier
import com.example.data.ai.GeminiDirectRestClient
import com.example.data.ai.GeminiModelOption
import com.example.data.ai.ModelAvailabilityState
import com.example.data.ai.ModelQuotaStatus
import com.example.data.ai.ProviderApiKeys
import com.example.data.local.AiUsageLogEntity
import com.example.domain.ai.TokenDiagnosticsAggregator
import com.example.domain.ocr.BaiduQuotaSnapshot
import com.example.domain.ocr.BaiduQuotaState
import com.example.domain.ocr.DeviceCompatibilityOutcome
import com.example.domain.ocr.LocalOcrAcceleratorPreference
import com.example.domain.ocr.LocalOcrModelState
import com.example.domain.ocr.LocalUnlimitedOcrRegistry
import com.example.ui.theme.MidnightNavy
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.ScholarAmberLight
import com.example.ui.theme.ScholarRadius
import com.example.ui.theme.ScholarSpacing
import com.example.ui.theme.SuccessGreen
import com.example.ui.theme.scholarColors
import com.example.ui.theme.studioHairlineBorder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun GeminiModelUsageChip(
    selectedModel: GeminiModelOption,
    usageStats: AiUsageStats,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val semantic = MaterialTheme.scholarColors
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(ScholarRadius.sm),
        color = semantic.obsidianSurface,
        border = BorderStroke(1.dp, semantic.brassOnDark.copy(alpha = 0.55f)),
        modifier = modifier
            .heightIn(min = 38.dp)
            .testTag("gemini_model_usage_chip")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.AutoAwesome,
                contentDescription = selectedModel.displayName,
                tint = semantic.brassOnDark,
                modifier = Modifier.size(15.dp)
            )
            Text(
                text = selectedModel.shortLabel,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = semantic.onObsidian,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (usageStats.totalTokens > 0L) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(ScholarRadius.xs))
                        .background(semantic.brassOnDark.copy(alpha = 0.2f))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = usageStats.formatCompactTokens(),
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                        fontWeight = FontWeight.Bold,
                        color = semantic.brassOnDark
                    )
                }
            }
        }
    }
}

@Composable
fun AiModelAndUsageDialog(
    strings: StudyStrings,
    language: AppLanguage,
    selectedModel: GeminiModelOption,
    usageStats: AiUsageStats,
    usageLogs: List<AiUsageLogEntity> = emptyList(),
    ocrQuotaSnapshot: BaiduQuotaSnapshot = BaiduQuotaSnapshot(),
    lastIngestionAudit: com.example.domain.pdf.IngestionOcrAuditReport? = null,
    customApiKey: String = "",
    providerApiKeys: ProviderApiKeys = ProviderApiKeys(geminiKey = customApiKey),
    onSaveApiKey: (String) -> Unit = {},
    onTestApiKey: suspend (String) -> Result<List<String>> = { Result.failure(IllegalStateException("Unavailable")) },
    onSaveProviderApiKey: (AiProvider, String) -> Unit = { provider, key ->
        if (provider == AiProvider.GEMINI) onSaveApiKey(key)
    },
    onTestProviderApiKey: suspend (AiProvider, String) -> Result<List<String>> = { provider, key ->
        if (provider == AiProvider.GEMINI) onTestApiKey(key)
        else ExternalAiProvidersClient.testProviderApiKey(provider, key)
    },
    onSelectModel: (GeminiModelOption) -> Unit,
    onResetUsage: () -> Unit,
    onDismiss: () -> Unit
) {
    val isAr = language == AppLanguage.AR
    var selectedProviderTab by remember(selectedModel) { mutableStateOf(selectedModel.provider) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(ScholarRadius.xl),
            color = MaterialTheme.colorScheme.surface,
            border = studioHairlineBorder(0.85f),
            tonalElevation = 2.dp,
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .widthIn(max = 620.dp)
                .heightIn(max = 760.dp)
                .testTag("ai_model_usage_dialog")
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                val semantic = MaterialTheme.scholarColors
                // Obsidian Architectural Modal Header
                Surface(
                    color = semantic.obsidianSurface,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(3.dp)
                                .background(semantic.brassOnDark)
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(ScholarRadius.xs),
                                color = semantic.brassOnDark.copy(alpha = 0.16f),
                                border = BorderStroke(1.dp, semantic.brassOnDark.copy(alpha = 0.45f)),
                                modifier = Modifier.size(38.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Rounded.Tune,
                                        contentDescription = null,
                                        tint = semantic.brassOnDark,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = strings.aiEngineTitle,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = semantic.onObsidian
                                )
                                Text(
                                    text = "${selectedModel.displayName} (${selectedModel.modelId})",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                                    color = semantic.brassOnDark,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(
                                onClick = onDismiss,
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("close_ai_usage_dialog")
                            ) {
                                Icon(
                                    Icons.Rounded.Close,
                                    contentDescription = strings.done,
                                    tint = semantic.onObsidian
                                )
                            }
                        }
                    }
                }

                ScholarHairlineDivider()

                // Scrollable Body
                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    // Section 1: Live Usage Summary Hero Card
                    UsageSummaryHeroCard(
                        strings = strings,
                        isArabic = isAr,
                        selectedModel = selectedModel,
                        usageStats = usageStats
                    )

                    // Section 1.05: OCR Engine & Quota Diagnostics Card (Baidu Unlimited-OCR 2 -> Gemini Fallback)
                    OcrEngineQuotaStatusCard(
                        isArabic = isAr,
                        snapshot = ocrQuotaSnapshot,
                        lastIngestionAudit = lastIngestionAudit
                    )

                    // Section 1.1: Collapsible Token & Pipeline Diagnostics (Stage Breakdown + Anomalies)
                    TokenPipelineDiagnosticsCard(
                        isArabic = isAr,
                        usageStats = usageStats,
                        logs = usageLogs
                    )

                    // Section 1.2: Per-Operation Telemetry Logs
                    PerOperationTelemetrySection(
                        strings = strings,
                        isArabic = isAr,
                        logs = usageLogs
                    )

                    // Section 1.5: Provider Selector (Google Gemini Free / ChatGPT / DeepSeek / Claude)
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = if (isAr) "مزود الذكاء الاصطناعي" else "AI Provider",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            AiProvider.entries.forEach { provider ->
                                val isTabSelected = selectedProviderTab == provider
                                val isOwningActiveModel = selectedModel.provider == provider
                                val hasKey = providerApiKeys.hasKeyFor(provider)
                                Surface(
                                    onClick = { selectedProviderTab = provider },
                                    shape = RoundedCornerShape(ScholarRadius.sm),
                                    color = when {
                                        isTabSelected -> MaterialTheme.colorScheme.primaryContainer
                                        else -> MaterialTheme.colorScheme.surfaceContainerLow
                                    },
                                    border = BorderStroke(
                                        width = if (isTabSelected) 1.5.dp else 1.dp,
                                        color = when {
                                            isTabSelected -> MaterialTheme.colorScheme.primary
                                            isOwningActiveModel -> MaterialTheme.scholarColors.success.copy(alpha = 0.55f)
                                            else -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.72f)
                                        }
                                    ),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("select_provider_${provider.name.lowercase()}")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = when (provider) {
                                                AiProvider.GEMINI -> if (isAr) "Gemini مجاني" else "Gemini Free"
                                                AiProvider.GROQ -> if (isAr) "Groq مجاني" else "Groq Free"
                                                AiProvider.OPENROUTER -> if (isAr) "OpenRouter مجاني" else "OpenRouter Free"
                                                else -> provider.shortBadge
                                            },
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = if (isTabSelected) FontWeight.Bold else FontWeight.SemiBold,
                                            color = if (isTabSelected) MaterialTheme.colorScheme.onPrimaryContainer
                                            else MaterialTheme.colorScheme.onSurface
                                        )
                                        if (hasKey) {
                                            Icon(
                                                imageVector = Icons.Rounded.CheckCircle,
                                                contentDescription = null,
                                                tint = SuccessGreen,
                                                modifier = Modifier.size(15.dp)
                                            )
                                        } else if (isOwningActiveModel) {
                                            Box(
                                                modifier = Modifier
                                                    .size(7.dp)
                                                    .clip(CircleShape)
                                                    .background(MaterialTheme.colorScheme.primary)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Section 1.6: Live Firebase App Check Diagnostics (relevant to Gemini only)
                    if (selectedProviderTab == AiProvider.GEMINI) {
                        AppCheckDiagnosticsCard(
                            isArabic = isAr,
                            hasCustomApiKey = providerApiKeys.hasKeyFor(AiProvider.GEMINI)
                        )
                    }

                    // Section 2: Per-Provider API Key Configuration (Gemini / Groq / OpenRouter / ChatGPT / DeepSeek / Claude)
                    ProviderApiKeyConfigCard(
                        provider = selectedProviderTab,
                        isArabic = isAr,
                        savedApiKey = providerApiKeys.keyFor(selectedProviderTab),
                        onSaveApiKey = { newKey ->
                            onSaveProviderApiKey(selectedProviderTab, newKey)
                            if (newKey.isNotBlank() && selectedModel.provider != selectedProviderTab) {
                                onSelectModel(GeminiModelOption.defaultForProvider(selectedProviderTab))
                            }
                        },
                        onTestApiKey = { testKey -> onTestProviderApiKey(selectedProviderTab, testKey) }
                    )

                    // Section 3: Provider Model Switcher & Full Quota Auto-Cascade
                    val quotaVersion by AiFallbackPolicy.quotaVersion.collectAsState()
                    val geminiSavedKey = providerApiKeys.geminiKey
                    val liveDiscoveredModels = remember(geminiSavedKey, quotaVersion) {
                        if (geminiSavedKey.isNotBlank()) GeminiDirectRestClient.getCachedLiveModels(geminiSavedKey) else emptyList()
                    }
                    val quotaStatusMap = remember(quotaVersion, liveDiscoveredModels) {
                        AiFallbackPolicy.getQuotaStatusMap(liveDiscoveredModels = liveDiscoveredModels)
                    }
                    val tabModels = remember(selectedProviderTab) {
                        GeminiModelOption.forProvider(selectedProviderTab)
                    }
                    val tabPreviewModel = remember(selectedModel, selectedProviderTab) {
                        if (selectedModel.provider == selectedProviderTab) selectedModel
                        else GeminiModelOption.defaultForProvider(selectedProviderTab)
                    }
                    val activeCascadeOrder = remember(tabPreviewModel, quotaVersion) {
                        AiFallbackPolicy.buildCandidateModelIds(tabPreviewModel)
                    }
                    val exhaustedCount = remember(quotaStatusMap) {
                        quotaStatusMap.values.count { it.isExhausted }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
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
                                    imageVector = Icons.Rounded.AutoAwesome,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    text = if (isAr) "نماذج ${selectedProviderTab.displayNameAr}" else "${selectedProviderTab.displayNameEn} Models",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            if (exhaustedCount > 0) {
                                TextButton(
                                    onClick = { AiFallbackPolicy.clearExhaustedModels() },
                                    modifier = Modifier.testTag("reset_model_quotas_button")
                                ) {
                                    Text(
                                        text = if (isAr) "إعادة فحص الحصص" else "Refresh Quotas",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }

                        // Auto-Cascade Failover Path Banner
                        Surface(
                            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f),
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.SwapHoriz,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = if (isAr) "التنقل التلقائي عند الضغط أو نفاد الحصة"
                                        else "Automatic Failover & Cross-Provider Rescue",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer
                                    )
                                }
                                androidx.compose.runtime.CompositionLocalProvider(
                                    androidx.compose.ui.platform.LocalLayoutDirection provides androidx.compose.ui.unit.LayoutDirection.Ltr
                                ) {
                                    Text(
                                        text = activeCascadeOrder.joinToString(" → ") { id ->
                                            GeminiModelOption.entries.firstOrNull { it.modelId == id }?.shortLabel ?: id
                                        },
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                                Text(
                                    text = if (isAr) {
                                        if (providerApiKeys.configuredCount() > 1) {
                                            "يتنقل تلقائياً داخل ${selectedProviderTab.shortBadge}، وإذا تعطل بالكامل ينتقل احتياطياً لأي مزود آخر أضفت مفتاحه."
                                        } else {
                                            "يبدأ من النموذج المختار ويتنقل تلقائياً لبقية نماذج ${selectedProviderTab.shortBadge} عند حدوث ضغط 503 أو انتهاء الحصة 429."
                                        }
                                    } else {
                                        if (providerApiKeys.configuredCount() > 1) {
                                            "Steps through ${selectedProviderTab.shortBadge} models automatically, with automatic rescue across your other configured providers."
                                        } else {
                                            "Starts with your selected model and automatically steps through remaining ${selectedProviderTab.shortBadge} models on 429/503."
                                        }
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        tabModels.forEach { option ->
                            val isSelected = option == selectedModel
                            val modelTokens = usageStats.perModelTokens[option.modelId] ?: 0L
                            val modelReqs = usageStats.perModelRequests[option.modelId] ?: 0L
                            val quotaStatus = quotaStatusMap[option.modelId]
                            GeminiModelOptionCard(
                                option = option,
                                isSelected = isSelected,
                                isArabic = isAr,
                                strings = strings,
                                modelRequests = modelReqs,
                                modelTokensFormatted = usageStats.formatCompactTokens(modelTokens),
                                quotaStatus = quotaStatus,
                                isLastWorking = usageStats.lastModelId.equals(option.modelId, ignoreCase = true),
                                hasProviderKey = providerApiKeys.hasKeyFor(option.provider),
                                onSelect = { onSelectModel(option) }
                            )
                        }
                    }

                    // Informative Note
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = strings.aiUsageFooterNote,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }

                ScholarHairlineDivider()

                // Footer Actions
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = onResetUsage,
                        enabled = usageStats.totalRequests > 0L || usageStats.totalTokens > 0L || usageStats.cacheHitCount > 0L || usageLogs.isNotEmpty(),
                        modifier = Modifier.testTag("reset_ai_usage_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.RestartAlt,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(strings.aiResetUsage)
                    }

                    Button(
                        onClick = onDismiss,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.testTag("done_ai_usage_button")
                    ) {
                        Text(strings.done, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

@Composable
private fun ProviderApiKeyConfigCard(
    provider: AiProvider,
    isArabic: Boolean,
    savedApiKey: String,
    onSaveApiKey: (String) -> Unit,
    onTestApiKey: suspend (String) -> Result<List<String>>
) {
    val scope = rememberCoroutineScope()
    var keyInput by remember(provider, savedApiKey) { mutableStateOf(savedApiKey) }
    var showKey by remember(provider) { mutableStateOf(false) }
    var isTesting by remember(provider) { mutableStateOf(false) }
    var statusMessage by remember(provider) { mutableStateOf<String?>(null) }
    var statusIsError by remember(provider) { mutableStateOf(false) }

    val hasSavedKey = savedApiKey.isNotBlank()
    val savedKeyCount = remember(savedApiKey) {
        GeminiDirectRestClient.parseApiKeys(savedApiKey).size
    }
    val inputKeyCount = remember(keyInput) {
        GeminiDirectRestClient.parseApiKeys(keyInput).size
    }
    val trimmedInput = keyInput.trim()
    val isVertexMode = provider == AiProvider.GEMINI &&
        GeminiDirectRestClient.getResolvedEndpointMode(trimmedInput.ifBlank { savedApiKey }) ==
        GeminiDirectRestClient.ApiEndpointMode.VERTEX_EXPRESS

    val cardTitle = when (provider) {
        AiProvider.GEMINI -> if (isArabic) "مفاتيح Google AI Studio (مجاني)" else "Google AI Studio / Gemini Keys (Free)"
        AiProvider.GROQ -> if (isArabic) "مفتاح Groq API (مجاني وسريع)" else "Groq API Key (Free & Ultra-Fast)"
        AiProvider.OPENROUTER -> if (isArabic) "مفتاح OpenRouter API (نماذج مجانية)" else "OpenRouter API Key (Free Models)"
        AiProvider.OPENAI -> if (isArabic) "مفتاح ChatGPT (OpenAI API)" else "ChatGPT (OpenAI API Key)"
        AiProvider.DEEPSEEK -> if (isArabic) "مفتاح DeepSeek API" else "DeepSeek API Key"
        AiProvider.ANTHROPIC -> if (isArabic) "مفتاح Claude (Anthropic API)" else "Claude (Anthropic API Key)"
    }
    val cardDescription = when (provider) {
        AiProvider.GEMINI -> if (isArabic) {
            "الصق مفتاح Google AI Studio المجاني (AIza...) للعمل المباشر بدون App Check. يمكنك إضافة أكثر من مفتاح احتياطي (افصل بسطر جديد أو فاصلة) للتدوير التلقائي عند 429/503."
        } else {
            "Paste a free Google AI Studio key (AIza...) for direct access without App Check. Paste multiple backup keys (newline or comma separated) for auto-rotation on 429/503."
        }
        AiProvider.GROQ -> if (isArabic) {
            "احصل على مفتاح مجاني من console.groq.com لتشغيل Llama 3.3 70B و Llama 4 Scout Vision بسرعة فائقة وبدون بطاقة بنكية. يدعم إضافة عدة مفاتيح احتياطية ويُحفظ مشفّراً محلياً فقط."
        } else {
            "Get a free API key from console.groq.com for ultra-fast Llama 3.3 70B & Llama 4 Scout Vision (no card required). Supports backup key rotation and is stored encrypted locally only."
        }
        AiProvider.OPENROUTER -> if (isArabic) {
            "احصل على مفتاح مجاني من openrouter.ai/keys لتشغيل النماذج المجانية ($0) مثل Auto Free و Gemma 4 و Qwen 3.8 و Nemotron. يدعم التدوير بين عدة مفاتيح ويُحفظ مشفّراً محلياً فقط."
        } else {
            "Get a free API key from openrouter.ai/keys to use $0 free models (Auto Free, Gemma 4, Qwen 3.8, Nemotron). Supports backup key rotation and is stored encrypted locally only."
        }
        AiProvider.OPENAI -> if (isArabic) {
            "أدخل مفتاح OpenAI من platform.openai.com لتشغيل GPT-4o و GPT-4o Mini (يدعم النص وقراءة صور الصفحات). يُحفظ مشفّراً محلياً على جهازك فقط."
        } else {
            "Enter your OpenAI key from platform.openai.com to use GPT-4o & GPT-4o Mini (text + page vision). Stored encrypted locally on device only."
        }
        AiProvider.DEEPSEEK -> if (isArabic) {
            "أدخل مفتاح DeepSeek من platform.deepseek.com لتشغيل DeepSeek V3 و DeepSeek R1 (اقتصادي وقوي في الشرح والرياضيات؛ قراءة الصور تتم تلقائياً عبر Gemini)."
        } else {
            "Enter your DeepSeek key from platform.deepseek.com for DeepSeek V3 & R1 (fast & cost-effective reasoning; image OCR falls back to Gemini automatically)."
        }
        AiProvider.ANTHROPIC -> if (isArabic) {
            "أدخل مفتاح Anthropic من console.anthropic.com لتشغيل Claude Sonnet 4 و Claude 3.5 Haiku (يدعم PDF والصور والنص). يُحفظ مشفّراً محلياً فقط."
        } else {
            "Enter your Anthropic key from console.anthropic.com for Claude Sonnet 4 & 3.5 Haiku (native PDF, vision & text). Stored encrypted locally only."
        }
    }
    val placeholderText = when (provider) {
        AiProvider.GEMINI -> "AIzaSy... , AIzaSy... (backup)"
        AiProvider.GROQ -> "gsk_..."
        AiProvider.OPENROUTER -> "sk-or-v1-..."
        AiProvider.OPENAI -> "sk-proj-..."
        AiProvider.DEEPSEEK -> "sk-..."
        AiProvider.ANTHROPIC -> "sk-ant-api03-..."
    }
    val inputTag = if (provider == AiProvider.GEMINI) "gemini_api_key_input" else "${provider.name.lowercase()}_api_key_input"
    val saveTag = if (provider == AiProvider.GEMINI) "save_gemini_api_key_button" else "save_${provider.name.lowercase()}_api_key_button"
    val testTag = if (provider == AiProvider.GEMINI) "test_gemini_api_key_button" else "test_${provider.name.lowercase()}_api_key_button"
    val clearTag = if (provider == AiProvider.GEMINI) "clear_gemini_api_key_button" else "clear_${provider.name.lowercase()}_api_key_button"

    Surface(
        shape = RoundedCornerShape(ScholarRadius.lg),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(
            width = 1.dp,
            color = if (hasSavedKey) MaterialTheme.scholarColors.success.copy(alpha = 0.5f) else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.72f)
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Key,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = cardTitle,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                Surface(
                    color = if (hasSavedKey) MaterialTheme.scholarColors.successContainer else MaterialTheme.colorScheme.primaryContainer,
                    shape = RoundedCornerShape(ScholarRadius.xs)
                ) {
                    Text(
                        text = when {
                            hasSavedKey && savedKeyCount > 1 -> if (isArabic) "$savedKeyCount مفاتيح (تدوير)" else "$savedKeyCount Keys"
                            hasSavedKey && isVertexMode -> "Vertex Express"
                            hasSavedKey -> if (isArabic) "مفعّل ✓" else "Active ✓"
                            provider == AiProvider.GEMINI -> if (isArabic) "Firebase الافتراضي" else "Firebase Default"
                            else -> if (isArabic) "غير مضاف" else "Not Set"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = if (hasSavedKey) MaterialTheme.scholarColors.onSuccessContainer else MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }

            Text(
                text = cardDescription,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            OutlinedTextField(
                value = keyInput,
                onValueChange = {
                    keyInput = it
                    statusMessage = null
                },
                label = {
                    Text(
                        if (isArabic) "مفتاح ${provider.shortBadge} API" else "${provider.shortBadge} API Key"
                    )
                },
                placeholder = { Text(placeholderText, fontFamily = MonoFontFamily) },
                textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = MonoFontFamily),
                singleLine = !showKey,
                maxLines = if (showKey) 4 else 1,
                visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = {
                    IconButton(
                        onClick = { showKey = !showKey },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = if (showKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                            contentDescription = if (showKey) "Hide API Key" else "Show API Key"
                        )
                    }
                },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(inputTag)
            )

            if (!statusMessage.isNullOrBlank()) {
                Surface(
                    color = if (statusIsError) MaterialTheme.colorScheme.errorContainer else MaterialTheme.scholarColors.successContainer,
                    shape = RoundedCornerShape(ScholarRadius.sm),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = statusMessage.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (statusIsError) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.scholarColors.onSuccessContainer,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = {
                        val cleaned = keyInput.trim()
                        val parsedCount = GeminiDirectRestClient.parseApiKeys(cleaned).size
                        onSaveApiKey(cleaned)
                        statusIsError = false
                        statusMessage = when {
                            parsedCount > 1 -> if (isArabic) {
                                "تم حفظ $parsedCount مفاتيح ${provider.shortBadge} وتفعيل التدوير التلقائي بنجاح."
                            } else {
                                "Saved $parsedCount ${provider.shortBadge} API keys with automatic rotation."
                            }
                            parsedCount == 1 -> if (isArabic) {
                                "تم حفظ مفتاح ${provider.shortBadge} وتفعيله بنجاح."
                            } else {
                                "${provider.shortBadge} API key saved and activated."
                            }
                            provider == AiProvider.GEMINI -> if (isArabic) {
                                "تم الرجوع إلى اتصال Firebase AI الافتراضي."
                            } else {
                                "Switched back to default Firebase AI."
                            }
                            else -> if (isArabic) {
                                "تم مسح مفتاح ${provider.shortBadge}."
                            } else {
                                "${provider.shortBadge} API key removed."
                            }
                        }
                    },
                    enabled = !isTesting,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag(saveTag)
                ) {
                    Text(
                        if (inputKeyCount > 1) {
                            if (isArabic) "حفظ المفاتيح ($inputKeyCount)" else "Save Keys ($inputKeyCount)"
                        } else {
                            if (isArabic) "حفظ المفتاح" else "Save Key"
                        }
                    )
                }

                OutlinedButton(
                    onClick = {
                        val cleaned = keyInput.trim()
                        if (cleaned.isEmpty()) {
                            statusIsError = true
                            statusMessage = if (isArabic) "أدخل مفتاح API أولاً للاختبار." else "Enter an API key first to test."
                            return@OutlinedButton
                        }
                        isTesting = true
                        statusMessage = null
                        scope.launch {
                            val res = onTestApiKey(cleaned)
                            isTesting = false
                            res.onSuccess { models ->
                                onSaveApiKey(cleaned)
                                val testedCount = GeminiDirectRestClient.parseApiKeys(cleaned).size
                                statusIsError = false
                                statusMessage = if (isArabic) {
                                    if (testedCount > 1) {
                                        "تم التحقق وحفظ $testedCount مفاتيح ${provider.shortBadge} بنجاح! (${models.size} نموذج متاح)"
                                    } else {
                                        "تم التحقق وحفظ مفتاح ${provider.shortBadge} بنجاح! (${models.size} نموذج متاح)"
                                    }
                                } else {
                                    if (testedCount > 1) {
                                        "Verified & saved $testedCount ${provider.shortBadge} keys! (${models.size} models available)"
                                    } else {
                                        "${provider.shortBadge} key verified & saved! (${models.size} models available)"
                                    }
                                }
                            }.onFailure { err ->
                                statusIsError = true
                                statusMessage = StudyErrorFormatter.formatDetailedError(
                                    error = err,
                                    isArabic = isArabic,
                                    hasCustomApiKey = true,
                                    fallbackAr = "فشل التحقق من مفتاح ${provider.shortBadge}.",
                                    fallbackEn = "${provider.shortBadge} verification failed."
                                )
                            }
                        }
                    },
                    enabled = !isTesting && keyInput.isNotBlank(),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag(testTag)
                ) {
                    if (isTesting) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Rounded.Verified, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(if (isArabic) "اختبار" else "Test")
                    }
                }

                if (hasSavedKey) {
                    IconButton(
                        onClick = {
                            keyInput = ""
                            onSaveApiKey("")
                            statusIsError = false
                            statusMessage = if (provider == AiProvider.GEMINI) {
                                if (isArabic) "تم مسح المفتاح والعودة إلى Firebase AI." else "Key cleared; reverted to Firebase AI."
                            } else {
                                if (isArabic) "تم مسح مفتاح ${provider.shortBadge}." else "${provider.shortBadge} key cleared."
                            }
                        },
                        enabled = !isTesting,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag(clearTag)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = if (isArabic) "مسح المفتاح" else "Clear API Key",
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AppCheckDiagnosticsCard(
    isArabic: Boolean,
    hasCustomApiKey: Boolean
) {
    val context = LocalContext.current
    val staticReport = remember(context, hasCustomApiKey) {
        inspectAppCheckState(context, hasCustomApiKey)
    }
    var liveCheckState by remember(hasCustomApiKey) {
        mutableStateOf<Pair<Boolean, String?>?>(null)
    }

    LaunchedEffect(hasCustomApiKey) {
        if (!hasCustomApiKey) {
            liveCheckState = checkLiveAppCheckToken()
        } else {
            liveCheckState = null
        }
    }

    val isWarning = !hasCustomApiKey && (
        staticReport.status == AppCheckDiagnosticStatus.UNREGISTERED_DEBUG_TOKEN ||
            staticReport.status == AppCheckDiagnosticStatus.MISSING_RECAPTCHA ||
            staticReport.status == AppCheckDiagnosticStatus.ERROR ||
            liveCheckState?.first == false
        )

    val containerColor = when {
        hasCustomApiKey -> SuccessGreen.copy(alpha = 0.10f)
        isWarning -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.65f)
        else -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
    }
    val borderColor = when {
        hasCustomApiKey -> SuccessGreen.copy(alpha = 0.4f)
        isWarning -> MaterialTheme.colorScheme.error.copy(alpha = 0.4f)
        else -> MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = containerColor,
        border = BorderStroke(1.dp, borderColor),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("app_check_diagnostics_card")
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Top
        ) {
            Icon(
                imageVector = if (isWarning) Icons.Rounded.WarningAmber else Icons.Rounded.Shield,
                contentDescription = null,
                tint = when {
                    hasCustomApiKey -> SuccessGreen
                    isWarning -> MaterialTheme.colorScheme.error
                    else -> MaterialTheme.colorScheme.primary
                },
                modifier = Modifier.size(20.dp)
            )
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = when {
                        hasCustomApiKey -> if (isArabic) "الاتصال: مفتاح Gemini المباشر (مستقر على أي جهاز)" else "Connection: Direct Gemini API Key (Active on any device)"
                        isWarning -> if (isArabic) "تنبيه رمز أمان Firebase App Check" else "Firebase App Check Token Inactive"
                        else -> if (isArabic) "حالة Firebase App Check: جاهز" else "Firebase App Check: Ready"
                    },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                val bodyText = when {
                    hasCustomApiKey -> if (isArabic) {
                        "تتجاوز هذه القناة فحص App Check وتعمل بثبات تام على جميع أجهزة أندرويد."
                    } else {
                        "Direct REST mode bypasses Firebase App Check attestation and runs reliably on any Android device."
                    }
                    isWarning -> if (isArabic) {
                        "لم يُتحقق من رمز Firebase App Check في هذه الجلسة (يحدث ذلك عند تثبيت APK مباشرة خارج المحاكي). للحل الفوري، الصق مفتاح Google AI Studio المجاني في الخانة أدناه."
                    } else {
                        "No verified Firebase App Check token is present on this device (expected for standalone APK installs). Paste your free Google AI Studio key below for instant access."
                    }
                    else -> if (isArabic) {
                        "تم العثور على رمز تصديق App Check نشط للاتصال التلقائي بـ Gemini."
                    } else {
                        "Active App Check attestation token detected for automatic Gemini access."
                    }
                }
                Text(
                    text = bodyText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                val tokenDetail = liveCheckState?.second
                if (!hasCustomApiKey && !tokenDetail.isNullOrBlank()) {
                    Text(
                        text = tokenDetail,
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun UsageSummaryHeroCard(
    strings: StudyStrings,
    isArabic: Boolean,
    selectedModel: GeminiModelOption,
    usageStats: AiUsageStats
) {
    val totalInOut = (usageStats.totalPromptTokens + usageStats.totalOutputTokens).coerceAtLeast(1L)
    val inputRatio = (usageStats.totalPromptTokens.toFloat() / totalInOut.toFloat()).coerceIn(0f, 1f)

    val semantic = MaterialTheme.scholarColors
    Surface(
        shape = RoundedCornerShape(ScholarRadius.md),
        color = semantic.obsidianSurface,
        border = BorderStroke(1.dp, semantic.brassOnDark.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.linearGradient(
                        listOf(
                            semantic.obsidianSurface,
                            Color(0xFF16284F)
                        )
                    )
                )
                .padding(18.dp)
        ) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DataUsage,
                        contentDescription = null,
                        tint = ScholarAmberLight,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = strings.aiUsageSummaryTitle,
                        style = MaterialTheme.typography.titleSmall,
                        color = Color.White,
                        fontWeight = FontWeight.Bold
                    )
                }
                Surface(
                    color = ScholarAmberLight.copy(alpha = 0.20f),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text(
                        text = selectedModel.shortLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = ScholarAmberLight,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            // KPI Stat Tiles
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val totalTokensDisplay = if (usageStats.totalTokens == 0L && usageStats.unavailableMetadataCount > 0L && usageStats.totalRequests > 0L) {
                    strings.aiMetadataUnavailable.substringBefore(" ")
                } else {
                    usageStats.formatCompactTokens(usageStats.totalTokens)
                }
                UsageStatTile(
                    label = strings.aiTotalTokensLabel,
                    value = totalTokensDisplay,
                    subValue = if (usageStats.unavailableMetadataCount > 0L && usageStats.totalTokens == 0L) {
                        strings.aiMetadataUnavailable
                    } else "${usageStats.totalTokens}",
                    modifier = Modifier.weight(1f)
                )
                UsageStatTile(
                    label = strings.aiTotalRequestsLabel,
                    value = usageStats.totalRequests.toString(),
                    subValue = selectedModel.shortLabel,
                    modifier = Modifier.weight(1f)
                )
                UsageStatTile(
                    label = strings.aiCacheHitsLabel,
                    value = usageStats.cacheHitCount.toString(),
                    subValue = "0 API req",
                    modifier = Modifier.weight(1f)
                )
            }

            // Input vs Output Split Bar
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    val noMetadataYet = usageStats.totalRequests > 0L && usageStats.totalTokens == 0L && usageStats.unavailableMetadataCount > 0L
                    Text(
                        text = "${strings.aiInputTokensLabel}: ${if (noMetadataYet) strings.aiMetadataUnavailable else usageStats.formatCompactTokens(usageStats.totalPromptTokens)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.85f)
                    )
                    Text(
                        text = "${strings.aiOutputTokensLabel}: ${if (noMetadataYet) strings.aiMetadataUnavailable else usageStats.formatCompactTokens(usageStats.totalOutputTokens)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = ScholarAmberLight
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.16f))
                ) {
                    if (usageStats.totalTokens > 0L) {
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .weight(inputRatio.coerceAtLeast(0.05f))
                                .background(Color(0xFF64B5F6))
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .weight((1f - inputRatio).coerceAtLeast(0.05f))
                                .background(ScholarAmberLight)
                        )
                    }
                }
            }

            // Last Request Breakdown
            Surface(
                color = Color.White.copy(alpha = 0.10f),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                if (usageStats.lastModelId.isNotBlank()) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = "${strings.aiLastRequestLabel}: ${usageStats.lastTaskLabel} • ${usageStats.lastModelId}",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (usageStats.lastWasRouted || usageStats.lastWasFallback ||
                            (usageStats.lastRequestedModelId.isNotBlank() &&
                                !usageStats.lastRequestedModelId.equals(usageStats.lastModelId, ignoreCase = true))
                        ) {
                            val routeLabel = usageStats.lastRoutingNote.ifBlank {
                                "${usageStats.lastRequestedModelId} → ${usageStats.lastModelId}"
                            }
                            Text(
                                text = if (isArabic) "التوجيه الفعلي: $routeLabel" else "Executed route: $routeLabel",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                                color = ScholarAmberLight,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        val breakdownText = when {
                            usageStats.lastUsedCache -> "${strings.aiCachedBadge} • 0 API req • 0 tokens"
                            !usageStats.lastHasActualUsageMetadata -> strings.aiMetadataUnavailable
                            else -> buildString {
                                append("In: ${usageStats.lastPromptTokens}  •  Out: ${usageStats.lastOutputTokens}")
                                if (usageStats.lastThoughtsTokens > 0) append("  •  Think: ${usageStats.lastThoughtsTokens}")
                                if (usageStats.lastCachedTokens > 0) append("  •  Cached: ${usageStats.lastCachedTokens}")
                                append("  •  Total: ${usageStats.lastTotalTokens}")
                            }
                        }
                        Text(
                            text = breakdownText,
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.85f)
                        )
                    }
                } else {
                    Text(
                        text = strings.aiNoUsageYet,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.78f),
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }

            // Secondary Accounting Strip: Thinking, Cached, Failed, Retried, Truncated
            if (usageStats.totalThoughtsTokens > 0L ||
                usageStats.totalCachedTokens > 0L ||
                usageStats.failedRequestCount > 0L ||
                usageStats.retryCount > 0L ||
                usageStats.truncatedCount > 0L ||
                usageStats.totalEstimatedTokens > 0L
            ) {
                Text(
                    text = buildString {
                        if (isArabic) {
                            append("التفكير: ${usageStats.formatCompactTokens(usageStats.totalThoughtsTokens)}")
                            append(" • المخزّن: ${usageStats.formatCompactTokens(usageStats.totalCachedTokens)}")
                            if (usageStats.totalEstimatedTokens > 0L) {
                                append(" • تقديري: ${usageStats.formatCompactTokens(usageStats.totalEstimatedTokens)}")
                            }
                            if (usageStats.failedRequestCount > 0L || usageStats.retryCount > 0L || usageStats.truncatedCount > 0L) {
                                append("\nفشل: ${usageStats.failedRequestCount} • إعادة محاولة: ${usageStats.retryCount} • اقتطاع: ${usageStats.truncatedCount}")
                            }
                        } else {
                            append("Thinking: ${usageStats.formatCompactTokens(usageStats.totalThoughtsTokens)}")
                            append(" • Cached: ${usageStats.formatCompactTokens(usageStats.totalCachedTokens)}")
                            if (usageStats.totalEstimatedTokens > 0L) {
                                append(" • Est: ${usageStats.formatCompactTokens(usageStats.totalEstimatedTokens)}")
                            }
                            if (usageStats.failedRequestCount > 0L || usageStats.retryCount > 0L || usageStats.truncatedCount > 0L) {
                                append("\nFailed: ${usageStats.failedRequestCount} • Retries: ${usageStats.retryCount} • Truncated: ${usageStats.truncatedCount}")
                            }
                        }
                    },
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                    color = Color.White.copy(alpha = 0.82f)
                )
            }
        }
        }
    }
}

@Composable
private fun TokenPipelineDiagnosticsCard(
    isArabic: Boolean,
    usageStats: AiUsageStats,
    logs: List<AiUsageLogEntity>
) {
    if (logs.isEmpty()) return
    var expanded by remember { mutableStateOf(false) }
    val snapshot = remember(logs) { TokenDiagnosticsAggregator.aggregate(logs) }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.38f),
        border = studioHairlineBorder(),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("token_pipeline_diagnostics_card")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded }
                    .padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isArabic) "تشخيص استهلاك التوكنز حسب المرحلة" else "Token & Pipeline Stage Diagnostics",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (isArabic) {
                            "المراحل: ${snapshot.stageBreakdowns.size} • فعلي: ${usageStats.formatCompactTokens(snapshot.actualTokens)} • تقديري: ${usageStats.formatCompactTokens(snapshot.estimatedTokens)} • تفكير: ${usageStats.formatCompactTokens(snapshot.thoughtsTokens)}"
                        } else {
                            "Stages: ${snapshot.stageBreakdowns.size} • Actual: ${usageStats.formatCompactTokens(snapshot.actualTokens)} • Est: ${usageStats.formatCompactTokens(snapshot.estimatedTokens)} • Think: ${usageStats.formatCompactTokens(snapshot.thoughtsTokens)}"
                        },
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    text = if (expanded) (if (isArabic) "إخفاء" else "Hide") else (if (isArabic) "تفاصيل" else "Details"),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            if (expanded) {
                HorizontalDivider()
                if (snapshot.topStageName.isNotBlank() || snapshot.topModelId.isNotBlank()) {
                    Text(
                        text = if (isArabic) {
                            "الأعلى استهلاكاً: ${snapshot.topStageName} (${usageStats.formatCompactTokens(snapshot.topStageTokens)}) • النموذج الأعلى: ${snapshot.topModelId} • تكرار الطلبات: ${snapshot.repeatedPayloadCount}"
                        } else {
                            "Top stage: ${snapshot.topStageName} (${usageStats.formatCompactTokens(snapshot.topStageTokens)}) • Top model: ${snapshot.topModelId} • Repeated payloads: ${snapshot.repeatedPayloadCount}"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                snapshot.stageBreakdowns.take(8).forEach { stage ->
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = stage.stageName,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "${usageStats.formatCompactTokens(stage.totalTokens)} (${stage.requestCount} req)",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            Text(
                                text = "In ${usageStats.formatCompactTokens(stage.inputTokens)} • Out ${usageStats.formatCompactTokens(stage.outputTokens)} • Think ${usageStats.formatCompactTokens(stage.thoughtsTokens)} • Fail ${stage.failedCount} • Retry ${stage.retryCount}",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                if (snapshot.qualityWarnings.isNotEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            snapshot.qualityWarnings.take(4).forEach { warn ->
                                Text(
                                    text = "• $warn",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PerOperationTelemetrySection(
    strings: StudyStrings,
    isArabic: Boolean,
    logs: List<AiUsageLogEntity>
) {
    val timeFormatter = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
        border = studioHairlineBorder(),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("per_operation_telemetry_section")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = strings.aiOperationLogsTitle,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )
            if (logs.isEmpty()) {
                Text(
                    text = strings.aiNoOperationLogsYet,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                logs.take(12).forEach { log ->
                    val statusColor = when {
                        log.usedCache -> SuccessGreen
                        log.status.startsWith("FAIL") -> MaterialTheme.colorScheme.error
                        else -> MaterialTheme.colorScheme.primary
                    }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = log.operationName,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = "${timeFormatter.format(Date(log.createdAtMillis))} • ${log.durationMs}ms",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text(
                                text = buildString {
                                    if (log.stage.isNotBlank()) append("[${log.stage}] ")
                                    append(log.modelId.ifBlank { "-" })
                                    if (log.thinkingConfigLabel.isNotBlank()) append(" (${log.thinkingConfigLabel})")
                                    append(" • ")
                                    append(if (isArabic) "طلبات: ${log.apiRequestCount}" else "Reqs: ${log.apiRequestCount}")
                                    append(" • ")
                                    when {
                                        log.usedCache -> append(strings.aiCachedBadge)
                                        !log.hasActualUsageMetadata -> {
                                            if (log.estimatedInputTokens > 0) {
                                                append("Est ~${log.estimatedInputTokens} tok")
                                            } else {
                                                append(strings.aiMetadataUnavailable)
                                            }
                                        }
                                        else -> {
                                            append("In ${log.inputTokens} / Out ${log.outputTokens}")
                                            if (log.thoughtsTokens > 0) append(" / Think ${log.thoughtsTokens}")
                                            append(" / Total ${log.totalTokens}")
                                        }
                                    }
                                    if (log.finishReason.isNotBlank() && log.finishReason != "STOP") {
                                        append(" • ${log.finishReason}")
                                    }
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (log.errorMessage.isNotBlank()) {
                                Text(
                                    text = log.errorMessage.take(140),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.error,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    color = statusColor.copy(alpha = 0.14f),
                                    shape = RoundedCornerShape(6.dp)
                                ) {
                                    Text(
                                        text = log.status,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = statusColor,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                                if (log.usedCache) {
                                    Surface(
                                        color = SuccessGreen.copy(alpha = 0.14f),
                                        shape = RoundedCornerShape(6.dp)
                                    ) {
                                        Text(
                                            text = strings.aiCachedBadge,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = SuccessGreen,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                                if (log.reusedPreviousResult) {
                                    Surface(
                                        color = MaterialTheme.colorScheme.secondaryContainer,
                                        shape = RoundedCornerShape(6.dp)
                                    ) {
                                        Text(
                                            text = strings.aiReusedBadge,
                                            style = MaterialTheme.typography.labelSmall,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                                if (log.retried) {
                                    Surface(
                                        color = MaterialTheme.colorScheme.errorContainer,
                                        shape = RoundedCornerShape(6.dp)
                                    ) {
                                        Text(
                                            text = if (log.retryReason.isNotBlank()) {
                                                "${strings.aiRetriedBadge}: ${log.retryReason}"
                                            } else strings.aiRetriedBadge,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onErrorContainer,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun UsageStatTile(
    label: String,
    value: String,
    subValue: String,
    modifier: Modifier = Modifier
) {
    Surface(
        color = Color.White.copy(alpha = 0.10f),
        shape = RoundedCornerShape(14.dp),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.78f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = value,
                style = MaterialTheme.typography.headlineSmall,
                color = Color.White,
                fontWeight = FontWeight.ExtraBold
            )
            Text(
                text = subValue,
                style = MaterialTheme.typography.labelSmall,
                color = ScholarAmberLight.copy(alpha = 0.90f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun GeminiModelOptionCard(
    option: GeminiModelOption,
    isSelected: Boolean,
    isArabic: Boolean,
    strings: StudyStrings,
    modelRequests: Long,
    modelTokensFormatted: String,
    quotaStatus: ModelQuotaStatus? = null,
    isLastWorking: Boolean = false,
    hasProviderKey: Boolean = true,
    onSelect: () -> Unit
) {
    val icon = when (option) {
        GeminiModelOption.GEMINI_4_HYDROGEN -> Icons.Rounded.Hub
        GeminiModelOption.GEMINI_3_8_FLASH -> Icons.Rounded.AutoAwesome
        GeminiModelOption.GEMINI_3_6_FLASH -> Icons.Rounded.FlashOn
        GeminiModelOption.GEMINI_3_5_FLASH -> Icons.Rounded.SwapHoriz
        GeminiModelOption.GEMINI_3_5_FLASH_LITE -> Icons.Rounded.Bolt
        GeminiModelOption.GROQ_LLAMA_3_3_70B -> Icons.Rounded.FlashOn
        GeminiModelOption.GROQ_LLAMA_4_SCOUT -> Icons.Rounded.AutoAwesome
        GeminiModelOption.GROQ_LLAMA_3_1_8B -> Icons.Rounded.Bolt
        GeminiModelOption.OPENROUTER_FREE_AUTO -> Icons.Rounded.Hub
        GeminiModelOption.OPENROUTER_GEMMA_4_31B_FREE -> Icons.Rounded.AutoAwesome
        GeminiModelOption.OPENROUTER_QWEN_3_8_27B_FREE -> Icons.Rounded.Psychology
        GeminiModelOption.OPENROUTER_NEMOTRON_SUPER_VL_FREE -> Icons.Rounded.Memory
        GeminiModelOption.OPENAI_GPT_4O -> Icons.Rounded.Psychology
        GeminiModelOption.OPENAI_GPT_4O_MINI -> Icons.Rounded.Bolt
        GeminiModelOption.DEEPSEEK_CHAT -> Icons.Rounded.Memory
        GeminiModelOption.DEEPSEEK_REASONER -> Icons.Rounded.Psychology
        GeminiModelOption.CLAUDE_SONNET_4 -> Icons.Rounded.AutoAwesome
        GeminiModelOption.CLAUDE_3_5_HAIKU -> Icons.Rounded.FlashOn
    }
    val tierColor = if (option.billingTier == GeminiBillingTier.FREE_TIER) {
        SuccessGreen
    } else {
        MaterialTheme.colorScheme.tertiary
    }
    val isExhausted = quotaStatus?.isExhausted == true

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = when {
                isExhausted -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.25f)
                isSelected -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
            }
        ),
        border = BorderStroke(
            width = if (isSelected) 2.dp else 1.dp,
            color = when {
                isExhausted -> MaterialTheme.colorScheme.error.copy(alpha = 0.55f)
                isSelected -> MaterialTheme.colorScheme.primary
                else -> MaterialTheme.colorScheme.outlineVariant
            }
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onSelect)
            .testTag("select_model_${option.modelId}")
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            RadioButton(
                selected = isSelected,
                onClick = onSelect
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = if (isExhausted) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = option.displayName,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f)
                    )
                    Surface(
                        color = tierColor.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            text = if (option.billingTier == GeminiBillingTier.FREE_TIER) strings.aiFreeTierBadge
                            else strings.aiBlazeTierBadge,
                            style = MaterialTheme.typography.labelSmall,
                            color = tierColor,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                        )
                    }
                }

                Text(
                    text = "${option.modelId}  •  ${if (isArabic) option.taglineAr else option.taglineEn}",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Medium
                )

                Text(
                    text = if (isArabic) option.descriptionAr else option.descriptionEn,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (option.provider != AiProvider.GEMINI && !hasProviderKey) {
                    Surface(
                        color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.65f),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            text = if (isArabic) "يتطلب إضافة مفتاح ${option.provider.shortBadge} API في الخانة أعلاه"
                            else "Requires adding a ${option.provider.shortBadge} API key above",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
                if (!option.supportsVision) {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            text = when (option.provider) {
                                AiProvider.GROQ -> if (isArabic) {
                                    "نصي فقط — قراءة صور الصفحات تتم تلقائياً عبر Groq Llama 4 Scout Vision"
                                } else {
                                    "Text-only — page image OCR routes automatically via Groq Llama 4 Scout Vision"
                                }
                                AiProvider.OPENROUTER -> if (isArabic) {
                                    "نصي فقط — قراءة صور الصفحات تتم تلقائياً عبر OpenRouter Vision المجاني"
                                } else {
                                    "Text-only — page image OCR routes automatically via OpenRouter Free Vision"
                                }
                                else -> if (isArabic) {
                                    "نصي فقط — قراءة صور الصفحات تتم تلقائياً عبر Gemini Vision"
                                } else {
                                    "Text-only — page image OCR routes automatically via Gemini Vision"
                                }
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }

                if (isExhausted) {
                    val mins = ((quotaStatus?.cooldownRemainingSeconds ?: 60L) / 60L)
                    val secs = ((quotaStatus?.cooldownRemainingSeconds ?: 60L) % 60L)
                    val timeStr = if (mins > 0L) "${mins}m ${secs}s" else "${secs}s"
                    val is404 = quotaStatus?.availabilityState == ModelAvailabilityState.UNAVAILABLE_404
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            text = when {
                                is404 && isArabic -> "غير متاح على هذا المفتاح (HTTP 404) — تم التحويل تلقائياً"
                                is404 -> "Unavailable on this key (HTTP 404) — auto-fallback active"
                                isArabic -> "انتهت الحصة مؤقتاً (HTTP 429) — تم التحويل للنسخة التالية ($timeStr)"
                                else -> "Quota exhausted (HTTP 429) — auto-switched to next version ($timeStr)"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                } else if (option.compatibilityRoutedTo != null) {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            text = if (isArabic) {
                                "توافق API: يُوجَّه تلقائياً إلى ${option.compatibilityRoutedTo}"
                            } else {
                                "API compatibility: auto-routed to ${option.compatibilityRoutedTo}"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                } else if (quotaStatus?.availabilityState == ModelAvailabilityState.LIVE_VERIFIED) {
                    Surface(
                        color = SuccessGreen.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            text = if (isArabic) "مُتحقَّق منه مباشرة على مفتاح API" else "Verified live on your API key",
                            style = MaterialTheme.typography.labelSmall,
                            color = SuccessGreen,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = strings.aiModelUsageLine(modelRequests, modelTokensFormatted),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (isSelected || isLastWorking) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                tint = if (isSelected) MaterialTheme.colorScheme.primary else SuccessGreen,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = when {
                                    isSelected -> strings.aiActiveBadge
                                    isArabic -> "آخر مستجيب"
                                    else -> "Last Used"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isSelected) MaterialTheme.colorScheme.primary else SuccessGreen,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun OcrEngineQuotaStatusCard(
    isArabic: Boolean,
    snapshot: BaiduQuotaSnapshot,
    lastIngestionAudit: com.example.domain.pdf.IngestionOcrAuditReport? = null
) {
    val context = LocalContext.current
    val modelManager = remember(context) { LocalUnlimitedOcrRegistry.getModelManager(context) }
    val gpuEngine = remember(context) { LocalUnlimitedOcrRegistry.getEngine(context) }
    val localStatus by modelManager.statusFlow.collectAsState()

    LaunchedEffect(modelManager) {
        modelManager.refreshDiskState()
        modelManager.refreshCompatibilityReport()
    }

    val importModelLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            gpuEngine.unload()
            modelManager.importModelFromUri(uri)
        }
    }

    val compatReport = localStatus.compatibilityReport
    val isHardIncompatible = compatReport?.outcome == DeviceCompatibilityOutcome.NOT_COMPATIBLE &&
        localStatus.loadFailureBlockedReason.isBlank()

    val semantic = MaterialTheme.scholarColors
    val statusColor = when {
        localStatus.isReady -> SuccessGreen
        localStatus.localOnlyMode -> MaterialTheme.colorScheme.primary
        snapshot.state == BaiduQuotaState.AVAILABLE -> SuccessGreen
        snapshot.state == BaiduQuotaState.APPROACHING_LIMIT -> ScholarAmberLight
        snapshot.state == BaiduQuotaState.EXHAUSTED -> MaterialTheme.colorScheme.error
        snapshot.state == BaiduQuotaState.RATE_LIMITED -> ScholarAmberLight
        snapshot.state == BaiduQuotaState.TRANSIENT_ERROR -> ScholarAmberLight
        snapshot.state == BaiduQuotaState.AUTH_OR_CONFIG_ERROR -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val statusLabel = when {
        localStatus.isReady -> if (isArabic) "محلي نشط • بدون API" else "On-Device Active"
        localStatus.localOnlyMode -> if (isArabic) "وضع محلي فقط" else "Local-Only Mode"
        snapshot.state == BaiduQuotaState.AVAILABLE -> if (isArabic) "متاح" else "Available"
        snapshot.state == BaiduQuotaState.APPROACHING_LIMIT -> if (isArabic) "يقترب من الحد" else "Approaching Limit"
        snapshot.state == BaiduQuotaState.EXHAUSTED -> if (isArabic) "نفدت الحصة • Gemini نشط" else "Quota Exhausted • Gemini Active"
        snapshot.state == BaiduQuotaState.RATE_LIMITED -> if (isArabic) "حد السرعة المؤقت" else "Rate Limited (Retry)"
        snapshot.state == BaiduQuotaState.TRANSIENT_ERROR -> if (isArabic) "خطأ مؤقت (إعادة محاولة)" else "Transient Error (Retry)"
        snapshot.state == BaiduQuotaState.AUTH_OR_CONFIG_ERROR -> if (isArabic) "خطأ اعتماد/إعداد" else "Auth / Config Error"
        else -> if (isArabic) "غير مهيأ • Gemini احتياطي" else "Not Configured • Gemini Fallback"
    }
    val resetFormatted = remember(snapshot.nextMonthlyResetAtMs, isArabic) {
        runCatching {
            val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
                timeZone = java.util.TimeZone.getTimeZone("Asia/Shanghai")
            }
            "${sdf.format(Date(snapshot.nextMonthlyResetAtMs))} (UTC+8)"
        }.getOrDefault("UTC+8")
    }
    val remainingValue = snapshot.effectiveRemainingPages?.let { rem ->
        if (isArabic) "$rem صفحة" else "$rem pages"
    } ?: if (snapshot.state == BaiduQuotaState.EXHAUSTED) {
        if (isArabic) "0 صفحة" else "0 pages"
    } else {
        if (isArabic) "عبر Baidu API" else "Tracked via API"
    }

    Card(
        shape = RoundedCornerShape(ScholarRadius.md),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ),
        border = studioHairlineBorder(0.75f),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("ocr_engine_quota_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Surface(
                        shape = RoundedCornerShape(ScholarRadius.xs),
                        color = semantic.brassOnDark.copy(alpha = 0.14f),
                        modifier = Modifier.size(32.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.Hub,
                                contentDescription = if (isArabic) "محرك OCR" else "OCR Engine",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    Column {
                        Text(
                            text = if (isArabic) "محرك استخراج النصوص (OCR)" else "OCR Engine & On-Device GPU",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (localStatus.isReady) {
                                if (isArabic) {
                                    "الأساسي: Unlimited-OCR 2 على GPU الجهاز (بدون API) • الاحتياطي: Gemini"
                                } else {
                                    "Primary: Unlimited-OCR 2 (On-Device GPU, Zero API) • Fallback: Gemini"
                                }
                            } else {
                                if (isArabic) {
                                    "الأساسي: Unlimited-OCR 2 (GPU محلي أو Cloud) • الاحتياطي: Gemini"
                                } else {
                                    "Primary: Unlimited-OCR 2 (On-Device GPU / Cloud) • Fallback: Gemini"
                                }
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Surface(
                    shape = RoundedCornerShape(ScholarRadius.xs),
                    color = statusColor.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, statusColor.copy(alpha = 0.45f)),
                    modifier = Modifier.testTag("ocr_baidu_status_badge")
                ) {
                    Text(
                        text = statusLabel,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = statusColor,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            // ── On-Device GPU Unlimited-OCR 2 (LiteRT-LM, Zero API) Control Panel ──
            val localBadgeColor = when (localStatus.state) {
                LocalOcrModelState.READY -> SuccessGreen
                LocalOcrModelState.DOWNLOADING, LocalOcrModelState.IMPORTING -> MaterialTheme.colorScheme.primary
                LocalOcrModelState.ERROR -> MaterialTheme.colorScheme.error
                LocalOcrModelState.NOT_DOWNLOADED -> MaterialTheme.colorScheme.onSurfaceVariant
            }
            val localBadgeText = when (localStatus.state) {
                LocalOcrModelState.READY -> if (isArabic) "GPU جاهز ✓" else "GPU Ready ✓"
                LocalOcrModelState.DOWNLOADING -> "${(localStatus.progressFraction * 100f).toInt()}%"
                LocalOcrModelState.IMPORTING -> if (isArabic) "استيراد..." else "Importing..."
                LocalOcrModelState.ERROR -> if (isArabic) "خطأ" else "Error"
                LocalOcrModelState.NOT_DOWNLOADED -> if (isArabic) "غير محمّل (~3.8 GB)" else "Not Downloaded (~3.8 GB)"
            }
            Surface(
                shape = RoundedCornerShape(ScholarRadius.sm),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(
                    1.dp,
                    if (localStatus.isReady) SuccessGreen.copy(alpha = 0.45f)
                    else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("local_gpu_ocr_panel")
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Memory,
                                contentDescription = if (isArabic) "GPU محلي" else "On-Device GPU",
                                tint = localBadgeColor,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = if (isArabic) {
                                    "Unlimited-OCR 2 على GPU الجهاز (بدون API)"
                                } else {
                                    "On-Device GPU Unlimited-OCR 2 (No API)"
                                },
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(ScholarRadius.xs),
                            color = localBadgeColor.copy(alpha = 0.14f),
                            modifier = Modifier.testTag("local_gpu_ocr_status_badge")
                        ) {
                            Text(
                                text = localBadgeText,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = localBadgeColor,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }

                    Text(
                        text = if (isArabic) {
                            "يشغّل نموذج Baidu Unlimited-OCR 2 (int8) محلياً بالكامل عبر LiteRT-LM بدون أي مفتاح API أو حصة سحابية. على أجهزة Huawei/HarmonyOS يستخدم وضع ARM64 CPU الآمن افتراضياً لتجنب التجمد. الصفحات الرقمية تُستخرج أولاً بدون تشغيل OCR."
                        } else {
                            "Runs Baidu Unlimited-OCR 2 (int8) 100% locally via LiteRT-LM with zero API keys and zero cloud quota. On Huawei/HarmonyOS devices it safely defaults to sequential ARM64 CPU mode to avoid GPU freezes. Digital PDF pages always use native text first."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    if (compatReport != null) {
                        LocalOcrDeviceCompatibilityPanel(
                            isArabic = isArabic,
                            report = compatReport,
                            onRefreshDiagnostics = { modelManager.refreshCompatibilityReport() }
                        )
                    }

                    LocalOcrGovernanceControls(
                        isArabic = isArabic,
                        localStatus = localStatus,
                        onToggleAutoProfile = { enabled ->
                            modelManager.setAutoSelectProfile(enabled)
                            gpuEngine.unload()
                        },
                        onSelectProfile = { profile ->
                            modelManager.updatePerformanceProfile(profile, autoSelect = false)
                            gpuEngine.unload()
                        },
                        onToggleLocalOnlyMode = { enabled ->
                            modelManager.setLocalOnlyMode(enabled)
                        },
                        onClearCircuitBreaker = {
                            modelManager.clearLoadFailureCircuitBreaker()
                        },
                        onPauseSession = {
                            modelManager.sessionController.pause()
                            modelManager.updateTelemetry {
                                it.copy(sessionState = com.example.domain.ocr.LocalOcrSessionState.PAUSED_BY_USER)
                            }
                        },
                        onResumeSession = {
                            modelManager.sessionController.resume()
                            modelManager.updateTelemetry {
                                it.copy(sessionState = com.example.domain.ocr.LocalOcrSessionState.RUNNING)
                            }
                        },
                        onCancelSession = {
                            modelManager.sessionController.cancel()
                            gpuEngine.unload()
                        },
                        onUnloadModelRam = {
                            gpuEngine.unload()
                            modelManager.refreshCompatibilityReport()
                        }
                    )

                    // Hardware accelerator selector chips (GPU OpenCL / Hybrid / CPU)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        LocalOcrAcceleratorPreference.entries.forEach { pref ->
                            val selected = localStatus.preferredAccelerator == pref
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    if (!selected) {
                                        modelManager.updatePreferredAccelerator(pref)
                                        gpuEngine.unload()
                                    }
                                },
                                label = {
                                    Text(
                                        text = if (isArabic) pref.labelAr else pref.labelEn,
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1
                                    )
                                },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("local_ocr_accel_${pref.storageKey}")
                            )
                        }
                    }

                    // Active transfer progress bar (Download / Import)
                    if (localStatus.state == LocalOcrModelState.DOWNLOADING ||
                        localStatus.state == LocalOcrModelState.IMPORTING
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            LinearProgressIndicator(
                                progress = { localStatus.progressFraction },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .testTag("local_gpu_ocr_progress_bar")
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = localStatus.formattedSizeProgress(),
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = "${(localStatus.progressFraction * 100f).toInt()}%",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }

                    // Installed metrics row when Ready
                    if (localStatus.isReady) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OcrMetricTile(
                                label = if (isArabic) "حجم النموذج / المسار" else "Installed Model",
                                value = "${localStatus.formattedInstalledSize()} • ${
                                    localStatus.activeAcceleratorLabel.ifBlank {
                                        if (isArabic) localStatus.preferredAccelerator.labelAr
                                        else localStatus.preferredAccelerator.labelEn
                                    }
                                }",
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("local_gpu_ocr_installed_info")
                            )
                            OcrMetricTile(
                                label = if (isArabic) "صفحات GPU محلي" else "Local GPU Pages",
                                value = localStatus.localGpuPagesProcessed.toString(),
                                modifier = Modifier
                                    .weight(0.6f)
                                    .testTag("local_gpu_ocr_pages_metric")
                            )
                        }
                    }

                    // Local model error banner (if any)
                    if (localStatus.state == LocalOcrModelState.ERROR && localStatus.errorMessage.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(ScholarRadius.xs),
                            color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = localStatus.errorMessage,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                            )
                        }
                    }

                    // Action buttons (Download/Resume, Cancel, Import .litertlm, Delete)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        when (localStatus.state) {
                            LocalOcrModelState.DOWNLOADING, LocalOcrModelState.IMPORTING -> {
                                OutlinedButton(
                                    onClick = { modelManager.cancelActiveTransfer() },
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag("local_gpu_ocr_cancel_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(if (isArabic) "إيقاف مؤقت / إلغاء" else "Pause / Cancel")
                                }
                            }

                            LocalOcrModelState.READY -> {
                                OutlinedButton(
                                    onClick = { runCatching { importModelLauncher.launch(arrayOf("*/*")) } },
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("local_gpu_ocr_import_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.FolderOpen,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = if (isArabic) "استبدال ملف .litertlm" else "Replace .litertlm",
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        modelManager.deleteInstalledModel { gpuEngine.unload() }
                                    },
                                    modifier = Modifier
                                        .size(48.dp)
                                        .testTag("local_gpu_ocr_delete_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.DeleteOutline,
                                        contentDescription = if (isArabic) "حذف النموذج المحلي" else "Delete Local Model",
                                        tint = MaterialTheme.colorScheme.error
                                    )
                                }
                            }

                            LocalOcrModelState.NOT_DOWNLOADED, LocalOcrModelState.ERROR -> {
                                val hasPartial = localStatus.downloadedBytes > 0L
                                Button(
                                    onClick = { modelManager.startOrResumeDownload() },
                                    enabled = !isHardIncompatible,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("local_gpu_ocr_download_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Download,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = when {
                                            isHardIncompatible && isArabic -> "الجهاز غير متوافق"
                                            isHardIncompatible -> "Device Incompatible"
                                            hasPartial && isArabic -> "استكمال (${(localStatus.progressFraction * 100f).toInt()}%)"
                                            hasPartial -> "Resume (${(localStatus.progressFraction * 100f).toInt()}%)"
                                            isArabic -> "تحميل النموذج (~3.8 GB)"
                                            else -> "Download (~3.8 GB)"
                                        },
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                OutlinedButton(
                                    onClick = { runCatching { importModelLauncher.launch(arrayOf("*/*")) } },
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("local_gpu_ocr_import_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.FolderOpen,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        text = if (isArabic) "استيراد" else "Import",
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OcrMetricTile(
                    label = if (isArabic) "صفحات Baidu (الشهر)" else "Baidu Pages (Month)",
                    value = snapshot.baiduPagesProcessedThisMonth.toString(),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("ocr_baidu_pages_metric")
                )
                OcrMetricTile(
                    label = if (isArabic) "صفحات Gemini الاحتياطي" else "Gemini Fallback",
                    value = snapshot.geminiFallbackPagesProcessed.toString(),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("ocr_gemini_fallback_metric")
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OcrMetricTile(
                    label = if (isArabic) "الحصة المتبقية" else "Remaining Quota",
                    value = remainingValue,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("ocr_remaining_quota_metric")
                )
                OcrMetricTile(
                    label = if (isArabic) "إعادة التعيين الشهرية" else "Next Monthly Reset",
                    value = resetFormatted,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("ocr_next_reset_metric")
                )
            }

            if (lastIngestionAudit != null && lastIngestionAudit.totalPdfPages > 0) {
                Surface(
                    shape = RoundedCornerShape(ScholarRadius.xs),
                    color = MaterialTheme.colorScheme.surface,
                    border = studioHairlineBorder(0.55f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("ocr_last_ingestion_audit_summary")
                ) {
                    Text(
                        text = lastIngestionAudit.formatConciseSummary(isArabic = isArabic),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                    )
                }
            }

            if (snapshot.lastErrorCode.isNotBlank() || snapshot.lastErrorMessage.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(ScholarRadius.xs),
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.35f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("ocr_last_error_banner")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.WarningAmber,
                            contentDescription = if (isArabic) "آخر خطأ OCR" else "Last OCR Error",
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = buildString {
                                if (snapshot.lastErrorCode.isNotBlank()) {
                                    append("[")
                                    append(snapshot.lastErrorCode)
                                    append("] ")
                                }
                                append(snapshot.lastErrorMessage.ifBlank { snapshot.lastErrorCode })
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun OcrMetricTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(ScholarRadius.xs),
        color = MaterialTheme.colorScheme.surface,
        border = studioHairlineBorder(0.55f),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = value,
                style = MaterialTheme.typography.labelLarge.copy(fontFamily = MonoFontFamily),
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

