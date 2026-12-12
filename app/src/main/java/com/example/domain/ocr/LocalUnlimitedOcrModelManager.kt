package com.example.domain.ocr

import android.content.Context
import android.net.Uri
import android.os.StatFs
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

private const val LOCAL_OCR_MODEL_TAG = "LocalUnlimitedOcrModel"

/**
 * Hardware accelerator preference for On-Device LiteRT-LM Unlimited-OCR 2 execution.
 */
enum class LocalOcrAcceleratorPreference(val storageKey: String, val labelEn: String, val labelAr: String) {
    GPU_FIRST("gpu_first", "GPU (OpenCL)", "معالج الرسوميات GPU (موصى به)"),
    HYBRID_GPU_VISION("hybrid_gpu_vision", "Hybrid (GPU Vision + CPU)", "هجين (GPU للرؤية + CPU)"),
    CPU_ONLY("cpu_only", "CPU Only", "المعالج CPU فقط");

    companion object {
        fun fromKey(raw: String?): LocalOcrAcceleratorPreference =
            entries.firstOrNull { it.storageKey.equals(raw?.trim(), ignoreCase = true) } ?: GPU_FIRST
    }
}

/**
 * Lifecycle state of the on-device `Unlimited-OCR-2_int8.litertlm` model file.
 */
enum class LocalOcrModelState {
    NOT_DOWNLOADED,
    DOWNLOADING,
    IMPORTING,
    READY,
    ERROR
}

