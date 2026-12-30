package com.example.data.remote

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import com.example.core.AppLogger
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.GetCredentialProviderConfigurationException
import androidx.credentials.exceptions.GetCredentialUnsupportedException
import androidx.credentials.exceptions.NoCredentialException
import com.example.BuildConfig
import com.example.R
import com.example.core.AppLanguage
import com.example.core.HuaweiDeviceCompat
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.Companion.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
import com.google.android.libraries.identity.googleid.GoogleIdTokenParsingException
import com.google.firebase.Firebase
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.security.MessageDigest

private const val AUTH_TAG = "ScholarAI_Auth"

/**
 * Both Google ID Token credential types emitted by Jetpack Credential Manager + GoogleID 1.1.x:
 * - Standard `GetGoogleIdOption` emits `TYPE_GOOGLE_ID_TOKEN_CREDENTIAL`.
 * - Interactive `GetSignInWithGoogleOption` may emit either `TYPE_GOOGLE_ID_TOKEN_CREDENTIAL`
 *   or `TYPE_GOOGLE_ID_TOKEN_SIWG_CREDENTIAL` depending on Play Services / device version.
 */
const val TYPE_GOOGLE_ID_TOKEN_SIWG_CREDENTIAL_COMPAT =
    "com.google.android.libraries.identity.googleid.TYPE_GOOGLE_ID_TOKEN_SIWG_CREDENTIAL"

enum class AuthTraceStage(val stepNumber: Int, val code: String, val labelEn: String, val labelAr: String) {
    ACCOUNT_SELECTION_INITIATED(1, "1_INITIATED", "Google account selection initiated", "بدء اختيار حساب Google"),
    CREDENTIAL_RETURNED(2, "2_CREDENTIAL_RETURNED", "Google credential returned", "استلام بيانات اعتماد Google"),
    CREDENTIAL_TYPE_IDENTIFIED(3, "3_CREDENTIAL_TYPE_IDENTIFIED", "Credential type identified", "التحقق من نوع بيانات الاعتماد"),
    ID_TOKEN_VALIDATED(4, "4_ID_TOKEN_VALIDATED", "Google ID Token validated", "التحقق من رمز Google ID Token"),
    FIREBASE_CREDENTIAL_CREATED(5, "5_FIREBASE_CREDENTIAL_CREATED", "Firebase Google credential created", "إنشاء بيانات اعتماد Firebase"),
    FIREBASE_SIGNIN_INITIATED(6, "6_FIREBASE_SIGNIN_INITIATED", "Firebase signInWithCredential initiated", "بدء المصادقة مع Firebase"),
    FIREBASE_AUTH_RESULT(7, "7_FIREBASE_AUTH_RESULT", "Firebase auth result received", "نتيجة مصادقة Firebase"),
    FIREBASE_UID_CONFIRMED(8, "8_FIREBASE_UID_CONFIRMED", "Firebase UID confirmed", "تأكيد معرّف مستخدم Firebase"),
    UI_STATE_PROPAGATED(9, "9_UI_STATE_PROPAGATED", "Auth state propagated to UI", "تحديث حالة تسجيل الدخول في الواجهة")
}

enum class AuthFailureReason {
    CANCELLED,
    MISSING_WEB_CLIENT_ID,
    PLAY_SERVICES_UNAVAILABLE,
    NO_GOOGLE_ACCOUNT,
    SHA1_OR_OAUTH_CONFIG_MISMATCH,
    INVALID_ID_TOKEN,
    GOOGLE_PROVIDER_DISABLED,
    APP_CHECK_REJECTED,
    FIREBASE_NETWORK_ERROR,
    USER_DISABLED,
    ACCOUNT_COLLISION,
    EMPTY_FIREBASE_SESSION,
    UNKNOWN
}

data class AuthFailureDiagnostic(
    val reason: AuthFailureReason,
    val stage: String,
    val errorCode: String,
    val userMessageAr: String,
    val userMessageEn: String,
    val technicalHint: String = "",
    val exceptionClass: String = "",
    val traceSummary: String = ""
) {
    fun localizedMessage(language: AppLanguage): String =
        if (language == AppLanguage.AR) userMessageAr else com.example.core.uiLabel(userMessageEn, language)
}

data class InteractiveAuthUiState(
    val isLoading: Boolean = false,
    val currentStage: AuthTraceStage? = null,
    val completedStages: List<AuthTraceStage> = emptyList(),
    val errorMessage: String? = null,
    val diagnostic: AuthFailureDiagnostic? = null
)

data class RuntimeSigningInfo(
    val packageName: String,
    val buildType: String,
    val sha1ColonHex: String,
    val sha256ColonHex: String,
    val hasPlayServicesPackage: Boolean,
    val playServicesStatusCode: Int,
    val hasWebClientId: Boolean
) {
    val isPlayServicesReady: Boolean
        get() = playServicesStatusCode == ConnectionResult.SUCCESS
}

/**
 * Pure-Kotlin helper verifying whether a Credential Manager `CustomCredential.type`
 * represents a Google ID Token credential (standard or Sign-In With Google variant).
 */
fun isSupportedGoogleIdCredentialType(credentialType: String): Boolean {
    return credentialType == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL ||
        credentialType == TYPE_GOOGLE_ID_TOKEN_SIWG_CREDENTIAL_COMPAT
}

/**
 * Pure-Kotlin structural validator for a Google ID Token (JWT format: 3 non-empty segments).
 * Never returns or logs the token content itself.
 */
data class IdTokenValidationResult(
    val isValid: Boolean,
    val segmentCount: Int,
    val length: Int,
    val reason: String
)

fun validateGoogleIdTokenStructure(idToken: String): IdTokenValidationResult {
    val trimmed = idToken.trim()
    if (trimmed.isEmpty()) {
        return IdTokenValidationResult(
            isValid = false,
            segmentCount = 0,
            length = 0,
            reason = "EMPTY_ID_TOKEN"
        )
    }
    val segments = trimmed.split('.')
    val allSegmentsNonBlank = segments.size == 3 && segments.all { it.isNotBlank() }
    return if (allSegmentsNonBlank) {
        IdTokenValidationResult(
            isValid = true,
            segmentCount = segments.size,
            length = trimmed.length,
            reason = "VALID_JWT_STRUCTURE"
        )
    } else {
        IdTokenValidationResult(
            isValid = false,
            segmentCount = segments.size,
            length = trimmed.length,
            reason = "MALFORMED_JWT_SEGMENTS_${segments.size}"
        )
    }
}

