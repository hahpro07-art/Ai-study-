package com.example.data.ai

import android.content.Context
import android.util.Log
import com.example.core.AppCheckDiagnosticStatus
import com.example.core.checkLiveAppCheckToken
import com.example.core.inspectAppCheckState
import com.example.core.isFirebaseAppCheckReadyForFallback
import com.example.core.markAppCheckFallbackRejected
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.ai.ai
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

private const val ACCESS_TAG = "GeminiAccessManager"

enum class GeminiAccessStatus {
    UNINITIALIZED,
    INITIALIZING,
    READY,
    UNAVAILABLE_OFFLINE,
    UNAVAILABLE_APP_CHECK,
    FAILED_INIT
}

data class GeminiAccessState(
    val status: GeminiAccessStatus = GeminiAccessStatus.UNINITIALIZED,
    val authenticatedUid: String? = null,
    val isNewUserSession: Boolean = false,
    val diagnosticDetail: String = "",
    val lastUpdatedMillis: Long = 0L
) {
    val isReady: Boolean get() = status == GeminiAccessStatus.READY
}

/**
 * Coordinates automatic, keyless Gemini access through Firebase AI Logic + App Check
 * whenever a user signs in (new or existing account) or resumes an authenticated session.
 *
 * Security invariants:
 * - Never fabricates, derives, or stores client-side Gemini API keys from a Google account.
 * - Never fakes READY status if App Check attestation or Firebase initialization fails.
 * - Logs only non-sensitive status codes/messages (never tokens or secrets).
 */
