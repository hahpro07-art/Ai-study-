package com.example.experimental.core

import com.example.experimental.config.ExperimentalTaskKind
import com.example.experimental.providers.ExperimentalSourcePassage

/**
 * Isolated prompt builder for open-weight scientific models (Qwen 2.5, Gemma 2, Microsoft Phi-3.5).
 *
 * Enforces:
 * - Strict grounding in retrieved PDF source passages.
 * - Mandatory source-page citations in the format `[documentName - صفحة X | "exact quote"]` (or `page X`).
 * - Zero fabrication of page numbers or scientific facts outside the provided context.
 * - Clean human-readable Unicode scientific notation (e.g., `Na⁺`, `K⁺`, `Ca²⁺`, `H₂O`, `→`)
 *   without internal block IDs or raw LaTeX backslashes.
 */
object ExperimentalPromptBuilder {

    fun buildSystemInstruction(
        taskKind: ExperimentalTaskKind,
        languageCode: String,
        requireStructuredJson: Boolean
    ): String {
        val isArabic = languageCode.lowercase().startsWith("ar")
        return buildString {
            if (isArabic) {
                appendLine("أنت محرك الذكاء الاصطناعي الأكاديمي التجريبي في ScholarAI.")
                appendLine("قواعد صارمة لا يمكن تجاوزها:")
                appendLine("1. اعتمد حصرياً على المقاطع المرجعية المستخرجة من المستند والمرفقة في السياق.")
                appendLine("2. وثّق كل معلومة أو تعريف أو آلية علمية برقم الصفحة والاقتباس الحرفي بهذا التنسيق الدقيق:")
                appendLine("   [اسم_الملف.pdf - صفحة X | \"اقتباس حرفي قصير من النص\"]")
                appendLine("3. يُمنع منعاً باتاً اختلاق أرقام صفحات أو اقتباسات غير موجودة في المقاطع المرفقة.")
                appendLine("4. اكتب الرموز العلمية والأيونات والمعادلات بصيغة Unicode واضحة للطالب (مثل Na⁺ و K⁺ و Ca²⁺ و H₂O و →) ولا تستخدم أوامر LaTeX خام أو وسوم برمجية داخلية.")
            } else {
                appendLine("You are the ScholarAI Experimental Scientific AI Engine.")
                appendLine("Mandatory Grounding & Citation Rules:")
                appendLine("1. Rely strictly on the retrieved source document passages provided in the context.")
                appendLine("2. Cite every scientific claim, definition, or mechanism with its exact page number and verbatim quote:")
                appendLine("   [fileName.pdf - page X | \"short exact quote from passage\"]")
                appendLine("3. NEVER fabricate page numbers or quotes that do not appear in the provided passages.")
                appendLine("4. Use clean Unicode scientific symbols (Na⁺, K⁺, Ca²⁺, H₂O, →) instead of raw LaTeX backslashes or internal block tags.")
            }

            when (taskKind) {
                ExperimentalTaskKind.SCIENTIFIC_EXPLANATION ->
                    appendLine("5. Explain the scientific mechanism step-by-step with academic precision and preserve English scientific terms in parentheses.")
                ExperimentalTaskKind.QUESTION_ANSWERING ->
                    appendLine("5. Answer the question directly, accurately, and concisely using the retrieved evidence.")
                ExperimentalTaskKind.SUMMARIZATION ->
                    appendLine("5. Summarize all core concepts, mechanisms, and key definitions covered in the passages.")
                ExperimentalTaskKind.STRUCTURED_JSON ->
                    appendLine("5. Output ONLY a valid JSON object with keys: \"query\", \"summary\", and \"keyPoints\" (array of objects with \"pageNumber\", \"claim\", \"exactQuote\").")
                ExperimentalTaskKind.TEXT_GENERATION ->
                    appendLine("5. Provide a clear, well-structured academic response.")
            }

            if (requireStructuredJson) {
                appendLine("IMPORTANT: Return raw valid JSON only without markdown code fences.")
            }
        }.trim()
    }

    fun buildUserPromptWithContext(
        userQuery: String,
        passages: List<ExperimentalSourcePassage>,
        languageCode: String
    ): String {
        if (passages.isEmpty()) return userQuery.trim()
        val isArabic = languageCode.lowercase().startsWith("ar")

        return buildString {
            if (isArabic) {
                appendLine("=== المقاطع المرجعية المستخرجة من المستند ===")
            } else {
                appendLine("=== RETRIEVED SOURCE DOCUMENT PASSAGES ===")
            }

            for ((index, p) in passages.withIndex()) {
                appendLine("--- Passage #${index + 1} ---")
                appendLine("Document: ${p.documentName} (ID: ${p.documentId})")
                appendLine("Page: ${p.pageNumber}")
                if (p.sectionHeading.isNotBlank()) {
                    appendLine("Heading: ${p.sectionHeading}")
                }
                appendLine("Content:")
                appendLine(p.text.trim())
                appendLine()
            }

            if (isArabic) {
                appendLine("=== سؤال أو طلب الطالب ===")
                appendLine(userQuery.trim())
                appendLine()
                appendLine("تذكير: وثّق كل نقطة علمية بالتنسيق [اسم_الملف - صفحة X | \"اقتباس حرفي\"] من المقاطع أعلاه فقط.")
            } else {
                appendLine("=== STUDENT QUESTION / TASK ===")
                appendLine(userQuery.trim())
                appendLine()
                appendLine("Reminder: Cite every scientific point using [fileName - page X | \"exact quote\"] strictly from the passages above.")
            }
        }.trim()
    }
}