/**
 * Strips any accidental JWT / bearer token / secret patterns before storing or displaying
 * safe diagnostic details in logs or UI.
 */
fun sanitizeDiagnosticText(raw: String): String {
    if (raw.isBlank()) return ""
    return raw
        .replace(Regex("eyJ[A-Za-z0-9_\\-]+\\.[A-Za-z0-9_\\-]+\\.[A-Za-z0-9_\\-]+"), "[REDACTED_JWT]")
        .replace(Regex("ya29\\.[A-Za-z0-9_\\-]+"), "[REDACTED_TOKEN]")
        .replace(Regex("AIza[0-9A-Za-z_\\-]{20,}"), "[REDACTED_KEY]")
        .replace(Regex("(?i)(id_token|access_token|refresh_token|bearer)\\s*[:=]\\s*\\S+"), "$1=[REDACTED]")
        .trim()
        .take(220)
}

fun logAuthStage9Propagated(user: FirebaseUser?) {
    val uidPrefix = user?.uid?.take(6)?.ifBlank { "empty" } ?: "null"
    AppLogger.i(
        AUTH_TAG,
        "[Stage 9 OK] ${AuthTraceStage.UI_STATE_PROPAGATED.code}: authenticated=${user != null && user.uid.isNotBlank()}, uid=$uidPrefix..."
    )
}

fun FirebaseAuth.authStateFlow(): Flow<FirebaseUser?> = callbackFlow {
    val listener = FirebaseAuth.AuthStateListener { firebaseAuth ->
        trySend(firebaseAuth.currentUser)
    }
    addAuthStateListener(listener)
    awaitClose { removeAuthStateListener(listener) }
}

private fun resolveDefaultWebClientId(context: Context): String? {
    val resId = context.resources.getIdentifier(
        "default_web_client_id",
        "string",
        context.packageName
    )
    if (resId == 0) return null
    return runCatching { context.getString(resId).trim() }.getOrNull()?.takeIf { it.isNotBlank() }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/**
 * Inspects the running APK's own signing certificate fingerprints and Google Play Services
 * availability at runtime without hardcoding any fingerprints in source code.
 */
fun inspectRuntimeSigningAndGms(context: Context): RuntimeSigningInfo {
    val appContext = context.applicationContext
    val pkg = appContext.packageName
    val buildType = if (BuildConfig.DEBUG) "debug" else "release"
    val hasGmsPkg = HuaweiDeviceCompat.isGooglePlayServicesAvailable(appContext)
    val gmsStatus = runCatching {
        GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(appContext)
    }.getOrDefault(ConnectionResult.SERVICE_MISSING)

    val hasWebClient = resolveDefaultWebClientId(appContext) != null

    var sha1 = ""
    var sha256 = ""
    runCatching {
        val certBytes: ByteArray? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val info = appContext.packageManager.getPackageInfo(
                pkg,
                PackageManager.GET_SIGNING_CERTIFICATES
            )
            val signingInfo = info.signingInfo
            val signatures = when {
                signingInfo == null -> null
                signingInfo.hasMultipleSigners() -> signingInfo.apkContentsSigners
                else -> signingInfo.signingCertificateHistory
            }
            signatures?.firstOrNull()?.toByteArray()
        } else {
            @Suppress("DEPRECATION")
            val info = appContext.packageManager.getPackageInfo(pkg, PackageManager.GET_SIGNATURES)
            @Suppress("DEPRECATION")
            info.signatures?.firstOrNull()?.toByteArray()
        }
        if (certBytes != null) {
            sha1 = digestColonHex(certBytes, "SHA-1")
            sha256 = digestColonHex(certBytes, "SHA-256")
        }
    }

    return RuntimeSigningInfo(
        packageName = pkg,
        buildType = buildType,
        sha1ColonHex = sha1,
        sha256ColonHex = sha256,
        hasPlayServicesPackage = hasGmsPkg,
        playServicesStatusCode = gmsStatus,
        hasWebClientId = hasWebClient
    )
}

internal fun digestColonHex(bytes: ByteArray, algorithm: String): String {
    val digest = MessageDigest.getInstance(algorithm).digest(bytes)
    return digest.joinToString(":") { b -> "%02X".format(b.toInt() and 0xFF) }
}

/**
 * Pure-Kotlin diagnostic classifier for Google Credential Manager and Firebase Auth failures.
 * Never logs or embeds ID tokens, access tokens, or user secrets.
 */
