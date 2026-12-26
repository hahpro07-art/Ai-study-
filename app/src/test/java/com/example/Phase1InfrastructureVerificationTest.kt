package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.work.WorkInfo
import com.example.core.AppCheckDiagnosticStatus
import com.example.data.ai.AiProvider
import com.example.data.ai.GeminiAccessManager
import com.example.data.ai.GeminiAccessStatus
import com.example.data.ai.GeminiModelOption
import com.example.data.ai.ProviderApiKeys
import com.example.data.local.BackgroundTaskEntity
import com.example.data.local.BackgroundTaskStatus
import com.example.data.ai.gateway.GatewayGenerationRequest
import com.example.data.ai.gateway.ScholarAiGateway
import com.example.domain.background.BackgroundRetryDecision
import com.example.domain.background.BackgroundTaskCoordinator
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.atomic.AtomicInteger

/**
 * Phase 1 Backend & AI Infrastructure verification suite:
 * - Automatic keyless Gemini readiness (new user, existing user caching, offline, App Check failure, sign-out reset)
 * - Backend-only WorkManager task coordinator (dedup key determinism, retry classification, stale task reconciliation)
 * - Gemini-only AI catalog and gateway execution plan enforcement
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Phase1InfrastructureVerificationTest {

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    @Test
    fun geminiAccessManager_newUserInitializesReadyWithoutApiKey() = runBlocking {
        val probeCount = AtomicInteger(0)
        val manager = GeminiAccessManager(
            appContext = context,
            isOnlineProvider = { true },
            tokenProbe = {
                probeCount.incrementAndGet()
                true to null
            },
            appCheckReadyProvider = { true },
            staticCheckProvider = { AppCheckDiagnosticStatus.ACTIVE to "active" },
            firebaseInitializer = { true },
            aiClientVerifier = { true }
        )

        val state = manager.ensureInitializedForUser(uid = "new_user_001", isNewUser = true)
        assertEquals(GeminiAccessStatus.READY, state.status)
        assertTrue(state.isReady)
        assertTrue(state.isNewUserSession)
        assertEquals("new_user_001", state.authenticatedUid)
        assertEquals(1, probeCount.get())
    }

    @Test
    fun geminiAccessManager_existingUserCachesReadyAndSkipsRedundantProbe() = runBlocking {
        val probeCount = AtomicInteger(0)
        val manager = GeminiAccessManager(
            appContext = context,
            isOnlineProvider = { true },
            tokenProbe = {
                probeCount.incrementAndGet()
                true to null
            },
            appCheckReadyProvider = { true },
            staticCheckProvider = { AppCheckDiagnosticStatus.ACTIVE to "active" },
            firebaseInitializer = { true },
            aiClientVerifier = { true }
        )

        val first = manager.ensureInitializedForUser(uid = "existing_user_42", isNewUser = false)
        val second = manager.ensureInitializedForUser(uid = "existing_user_42", isNewUser = false)
        assertEquals(GeminiAccessStatus.READY, first.status)
        assertEquals(GeminiAccessStatus.READY, second.status)
        assertEquals("Cached READY session must not re-probe App Check unnecessarily", 1, probeCount.get())

        val differentUser = manager.ensureInitializedForUser(uid = "existing_user_99", isNewUser = false)
        assertEquals("existing_user_99", differentUser.authenticatedUid)
        assertEquals(2, probeCount.get())
    }

    @Test
    fun geminiAccessManager_offlineNeverFakesReady() = runBlocking {
        val manager = GeminiAccessManager(
            appContext = context,
            isOnlineProvider = { false },
            tokenProbe = { true to null },
            appCheckReadyProvider = { true },
            staticCheckProvider = { AppCheckDiagnosticStatus.ACTIVE to "active" },
            firebaseInitializer = { true },
            aiClientVerifier = { true }
        )

        val state = manager.ensureInitializedForUser(uid = "user_offline", isNewUser = false)
        assertEquals(GeminiAccessStatus.UNAVAILABLE_OFFLINE, state.status)
        assertFalse(state.isReady)
    }

    @Test
    fun geminiAccessManager_appCheckFailureNeverFakesReadyAndRedactsDetails() = runBlocking {
        val secret = "AIzaSyShouldNeverLeak123456"
        val manager = GeminiAccessManager(
            appContext = context,
            isOnlineProvider = { true },
            tokenProbe = { false to "App Check token error with key=$secret" },
            appCheckReadyProvider = { true },
            staticCheckProvider = { AppCheckDiagnosticStatus.ACTIVE to "active" },
            firebaseInitializer = { true },
            aiClientVerifier = { true }
        )

        val state = manager.ensureInitializedForUser(uid = "user_bad_attestation", isNewUser = false)
        assertEquals(GeminiAccessStatus.UNAVAILABLE_APP_CHECK, state.status)
        assertFalse(state.isReady)
        assertFalse("Diagnostic detail must redact secrets", state.diagnosticDetail.contains(secret))
    }

    @Test
    fun geminiAccessManager_signOutResetsStateForNextSession() = runBlocking {
        val manager = GeminiAccessManager(
            appContext = context,
            isOnlineProvider = { true },
            tokenProbe = { true to null },
            appCheckReadyProvider = { true },
            staticCheckProvider = { AppCheckDiagnosticStatus.ACTIVE to "active" },
            firebaseInitializer = { true },
            aiClientVerifier = { true }
        )

        assertTrue(manager.ensureInitializedForUser(uid = "u1").isReady)
        manager.onUserSignedOut()
        assertEquals(GeminiAccessStatus.UNINITIALIZED, manager.state.value.status)
        assertFalse(manager.state.value.isReady)
        assertEquals(null, manager.state.value.authenticatedUid)
    }

    @Test
    fun backgroundTaskCoordinator_uniqueWorkKeyIsDeterministicAndIsolated() {
        val k1 = BackgroundTaskCoordinator.buildUniqueWorkKey(
            ownerUserId = "uid_1",
            taskType = "QUIZ_GEN",
            subjectId = "bio",
            documentId = "doc_1",
            scopeKey = "pages_1_5"
        )
        val k2 = BackgroundTaskCoordinator.buildUniqueWorkKey(
            ownerUserId = "uid_1",
            taskType = "QUIZ_GEN",
            subjectId = "bio",
            documentId = "doc_1",
            scopeKey = "pages_1_5"
        )
        val kDifferentScope = BackgroundTaskCoordinator.buildUniqueWorkKey(
            ownerUserId = "uid_1",
            taskType = "QUIZ_GEN",
            subjectId = "bio",
            documentId = "doc_1",
            scopeKey = "pages_6_10"
        )
        val kDifferentUser = BackgroundTaskCoordinator.buildUniqueWorkKey(
            ownerUserId = "uid_2",
            taskType = "QUIZ_GEN",
            subjectId = "bio",
            documentId = "doc_1",
            scopeKey = "pages_1_5"
        )

        assertEquals(k1, k2)
        assertNotEquals(k1, kDifferentScope)
        assertNotEquals(k1, kDifferentUser)
    }

    @Test
    fun backgroundTaskCoordinator_retryClassifierDistinguishesFatalTransientAndMaxRetries() {
        assertEquals(
            BackgroundRetryDecision.RETRY_BACKOFF,
            BackgroundTaskCoordinator.classifyErrorForRetry("HTTP 503 Service Unavailable", retryCount = 0, maxRetries = 3)
        )
        assertEquals(
            BackgroundRetryDecision.RETRY_BACKOFF,
            BackgroundTaskCoordinator.classifyErrorForRetry("SocketTimeoutException timed out", retryCount = 1, maxRetries = 3)
        )
        assertEquals(
            BackgroundRetryDecision.FAIL_TERMINAL,
            BackgroundTaskCoordinator.classifyErrorForRetry("HTTP 401 unauthorized", retryCount = 0, maxRetries = 3)
        )
        assertEquals(
            BackgroundRetryDecision.FAIL_TERMINAL,
            BackgroundTaskCoordinator.classifyErrorForRetry("HTTP 400 invalid_argument", retryCount = 0, maxRetries = 3)
        )
        assertEquals(
            BackgroundRetryDecision.FAIL_TERMINAL,
            BackgroundTaskCoordinator.classifyErrorForRetry("HTTP 503 temporarily unavailable", retryCount = 3, maxRetries = 3)
        )
    }

    @Test
    fun backgroundTaskRetriesAppCheckOnlyOnceAndNeverWhenUnconfigured() {
        assertEquals(BackgroundRetryDecision.RETRY_BACKOFF,
            BackgroundTaskCoordinator.classifyErrorForRetry("HTTP 403 App Check attestation failed", 0, 3))
        assertEquals(BackgroundRetryDecision.FAIL_TERMINAL,
            BackgroundTaskCoordinator.classifyErrorForRetry("HTTP 403 App Check attestation failed", 1, 3))
        assertEquals(BackgroundRetryDecision.FAIL_TERMINAL,
            BackgroundTaskCoordinator.classifyErrorForRetry("Firebase App Check provider is not configured", 0, 3))
    }

    @Test
    fun backgroundTaskCoordinator_reconcilesAliveSucceededAndDeadTasksHonestly() {
        val now = 1_000_000L
        fun task(id: String, key: String, updatedAt: Long = now - 60_000L) = BackgroundTaskEntity(
            taskId = id,
            uniqueWorkKey = key,
            taskType = "DOC_INDEX",
            ownerUserId = "uid_1",
            subjectId = "bio",
            documentId = "doc_1",
            documentName = "bio.pdf",
            titleAr = "فهرسة",
            titleEn = "Indexing",
            status = BackgroundTaskStatus.RUNNING,
            currentStage = "running",
            progressFraction = 0.4f,
            startedAtMillis = now - 120_000L,
            updatedAtMillis = updatedAt
        )

        val alive = task("t_alive", "k_alive")
        val succeeded = task("t_done", "k_done")
        val dead = task("t_dead", "k_dead")
        val brandNew = task("t_new", "k_new", updatedAt = now - 1_000L)

        val updates = BackgroundTaskCoordinator.reconcileStaleTasks(
            activeDbTasks = listOf(alive, succeeded, dead, brandNew),
            workStatesByUniqueKey = mapOf(
                "k_alive" to WorkInfo.State.RUNNING,
                "k_done" to WorkInfo.State.SUCCEEDED,
                "k_dead" to WorkInfo.State.CANCELLED,
                "k_new" to null
            ),
            nowMillis = now
        )

        assertEquals(2, updates.size)
        val doneUpdate = updates.first { it.taskId == "t_done" }
        assertEquals(BackgroundTaskStatus.COMPLETED, doneUpdate.status)
        assertEquals(1f, doneUpdate.progressFraction, 0.001f)

        val deadUpdate = updates.first { it.taskId == "t_dead" }
        assertEquals(BackgroundTaskStatus.FAILED, deadUpdate.status)
        assertTrue(deadUpdate.canResume)
        assertTrue(deadUpdate.canRetry)
    }

    @Test
    fun geminiOnlyArchitecture_catalogAndGatewayExcludeAllOtherProviders() {
        assertEquals(listOf(AiProvider.GEMINI), AiProvider.entries)
        assertTrue(GeminiModelOption.entries.all { it.provider == AiProvider.GEMINI })

        val gateway = ScholarAiGateway()
        val plan = gateway.resolveExecutionPlan(
            GatewayGenerationRequest(
                selectedModel = GeminiModelOption.GEMINI_3_8_FLASH,
                providerKeys = ProviderApiKeys(geminiKey = "AIzaTestKey1234567890"),
                prompt = "Summarize chapter 1"
            )
        )
        assertEquals(listOf(AiProvider.GEMINI), plan.map { it.first })
    }
}
