package com.example.core

import android.content.Context
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory

private const val BUILD_TIME_DEBUG_TOKEN_RES = "firebase_appcheck_debug_token"

/**
 * Debug-variant installer for Firebase App Check's [DebugAppCheckProviderFactory].
 * Compiled ONLY in `debug` builds (`debugImplementation`) so release APKs never bundle
 * the debug App Check provider or read build-time debug tokens.
 */
internal object AppCheckDebugProviderInstaller {
    fun install(): Boolean {
        FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
            DebugAppCheckProviderFactory.getInstance()
        )
        return true
    }

    fun getBuildTimeDebugToken(context: Context): String? {
        val resId = context.resources.getIdentifier(
            BUILD_TIME_DEBUG_TOKEN_RES,
            "string",
            context.packageName
        )
        if (resId == 0) return null
        val raw = runCatching { context.getString(resId).trim() }.getOrDefault("")
        if (raw.isEmpty()) return null
        val lower = raw.lowercase()
        if (lower.startsWith("your_") || lower.startsWith("placeholder") || lower.startsWith("<")) {
            return null
        }
        return raw
    }
}

