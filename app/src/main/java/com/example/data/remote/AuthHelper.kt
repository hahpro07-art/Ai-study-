package com.example.data.remote

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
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
    val technicalHint: String = ""
) {
    fun localizedMessage(language: AppLanguage): String =
        if (language == AppLanguage.AR) userMessageAr else userMessageEn
}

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

fun FirebaseAuth.authStateFlow(): Flow<FirebaseUser?> = callbackFlow {
    val listener = FirebaseAuth.AuthStateListener { firebaseAuth ->
        trySend(firebaseAuth.currentUser)
    }
    addAuthStateListener(listener)
    awaitClose { removeAuthStateListener(listener) }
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

    val hasWebClient = runCatching {
        appContext.getString(R.string.default_web_client_id).isNotBlank()
    }.getOrDefault(false)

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
    runtimeSha1: String = ""
): AuthFailureDiagnostic {
    val msgLower = rawMessage.lowercase()
    val typeLower = errorType.lowercase()
    val codeUpper = errorCode.uppercase()
    val shaHint = if (runtimeSha1.isNotBlank()) " [APK $buildType SHA-1: $runtimeSha1]" else " [build=$buildType]"

    // 1. Play Services OAuth / SHA-1 / Developer error often surfaces inside GetCredentialCancellationException or NoCredentialException
    val looksLikeOAuthOrShaMismatch =
        msgLower.contains("reauth") ||
            msgLower.contains("developer_error") ||
            msgLower.contains("developer error") ||
            msgLower.contains("status code: 10") ||
            msgLower.contains("code: 10") ||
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
            userMessageEn = "Google Play Services rejected app OAuth configuration ($buildType build). Register this build's SHA-1 & SHA-256 fingerprints in Firebase Console and retry.",
            technicalHint = "OAuth/SHA-1 mismatch at $stage$shaHint"
        )
    }

    // 2. Pure user dismissal / cancellation
    if (exceptionClassName.contains("CancellationException") && !looksLikeOAuthOrShaMismatch) {
        return AuthFailureDiagnostic(
            reason = AuthFailureReason.CANCELLED,
            stage = stage,
            errorCode = "USER_CANCELLED",
            userMessageAr = "تم إلغاء تسجيل الدخول بحساب Google.",
            userMessageEn = "Google Sign-In was cancelled.",
            technicalHint = "User dismissed Credential Manager sheet at $stage"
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
            (!isPlayServicesReady && stage == "credential_manager")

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
            technicalHint = "playServicesReady=$isPlayServicesReady, type=$errorType"
        )
    }

    // 4. NoCredentialException — either no Google account on device or OAuth client misconfigured
    if (exceptionClassName.contains("NoCredentialException") || typeLower.contains("nocredential")) {
        return AuthFailureDiagnostic(
            reason = AuthFailureReason.NO_GOOGLE_ACCOUNT,
            stage = stage,
            errorCode = "NO_CREDENTIAL",
            userMessageAr = "لم يتم العثور على حساب Google جاهز على الجهاز. أضف حساب Google في إعدادات الجهاز، وتأكد من مطابقة بصمة SHA-1 لنسخة ($buildType) في Firebase.",
            userMessageEn = "No eligible Google account found on this device. Add a Google account in device Settings and verify that this $buildType build's SHA-1 is registered in Firebase.",
            technicalHint = "NoCredentialException at $stage$shaHint"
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
            technicalHint = "ID token exchange rejected at $stage ($codeUpper)"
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
            technicalHint = "Enable Google provider in Firebase Console -> Authentication -> Sign-in method"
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
            technicalHint = "App Check rejected token at $stage ($buildType)"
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
            technicalHint = "Network failure at $stage"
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
            technicalHint = "User disabled"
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
            technicalHint = "Account collision"
        )
    }

    // 10. Generic fallback preserving the real error details
    val safeDetail = rawMessage.take(180).ifBlank { exceptionClassName }
    return AuthFailureDiagnostic(
        reason = AuthFailureReason.UNKNOWN,
        stage = stage,
        errorCode = codeUpper.ifBlank { errorType.ifBlank { exceptionClassName } },
        userMessageAr = "فشل تسجيل الدخول بحساب Google ($safeDetail). يرجى المحاولة مرة أخرى.",
        userMessageEn = "Google Sign-In failed ($safeDetail). Please try again.",
        technicalHint = "Unhandled auth error at $stage: $exceptionClassName$shaHint"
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
    Firebase.auth.currentUser?.let { existingUser ->
        if (existingUser.uid.isNotBlank()) {
            Log.i(AUTH_TAG, "Restored persistent Firebase session for uid=${existingUser.uid.take(8)}...")
            onAuthSuccess(existingUser)
            return
        }
    }
    val clientId = runCatching { context.getString(R.string.default_web_client_id) }.getOrNull()
    if (clientId.isNullOrBlank()) {
        Log.w(AUTH_TAG, "Silent auto sign-in skipped: default_web_client_id unavailable")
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
            val cred = credentialManager.getCredential(activity, request).credential
            if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val googleCredential = GoogleIdTokenCredential.createFrom(cred.data)
                val token = googleCredential.idToken
                if (token.isBlank()) {
                    Log.w(AUTH_TAG, "Silent sign-in returned empty Google ID token")
                    onUnauthenticated()
                    return@launch
                }
                val authResult = Firebase.auth.signInWithCredential(
                    GoogleAuthProvider.getCredential(token, null)
                ).await()
                val signedInUser = authResult.user ?: Firebase.auth.currentUser
                if (signedInUser != null && signedInUser.uid.isNotBlank()) {
                    Log.i(AUTH_TAG, "Silent Google->Firebase restore succeeded for uid=${signedInUser.uid.take(8)}...")
                    onAuthSuccess(signedInUser)
                } else {
                    Log.w(AUTH_TAG, "Silent Firebase signInWithCredential returned null user")
                    onUnauthenticated()
                }
            } else {
                onUnauthenticated()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.d(AUTH_TAG, "Silent auto sign-in unavailable (${e.javaClass.simpleName})")
            onUnauthenticated()
        }
    }
}

