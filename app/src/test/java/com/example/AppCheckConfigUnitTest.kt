package com.example

import com.example.core.AppCheckProviderMode
import com.example.core.isFirebaseAppCheckReadyForFallback
import com.example.core.markAppCheckFallbackRejected
import com.example.core.resetAppCheckStateForTesting
import com.example.core.resolveAppCheckProviderDecision
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Test

class AppCheckConfigUnitTest {

    private val provisionedSiteKey = "6LeUZC0uAAAAAPshdfFwDb-e5zWlk7gDd0BvZHVM"

    @Before
    fun setUp() {
        resetAppCheckStateForTesting()
    }

    @Test
    fun debugBuildInsideSimulatorWithIntentTokenUsesDebugHarness() {
        assertEquals(
            AppCheckProviderMode.DEBUG_HARNESS,
            resolveAppCheckProviderDecision(
                isDebugBuild = true,
                intentDebugToken = "11111111-2222-3333-4444-555555555555",
                hasVerifiedHarnessStoredToken = false,
                recaptchaSiteKey = provisionedSiteKey
            )
        )
    }

    @Test
    fun debugBuildInsideSimulatorWarmRestartUsesDebugHarness() {
        assertEquals(
            AppCheckProviderMode.DEBUG_HARNESS,
            resolveAppCheckProviderDecision(
                isDebugBuild = true,
                intentDebugToken = null,
                hasVerifiedHarnessStoredToken = true,
                recaptchaSiteKey = provisionedSiteKey
            )
        )
    }

    @Test
    fun debugBuildOutsideSimulatorOnRealDeviceUsesRecaptchaEnterprise() {
        assertEquals(
            AppCheckProviderMode.RECAPTCHA_ENTERPRISE,
            resolveAppCheckProviderDecision(
                isDebugBuild = true,
                intentDebugToken = null,
                hasVerifiedHarnessStoredToken = false,
                recaptchaSiteKey = provisionedSiteKey
            )
        )
    }

    @Test
    fun releaseBuildAlwaysPrefersRecaptchaEnterpriseAndIgnoresDebugExtras() {
        assertEquals(
            AppCheckProviderMode.RECAPTCHA_ENTERPRISE,
            resolveAppCheckProviderDecision(
                isDebugBuild = false,
                intentDebugToken = "should-be-ignored-in-release",
                hasVerifiedHarnessStoredToken = true,
                recaptchaSiteKey = provisionedSiteKey
            )
        )
    }

    @Test
    fun missingRecaptchaKeyFallsBackAppropriatelyPerBuildType() {
        assertEquals(
            AppCheckProviderMode.UNCONFIGURED,
            resolveAppCheckProviderDecision(
                isDebugBuild = false,
                intentDebugToken = null,
                hasVerifiedHarnessStoredToken = false,
                recaptchaSiteKey = ""
            )
        )
        assertEquals(
            AppCheckProviderMode.UNREGISTERED_DEBUG,
            resolveAppCheckProviderDecision(
                isDebugBuild = true,
                intentDebugToken = "   ",
                hasVerifiedHarnessStoredToken = false,
                recaptchaSiteKey = null
            )
        )
    }

    @Test
    fun runtimeRejectionMarksFirebaseAppCheckNotReadyUntilReset() {
        assertFalse(isFirebaseAppCheckReadyForFallback())
        markAppCheckFallbackRejected()
        assertFalse(isFirebaseAppCheckReadyForFallback())
    }
}
