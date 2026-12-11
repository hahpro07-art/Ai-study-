package com.example.core

import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory

/**
 * Debug-variant installer for Firebase App Check's [DebugAppCheckProviderFactory].
 * Compiled ONLY in `debug` builds (`debugImplementation`) so release APKs never bundle
 * the debug App Check provider.
 */
internal object AppCheckDebugProviderInstaller {
    fun install(): Boolean {
        FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
            DebugAppCheckProviderFactory.getInstance()
        )
        return true
    }
}
