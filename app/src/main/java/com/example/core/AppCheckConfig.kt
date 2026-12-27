package com.example.core

import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.BuildConfig
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.recaptcha.RecaptchaAppCheckProviderFactory
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.coroutines.resume

private const val TAG = "AppCheckInit"

internal const val DEBUG_TOKEN_EXTRA = "FIREBASE_APPCHECK_DEBUG_TOKEN"
private const val DEBUG_STORE_PREFIX = "com.google.firebase.appcheck.debug.store."
private const val DEBUG_SECRET_KEY = "com.google.firebase.appcheck.debug.DEBUG_SECRET"
private const val HARNESS_PREFS_NAME = "scholarai_appcheck_meta"
private const val HARNESS_TOKEN_VERIFIED_KEY = "debug_token_from_harness"
private const val RECAPTCHA_SITE_KEY_RES = "recaptcha_site_key"
internal const val RECAPTCHA_PLACEHOLDER_KEY = "recaptcha-site-key-pending-publish"

enum class AppCheckDiagnosticStatus {
    BYPASSED_CUSTOM_KEY,
    ACTIVE,
    UNREGISTERED_DEBUG_TOKEN,
    MISSING_RECAPTCHA,
    ERROR
}

enum class AppCheckProviderMode {
    UNCONFIGURED,
    DEBUG_HARNESS,
    RECAPTCHA_ENTERPRISE,
    UNREGISTERED_DEBUG
}

data class AppCheckDiagnosticReport(
    val status: AppCheckDiagnosticStatus,
    val detail: String = ""
)

@Volatile
private var activeProviderMode: AppCheckProviderMode = AppCheckProviderMode.UNCONFIGURED

@Volatile
private var lastIntentHadDebugToken: Boolean = false

@Volatile
private var lastBuildTimeDebugTokenUsed: Boolean = false

@Volatile
private var lastMissingRecaptchaInRelease: Boolean = false

@Volatile
private var appCheckRejectedAtRuntime: Boolean = false

private val appCheckRefreshMutex = Mutex()
private var lastFailedRefreshNanos: Long? = null
private const val REFRESH_COOLDOWN_NANOS = 30_000_000_000L

/**
 * Returns true only when [siteKey] is non-blank and is not an unprovisioned placeholder
 * such as `recaptcha-site-key-pending-publish`.
 */
internal fun isValidRecaptchaSiteKey(siteKey: String?): Boolean {
    val trimmed = siteKey?.trim().orEmpty()
    if (trimmed.isEmpty()) return false
    val lower = trimmed.lowercase()
    return lower != RECAPTCHA_PLACEHOLDER_KEY &&
        !lower.contains("pending-publish") &&
        !lower.startsWith("your_") &&
        !lower.startsWith("placeholder") &&
        !lower.startsWith("<")
}

/**
 * Pure decision resolver determining which App Check provider should be installed:
 * 1) Inside AI Studio Simulator / test harness (`BuildConfig.DEBUG` with an intent-supplied
 *    `FIREBASE_APPCHECK_DEBUG_TOKEN`, a debug-only build-time token injected by CI, or a
 *    previously verified harness token): use `DEBUG_HARNESS`.
 * 2) Outside the simulator on ANY real Android device (both exported Debug APKs AND Release APKs):
 *    use `RECAPTCHA_ENTERPRISE` with the provisioned `recaptcha_site_key` from `firebase_applet_config.xml`
 *    so Firebase AI Logic (Gemini) works out-of-the-box WITHOUT requiring a manual user API key!
 */
internal fun resolveAppCheckProviderDecision(
    isDebugBuild: Boolean,
    intentDebugToken: String?,
    hasVerifiedHarnessStoredToken: Boolean,
    recaptchaSiteKey: String?,
    buildTimeDebugToken: String? = null
): AppCheckProviderMode {
    val hasIntentToken = !intentDebugToken.isNullOrBlank()
    val hasBuildTimeToken = !buildTimeDebugToken.isNullOrBlank()
    val hasRecaptchaKey = isValidRecaptchaSiteKey(recaptchaSiteKey)
    return if (isDebugBuild) {
        when {
            hasIntentToken || hasBuildTimeToken || hasVerifiedHarnessStoredToken -> AppCheckProviderMode.DEBUG_HARNESS
            hasRecaptchaKey -> AppCheckProviderMode.RECAPTCHA_ENTERPRISE
            else -> AppCheckProviderMode.UNREGISTERED_DEBUG
        }
    } else {
        if (hasRecaptchaKey) AppCheckProviderMode.RECAPTCHA_ENTERPRISE else AppCheckProviderMode.UNCONFIGURED
    }
}

