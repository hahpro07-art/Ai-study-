package com.example.domain.ocr

import android.app.ActivityManager
import android.content.Context
import android.content.pm.PackageManager
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.GLES20
import android.os.Build
import android.os.Debug
import android.os.PowerManager
import android.os.StatFs
import java.io.File
import java.util.Locale

/**
 * Three-tier device compatibility verdict for running local Unlimited-OCR-2 (`int8`, ~3.81 GB)
 * via LiteRT-LM on Android / Huawei HarmonyOS devices.
 */
enum class DeviceCompatibilityOutcome {
    FULLY_COMPATIBLE,
    PARTIALLY_COMPATIBLE,
    NOT_COMPATIBLE
}

/**
 * Thermal severity bucket mapped from Android's [PowerManager.getCurrentThermalStatus] (API 29+).
 */
enum class DeviceThermalLevel(val severityRank: Int, val labelEn: String, val labelAr: String) {
    UNKNOWN(0, "Unknown", "غير متاح"),
    NONE(0, "Cool", "طبيعي"),
    LIGHT(1, "Warm (Light)", "دافئ قليلاً"),
    MODERATE(2, "Moderate Heat", "حرارة متوسطة"),
    SEVERE(3, "Hot (Throttled)", "ساخن — إبطاء تلقائي"),
    CRITICAL(4, "Critical Heat", "حرارة حرجة — إيقاف مؤقت"),
    EMERGENCY(5, "Emergency Heat", "حرارة طارئة — إيقاف فوري");

    val shouldThrottle: Boolean get() = severityRank >= MODERATE.severityRank
    val shouldPause: Boolean get() = severityRank >= SEVERE.severityRank
}

/**
 * Raw runtime hardware/OS probe snapshot. Zero hardcoded device specs — every field is collected
 * dynamically from the device's OS, ActivityManager, PowerManager, StatFs, /proc/cpuinfo, and EGL.
 */
