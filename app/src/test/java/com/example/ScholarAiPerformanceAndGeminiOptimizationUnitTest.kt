package com.example

import com.example.data.ai.GeminiApiHttpException
import com.example.data.ai.GeminiDirectRestClient
import com.example.domain.ai.InFlightRequestCoordinator
import com.example.domain.pdf.PdfRenderCache
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

/**
 * Pure-JVM unit tests verifying the ScholarAI performance optimization and bug-fix changes:
 * - Gemini Direct REST strict cascade capping, HTTP 400 non-cascading, and guarded unary rescue
 * - InFlightRequestCoordinator job tracking, prefix cancellation on workspace exit, and global cancellation
 * - PdfRenderCache bounded heap budget, discrete zoom quantization buckets, and LRU trimming
 */
class ScholarAiPerformanceAndGeminiOptimizationUnitTest {

    // =========================================================================
    // 1. GEMINI DIRECT REST CASCADE CAP, HTTP STATUS POLICY & UNARY RESCUE
    // =========================================================================

    @Test
    fun geminiCascadeCap_strictlyHonorsRequestedLimitAndNeverForcesTenModels() {
        val tenModels = (1..10).map { "gemini-model-$it" }

        assertEquals(listOf("gemini-model-1"), GeminiDirectRestClient.capCascadeCandidates(tenModels, 1))
        assertEquals(
            listOf("gemini-model-1", "gemini-model-2"),
            GeminiDirectRestClient.capCascadeCandidates(tenModels, 2)
        )
        assertEquals(
            listOf("gemini-model-1", "gemini-model-2", "gemini-model-3"),
            GeminiDirectRestClient.capCascadeCandidates(tenModels, 3)
        )
        // Values <= 0 clamp to 1
        assertEquals(1, GeminiDirectRestClient.capCascadeCandidates(tenModels, 0).size)
        assertEquals(1, GeminiDirectRestClient.capCascadeCandidates(tenModels, -4).size)
        // Values above MAX_ALLOWED_CASCADE_MODELS clamp safely to 5
        assertEquals(
            GeminiDirectRestClient.MAX_ALLOWED_CASCADE_MODELS,
            GeminiDirectRestClient.capCascadeCandidates(tenModels, 12).size
        )
    }

    @Test
    fun geminiFallbackStatus_excludesHttp400AndAuthErrorsWhileAllowingTransientFailures() {
        // Non-fallbackable client/auth errors must fail fast instead of cascading
        assertFalse(GeminiDirectRestClient.isFallbackableHttpStatus(400))
        assertFalse(GeminiDirectRestClient.isFallbackableHttpStatus(401))
        assertFalse(GeminiDirectRestClient.isFallbackableHttpStatus(403))

        // Transient / missing-model statuses are eligible for bounded fallback
        assertTrue(GeminiDirectRestClient.isFallbackableHttpStatus(404))
        assertTrue(GeminiDirectRestClient.isFallbackableHttpStatus(408))
        assertTrue(GeminiDirectRestClient.isFallbackableHttpStatus(429))
        assertTrue(GeminiDirectRestClient.isFallbackableHttpStatus(500))
        assertTrue(GeminiDirectRestClient.isFallbackableHttpStatus(502))
        assertTrue(GeminiDirectRestClient.isFallbackableHttpStatus(503))
        assertTrue(GeminiDirectRestClient.isFallbackableHttpStatus(504))
    }

    @Test
    fun geminiStreamUnaryRescue_skipsOnPartialOutputQuotaAuthOfflineAndCancellation() {
        assertFalse(
            GeminiDirectRestClient.shouldAttemptUnaryRescue(
                lastError = SocketTimeoutException("read timeout"),
                hadPartialOutput = true
            )
        )
        assertFalse(
            GeminiDirectRestClient.shouldAttemptUnaryRescue(
                lastError = GeminiApiHttpException(400, "Bad Request"),
                hadPartialOutput = false
            )
        )
        assertFalse(
            GeminiDirectRestClient.shouldAttemptUnaryRescue(
                lastError = GeminiApiHttpException(401, "Unauthorized"),
                hadPartialOutput = false
            )
        )
        assertFalse(
            GeminiDirectRestClient.shouldAttemptUnaryRescue(
                lastError = GeminiApiHttpException(403, "Forbidden"),
                hadPartialOutput = false
            )
        )
        assertFalse(
            GeminiDirectRestClient.shouldAttemptUnaryRescue(
                lastError = GeminiApiHttpException(429, "Quota exceeded"),
                hadPartialOutput = false
            )
        )
        assertFalse(
            GeminiDirectRestClient.shouldAttemptUnaryRescue(
                lastError = UnknownHostException("offline"),
                hadPartialOutput = false
            )
        )
        assertFalse(
            GeminiDirectRestClient.shouldAttemptUnaryRescue(
                lastError = ConnectException("unreachable"),
                hadPartialOutput = false
            )
        )
        assertFalse(
            GeminiDirectRestClient.shouldAttemptUnaryRescue(
                lastError = CancellationException("user left screen"),
                hadPartialOutput = false
            )
        )
    }

