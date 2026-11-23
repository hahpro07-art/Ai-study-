package com.example.core

import com.example.data.ai.GeminiModelOption
import kotlinx.coroutines.TimeoutCancellationException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

/**
 * Guaranteed active 3-step Gemini model cascade.
 * Never includes shut down/deprecated gemini-2.* or gemini-3.1-* models.
 */
object AiFallbackPolicy {
    fun buildCandidateModelIds(selectedModel: GeminiModelOption): List<String> = listOf(
        selectedModel.modelId,
        GeminiModelOption.GEMINI_3_8_FLASH.modelId,
        GeminiModelOption.GEMINI_3_5_FLASH_LITE.modelId
    ).distinct()
}

/**
 * Pure file naming utilities ensuring multi-format renames preserve `.docx`, `.pptx`, `.txt`, `.jpg`, `.png`, etc.
 */
object FileNameUtils {
    private val supportedExtensions = setOf(
        ".pdf", ".docx", ".pptx", ".txt", ".md", ".csv",
        ".jpg", ".jpeg", ".png", ".webp"
    )

    fun splitBaseAndExtension(fileName: String): Pair<String, String> {
        val trimmed = fileName.trim()
        val lastDot = trimmed.lastIndexOf('.')
        if (lastDot <= 0 || lastDot >= trimmed.lastIndex) {
            return trimmed to ""
        }
        val base = trimmed.substring(0, lastDot)
        val ext = trimmed.substring(lastDot)
        return base to ext
    }

    fun preserveExtensionOnRename(
        oldFileName: String,
        newInput: String,
        defaultExtension: String = ".pdf"
    ): String {
        val cleanInput = newInput.trim()
        if (cleanInput.isEmpty()) return oldFileName.trim()

        val (_, oldExt) = splitBaseAndExtension(oldFileName)
        val targetExt = oldExt.ifBlank { defaultExtension }
        val lowerInput = cleanInput.lowercase()

        if (targetExt.isNotBlank() && lowerInput.endsWith(targetExt.lowercase())) {
            return cleanInput
        }

        // If user explicitly provided a recognized extension that matches a valid file type, respect it;
        // otherwise preserve the original file's extension without mangling.
        val (_, inputExt) = splitBaseAndExtension(cleanInput)
        if (inputExt.isNotBlank() && inputExt.lowercase() in supportedExtensions && oldExt.isBlank()) {
            return cleanInput
        }

        val cleanBase = if (targetExt.isNotBlank() && lowerInput.endsWith(".")) {
            cleanInput.dropLast(1)
        } else {
            cleanInput
        }
        return if (targetExt.isNotBlank()) "$cleanBase$targetExt" else cleanBase
    }
}

enum class StudyErrorCategory {
    APP_CHECK_OR_FIREBASE_TOKEN,
    INVALID_CUSTOM_API_KEY,
    QUOTA_LIMIT,
    SERVER_OVERLOAD,
    TIMEOUT,
    NETWORK,
    GENERAL
}

/**
 * Huawei / HarmonyOS / EMUI hardware & GMS compatibility utilities.
 */
object HuaweiDeviceCompat {
    fun isHuaweiOrHonorDevice(
        manufacturer: String = android.os.Build.MANUFACTURER.orEmpty(),
        brand: String = android.os.Build.BRAND.orEmpty()
    ): Boolean {
        val combined = "$manufacturer $brand".lowercase()
        return combined.contains("huawei") ||
            combined.contains("honor") ||
            combined.contains("hisilicon")
    }
}

/**
 * Walks deep cause chains and translates cryptic Firebase/AppCheck/REST quota walls into
 * short, actionable Arabic & English diagnostics.
 */
object StudyErrorFormatter {

    private val urlRegex = Regex("https?://\\S+")
    private val whitespaceRegex = Regex("\\s+")

    fun collectCauseChainMessages(error: Throwable, maxDepth: Int = 6): List<String> =
        generateSequence(error) { it.cause }
            .take(maxDepth)
            .flatMap { throwable ->
                sequenceOf(
                    throwable.javaClass.simpleName,
                    throwable.localizedMessage?.trim().orEmpty(),
                    throwable.message?.trim().orEmpty()
                )
            }
            .filter { it.isNotBlank() }
            .distinct()
            .toList()

    fun isAppCheckError(error: Throwable): Boolean {
        val combined = collectCauseChainMessages(error).joinToString(" ").lowercase()
        return containsAppCheckSignature(combined)
    }

