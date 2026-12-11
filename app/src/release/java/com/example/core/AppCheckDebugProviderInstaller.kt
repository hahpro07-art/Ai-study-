package com.example.core

/**
 * Release-variant no-op stub for App Check debug provider installation.
 * Ensures release builds never compile or bundle `firebase-appcheck-debug`.
 */
internal object AppCheckDebugProviderInstaller {
    fun install(): Boolean = false
}
