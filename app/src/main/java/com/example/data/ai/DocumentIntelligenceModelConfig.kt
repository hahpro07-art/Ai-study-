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
    const val TEACHING_SECTION_MAX_SOURCE_CHARS: Int = 5_500

    /** Maximum retries for transient network / rate-limit errors per batch before checkpointing failure. */
    const val MAX_BATCH_RETRIES: Int = 1

    /** Base exponential backoff delay (ms) on transient batch / rate-limit errors. */
    const val RETRY_BASE_DELAY_MS: Long = 1_200L

    @Suppress("UNUSED_PARAMETER")
    fun batchIndexingModel(userSelected: GeminiModelOption, denseBatch: Boolean = false): GeminiModelOption =
        if (denseBatch) GeminiModelOption.GEMINI_3_5_FLASH_LITE else GeminiModelOption.GEMINI_3_1_FLASH_LITE

    @Suppress("UNUSED_PARAMETER")
    fun crossTopicSynthesisModel(userSelected: GeminiModelOption) = GeminiModelOption.GEMINI_3_1_FLASH_LITE

    @Suppress("UNUSED_PARAMETER")
    fun deepTeachingModel(userSelected: GeminiModelOption) = GeminiModelOption.GEMINI_3_5_FLASH_LITE
}