    @Test
    fun geminiStreamUnaryRescue_allowsRetryOnTransientServerOrTimeoutFailures() {
        assertTrue(
            GeminiDirectRestClient.shouldAttemptUnaryRescue(
                lastError = GeminiApiHttpException(503, "Service Unavailable"),
                hadPartialOutput = false
            )
        )
        assertTrue(
            GeminiDirectRestClient.shouldAttemptUnaryRescue(
                lastError = SocketTimeoutException("SSE stream timed out"),
                hadPartialOutput = false
            )
        )
        assertTrue(
            GeminiDirectRestClient.shouldAttemptUnaryRescue(
                lastError = null,
                hadPartialOutput = false
            )
        )
    }

    // =========================================================================
    // 2. IN-FLIGHT REQUEST COORDINATOR JOB TRACKING & WORKSPACE CANCELLATION
    // =========================================================================

    @Test
    fun inFlightCoordinator_trackJobCancelsPreviousJobOnSameKey() = runBlocking {
        val coordinator = InFlightRequestCoordinator()
        val firstJob = launch { delay(10_000L) }
        val secondJob = launch { delay(10_000L) }

        coordinator.trackJob("chat:subA", firstJob)
        assertTrue(firstJob.isActive)

        coordinator.trackJob("chat:subA", secondJob)
        firstJob.join()

        assertTrue(firstJob.isCancelled)
        assertTrue(secondJob.isActive)

        coordinator.cancelKey("chat:subA")
        secondJob.join()
        assertTrue(secondJob.isCancelled)
    }

    @Test
    fun inFlightCoordinator_cancelByPrefixOnlyCancelsMatchingSubjectRequests() = runBlocking {
        val coordinator = InFlightRequestCoordinator()
        val subAChat = launch { delay(10_000L) }
        val subAMode = launch { delay(10_000L) }
        val subBChat = launch { delay(10_000L) }

        coordinator.tryAcquire("mode:subA:SUMMARY")
        coordinator.trackJob("mode:subA:SUMMARY", subAMode)
        coordinator.tryAcquire("chat:subA")
        coordinator.trackJob("chat:subA", subAChat)
        coordinator.tryAcquire("chat:subB")
        coordinator.trackJob("chat:subB", subBChat)

        coordinator.cancelByPrefix("mode:subA:")
        coordinator.cancelByPrefix("chat:subA")
        subAMode.join()
        subAChat.join()

        assertTrue(subAMode.isCancelled)
        assertTrue(subAChat.isCancelled)
        assertFalse(coordinator.isInFlight("mode:subA:SUMMARY"))
        assertFalse(coordinator.isInFlight("chat:subA"))

        // Unrelated subject must remain active
        assertTrue(subBChat.isActive)
        assertTrue(coordinator.isInFlight("chat:subB"))

        coordinator.cancelAll()
        subBChat.join()
        assertTrue(subBChat.isCancelled)
        assertFalse(coordinator.isInFlight("chat:subB"))
    }