class GeminiAccessManager(
    private val appContext: Context,
    private val isOnlineProvider: () -> Boolean,
    private val tokenProbe: suspend () -> Pair<Boolean, String?> = { checkLiveAppCheckToken() },
    private val appCheckReadyProvider: () -> Boolean = { isFirebaseAppCheckReadyForFallback() },
    private val staticCheckProvider: (Context) -> Pair<AppCheckDiagnosticStatus, String> = { ctx ->
        val report = inspectAppCheckState(ctx, hasCustomApiKey = false)
        report.status to report.detail
    },
    private val firebaseInitializer: (Context) -> Boolean = { ctx ->
        if (FirebaseApp.getApps(ctx).isEmpty()) {
            FirebaseApp.initializeApp(ctx) != null
        } else {
            true
        }
    },
    private val aiClientVerifier: () -> Boolean = {
        runCatching {
            Firebase.ai.generativeModel(modelName = GeminiModelOption.GEMINI_3_8_FLASH.modelId)
            true
        }.getOrDefault(false)
    }
) {
    private val initMutex = Mutex()
    private val _state = MutableStateFlow(GeminiAccessState())
    val state: StateFlow<GeminiAccessState> = _state.asStateFlow()

    /**
     * Automatically prepares Firebase AI Logic access for [uid] (new or existing Google user).
     * Safe to invoke repeatedly; skips redundant token probes when already READY for the same [uid]
     * unless [forceRefresh] is true.
     */
    suspend fun ensureInitializedForUser(
        uid: String?,
        isNewUser: Boolean = false,
        forceRefresh: Boolean = false
    ): GeminiAccessState = withContext(Dispatchers.IO) {
        initMutex.withLock {
            val normalizedUid = uid?.trim()?.takeIf { it.isNotEmpty() }
            val current = _state.value
            if (!forceRefresh &&
                current.status == GeminiAccessStatus.READY &&
                current.authenticatedUid == normalizedUid
            ) {
                return@withLock current
            }

            _state.value = GeminiAccessState(
                status = GeminiAccessStatus.INITIALIZING,
                authenticatedUid = normalizedUid,
                isNewUserSession = isNewUser,
                diagnosticDetail = "Initializing Firebase AI Logic",
                lastUpdatedMillis = System.currentTimeMillis()
            )

            val result = try {
                val firebaseOk = runCatching { firebaseInitializer(appContext) }.getOrDefault(false)
                if (!firebaseOk) {
                    buildState(
                        status = GeminiAccessStatus.FAILED_INIT,
                        uid = normalizedUid,
                        isNewUser = isNewUser,
                        detail = "FirebaseApp initialization unavailable"
                    )
                } else {
                    val (staticStatus, staticDetail) = staticCheckProvider(appContext)
                    if (staticStatus != AppCheckDiagnosticStatus.ACTIVE || !appCheckReadyProvider()) {
                        buildState(
                            status = GeminiAccessStatus.UNAVAILABLE_APP_CHECK,
                            uid = normalizedUid,
                            isNewUser = isNewUser,
                            detail = "App Check provider not ready ($staticStatus: $staticDetail)"
                        )
                    } else if (!isOnlineProvider()) {
                        buildState(
                            status = GeminiAccessStatus.UNAVAILABLE_OFFLINE,
                            uid = normalizedUid,
                            isNewUser = isNewUser,
                            detail = "Device offline; will verify automatically when connected"
                        )
                    } else {
                        val (tokenOk, tokenErr) = tokenProbe()
                        if (!tokenOk) {
                            val errLower = tokenErr.orEmpty().lowercase()
                            if (errLower.contains("403") ||
                                errLower.contains("attestation") ||
                                errLower.contains("invalid") ||
                                errLower.contains("unregistered")
                            ) {
                                runCatching { markAppCheckFallbackRejected() }
                            }
                            buildState(
                                status = GeminiAccessStatus.UNAVAILABLE_APP_CHECK,
                                uid = normalizedUid,
                                isNewUser = isNewUser,
                                detail = "App Check verification failed: ${AiSecretRedactor.redact(tokenErr.orEmpty())}"
                            )
                        } else if (!aiClientVerifier()) {
                            buildState(
                                status = GeminiAccessStatus.FAILED_INIT,
                                uid = normalizedUid,
                                isNewUser = isNewUser,
                                detail = "Firebase AI Logic client initialization failed"
                            )
                        } else {
                            buildState(
                                status = GeminiAccessStatus.READY,
                                uid = normalizedUid,
                                isNewUser = isNewUser,
                                detail = "Firebase AI Logic ready"
                            )
                        }
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Throwable) {
                buildState(
                    status = GeminiAccessStatus.FAILED_INIT,
                    uid = normalizedUid,
                    isNewUser = isNewUser,
                    detail = AiSecretRedactor.redact(e.localizedMessage ?: e::class.java.simpleName)
                )
            }

            if (result.status == GeminiAccessStatus.READY) {
                Log.d(
                    ACCESS_TAG,
                    "Gemini access ready (authenticated=${normalizedUid != null}, newUser=$isNewUser)"
                )
            } else {
                Log.w(
                    ACCESS_TAG,
                    "Gemini access not ready (${result.status}): ${result.diagnosticDetail}"
                )
            }
            _state.value = result
            result
        }
    }

    /**
     * Resets session-bound readiness state when the user signs out so the next account
     * goes through a fresh verification pass without carrying stale account state.
     */
    fun onUserSignedOut() {
        _state.value = GeminiAccessState(
            status = GeminiAccessStatus.UNINITIALIZED,
            authenticatedUid = null,
            isNewUserSession = false,
            diagnosticDetail = "Signed out",
            lastUpdatedMillis = System.currentTimeMillis()
        )
    }

    private fun buildState(
        status: GeminiAccessStatus,
        uid: String?,
        isNewUser: Boolean,
        detail: String
    ): GeminiAccessState = GeminiAccessState(
        status = status,
        authenticatedUid = uid,
        isNewUserSession = isNewUser,
        diagnosticDetail = detail.take(200),
        lastUpdatedMillis = System.currentTimeMillis()
    )

    companion object {
        @Volatile
        private var instance: GeminiAccessManager? = null

        fun getInstance(context: Context, isOnlineProvider: () -> Boolean): GeminiAccessManager {
            return instance ?: synchronized(this) {
                instance ?: GeminiAccessManager(
                    appContext = context.applicationContext,
                    isOnlineProvider = isOnlineProvider
                ).also { instance = it }
            }
        }
    }
}
