package com.example.data.ai

/**
 * Centralized Gemini model & budget configuration for ScholarAI's Document Intelligence pipeline.
 * Avoids hardcoding model IDs across services and dynamically balances cost-efficient batch
 * indexing against high-depth university-level topic synthesis and teaching.
 */
object DocumentIntelligenceModelConfig {

    /** Target input token budget per Knowledge Map batch (excluding system prompt overhead). */
    const val BATCH_TARGET_INPUT_TOKENS: Int = 4_800

    /** Maximum semantic characters per batch sent to Gemini during Knowledge Map indexing. */
    const val BATCH_MAX_CHARS: Int = 15_500

    /** Maximum semantic chunks grouped into a single indexing batch. */
    const val BATCH_MAX_CHUNKS: Int = 20

    /** Maximum characters per assembled teaching section before splitting into multi-section teaching. */
    const val TEACHING_SECTION_MAX_SOURCE_CHARS: Int = 13_500

    /** Maximum retries for transient network / rate-limit errors per batch before checkpointing failure. */
    const val MAX_BATCH_RETRIES: Int = 1

    /** Base exponential backoff delay (ms) on transient batch / rate-limit errors. */
    const val RETRY_BASE_DELAY_MS: Long = 1_200L

    /**
     * Model used for high-volume batch extraction analysis, topic/concept discovery, and classification.
     * Prefers the cost-efficient Gemini 3.5 Flash-Lite workhorse for long textbooks unless the user
     * explicitly chooses a higher tier for dense STEM reasoning, while still keeping batch throughput fast.
     */
    fun batchIndexingModel(userSelected: GeminiModelOption, denseBatch: Boolean = false): GeminiModelOption {
        return when {
            denseBatch && userSelected == GeminiModelOption.GEMINI_3_6_FLASH ->
                GeminiModelOption.GEMINI_3_6_FLASH
            denseBatch && userSelected != GeminiModelOption.GEMINI_3_5_FLASH_LITE ->
                GeminiModelOption.GEMINI_3_8_FLASH
            userSelected == GeminiModelOption.GEMINI_3_5_FLASH_LITE ->
                GeminiModelOption.GEMINI_3_5_FLASH_LITE
            else -> GeminiModelOption.GEMINI_3_5_FLASH_LITE
        }
    }

    /**
     * Model used for cross-batch concept merging, duplicate resolution, and cross-chapter relationship
     * synthesis across the entire document Knowledge Map.
     */
    fun crossTopicSynthesisModel(userSelected: GeminiModelOption): GeminiModelOption {
        return when (userSelected) {
            GeminiModelOption.GEMINI_3_6_FLASH -> GeminiModelOption.GEMINI_3_6_FLASH
            GeminiModelOption.GEMINI_3_5_FLASH -> GeminiModelOption.GEMINI_3_5_FLASH
            GeminiModelOption.GEMINI_3_5_FLASH_LITE -> GeminiModelOption.GEMINI_3_8_FLASH
            else -> GeminiModelOption.GEMINI_3_8_FLASH
        }
    }

    /**
     * Model used for Deep Topic Teaching and complete page explanations.
     * Respects the user's chosen flagship or Flash model (e.g., Gemini 4 Argon / Carbon / 3.8 / 3.6 / 3.5)
     * for complex university-level STEM/medical reasoning, defaulting to Gemini 3.8 Flash.
     */
    fun deepTeachingModel(userSelected: GeminiModelOption): GeminiModelOption {
        return when (userSelected) {
            GeminiModelOption.GEMINI_3_5_FLASH_LITE -> GeminiModelOption.GEMINI_3_8_FLASH
            else -> userSelected
        }
    }
}