    @Test
    fun inFlightCoordinator_runSingleFlightDeduplicatesConcurrentCalls() = runBlocking {
        val coordinator = InFlightRequestCoordinator()
        val gate = CompletableDeferred<Unit>()

        val firstOutcome = CompletableDeferred<InFlightRequestCoordinator.Outcome<String>>()
        val firstJob = launch {
            firstOutcome.complete(
                coordinator.runSingleFlight("mode:sub1:QUIZ") {
                    gate.await()
                    "done"
                }
            )
        }

        // Wait until first call acquires the key
        while (!coordinator.isInFlight("mode:sub1:QUIZ")) {
            delay(5L)
        }

        val duplicateOutcome = coordinator.runSingleFlight("mode:sub1:QUIZ") { "should-not-run" }
        assertTrue(duplicateOutcome is InFlightRequestCoordinator.Outcome.SkippedInFlight)

        gate.complete(Unit)
        firstJob.join()
        val executed = firstOutcome.await()
        assertTrue(executed is InFlightRequestCoordinator.Outcome.Executed)
        assertEquals("done", (executed as InFlightRequestCoordinator.Outcome.Executed).value)
        assertFalse(coordinator.isInFlight("mode:sub1:QUIZ"))
    }

    // =========================================================================
    // 3. PDF RENDER CACHE BUDGET, QUANTIZATION & TRIMMING
    // =========================================================================

    @Test
    fun pdfRenderCache_defaultBudgetIsBoundedAndZoomQuantizesToDiscreteBuckets() {
        val budget = PdfRenderCache.defaultCacheBudgetBytes()
        val minBudget = 24L * 1024L * 1024L
        val maxBudget = 96L * 1024L * 1024L
        assertTrue("Expected budget >= 24MB but got $budget", budget >= minBudget)
        assertTrue("Expected budget <= 96MB but got $budget", budget <= maxBudget)

        val allowedBuckets = setOf(720, 1080, 1440, 2048, 2880, 3600)
        assertTrue(PdfRenderCache.quantizeTargetWidthPx(700, 1.0f) in allowedBuckets)
        assertTrue(PdfRenderCache.quantizeTargetWidthPx(1080, 1.0f) in allowedBuckets)
        assertTrue(PdfRenderCache.quantizeTargetWidthPx(1080, 1.5f) in allowedBuckets)
        assertTrue(PdfRenderCache.quantizeTargetWidthPx(1080, 2.5f) in allowedBuckets)
        assertEquals(3600, PdfRenderCache.quantizeTargetWidthPx(1440, 3.0f))

        val cache = PdfRenderCache(maxMemoryBytes = 24L * 1024L * 1024L)
        assertEquals(24L * 1024L * 1024L, cache.budgetBytes)
        cache.setMemoryBudgetBytes(1024L) // clamps to 8MB floor
        assertEquals(8L * 1024L * 1024L, cache.budgetBytes)
        cache.trimToFraction(0.35f)
        assertEquals(0L, cache.currentUsageBytes())
        assertEquals(0, cache.cachedEntryCount())
    }

    // =========================================================================
    // 4. MULTI-KEY API POOL PARSING & AUTOMATIC COOLDOWN ROTATION
    // =========================================================================

    @Test
    fun geminiApiKeyPool_parsesSeparatorsDeduplicatesAndRotatesAroundRateLimitedKey() {
        GeminiDirectRestClient.clearKeyCooldowns()
        val parsed = GeminiDirectRestClient.parseApiKeys(
            " AIzaKeyOne ,\nAIzaKeyTwo;\r\nAIzaKeyOne ,  AIzaKeyThree  "
        )
        assertEquals(listOf("AIzaKeyOne", "AIzaKeyTwo", "AIzaKeyThree"), parsed)

        val now = 1_760_000_000_000L
        GeminiDirectRestClient.markKeyTemporarilyCoolingDown("AIzaKeyOne", cooldownMs = 60_000L, nowMs = now)
        val rotated = GeminiDirectRestClient.orderKeysForAttempt(parsed, nowMs = now + 5_000L)
        assertEquals(listOf("AIzaKeyTwo", "AIzaKeyThree", "AIzaKeyOne"), rotated)

        // Once cooldown expires, AIzaKeyOne returns to primary position
        val restored = GeminiDirectRestClient.orderKeysForAttempt(parsed, nowMs = now + 65_000L)
        assertEquals(listOf("AIzaKeyOne", "AIzaKeyTwo", "AIzaKeyThree"), restored)

        GeminiDirectRestClient.clearKeyCooldowns()
    }

    // =========================================================================
    // 5. STREAM CONTINUATION GROUNDING, CLOSED-BOLD VALIDATION & STICKY FAILOVER
    // =========================================================================