data class RawDeviceCapabilities(
    val manufacturer: String,
    val brand: String,
    val model: String,
    val deviceHardware: String,
    val socModel: String,
    val cpuInfoHardware: String,
    val supportedAbis: List<String>,
    val cpuCoreCount: Int,
    val androidSdkInt: Int,
    val androidRelease: String,
    val harmonyOsVersion: String,
    val emuiOrMagicOsVersion: String,
    val gpuRenderer: String,
    val gpuVendor: String,
    val hasOpenClLibrary: Boolean,
    val openClLibraryPath: String,
    val hasVulkan: Boolean,
    val hasNnapi: Boolean,
    val totalRamBytes: Long,
    val availableRamBytes: Long,
    val lowMemoryThresholdBytes: Long,
    val isSystemLowMemory: Boolean,
    val appHeapMaxBytes: Long,
    val appHeapUsedBytes: Long,
    val nativeHeapAllocatedBytes: Long,
    val largeMemoryClassMb: Int,
    val availableStorageBytes: Long,
    val availableCacheBytes: Long,
    val thermalLevel: DeviceThermalLevel,
    val isPowerSaveMode: Boolean,
    val isBackgroundRestricted: Boolean,
    val isIgnoringBatteryOptimizations: Boolean
) {
    val isArm64V8a: Boolean
        get() = supportedAbis.any { it.equals("arm64-v8a", ignoreCase = true) }

    val isHuaweiDevice: Boolean
        get() {
            val combined = "$manufacturer $brand $deviceHardware $socModel $cpuInfoHardware $harmonyOsVersion $emuiOrMagicOsVersion"
                .lowercase(Locale.US)
            return combined.contains("huawei") ||
                combined.contains("kirin") ||
                combined.contains("hisilicon") ||
                harmonyOsVersion.isNotBlank()
        }

    val isKirinChipset: Boolean
        get() {
            val combined = "$socModel $deviceHardware $cpuInfoHardware".lowercase(Locale.US)
            return combined.contains("kirin") || combined.contains("hi36") || combined.contains("hi62") || combined.contains("hisilicon")
        }

    val isMaleoonGpu: Boolean
        get() = "$gpuRenderer $gpuVendor".lowercase(Locale.US).contains("maleoon")

    /**
     * Huawei Maleoon and unverified proprietary GPUs on HarmonyOS can stall or trigger system
     * watchdogs when executing complex OpenCL MoE kernels via ML Drift. Never force GPU on them.
     */
    val isGpuAccelerationVerifiedSafe: Boolean
        get() {
            if (!hasOpenClLibrary) return false
            if (isMaleoonGpu) return false
            val gpuLower = "$gpuRenderer $gpuVendor".lowercase(Locale.US)
            if (isHuaweiDevice && !gpuLower.contains("adreno")) return false
            return gpuLower.contains("adreno") || gpuLower.contains("mali") || gpuLower.contains("immortalis")
        }

    val totalRamGb: Double get() = totalRamBytes / (1024.0 * 1024.0 * 1024.0)
    val availableRamGb: Double get() = availableRamBytes / (1024.0 * 1024.0 * 1024.0)
    val availableStorageGb: Double get() = availableStorageBytes / (1024.0 * 1024.0 * 1024.0)
    val appAvailableHeapMb: Long get() = ((appHeapMaxBytes - appHeapUsedBytes).coerceAtLeast(0L)) / (1024L * 1024L)

    val displayOsEnvironment: String
        get() = buildString {
            if (harmonyOsVersion.isNotBlank()) {
                append("HarmonyOS $harmonyOsVersion (Android $androidRelease / API $androidSdkInt)")
            } else if (emuiOrMagicOsVersion.isNotBlank()) {
                append("$emuiOrMagicOsVersion (Android $androidRelease / API $androidSdkInt)")
            } else {
                append("Android $androidRelease (API $androidSdkInt)")
            }
        }

    val displayChipset: String
        get() = listOf(socModel, cpuInfoHardware, deviceHardware)
            .firstOrNull { it.isNotBlank() && !it.equals("unknown", ignoreCase = true) }
            ?: "ARM64 ($cpuCoreCount cores)"

    val displayGpu: String
        get() = when {
            gpuRenderer.isNotBlank() && gpuVendor.isNotBlank() -> "$gpuRenderer ($gpuVendor)"
            gpuRenderer.isNotBlank() -> gpuRenderer
            else -> "Not exposed (EGL unavailable)"
        }

    val supportedApisSummary: String
        get() = buildList {
            if (isArm64V8a) add("ARM64 NEON/XNNPACK")
            if (hasOpenClLibrary) add(if (isGpuAccelerationVerifiedSafe) "OpenCL (Verified)" else "OpenCL (Unverified/Huawei)")
            if (hasVulkan) add("Vulkan")
            if (hasNnapi) add("NNAPI")
        }.joinToString(" • ").ifBlank { "CPU Only" }
}

/**
 * Full diagnostic & compatibility report produced by [LocalOcrDeviceDiagnostics.evaluate].
 */
data class DeviceOcrCompatibilityReport(
    val capabilities: RawDeviceCapabilities,
    val outcome: DeviceCompatibilityOutcome,
    val recommendedRuntimeEn: String,
    val recommendedRuntimeAr: String,
    val recommendedAccelerator: LocalOcrAcceleratorPreference,
    val recommendedProfile: LocalOcrPerformanceProfile,
    val canLoadModelSafelyNow: Boolean,
    val headlineEn: String,
    val headlineAr: String,
    val detailReasonEn: String,
    val detailReasonAr: String,
    val warningsEn: List<String> = emptyList(),
    val warningsAr: List<String> = emptyList(),
    val minimumRequirementsEn: String = MIN_REQUIREMENTS_EN,
    val minimumRequirementsAr: String = MIN_REQUIREMENTS_AR
) {
    companion object {
        const val MIN_REQUIREMENTS_EN =
            "Minimum for Unlimited-OCR-2 (int8, 3.81 GB): ARM64-v8a CPU, ≥ 8 GB physical RAM (≥ 2.2 GB free at load), ≥ 4.2 GB free storage, LiteRT-LM runtime."
        const val MIN_REQUIREMENTS_AR =
            "الحد الأدنى لتشغيل Unlimited-OCR-2 (int8، 3.81 GB): معالج ARM64-v8a، ذاكرة RAM فعلية ≥ 8 GB (متاح ≥ 2.2 GB عند التحميل)، مساحة فارغة ≥ 4.2 GB، ومحرك LiteRT-LM."
    }
}