    fun isAuthOrAppCheckError(error: Throwable): Boolean {
        val combined = collectCauseChainMessages(error).joinToString(" ").lowercase()
        return containsAppCheckSignature(combined) ||
            containsInvalidKeySignature(combined) ||
            combined.contains("http 401") ||
            combined.contains("http 403")
    }

    fun isTransientOverloadOrRateLimit(error: Throwable): Boolean {
        val combined = collectCauseChainMessages(error).joinToString(" ").lowercase()
        return containsServerOverloadSignature(combined) || containsQuotaSignature(combined)
    }

    fun classifyError(error: Throwable, hasCustomApiKey: Boolean): StudyErrorCategory {
        val chain = generateSequence(error) { it.cause }.take(6).toList()
        val combined = collectCauseChainMessages(error).joinToString(" ").lowercase()

        // Explicit Firebase App Check / "firebase token" / placeholder token always points to App Check
        if (containsAppCheckSignature(combined)) {
            return StudyErrorCategory.APP_CHECK_OR_FIREBASE_TOKEN
        }

        if (containsServerOverloadSignature(combined)) {
            return StudyErrorCategory.SERVER_OVERLOAD
        }

        if (containsQuotaSignature(combined)) {
            return StudyErrorCategory.QUOTA_LIMIT
        }

        // 401 / 403 without a custom key indicates Firebase App Check attestation is blocked/unregistered on device
        if (!hasCustomApiKey && (
                combined.contains("http 401") ||
                    combined.contains("http 403") ||
                    combined.contains("status 401") ||
                    combined.contains("status 403") ||
                    combined.contains("unauthenticated") ||
                    combined.contains("permission_denied") ||
                    combined.contains("permission denied") ||
                    combined.contains("attestation") ||
                    combined.contains("auth token") ||
                    combined.contains("invalid token") ||
                    combined.contains("token fetch") ||
                    combined.contains("obtain token")
                )
        ) {
            return StudyErrorCategory.APP_CHECK_OR_FIREBASE_TOKEN
        }

        if (hasCustomApiKey && (
                containsInvalidKeySignature(combined) ||
                    combined.contains("http 401") ||
                    combined.contains("http 403") ||
                    combined.contains("status 401") ||
                    combined.contains("status 403")
                )
        ) {
            return StudyErrorCategory.INVALID_CUSTOM_API_KEY
        }

        if (chain.any { it is TimeoutCancellationException || it is SocketTimeoutException } ||
            combined.contains("timed out") ||
            combined.contains("timeout")
        ) {
            return StudyErrorCategory.TIMEOUT
        }

        if (chain.any { it is UnknownHostException || it is ConnectException } ||
            combined.contains("unable to resolve host") ||
            combined.contains("failed to connect") ||
            combined.contains("no address associated")
        ) {
            return StudyErrorCategory.NETWORK
        }

        return StudyErrorCategory.GENERAL
    }