/**
 * Returns true when Firebase App Check has a valid provider configured (`DEBUG_HARNESS` in simulator
 * or `RECAPTCHA_ENTERPRISE` on real devices). Actual verification is performed by Firebase.
 * A rejected token is recoverable; it must not permanently disable the configured provider.
 */
fun isFirebaseAppCheckReadyForFallback(): Boolean {
    return activeProviderMode == AppCheckProviderMode.DEBUG_HARNESS ||
        activeProviderMode == AppCheckProviderMode.RECAPTCHA_ENTERPRISE
}

fun markAppCheckFallbackRejected() {
    appCheckRejectedAtRuntime = true
}

internal fun resetAppCheckStateForTesting() {
    activeProviderMode = AppCheckProviderMode.UNCONFIGURED
    lastIntentHadDebugToken = false
    lastBuildTimeDebugTokenUsed = false
    lastMissingRecaptchaInRelease = false
    appCheckRejectedAtRuntime = false
    lastFailedRefreshNanos = null
}

fun hasAppCheckDebugTokenExtra(intent: Intent?): Boolean =
    !intent?.getStringExtra(DEBUG_TOKEN_EXTRA).isNullOrBlank()

private fun resolveRecaptchaSiteKey(context: Context): String {
    val resId = context.resources.getIdentifier(
        RECAPTCHA_SITE_KEY_RES,
        "string",
        context.packageName
    )
    if (resId == 0) return ""
    return runCatching { context.getString(resId).trim() }.getOrDefault("")
}

@Synchronized
fun configureAppCheck(context: Context, intent: Intent?) {
    // Activity and background workers install the provider before Firebase requests.
    // Only a debug-harness Intent may replace an already configured provider.
    if (isFirebaseAppCheckReadyForFallback() &&
        !(BuildConfig.DEBUG && hasAppCheckDebugTokenExtra(intent))) return
    try {
        if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(context)
        }

        val siteKey = resolveRecaptchaSiteKey(context)
        val hasValidSiteKey = isValidRecaptchaSiteKey(siteKey)
        val debugToken = intent?.getStringExtra(DEBUG_TOKEN_EXTRA)?.trim()
        val buildTimeDebugToken = if (BuildConfig.DEBUG) {
            AppCheckDebugProviderInstaller.getBuildTimeDebugToken(context)
        } else {
            null
        }
        lastIntentHadDebugToken = !debugToken.isNullOrEmpty()
        lastBuildTimeDebugTokenUsed = debugToken.isNullOrEmpty() && !buildTimeDebugToken.isNullOrEmpty()

        val persistenceKey = FirebaseApp.getInstance().persistenceKey
        val debugStorePrefs = context.getSharedPreferences(
            "$DEBUG_STORE_PREFIX$persistenceKey",
            Context.MODE_PRIVATE
        )
        val metaPrefs = context.getSharedPreferences(HARNESS_PREFS_NAME, Context.MODE_PRIVATE)
        val storedDebugSecret = debugStorePrefs.getString(DEBUG_SECRET_KEY, null)
        val hasVerifiedHarnessToken = metaPrefs.getBoolean(HARNESS_TOKEN_VERIFIED_KEY, false) &&
            !storedDebugSecret.isNullOrBlank()

        val decision = resolveAppCheckProviderDecision(
            isDebugBuild = BuildConfig.DEBUG,
            intentDebugToken = debugToken,
            hasVerifiedHarnessStoredToken = hasVerifiedHarnessToken,
            recaptchaSiteKey = siteKey,
            buildTimeDebugToken = buildTimeDebugToken
        )

        when (decision) {
            AppCheckProviderMode.DEBUG_HARNESS -> {
                val effectiveToken = debugToken?.takeIf { it.isNotEmpty() } ?: buildTimeDebugToken
                if (!effectiveToken.isNullOrEmpty()) {
                    // CRITICAL: MUST use synchronous commit() before DebugAppCheckProviderFactory reads it
                    debugStorePrefs.edit()
                        .putString(DEBUG_SECRET_KEY, effectiveToken)
                        .commit()
                    if (!debugToken.isNullOrEmpty()) {
                        metaPrefs.edit()
                            .putBoolean(HARNESS_TOKEN_VERIFIED_KEY, true)
                            .commit()
                        Log.d(TAG, "App Check debug secret configured from launch Intent.")
                    } else {
                        Log.d(TAG, "App Check debug secret configured from debug build resource.")
                    }
                }
                if (AppCheckDebugProviderInstaller.install()) {
                    activeProviderMode = AppCheckProviderMode.DEBUG_HARNESS
                    lastMissingRecaptchaInRelease = false
                    appCheckRejectedAtRuntime = false
                    Log.d(TAG, "DebugAppCheckProviderFactory installed (debug token mode).")
                } else {
                    activeProviderMode = AppCheckProviderMode.UNCONFIGURED
                    lastMissingRecaptchaInRelease = true
                    Log.e(TAG, "Debug App Check provider is unavailable in release builds.")
                }
            }

            AppCheckProviderMode.RECAPTCHA_ENTERPRISE -> {
                // Clean up any stale random unregistered UUID written by older debug builds on real devices
                if (BuildConfig.DEBUG && !hasVerifiedHarnessToken && !storedDebugSecret.isNullOrBlank()) {
                    debugStorePrefs.edit().remove(DEBUG_SECRET_KEY).commit()
                }
                FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                    RecaptchaAppCheckProviderFactory.getInstance(siteKey)
                )
                activeProviderMode = AppCheckProviderMode.RECAPTCHA_ENTERPRISE
                lastMissingRecaptchaInRelease = false
                appCheckRejectedAtRuntime = false
                Log.d(TAG, "RecaptchaAppCheckProviderFactory installed (device attestation active).")
            }

            AppCheckProviderMode.UNREGISTERED_DEBUG -> {
                if (AppCheckDebugProviderInstaller.install()) {
                    activeProviderMode = AppCheckProviderMode.UNREGISTERED_DEBUG
                    Log.w(TAG, "No debug token or valid recaptcha_site_key found; installed fallback DebugAppCheckProviderFactory.")
                } else {
                    activeProviderMode = AppCheckProviderMode.UNCONFIGURED
                    lastMissingRecaptchaInRelease = true
                    Log.e(TAG, "No valid recaptcha_site_key found in release build.")
                }
            }

            AppCheckProviderMode.UNCONFIGURED -> {
                activeProviderMode = AppCheckProviderMode.UNCONFIGURED
                lastMissingRecaptchaInRelease = true
                if (siteKey.isNotBlank() && !hasValidSiteKey) {
                    Log.e(TAG, "recaptcha_site_key is still a placeholder value; reCAPTCHA Enterprise cannot start.")
                } else {
                    Log.e(TAG, "recaptcha_site_key string resource not found or blank in package.")
                }
            }
        }
    } catch (e: Exception) {
        if (!isFirebaseAppCheckReadyForFallback()) {
            activeProviderMode = AppCheckProviderMode.UNCONFIGURED
        }
        Log.e(TAG, "Failed to initialize Firebase App Check", e)
    }
}