/**
 * Runtime hardware, Huawei/HarmonyOS, memory, thermal, and acceleration diagnostics module.
 * All compatibility evaluations are deterministic and pure given a [RawDeviceCapabilities] snapshot,
 * making every edge case testable in Robolectric JVM tests without hardcoding any device model.
 */
object LocalOcrDeviceDiagnostics {

    /** Minimum physical RAM to safely hold memory-mapped 3.81 GB int8 Unlimited-OCR-2 without system freeze. */
    const val MIN_PHYSICAL_RAM_BYTES: Long = 6_500L * 1024L * 1024L // ~6.35 GiB (covers 8 GB tablets whose reported totalMem is ~7.2-7.6 GiB)

    /** Physical RAM threshold where full GPU+large-context execution is comfortable. */
    const val FULL_COMPAT_PHYSICAL_RAM_BYTES: Long = 10_000L * 1024L * 1024L // ~10+ GB RAM devices

    /** Minimum available RAM required right before attempting to load Unlimited-OCR-2 weights. */
    const val MIN_SAFE_AVAIL_RAM_FOR_LOAD_BYTES: Long = 2_200L * 1024L * 1024L // 2.2 GB free RAM

    /** Minimum available RAM during active page inference before pausing safely ahead of LMKD. */
    const val MIN_SAFE_AVAIL_RAM_DURING_OCR_BYTES: Long = 750L * 1024L * 1024L // 750 MB safety cushion

    /** Required free storage when the model is not yet installed (~3.81 GB + 450 MB headroom). */
    const val MIN_FREE_STORAGE_TO_DOWNLOAD_BYTES: Long = 4_250L * 1024L * 1024L

    /** Minimum free cache/temp storage when the model is already installed. */
    const val MIN_FREE_STORAGE_WHEN_INSTALLED_BYTES: Long = 300L * 1024L * 1024L

    private val OPENCL_CANDIDATE_PATHS = listOf(
        "/vendor/lib64/libOpenCL.so",
        "/system/vendor/lib64/libOpenCL.so",
        "/odm/lib64/libOpenCL.so",
        "/system/lib64/libOpenCL.so",
        "/vendor/lib64/egl/libGLES_mali.so"
    )

    @Volatile
    private var cachedGpuInfo: Pair<String, String>? = null

    fun probe(
        context: Context,
        modelsDir: File? = null
    ): RawDeviceCapabilities {
        val appCtx = context.applicationContext
        val am = runCatching { appCtx.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager }.getOrNull()
        val memInfo = ActivityManager.MemoryInfo()
        runCatching { am?.getMemoryInfo(memInfo) }

        val runtime = Runtime.getRuntime()
        val pm = runCatching { appCtx.getSystemService(Context.POWER_SERVICE) as? PowerManager }.getOrNull()

        val thermal = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && pm != null) {
            when (runCatching { pm.currentThermalStatus }.getOrDefault(PowerManager.THERMAL_STATUS_NONE)) {
                PowerManager.THERMAL_STATUS_NONE -> DeviceThermalLevel.NONE
                PowerManager.THERMAL_STATUS_LIGHT -> DeviceThermalLevel.LIGHT
                PowerManager.THERMAL_STATUS_MODERATE -> DeviceThermalLevel.MODERATE
                PowerManager.THERMAL_STATUS_SEVERE -> DeviceThermalLevel.SEVERE
                PowerManager.THERMAL_STATUS_CRITICAL -> DeviceThermalLevel.CRITICAL
                PowerManager.THERMAL_STATUS_EMERGENCY,
                PowerManager.THERMAL_STATUS_SHUTDOWN -> DeviceThermalLevel.EMERGENCY
                else -> DeviceThermalLevel.UNKNOWN
            }
        } else {
            DeviceThermalLevel.UNKNOWN
        }

        val storageTarget = modelsDir
            ?: runCatching { appCtx.getExternalFilesDir("ocr_models") }.getOrNull()
            ?: File(appCtx.filesDir, "ocr_models").also { if (!it.exists()) it.mkdirs() }
        val availStorage = runCatching { StatFs(storageTarget.absolutePath).availableBytes }.getOrDefault(0L)
        val availCache = runCatching { StatFs(appCtx.cacheDir.absolutePath).availableBytes }.getOrDefault(0L)

