package com.example.experimental.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.experimental.config.ExperimentalConfig
import com.example.experimental.config.ExperimentalModelRegistry
import com.example.experimental.core.ExperimentalAIManager
import com.example.experimental.evaluation.ExperimentalBenchmarkSummary
import com.example.experimental.evaluation.ExperimentalTestRunner
import com.example.experimental.providers.ExperimentalAIResponse
import com.example.experimental.providers.ExperimentalModelHealth
import kotlinx.coroutines.launch

/**
 * Isolated Developer-Only Experimental AI Lab Interface (Section 10).
 *
 * CRITICAL ISOLATION:
 * - This screen is NOT wired into normal user navigation in `MainActivity` or `SubjectWorkspaceScreen`,
 *   so it remains 100% hidden from normal users by default.
 * - Allows developers to:
 *   1. Explicitly toggle the isolated `EXPERIMENTAL_AI_ENABLED` flag in-memory.
 *   2. Select an open-weight model candidate (Qwen 2.5, Gemma 2, Microsoft Phi-3.5, or Offline Baseline).
 *   3. Check provider availability & latency (`Ollama`, `OpenAI-Compatible`, `Extractive-Offline`).
 *   4. Load the sample Neurophysiology PDF corpus into isolated experimental storage and test RAG retrieval.
 *   5. Submit test prompts, inspect verified page citations, latency, fallback trail, and run the
 *      automated scientific evaluation benchmark suite.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ExperimentalAiLabScreen(
    modifier: Modifier = Modifier,
    aiManager: ExperimentalAIManager = remember { ExperimentalAIManager() }
) {
    val scope = rememberCoroutineScope()
    val testRunner = remember(aiManager) { ExperimentalTestRunner(aiManager) }
    val models = remember { ExperimentalModelRegistry.listModels() }

    var isEngineEnabled by remember { mutableStateOf(aiManager.isEnabled()) }
    var selectedModelId by remember { mutableStateOf(ExperimentalModelRegistry.QWEN_2_5_7B_Q4.modelId) }
    var selectedProviderId by remember { mutableStateOf(ExperimentalConfig.PROVIDER_OLLAMA) }
    var promptText by remember {
        mutableStateOf("Why is the resting membrane potential -70 mV and how does the Na+/K+ ATPase pump work?")
    }
    var statusMessage by remember {
        mutableStateOf("Experimental AI Engine is disabled by default (Safe Isolation Mode).")
    }
    var healthReport by remember { mutableStateOf<Map<String, ExperimentalModelHealth>>(emptyMap()) }
    var lastResponse by remember { mutableStateOf<ExperimentalAIResponse?>(null) }
    var benchmarkSummary by remember { mutableStateOf<ExperimentalBenchmarkSummary?>(null) }
    var isRunning by remember { mutableStateOf(false) }

    Surface(
        modifier = modifier
            .fillMaxSize()
            .testTag("experimental_ai_lab_screen"),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "ScholarAI — Experimental AI Lab (Isolated Sandbox)",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "Zero-Mandatory-Cost Open-Weight Engine (Qwen 2.5 • Gemma 2 • Phi-3.5 • Ollama). " +
                    "Production Gemini pipeline & databases remain 100% untouched.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            // 1. Activation Switch Card (Disabled by default)
            Card(
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "EXPERIMENTAL_AI_ENABLED",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = if (isEngineEnabled) {
                                "Active inside isolated sandbox namespace (${aiManager.currentConfig.storageNamespace})"
                            } else {
                                "Disabled by default — normal users never hit experimental providers"
                            },
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    Switch(
                        checked = isEngineEnabled,
                        onCheckedChange = { checked ->
                            isEngineEnabled = checked
                            aiManager.updateConfig(aiManager.currentConfig.copy(enabled = checked))
                            statusMessage = if (checked) {
                                "Experimental AI Sandbox enabled in isolated memory."
                            } else {
                                "Experimental AI Sandbox disabled."
                            }
                        },
                        modifier = Modifier.testTag("experimental_enable_switch")
                    )
                }
            }

            // 2. Provider & Open-Weight Model Selector
            Text(
                text = "Select Experimental Provider:",
                style = MaterialTheme.typography.labelLarge
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                val providers = listOf(
                    ExperimentalConfig.PROVIDER_OLLAMA to "Ollama (Local)",
                    ExperimentalConfig.PROVIDER_OPENAI_COMPATIBLE to "OpenAI-Compatible (llama.cpp)",
                    ExperimentalConfig.PROVIDER_EXTRACTIVE_OFFLINE to "Offline Extractive Baseline"
                )
                for ((id, label) in providers) {
                    FilterChip(
                        selected = selectedProviderId == id,
                        onClick = { selectedProviderId = id },
                        label = { Text(label) },
                        modifier = Modifier.testTag("provider_chip_$id")
                    )
                }
            }

            Text(
                text = "Select Open-Weight Model Candidate:",
                style = MaterialTheme.typography.labelLarge
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                for (model in models) {
                    FilterChip(
                        selected = selectedModelId == model.modelId,
                        onClick = { selectedModelId = model.modelId },
                        label = { Text("${model.ollamaTag} (${model.minRamMb}MB)") },
                        modifier = Modifier.testTag("model_chip_${model.ollamaTag}")
                    )
                }
            }

            // 3. Action Buttons: Health Check, Load Test Corpus, Run Prompt, Run Scientific Benchmark, Purge
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        scope.launch {
                            isRunning = true
                            healthReport = aiManager.checkProvidersHealth()
                            statusMessage = "Checked health of ${healthReport.size} experimental providers."
                            isRunning = false
                        }
                    },
                    enabled = !isRunning,
                    modifier = Modifier.testTag("check_health_button")
                ) {
                    Text("Check Provider Health")
                }

                OutlinedButton(
                    onClick = {
                        try {
                            val corpus = testRunner.buildDefaultScientificCorpus()
                            val chunks = aiManager.indexDocumentForExperiment(
                                userId = "lab_developer",
                                parsedDocument = corpus
                            )
                            statusMessage = "Indexed '${corpus.documentName}' (${corpus.totalPages} pages, ${chunks.size} chunks) into isolated experimental memory."
                        } catch (e: Exception) {
                            statusMessage = "Error: ${e.message}"
                        }
                    },
                    enabled = !isRunning,
                    modifier = Modifier.testTag("index_sample_corpus_button")
                ) {
                    Text("Index Sample Physiology PDF")
                }

                OutlinedButton(
                    onClick = {
                        scope.launch {
                            isRunning = true
                            try {
                                benchmarkSummary = testRunner.runBenchmarkSuite(
                                    userId = "lab_developer",
                                    preferredProviderId = selectedProviderId,
                                    preferredModelId = selectedModelId
                                )
                                statusMessage = "Completed scientific benchmark (${benchmarkSummary?.totalCases} cases)."
                            } catch (e: Exception) {
                                statusMessage = "Benchmark blocked/failed: ${e.message}"
                            } finally {
                                isRunning = false
                            }
                        }
                    },
                    enabled = !isRunning,
                    modifier = Modifier.testTag("run_benchmark_button")
                ) {
                    Text("Run Scientific Evaluation")
                }

                OutlinedButton(
                    onClick = {
                        aiManager.purgeAllExperimentalData()
                        lastResponse = null
                        benchmarkSummary = null
                        statusMessage = "Purged all isolated experimental storage & caches."
                    },
                    enabled = !isRunning,
                    modifier = Modifier.testTag("purge_experimental_data_button")
                ) {
                    Text("Purge Experimental Storage")
                }
            }

            // 4. Test Prompt Input & Submit
            OutlinedTextField(
                value = promptText,
                onValueChange = { promptText = it },
                label = { Text("Experimental Scientific Query") },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("experimental_prompt_input"),
                minLines = 2
            )

            Button(
                onClick = {
                    scope.launch {
                        isRunning = true
                        try {
                            // Ensure sample corpus is indexed for citation testing
                            val existing = aiManager.memory.getDocumentChunks(
                                userId = "lab_developer",
                                documentId = ExperimentalTestRunner.DEFAULT_CORPUS_DOC_ID
                            )
                            if (existing.isEmpty()) {
                                aiManager.indexDocumentForExperiment(
                                    userId = "lab_developer",
                                    parsedDocument = testRunner.buildDefaultScientificCorpus()
                                )
                            }
                            lastResponse = aiManager.ask(
                                userId = "lab_developer",
                                prompt = promptText,
                                documentId = ExperimentalTestRunner.DEFAULT_CORPUS_DOC_ID,
                                preferredProviderId = selectedProviderId,
                                preferredModelId = selectedModelId,
                                languageCode = "en",
                                useCache = false
                            )
                            statusMessage = "Response generated in ${lastResponse?.latencyMs} ms via ${lastResponse?.providerId}."
                        } catch (e: Exception) {
                            statusMessage = "Execution error: ${e.message}"
                        } finally {
                            isRunning = false
                        }
                    }
                },
                enabled = !isRunning && promptText.isNotBlank(),
                modifier = Modifier.testTag("submit_experimental_prompt_button")
            ) {
                Text("Submit to Experimental Engine")
            }

            // Status Banner
            Text(
                text = statusMessage,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary
            )

            // 5. Health Report Display
            if (healthReport.isNotEmpty()) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            text = "Provider Health Report",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        for ((id, h) in healthReport) {
                            Text(
                                text = "• $id [${h.status}] (${h.latencyMs} ms): ${h.message}",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }
            }

            // 6. Response & Verified Citations Display
            lastResponse?.let { resp ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "Experimental Response (${resp.providerId} / ${resp.modelId} • ${resp.latencyMs} ms)",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        if (resp.fallbackUsed) {
                            Text(
                                text = "Fallback Recovery Trail: ${resp.fallbackTrail.joinToString(" -> ")}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.tertiary
                            )
                        }
                        Text(
                            text = resp.text,
                            style = MaterialTheme.typography.bodyMedium
                        )
                        if (resp.citations.isNotEmpty()) {
                            Text(
                                text = "Verified Source-Page Citations (${resp.citations.size}):",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            for (c in resp.citations) {
                                Text(
                                    text = "✓ ${c.documentName} (Page ${c.pageNumber}): \"${c.exactQuote}\" [verified=${c.verifiedInSource}]",
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                        if (resp.validationWarnings.isNotEmpty()) {
                            Text(
                                text = "Validation Warnings: ${resp.validationWarnings.joinToString("; ")}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            }

            // 7. Scientific Evaluation Benchmark Results
            benchmarkSummary?.let { summary ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "Scientific Evaluation Summary (${summary.totalCases} Cases)",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text("• Factual Accuracy: ${(summary.averageFactualAccuracy * 100).toInt()}%")
                        Text("• Scientific Terminology: ${(summary.averageTerminologyCoverage * 100).toInt()}%")
                        Text("• Multi-Step Reasoning: ${(summary.averageMultiStepReasoning * 100).toInt()}%")
                        Text("• Citation Correctness: ${(summary.averageCitationCorrectness * 100).toInt()}%")
                        Text("• Hallucination Rate: ${(summary.averageHallucinationRate * 100).toInt()}%")
                        Text("• Retrieval Precision@K: ${(summary.averageRetrievalPrecision * 100).toInt()}%")
                        Text("• Retrieval Recall@K: ${(summary.averageRetrievalRecall * 100).toInt()}%")
                        Text("• Average Latency: ${summary.averageLatencyMs} ms")
                        Text("• Fallback Recoveries: ${summary.fallbackRecoveryCount}")
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Measured Limitations:",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        for (lim in summary.limitationsReport) {
                            Text("• $lim", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
    }
}
