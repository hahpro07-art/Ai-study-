package com.example.core

import android.util.Log
import com.example.BuildConfig

/**
 * Release-safe application logger that automatically redacts API keys, bearer tokens,
 * OAuth secrets, and email addresses, and suppresses verbose debug logs in release builds.
 */
object AppLogger {
    private val secretPatterns = listOf(
        Regex("AIza[0-9A-Za-z_\\-]{12,}"),
        Regex("gsk_[0-9A-Za-z_\\-]{10,}"),
        Regex("sk-or-v1-[0-9A-Za-z_\\-]{10,}"),
        Regex("sk-[0-9A-Za-z_\\-]{12,}"),
        Regex("ya29\\.[0-9A-Za-z_\\-.]+"),
        Regex("1//[0-9A-Za-z_\\-.]+"),
        Regex("(?i)Bearer\\s+[0-9A-Za-z_\\-.:]{10,}"),
        Regex("[A-Za-z0-9._%+\\-]+@[A-Za-z0-9.\\-]+\\.[A-Za-z]{2,}")
    )

    internal fun redact(message: String): String {
        var out = message
        for (pattern in secretPatterns) {
            out = pattern.replace(out, "[REDACTED]")
        }
        return out
    }

    fun d(tag: String, message: String) {
        if (BuildConfig.DEBUG) {
            Log.d(tag, redact(message))
        }
    }

    fun i(tag: String, message: String) {
        if (BuildConfig.DEBUG) {
            Log.i(tag, redact(message))
        }
    }

    fun w(tag: String, message: String, throwable: Throwable? = null) {
        val safeMsg = redact(message)
        if (throwable != null && BuildConfig.DEBUG) {
            Log.w(tag, safeMsg, throwable)
        } else {
            Log.w(tag, safeMsg)
        }
    }

    fun e(tag: String, message: String, throwable: Throwable? = null) {
        val safeMsg = redact(message)
        if (throwable != null && BuildConfig.DEBUG) {
            Log.e(tag, safeMsg, throwable)
        } else if (throwable != null) {
            Log.e(tag, "$safeMsg (${throwable.javaClass.simpleName})")
        } else {
            Log.e(tag, safeMsg)
        }
    }
}