    @Test
    fun completenessValidator_acceptsClosedBoldTakeawayWhileStillCatchingUnclosedBold() {
        val validClosedBold = """
            ## الخلاصة النهائية
            يعتمد جهد الفعل العصبي على فتح قنوات الصوديوم (Na⁺) ثم قنوات البوتاسيوم (K⁺) بانتظام دقيق.
            **الخلاصة: هذه الآلية تضمن انتقال السيال العصبي بسرعة وثبات [Anatomy.pdf - صفحة 16].**
        """.trimIndent()

        assertEquals(
            null,
            com.example.data.ai.AiCompletenessValidator.detectTruncationReason(
                text = validClosedBold,
                finishReason = "STOP",
                isStream = true
            )
        )
        assertFalse(
            com.example.data.ai.AiCompletenessValidator.isStreamOutputIncomplete(
                text = validClosedBold,
                finishReason = "STOP"
            )
        )

        val unclosedBold = "الآلية الأساسية تعتمد على **"
        assertEquals(
            "UnclosedMarkdown",
            com.example.data.ai.AiCompletenessValidator.detectTruncationReason(
                text = unclosedBold,
                finishReason = "STOP",
                isStream = true
            )
        )
    }

    @Test
    fun seamlessContinuationPrompt_preservesSourceBlocksFromOriginalPrompt() {
        val service = com.example.data.ai.StudyAiService()
        val original = """
            You are an elite University Professor teaching ONLY "Action Potential" from "Anatomy.pdf".
            ${"Long pedagogical instructions filler. ".repeat(40)}

            TOPIC-SCOPED ORIGINAL DOCUMENT BLOCKS (SOURCE OF TRUTH FOR "Action Potential" ONLY):
            [B:p16_1|P16|P|COMPLETED]
            Resting membrane potential is -70 mV maintained by Na+/K+ ATPase pump.
        """.trimIndent()

        val contPrompt = service.buildSeamlessContinuationPrompt(
            alreadyGenerated = "## جهد الفعل\nيبدأ جهد الراحة عند",
            originalPrompt = original
        )

        assertTrue(contPrompt.contains("ORIGINAL TASK & SOURCE GROUNDING"))
        assertTrue(contPrompt.contains("Resting membrane potential is -70 mV"))
        assertTrue(contPrompt.contains("Na+/K+ ATPase pump"))
        assertTrue(contPrompt.contains("TAIL OF ALREADY WRITTEN TEXT:"))
    }

    @Test
    fun stickyWorkingModel_isPromotedDuringFailoverButNeverOverridesHealthyPrimary() {
        com.example.core.AiFallbackPolicy.clearExhaustedModels()
        val now = 1_765_000_000_000L
        val candidates = listOf(
            "gemini-3.5-flash-lite",
            "gemini-3.6-flash",
            "gemini-3.8-flash",
            "gemini-3-flash-preview"
        )

        com.example.core.AiFallbackPolicy.markModelHealthy("gemini-3-flash-preview")

        // When primary is healthy, primary MUST remain #1
        val whenPrimaryHealthy = com.example.core.AiFallbackPolicy.orderByQuotaAvailability(candidates, nowMs = now)
        assertEquals("gemini-3.5-flash-lite", whenPrimaryHealthy.first())

        // When primary is overloaded (HTTP 503), the proven working model is promoted immediately to #1
        com.example.core.AiFallbackPolicy.markModelTemporarilyOverloaded("gemini-3.5-flash-lite", cooldownMs = 45_000L, nowMs = now)
        val whenPrimaryOverloaded = com.example.core.AiFallbackPolicy.orderByQuotaAvailability(candidates, nowMs = now + 2_000L)
        assertEquals("gemini-3-flash-preview", whenPrimaryOverloaded.first())

        com.example.core.AiFallbackPolicy.clearExhaustedModels()
    }

