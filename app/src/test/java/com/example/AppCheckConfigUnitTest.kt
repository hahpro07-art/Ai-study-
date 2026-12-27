package com.example

import com.example.core.AppCheckProviderMode
import com.example.core.RECAPTCHA_PLACEHOLDER_KEY
import com.example.core.StudyErrorFormatter
import com.example.core.isFirebaseAppCheckReadyForFallback
import com.example.core.isValidRecaptchaSiteKey
import com.example.core.markAppCheckFallbackRejected
import com.example.core.resetAppCheckStateForTesting
import com.example.core.resolveAppCheckProviderDecision
import com.example.data.ai.GeminiDirectRestClient
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class AppCheckConfigUnitTest {

    private val provisionedSiteKey = "unit-test-site"

    @Before
    fun setUp() {
        resetAppCheckStateForTesting()
        GeminiDirectRestClient.clearTestingOverrides()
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
                recaptchaSiteKey = provisionedSiteKey,
                buildTimeDebugToken = "should-also-be-ignored-in-release"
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
    fun placeholderRecaptchaKeysAreRejectedAsInvalid() {
        assertFalse(isValidRecaptchaSiteKey(null))
        assertFalse(isValidRecaptchaSiteKey("   "))
        assertFalse(isValidRecaptchaSiteKey(RECAPTCHA_PLACEHOLDER_KEY))
        assertFalse(isValidRecaptchaSiteKey("YOUR_RECAPTCHA_KEY"))
        assertFalse(isValidRecaptchaSiteKey("<replace-me>"))
        assertTrue(isValidRecaptchaSiteKey(provisionedSiteKey))

        assertEquals(
            AppCheckProviderMode.UNCONFIGURED,
            resolveAppCheckProviderDecision(
                isDebugBuild = false,
                intentDebugToken = null,
                hasVerifiedHarnessStoredToken = false,
                recaptchaSiteKey = RECAPTCHA_PLACEHOLDER_KEY
            )
        )
        assertEquals(
            AppCheckProviderMode.UNREGISTERED_DEBUG,
            resolveAppCheckProviderDecision(
                isDebugBuild = true,
                intentDebugToken = null,
                hasVerifiedHarnessStoredToken = false,
                recaptchaSiteKey = RECAPTCHA_PLACEHOLDER_KEY
            )
        )
    }

    @Test
    fun debugBuildWithBuildTimeDebugTokenUsesDebugHarnessOnlyInDebug() {
        assertEquals(
            AppCheckProviderMode.DEBUG_HARNESS,
            resolveAppCheckProviderDecision(
                isDebugBuild = true,
                intentDebugToken = null,
                hasVerifiedHarnessStoredToken = false,
                recaptchaSiteKey = provisionedSiteKey,
                buildTimeDebugToken = "aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee"
            )
        )
        assertEquals(
            AppCheckProviderMode.UNCONFIGURED,
            resolveAppCheckProviderDecision(
                isDebugBuild = false,
                intentDebugToken = null,
                hasVerifiedHarnessStoredToken = false,
                recaptchaSiteKey = RECAPTCHA_PLACEHOLDER_KEY,
                buildTimeDebugToken = "aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee"
            )
        )
    }

    @Test
    fun appCheckErrorHintExplainsGitHubSigningAndConfigRequirements() {
        val enMsg = StudyErrorFormatter.formatDetailedError(
            error = IllegalStateException("Firebase App Check verification failed: 403"),
            isArabic = false,
            hasCustomApiKey = false,
            fallbackAr = "فشل الطلب",
            fallbackEn = "Request failed"
        )
        assertTrue(enMsg.contains("SHA-1/SHA-256"))
        assertTrue(enMsg.contains("recaptcha_site_key"))
        assertTrue(enMsg.contains("FIREBASE_APPCHECK_DEBUG_TOKEN"))

        val arMsg = StudyErrorFormatter.formatDetailedError(
            error = IllegalStateException("Firebase App Check verification failed: 403"),
            isArabic = true,
            hasCustomApiKey = false,
            fallbackAr = "فشل الطلب",
            fallbackEn = "Request failed"
        )
        assertTrue(arMsg.contains("SHA-1/SHA-256"))
        assertTrue(arMsg.contains("recaptcha_site_key"))
        assertTrue(arMsg.contains("FIREBASE_APPCHECK_DEBUG_TOKEN"))
    }

    @Test
    fun productionDefaultsRequireNoUserCredentials() = runBlocking {
        val service = com.example.data.ai.StudyAiService()
        assertFalse(service.resolveProviderApiKeys().hasAnyKey())
    }

    @Test
    fun directRouteFollowsSettingsChangesWithoutRestartOrSilentFallback() = runBlocking {
        var value = ""
        val service = com.example.data.ai.StudyAiService(customApiKeyProvider = { value })
        assertFalse(service.resolveProviderApiKeys().hasAnyKey())
        value = "local-test-value"
        assertEquals(value, service.resolveProviderApiKeys().geminiKey)
        value = ""
        assertFalse(service.resolveProviderApiKeys().hasAnyKey())
        val locked = com.example.data.ai.StudyAiService(customApiKeyProvider = { error("Keystore locked") })
        assertTrue(runCatching { locked.resolveProviderApiKeys() }.isFailure)
    }

    @Test
    fun boundedRefreshOnlyForExplicitAppCheckRejections() = runBlocking {
        var attempts = 0
        var refreshes = 0
        val result = com.example.core.withAppCheckRecovery(refresh = { refreshes++; true }) {
            if (++attempts == 1) error("AppCheck invalid token")
            "ok"
        }
        assertEquals("ok", result)
        assertEquals(2, attempts)
        assertEquals(1, refreshes)
        val denied = runCatching {
            com.example.core.withAppCheckRecovery<Unit>(refresh = { refreshes++; true }) { error("HTTP 403 Forbidden") }
        }
        assertTrue(denied.isFailure)
        assertEquals(1, refreshes)
        val persistent = runCatching {
            com.example.core.withAppCheckRecovery<Unit>(refresh = { refreshes++; true }) { attempts++; error("App Check") }
        }
        assertTrue(persistent.isFailure)
        assertEquals(4, attempts)
        assertEquals(2, refreshes)
    }

    @Test
    fun runtimeRejectionMarksFirebaseAppCheckNotReadyUntilReset() {
        assertFalse(isFirebaseAppCheckReadyForFallback())
        markAppCheckFallbackRejected()
        assertFalse(isFirebaseAppCheckReadyForFallback())
    }

    @Test
    fun geminiDirectClientRejectsBlankApiKeyWithoutNetworkCall() = runBlocking {
        val result = GeminiDirectRestClient.testApiKey("   ")
        assertTrue(result.isFailure)
        val msg = result.exceptionOrNull()?.message.orEmpty()
        assertTrue("Expected empty key validation from GeminiDirectRestClient, got: $msg", msg.contains("empty", ignoreCase = true))
    }

    @Test
    fun directRestAcceptsLiveDiscoveredPublicModelsAndVertexExpressFallbacks() {
        assertTrue(GeminiDirectRestClient.isDirectRestUsableTextModel("gemini-2.5-flash"))
        assertTrue(GeminiDirectRestClient.isDirectRestUsableTextModel("gemini-2.5-flash-lite"))
        assertTrue(GeminiDirectRestClient.isDirectRestUsableTextModel("gemini-3.8-flash"))
        assertFalse(GeminiDirectRestClient.isDirectRestUsableTextModel("gemini-1.5-flash"))
        assertFalse(GeminiDirectRestClient.isDirectRestUsableTextModel("gemini-embedding-001"))

        val aqCandidates = GeminiDirectRestClient.resolveTextModelCandidates(
            cleanKey = "AQ.fixture",
            primaryCandidates = listOf("gemini-3.5-flash-lite"),
            liveModelsOverride = emptyList()
        )
        assertTrue("AQ. Vertex Express key must include gemini-2.5-flash fallback", aqCandidates.contains("gemini-2.5-flash"))
        assertTrue("AQ. Vertex Express key must include gemini-2.5-flash-lite fallback", aqCandidates.contains("gemini-2.5-flash-lite"))

        val studioCandidates = GeminiDirectRestClient.resolveTextModelCandidates(
            cleanKey = "test-studio",
            primaryCandidates = listOf("gemini-3.8-flash"),
            liveModelsOverride = listOf("gemini-2.5-flash", "gemini-2.5-flash-lite")
        )
        assertEquals(
            "Confirmed live discovered models on user's AI Studio key must come before unconfirmed IDs",
            "gemini-2.5-flash",
            studioCandidates.first()
        )
    }
}