/**
 * Interactive Google Sign-In flow:
 * Google account selection (`GetSignInWithGoogleOption`, single option per request)
 * -> Google ID Token acquisition & validation
 * -> Firebase `GoogleAuthProvider.getCredential(idToken, null)`
 * -> `FirebaseAuth.signInWithCredential(...)`
 * -> Confirmed non-null `FirebaseUser` with stable `uid`.
 */
fun onGoogleSignInClicked(
    context: Context,
    credentialManager: CredentialManager,
    onAuthSuccess: (FirebaseUser?) -> Unit,
    onAuthError: (String) -> Unit,
    scope: CoroutineScope,
    onAuthCancelled: () -> Unit = {},
    language: AppLanguage = AppLanguage.AR,
    onDiagnostic: (AuthFailureDiagnostic) -> Unit = {}
) {
    val runtimeInfo = inspectRuntimeSigningAndGms(context)
    val clientId = runCatching { context.getString(R.string.default_web_client_id) }.getOrNull()
    if (clientId.isNullOrBlank()) {
        val diag = AuthFailureDiagnostic(
            reason = AuthFailureReason.MISSING_WEB_CLIENT_ID,
            stage = "config_check",
            errorCode = "MISSING_WEB_CLIENT_ID",
            userMessageAr = "إعدادات تسجيل الدخول عبر Google غير مكتملة: default_web_client_id غير موجود في google-services.json.",
            userMessageEn = "Google Sign-In configuration missing: default_web_client_id not found in google-services.json.",
            technicalHint = "Verify oauth_client client_type=3 in app/google-services.json"
        )
        Log.e(AUTH_TAG, "Auth config error: ${diag.technicalHint}")
        onDiagnostic(diag)
        onAuthError(diag.localizedMessage(language))
        return
    }

    val signInOption = GetSignInWithGoogleOption.Builder(serverClientId = clientId).build()
    val request = GetCredentialRequest.Builder()
        .addCredentialOption(signInOption)
        .build()

    scope.launch {
        var stage = "activity_lookup"
        try {
            val activity = context.findActivity() ?: run {
                val diag = AuthFailureDiagnostic(
                    reason = AuthFailureReason.UNKNOWN,
                    stage = stage,
                    errorCode = "NO_ACTIVITY",
                    userMessageAr = "تعذّر الوصول إلى الشاشة النشطة لبدء تسجيل الدخول.",
                    userMessageEn = "Unable to resolve host Activity for Google Sign-In."
                )
                onDiagnostic(diag)
                onAuthError(diag.localizedMessage(language))
                return@launch
            }

            stage = "credential_manager"
            Log.i(
                AUTH_TAG,
                "Starting interactive Google Sign-In (pkg=${runtimeInfo.packageName}, build=${runtimeInfo.buildType}, gmsStatus=${runtimeInfo.playServicesStatusCode})"
            )
            val cred = credentialManager.getCredential(activity, request).credential

            stage = "id_token_parse"
            if (cred !is CustomCredential || cred.type != TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val diag = AuthFailureDiagnostic(
                    reason = AuthFailureReason.INVALID_ID_TOKEN,
                    stage = stage,
                    errorCode = "UNEXPECTED_CREDENTIAL_TYPE",
                    userMessageAr = "تم استلام نوع بيانات اعتماد غير متوقع من النظام (${cred.type}).",
                    userMessageEn = "Unexpected credential type received: ${cred.type}"
                )
                Log.e(AUTH_TAG, "Auth failed at $stage: unexpected type=${cred.type}")
                onDiagnostic(diag)
                onAuthError(diag.localizedMessage(language))
                return@launch
            }

            val googleIdCredential = GoogleIdTokenCredential.createFrom(cred.data)
            val idToken = googleIdCredential.idToken
            if (idToken.isBlank()) {
                val diag = AuthFailureDiagnostic(
                    reason = AuthFailureReason.INVALID_ID_TOKEN,
                    stage = stage,
                    errorCode = "EMPTY_ID_TOKEN",
                    userMessageAr = "لم يتم استلام رمز Google ID Token صالح.",
                    userMessageEn = "Google returned an empty ID Token."
                )
                Log.e(AUTH_TAG, "Auth failed at $stage: empty Google ID token")
                onDiagnostic(diag)
                onAuthError(diag.localizedMessage(language))
                return@launch
            }

            // NEVER treat Google account selection as login until Firebase confirms authentication!
            stage = "firebase_exchange"
            val authResult = Firebase.auth.signInWithCredential(
                GoogleAuthProvider.getCredential(idToken, null)
            ).await()
            val signedInUser = authResult.user ?: Firebase.auth.currentUser
            if (signedInUser != null && signedInUser.uid.isNotBlank()) {
                Log.i(
                    AUTH_TAG,
                    "Firebase Google Sign-In confirmed (uid=${signedInUser.uid.take(8)}..., build=${runtimeInfo.buildType})"
                )
                onAuthSuccess(signedInUser)
            } else {
                val diag = AuthFailureDiagnostic(
                    reason = AuthFailureReason.EMPTY_FIREBASE_SESSION,
                    stage = stage,
                    errorCode = "EMPTY_FIREBASE_USER",
                    userMessageAr = "اكتمل التحقق من Google لكن جلسة Firebase لم تُنشأ. يرجى المحاولة مرة أخرى.",
                    userMessageEn = "Google verification completed, but Firebase session was empty. Please retry."
                )
                Log.e(AUTH_TAG, "Auth failed at $stage: Firebase user session was null/blank")
                onDiagnostic(diag)
                onAuthError(diag.localizedMessage(language))
            }
        } catch (e: GetCredentialCancellationException) {
            val rawMessage = e.message.orEmpty()
            Log.w(AUTH_TAG, "Google Sign-In cancelled or dismissed at $stage: $rawMessage")
            val diag = classifyAuthFailure(
                stage = stage,
                exceptionClassName = e.javaClass.simpleName,
                errorType = e.type,
                errorCode = "",
                rawMessage = rawMessage,
                isPlayServicesReady = runtimeInfo.isPlayServicesReady,
                isHuaweiOrHonorDevice = HuaweiDeviceCompat.isHuaweiOrHonorDevice(),
                buildType = runtimeInfo.buildType,
                runtimeSha1 = runtimeInfo.sha1ColonHex
            )
            onAuthCancelled()
            if (diag.reason != AuthFailureReason.CANCELLED) {
                Log.e(AUTH_TAG, "Sign-In cancellation hid config error: ${diag.technicalHint}")
                onDiagnostic(diag)
                onAuthError(diag.localizedMessage(language))
            }
        } catch (e: NoCredentialException) {
            val diag = classifyAuthFailure(
                stage = stage,
                exceptionClassName = e.javaClass.simpleName,
                errorType = e.type,
                errorCode = "",
                rawMessage = e.message.orEmpty(),
                isPlayServicesReady = runtimeInfo.isPlayServicesReady,
                isHuaweiOrHonorDevice = HuaweiDeviceCompat.isHuaweiOrHonorDevice(),
                buildType = runtimeInfo.buildType,
                runtimeSha1 = runtimeInfo.sha1ColonHex
            )
            Log.e(AUTH_TAG, "NoCredentialException at $stage: ${diag.technicalHint}")
            onDiagnostic(diag)
            onAuthError(diag.localizedMessage(language))
        } catch (e: GetCredentialProviderConfigurationException) {
            val diag = classifyAuthFailure(
                stage = stage,
                exceptionClassName = e.javaClass.simpleName,
                errorType = e.type,
                errorCode = "PROVIDER_CONFIG",
                rawMessage = e.message.orEmpty(),
                isPlayServicesReady = runtimeInfo.isPlayServicesReady,
                isHuaweiOrHonorDevice = HuaweiDeviceCompat.isHuaweiOrHonorDevice(),
                buildType = runtimeInfo.buildType,
                runtimeSha1 = runtimeInfo.sha1ColonHex
            )
            Log.e(AUTH_TAG, "Provider config error at $stage: ${diag.technicalHint}")
            onDiagnostic(diag)
            onAuthError(diag.localizedMessage(language))
        } catch (e: GetCredentialUnsupportedException) {
            val diag = classifyAuthFailure(
                stage = stage,
                exceptionClassName = e.javaClass.simpleName,
                errorType = e.type,
                errorCode = "UNSUPPORTED",
                rawMessage = e.message.orEmpty(),
                isPlayServicesReady = runtimeInfo.isPlayServicesReady,
                isHuaweiOrHonorDevice = HuaweiDeviceCompat.isHuaweiOrHonorDevice(),
                buildType = runtimeInfo.buildType,
                runtimeSha1 = runtimeInfo.sha1ColonHex
            )
            Log.e(AUTH_TAG, "Credential Manager unsupported at $stage: ${diag.technicalHint}")
            onDiagnostic(diag)
            onAuthError(diag.localizedMessage(language))
        } catch (e: GetCredentialException) {
            val diag = classifyAuthFailure(
                stage = stage,
                exceptionClassName = e.javaClass.simpleName,
                errorType = e.type,
                errorCode = "",
                rawMessage = e.message.orEmpty(),
                isPlayServicesReady = runtimeInfo.isPlayServicesReady,
                isHuaweiOrHonorDevice = HuaweiDeviceCompat.isHuaweiOrHonorDevice(),
                buildType = runtimeInfo.buildType,
                runtimeSha1 = runtimeInfo.sha1ColonHex
            )
            Log.e(AUTH_TAG, "Credential Manager failed at $stage (type=${e.type}): ${diag.technicalHint}")
            onDiagnostic(diag)
            onAuthError(diag.localizedMessage(language))
        } catch (e: GoogleIdTokenParsingException) {
            val diag = classifyAuthFailure(
                stage = stage,
                exceptionClassName = e.javaClass.simpleName,
                errorType = "GOOGLE_ID_TOKEN_PARSE",
                errorCode = "PARSE_ERROR",
                rawMessage = e.message.orEmpty(),
                isPlayServicesReady = runtimeInfo.isPlayServicesReady,
                isHuaweiOrHonorDevice = HuaweiDeviceCompat.isHuaweiOrHonorDevice(),
                buildType = runtimeInfo.buildType,
                runtimeSha1 = runtimeInfo.sha1ColonHex
            )
            Log.e(AUTH_TAG, "Google ID token parsing failed at $stage")
            onDiagnostic(diag)
            onAuthError(diag.localizedMessage(language))
        } catch (e: FirebaseAuthException) {
            val diag = classifyAuthFailure(
                stage = stage,
                exceptionClassName = e.javaClass.simpleName,
                errorType = "FIREBASE_AUTH",
                errorCode = e.errorCode,
                rawMessage = e.message.orEmpty(),
                isPlayServicesReady = runtimeInfo.isPlayServicesReady,
                isHuaweiOrHonorDevice = HuaweiDeviceCompat.isHuaweiOrHonorDevice(),
                buildType = runtimeInfo.buildType,
                runtimeSha1 = runtimeInfo.sha1ColonHex
            )
            Log.e(AUTH_TAG, "FirebaseAuthException at $stage (code=${e.errorCode}): ${diag.technicalHint}")
            onDiagnostic(diag)
            onAuthError(diag.localizedMessage(language))
        } catch (e: FirebaseNetworkException) {
            val diag = classifyAuthFailure(
                stage = stage,
                exceptionClassName = e.javaClass.simpleName,
                errorType = "FIREBASE_NETWORK",
                errorCode = "ERROR_NETWORK_REQUEST_FAILED",
                rawMessage = e.message.orEmpty(),
                isPlayServicesReady = runtimeInfo.isPlayServicesReady,
                isHuaweiOrHonorDevice = HuaweiDeviceCompat.isHuaweiOrHonorDevice(),
                buildType = runtimeInfo.buildType,
                runtimeSha1 = runtimeInfo.sha1ColonHex
            )
            Log.e(AUTH_TAG, "FirebaseNetworkException at $stage")
            onDiagnostic(diag)
            onAuthError(diag.localizedMessage(language))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val diag = classifyAuthFailure(
                stage = stage,
                exceptionClassName = e.javaClass.simpleName,
                errorType = "",
                errorCode = (e as? FirebaseAuthInvalidCredentialsException)?.errorCode
                    ?: (e as? FirebaseAuthUserCollisionException)?.errorCode
                    ?: "",
                rawMessage = e.message.orEmpty(),
                isPlayServicesReady = runtimeInfo.isPlayServicesReady,
                isHuaweiOrHonorDevice = HuaweiDeviceCompat.isHuaweiOrHonorDevice(),
                buildType = runtimeInfo.buildType,
                runtimeSha1 = runtimeInfo.sha1ColonHex
            )
            Log.e(AUTH_TAG, "Google Sign-In failed at $stage: ${diag.technicalHint}")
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
                Log.w(AUTH_TAG, "Pre-sign-out hook warning: ${e.javaClass.simpleName}")
            }
            try {
                credentialManager.clearCredentialState(ClearCredentialStateRequest())
            } catch (e: Exception) {
                Log.w(AUTH_TAG, "Failed to clear credential state: ${e.javaClass.simpleName}")
            } finally {
                Firebase.auth.signOut()
                Log.i(AUTH_TAG, "Signed out Firebase user cleanly; local study data preserved.")
                onSignOutComplete()
            }
        }
    }
}