    @Test
    fun externalAiProvidersClient_normalizesFinishReasonsRoutesModelsAndTracksProviderKeys() {
        // Finish reason normalization across OpenAI, DeepSeek, and Anthropic
        assertEquals("STOP", com.example.data.ai.ExternalAiProvidersClient.normalizeFinishReason("stop"))
        assertEquals("STOP", com.example.data.ai.ExternalAiProvidersClient.normalizeFinishReason("end_turn"))
        assertEquals("MAX_TOKENS", com.example.data.ai.ExternalAiProvidersClient.normalizeFinishReason("length"))
        assertEquals("MAX_TOKENS", com.example.data.ai.ExternalAiProvidersClient.normalizeFinishReason("max_tokens"))
        assertEquals("SAFETY", com.example.data.ai.ExternalAiProvidersClient.normalizeFinishReason("content_filter"))

        // Intra-provider candidate ordering
        com.example.core.AiFallbackPolicy.clearExhaustedModels()
        assertEquals(
            listOf("gpt-4o-mini", "gpt-4o"),
            com.example.data.ai.ExternalAiProvidersClient.candidateModelsForProvider(
                com.example.data.ai.AiProvider.OPENAI,
                com.example.data.ai.GeminiModelOption.OPENAI_GPT_4O_MINI
            )
        )
        assertEquals(
            listOf("deepseek-reasoner", "deepseek-chat"),
            com.example.data.ai.ExternalAiProvidersClient.candidateModelsForProvider(
                com.example.data.ai.AiProvider.DEEPSEEK,
                com.example.data.ai.GeminiModelOption.DEEPSEEK_REASONER
            )
        )
        assertEquals(
            listOf("claude-3-5-haiku-20241022", "claude-sonnet-4-20250514"),
            com.example.data.ai.ExternalAiProvidersClient.candidateModelsForProvider(
                com.example.data.ai.AiProvider.ANTHROPIC,
                com.example.data.ai.GeminiModelOption.CLAUDE_3_5_HAIKU
            )
        )

        // DocumentIntelligenceModelConfig routes batch indexing to each provider's fast model
        assertEquals(
            com.example.data.ai.GeminiModelOption.OPENAI_GPT_4O_MINI,
            com.example.data.ai.DocumentIntelligenceModelConfig.batchIndexingModel(com.example.data.ai.GeminiModelOption.OPENAI_GPT_4O)
        )
        assertEquals(
            com.example.data.ai.GeminiModelOption.DEEPSEEK_CHAT,
            com.example.data.ai.DocumentIntelligenceModelConfig.batchIndexingModel(com.example.data.ai.GeminiModelOption.DEEPSEEK_REASONER)
        )
        assertEquals(
            com.example.data.ai.GeminiModelOption.CLAUDE_3_5_HAIKU,
            com.example.data.ai.DocumentIntelligenceModelConfig.batchIndexingModel(com.example.data.ai.GeminiModelOption.CLAUDE_SONNET_4)
        )

        // ProviderApiKeys exclusion & presence checks
        val keys = com.example.data.ai.ProviderApiKeys(
            geminiKey = "AIzaSy-test",
            openAiKey = "sk-proj-test",
            deepSeekKey = "",
            anthropicKey = "sk-ant-test"
        )
        assertTrue(keys.hasAnyKey())
        assertEquals(3, keys.configuredCount())
        assertTrue(keys.hasKeyFor(com.example.data.ai.AiProvider.OPENAI))
        assertFalse(keys.hasKeyFor(com.example.data.ai.AiProvider.DEEPSEEK))
        assertEquals(
            listOf(com.example.data.ai.AiProvider.ANTHROPIC),
            keys.configuredExternalProviders(excluding = com.example.data.ai.AiProvider.OPENAI)
        )
    }