/**
 * Inspects static & runtime App Check readiness so the UI accurately displays whether
 * Firebase AI Logic is ready via simulator/build Debug token or real-device reCAPTCHA Enterprise.
 */
fun inspectAppCheckState(context: Context, hasCustomApiKey: Boolean): AppCheckDiagnosticReport {
    if (hasCustomApiKey) {
        return AppCheckDiagnosticReport(
            status = AppCheckDiagnosticStatus.BYPASSED_CUSTOM_KEY,
            detail = "Direct Gemini API Key active"
        )
    }
    return runCatching {
        if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(context)
        }
        val siteKey = resolveRecaptchaSiteKey(context)
        val hasValidSiteKey = isValidRecaptchaSiteKey(siteKey)
        when (activeProviderMode) {
            AppCheckProviderMode.DEBUG_HARNESS -> AppCheckDiagnosticReport(
                status = AppCheckDiagnosticStatus.ACTIVE,
                detail = when {
                    lastIntentHadDebugToken -> "AI Studio debug token active"
                    lastBuildTimeDebugTokenUsed -> "Debug build token active"
                    else -> "Verified debug token active"
                }
            )
            AppCheckProviderMode.RECAPTCHA_ENTERPRISE -> AppCheckDiagnosticReport(
                status = AppCheckDiagnosticStatus.ACTIVE,
                detail = "reCAPTCHA Enterprise active"
            )
            AppCheckProviderMode.UNREGISTERED_DEBUG -> AppCheckDiagnosticReport(
                status = AppCheckDiagnosticStatus.UNREGISTERED_DEBUG_TOKEN,
                detail = if (siteKey.isNotBlank() && !hasValidSiteKey) {
                    "Placeholder recaptcha_site_key and missing debug token"
                } else {
                    "Missing debug token and recaptcha_site_key"
                }
            )
            AppCheckProviderMode.UNCONFIGURED -> {
                if (hasValidSiteKey && !lastMissingRecaptchaInRelease) {
                    AppCheckDiagnosticReport(AppCheckDiagnosticStatus.ACTIVE, "reCAPTCHA Enterprise ready")
                } else {
                    AppCheckDiagnosticReport(
                        status = AppCheckDiagnosticStatus.MISSING_RECAPTCHA,
                        detail = if (siteKey.isNotBlank() && !hasValidSiteKey) {
                            "Placeholder recaptcha_site_key (not provisioned)"
                        } else {
                            "Missing recaptcha_site_key"
                        }
                    )
                }
            }
        }
    }.getOrElse { err ->
        AppCheckDiagnosticReport(
            status = AppCheckDiagnosticStatus.ERROR,
            detail = err.localizedMessage ?: "App Check inspection error"
        )
    }
}

