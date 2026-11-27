package com.example.domain.ai

import com.example.core.AppLanguage
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * Individual user-authored custom study note attached to a specific PDF document (or globally)
 * that the AI actively references alongside the PDF material.
 */
data class CustomMemoryNote(
    val id: String = "note_${UUID.randomUUID().toString().replace("-", "").take(10)}",
    val title: String = "",
    val content: String = "",
    val pageHint: Int? = null,
    val createdAtMillis: Long = System.currentTimeMillis()
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("title", title)
        put("content", content)
        if (pageHint != null) put("pageHint", pageHint)
        put("createdAtMillis", createdAtMillis)
    }

    companion object {
        fun fromJson(obj: JSONObject): CustomMemoryNote? {
            val content = obj.optString("content", "").trim()
            if (content.isBlank()) return null
            val pageHint = if (obj.has("pageHint") && !obj.isNull("pageHint")) {
                obj.optInt("pageHint", -1).takeIf { it > 0 }
            } else null
            return CustomMemoryNote(
                id = obj.optString("id", "").ifBlank {
                    "note_${UUID.randomUUID().toString().replace("-", "").take(10)}"
                },
                title = obj.optString("title", "").trim(),
                content = content,
                pageHint = pageHint,
                createdAtMillis = obj.optLong("createdAtMillis", System.currentTimeMillis())
            )
        }

        fun encodeList(notes: List<CustomMemoryNote>): String {
            val arr = JSONArray()
            notes.forEach { arr.put(it.toJson()) }
            return arr.toString()
        }

        fun decodeList(json: String): List<CustomMemoryNote> {
            if (json.isBlank()) return emptyList()
            return runCatching {
                val arr = JSONArray(json)
                val result = ArrayList<CustomMemoryNote>(arr.length())
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    fromJson(obj)?.let { result.add(it) }
                }
                result
            }.getOrDefault(emptyList())
        }
    }
}

/**
 * Tier 1: Global Memory & Custom Instructions persisted across ALL subjects & PDFs.
 */
data class GlobalAiMemoryConfig(
    val globalInstructions: String = "",
    val globalMemoryEnabled: Boolean = true,
    val documentMemoryEnabled: Boolean = true,
    val sessionContextEnabled: Boolean = true,
    val customNotesEnabled: Boolean = true
) {
    fun toJsonString(): String = JSONObject().apply {
        put("globalInstructions", globalInstructions)
        put("globalMemoryEnabled", globalMemoryEnabled)
        put("documentMemoryEnabled", documentMemoryEnabled)
        put("sessionContextEnabled", sessionContextEnabled)
        put("customNotesEnabled", customNotesEnabled)
    }.toString()

    companion object {
        fun fromJsonString(raw: String): GlobalAiMemoryConfig {
            if (raw.isBlank()) return GlobalAiMemoryConfig()
            return runCatching {
                val obj = JSONObject(raw)
                GlobalAiMemoryConfig(
                    globalInstructions = obj.optString("globalInstructions", ""),
                    globalMemoryEnabled = obj.optBoolean("globalMemoryEnabled", true),
                    documentMemoryEnabled = obj.optBoolean("documentMemoryEnabled", true),
                    sessionContextEnabled = obj.optBoolean("sessionContextEnabled", true),
                    customNotesEnabled = obj.optBoolean("customNotesEnabled", true)
                )
            }.getOrDefault(GlobalAiMemoryConfig())
        }
    }
}

/**
 * Tier 2 & 4: Document-Isolated Memory & Custom Notes strictly bound to a single [pdfFileId].
 * Never bleeds across different PDF documents!
 */
data class DocumentAiMemory(
    val pdfFileId: String,
    val subjectId: String = "",
    val documentInstructions: String = "",
    val customNotes: List<CustomMemoryNote> = emptyList(),
    val isEnabled: Boolean = true,
    val updatedAtMillis: Long = System.currentTimeMillis()
)

/**
 * 1-tap academic custom instruction templates tailored for university & medical students.
 */
data class AiInstructionPreset(
    val id: String,
    val labelAr: String,
    val labelEn: String,
    val instructionAr: String,
    val instructionEn: String
)

