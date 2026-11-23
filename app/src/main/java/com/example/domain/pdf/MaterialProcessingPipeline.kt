package com.example.domain.pdf

import com.example.core.AppLanguage

/**
 * Explicit 11-stage pipeline for importing, validating, extracting, indexing, structuring,
 * and generating lessons from uploaded study materials (PDF, DOCX, PPTX, TXT, Images).
 *
 * Pipeline order:
 *  1. PDF_IMPORT
 *  2. PDF_VALIDATION
 *  3. NATIVE_TEXT_EXTRACTION
 *  4. SELECTIVE_VISION_OCR
 *  5. TEXT_CLEANING
 *  6. INTELLIGENT_CHUNKING
 *  7. RAG_INDEXING
 *  8. COURSE_STRUCTURE_GENERATION
 *  9. TOPIC_EXTRACTION
 * 10. LESSON_GENERATION
 * 11. PROFESSOR_TEACHING_MODE
 */
enum class MaterialPipelineStage(
    val stepNumber: Int,
    val labelAr: String,
    val labelEn: String
) {
    PDF_IMPORT(1, "استيراد ملفات المادة", "Material Import"),
    PDF_VALIDATION(2, "التحقق من سلامة الملفات", "Document Validation"),
    NATIVE_TEXT_EXTRACTION(3, "استخراج النص الأصلي من الصفحات", "Native Text Extraction"),
    SELECTIVE_VISION_OCR(4, "قراءة الصفحات المصوّرة بالرؤية الذكية (OCR)", "Selective Vision OCR"),
    TEXT_CLEANING(5, "تنظيف وتوحيد النص العلمي", "Scientific Text Cleaning"),
    INTELLIGENT_CHUNKING(6, "تقطيع المحتوى الذكي (Chunking)", "Intelligent Chunking"),
    RAG_INDEXING(7, "فهرسة المقاطع في محرك الاسترجاع (RAG)", "RAG Vector/BM25 Indexing"),
    COURSE_STRUCTURE_GENERATION(8, "بناء هيكل المنهج الدراسي", "Course Structure Generation"),
    TOPIC_EXTRACTION(9, "استخراج المواضيع والأهداف التعليمية", "Topic & Objective Extraction"),
    LESSON_GENERATION(10, "توليد الدرس التفاعلي والشرح والسبورة", "Interactive Lesson Generation"),
    PROFESSOR_TEACHING_MODE(11, "بدء وضع التدريس الصوتي للأستاذ", "Professor Teaching Mode");

    fun localizedLabel(language: AppLanguage): String =
        if (language == AppLanguage.AR) labelAr else labelEn

    companion object {
        const val TOTAL_STAGES: Int = 11
    }
}

/**
 * Real-time observable state for the end-to-end Material Processing & Lesson Generation pipeline.
 * Supports resuming directly from [failedStage] without re-extracting or re-uploading PDFs.
 */
data class MaterialPipelineState(
    val currentStage: MaterialPipelineStage? = null,
    val completedStages: Set<MaterialPipelineStage> = emptySet(),
    val progressFraction: Float = 0f,
    val statusDetail: String = "",
    val isRunning: Boolean = false,
    val failedStage: MaterialPipelineStage? = null,
    val failureReason: String? = null,
    val targetTopicId: String? = null
) {
    val canResumeFromFailedStage: Boolean
        get() = !isRunning && failedStage != null && !failureReason.isNullOrBlank()

    val currentStepNumber: Int
        get() = (currentStage ?: failedStage)?.stepNumber ?: 0

    fun formattedStageBadge(language: AppLanguage): String {
        val stage = currentStage ?: failedStage ?: return ""
        return if (language == AppLanguage.AR) {
            "المرحلة ${stage.stepNumber}/${MaterialPipelineStage.TOTAL_STAGES}: ${stage.labelAr}"
        } else {
            "Stage ${stage.stepNumber}/${MaterialPipelineStage.TOTAL_STAGES}: ${stage.labelEn}"
        }
    }
}
