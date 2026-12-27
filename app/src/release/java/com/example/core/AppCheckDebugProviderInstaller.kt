package com.example.core

import android.content.Context

/**
 * Release-variant no-op stub for App Check debug provider installation.
 * Ensures release builds never compile or bundle `firebase-appcheck-debug`
 * or read build-time debug tokens.
 */
internal object AppCheckDebugProviderInstaller {
    fun install(): Boolean = false

    fun getBuildTimeDebugToken(context: Context): String? = null
}

