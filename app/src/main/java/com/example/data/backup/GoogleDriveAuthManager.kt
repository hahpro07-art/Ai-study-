package com.example.data.backup

import android.content.Context
import android.content.Intent
import android.content.IntentSender
import com.example.core.AppLogger
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

sealed interface DriveAuthOutcome {
    data class Authorized(val accessToken: String) : DriveAuthOutcome
    data class NeedsUserConsent(val intentSender: IntentSender) : DriveAuthOutcome
    data class Failed(val errorMessageAr: String, val errorMessageEn: String) : DriveAuthOutcome
}

/**
 * Manages Google Drive authorization strictly SEPARATELY from Google Sign-In authentication.
 *
 * - Uses official Google Play Services `Identity.getAuthorizationClient(context)`.
 * - Requests ONLY the narrowest app-created file scope: `https://www.googleapis.com/auth/drive.file`.
 * - Access tokens are kept ONLY in volatile process memory (never written to backups, Room, or logs).
 */
object GoogleDriveAuthManager {
    private const val TAG = "ScholarAI_DriveAuth"
    const val DRIVE_FILE_SCOPE_URI = "https://www.googleapis.com/auth/drive.file"
    private const val TOKEN_SOFT_TTL_MS = 45L * 60L * 1000L // refresh proactively after 45 min

    @Volatile
    private var cachedAccessToken: String? = null

    @Volatile
    private var tokenAcquiredAtMillis: Long = 0L

    fun hasCachedToken(): Boolean {
        val tok = cachedAccessToken
        val age = System.currentTimeMillis() - tokenAcquiredAtMillis
        return !tok.isNullOrBlank() && age in 0..TOKEN_SOFT_TTL_MS
    }

    fun clearCachedToken() {
        cachedAccessToken = null
        tokenAcquiredAtMillis = 0L
        AppLogger.i(TAG, "Cleared in-memory Google Drive access token cache.")
    }

    /**
     * Requests Google Drive (`drive.file`) authorization when the user explicitly enables/connects
     * Google Drive Backup. Returns [DriveAuthOutcome.NeedsUserConsent] when interactive consent is needed.
     */
    suspend fun requestDriveAuthorization(context: Context): DriveAuthOutcome = withContext(Dispatchers.IO) {
        try {
            val request = AuthorizationRequest.builder()
                .setRequestedScopes(listOf(Scope(DRIVE_FILE_SCOPE_URI)))
                .build()
            val result = Identity.getAuthorizationClient(context.applicationContext)
                .authorize(request)
                .await()

            if (result.hasResolution()) {
                val sender = result.pendingIntent?.intentSender
                if (sender != null) {
                    AppLogger.i(TAG, "Google Drive authorization requires user consent dialog.")
                    return@withContext DriveAuthOutcome.NeedsUserConsent(sender)
                }
            }

            val token = result.accessToken
            if (!token.isNullOrBlank()) {
                cachedAccessToken = token
                tokenAcquiredAtMillis = System.currentTimeMillis()
                AppLogger.i(TAG, "Google Drive drive.file scope authorized successfully.")
                DriveAuthOutcome.Authorized(token)
            } else {
                AppLogger.w(TAG, "Google Drive authorization returned empty access token.")
                DriveAuthOutcome.Failed(
                    errorMessageAr = "لم يتم منح صلاحية Google Drive. يرجى المحاولة مرة أخرى.",
                    errorMessageEn = "Google Drive authorization did not return an access token. Please retry."
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLogger.e(TAG, "Google Drive authorization error: ${e.javaClass.simpleName}")
            val msg = e.localizedMessage.orEmpty().take(160)
            DriveAuthOutcome.Failed(
                errorMessageAr = "تعذّر ربط Google Drive ($msg). تأكد من تفعيل Google Drive API ومطابقة بصمة SHA-1.",
                errorMessageEn = "Failed to authorize Google Drive ($msg). Verify Google Drive API is enabled and SHA-1 matches."
            )
        }
    }

    /**
     * Completes interactive Google Drive consent returned from `ActivityResultContracts.StartIntentSenderForResult`.
     */
    fun handleAuthorizationActivityResult(context: Context, data: Intent?): DriveAuthOutcome {
        if (data == null) {
            return DriveAuthOutcome.Failed(
                errorMessageAr = "تم إلغاء منح صلاحية Google Drive.",
                errorMessageEn = "Google Drive authorization was cancelled."
            )
        }
        return try {
            val result = Identity.getAuthorizationClient(context.applicationContext)
                .getAuthorizationResultFromIntent(data)
            val token = result.accessToken
            if (!token.isNullOrBlank()) {
                cachedAccessToken = token
                tokenAcquiredAtMillis = System.currentTimeMillis()
                AppLogger.i(TAG, "Google Drive interactive consent granted.")
                DriveAuthOutcome.Authorized(token)
            } else {
                DriveAuthOutcome.Failed(
                    errorMessageAr = "لم تكتمل صلاحية الوصول إلى Google Drive.",
                    errorMessageEn = "Google Drive consent did not provide an access token."
                )
            }
        } catch (e: Exception) {
            AppLogger.e(TAG, "Failed parsing Google Drive consent intent: ${e.javaClass.simpleName}")
            DriveAuthOutcome.Failed(
                errorMessageAr = "تعذّر إكمال ربط Google Drive: ${e.localizedMessage ?: "خطأ غير معروف"}",
                errorMessageEn = "Could not complete Google Drive authorization: ${e.localizedMessage ?: "Unknown error"}"
            )
        }
    }

    /**
     * Acquires a valid short-lived Google Drive access token silently for foreground or WorkManager backups.
     * Returns `null` if user consent was revoked or needs interactive re-authorization.
     */
    suspend fun getValidAccessTokenSilently(
        context: Context,
        forceRefresh: Boolean = false
    ): String? = withContext(Dispatchers.IO) {
        if (!forceRefresh && hasCachedToken()) {
            return@withContext cachedAccessToken
        }
        try {
            val request = AuthorizationRequest.builder()
                .setRequestedScopes(listOf(Scope(DRIVE_FILE_SCOPE_URI)))
                .build()
            val result = Identity.getAuthorizationClient(context.applicationContext)
                .authorize(request)
                .await()
            if (result.hasResolution()) {
                cachedAccessToken = null
                AppLogger.w(TAG, "Silent Drive token refresh requires interactive user re-consent.")
                return@withContext null
            }
            val token = result.accessToken?.takeIf { it.isNotBlank() }
            if (token != null) {
                cachedAccessToken = token
                tokenAcquiredAtMillis = System.currentTimeMillis()
            }
            token
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLogger.w(TAG, "Silent Drive token acquisition failed: ${e.javaClass.simpleName}")
            null
        }
    }
}