fun classifyAuthFailure(
    stage: String,
    exceptionClassName: String,
    errorType: String,
    errorCode: String,
    rawMessage: String,
    isPlayServicesReady: Boolean,
    isHuaweiOrHonorDevice: Boolean,
    buildType: String,
    runtimeSha1: String = "",
    elapsedMs: Long = -1L,
    traceSummary: String = ""
): AuthFailureDiagnostic {
    val safeRaw = sanitizeDiagnosticText(rawMessage)
    val msgLower = safeRaw.lowercase()
    val typeLower = errorType.lowercase()
    val codeUpper = errorCode.uppercase()
    val shaHint = if (runtimeSha1.isNotBlank()) " [APK $buildType SHA-1: $runtimeSha1]" else " [build=$buildType]"
    val timingHint = if (elapsedMs >= 0L) " (${elapsedMs}ms)" else ""

    // 1. Play Services OAuth / SHA-1 / Developer error often surfaces inside GetCredentialCancellationException or NoCredentialException
    val looksLikeOAuthOrShaMismatch =
        msgLower.contains("reauth") ||
            msgLower.contains("developer_error") ||
            msgLower.contains("developer error") ||
            msgLower.contains("status code: 10") ||
            msgLower.contains("code: 10") ||
            msgLower.contains("12500") ||
            msgLower.contains("12502") ||
            msgLower.contains("16:") ||
            msgLower.contains("[16]") ||
            msgLower.contains("28436") ||
            msgLower.contains("28444") ||
            msgLower.contains("sha-1") ||
            msgLower.contains("sha1") ||
            msgLower.contains("mismatch") ||
            msgLower.contains("blocked") ||
            msgLower.contains("caller not whitelisted") ||
            codeUpper == "ERROR_APP_NOT_AUTHORIZED"

    if (looksLikeOAuthOrShaMismatch) {
        return AuthFailureDiagnostic(
            reason = AuthFailureReason.SHA1_OR_OAUTH_CONFIG_MISMATCH,
            stage = stage,
            errorCode = codeUpper.ifBlank { "OAUTH_SHA_MISMATCH" },
            userMessageAr = "تعذّر التحقق من توقيع التطبيق أو إعدادات Google OAuth ($buildType). تأكد من تسجيل بصمة SHA-1 و SHA-256 لهذه النسخة في Firebase Console ثم أعد المحاولة.",
            userMessageEn = "${com.example.core.uiLabel("Google Play Services rejected app OAuth configuration")} ($buildType ${com.example.core.uiLabel("build). Register this build's SHA-1 & SHA-256 fingerprints in Firebase Console and retry")}.",
            technicalHint = "OAuth/SHA-1 mismatch at $stage$timingHint ($exceptionClassName)$shaHint",
            exceptionClass = exceptionClassName,
            traceSummary = traceSummary
        )
    }

    // 2. Credential Manager cancellation — NEVER return an empty/silent diagnostic!
    // On real Android tablets, post-account-selection SHA-1/OAuth rejections or dialog/window focus losses
    // frequently surface as GetCredentialCancellationException with generic "activity is cancelled by the user".
    if (exceptionClassName.contains("CancellationException") && !looksLikeOAuthOrShaMismatch) {
        return AuthFailureDiagnostic(
            reason = AuthFailureReason.CANCELLED,
            stage = stage,
            errorCode = "CREDENTIAL_CANCELLED",
            userMessageAr = "لم يكتمل تسجيل الدخول عبر Google (تم إغلاق نافذة الاختيار أو رفضتها خدمات Google Play). إذا اخترت حسابك ثم عاد التطبيق إلى هنا مباشرة، فغالباً ما تكون بصمة SHA-1 لنسخة ($buildType) غير مسجلة في Firebase Console أو تم رفض الطلب بعد اختيار الحساب.",
            userMessageEn = "${com.example.core.uiLabel("Google Sign-In did not complete (picker cancelled or rejected by Google Play Services). If you selected an account and returned here immediately, verify that this")} $buildType ${com.example.core.uiLabel("build's SHA-1 fingerprint is registered in Firebase Console")}.",
            technicalHint = "$exceptionClassName at $stage$timingHint (type=${errorType.ifBlank { "CANCELLED" }})$shaHint",
            exceptionClass = exceptionClassName,
            traceSummary = traceSummary
        )
    }

    // 3. Missing Credential Manager / Play Services provider
    val isProviderMissingError =
        exceptionClassName.contains("ProviderConfiguration") ||
            exceptionClassName.contains("Unsupported") ||
            typeLower.contains("providerconfiguration") ||
            typeLower.contains("unsupported") ||
            msgLower.contains("no provider dependencies") ||
            msgLower.contains("no credential manager provider") ||
            (!isPlayServicesReady && stage.contains("credential"))

    if (isProviderMissingError) {
        val deviceHintAr = if (isHuaweiOrHonorDevice && !isPlayServicesReady) {
            "خدمات Google Play لتسجيل الدخول غير متوفرة أو غير مفعّلة على هذا الجهاز. يمكنك مواصلة استخدام التطبيق محلياً بالكامل أو تثبيت/تحديث خدمات Google Play."
        } else {
            "مزوّد تسجيل الدخول من Google Play Services غير جاهز أو يحتاج تحديثاً على هذا الجهاز."
        }
        val deviceHintEn = if (isHuaweiOrHonorDevice && !isPlayServicesReady) {
            "Google Play Services Credential Provider is unavailable on this device. Update/enable Google Play Services or continue in full local mode."
        } else {
            "Google Play Services Credential Provider is unavailable or outdated on this device."
        }
        return AuthFailureDiagnostic(
            reason = AuthFailureReason.PLAY_SERVICES_UNAVAILABLE,
            stage = stage,
            errorCode = errorCode.ifBlank { "GMS_UNAVAILABLE" },
            userMessageAr = deviceHintAr,
            userMessageEn = deviceHintEn,
            technicalHint = "playServicesReady=$isPlayServicesReady, $exceptionClassName, type=$errorType",
            exceptionClass = exceptionClassName,
            traceSummary = traceSummary
        )
    }

    // 4. NoCredentialException — either no Google account on device or OAuth client misconfigured
    if (exceptionClassName.contains("NoCredentialException") || typeLower.contains("nocredential")) {
        return AuthFailureDiagnostic(
            reason = AuthFailureReason.NO_GOOGLE_ACCOUNT,
            stage = stage,
            errorCode = "NO_CREDENTIAL",
            userMessageAr = "لم يتم العثور على حساب Google جاهز على الجهاز. أضف حساب Google في إعدادات الجهاز، وتأكد من مطابقة بصمة SHA-1 لنسخة ($buildType) في Firebase.",
            userMessageEn = "${com.example.core.uiLabel("No eligible Google account found on this device. Add a Google account in device Settings and verify that this")} $buildType ${com.example.core.uiLabel("build's SHA-1 is registered in Firebase")}.",
            technicalHint = "NoCredentialException at $stage$timingHint$shaHint",
            exceptionClass = exceptionClassName,
            traceSummary = traceSummary
        )
    }

    // 5. Invalid Google ID Token
    if (exceptionClassName.contains("GoogleIdTokenParsingException") ||
        exceptionClassName.contains("FirebaseAuthInvalidCredentialsException") ||
        codeUpper == "ERROR_INVALID_CREDENTIAL" ||
        msgLower.contains("invalid id token") ||
        msgLower.contains("audience")
    ) {
        return AuthFailureDiagnostic(
            reason = AuthFailureReason.INVALID_ID_TOKEN,
            stage = stage,
            errorCode = codeUpper.ifBlank { "INVALID_ID_TOKEN" },
            userMessageAr = "تعذّر التحقق من رمز Google ID Token مع Firebase. تأكد أن Web Client ID في google-services.json يطابق مشروع Firebase.",
            userMessageEn = "Firebase could not verify the Google ID Token. Verify that default_web_client_id matches the Firebase project's Web OAuth Client.",
            technicalHint = "ID token exchange rejected at $stage ($exceptionClassName / $codeUpper)",
            exceptionClass = exceptionClassName,
            traceSummary = traceSummary
        )
    }

    // 6. Google Auth Provider disabled in Firebase Console
    if (codeUpper == "ERROR_OPERATION_NOT_ALLOWED" || msgLower.contains("operation is not allowed")) {
        return AuthFailureDiagnostic(
            reason = AuthFailureReason.GOOGLE_PROVIDER_DISABLED,
            stage = stage,
            errorCode = "ERROR_OPERATION_NOT_ALLOWED",
            userMessageAr = "تسجيل الدخول عبر Google غير مفعّل في إعدادات Firebase Authentication لمشروع التطبيق.",
            userMessageEn = "Google Sign-In provider is not enabled in Firebase Authentication console.",
            technicalHint = "Enable Google provider in Firebase Console -> Authentication -> Sign-in method",
            exceptionClass = exceptionClassName,
            traceSummary = traceSummary
        )
    }

    // 7. App Check rejection
    if (msgLower.contains("app check") || msgLower.contains("appcheck") || msgLower.contains("attestation")) {
        return AuthFailureDiagnostic(
            reason = AuthFailureReason.APP_CHECK_REJECTED,
            stage = stage,
            errorCode = codeUpper.ifBlank { "APP_CHECK_REJECTED" },
            userMessageAr = "تم رفض الجلسة بواسطة Firebase App Check. تأكد من تسجيل رمز التصحيح أو إعداد reCAPTCHA للنسخة.",
            userMessageEn = "Authentication blocked by Firebase App Check. Verify debug token registration or Release reCAPTCHA config.",
            technicalHint = "App Check rejected token at $stage ($buildType / $exceptionClassName)",
            exceptionClass = exceptionClassName,
            traceSummary = traceSummary
        )
    }

    // 8. Network error
    if (exceptionClassName.contains("FirebaseNetworkException") ||
        codeUpper == "ERROR_NETWORK_REQUEST_FAILED" ||
        msgLower.contains("network error") ||
        msgLower.contains("unable to resolve host") ||
        msgLower.contains("timeout") ||
        msgLower.contains("unreachable")
    ) {
        return AuthFailureDiagnostic(
            reason = AuthFailureReason.FIREBASE_NETWORK_ERROR,
            stage = stage,
            errorCode = codeUpper.ifBlank { "NETWORK_ERROR" },
            userMessageAr = "تعذّر الاتصال بخوادم Google و Firebase. تحقق من اتصال الإنترنت وأعد المحاولة.",
            userMessageEn = "Network error while contacting Google/Firebase authentication servers. Check internet connectivity and retry.",
            technicalHint = "Network failure at $stage ($exceptionClassName)",
            exceptionClass = exceptionClassName,
            traceSummary = traceSummary
        )
    }

    // 9. User disabled / account collision
    if (codeUpper == "ERROR_USER_DISABLED") {
        return AuthFailureDiagnostic(
            reason = AuthFailureReason.USER_DISABLED,
            stage = stage,
            errorCode = codeUpper,
            userMessageAr = "تم تعطيل هذا الحساب في Firebase Authentication.",
            userMessageEn = "This user account has been disabled in Firebase Authentication.",
            technicalHint = "User disabled ($exceptionClassName)",
            exceptionClass = exceptionClassName,
            traceSummary = traceSummary
        )
    }
    if (exceptionClassName.contains("FirebaseAuthUserCollisionException") ||
        codeUpper == "ERROR_ACCOUNT_EXISTS_WITH_DIFFERENT_CREDENTIAL"
    ) {
        return AuthFailureDiagnostic(
            reason = AuthFailureReason.ACCOUNT_COLLISION,
            stage = stage,
            errorCode = codeUpper.ifBlank { "ACCOUNT_COLLISION" },
            userMessageAr = "هذا البريد الإلكتروني مرتبط بطريقة تسجيل دخول أخرى.",
            userMessageEn = "This email is already associated with a different sign-in credential.",
            technicalHint = "Account collision ($exceptionClassName)",
            exceptionClass = exceptionClassName,
            traceSummary = traceSummary
        )
    }

    // 10. Generic fallback preserving the real error details
    val safeDetail = safeRaw.take(180).ifBlank { exceptionClassName }
    return AuthFailureDiagnostic(
        reason = AuthFailureReason.UNKNOWN,
        stage = stage,
        errorCode = codeUpper.ifBlank { errorType.ifBlank { exceptionClassName } },
        userMessageAr = "فشل تسجيل الدخول بحساب Google ($safeDetail). يرجى المحاولة مرة أخرى.",
        userMessageEn = "${com.example.core.uiLabel("Google Sign-In failed")} ($safeDetail). ${com.example.core.uiLabel("Please try again")}.",
        technicalHint = "Unhandled auth error at $stage: $exceptionClassName$shaHint",
        exceptionClass = exceptionClassName,
        traceSummary = traceSummary
    )
}

