package com.example.core

import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.BuildConfig
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.appcheck.recaptcha.RecaptchaAppCheckProviderFactory
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

private const val TAG = "AppCheckInit"

private const val DEBUG_TOKEN_EXTRA = "FIREBASE_APPCHECK_DEBUG_TOKEN"
private const val DEBUG_STORE_PREFIX = "com.google.firebase.appcheck.debug.store."
private const val DEBUG_SECRET_KEY = "com.google.firebase.appcheck.debug.DEBUG_SECRET"
private const val RECAPTCHA_SITE_KEY_RES = "recaptcha_site_key"

enum class AppCheckDiagnosticStatus {
    BYPASSED_CUSTOM_KEY,
    ACTIVE,
    UNREGISTERED_DEBUG_TOKEN,
    MISSING_RECAPTCHA,
    ERROR
}

data class AppCheckDiagnosticReport(
    val status: AppCheckDiagnosticStatus,
    val detail: String = ""
)

@Volatile
private var lastIntentHadDebugToken: Boolean = false

@Volatile
private var lastStoredDebugTokenPresent: Boolean = false

@Volatile
private var lastMissingRecaptchaInRelease: Boolean = false

@Volatile
private var appCheckRejectedAtRuntime: Boolean = false

/**
 * Returns true only when Firebase App Check has a valid provider configured (debug token in DEBUG
 * or reCAPTCHA key in RELEASE) and has not already been rejected at runtime.
 * Used to avoid falling back from a user's Direct Gemini API Key to Firebase AI Logic on sideloaded
 * APKs (e.g. Huawei devices), where Firebase SDK would immediately fail with "App Check token is invalid".
 */
fun isFirebaseAppCheckReadyForFallback(): Boolean {
    if (appCheckRejectedAtRuntime) return false
    return if (BuildConfig.DEBUG) {
        lastIntentHadDebugToken || lastStoredDebugTokenPresent
    } else {
        !lastMissingRecaptchaInRelease
    }
}

fun markAppCheckFallbackRejected() {
    appCheckRejectedAtRuntime = true
}

fun configureAppCheck(context: Context, intent: Intent?) {
    try {
        if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(context)
        }

        if (BuildConfig.DEBUG) {
            val debugToken = intent?.getStringExtra(DEBUG_TOKEN_EXTRA)
            lastIntentHadDebugToken = !debugToken.isNullOrEmpty()
            val persistenceKey = FirebaseApp.getInstance().persistenceKey
            val prefs = context.getSharedPreferences(
                "$DEBUG_STORE_PREFIX$persistenceKey",
                Context.MODE_PRIVATE
            )
            if (!debugToken.isNullOrEmpty()) {
                prefs.edit()
                    .putString(DEBUG_SECRET_KEY, debugToken)
                    .commit()
                lastStoredDebugTokenPresent = true
                Log.d(TAG, "App Check debug secret configured successfully.")
            } else {
                lastStoredDebugTokenPresent = !prefs.getString(DEBUG_SECRET_KEY, null).isNullOrBlank()
                Log.w(TAG, "No debug token found in Intent extra.")
            }

            FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                DebugAppCheckProviderFactory.getInstance()
            )
            Log.d(TAG, "DebugAppCheckProviderFactory installed.")
        } else {
            val resId = context.resources.getIdentifier(
                RECAPTCHA_SITE_KEY_RES,
                "string",
                context.packageName
            )
            if (resId != 0) {
                val siteKey = context.getString(resId)
                if (siteKey.isNotBlank()) {
                    lastMissingRecaptchaInRelease = false
                    FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                        RecaptchaAppCheckProviderFactory.getInstance(siteKey)
                    )
                    Log.d(TAG, "RecaptchaAppCheckProviderFactory installed.")
                } else {
                    lastMissingRecaptchaInRelease = true
                    Log.e(TAG, "recaptcha_site_key resource string is blank.")
                }
            } else {
                lastMissingRecaptchaInRelease = true
                Log.e(TAG, "recaptcha_site_key string resource not found in package.")
            }
        }
    } catch (e: Exception) {
        Log.e(TAG, "Failed to initialize Firebase App Check", e)
    }
}

/**
 * Inspects static & runtime App Check readiness so the UI can warn users clearly when
 * running a sideloaded APK without an active App Check debug token or reCAPTCHA key.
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
        if (BuildConfig.DEBUG) {
            val persistenceKey = FirebaseApp.getInstance().persistenceKey
            val prefs = context.getSharedPreferences(
                "$DEBUG_STORE_PREFIX$persistenceKey",
                Context.MODE_PRIVATE
            )
            val storedSecret = prefs.getString(DEBUG_SECRET_KEY, null)
            if (lastIntentHadDebugToken || !storedSecret.isNullOrBlank()) {
                AppCheckDiagnosticReport(
                    status = AppCheckDiagnosticStatus.ACTIVE,
                    detail = if (lastIntentHadDebugToken) "AI Studio debug token active" else "Stored debug secret present"
                )
            } else {
                AppCheckDiagnosticReport(
                    status = AppCheckDiagnosticStatus.UNREGISTERED_DEBUG_TOKEN,
                    detail = "No FIREBASE_APPCHECK_DEBUG_TOKEN extra found (sideloaded APK)"
                )
            }
        } else {
            val resId = context.resources.getIdentifier(
                RECAPTCHA_SITE_KEY_RES,
                "string",
                context.packageName
            )
            val siteKey = if (resId != 0) context.getString(resId) else ""
            if (siteKey.isNotBlank() && !lastMissingRecaptchaInRelease) {
                AppCheckDiagnosticReport(AppCheckDiagnosticStatus.ACTIVE, "reCAPTCHA active")
            } else {
                AppCheckDiagnosticReport(
                    status = AppCheckDiagnosticStatus.MISSING_RECAPTCHA,
                    detail = "Missing recaptcha_site_key"
                )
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
suspend fun checkLiveAppCheckToken(timeoutMs: Long = 5_000L): Pair<Boolean, String?> =
    withTimeoutOrNull(timeoutMs) {
        suspendCancellableCoroutine { cont ->
            try {
                FirebaseAppCheck.getInstance()
                    .getAppCheckToken(false)
                    .addOnSuccessListener { result ->
                        if (cont.isActive) {
                            val valid = result.token.isNotBlank()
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
