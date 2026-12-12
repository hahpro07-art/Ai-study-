package com.example.domain.ocr

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Adaptive execution profiles for On-Device Unlimited-OCR-2 (Section 7).
 * Every profile enforces sequential single-model loading (never multiple model copies in RAM)
 * and mandatory thermal & memory monitoring.
 */
enum class LocalOcrPerformanceProfile(
    val storageKey: String,
    val labelEn: String,
    val labelAr: String,
    val maxImageSidePx: Int,
    val maxOutputTokens: Int,
    val jpegQuality: Int,
    val interPageCooldownMs: Long,
    val unloadAfterBatch: Boolean,
    val allowBackgroundProcessing: Boolean,
    val preferCpuOnly: Boolean
) {
    BATTERY_SAVER(
        storageKey = "battery_saver",
        labelEn = "Battery Saver",
        labelAr = "توفير البطارية",
        maxImageSidePx = 960,
        maxOutputTokens = 2048,
        jpegQuality = 84,
        interPageCooldownMs = 450L,
        unloadAfterBatch = true,
        allowBackgroundProcessing = false,
        preferCpuOnly = true
    ),
    BALANCED(
        storageKey = "balanced",
        labelEn = "Balanced",
        labelAr = "متوازن",
        maxImageSidePx = 1152,
        maxOutputTokens = 3072,
        jpegQuality = 88,
        interPageCooldownMs = 180L,
        unloadAfterBatch = true,
        allowBackgroundProcessing = true,
        preferCpuOnly = false
    ),
    PERFORMANCE(
        storageKey = "performance",
        labelEn = "Performance",
        labelAr = "أداء عالٍ",
        maxImageSidePx = 1344,
        maxOutputTokens = 4096,
        jpegQuality = 92,
        interPageCooldownMs = 0L,
        unloadAfterBatch = false,
        allowBackgroundProcessing = true,
        preferCpuOnly = false
    );

    companion object {
        fun fromKey(raw: String?): LocalOcrPerformanceProfile =
            entries.firstOrNull { it.storageKey.equals(raw?.trim(), ignoreCase = true) } ?: BALANCED
    }
}

/**
 * Real-time execution status of the local OCR session (supports pause/resume/cancel & safety stops).
 */
enum class LocalOcrSessionState {
    IDLE,
    LOADING_MODEL,
    RUNNING,
    PAUSED_BY_USER,
    THROTTLED_THERMAL,
    STOPPED_LOW_MEMORY,
    STOPPED_THERMAL,
    BLOCKED_INCOMPATIBLE
}

/**
 * Measured real-device performance telemetry captured during actual local OCR runs so users and
 * testers on Huawei MatePad 11.5 (3rd Gen) can inspect exact numbers directly in ScholarAI.
 */
data class LocalOcrTelemetrySnapshot(
    val lastModelLoadTimeMs: Long = 0L,
    val lastPageLatencyMs: Long = 0L,
    val avgPageLatencyMs: Long = 0L,
    val totalMeasuredPages: Int = 0,
    val peakObservedUsedRamMb: Long = 0L,
    val lastAvailableRamMb: Long = 0L,
    val lastThermalLevel: DeviceThermalLevel = DeviceThermalLevel.UNKNOWN,
    val thermalThrottleCount: Int = 0,
    val memorySafetyStopCount: Int = 0,
    val effectiveProfile: LocalOcrPerformanceProfile = LocalOcrPerformanceProfile.BALANCED,
    val activeBackendLabel: String = "",
    val sessionState: LocalOcrSessionState = LocalOcrSessionState.IDLE,
    val lastSafetyNotice: String = ""
)

/**
 * Structured exception thrown when local OCR refuses to load or pauses safely to protect the tablet
 * from OOM, thermal damage, incompatibility, or strict local-only mode enforcement.
 */
class LocalOcrSafetyException(
    val stopReason: StopReason,
    override val message: String,
    cause: Throwable? = null
) : RuntimeException(message, cause) {
    enum class StopReason {
        INCOMPATIBLE_DEVICE,
        LOW_MEMORY,
        THERMAL_CRITICAL,
        MODEL_LOAD_FAILED,
        PAUSED_OR_CANCELLED,
        LOCAL_ONLY_CLOUD_BLOCKED
    }
}

/**
 * Result of a pre-page safety & thermal evaluation.
 */
