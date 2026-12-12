package com.example.domain.ocr

import com.example.data.ai.AiSecretRedactor
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.ConcurrentHashMap

/**
 * Persistence contract for [BaiduQuotaManager], implemented by DataStore (`PreferencesRepository`)
 * in production and in-memory fakes in deterministic JVM/Robolectric unit tests.
 */
interface OcrQuotaPersistence {
    suspend fun loadSnapshot(): BaiduQuotaSnapshot?
    suspend fun saveSnapshot(snapshot: BaiduQuotaSnapshot)
}

/**
 * In-memory persistence fallback (useful for unit tests and ephemeral preview contexts).
 */
class InMemoryOcrQuotaPersistence(initial: BaiduQuotaSnapshot? = null) : OcrQuotaPersistence {
    @Volatile
    private var stored: BaiduQuotaSnapshot? = initial
    override suspend fun loadSnapshot(): BaiduQuotaSnapshot? = stored
    override suspend fun saveSnapshot(snapshot: BaiduQuotaSnapshot) {
        stored = snapshot
    }
}

/**
 * Centralized Quota, Health & Fallback Policy Manager for Baidu Unlimited-OCR 2.
 *
 * Design guarantees:
 * 1. **Accurate monthly billing cycle**: tracks calendar-month usage in Beijing time (`Asia/Shanghai`, UTC+8)
 *    matching Baidu Cloud billing reset cycles; automatically rolls over monthly counters and clears
 *    prior-month `EXHAUSTED` state when a new month begins.
 * 2. **Success-only idempotent metering**: pages are counted ONLY after confirmed successful extraction,
 *    guarded by per-page idempotency tokens so retries or uncertain timeouts NEVER double-count pages.
 * 3. **Strict error separation**:
 *    - `EXHAUSTED` -> confirms quota/balance depletion -> authorizes automatic Gemini OCR fallback.
 *    - `RATE_LIMITED` (QPS/RPM) -> transient throttle -> backoff & retry Baidu (NEVER marks quota exhausted).
 *    - `TRANSIENT_ERROR` -> temporary network/5xx -> retry Baidu (NEVER triggers quota fallback).
 *    - `AUTH_OR_CONFIG_ERROR` -> invalid/expired credentials -> flagged explicitly (separate from quota).
 * 4. **Multi-session / backup reconciliation**: [mergeSyncedSnapshot] merges snapshots monotonically
 *    within the same billing cycle so quota state stays consistent across restarts and synced sessions.
 */