object AiInstructionPresets {
    val ALL: List<AiInstructionPreset> = listOf(
        AiInstructionPreset(
            id = "simple_clear",
            labelAr = "شرح مبسّط",
            labelEn = "Simple Explanations",
            instructionAr = "اشرح لي المعلومات بطريقة مبسطة وواضحة خطوة بخطوة.",
            instructionEn = "Explain concepts in clear, simple step-by-step language."
        ),
        AiInstructionPreset(
            id = "bilingual_terms",
            labelAr = "مصطلحات إنجليزية + شرح عربي",
            labelEn = "English Terms + Arabic",
            instructionAr = "استخدم المصطلحات العلمية باللغة الإنجليزية مع شرحها الدقيق بالعربية.",
            instructionEn = "Keep scientific terminology in English paired with clear Arabic explanations."
        ),
        AiInstructionPreset(
            id = "no_omission",
            labelAr = "لا تختصر المهم",
            labelEn = "Never Omit Key Details",
            instructionAr = "لا تختصر المعلومات المهمة أو القيم الرقمية أو الاستثناءات.",
            instructionEn = "Do not omit critical facts, numerical thresholds, or exceptions."
        ),
        AiInstructionPreset(
            id = "exam_focus",
            labelAr = "تركيز للامتحان",
            labelEn = "Exam High-Yield Focus",
            instructionAr = "ركّز على النقاط التي يمكن أن تأتي في الامتحان والفروقات الدقيقة بين المفاهيم.",
            instructionEn = "Highlight high-yield exam points, traps, and subtle distinctions."
        ),
        AiInstructionPreset(
            id = "connect_prior",
            labelAr = "ربط بالمعلومات السابقة",
            labelEn = "Connect Prior Knowledge",
            instructionAr = "اربط المعلومات الجديدة بالمعلومات والمفاهيم السابقة في نفس الملف.",
            instructionEn = "Explicitly connect new concepts back to earlier concepts in this document."
        ),
        AiInstructionPreset(
            id = "clinical_examples",
            labelAr = "أمثلة سريرية طبية",
            labelEn = "Clinical Examples",
            instructionAr = "استخدم أمثلة سريرية وتطبيقية واضحة عند شرح المواضيع الطبية والعلمية.",
            instructionEn = "Include concrete clinical or applied real-world examples when explaining medical/scientific topics."
        ),
        AiInstructionPreset(
            id = "structured_summary",
            labelAr = "ملخصات منظمة",
            labelEn = "Structured Summaries",
            instructionAr = "عندما أطلب ملخصاً، أنشئ ملخصاً منظماً بعناوين ونقاط واضحة ومرتبة.",
            instructionEn = "Whenever I ask for a summary, produce a well-structured summary with clear headings and concise bullets."
        )
    )
}

/**
 * Pure-Kotlin prompt composer combining all 4 memory tiers with strict document isolation
 * and source-grounding precedence (Document PDF stays primary authority; never cross-contaminates documents).
 */
object AiMemoryPromptComposer {

    fun composeMemoryPromptBlock(
        globalConfig: GlobalAiMemoryConfig,
        documentMemory: DocumentAiMemory?,
        activePdfFileId: String?,
        activePdfFileName: String?,
        language: AppLanguage
    ): String {
        val sections = mutableListOf<String>()

        // 1. Global Custom Instructions (if enabled)
        if (globalConfig.globalMemoryEnabled && globalConfig.globalInstructions.isNotBlank()) {
            sections.add(
                """
                [GLOBAL USER STUDY INSTRUCTIONS — APPLY TO STYLE & DEPTH]:
                ${globalConfig.globalInstructions.trim().take(1200)}
                """.trimIndent()
            )
        }

        // 2. Document-Specific Memory (STRICTLY isolated to activePdfFileId!)
        val matchedDocMemory = documentMemory?.takeIf {
            it.isEnabled &&
                !activePdfFileId.isNullOrBlank() &&
                it.pdfFileId == activePdfFileId
        }

        if (globalConfig.documentMemoryEnabled &&
            matchedDocMemory != null &&
            matchedDocMemory.documentInstructions.isNotBlank()
        ) {
            val docLabel = activePdfFileName?.ifBlank { activePdfFileId } ?: activePdfFileId.orEmpty()
            sections.add(
                """
                [DOCUMENT-SPECIFIC MEMORY FOR "$docLabel" ONLY — DO NOT MIX WITH OTHER FILES]:
                ${matchedDocMemory.documentInstructions.trim().take(1200)}
                """.trimIndent()
            )
        }

        // 3. User Custom Study Notes for this Document (if enabled)
        if (globalConfig.customNotesEnabled &&
            matchedDocMemory != null &&
            matchedDocMemory.customNotes.isNotEmpty()
        ) {
            val notesBlock = matchedDocMemory.customNotes.take(15).joinToString("\n") { note ->
                val pageTag = note.pageHint?.let { " (p. $it)" }.orEmpty()
                val titlePrefix = note.title.takeIf { it.isNotBlank() }?.let { "$it: " }.orEmpty()
                "- $titlePrefix${note.content.trim().take(320)}$pageTag"
            }
            sections.add(
                """
                [STUDENT'S CUSTOM NOTES FOR THIS DOCUMENT — INTEGRATE WHEN RELEVANT]:
                $notesBlock
                """.trimIndent()
            )
        }

        if (sections.isEmpty()) return ""

        val groundingGuard = if (language == AppLanguage.AR) {
            "تذكير إلزامي: اتّبع تعليمات الطالب أعلاه في أسلوب الشرح والتنظيم، مع بقاء محتوى ملف الـ PDF الحالي المصدر الأساسي المرجعي وذكر رقم الصفحة دائماً، وعدم اختراع معلومات غير موجودة في الملف دون توضيح أنها خارج الملف."
        } else {
            "Mandatory Guardrail: Follow the student's instructions above for style, depth, and organization while keeping the current PDF document as the primary authoritative source, citing page numbers whenever possible, and clearly labeling any outside supplementary knowledge."
        }

        return buildString {
            appendLine("USER AI MEMORY & CUSTOM INSTRUCTIONS:")
            sections.forEach { sec ->
                appendLine(sec)
            }
            appendLine(groundingGuard)
        }.trim()
    }
}