data class PrePageSafetyVerdict(
    val allowedToProceed: Boolean,
    val effectiveProfile: LocalOcrPerformanceProfile,
    val throttledForHeat: Boolean = false,
    val extraCooldownMs: Long = 0L,
    val stopReason: LocalOcrSafetyException.StopReason? = null,
    val humanMessageEn: String = "",
    val humanMessageAr: String = ""
)

/**
 * Pure adaptive governance evaluator: picks the safest execution profile and decides whether
 * model loading or the next page may proceed based on live memory, thermal, and Huawei state.
 */
object LocalOcrSafetyGovernor {

    fun resolveEffectiveProfile(
        requestedProfile: LocalOcrPerformanceProfile,
        autoSelect: Boolean,
        report: DeviceOcrCompatibilityReport
    ): LocalOcrPerformanceProfile {
        val caps = report.capabilities
        val base = if (autoSelect) report.recommendedProfile else requestedProfile

        // Thermal protection is ALWAYS mandatory even in Performance mode (Section 7)
        if (caps.thermalLevel.shouldThrottle || caps.isPowerSaveMode) {
            return LocalOcrPerformanceProfile.BATTERY_SAVER
        }

        // Under tight free RAM (< 2.8 GB), step down Performance -> Balanced or Battery Saver
        val availBytes = caps.availableRamBytes
        if (availBytes in 1L until (2_600L * 1024L * 1024L)) {
            return LocalOcrPerformanceProfile.BATTERY_SAVER
        }
        if (base == LocalOcrPerformanceProfile.PERFORMANCE &&
            (availBytes in 1L until (3_800L * 1024L * 1024L) || caps.isHuaweiDevice)
        ) {
            return LocalOcrPerformanceProfile.BALANCED
        }
        return base
    }

    /**
     * Resolves the safe LiteRT-LM accelerator backend list for a given device + profile.
     * NEVER forces OpenCL GPU on Huawei Maleoon or unverified drivers unless the user explicitly
     * chose GPU_FIRST outside auto-Huawei safety (and even then always keeps CPU fallback).
     */
    fun resolveSafeAcceleratorPreference(
        requestedAccelerator: LocalOcrAcceleratorPreference,
        effectiveProfile: LocalOcrPerformanceProfile,
        caps: RawDeviceCapabilities,
        isAutoProfile: Boolean
    ): LocalOcrAcceleratorPreference {
        if (effectiveProfile.preferCpuOnly) return LocalOcrAcceleratorPreference.CPU_ONLY
        if (!caps.isGpuAccelerationVerifiedSafe) {
            // On Huawei Maleoon / HarmonyOS or devices without verified OpenCL, default safely to CPU
            if (isAutoProfile || caps.isMaleoonGpu || caps.isHuaweiDevice) {
                return LocalOcrAcceleratorPreference.CPU_ONLY
            }
        }
        return requestedAccelerator
    }

    fun evaluateBeforeModelLoad(
        report: DeviceOcrCompatibilityReport
    ): PrePageSafetyVerdict {
        val caps = report.capabilities
        if (report.outcome == DeviceCompatibilityOutcome.NOT_COMPATIBLE) {
            return PrePageSafetyVerdict(
                allowedToProceed = false,
                effectiveProfile = LocalOcrPerformanceProfile.BATTERY_SAVER,
                stopReason = LocalOcrSafetyException.StopReason.INCOMPATIBLE_DEVICE,
                humanMessageEn = report.detailReasonEn,
                humanMessageAr = report.detailReasonAr
            )
        }
        if (caps.thermalLevel.shouldPause) {
            return PrePageSafetyVerdict(
                allowedToProceed = false,
                effectiveProfile = LocalOcrPerformanceProfile.BATTERY_SAVER,
                stopReason = LocalOcrSafetyException.StopReason.THERMAL_CRITICAL,
                humanMessageEn = "Tablet temperature is too high (${caps.thermalLevel.labelEn}). Local OCR paused to prevent overheating.",
                humanMessageAr = "حرارة الجهاز مرتفعة جداً (${caps.thermalLevel.labelAr}). تم إيقاف OCR المحلي مؤقتاً لحماية الجهاز."
            )
        }
        if (caps.isSystemLowMemory ||
            (caps.availableRamBytes in 1L until LocalOcrDeviceDiagnostics.MIN_SAFE_AVAIL_RAM_FOR_LOAD_BYTES)
        ) {
            val freeMb = caps.availableRamBytes / (1024L * 1024L)
            return PrePageSafetyVerdict(
                allowedToProceed = false,
                effectiveProfile = LocalOcrPerformanceProfile.BATTERY_SAVER,
                stopReason = LocalOcrSafetyException.StopReason.LOW_MEMORY,
                humanMessageEn = "Available RAM (${freeMb} MB) is below the safe 2200 MB floor for loading Unlimited-OCR-2. Stopped before system freeze.",
                humanMessageAr = "الذاكرة الحرة (${freeMb} MB) أقل من الحد الآمن (2200 MB) لتحميل Unlimited-OCR-2. تم الإيقاف قبل تجمد الجهاز."
            )
        }
        return PrePageSafetyVerdict(
            allowedToProceed = true,
            effectiveProfile = report.recommendedProfile
        )
    }