/**
 * Performs an optional non-blocking probe against FirebaseAppCheck.getAppCheckToken(false)
 * to confirm whether Firebase returns a genuine attestation token or fails/times out.
 */
suspend fun checkLiveAppCheckToken(timeoutMs: Long = 30_000L): Pair<Boolean, String?> =
    appCheckRefreshMutex.withLock {
        val refreshingRejected = appCheckRejectedAtRuntime
        val failedAt = lastFailedRefreshNanos
        if (refreshingRejected && failedAt != null &&
            System.nanoTime() - failedAt < REFRESH_COOLDOWN_NANOS) {
            return@withLock false to "App Check temporarily unavailable; retry after verification cooldown"
        }
        val result = requestAppCheckToken(timeoutMs, refreshingRejected)
        if (result.first) {
            appCheckRejectedAtRuntime = false
            lastFailedRefreshNanos = null
        } else if (refreshingRejected) {
            lastFailedRefreshNanos = System.nanoTime()
        }
        result
    }

/** The Firebase SDK attaches its real token to each call. After a rejection, recover once
 * with a fresh token before starting another expensive AI task, without bypassing App Check. */
suspend fun prepareFirebaseAppCheckForRequest() {
    check(isFirebaseAppCheckReadyForFallback()) { "Firebase App Check provider is not configured" }
    if (appCheckRejectedAtRuntime) {
        val (ok, reason) = checkLiveAppCheckToken()
        check(ok) { "Firebase App Check verification failed: ${reason.orEmpty()}" }
    }
}

/** Recover only explicit attestation failures before any response is delivered.
 * Concurrent OCR pages share one refresh. Never replay a stream, quota or permission error. */
private val recoveryMutex = Mutex()
private var lastRecovery: Long? = null

internal suspend fun <T> withAppCheckRecovery(
    refresh: suspend () -> Boolean = {
        recoveryMutex.withLock {
            val previous = lastRecovery
            if (previous != null && System.nanoTime() - previous < REFRESH_COOLDOWN_NANOS) {
                !appCheckRejectedAtRuntime
            } else {
                markAppCheckFallbackRejected()
                val verified = checkLiveAppCheckToken().first
                lastRecovery = System.nanoTime()
                verified
            }
        }
    },
    request: suspend () -> T
): T {
    try {
        return request()
    } catch (failure: Exception) {
        if (failure is kotlinx.coroutines.CancellationException ||
            !StudyErrorFormatter.isAppCheckError(failure) || !refresh()) throw failure
    }
    return request()
}

private suspend fun requestAppCheckToken(timeoutMs: Long, forceRefresh: Boolean): Pair<Boolean, String?> =
    withTimeoutOrNull(timeoutMs) {
        suspendCancellableCoroutine { cont ->
            try {
                FirebaseAppCheck.getInstance()
                    .getAppCheckToken(forceRefresh)
                    .addOnSuccessListener { result ->
                        if (cont.isActive) {
                            val valid = result.token.isNotBlank() && result.expireTimeMillis > System.currentTimeMillis()
                            cont.resume(valid to if (valid) null else "Empty App Check token")
                        }
                    }
                    .addOnFailureListener { err ->
                        if (cont.isActive) {
                            cont.resume(false to (err.localizedMessage ?: err.javaClass.simpleName))
                        }
                    }
            } catch (e: Exception) {
                if (cont.isActive) {
                    cont.resume(false to (e.localizedMessage ?: e.javaClass.simpleName))
                }
            }
        }
    } ?: (false to "App Check token check timed out")