/**
 * Silent auto sign-in on startup using Credential Manager `GetGoogleIdOption(filterByAuthorizedAccounts = true)`.
 * Single-option request per Android 16 / API 36 Credential Manager safety requirements.
 */
fun attemptAutoSignIn(
    context: Context,
    credentialManager: CredentialManager,
    onAuthSuccess: (FirebaseUser?) -> Unit,
    onUnauthenticated: () -> Unit,
    scope: CoroutineScope
) {
    runCatching { Firebase.auth.currentUser }.getOrNull()?.let { existingUser ->
        if (existingUser.uid.isNotBlank()) {
            AppLogger.i(AUTH_TAG, "Restored persistent Firebase session for uid=${existingUser.uid.take(6)}...")
            onAuthSuccess(existingUser)
            return
        }
    }
    val clientId = resolveDefaultWebClientId(context)
    if (clientId.isNullOrBlank()) {
        AppLogger.w(AUTH_TAG, "Silent auto sign-in skipped: default_web_client_id unavailable")
        onUnauthenticated()
        return
    }
    val googleIdOption = GetGoogleIdOption.Builder()
        .setFilterByAuthorizedAccounts(true)
        .setServerClientId(clientId)
        .setAutoSelectEnabled(true)
        .build()
    val request = GetCredentialRequest.Builder()
        .addCredentialOption(googleIdOption)
        .build()

    scope.launch {
        try {
            val activity = context.findActivity() ?: run {
                onUnauthenticated()
                return@launch
            }
            val activeCredentialManager = CredentialManager.create(activity)
            val cred = activeCredentialManager.getCredential(activity, request).credential
            if (cred is CustomCredential && isSupportedGoogleIdCredentialType(cred.type)) {
                val googleCredential = GoogleIdTokenCredential.createFrom(cred.data)
                val token = googleCredential.idToken
                val tokenCheck = validateGoogleIdTokenStructure(token)
                if (!tokenCheck.isValid) {
                    AppLogger.w(AUTH_TAG, "Silent sign-in returned invalid Google ID token (${tokenCheck.reason})")
                    onUnauthenticated()
                    return@launch
                }
                val signedInUser = withContext(NonCancellable) {
                    val authResult = Firebase.auth.signInWithCredential(
                        GoogleAuthProvider.getCredential(token, null)
                    ).await()
                    authResult.user ?: Firebase.auth.currentUser
                }
                if (signedInUser != null && signedInUser.uid.isNotBlank()) {
                    AppLogger.i(AUTH_TAG, "Silent Google->Firebase restore succeeded for uid=${signedInUser.uid.take(6)}...")
                    onAuthSuccess(signedInUser)
                } else {
                    AppLogger.w(AUTH_TAG, "Silent Firebase signInWithCredential returned null user")
                    onUnauthenticated()
                }
            } else {
                onUnauthenticated()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLogger.d(AUTH_TAG, "Silent auto sign-in unavailable (${e.javaClass.simpleName})")
            onUnauthenticated()
        }
    }
}

/**
 * Interactive Google Sign-In flow with 9-stage diagnostic tracing and zero silent failures:
 * 1. Account selection initiated (`GetSignInWithGoogleOption`, single option per request;
 *    auto-fallback to single-option `GetGoogleIdOption(filterByAuthorizedAccounts=false)` ONLY if
 *    `NoCredentialException` or `GetCredentialUnsupportedException` occurs).
 * 2. Credential returned from Credential Manager (using host `Activity` context, never Dialog context).
 * 3. Credential type identified (accepts BOTH `TYPE_GOOGLE_ID_TOKEN_CREDENTIAL` and SIWG variant).
 * 4. Google ID Token parsed and structurally validated as non-empty JWT (token is NEVER logged).
 * 5. Firebase `GoogleAuthProvider.getCredential(idToken, null)` created.
 * 6. `Firebase.auth.signInWithCredential(...)` initiated inside `NonCancellable` so UI recomposition
 *    cannot abort Firebase token exchange mid-flight.
 * 7. Firebase auth result received (success or exact `FirebaseAuthException` error code).
 * 8. Non-blank `FirebaseUser.uid` confirmed.
 * 9. Propagated to app UI via `onAuthSuccess(signedInUser)`.
 */
fun onGoogleSignInClicked(
    context: Context,
    credentialManager: CredentialManager? = null,
    onAuthSuccess: (FirebaseUser?) -> Unit,
    onAuthError: (String) -> Unit,
    scope: CoroutineScope,
    onAuthCancelled: () -> Unit = {},
    language: AppLanguage = AppLanguage.AR,
    onDiagnostic: (AuthFailureDiagnostic) -> Unit = {},
    onStageChanged: (AuthTraceStage) -> Unit = {}
) {
    val runtimeInfo = inspectRuntimeSigningAndGms(context)
    val clientId = resolveDefaultWebClientId(context)
    if (clientId.isNullOrBlank()) {
        val diag = AuthFailureDiagnostic(
            reason = AuthFailureReason.MISSING_WEB_CLIENT_ID,
            stage = AuthTraceStage.ACCOUNT_SELECTION_INITIATED.code,
            errorCode = "MISSING_WEB_CLIENT_ID",
            userMessageAr = "إعدادات تسجيل الدخول عبر Google غير مكتملة: default_web_client_id غير موجود في google-services.json.",
            userMessageEn = "Google Sign-In configuration missing: default_web_client_id not found in google-services.json.",
            technicalHint = "Verify oauth_client client_type=3 in app/google-services.json",
            exceptionClass = "MissingConfig",
            traceSummary = "Failed before Stage 1"
        )
        AppLogger.e(AUTH_TAG, "[Stage 1 FAIL] Auth config error: ${diag.technicalHint}")
        onDiagnostic(diag)
        onAuthError(diag.localizedMessage(language))
        return
    }

    val signInOption = GetSignInWithGoogleOption.Builder(serverClientId = clientId).build()
    val primaryRequest = GetCredentialRequest.Builder()
        .addCredentialOption(signInOption)
        .build()

    scope.launch {
        val completed = mutableListOf<AuthTraceStage>()
        var activeStage = AuthTraceStage.ACCOUNT_SELECTION_INITIATED
        val attemptStartMs = SystemClock.elapsedRealtime()

        fun markStage(stage: AuthTraceStage, detail: String = "") {
            activeStage = stage
            if (!completed.contains(stage)) completed.add(stage)
            onStageChanged(stage)
            val suffix = if (detail.isNotBlank()) " — $detail" else ""
            AppLogger.i(AUTH_TAG, "[Stage ${stage.stepNumber} OK] ${stage.code}$suffix")
        }

        fun traceBreadcrumb(): String =
            if (completed.isEmpty()) "none"
            else completed.joinToString(" -> ") { "${it.stepNumber}:${it.code.substringAfter('_')}" }

        try {
            val activity = context.findActivity() ?: run {
                val diag = AuthFailureDiagnostic(
                    reason = AuthFailureReason.UNKNOWN,
                    stage = activeStage.code,
                    errorCode = "NO_HOST_ACTIVITY",
                    userMessageAr = "تعذّر الوصول إلى الشاشة النشطة لبدء تسجيل الدخول.",
                    userMessageEn = "Unable to resolve host Activity for Google Sign-In.",
                    technicalHint = "Context (${context.javaClass.simpleName}) is not backed by an Activity",
                    exceptionClass = "IllegalStateException",
                    traceSummary = traceBreadcrumb()
                )
                AppLogger.e(AUTH_TAG, "[Stage 1 FAIL] Host Activity resolution failed")
                onDiagnostic(diag)
                onAuthError(diag.localizedMessage(language))
                return@launch
            }

            // Always bind CredentialManager to the real host Activity (never an AlertDialog wrapper context!)
            val activeCredentialManager = CredentialManager.create(activity)

            // Stage 1: Google account selection initiated
            markStage(
                AuthTraceStage.ACCOUNT_SELECTION_INITIATED,
                "pkg=${runtimeInfo.packageName}, build=${runtimeInfo.buildType}, gms=${runtimeInfo.playServicesStatusCode}, webClientIdPresent=${runtimeInfo.hasWebClientId}, sha1Present=${runtimeInfo.sha1ColonHex.isNotBlank()}"
            )

            // Stage 2: Request credential via GetSignInWithGoogleOption (1 option per request),
            // with single-option GetGoogleIdOption(filterByAuthorizedAccounts=false) fallback ONLY on NoCredential / Unsupported.
            var optionUsed = "GetSignInWithGoogleOption"
            val credentialResponse = try {
                activeCredentialManager.getCredential(activity, primaryRequest)
            } catch (primaryErr: GetCredentialException) {
                if (primaryErr is NoCredentialException || primaryErr is GetCredentialUnsupportedException) {
                    AppLogger.w(
                        AUTH_TAG,
                        "[Stage 2 RETRY] $optionUsed threw ${primaryErr.javaClass.simpleName}; retrying with single-option GetGoogleIdOption(filterByAuthorizedAccounts=false)"
                    )
                    optionUsed = "GetGoogleIdOption(allAccounts)"
                    val fallbackOption = GetGoogleIdOption.Builder()
                        .setFilterByAuthorizedAccounts(false)
                        .setServerClientId(clientId)
                        .setAutoSelectEnabled(false)
                        .build()
                    val fallbackRequest = GetCredentialRequest.Builder()
                        .addCredentialOption(fallbackOption)
                        .build()
                    activeCredentialManager.getCredential(activity, fallbackRequest)
                } else {
                    throw primaryErr
                }
            }

            val cred = credentialResponse.credential
            val pickerElapsedMs = SystemClock.elapsedRealtime() - attemptStartMs
            markStage(
                AuthTraceStage.CREDENTIAL_RETURNED,
                "option=$optionUsed, elapsed=${pickerElapsedMs}ms, credClass=${cred.javaClass.simpleName}"
            )

            // Stage 3: Identify credential type (supports BOTH standard and SIWG Google ID Token types)
            val isCustom = cred is CustomCredential
            val isSupportedType = isCustom && isSupportedGoogleIdCredentialType(cred.type)
            markStage(
                AuthTraceStage.CREDENTIAL_TYPE_IDENTIFIED,
                "isCustom=$isCustom, type=${cred.type}, supported=$isSupportedType"
            )
            if (!isSupportedType) {
                val diag = AuthFailureDiagnostic(
                    reason = AuthFailureReason.INVALID_ID_TOKEN,
                    stage = AuthTraceStage.CREDENTIAL_TYPE_IDENTIFIED.code,
                    errorCode = "UNEXPECTED_CREDENTIAL_TYPE",
                    userMessageAr = "تم استلام نوع بيانات اعتماد غير متوقع من النظام (${cred.type}).",
                    userMessageEn = "${com.example.core.uiLabel("Unexpected credential type received")}: ${cred.type}",
                    technicalHint = "Expected Google ID Token CustomCredential, got ${cred.javaClass.simpleName}(${cred.type})",
                    exceptionClass = "UnexpectedCredentialType",
                    traceSummary = traceBreadcrumb()
                )
                AppLogger.e(AUTH_TAG, "[Stage 3 FAIL] Unexpected credential type=${cred.type}")
                onDiagnostic(diag)
                onAuthError(diag.localizedMessage(language))
                return@launch
            }

            // Stage 4: Parse & validate Google ID Token (NEVER log token value)
            val googleIdCredential = GoogleIdTokenCredential.createFrom(cred.data)
            val idToken = googleIdCredential.idToken
            val tokenValidation = validateGoogleIdTokenStructure(idToken)
            if (!tokenValidation.isValid) {
                val diag = AuthFailureDiagnostic(
                    reason = AuthFailureReason.INVALID_ID_TOKEN,
                    stage = AuthTraceStage.ID_TOKEN_VALIDATED.code,
                    errorCode = tokenValidation.reason,
                    userMessageAr = "لم يتم استلام رمز Google ID Token صالح (${tokenValidation.reason}).",
                    userMessageEn = "${com.example.core.uiLabel("Google returned an invalid ID Token")} (${tokenValidation.reason}).",
                    technicalHint = "Token validation failed: ${tokenValidation.reason}, segments=${tokenValidation.segmentCount}",
                    exceptionClass = "InvalidIdToken",
                    traceSummary = traceBreadcrumb()
                )
                AppLogger.e(AUTH_TAG, "[Stage 4 FAIL] Google ID token invalid: ${tokenValidation.reason}")
                onDiagnostic(diag)
                onAuthError(diag.localizedMessage(language))
                return@launch
            }
            markStage(
                AuthTraceStage.ID_TOKEN_VALIDATED,
                "valid=true, segments=${tokenValidation.segmentCount}, length=${tokenValidation.length}"
            )

            // Stage 5: Build Firebase GoogleAuthProvider credential
            val firebaseCredential = GoogleAuthProvider.getCredential(idToken, null)
            markStage(AuthTraceStage.FIREBASE_CREDENTIAL_CREATED, "provider=${firebaseCredential.provider}")

            // Stage 6 & 7: Initiate Firebase signInWithCredential inside NonCancellable so dialog/UI
            // recomposition after the Google picker closes CANNOT cancel the Firebase exchange!
            markStage(AuthTraceStage.FIREBASE_SIGNIN_INITIATED, "calling Firebase.auth.signInWithCredential")
            val signedInUser = withContext(NonCancellable) {
                val authResult = Firebase.auth.signInWithCredential(firebaseCredential).await()
                authResult.user ?: Firebase.auth.currentUser
            }
            markStage(
                AuthTraceStage.FIREBASE_AUTH_RESULT,
                "success=true, userPresent=${signedInUser != null}"
            )

            // Stage 8: Confirm non-blank Firebase UID (NEVER treat Google selection as login without Firebase UID!)
            if (signedInUser != null && signedInUser.uid.isNotBlank()) {
                markStage(
                    AuthTraceStage.FIREBASE_UID_CONFIRMED,
                    "uid=${signedInUser.uid.take(6)}..., build=${runtimeInfo.buildType}"
                )
                // Stage 9 is logged by caller once UI state updates, and also marked here
                onStageChanged(AuthTraceStage.UI_STATE_PROPAGATED)
                onAuthSuccess(signedInUser)
            } else {
                val diag = AuthFailureDiagnostic(
                    reason = AuthFailureReason.EMPTY_FIREBASE_SESSION,
                    stage = AuthTraceStage.FIREBASE_UID_CONFIRMED.code,
                    errorCode = "EMPTY_FIREBASE_USER",
                    userMessageAr = "اكتمل التحقق من Google لكن جلسة Firebase لم تُنشأ. يرجى المحاولة مرة أخرى.",
                    userMessageEn = "Google verification completed, but Firebase session was empty. Please retry.",
                    technicalHint = "Firebase.auth.signInWithCredential returned null/empty UID",
                    exceptionClass = "EmptyFirebaseSession",
                    traceSummary = traceBreadcrumb()
                )
                AppLogger.e(AUTH_TAG, "[Stage 8 FAIL] Firebase user session was null/blank")
                onDiagnostic(diag)
                onAuthError(diag.localizedMessage(language))
            }
        } catch (e: GetCredentialCancellationException) {
            val elapsedMs = SystemClock.elapsedRealtime() - attemptStartMs
            val safeRaw = sanitizeDiagnosticText(e.message.orEmpty())
            AppLogger.w(
                AUTH_TAG,
                "[Stage ${activeStage.stepNumber} CANCELLED] GetCredentialCancellationException after ${elapsedMs}ms (type=${e.type}, build=${runtimeInfo.buildType}, msg=$safeRaw)"
            )
            val diag = classifyAuthFailure(
                stage = activeStage.code,
                exceptionClassName = e.javaClass.simpleName,
                errorType = e.type,
                errorCode = "",
                rawMessage = safeRaw,
                isPlayServicesReady = runtimeInfo.isPlayServicesReady,
                isHuaweiOrHonorDevice = HuaweiDeviceCompat.isHuaweiOrHonorDevice(),
                buildType = runtimeInfo.buildType,
                runtimeSha1 = runtimeInfo.sha1ColonHex,
                elapsedMs = elapsedMs,
                traceSummary = traceBreadcrumb()
            )
            // CRITICAL FIX: NEVER silently drop GetCredentialCancellationException!
            // Always surface diagnostic + actionable message so the dialog never silently resets unauthenticated.
            onAuthCancelled()
            onDiagnostic(diag)
            onAuthError(diag.localizedMessage(language))
        } catch (e: NoCredentialException) {
            val elapsedMs = SystemClock.elapsedRealtime() - attemptStartMs
            val diag = classifyAuthFailure(
                stage = activeStage.code,
                exceptionClassName = e.javaClass.simpleName,
                errorType = e.type,
                errorCode = "",
                rawMessage = e.message.orEmpty(),
                isPlayServicesReady = runtimeInfo.isPlayServicesReady,
                isHuaweiOrHonorDevice = HuaweiDeviceCompat.isHuaweiOrHonorDevice(),
                buildType = runtimeInfo.buildType,
                runtimeSha1 = runtimeInfo.sha1ColonHex,
                elapsedMs = elapsedMs,
                traceSummary = traceBreadcrumb()
            )
            AppLogger.e(AUTH_TAG, "[Stage ${activeStage.stepNumber} FAIL] NoCredentialException: ${diag.technicalHint}")
            onDiagnostic(diag)
            onAuthError(diag.localizedMessage(language))
        } catch (e: GetCredentialProviderConfigurationException) {
            val elapsedMs = SystemClock.elapsedRealtime() - attemptStartMs
            val diag = classifyAuthFailure(
                stage = activeStage.code,
                exceptionClassName = e.javaClass.simpleName,
                errorType = e.type,
                errorCode = "PROVIDER_CONFIG",
                rawMessage = e.message.orEmpty(),
                isPlayServicesReady = runtimeInfo.isPlayServicesReady,
                isHuaweiOrHonorDevice = HuaweiDeviceCompat.isHuaweiOrHonorDevice(),
                buildType = runtimeInfo.buildType,
                runtimeSha1 = runtimeInfo.sha1ColonHex,
                elapsedMs = elapsedMs,
                traceSummary = traceBreadcrumb()
            )
            AppLogger.e(AUTH_TAG, "[Stage ${activeStage.stepNumber} FAIL] Provider config error: ${diag.technicalHint}")
            onDiagnostic(diag)
            onAuthError(diag.localizedMessage(language))
        } catch (e: GetCredentialUnsupportedException) {
            val elapsedMs = SystemClock.elapsedRealtime() - attemptStartMs
            val diag = classifyAuthFailure(
                stage = activeStage.code,
                exceptionClassName = e.javaClass.simpleName,
                errorType = e.type,
                errorCode = "UNSUPPORTED",
                rawMessage = e.message.orEmpty(),
                isPlayServicesReady = runtimeInfo.isPlayServicesReady,
                isHuaweiOrHonorDevice = HuaweiDeviceCompat.isHuaweiOrHonorDevice(),
                buildType = runtimeInfo.buildType,
                runtimeSha1 = runtimeInfo.sha1ColonHex,
                elapsedMs = elapsedMs,
                traceSummary = traceBreadcrumb()
            )
            AppLogger.e(AUTH_TAG, "[Stage ${activeStage.stepNumber} FAIL] Credential Manager unsupported: ${diag.technicalHint}")
            onDiagnostic(diag)
            onAuthError(diag.localizedMessage(language))
        } catch (e: GetCredentialException) {
            val elapsedMs = SystemClock.elapsedRealtime() - attemptStartMs
            val diag = classifyAuthFailure(
                stage = activeStage.code,
                exceptionClassName = e.javaClass.simpleName,
                errorType = e.type,
                errorCode = "",
                rawMessage = e.message.orEmpty(),
                isPlayServicesReady = runtimeInfo.isPlayServicesReady,
                isHuaweiOrHonorDevice = HuaweiDeviceCompat.isHuaweiOrHonorDevice(),
                buildType = runtimeInfo.buildType,
                runtimeSha1 = runtimeInfo.sha1ColonHex,
                elapsedMs = elapsedMs,
                traceSummary = traceBreadcrumb()
            )
            AppLogger.e(AUTH_TAG, "[Stage ${activeStage.stepNumber} FAIL] GetCredentialException (type=${e.type}): ${diag.technicalHint}")
            onDiagnostic(diag)
            onAuthError(diag.localizedMessage(language))
        } catch (e: GoogleIdTokenParsingException) {
            val diag = classifyAuthFailure(
                stage = AuthTraceStage.ID_TOKEN_VALIDATED.code,
                exceptionClassName = e.javaClass.simpleName,
                errorType = "GOOGLE_ID_TOKEN_PARSE",
                errorCode = "PARSE_ERROR",
                rawMessage = e.message.orEmpty(),
                isPlayServicesReady = runtimeInfo.isPlayServicesReady,
                isHuaweiOrHonorDevice = HuaweiDeviceCompat.isHuaweiOrHonorDevice(),
                buildType = runtimeInfo.buildType,
                runtimeSha1 = runtimeInfo.sha1ColonHex,
                traceSummary = traceBreadcrumb()
            )
            AppLogger.e(AUTH_TAG, "[Stage 4 FAIL] GoogleIdTokenParsingException")
            onDiagnostic(diag)
            onAuthError(diag.localizedMessage(language))
        } catch (e: FirebaseAuthException) {
            val diag = classifyAuthFailure(
                stage = AuthTraceStage.FIREBASE_AUTH_RESULT.code,
                exceptionClassName = e.javaClass.simpleName,
                errorType = "FIREBASE_AUTH",
                errorCode = e.errorCode,
                rawMessage = e.message.orEmpty(),
                isPlayServicesReady = runtimeInfo.isPlayServicesReady,
                isHuaweiOrHonorDevice = HuaweiDeviceCompat.isHuaweiOrHonorDevice(),
                buildType = runtimeInfo.buildType,
                runtimeSha1 = runtimeInfo.sha1ColonHex,
                traceSummary = traceBreadcrumb()
            )
            AppLogger.e(AUTH_TAG, "[Stage 7 FAIL] FirebaseAuthException (code=${e.errorCode}): ${diag.technicalHint}")
            onDiagnostic(diag)
            onAuthError(diag.localizedMessage(language))
        } catch (e: FirebaseNetworkException) {
            val diag = classifyAuthFailure(
                stage = AuthTraceStage.FIREBASE_AUTH_RESULT.code,
                exceptionClassName = e.javaClass.simpleName,
                errorType = "FIREBASE_NETWORK",
                errorCode = "ERROR_NETWORK_REQUEST_FAILED",
                rawMessage = e.message.orEmpty(),
                isPlayServicesReady = runtimeInfo.isPlayServicesReady,
                isHuaweiOrHonorDevice = HuaweiDeviceCompat.isHuaweiOrHonorDevice(),
                buildType = runtimeInfo.buildType,
                runtimeSha1 = runtimeInfo.sha1ColonHex,
                traceSummary = traceBreadcrumb()
            )
            AppLogger.e(AUTH_TAG, "[Stage 7 FAIL] FirebaseNetworkException")
            onDiagnostic(diag)
            onAuthError(diag.localizedMessage(language))
        } catch (e: CancellationException) {
            AppLogger.w(AUTH_TAG, "[Stage ${activeStage.stepNumber} ABORTED] Coroutine cancelled mid-auth")
            throw e
        } catch (e: Exception) {
            val diag = classifyAuthFailure(
                stage = activeStage.code,
                exceptionClassName = e.javaClass.simpleName,
                errorType = "",
                errorCode = (e as? FirebaseAuthInvalidCredentialsException)?.errorCode
                    ?: (e as? FirebaseAuthUserCollisionException)?.errorCode
                    ?: "",
                rawMessage = e.message.orEmpty(),
                isPlayServicesReady = runtimeInfo.isPlayServicesReady,
                isHuaweiOrHonorDevice = HuaweiDeviceCompat.isHuaweiOrHonorDevice(),
                buildType = runtimeInfo.buildType,
                runtimeSha1 = runtimeInfo.sha1ColonHex,
                traceSummary = traceBreadcrumb()
            )
            AppLogger.e(AUTH_TAG, "[Stage ${activeStage.stepNumber} FAIL] ${e.javaClass.simpleName}: ${diag.technicalHint}")
            onDiagnostic(diag)
            onAuthError(diag.localizedMessage(language))
        }
    }
}

/**
 * Signs out the current Google/Firebase session safely inside [NonCancellable].
 * Clears Credential Manager state and optional in-memory cloud tokens, WITHOUT deleting
 * any local study data on the device.
 */
fun signOutUser(
    credentialManager: CredentialManager,
    scope: CoroutineScope,
    onBeforeFirebaseSignOut: suspend () -> Unit = {},
    onSignOutComplete: () -> Unit = {}
) {
    scope.launch {
        withContext(NonCancellable) {
            try {
                onBeforeFirebaseSignOut()
            } catch (e: Exception) {
                AppLogger.w(AUTH_TAG, "Pre-sign-out hook warning: ${e.javaClass.simpleName}")
            }
            try {
                credentialManager.clearCredentialState(ClearCredentialStateRequest())
            } catch (e: Exception) {
                AppLogger.w(AUTH_TAG, "Failed to clear credential state: ${e.javaClass.simpleName}")
            } finally {
                runCatching { Firebase.auth.signOut() }
                AppLogger.i(AUTH_TAG, "Signed out Firebase user cleanly; local study data preserved.")
                onSignOutComplete()
            }
        }
    }
}
