package com.example.experimental.config

/**
 * Isolated configuration for the ScholarAI Experimental Independent AI Engine.
 *
 * CRITICAL SAFETY INVARIANTS:
 * 1. Disabled by default ([enabled] = false).
 * 2. Remote endpoints are disabled by default ([allowRemoteEndpoints] = false) so private
 *    academic PDFs are never transmitted over the public internet without explicit user consent.
 * 3. Does not read or modify production Gemini keys, Firebase configurations, or `.env` files.
 */
data class ExperimentalConfig(
    val enabled: Boolean = false,
    val defaultProviderId: String = PROVIDER_OLLAMA,
    val defaultModelId: String = "qwen2.5:7b-instruct-q4_K_M",
    val allowRemoteEndpoints: Boolean = false,
    val explicitUserConsentForRemoteDocuments: Boolean = false,
    val ollamaBaseUrl: String = DEFAULT_OLLAMA_LOCAL_URL,
    val openAiCompatibleBaseUrl: String = DEFAULT_OPENAI_COMPAT_LOCAL_URL,
    val openAiCompatibleOptionalToken: String? = null,
    val enableOfflineExtractiveFallback: Boolean = true,
    val connectTimeoutMs: Int = 5_000,
    val readTimeoutMs: Int = 45_000,
    val maxRetriesPerProvider: Int = 1,
    val retryBackoffMs: Long = 350L,
    val maxContextChunks: Int = 5,
    val chunkTargetChars: Int = 900,
    val chunkOverlapChars: Int = 180,
    val storageNamespace: String = "exp_v1",
    val maxAvailableRamMbHint: Int = 8_192
) {
    /**
     * Verifies whether a target endpoint URL is a safe loopback / emulator-host address,
     * or if remote access has been explicitly authorized.
     */
    fun isEndpointPermitted(url: String, includesDocumentContent: Boolean): EndpointPermissionResult {
        if (!enabled) {
            return EndpointPermissionResult(
                allowed = false,
                reason = "Experimental AI Engine is disabled by default (EXPERIMENTAL_AI_ENABLED=false)."
            )
        }
        val normalized = url.trim().lowercase()
        val isLocalLoopback = normalized.startsWith("http://127.0.0.1") ||
            normalized.startsWith("http://localhost") ||
            normalized.startsWith("http://10.0.2.2") ||
            normalized.startsWith("http://[::1]")

        if (isLocalLoopback) {
            return EndpointPermissionResult(allowed = true, reason = "Local loopback/emulator host allowed.")
        }

        if (!allowRemoteEndpoints) {
            return EndpointPermissionResult(
                allowed = false,
                reason = "Remote endpoint blocked because EXPERIMENTAL_AI_ALLOW_REMOTE=false."
            )
        }

        if (includesDocumentContent && !explicitUserConsentForRemoteDocuments) {
            return EndpointPermissionResult(
                allowed = false,
                reason = "Sending private document passages to a remote host requires explicitUserConsentForRemoteDocuments=true."
            )
        }

        return EndpointPermissionResult(allowed = true, reason = "Remote endpoint explicitly permitted by configuration.")
    }

    companion object {
        const val PROVIDER_OLLAMA = "ollama"
        const val PROVIDER_OPENAI_COMPATIBLE = "openai-compatible"
        const val PROVIDER_EXTRACTIVE_OFFLINE = "extractive-offline"

        /**
         * Standard loopback URL on JVM/Desktop (`127.0.0.1:11434`).
         * On Android Emulator, use [ANDROID_EMULATOR_OLLAMA_URL] (`http://10.0.2.2:11434`).
         */
        const val DEFAULT_OLLAMA_LOCAL_URL = "http://127.0.0.1:11434"
        const val ANDROID_EMULATOR_OLLAMA_URL = "http://10.0.2.2:11434"
        const val DEFAULT_OPENAI_COMPAT_LOCAL_URL = "http://127.0.0.1:8080"

        val DEFAULT = ExperimentalConfig()

        /**
         * Builds an [ExperimentalConfig] from an isolated map of key-value flags
         * without touching any production environment files.
         */
        fun fromMap(env: Map<String, String>): ExperimentalConfig {
            return ExperimentalConfig(
                enabled = env["EXPERIMENTAL_AI_ENABLED"]?.toBooleanStrictOrNull() ?: false,
                defaultProviderId = env["EXPERIMENTAL_AI_DEFAULT_PROVIDER"]?.trim()?.ifBlank { null }
                    ?: PROVIDER_OLLAMA,
                defaultModelId = env["EXPERIMENTAL_AI_DEFAULT_MODEL"]?.trim()?.ifBlank { null }
                    ?: "qwen2.5:7b-instruct-q4_K_M",
                allowRemoteEndpoints = env["EXPERIMENTAL_AI_ALLOW_REMOTE"]?.toBooleanStrictOrNull() ?: false,
                explicitUserConsentForRemoteDocuments = env["EXPERIMENTAL_AI_REMOTE_DOC_CONSENT"]
                    ?.toBooleanStrictOrNull() ?: false,
                ollamaBaseUrl = env["EXPERIMENTAL_AI_OLLAMA_URL"]?.trim()?.ifBlank { null }
                    ?: DEFAULT_OLLAMA_LOCAL_URL,
                openAiCompatibleBaseUrl = env["EXPERIMENTAL_AI_OPENAI_COMPAT_URL"]?.trim()?.ifBlank { null }
                    ?: DEFAULT_OPENAI_COMPAT_LOCAL_URL,
                enableOfflineExtractiveFallback = env["EXPERIMENTAL_AI_ENABLE_OFFLINE_FALLBACK"]
                    ?.toBooleanStrictOrNull() ?: true,
                maxAvailableRamMbHint = env["EXPERIMENTAL_AI_MAX_RAM_MB"]?.toIntOrNull() ?: 8_192
            )
        }
    }
}

data class EndpointPermissionResult(
    val allowed: Boolean,
    val reason: String
)