data class LocalOcrModelStatus(
    val state: LocalOcrModelState = LocalOcrModelState.NOT_DOWNLOADED,
    val modelFileName: String = LocalUnlimitedOcrModelManager.MODEL_FILE_NAME,
    val modelPath: String = "",
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = LocalUnlimitedOcrModelManager.ESTIMATED_TOTAL_BYTES,
    val activeAcceleratorLabel: String = "",
    val preferredAccelerator: LocalOcrAcceleratorPreference = LocalOcrAcceleratorPreference.CPU_ONLY,
    val performanceProfile: LocalOcrPerformanceProfile = LocalOcrPerformanceProfile.BALANCED,
    val autoSelectProfile: Boolean = true,
    val localOnlyMode: Boolean = false,
    val loadFailureBlockedReason: String = "",
    val compatibilityReport: DeviceOcrCompatibilityReport? = null,
    val telemetry: LocalOcrTelemetrySnapshot = LocalOcrTelemetrySnapshot(),
    val localGpuPagesProcessed: Long = 0L,
    val errorMessage: String = ""
) {
    val progressFraction: Float
        get() = if (totalBytes > 0L) (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f

    val isReady: Boolean
        get() = state == LocalOcrModelState.READY &&
            modelPath.isNotBlank() &&
            loadFailureBlockedReason.isBlank() &&
            compatibilityReport?.outcome != DeviceCompatibilityOutcome.NOT_COMPATIBLE

    val isModelFilePresent: Boolean
        get() = state == LocalOcrModelState.READY && modelPath.isNotBlank()

    fun formattedSizeProgress(): String {
        val dlMb = downloadedBytes / (1024.0 * 1024.0)
        val totalMb = totalBytes.coerceAtLeast(1L) / (1024.0 * 1024.0)
        return String.format(Locale.US, "%.0f / %.0f MB", dlMb, totalMb)
    }

    fun formattedInstalledSize(): String {
        val gb = downloadedBytes / (1024.0 * 1024.0 * 1024.0)
        return if (gb >= 1.0) String.format(Locale.US, "%.2f GB", gb)
        else String.format(Locale.US, "%.0f MB", downloadedBytes / (1024.0 * 1024.0))
    }
}

/**
 * Manages the on-device `Unlimited-OCR-2_int8.litertlm` (~3.81 GB) model file stored locally on the
 * Android device so ScholarAI can run Baidu Unlimited-OCR 2 directly on the device's GPU (OpenCL)
 * with ZERO API keys, ZERO cloud quota, and 100% offline privacy.
 *
 * Capabilities:
 * - Resumable HTTP `Range:` download directly from Hugging Face (`litert-community/Unlimited-OCR-2`)
 * - Zero-permission Storage Access Framework (SAF) local `.litertlm` file import
 * - Safe free-storage check before starting a 3.81 GB download
 * - Atomic `.part` -> `.litertlm` commit and clean uninstall/cache reclamation
 */
class LocalUnlimitedOcrModelManager(
    private val context: Context,
    private val modelsDirOverride: File? = null
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var activeTransferJob: Job? = null

    private val modelsDir: File
        get() {
            val base = modelsDirOverride
                ?: context.getExternalFilesDir("ocr_models")
                ?: File(context.filesDir, "ocr_models")
            if (!base.exists()) base.mkdirs()
            return base
        }

    val shaderCacheDir: File
        get() = File(context.cacheDir, "litertlm_ocr_cache").apply { if (!exists()) mkdirs() }

    val modelFile: File
        get() = File(modelsDir, MODEL_FILE_NAME)

    val partialFile: File
        get() = File(modelsDir, "$MODEL_FILE_NAME.part")

    val sessionController = LocalOcrSessionController()

    val appContext: Context get() = context.applicationContext

    private val _status = MutableStateFlow(inspectInitialDiskState())
    val statusFlow: StateFlow<LocalOcrModelStatus> = _status.asStateFlow()

    val currentStatus: LocalOcrModelStatus get() = _status.value

    fun isModelInstalled(): Boolean {
        val f = modelFile
        return f.exists() && f.length() >= MIN_VALID_MODEL_BYTES
    }

    fun refreshCompatibilityReport(): DeviceOcrCompatibilityReport {
        val prev = _status.value
        val report = LocalOcrDeviceDiagnostics.inspect(
            context = context,
            isModelAlreadyInstalled = isModelInstalled(),
            modelsDir = modelsDir,
            loadFailureBlockedReason = prev.loadFailureBlockedReason
        )
        val resolvedAccel = if (prev.autoSelectProfile) report.recommendedAccelerator else prev.preferredAccelerator
        val resolvedProfile = if (prev.autoSelectProfile) report.recommendedProfile else prev.performanceProfile
        _status.value = prev.copy(
            compatibilityReport = report,
            preferredAccelerator = resolvedAccel,
            performanceProfile = resolvedProfile,
            telemetry = prev.telemetry.copy(
                lastAvailableRamMb = report.capabilities.availableRamBytes / (1024L * 1024L),
                lastThermalLevel = report.capabilities.thermalLevel,
                effectiveProfile = resolvedProfile
            )
        )
        return report
    }

    fun refreshDiskState() {
        val prev = _status.value
        if (prev.state == LocalOcrModelState.DOWNLOADING || prev.state == LocalOcrModelState.IMPORTING) return
        _status.value = inspectInitialDiskState(
            preferred = prev.preferredAccelerator,
            profile = prev.performanceProfile,
            autoSelect = prev.autoSelectProfile,
            localOnly = prev.localOnlyMode,
            blockedReason = prev.loadFailureBlockedReason,
            activeAccel = prev.activeAcceleratorLabel,
            localPages = prev.localGpuPagesProcessed,
            telemetry = prev.telemetry
        )
    }

    fun updatePreferredAccelerator(pref: LocalOcrAcceleratorPreference) {
        _status.value = _status.value.copy(
            preferredAccelerator = pref,
            autoSelectProfile = false
        )
    }

    fun updatePerformanceProfile(profile: LocalOcrPerformanceProfile, autoSelect: Boolean = false) {
        val prev = _status.value
        val nextAccel = if (profile.preferCpuOnly) LocalOcrAcceleratorPreference.CPU_ONLY else prev.preferredAccelerator
        _status.value = prev.copy(
            performanceProfile = profile,
            autoSelectProfile = autoSelect,
            preferredAccelerator = nextAccel,
            telemetry = prev.telemetry.copy(effectiveProfile = profile)
        )
    }

    fun setAutoSelectProfile(enabled: Boolean) {
        val prev = _status.value
        _status.value = prev.copy(autoSelectProfile = enabled)
        if (enabled) refreshCompatibilityReport()
    }

    fun setLocalOnlyMode(enabled: Boolean) {
        _status.value = _status.value.copy(localOnlyMode = enabled)
    }

    fun recordLoadFailure(reason: String) {
        val prev = _status.value
        val cleaned = reason.trim().ifBlank { "Model failed to initialize safely on this hardware." }
        _status.value = prev.copy(
            loadFailureBlockedReason = cleaned,
            errorMessage = cleaned,
            telemetry = prev.telemetry.copy(
                sessionState = LocalOcrSessionState.BLOCKED_INCOMPATIBLE,
                lastSafetyNotice = cleaned
            )
        )
        refreshCompatibilityReport()
    }

    fun clearLoadFailureCircuitBreaker() {
        val prev = _status.value
        _status.value = prev.copy(
            loadFailureBlockedReason = "",
            errorMessage = "",
            telemetry = prev.telemetry.copy(
                sessionState = LocalOcrSessionState.IDLE,
                lastSafetyNotice = ""
            )
        )
        refreshCompatibilityReport()
    }

    fun updateTelemetry(transform: (LocalOcrTelemetrySnapshot) -> LocalOcrTelemetrySnapshot) {
        val prev = _status.value
        _status.value = prev.copy(telemetry = transform(prev.telemetry))
    }

    fun reportActiveAccelerator(label: String) {
        val prev = _status.value
        _status.value = prev.copy(
            activeAcceleratorLabel = label,
            telemetry = prev.telemetry.copy(activeBackendLabel = label)
        )
    }

    fun incrementLocalPagesProcessed(count: Int = 1) {
        if (count <= 0) return
        _status.value = _status.value.copy(
            localGpuPagesProcessed = _status.value.localGpuPagesProcessed + count.toLong()
        )
    }

    private fun inspectInitialDiskState(
        preferred: LocalOcrAcceleratorPreference? = null,
        profile: LocalOcrPerformanceProfile? = null,
        autoSelect: Boolean = true,
        localOnly: Boolean = false,
        blockedReason: String = "",
        activeAccel: String = "",
        localPages: Long = 0L,
        telemetry: LocalOcrTelemetrySnapshot = LocalOcrTelemetrySnapshot()
    ): LocalOcrModelStatus {
        val installed = modelFile
        val isInstalled = installed.exists() && installed.length() >= MIN_VALID_MODEL_BYTES
        val report = runCatching {
            LocalOcrDeviceDiagnostics.inspect(
                context = context,
                isModelAlreadyInstalled = isInstalled,
                modelsDir = modelsDir,
                loadFailureBlockedReason = blockedReason
            )
        }.getOrNull()
        val chosenAccel = preferred ?: report?.recommendedAccelerator ?: LocalOcrAcceleratorPreference.CPU_ONLY
        val chosenProfile = profile ?: report?.recommendedProfile ?: LocalOcrPerformanceProfile.BALANCED
        val updatedTelemetry = telemetry.copy(
            effectiveProfile = chosenProfile,
            lastAvailableRamMb = (report?.capabilities?.availableRamBytes ?: 0L) / (1024L * 1024L),
            lastThermalLevel = report?.capabilities?.thermalLevel ?: DeviceThermalLevel.UNKNOWN
        )
        if (isInstalled) {
            return LocalOcrModelStatus(
                state = LocalOcrModelState.READY,
                modelPath = installed.absolutePath,
                downloadedBytes = installed.length(),
                totalBytes = installed.length(),
                activeAcceleratorLabel = activeAccel,
                preferredAccelerator = chosenAccel,
                performanceProfile = chosenProfile,
                autoSelectProfile = autoSelect,
                localOnlyMode = localOnly,
                loadFailureBlockedReason = blockedReason,
                compatibilityReport = report,
                telemetry = updatedTelemetry,
                localGpuPagesProcessed = localPages
            )
        }
        val partBytes = if (partialFile.exists()) partialFile.length().coerceAtLeast(0L) else 0L
        return LocalOcrModelStatus(
            state = LocalOcrModelState.NOT_DOWNLOADED,
            modelPath = "",
            downloadedBytes = partBytes,
            totalBytes = ESTIMATED_TOTAL_BYTES,
            activeAcceleratorLabel = "",
            preferredAccelerator = chosenAccel,
            performanceProfile = chosenProfile,
            autoSelectProfile = autoSelect,
            localOnlyMode = localOnly,
            loadFailureBlockedReason = blockedReason,
            compatibilityReport = report,
            telemetry = updatedTelemetry,
            localGpuPagesProcessed = localPages
        )
    }

    /**
     * Starts or resumes downloading `Unlimited-OCR-2_int8.litertlm` from the verified Hugging Face
     * `litert-community/Unlimited-OCR-2` repository using HTTP byte-range resume.
     */
    fun startOrResumeDownload(downloadUrl: String = OFFICIAL_DOWNLOAD_URL) {
        if (_status.value.state == LocalOcrModelState.DOWNLOADING ||
            _status.value.state == LocalOcrModelState.IMPORTING
        ) return
        if (isModelInstalled()) {
            refreshDiskState()
            return
        }
        activeTransferJob?.cancel()
        activeTransferJob = scope.launch {
            downloadModelSuspend(downloadUrl)
        }
    }

    /**
     * Suspends and performs the actual resumable HTTP download (directly testable in unit tests).
     */
    suspend fun downloadModelSuspend(downloadUrl: String = OFFICIAL_DOWNLOAD_URL): Result<File> =
        withContext(Dispatchers.IO) {
            val target = modelFile
            val part = partialFile
            val existingPartBytes = if (part.exists()) part.length().coerceAtLeast(0L) else 0L

            // Ensure device has sufficient free storage before downloading ~3.81 GB
            val availableBytes = runCatching { StatFs(modelsDir.absolutePath).availableBytes }.getOrDefault(Long.MAX_VALUE)
            val remainingNeeded = (ESTIMATED_TOTAL_BYTES - existingPartBytes).coerceAtLeast(0L) + STORAGE_HEADROOM_BYTES
            if (availableBytes < remainingNeeded && downloadUrl == OFFICIAL_DOWNLOAD_URL) {
                val neededGb = String.format(Locale.US, "%.1f GB", remainingNeeded / (1024.0 * 1024.0 * 1024.0))
                val msg = "Insufficient device storage for on-device Unlimited-OCR 2 (~$neededGb free required)."
                _status.value = _status.value.copy(
                    state = LocalOcrModelState.ERROR,
                    errorMessage = msg
                )
                return@withContext Result.failure(IllegalStateException(msg))
            }

            _status.value = _status.value.copy(
                state = LocalOcrModelState.DOWNLOADING,
                downloadedBytes = existingPartBytes,
                totalBytes = ESTIMATED_TOTAL_BYTES,
                errorMessage = ""
            )

            var conn: HttpURLConnection? = null
            try {
                conn = openFollowingRedirects(downloadUrl, existingPartBytes)
                val code = conn.responseCode
                val isResume = code == HttpURLConnection.HTTP_PARTIAL && existingPartBytes > 0L
                if (code != HttpURLConnection.HTTP_OK && code != HttpURLConnection.HTTP_PARTIAL) {
                    throw IllegalStateException("Model download failed (HTTP $code).")
                }

                val contentLength = conn.contentLengthLong
                val totalBytes = when {
                    isResume && contentLength > 0L -> existingPartBytes + contentLength
                    contentLength > 0L -> contentLength
                    else -> ESTIMATED_TOTAL_BYTES
                }

                var downloaded = if (isResume) existingPartBytes else 0L
                _status.value = _status.value.copy(
                    state = LocalOcrModelState.DOWNLOADING,
                    downloadedBytes = downloaded,
                    totalBytes = totalBytes
                )

                val buffer = ByteArray(64 * 1024)
                var lastEmitAt = 0L
                conn.inputStream.use { input ->
                    FileOutputStream(part, isResume).use { output ->
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val read = input.read(buffer)
                            if (read <= 0) break
                            output.write(buffer, 0, read)
                            downloaded += read
                            val now = System.currentTimeMillis()
                            if (now - lastEmitAt >= 250L) {
                                lastEmitAt = now
                                _status.value = _status.value.copy(
                                    state = LocalOcrModelState.DOWNLOADING,
                                    downloadedBytes = downloaded,
                                    totalBytes = maxOf(totalBytes, downloaded)
                                )
                            }
                        }
                        output.flush()
                    }
                }

                if (contentLength > 0L && downloaded < totalBytes) {
                    throw IllegalStateException("Download interrupted before completion ($downloaded / $totalBytes bytes).")
                }
                if (part.length() < MIN_VALID_MODEL_BYTES) {
                    throw IllegalStateException("Downloaded file is smaller than a valid .litertlm model (${part.length()} bytes).")
                }

                if (target.exists()) target.delete()
                if (!part.renameTo(target)) {
                    part.copyTo(target, overwrite = true)
                    part.delete()
                }
                clearShaderCache()

                _status.value = _status.value.copy(
                    state = LocalOcrModelState.READY,
                    modelPath = target.absolutePath,
                    downloadedBytes = target.length(),
                    totalBytes = target.length(),
                    errorMessage = ""
                )
                Log.i(LOCAL_OCR_MODEL_TAG, "On-device Unlimited-OCR 2 ready at ${target.absolutePath} (${target.length()} bytes)")
                Result.success(target)
            } catch (ce: CancellationException) {
                // Keep .part file intact so the user can resume without losing downloaded bytes!
                val savedPartBytes = if (part.exists()) part.length().coerceAtLeast(0L) else 0L
                _status.value = _status.value.copy(
                    state = LocalOcrModelState.NOT_DOWNLOADED,
                    downloadedBytes = savedPartBytes,
                    errorMessage = ""
                )
                throw ce
            } catch (e: Exception) {
                val savedPartBytes = if (part.exists()) part.length().coerceAtLeast(0L) else 0L
                val msg = e.localizedMessage ?: e.javaClass.simpleName
                Log.w(LOCAL_OCR_MODEL_TAG, "On-device Unlimited-OCR 2 download error: $msg")
                _status.value = _status.value.copy(
                    state = LocalOcrModelState.ERROR,
                    downloadedBytes = savedPartBytes,
                    errorMessage = msg
                )
                Result.failure(e)
            } finally {
                conn?.disconnect()
            }
        }

    /**
     * Imports a user-selected `.litertlm` file from device storage via zero-permission Android SAF
     * (`ActivityResultContracts.OpenDocument`), copying it into app-private storage for LiteRT-LM.
     */
    fun importModelFromUri(uri: Uri) {
        if (_status.value.state == LocalOcrModelState.DOWNLOADING ||
            _status.value.state == LocalOcrModelState.IMPORTING
        ) return
        activeTransferJob?.cancel()
        activeTransferJob = scope.launch {
            importModelFromUriSuspend(uri)
        }
    }

    suspend fun importModelFromUriSuspend(uri: Uri): Result<File> = withContext(Dispatchers.IO) {
        val target = modelFile
        val part = partialFile
        _status.value = _status.value.copy(
            state = LocalOcrModelState.IMPORTING,
            downloadedBytes = 0L,
            errorMessage = ""
        )
        try {
            val totalExpected = runCatching {
                context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length }
            }.getOrNull()?.takeIf { it > 0L } ?: ESTIMATED_TOTAL_BYTES

            var copied = 0L
            var lastEmit = 0L
            val buffer = ByteArray(128 * 1024)
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(part, false).use { out ->
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(buffer)
                        if (read <= 0) break
                        out.write(buffer, 0, read)
                        copied += read
                        val now = System.currentTimeMillis()
                        if (now - lastEmit >= 250L) {
                            lastEmit = now
                            _status.value = _status.value.copy(
                                state = LocalOcrModelState.IMPORTING,
                                downloadedBytes = copied,
                                totalBytes = maxOf(totalExpected, copied)
                            )
                        }
                    }
                    out.flush()
                }
            } ?: throw IllegalStateException("Could not open selected .litertlm model file.")

            if (part.length() < MIN_VALID_MODEL_BYTES) {
                part.delete()
                throw IllegalStateException("Selected file is too small to be a valid .litertlm model.")
            }

            if (target.exists()) target.delete()
            if (!part.renameTo(target)) {
                part.copyTo(target, overwrite = true)
                part.delete()
            }
            clearShaderCache()

            _status.value = _status.value.copy(
                state = LocalOcrModelState.READY,
                modelPath = target.absolutePath,
                downloadedBytes = target.length(),
                totalBytes = target.length(),
                errorMessage = ""
            )
            Result.success(target)
        } catch (ce: CancellationException) {
            part.delete()
            refreshDiskState()
            throw ce
        } catch (e: Exception) {
            part.delete()
            val msg = e.localizedMessage ?: e.javaClass.simpleName
            _status.value = _status.value.copy(
                state = LocalOcrModelState.ERROR,
                errorMessage = msg
            )
            Result.failure(e)
        }
    }

    fun cancelActiveTransfer() {
        activeTransferJob?.cancel()
        activeTransferJob = null
    }

    fun deleteInstalledModel(onBeforeDelete: () -> Unit = {}) {
        cancelActiveTransfer()
        onBeforeDelete()
        runCatching { modelFile.delete() }
        runCatching { partialFile.delete() }
        clearShaderCache()
        val prev = _status.value
        _status.value = LocalOcrModelStatus(
            state = LocalOcrModelState.NOT_DOWNLOADED,
            preferredAccelerator = prev.preferredAccelerator,
            performanceProfile = prev.performanceProfile,
            autoSelectProfile = prev.autoSelectProfile,
            localOnlyMode = prev.localOnlyMode,
            loadFailureBlockedReason = "",
            compatibilityReport = prev.compatibilityReport,
            telemetry = prev.telemetry.copy(
                sessionState = LocalOcrSessionState.IDLE,
                activeBackendLabel = ""
            ),
            localGpuPagesProcessed = prev.localGpuPagesProcessed
        )
        refreshCompatibilityReport()
    }

    private fun clearShaderCache() {
        runCatching {
            shaderCacheDir.listFiles()?.forEach { it.deleteRecursively() }
        }
    }

    private fun openFollowingRedirects(startUrl: String, rangeStartBytes: Long): HttpURLConnection {
        var currentUrl = startUrl
        repeat(6) {
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 25_000
                readTimeout = 60_000
                instanceFollowRedirects = false
                setRequestProperty("User-Agent", "ScholarAI-Android/1.0")
                if (rangeStartBytes > 0L) {
                    setRequestProperty("Range", "bytes=$rangeStartBytes-")
                }
            }
            val code = conn.responseCode
            if (code in 301..308) {
                val location = conn.getHeaderField("Location")
                conn.disconnect()
                if (location.isNullOrBlank()) {
                    throw IllegalStateException("Redirect missing Location header.")
                }
                currentUrl = URL(URL(currentUrl), location).toString()
            } else {
                return conn
            }
        }
        throw IllegalStateException("Too many HTTP redirects while downloading Unlimited-OCR 2.")
    }

    companion object {
        const val MODEL_FILE_NAME = "Unlimited-OCR-2_int8.litertlm"
        const val OFFICIAL_HUGGINGFACE_REPO = "https://huggingface.co/litert-community/Unlimited-OCR-2"
        const val OFFICIAL_DOWNLOAD_URL =
            "https://huggingface.co/litert-community/Unlimited-OCR-2/resolve/main/Unlimited-OCR-2_int8.litertlm"

        /** Official quantized `Unlimited-OCR-2_int8.litertlm` size (~3.81 GB). */
        const val ESTIMATED_TOTAL_BYTES: Long = 3_810L * 1024L * 1024L

        /** Minimum sanity floor for a valid `.litertlm` bundle (1 MB so custom small test bundles work too). */
        const val MIN_VALID_MODEL_BYTES: Long = 1024L * 1024L

        /** Safety headroom required on internal/external storage beyond model bytes. */
        private const val STORAGE_HEADROOM_BYTES: Long = 350L * 1024L * 1024L
    }
}