    fun formatDetailedError(
        error: Throwable,
        isArabic: Boolean,
        hasCustomApiKey: Boolean,
        fallbackAr: String,
        fallbackEn: String
    ): String {
        val base = if (isArabic) fallbackAr else fallbackEn
        return when (classifyError(error, hasCustomApiKey)) {
            StudyErrorCategory.APP_CHECK_OR_FIREBASE_TOKEN -> {
                val hint = if (isArabic) {
                    "تعذّر التحقق من رمز أمان Firebase App Check على هذا الجهاز (غالباً لأن التطبيق مثبّت كـ APK مباشر أو على جهاز Huawei). للعمل فوراً: افتح «محرك Gemini / مفتاح API» والصق مفتاح Google AI Studio المجاني الخاص بك."
                } else {
                    "Firebase App Check token verification is inactive on this device (common on direct APK installs or Huawei devices). To connect immediately, open \"AI Engine / API Key\" and paste your free Google AI Studio key."
                }
                "$base\n$hint"
            }

            StudyErrorCategory.INVALID_CUSTOM_API_KEY -> {
                val hint = if (isArabic) {
                    "مفتاح Gemini API المدخل غير صالح أو لا يملك الصلاحية. تحقّق من المفتاح في «محرك Gemini / مفتاح API»."
                } else {
                    "Your custom Gemini API key appears invalid or lacks permission. Please verify it in \"AI Engine / API Key\"."
                }
                "$base\n$hint"
            }

            StudyErrorCategory.QUOTA_LIMIT -> {
                val hint = if (isArabic) {
                    "تم تجاوز الحصة المجانية المؤقتة لهذا النموذج. بدّل النموذج إلى «Gemini 3.8 Flash» أو «3.5 Flash-Lite» أو أدخل مفتاح AI Studio من «محرك Gemini»."
                } else {
                    "Temporary Gemini quota limit reached on this model. Switch to Gemini 3.8 Flash / 3.5 Flash-Lite or add an AI Studio key via AI Engine settings."
                }
                "$base\n$hint"
            }

            StudyErrorCategory.SERVER_OVERLOAD -> {
                val hint = if (isArabic) {
                    "خوادم Gemini تشهد ضغطاً مؤقتاً عالياً (HTTP 503). اضغط «إعادة المحاولة» الآن أو بدّل النموذج إلى «Gemini 3.5 Flash-Lite» للاستجابة السريعة."
                } else {
                    "Gemini servers are experiencing temporary high demand (HTTP 503). Tap \"Retry\" now or switch to Gemini 3.5 Flash-Lite for immediate response."
                }
                "$base\n$hint"
            }

            StudyErrorCategory.TIMEOUT -> {
                val hint = if (isArabic) {
                    "انتهت مهلة الاتصال بالخادم لطول المحتوى. حاول مجدداً أو اختر «Gemini 3.5 Flash-Lite» للسرعة."
                } else {
                    "The request timed out due to payload size or slow network. Retry or switch to Gemini 3.5 Flash-Lite."
                }
                "$base\n$hint"
            }

            StudyErrorCategory.NETWORK -> {
                val hint = if (isArabic) {
                    "تعذّر الوصول إلى خادم Gemini. تأكد من اتصال الإنترنت ثم أعد المحاولة."
                } else {
                    "Could not reach Gemini servers. Please check your internet connection and retry."
                }
                "$base\n$hint"
            }

            StudyErrorCategory.GENERAL -> {
                val detail = sanitizeRawMessage(error)
                if (detail.isNotBlank()) "$base\n$detail" else base
            }
        }
    }

    fun sanitizeRawMessage(error: Throwable): String {
        val raw = generateSequence(error) { it.cause }
            .take(6)
            .mapNotNull { it.localizedMessage?.trim()?.takeIf { msg -> msg.isNotBlank() } }
            .firstOrNull { !it.equals(error.javaClass.simpleName, ignoreCase = true) }
            .orEmpty()

        if (raw.isBlank()) return ""

        val cleanedLines = raw.lines()
            .asSequence()
            .map { line -> line.replace(urlRegex, "").trim() }
            .filter { line ->
                val lower = line.lowercase()
                line.isNotBlank() &&
                    !lower.startsWith("quota exceeded for metric:") &&
                    !lower.startsWith("generate_content_free_tier") &&
                    !lower.startsWith("for more information on this error") &&
                    !lower.startsWith("to monitor your current usage") &&
                    !lower.startsWith("please retry in")
            }
            .joinToString(" ")
            .replace(whitespaceRegex, " ")
            .trim()

        return cleanedLines.take(200)
    }

    private fun containsAppCheckSignature(combinedLower: String): Boolean =
        combinedLower.contains("appcheck") ||
            combinedLower.contains("app check") ||
            combinedLower.contains("firebase token") ||
            combinedLower.contains("placeholder token") ||
            combinedLower.contains("firebaseappcheck") ||
            combinedLower.contains("debug_secret") ||
            combinedLower.contains("attestation")

    private fun containsInvalidKeySignature(combinedLower: String): Boolean =
        combinedLower.contains("api key not valid") ||
            combinedLower.contains("api_key_invalid") ||
            combinedLower.contains("invalid api key")

    private fun containsServerOverloadSignature(combinedLower: String): Boolean =
        combinedLower.contains("http 503") ||
            combinedLower.contains("status 503") ||
            combinedLower.contains("http 502") ||
            combinedLower.contains("http 504") ||
            combinedLower.contains("http 500") ||
            combinedLower.contains("high demand") ||
            combinedLower.contains("experiencing high demand") ||
            combinedLower.contains("model is overloaded") ||
            combinedLower.contains("overloaded") ||
            combinedLower.contains("service unavailable") ||
            combinedLower.contains("temporarily unavailable")

    private fun containsQuotaSignature(combinedLower: String): Boolean =
        combinedLower.contains("quota exceeded") ||
            combinedLower.contains("limit: 0") ||
            combinedLower.contains("rate-limits") ||
            combinedLower.contains("rate limit") ||
            combinedLower.contains("resource_exhausted") ||
            combinedLower.contains("http 429") ||
            combinedLower.contains("status 429") ||
            combinedLower.contains("too many requests")
}