    @Test
    fun multiProviderCascadeAndBackupSecurity_isolateProvidersAndNeverExportAnyProviderApiKey() {
        com.example.core.AiFallbackPolicy.clearExhaustedModels()

        // Each external provider cascades strictly within its own provider models
        val openAiCascade = com.example.core.AiFallbackPolicy.buildCandidateModelIds(
            com.example.data.ai.GeminiModelOption.OPENAI_GPT_4O
        )
        assertEquals(listOf("gpt-4o", "gpt-4o-mini"), openAiCascade)

        val deepSeekCascade = com.example.core.AiFallbackPolicy.buildCandidateModelIds(
            com.example.data.ai.GeminiModelOption.DEEPSEEK_CHAT
        )
        assertEquals(listOf("deepseek-chat", "deepseek-reasoner"), deepSeekCascade)

        val claudeCascade = com.example.core.AiFallbackPolicy.buildCandidateModelIds(
            com.example.data.ai.GeminiModelOption.CLAUDE_SONNET_4
        )
        assertEquals(listOf("claude-sonnet-4-20250514", "claude-3-5-haiku-20241022"), claudeCascade)

        // DeepSeek OCR routes automatically to Gemini Vision (since DeepSeek is text-only)
        val deepSeekOcr = com.example.domain.ai.GeminiThinkingConfigResolver.routeOcrModel(
            userSelected = com.example.data.ai.GeminiModelOption.DEEPSEEK_CHAT,
            isEscalationPass = false
        )
        assertEquals(com.example.data.ai.AiProvider.GEMINI, deepSeekOcr.provider)

        // Backup export MUST exclude all 6 provider API keys, and restore MUST preserve local keys untouched
        val localPrefs = com.example.core.AppPreferences(
            selectedModel = com.example.data.ai.GeminiModelOption.CLAUDE_SONNET_4,
            customGeminiApiKey = "AIzaSy_SECRET_GEMINI",
            groqApiKey = "gsk_SECRET_GROQ",
            openRouterApiKey = "sk-or-v1-SECRET_OPENROUTER",
            openAiApiKey = "sk-proj-SECRET_OPENAI",
            deepSeekApiKey = "sk-SECRET_DEEPSEEK",
            anthropicApiKey = "sk-ant-SECRET_CLAUDE"
        )
        assertEquals(6, localPrefs.providerApiKeys.configuredCount())
        val exported = com.example.core.SafePreferencesBackupCodec.toSafeExportMap(localPrefs)
        val serializedExport = exported.entries.joinToString("\n") { "${it.key}=${it.value}" }
        assertFalse(serializedExport.contains("SECRET_GEMINI"))
        assertFalse(serializedExport.contains("SECRET_GROQ"))
        assertFalse(serializedExport.contains("SECRET_OPENROUTER"))
        assertFalse(serializedExport.contains("SECRET_OPENAI"))
        assertFalse(serializedExport.contains("SECRET_DEEPSEEK"))
        assertFalse(serializedExport.contains("SECRET_CLAUDE"))

        val restored = com.example.core.SafePreferencesBackupCodec.applySafeExportMap(
            current = localPrefs,
            rawMap = exported + mapOf("selected_model" to "llama-3.3-70b-versatile")
        )
        assertEquals(com.example.data.ai.GeminiModelOption.GROQ_LLAMA_3_3_70B, restored.selectedModel)
        assertEquals("AIzaSy_SECRET_GEMINI", restored.customGeminiApiKey)
        assertEquals("gsk_SECRET_GROQ", restored.groqApiKey)
        assertEquals("sk-or-v1-SECRET_OPENROUTER", restored.openRouterApiKey)
        assertEquals("sk-proj-SECRET_OPENAI", restored.openAiApiKey)
        assertEquals("sk-SECRET_DEEPSEEK", restored.deepSeekApiKey)
        assertEquals("sk-ant-SECRET_CLAUDE", restored.anthropicApiKey)
    }