    fun evaluateBeforeNextPage(
        caps: RawDeviceCapabilities,
        requestedProfile: LocalOcrPerformanceProfile,
        autoSelect: Boolean,
        report: DeviceOcrCompatibilityReport
    ): PrePageSafetyVerdict {
        if (caps.thermalLevel.shouldPause) {
            return PrePageSafetyVerdict(
                allowedToProceed = false,
                effectiveProfile = LocalOcrPerformanceProfile.BATTERY_SAVER,
                throttledForHeat = true,
                stopReason = LocalOcrSafetyException.StopReason.THERMAL_CRITICAL,
                humanMessageEn = "Device reached ${caps.thermalLevel.labelEn} thermal state. OCR paused safely — completed pages are saved.",
                humanMessageAr = "وصل الجهاز إلى حالة حرارة (${caps.thermalLevel.labelAr}). تم إيقاف OCR مؤقتاً مع حفظ جميع الصفحات المكتملة."
            )
        }
        if (caps.isSystemLowMemory ||
            (caps.availableRamBytes in 1L until LocalOcrDeviceDiagnostics.MIN_SAFE_AVAIL_RAM_DURING_OCR_BYTES)
        ) {
            val freeMb = caps.availableRamBytes / (1024L * 1024L)
            return PrePageSafetyVerdict(
                allowedToProceed = false,
                effectiveProfile = LocalOcrPerformanceProfile.BATTERY_SAVER,
                stopReason = LocalOcrSafetyException.StopReason.LOW_MEMORY,
                humanMessageEn = "Low memory pressure detected (${freeMb} MB free). OCR stopped safely before OS termination — completed pages are preserved.",
                humanMessageAr = "تم رصد ضغط ذاكرة منخفض (${freeMb} MB متاحة). تم إيقاف OCR بأمان قبل إغلاق التطبيق مع حفظ الصفحات المكتملة."
            )
        }

        val effective = resolveEffectiveProfile(requestedProfile, autoSelect, report)
        val throttled = caps.thermalLevel.shouldThrottle
        val extraCooldown = when {
            caps.thermalLevel == DeviceThermalLevel.MODERATE -> 900L
            caps.thermalLevel == DeviceThermalLevel.LIGHT -> 250L
            else -> 0L
        }
        return PrePageSafetyVerdict(
            allowedToProceed = true,
            effectiveProfile = effective,
            throttledForHeat = throttled,
            extraCooldownMs = effective.interPageCooldownMs + extraCooldown
        )
    }
}

/**
 * Thread-safe pause / resume / cancel controller for multi-page local OCR sessions (Section 9).
 */
class LocalOcrSessionController {
    private val _paused = MutableStateFlow(false)
    val isPausedFlow: StateFlow<Boolean> = _paused.asStateFlow()

    @Volatile
    private var cancelledFlag: Boolean = false

    val isPaused: Boolean get() = _paused.value
    val isCancelled: Boolean get() = cancelledFlag

    fun beginSession() {
        cancelledFlag = false
        _paused.value = false
    }

    fun pause() {
        _paused.value = true
    }

    fun resume() {
        _paused.value = false
    }

    fun cancel() {
        cancelledFlag = true
        _paused.value = false
    }

    /**
     * Suspends cleanly while paused without blocking the UI thread, waking immediately on resume or cancel.
     */
    suspend fun awaitIfPaused() {
        while (_paused.value && !cancelledFlag) {
            delay(150L)
        }
        if (cancelledFlag) {
            throw LocalOcrSafetyException(
                stopReason = LocalOcrSafetyException.StopReason.PAUSED_OR_CANCELLED,
                message = "Local OCR cancelled by user."
            )
        }
    }
}