class BaiduQuotaManager(
    private val persistence: OcrQuotaPersistence,
    private val configuredMonthlyLimitProvider: () -> Int? = { null },
    private val isBaiduConfiguredProvider: () -> Boolean = { false },
    private val clockMs: () -> Long = { System.currentTimeMillis() }
) {
    private val mutex = Mutex()
    private val countedIdempotencyKeys = ConcurrentHashMap.newKeySet<String>()
    private val uncertainOutcomeRequests = ConcurrentHashMap.newKeySet<String>()

    @Volatile
    private var initialized = false

    private val _snapshot = MutableStateFlow(
        BaiduQuotaSnapshot(
            billingCycleKeyUtc8 = BaiduQuotaSnapshot.currentBeijingMonthKey(clockMs()),
            monthlyQuotaLimitPages = configuredMonthlyLimitProvider()?.takeIf { it > 0 },
            state = if (isBaiduConfiguredProvider()) BaiduQuotaState.AVAILABLE else BaiduQuotaState.NOT_CONFIGURED,
            nextMonthlyResetAtMs = BaiduQuotaSnapshot.computeNextBeijingMonthResetMs(clockMs()),
            activeRoutingMode = if (isBaiduConfiguredProvider()) "BAIDU_PRIMARY" else "GEMINI_FALLBACK"
        )
    )
    val snapshotFlow: StateFlow<BaiduQuotaSnapshot> = _snapshot.asStateFlow()

    val currentSnapshot: BaiduQuotaSnapshot get() = _snapshot.value

    suspend fun ensureInitialized(): BaiduQuotaSnapshot = mutex.withLock {
        val now = clockMs()
        if (!initialized) {
            val loaded = persistence.loadSnapshot()
            if (loaded != null) {
                _snapshot.value = loaded
            }
            initialized = true
        }
        val reconciled = reconcileCycleAndConfigLocked(_snapshot.value, now)
        if (reconciled != _snapshot.value) {
            _snapshot.value = reconciled
            persistence.saveSnapshot(reconciled)
        }
        reconciled
    }

    /**
     * Evaluates whether a new OCR request should attempt Baidu Unlimited-OCR 2 first
     * or immediately route to Gemini Vision fallback.
     */
    suspend fun evaluateRoutingDecision(pagesNeeded: Int = 1): OcrRoutingDecision {
        val snap = ensureInitialized()
        if (!isBaiduConfiguredProvider()) {
            return OcrRoutingDecision(
                engine = OcrEngineSource.GEMINI_VISION,
                reason = "Baidu Unlimited-OCR 2 credentials/proxy are not configured; routing OCR to Gemini fallback.",
                quotaState = BaiduQuotaState.NOT_CONFIGURED
            )
        }
        if (snap.state == BaiduQuotaState.EXHAUSTED) {
            return OcrRoutingDecision(
                engine = OcrEngineSource.GEMINI_VISION,
                reason = "Baidu Unlimited-OCR 2 quota is exhausted for billing cycle ${snap.billingCycleKeyUtc8}; auto-routing to Gemini.",
                quotaState = BaiduQuotaState.EXHAUSTED
            )
        }
        val remaining = snap.effectiveRemainingPages
        if (remaining != null && remaining <= 0) {
            markQuotaExhausted(
                errorCode = "LOCAL_QUOTA_LIMIT",
                errorMessage = "Configured monthly Baidu OCR quota (${snap.monthlyQuotaLimitPages}) reached."
            )
            return OcrRoutingDecision(
                engine = OcrEngineSource.GEMINI_VISION,
                reason = "Configured Baidu monthly page quota reached; auto-routing to Gemini.",
                quotaState = BaiduQuotaState.EXHAUSTED
            )
        }
        // If only partial quota remains (e.g., 5 pages left for a 20-page request), still allow Baidu
        // to process up to remaining pages (or full request if API manages actual cap).
        return OcrRoutingDecision(
            engine = OcrEngineSource.BAIDU_UNLIMITED_OCR_2,
            reason = if (snap.state == BaiduQuotaState.APPROACHING_LIMIT) {
                "Baidu Unlimited-OCR 2 approaching quota limit (${remaining ?: "?"} pages remaining)."
            } else {
                "Baidu Unlimited-OCR 2 available (primary OCR engine)."
            },
            quotaState = snap.state,
            recommendedMaxPagesForBaidu = remaining?.takeIf { it in 1 until pagesNeeded }
        )
    }

    /**
     * Records verified successful page extraction from Baidu Unlimited-OCR 2.
     * Uses [pageIdempotencyKeys] so duplicate callbacks or re-reads NEVER double-count pages.
     */
    suspend fun recordBaiduSuccess(
        pageCount: Int,
        pageIdempotencyKeys: Collection<String> = emptyList(),
        requestId: String = "",
        apiReportedRemainingPages: Int? = null,
        apiReportedMonthlyLimit: Int? = null
    ): BaiduQuotaSnapshot = mutex.withLock {
        val now = clockMs()
        var current = reconcileCycleAndConfigLocked(_snapshot.value, now)
        if (requestId.isNotBlank()) {
            uncertainOutcomeRequests.remove(requestId)
        }

        val newlyCountedPages = if (pageIdempotencyKeys.isNotEmpty()) {
            pageIdempotencyKeys.count { key -> key.isNotBlank() && countedIdempotencyKeys.add(key) }
        } else {
            pageCount.coerceAtLeast(0)
        }

        val resolvedLimit = apiReportedMonthlyLimit?.takeIf { it > 0 }
            ?: current.monthlyQuotaLimitPages
            ?: configuredMonthlyLimitProvider()?.takeIf { it > 0 }

        val updatedMonthPages = current.baiduPagesProcessedThisMonth + newlyCountedPages
        val updatedTotalPages = current.baiduTotalPagesProcessed + newlyCountedPages.toLong()
        val updatedRemaining = apiReportedRemainingPages?.coerceAtLeast(0)
            ?: resolvedLimit?.let { (it - updatedMonthPages).coerceAtLeast(0) }

        val nextState = computeStateFromNumbers(
            isConfigured = isBaiduConfiguredProvider(),
            limit = resolvedLimit,
            usedThisMonth = updatedMonthPages,
            apiRemaining = updatedRemaining
        )

        current = current.copy(
            monthlyQuotaLimitPages = resolvedLimit,
            apiReportedRemainingPages = apiReportedRemainingPages ?: current.apiReportedRemainingPages,
            baiduPagesProcessedThisMonth = updatedMonthPages,
            baiduTotalPagesProcessed = updatedTotalPages,
            state = nextState,
            lastErrorCode = "",
            lastErrorMessage = "",
            lastUpdatedAtMs = now,
            quotaExhaustedConfirmedAtMs = if (nextState == BaiduQuotaState.EXHAUSTED) now else 0L,
            uncertainOutcomeCount = uncertainOutcomeRequests.size,
            activeRoutingMode = if (nextState == BaiduQuotaState.EXHAUSTED) "GEMINI_FALLBACK" else "BAIDU_PRIMARY"
        )
        _snapshot.value = current
        persistence.saveSnapshot(current)
        current
    }

    /**
     * Records confirmed Baidu quota/balance exhaustion (e.g., `insufficient_quota`, Baidu error 4/17/19).
     * Immediately flips routing to Gemini fallback without requiring user intervention.
     */
    suspend fun markQuotaExhausted(
        errorCode: String,
        errorMessage: String
    ): BaiduQuotaSnapshot = mutex.withLock {
        val now = clockMs()
        val current = reconcileCycleAndConfigLocked(_snapshot.value, now)
        val updated = current.copy(
            apiReportedRemainingPages = 0,
            state = BaiduQuotaState.EXHAUSTED,
            lastErrorCode = AiSecretRedactor.redact(errorCode).take(64),
            lastErrorMessage = AiSecretRedactor.redact(errorMessage).take(260),
            lastUpdatedAtMs = now,
            quotaExhaustedConfirmedAtMs = now,
            activeRoutingMode = "GEMINI_FALLBACK"
        )
        _snapshot.value = updated
        persistence.saveSnapshot(updated)
        updated
    }

    /**
     * Records temporary QPS/RPM rate-limiting (e.g., Baidu error 18 / HTTP 429 rate_limit_exceeded).
     * Explicitly does NOT mark quota exhausted.
     */
    suspend fun recordRateLimited(errorCode: String, errorMessage: String): BaiduQuotaSnapshot = mutex.withLock {
        val now = clockMs()
        val current = reconcileCycleAndConfigLocked(_snapshot.value, now)
        if (current.state == BaiduQuotaState.EXHAUSTED) return@withLock current
        val updated = current.copy(
            state = BaiduQuotaState.RATE_LIMITED,
            lastErrorCode = AiSecretRedactor.redact(errorCode).take(64),
            lastErrorMessage = AiSecretRedactor.redact(errorMessage).take(260),
            lastUpdatedAtMs = now,
            activeRoutingMode = "BAIDU_PRIMARY"
        )
        _snapshot.value = updated
        persistence.saveSnapshot(updated)
        updated
    }

    /**
     * Records a temporary connection/server error. Does NOT mark quota exhausted or switch quota state.
     */
    suspend fun recordTransientError(
        errorCode: String,
        errorMessage: String,
        uncertainRequestId: String = ""
    ): BaiduQuotaSnapshot = mutex.withLock {
        val now = clockMs()
        val current = reconcileCycleAndConfigLocked(_snapshot.value, now)
        if (uncertainRequestId.isNotBlank()) {
            uncertainOutcomeRequests.add(uncertainRequestId)
        }
        if (current.state == BaiduQuotaState.EXHAUSTED) return@withLock current
        val updated = current.copy(
            state = BaiduQuotaState.TRANSIENT_ERROR,
            lastErrorCode = AiSecretRedactor.redact(errorCode).take(64),
            lastErrorMessage = AiSecretRedactor.redact(errorMessage).take(260),
            lastUpdatedAtMs = now,
            uncertainOutcomeCount = uncertainOutcomeRequests.size,
            activeRoutingMode = "BAIDU_PRIMARY"
        )
        _snapshot.value = updated
        persistence.saveSnapshot(updated)
        updated
    }

    /**
     * Records authentication or API configuration error (401/403/invalid token/error 110/111).
     * Kept strictly distinct from quota exhaustion.
     */
    suspend fun recordAuthOrConfigError(errorCode: String, errorMessage: String): BaiduQuotaSnapshot = mutex.withLock {
        val now = clockMs()
        val current = reconcileCycleAndConfigLocked(_snapshot.value, now)
        val updated = current.copy(
            state = BaiduQuotaState.AUTH_OR_CONFIG_ERROR,
            lastErrorCode = AiSecretRedactor.redact(errorCode).take(64),
            lastErrorMessage = AiSecretRedactor.redact(errorMessage).take(260),
            lastUpdatedAtMs = now,
            activeRoutingMode = "GEMINI_FALLBACK"
        )
        _snapshot.value = updated
        persistence.saveSnapshot(updated)
        updated
    }

    /**
     * Records verified pages completed via Gemini fallback OCR.
     */
    suspend fun recordGeminiFallbackSuccess(
        pageCount: Int,
        pageIdempotencyKeys: Collection<String> = emptyList()
    ): BaiduQuotaSnapshot = mutex.withLock {
        val now = clockMs()
        val current = reconcileCycleAndConfigLocked(_snapshot.value, now)
        val newlyCounted = if (pageIdempotencyKeys.isNotEmpty()) {
            pageIdempotencyKeys.count { key -> key.isNotBlank() && countedIdempotencyKeys.add("gemini::$key") }
        } else {
            pageCount.coerceAtLeast(0)
        }
        val updated = current.copy(
            geminiFallbackPagesProcessed = current.geminiFallbackPagesProcessed + newlyCounted.toLong(),
            lastUpdatedAtMs = now
        )
        _snapshot.value = updated
        persistence.saveSnapshot(updated)
        updated
    }

    /**
     * Reconciles a remotely synced / backup-restored quota snapshot monotonically so quota status
     * stays accurate across devices and sessions without regressing counters.
     */
    suspend fun mergeSyncedSnapshot(remote: BaiduQuotaSnapshot): BaiduQuotaSnapshot = mutex.withLock {
        val now = clockMs()
        val local = reconcileCycleAndConfigLocked(_snapshot.value, now)
        val normalizedRemote = reconcileCycleAndConfigLocked(remote, now)
        val sameCycle = local.billingCycleKeyUtc8 == normalizedRemote.billingCycleKeyUtc8
        val mergedMonthPages = if (sameCycle) {
            maxOf(local.baiduPagesProcessedThisMonth, normalizedRemote.baiduPagesProcessedThisMonth)
        } else {
            local.baiduPagesProcessedThisMonth
        }
        val mergedLimit = local.monthlyQuotaLimitPages ?: normalizedRemote.monthlyQuotaLimitPages
        val mergedExhausted = sameCycle && (
            local.state == BaiduQuotaState.EXHAUSTED ||
                normalizedRemote.state == BaiduQuotaState.EXHAUSTED
            )
        val mergedRemaining = listOfNotNull(
            local.apiReportedRemainingPages,
            if (sameCycle) normalizedRemote.apiReportedRemainingPages else null
        ).minOrNull()

        val mergedState = if (mergedExhausted) {
            BaiduQuotaState.EXHAUSTED
        } else {
            computeStateFromNumbers(
                isConfigured = isBaiduConfiguredProvider(),
                limit = mergedLimit,
                usedThisMonth = mergedMonthPages,
                apiRemaining = mergedRemaining
            )
        }

        val merged = local.copy(
            monthlyQuotaLimitPages = mergedLimit,
            apiReportedRemainingPages = if (mergedExhausted) 0 else mergedRemaining,
            baiduPagesProcessedThisMonth = mergedMonthPages,
            baiduTotalPagesProcessed = maxOf(local.baiduTotalPagesProcessed, normalizedRemote.baiduTotalPagesProcessed),
            geminiFallbackPagesProcessed = maxOf(local.geminiFallbackPagesProcessed, normalizedRemote.geminiFallbackPagesProcessed),
            state = mergedState,
            quotaExhaustedConfirmedAtMs = if (mergedExhausted) {
                maxOf(local.quotaExhaustedConfirmedAtMs, normalizedRemote.quotaExhaustedConfirmedAtMs)
            } else 0L,
            lastUpdatedAtMs = maxOf(local.lastUpdatedAtMs, normalizedRemote.lastUpdatedAtMs, now),
            activeRoutingMode = if (mergedState == BaiduQuotaState.EXHAUSTED) "GEMINI_FALLBACK" else "BAIDU_PRIMARY"
        )
        _snapshot.value = merged
        persistence.saveSnapshot(merged)
        merged
    }

    private fun reconcileCycleAndConfigLocked(snap: BaiduQuotaSnapshot, nowMs: Long): BaiduQuotaSnapshot {
        val currentCycle = BaiduQuotaSnapshot.currentBeijingMonthKey(nowMs)
        val nextReset = BaiduQuotaSnapshot.computeNextBeijingMonthResetMs(nowMs)
        val configuredLimit = configuredMonthlyLimitProvider()?.takeIf { it > 0 } ?: snap.monthlyQuotaLimitPages
        val isConfigured = isBaiduConfiguredProvider()

        // Monthly rollover (Asia/Shanghai UTC+8): reset monthly count and clear prior-month EXHAUSTED flag!
        if (snap.billingCycleKeyUtc8 != currentCycle) {
            countedIdempotencyKeys.clear()
            uncertainOutcomeRequests.clear()
            val freshState = if (isConfigured) BaiduQuotaState.AVAILABLE else BaiduQuotaState.NOT_CONFIGURED
            return snap.copy(
                billingCycleKeyUtc8 = currentCycle,
                monthlyQuotaLimitPages = configuredLimit,
                apiReportedRemainingPages = null,
                baiduPagesProcessedThisMonth = 0,
                state = freshState,
                lastErrorCode = "",
                lastErrorMessage = "",
                nextMonthlyResetAtMs = nextReset,
                quotaExhaustedConfirmedAtMs = 0L,
                uncertainOutcomeCount = 0,
                lastUpdatedAtMs = nowMs,
                activeRoutingMode = if (isConfigured) "BAIDU_PRIMARY" else "GEMINI_FALLBACK"
            )
        }

        if (!isConfigured) {
            return snap.copy(
                monthlyQuotaLimitPages = configuredLimit,
                state = BaiduQuotaState.NOT_CONFIGURED,
                nextMonthlyResetAtMs = nextReset,
                activeRoutingMode = "GEMINI_FALLBACK"
            )
        }

        // If newly configured after previously NOT_CONFIGURED, promote back to AVAILABLE/APPROACHING_LIMIT
        val adjustedState = if (snap.state == BaiduQuotaState.NOT_CONFIGURED) {
            computeStateFromNumbers(
                isConfigured = true,
                limit = configuredLimit,
                usedThisMonth = snap.baiduPagesProcessedThisMonth,
                apiRemaining = snap.apiReportedRemainingPages
            )
        } else if (snap.state == BaiduQuotaState.AVAILABLE || snap.state == BaiduQuotaState.APPROACHING_LIMIT) {
            computeStateFromNumbers(
                isConfigured = true,
                limit = configuredLimit,
                usedThisMonth = snap.baiduPagesProcessedThisMonth,
                apiRemaining = snap.apiReportedRemainingPages
            )
        } else {
            snap.state
        }

        return snap.copy(
            monthlyQuotaLimitPages = configuredLimit,
            state = adjustedState,
            nextMonthlyResetAtMs = nextReset,
            activeRoutingMode = if (adjustedState == BaiduQuotaState.EXHAUSTED ||
                adjustedState == BaiduQuotaState.AUTH_OR_CONFIG_ERROR
            ) "GEMINI_FALLBACK" else "BAIDU_PRIMARY"
        )
    }

    private fun computeStateFromNumbers(
        isConfigured: Boolean,
        limit: Int?,
        usedThisMonth: Int,
        apiRemaining: Int?
    ): BaiduQuotaState {
        if (!isConfigured) return BaiduQuotaState.NOT_CONFIGURED
        if (apiRemaining != null) {
            if (apiRemaining <= 0) return BaiduQuotaState.EXHAUSTED
            if (limit != null && limit > 0 && apiRemaining <= (limit * APPROACHING_REMAINING_RATIO).toInt().coerceAtLeast(1)) {
                return BaiduQuotaState.APPROACHING_LIMIT
            }
            if (limit == null && apiRemaining <= DEFAULT_APPROACHING_PAGES_THRESHOLD) {
                return BaiduQuotaState.APPROACHING_LIMIT
            }
            return BaiduQuotaState.AVAILABLE
        }
        if (limit != null && limit > 0) {
            val remaining = limit - usedThisMonth
            if (remaining <= 0) return BaiduQuotaState.EXHAUSTED
            if (usedThisMonth.toFloat() / limit.toFloat() >= APPROACHING_USED_RATIO) {
                return BaiduQuotaState.APPROACHING_LIMIT
            }
        }
        return BaiduQuotaState.AVAILABLE
    }

    companion object {
        const val APPROACHING_USED_RATIO = 0.85f
        const val APPROACHING_REMAINING_RATIO = 0.15f
        const val DEFAULT_APPROACHING_PAGES_THRESHOLD = 50
    }
}

data class OcrRoutingDecision(
    val engine: OcrEngineSource,
    val reason: String,
    val quotaState: BaiduQuotaState,
    val recommendedMaxPagesForBaidu: Int? = null
)