        val (gpuRenderer, gpuVendor) = detectGpuRendererAndVendor()
        val openClPath = OPENCL_CANDIDATE_PATHS.firstOrNull { path ->
            runCatching { File(path).exists() }.getOrDefault(false)
        }.orEmpty()

        val hasVulkan = runCatching {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.N &&
                appCtx.packageManager.hasSystemFeature(PackageManager.FEATURE_VULKAN_HARDWARE_LEVEL)
        }.getOrDefault(false)

        val isBgRestricted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && am != null) {
            runCatching { am.isBackgroundRestricted }.getOrDefault(false)
        } else false

        val isIgnoringBatteryOpt = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && pm != null) {
            runCatching { pm.isIgnoringBatteryOptimizations(appCtx.packageName) }.getOrDefault(false)
        } else true

        val socModel = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching { Build.SOC_MODEL }.getOrDefault("").orEmpty()
        } else ""

        return RawDeviceCapabilities(
            manufacturer = Build.MANUFACTURER.orEmpty(),
            brand = Build.BRAND.orEmpty(),
            model = Build.MODEL.orEmpty(),
            deviceHardware = Build.HARDWARE.orEmpty(),
            socModel = socModel,
            cpuInfoHardware = readCpuInfoHardware(),
            supportedAbis = Build.SUPPORTED_ABIS?.toList().orEmpty(),
            cpuCoreCount = runtime.availableProcessors().coerceAtLeast(1),
            androidSdkInt = Build.VERSION.SDK_INT,
            androidRelease = Build.VERSION.RELEASE.orEmpty(),
            harmonyOsVersion = detectHarmonyOsVersion(),
            emuiOrMagicOsVersion = detectEmuiOrMagicOsVersion(),
            gpuRenderer = gpuRenderer,
            gpuVendor = gpuVendor,
            hasOpenClLibrary = openClPath.isNotBlank(),
            openClLibraryPath = openClPath,
            hasVulkan = hasVulkan,
            hasNnapi = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1,
            totalRamBytes = memInfo.totalMem.coerceAtLeast(0L),
            availableRamBytes = memInfo.availMem.coerceAtLeast(0L),
            lowMemoryThresholdBytes = memInfo.threshold.coerceAtLeast(0L),
            isSystemLowMemory = memInfo.lowMemory,
            appHeapMaxBytes = runtime.maxMemory().coerceAtLeast(0L),
            appHeapUsedBytes = (runtime.totalMemory() - runtime.freeMemory()).coerceAtLeast(0L),
            nativeHeapAllocatedBytes = runCatching { Debug.getNativeHeapAllocatedSize() }.getOrDefault(0L),
            largeMemoryClassMb = runCatching { am?.largeMemoryClass ?: 256 }.getOrDefault(256),
            availableStorageBytes = availStorage,
            availableCacheBytes = availCache,
            thermalLevel = thermal,
            isPowerSaveMode = runCatching { pm?.isPowerSaveMode ?: false }.getOrDefault(false),
            isBackgroundRestricted = isBgRestricted,
            isIgnoringBatteryOptimizations = isIgnoringBatteryOpt
        )
    }

    /**
     * Pure deterministic evaluator — classifies any probed hardware snapshot into
     * [DeviceCompatibilityOutcome.FULLY_COMPATIBLE], [DeviceCompatibilityOutcome.PARTIALLY_COMPATIBLE],
     * or [DeviceCompatibilityOutcome.NOT_COMPATIBLE], with Huawei/Kirin/HarmonyOS safeguards.
     */
    fun evaluate(
        caps: RawDeviceCapabilities,
        isModelAlreadyInstalled: Boolean,
        loadFailureBlockedReason: String = ""
    ): DeviceOcrCompatibilityReport {
        val warningsEn = mutableListOf<String>()
        val warningsAr = mutableListOf<String>()

        if (caps.isHuaweiDevice || caps.isMaleoonGpu || caps.harmonyOsVersion.isNotBlank()) {
            warningsEn += "Huawei Kirin/HarmonyOS detected: GPU OpenCL is disabled by default to prevent Maleoon driver stalls; using safe ARM64 CPU (XNNPACK) sequential mode."
            warningsAr += "تم اكتشاف جهاز Huawei/HarmonyOS: تم إيقاف تسريع GPU OpenCL افتراضياً لتجنب تجمد تعريف Maleoon، وسيتم التشغيل بأمان عبر معالج ARM64 CPU (XNNPACK) صفحةً بصفحة."
        }
        if (caps.isBackgroundRestricted || !caps.isIgnoringBatteryOptimizations) {
            warningsEn += "Battery optimization or background restriction is active — long local OCR batches should remain in foreground or be resumed page-by-page."
            warningsAr += "تقييد البطارية أو الخلفية مفعّل — يُفضّل إبقاء التطبيق في المقدمة أثناء المسح الطويل، أو استئنافه صفحةً بصفحة بأمان."
        }
        if (caps.thermalLevel.shouldThrottle) {
            warningsEn += "Device temperature is elevated (${caps.thermalLevel.labelEn}) — processing intensity is automatically reduced."
            warningsAr += "حرارة الجهاز مرتفعة (${caps.thermalLevel.labelAr}) — تم خفض شدة المعالجة تلقائياً لحماية الجهاز."
        }

        // Hard blockers -> NOT_COMPATIBLE
        if (!caps.isArm64V8a) {
            return DeviceOcrCompatibilityReport(
                capabilities = caps,
                outcome = DeviceCompatibilityOutcome.NOT_COMPATIBLE,
                recommendedRuntimeEn = "Not Compatible (ARM64-v8a required)",
                recommendedRuntimeAr = "غير متوافق (يتطلب معالج ARM64-v8a)",
                recommendedAccelerator = LocalOcrAcceleratorPreference.CPU_ONLY,
                recommendedProfile = LocalOcrPerformanceProfile.BATTERY_SAVER,
                canLoadModelSafelyNow = false,
                headlineEn = "Not Compatible — 64-bit ARM64 CPU Required",
                headlineAr = "غير متوافق — يتطلب معالج 64-bit ARM64",
                detailReasonEn = "LiteRT-LM native libraries require arm64-v8a (detected ABIs: ${caps.supportedAbis.joinToString()}). Use Native PDF extraction + Cloud/Gemini OCR.",
                detailReasonAr = "مكتبات LiteRT-LM تتطلب معمارية arm64-v8a (المكتشف: ${caps.supportedAbis.joinToString()}). استخدم الاستخراج الأصلي + OCR السحابي/Gemini.",
                warningsEn = warningsEn,
                warningsAr = warningsAr
            )
        }

        if (caps.totalRamBytes > 0L && caps.totalRamBytes < MIN_PHYSICAL_RAM_BYTES) {
            val totalGb = String.format(Locale.US, "%.1f GB", caps.totalRamGb)
            return DeviceOcrCompatibilityReport(
                capabilities = caps,
                outcome = DeviceCompatibilityOutcome.NOT_COMPATIBLE,
                recommendedRuntimeEn = "Not Compatible (Insufficient RAM: $totalGb)",
                recommendedRuntimeAr = "غير متوافق (ذاكرة RAM غير كافية: $totalGb)",
                recommendedAccelerator = LocalOcrAcceleratorPreference.CPU_ONLY,
                recommendedProfile = LocalOcrPerformanceProfile.BATTERY_SAVER,
                canLoadModelSafelyNow = false,
                headlineEn = "Not Compatible — Insufficient Physical RAM ($totalGb)",
                headlineAr = "غير متوافق — ذاكرة RAM غير كافية ($totalGb)",
                detailReasonEn = "Unlimited-OCR-2 (int8, 3.81 GB) requires at least 8 GB physical RAM to run without freezing Android/HarmonyOS. Detected total RAM: $totalGb. Loading is blocked for device stability.",
                detailReasonAr = "نموذج Unlimited-OCR-2 (int8 بحجم 3.81 GB) يتطلب 8 GB RAM فعلية على الأقل لتجنب تجمد الجهاز. الذاكرة المكتشفة: $totalGb. تم حظر التحميل لحماية استقرار الجهاز.",
                warningsEn = warningsEn,
                warningsAr = warningsAr
            )
        }

        if (loadFailureBlockedReason.isNotBlank()) {
            return DeviceOcrCompatibilityReport(
                capabilities = caps,
                outcome = DeviceCompatibilityOutcome.NOT_COMPATIBLE,
                recommendedRuntimeEn = "Paused After Load Failure (Protected)",
                recommendedRuntimeAr = "متوقف مؤقتاً بعد فشل التحميل (حماية الجهاز)",
                recommendedAccelerator = LocalOcrAcceleratorPreference.CPU_ONLY,
                recommendedProfile = LocalOcrPerformanceProfile.BATTERY_SAVER,
                canLoadModelSafelyNow = false,
                headlineEn = "Local OCR Protected — Previous Load Failed",
                headlineAr = "تم إيقاف التشغيل المحلي لحماية الجهاز بعد فشل سابق",
                detailReasonEn = "Automatic retry is disabled to prevent tablet freezes. Last error: $loadFailureBlockedReason",
                detailReasonAr = "تم تعطيل إعادة المحاولة التلقائية لمنع تجمد التابلت. السبب السابق: $loadFailureBlockedReason",
                warningsEn = warningsEn,
                warningsAr = warningsAr
            )
        }

        val requiredStorage = if (isModelAlreadyInstalled) {
            MIN_FREE_STORAGE_WHEN_INSTALLED_BYTES
        } else {
            MIN_FREE_STORAGE_TO_DOWNLOAD_BYTES
        }
        if (caps.availableStorageBytes > 0L && caps.availableStorageBytes < requiredStorage) {
            val freeGb = String.format(Locale.US, "%.2f GB", caps.availableStorageGb)
            val needGb = String.format(Locale.US, "%.2f GB", requiredStorage / (1024.0 * 1024.0 * 1024.0))
            return DeviceOcrCompatibilityReport(
                capabilities = caps,
                outcome = DeviceCompatibilityOutcome.NOT_COMPATIBLE,
                recommendedRuntimeEn = "Insufficient Storage ($freeGb free)",
                recommendedRuntimeAr = "مساحة التخزين غير كافية ($freeGb متاحة)",
                recommendedAccelerator = LocalOcrAcceleratorPreference.CPU_ONLY,
                recommendedProfile = LocalOcrPerformanceProfile.BATTERY_SAVER,
                canLoadModelSafelyNow = false,
                headlineEn = "Not Compatible Now — Free Storage Required ($needGb)",
                headlineAr = "غير جاهز حالياً — يتطلب مساحة تخزين فارغة ($needGb)",
                detailReasonEn = "Available storage ($freeGb) is below the safe minimum ($needGb) for Unlimited-OCR-2.",
                detailReasonAr = "المساحة المتاحة ($freeGb) أقل من الحد الآمن ($needGb) لنموذج Unlimited-OCR-2.",
                warningsEn = warningsEn,
                warningsAr = warningsAr
            )
        }

        val hasSafeFreeRamNow = !caps.isSystemLowMemory &&
            (caps.availableRamBytes == 0L || caps.availableRamBytes >= MIN_SAFE_AVAIL_RAM_FOR_LOAD_BYTES)
        val thermalOkNow = !caps.thermalLevel.shouldPause

        // Determine FULLY_COMPATIBLE vs PARTIALLY_COMPATIBLE
        val isFullCompat = caps.totalRamBytes >= FULL_COMPAT_PHYSICAL_RAM_BYTES &&
            caps.isGpuAccelerationVerifiedSafe &&
            !caps.isHuaweiDevice &&
            hasSafeFreeRamNow &&
            thermalOkNow

        return if (isFullCompat) {
            val recProfile = if (caps.isPowerSaveMode || caps.thermalLevel.shouldThrottle) {
                LocalOcrPerformanceProfile.BATTERY_SAVER
            } else {
                LocalOcrPerformanceProfile.BALANCED
            }
            DeviceOcrCompatibilityReport(
                capabilities = caps,
                outcome = DeviceCompatibilityOutcome.FULLY_COMPATIBLE,
                recommendedRuntimeEn = "LiteRT-LM (OpenCL GPU + ARM64 Fallback)",
                recommendedRuntimeAr = "LiteRT-LM (تسريع GPU OpenCL مع احتياطي ARM64)",
                recommendedAccelerator = LocalOcrAcceleratorPreference.GPU_FIRST,
                recommendedProfile = recProfile,
                canLoadModelSafelyNow = true,
                headlineEn = "Fully Compatible — Verified GPU + High RAM",
                headlineAr = "متوافق بالكامل — GPU مدعوم وذاكرة RAM عالية",
                detailReasonEn = "Detected ${String.format(Locale.US, "%.1f GB", caps.totalRamGb)} RAM (${String.format(Locale.US, "%.1f GB", caps.availableRamGb)} free) and verified OpenCL GPU (${caps.displayGpu}).",
                detailReasonAr = "الذاكرة المكتشفة ${String.format(Locale.US, "%.1f GB", caps.totalRamGb)} (${String.format(Locale.US, "%.1f GB", caps.availableRamGb)} متاحة) ومعالج رسوميات OpenCL متوافق (${caps.displayGpu}).",
                warningsEn = warningsEn,
                warningsAr = warningsAr
            )
        } else {
            // PARTIALLY_COMPATIBLE (e.g., 8 GB Huawei MatePad 11.5 3rd Gen / Kirin T82B / Maleoon 920C / HarmonyOS)
            val safeToLoad = hasSafeFreeRamNow && thermalOkNow
            val recProfile = when {
                !safeToLoad || caps.isPowerSaveMode || caps.thermalLevel.shouldThrottle ->
                    LocalOcrPerformanceProfile.BATTERY_SAVER
                caps.availableRamBytes in 1L until (3_200L * 1024L * 1024L) ->
                    LocalOcrPerformanceProfile.BATTERY_SAVER
                else -> LocalOcrPerformanceProfile.BALANCED
            }
            if (!hasSafeFreeRamNow) {
                val freeMb = caps.availableRamBytes / (1024L * 1024L)
                warningsEn += "Current free RAM (${freeMb} MB) is below the 2200 MB safe load floor — close background apps before running local OCR."
                warningsAr += "الذاكرة الحرة حالياً (${freeMb} MB) أقل من الحد الآمن (2200 MB) — أغلق التطبيقات بالخلفية قبل تشغيل OCR المحلي."
            }
            val reasonEn = buildString {
                append("Compatible in safe ARM64 CPU (XNNPACK) sequential mode (${String.format(Locale.US, "%.1f GB", caps.totalRamGb)} total RAM, ${String.format(Locale.US, "%.1f GB", caps.availableRamGb)} free). ")
                if (caps.isHuaweiDevice || caps.isMaleoonGpu) {
                    append("GPU OpenCL is intentionally avoided on Huawei/Maleoon to prevent driver freezes. ")
                }
                append("Pages are processed 1-by-1 at adaptive resolution and memory is released after each batch.")
            }
            val reasonAr = buildString {
                append("متوافق بوضع المعالج الآمن ARM64 CPU (XNNPACK) صفحةً بصفحة (${String.format(Locale.US, "%.1f GB", caps.totalRamGb)} RAM كلية، ${String.format(Locale.US, "%.1f GB", caps.availableRamGb)} متاحة). ")
                if (caps.isHuaweiDevice || caps.isMaleoonGpu) {
                    append("تم تجنب إجبار GPU OpenCL على Huawei/Maleoon منعاً لتجمد الجهاز. ")
                }
                append("يتم تحرير الذاكرة تلقائياً بعد الانتهاء ومراقبة الحرارة والذاكرة باستمرار.")
            }
            DeviceOcrCompatibilityReport(
                capabilities = caps,
                outcome = DeviceCompatibilityOutcome.PARTIALLY_COMPATIBLE,
                recommendedRuntimeEn = "LiteRT-LM ARM64 CPU (XNNPACK • Sequential Safe)",
                recommendedRuntimeAr = "LiteRT-LM معالج ARM64 CPU (آمن • صفحة بصفحة)",
                recommendedAccelerator = LocalOcrAcceleratorPreference.CPU_ONLY,
                recommendedProfile = recProfile,
                canLoadModelSafelyNow = safeToLoad,
                headlineEn = if (safeToLoad) {
                    "Partially Compatible — CPU-Safe Sequential Mode"
                } else {
                    "Partially Compatible — Free Up RAM / Cool Down First"
                },
                headlineAr = if (safeToLoad) {
                    "متوافق جزئياً — وضع CPU الآمن (صفحة بصفحة)"
                } else {
                    "متوافق جزئياً — حرّر الذاكرة أو انتظر انخفاض الحرارة"
                },
                detailReasonEn = reasonEn,
                detailReasonAr = reasonAr,
                warningsEn = warningsEn,
                warningsAr = warningsAr
            )
        }
    }

    fun inspect(
        context: Context,
        isModelAlreadyInstalled: Boolean,
        modelsDir: File? = null,
        loadFailureBlockedReason: String = ""
    ): DeviceOcrCompatibilityReport {
        val caps = probe(context, modelsDir)
        return evaluate(caps, isModelAlreadyInstalled, loadFailureBlockedReason)
    }

    private fun readSystemProperty(key: String): String = runCatching {
        val cls = Class.forName("android.os.SystemProperties")
        val get = cls.getMethod("get", String::class.java, String::class.java)
        (get.invoke(null, key, "") as? String)?.trim().orEmpty()
    }.getOrDefault("")

    private fun detectHarmonyOsVersion(): String {
        val direct = readSystemProperty("hw_sc.build.platform.version")
            .ifBlank { readSystemProperty("ro.build.version.harmony") }
        if (direct.isNotBlank()) return direct
        return runCatching {
            val buildEx = Class.forName("com.huawei.system.BuildEx")
            val brand = buildEx.getMethod("getOsBrand").invoke(null) as? String
            if (brand.equals("harmony", ignoreCase = true)) {
                readSystemProperty("ro.huawei.build.display.id").ifBlank { "Detected" }
            } else ""
        }.getOrDefault("")
    }

    private fun detectEmuiOrMagicOsVersion(): String {
        val emui = readSystemProperty("ro.build.version.emui")
        if (emui.isNotBlank()) return emui
        return readSystemProperty("ro.build.version.magic")
    }

    private fun readCpuInfoHardware(): String = runCatching {
        val file = File("/proc/cpuinfo")
        if (!file.exists() || !file.canRead()) return@runCatching ""
        file.useLines { lines ->
            lines.firstOrNull { line ->
                val l = line.lowercase(Locale.US)
                l.startsWith("hardware") || l.startsWith("model name")
            }?.substringAfter(':')?.trim().orEmpty()
        }
    }.getOrDefault("")

    private fun detectGpuRendererAndVendor(): Pair<String, String> {
        cachedGpuInfo?.let { return it }
        val result = runCatching {
            val display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
            if (display == null || display == EGL14.EGL_NO_DISPLAY) return@runCatching "" to ""
            val version = IntArray(2)
            if (!EGL14.eglInitialize(display, version, 0, version, 1)) return@runCatching "" to ""
            try {
                val configAttribs = intArrayOf(
                    EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                    EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT,
                    EGL14.EGL_RED_SIZE, 8,
                    EGL14.EGL_GREEN_SIZE, 8,
                    EGL14.EGL_BLUE_SIZE, 8,
                    EGL14.EGL_NONE
                )
                val configs = arrayOfNulls<EGLConfig>(1)
                val numConfigs = IntArray(1)
                if (!EGL14.eglChooseConfig(display, configAttribs, 0, configs, 0, 1, numConfigs, 0) ||
                    numConfigs[0] <= 0 || configs[0] == null
                ) {
                    return@runCatching "" to ""
                }
                val ctxAttribs = intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE)
                val context = EGL14.eglCreateContext(display, configs[0], EGL14.EGL_NO_CONTEXT, ctxAttribs, 0)
                val surfaceAttribs = intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE)
                val surface = EGL14.eglCreatePbufferSurface(display, configs[0], surfaceAttribs, 0)
                try {
                    if (context != null && surface != null &&
                        EGL14.eglMakeCurrent(display, surface, surface, context)
                    ) {
                        val renderer = GLES20.glGetString(GLES20.GL_RENDERER).orEmpty().trim()
                        val vendor = GLES20.glGetString(GLES20.GL_VENDOR).orEmpty().trim()
                        renderer to vendor
                    } else {
                        "" to ""
                    }
                } finally {
                    EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
                    if (surface != null) EGL14.eglDestroySurface(display, surface)
                    if (context != null) EGL14.eglDestroyContext(display, context)
                }
            } finally {
                EGL14.eglTerminate(display)
            }
        }.getOrDefault("" to "")
        if (result.first.isNotBlank()) cachedGpuInfo = result
        return result
    }
}