    @Test
    fun groqAndOpenRouterFreeModels_catalogOcrIndexingCascadeAndRescuePriority() {
        com.example.core.AiFallbackPolicy.clearExhaustedModels()

        // All Groq & OpenRouter models MUST be free-tier
        val groqModels = com.example.data.ai.GeminiModelOption.forProvider(com.example.data.ai.AiProvider.GROQ)
        assertEquals(3, groqModels.size)
        assertTrue(groqModels.all { it.billingTier == com.example.data.ai.GeminiBillingTier.FREE_TIER })

        val openRouterModels = com.example.data.ai.GeminiModelOption.forProvider(com.example.data.ai.AiProvider.OPENROUTER)
        assertEquals(4, openRouterModels.size)
        assertTrue(openRouterModels.all { it.billingTier == com.example.data.ai.GeminiBillingTier.FREE_TIER })

        // Defaults & fast models
        assertEquals(
            com.example.data.ai.GeminiModelOption.GROQ_LLAMA_3_3_70B,
            com.example.data.ai.GeminiModelOption.defaultForProvider(com.example.data.ai.AiProvider.GROQ)
        )
        assertEquals(
            com.example.data.ai.GeminiModelOption.GROQ_LLAMA_3_1_8B,
            com.example.data.ai.GeminiModelOption.fastForProvider(com.example.data.ai.AiProvider.GROQ)
        )
        assertEquals(
            com.example.data.ai.GeminiModelOption.OPENROUTER_FREE_AUTO,
            com.example.data.ai.GeminiModelOption.defaultForProvider(com.example.data.ai.AiProvider.OPENROUTER)
        )

        // Strict provider-isolated fallback cascades
        val groqCascade = com.example.core.AiFallbackPolicy.buildCandidateModelIds(
            com.example.data.ai.GeminiModelOption.GROQ_LLAMA_3_3_70B
        )
        assertEquals(
            listOf(
                "llama-3.3-70b-versatile",
                "meta-llama/llama-4-scout-17b-16e-instruct",
                "llama-3.1-8b-instant"
            ),
            groqCascade
        )
        val openRouterCascade = com.example.core.AiFallbackPolicy.buildCandidateModelIds(
            com.example.data.ai.GeminiModelOption.OPENROUTER_FREE_AUTO
        )
        assertEquals(
            listOf(
                "openrouter/free",
                "google/gemma-4-31b-it:free",
                "qwen/qwen3.8-27b:free",
                "nvidia/nemotron-3.5-super-vl:free"
            ),
            openRouterCascade
        )

        // Vision OCR routing: Groq -> Llama 4 Scout Vision; OpenRouter -> Auto Free / Gemma 4 Vision on escalation
        assertEquals(
            com.example.data.ai.GeminiModelOption.GROQ_LLAMA_4_SCOUT,
            com.example.domain.ai.GeminiThinkingConfigResolver.routeOcrModel(
                userSelected = com.example.data.ai.GeminiModelOption.GROQ_LLAMA_3_3_70B,
                isEscalationPass = false
            )
        )
        assertEquals(
            com.example.data.ai.GeminiModelOption.OPENROUTER_FREE_AUTO,
            com.example.domain.ai.GeminiThinkingConfigResolver.routeOcrModel(
                userSelected = com.example.data.ai.GeminiModelOption.OPENROUTER_QWEN_3_8_27B_FREE,
                isEscalationPass = false
            )
        )
        assertEquals(
            com.example.data.ai.GeminiModelOption.OPENROUTER_GEMMA_4_31B_FREE,
            com.example.domain.ai.GeminiThinkingConfigResolver.routeOcrModel(
                userSelected = com.example.data.ai.GeminiModelOption.OPENROUTER_FREE_AUTO,
                isEscalationPass = true
            )
        )

        // Batch indexing routing
        assertEquals(
            com.example.data.ai.GeminiModelOption.GROQ_LLAMA_3_1_8B,
            com.example.data.ai.DocumentIntelligenceModelConfig.batchIndexingModel(
                com.example.data.ai.GeminiModelOption.GROQ_LLAMA_3_3_70B,
                denseBatch = false
            )
        )
        assertEquals(
            com.example.data.ai.GeminiModelOption.GROQ_LLAMA_3_3_70B,
            com.example.data.ai.DocumentIntelligenceModelConfig.batchIndexingModel(
                com.example.data.ai.GeminiModelOption.GROQ_LLAMA_3_1_8B,
                denseBatch = true
            )
        )
        assertEquals(
            com.example.data.ai.GeminiModelOption.OPENROUTER_FREE_AUTO,
            com.example.data.ai.DocumentIntelligenceModelConfig.batchIndexingModel(
                com.example.data.ai.GeminiModelOption.OPENROUTER_GEMMA_4_31B_FREE
            )
        )

        // Cross-provider rescue prioritizes free Groq and OpenRouter ahead of paid external providers
        val rescueKeys = com.example.data.ai.ProviderApiKeys(
            geminiKey = "AIzaSy-test",
            groqKey = "gsk_test",
            openRouterKey = "sk-or-v1-test",
            openAiKey = "sk-proj-test",
            anthropicKey = "sk-ant-test"
        )
        assertEquals(
            listOf(
                com.example.data.ai.AiProvider.GROQ,
                com.example.data.ai.AiProvider.OPENROUTER,
                com.example.data.ai.AiProvider.OPENAI,
                com.example.data.ai.AiProvider.ANTHROPIC
            ),
            rescueKeys.configuredExternalProviders()
        )
    }
}
