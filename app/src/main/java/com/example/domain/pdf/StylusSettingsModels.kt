package com.example.domain.pdf

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlin.math.pow

/**
 * Configurable actions assignable to Stylus gestures (Double Tap, Main Button, Secondary Button,
 * Long Press, Up/Down Swipe) — matching professional tablet note-taking apps.
 */
enum class StylusShortcutAction(
    val titleAr: String,
    val titleEn: String,
    val shortBadgeAr: String,
    val shortBadgeEn: String
) {
    NONE("إيقاف", "Close", "إيقاف", "Close"),
    UNDO("تراجع (Undo)", "Undo", "تراجع", "Undo"),
    REDO("إعادة (Redo)", "Redo", "إعادة", "Redo"),
    TOGGLE_ERASER("تبديل القلم / الممحاة", "Switch Pen / Eraser", "قلم ⇄ ممحاة", "Pen / Eraser"),
    SWITCH_HIGHLIGHTER("التبديل إلى المظلّل", "Switch to Highlighter", "المظلّل", "Highlighter"),
    SWITCH_LASSO("التحديد الحر (Lasso)", "Lasso Selection", "التحديد الحر", "Lasso"),
    SWITCH_LASER("مؤشر الليزر", "Laser Pointer", "الليزر", "Laser"),
    TOGGLE_READ_PEN("تبديل وضع القراءة / الكتابة", "Toggle Read / Pen Mode", "قراءة ⇄ قلم", "Read / Pen"),
    PREVIOUS_TOOL("التبديل للأداة السابقة", "Previous Tool", "الأداة السابقة", "Prev Tool");

    companion object {
        fun fromKey(raw: String?, fallback: StylusShortcutAction = NONE): StylusShortcutAction {
            if (raw.isNullOrBlank()) return fallback
            return entries.firstOrNull { it.name.equals(raw.trim(), ignoreCase = true) } ?: fallback
        }
    }
}

/**
 * Hardware or on-canvas stylus trigger events mapped to user-configured [StylusShortcutAction]s.
 */
enum class StylusHardwareTrigger {
    DOUBLE_TAP,
    BUTTON_LONG_PRESS,
    MAIN_BUTTON_SINGLE_CLICK,
    SECONDARY_BUTTON_SINGLE_CLICK,
    SWIPE_UP_DOWN
}

/**
 * Persisted Handwriting & Stylus configuration:
 * - Pen Sensitivity (sampling responsiveness & pressure curve)
 * - Eraser Sensitivity (effective hit & visual cursor radius)
 * - Per-vendor / per-gesture Stylus shortcut bindings (Huawei, Honor, OPPO, vivo, Xiaomi, Lenovo, Samsung S Pen)
 */
data class HandwritingToolSettings(
    val penSensitivity: Float = 1.0f,
    val eraserSensitivity: Float = 1.0f,
    val stylusDoubleTapAction: StylusShortcutAction = StylusShortcutAction.TOGGLE_ERASER,
    val stylusButtonLongPressAction: StylusShortcutAction = StylusShortcutAction.NONE,
    val stylusMainButtonAction: StylusShortcutAction = StylusShortcutAction.TOGGLE_ERASER,
    val stylusSecondaryButtonAction: StylusShortcutAction = StylusShortcutAction.NONE,
    val stylusSwipeAction: StylusShortcutAction = StylusShortcutAction.NONE,
    val enableCanvasStylusDoubleTap: Boolean = false,
    val palmRejectionStylusOnly: Boolean = false,
    val customDoubleTapKeyCode: Int = 0,
    val smoothingLevel: InkSmoothingLevel = InkSmoothingLevel.MEDIUM,
    val beautification: HandwritingBeautificationSettings = HandwritingBeautificationSettings(),
    val pressureEraserEnabled: Boolean = false,
    val pressureEraserThreshold: Float = DEFAULT_PRESSURE_ERASER_THRESHOLD,
    val pressureEraserReturnToPen: Boolean = true
) {
    /**
     * Normalized minimum distance between recorded stroke points based on [penSensitivity].
     * Higher sensitivity -> finer detail capture; lower sensitivity -> stronger smoothing.
     */
    val effectiveStrokeMinDistanceNorm: Float
        get() {
            val s = penSensitivity.coerceIn(MIN_PEN_SENSITIVITY, MAX_PEN_SENSITIVITY)
            // s=2.0 -> 0.00038f (ultra-responsive), s=1.0 -> 0.00075f (balanced), s=0.3 -> 0.0018f (smooth)
            return (0.00075f / s).coerceIn(0.00035f, 0.0020f)
        }

    /**
     * Adjusts raw hardware stylus pressure `[0.15..1.6]` using [penSensitivity].
     * Higher sensitivity amplifies light strokes so less physical force is needed.
     */
    fun applyPenPressureSensitivity(rawPressure: Float): Float {
        val clamped = rawPressure.takeIf { it > 0f }?.coerceIn(0.15f, 1.6f) ?: 1f
        val s = penSensitivity.coerceIn(MIN_PEN_SENSITIVITY, MAX_PEN_SENSITIVITY)
        val exponent = (1f / s).coerceIn(0.45f, 2.2f)
        return clamped.toDouble().pow(exponent.toDouble()).toFloat().coerceIn(0.18f, 1.6f)
    }

    /**
     * Normalized eraser radius `[0.012..0.064]` scaled dynamically by [eraserSensitivity].
     */
    val effectiveEraserRadiusNorm: Float
        get() {
            val s = eraserSensitivity.coerceIn(MIN_ERASER_SENSITIVITY, MAX_ERASER_SENSITIVITY)
            return (0.028f * s).coerceIn(0.012f, 0.064f)
        }

    fun actionForTrigger(trigger: StylusHardwareTrigger): StylusShortcutAction = when (trigger) {
        StylusHardwareTrigger.DOUBLE_TAP -> stylusDoubleTapAction
        StylusHardwareTrigger.BUTTON_LONG_PRESS -> stylusButtonLongPressAction
        StylusHardwareTrigger.MAIN_BUTTON_SINGLE_CLICK -> stylusMainButtonAction
        StylusHardwareTrigger.SECONDARY_BUTTON_SINGLE_CLICK -> stylusSecondaryButtonAction
        StylusHardwareTrigger.SWIPE_UP_DOWN -> stylusSwipeAction
    }

    val clampedPressureEraserThreshold: Float
        get() = pressureEraserThreshold.coerceIn(
            MIN_PRESSURE_ERASER_THRESHOLD,
            MAX_PRESSURE_ERASER_THRESHOLD
        )

    companion object {
        const val MIN_PEN_SENSITIVITY = 0.3f
        const val MAX_PEN_SENSITIVITY = 2.0f
        const val MIN_ERASER_SENSITIVITY = 0.4f
        const val MAX_ERASER_SENSITIVITY = 2.2f
        const val MIN_PRESSURE_ERASER_THRESHOLD = 0.65f
        const val MAX_PRESSURE_ERASER_THRESHOLD = 0.98f
        const val DEFAULT_PRESSURE_ERASER_THRESHOLD = 0.88f
    }
}

data class StylusCapturedEvent(
    val summary: String,
    val keyCode: Int = 0,
    val timestampMs: Long = System.currentTimeMillis()
)

/**
 * Honest runtime telemetry of the actual stylus hardware detected on this tablet
 * (e.g., Huawei MatePad 11.5 + M-Pencil, Samsung S Pen, Xiaomi Smart Pen, Lenovo Pen).
 * Never claims unsupported features are active!
 */
data class StylusHardwareCapabilities(
    val isHuaweiDevice: Boolean = false,
    val deviceModelLabel: String = "",
    val connectedStylusDeviceNames: List<String> = emptyList(),
    val stylusDetected: Boolean = false,
    val pressureDetected: Boolean = false,
    val minObservedPressure: Float = 0f,
    val maxObservedPressure: Float = 0f,
    val lastObservedPressure: Float = 0f,
    val pressureSamplesCount: Int = 0,
    val hasReliableVariablePressure: Boolean = false,
    val tiltDetected: Boolean = false,
    val hoverDetected: Boolean = false,
    val hardwareEraserModeDetected: Boolean = false,
    val hardwareButtonDetected: Boolean = false,
    val huaweiBroadcastRegistered: Boolean = false,
    val huaweiSystemDoubleClickMode: Int = -1,
    val huaweiBroadcastReceivedCount: Int = 0,
    val lastRawEventSummary: String = "",
    val latestTiltNormalized: Float = 0f
)

/**
 * Lightweight event bus & hardware capability tracker delivering Android Activity
 * stylus events (Huawei M-Pencil system broadcasts, barrel buttons, hover, tilt, TOOL_TYPE_ERASER)
 * to the active PDF viewer.
 */
object StylusHardwareEventBus {
    private val _events = MutableSharedFlow<StylusHardwareTrigger>(extraBufferCapacity = 8)
    val events: SharedFlow<StylusHardwareTrigger> = _events.asSharedFlow()

    private val _capturedEvents = MutableSharedFlow<StylusCapturedEvent>(extraBufferCapacity = 8)
    val capturedEvents: SharedFlow<StylusCapturedEvent> = _capturedEvents.asSharedFlow()

    private val _capabilities = kotlinx.coroutines.flow.MutableStateFlow(StylusHardwareCapabilities())
    val capabilities: kotlinx.coroutines.flow.StateFlow<StylusHardwareCapabilities> = _capabilities

    @Volatile
    var latestHardwareTilt: Float = 0f
        private set

    @Volatile
    var latestHardwarePressure: Float = 0f
        private set

    @Volatile
    var minObservedPressure: Float = Float.MAX_VALUE
        private set

    @Volatile
    var maxObservedPressure: Float = 0f
        private set

    @Volatile
    var pressureSampleCount: Int = 0
        private set

    @Volatile
    var hasReliableVariablePressure: Boolean = false
        private set

    @Volatile
    private var lastTelemetryPublishMs: Long = 0L

    @Volatile
    var isCapturingCustomBinding: Boolean = false

    @Volatile
    var lastPalmCancelTimeMs: Long = 0L
        private set

    @Volatile
    var lastFullCancelTimeMs: Long = 0L
        private set

    @Volatile
    var lastObservedMotionToolType: Int = 0 // MotionEvent.TOOL_TYPE_UNKNOWN
        private set

    @Volatile
    var lastObservedMotionToolTimeMs: Long = 0L
        private set

    fun reportLastTouchToolType(
        toolType: Int,
        timestampMs: Long = System.currentTimeMillis()
    ) {
        lastObservedMotionToolType = toolType
        lastObservedMotionToolTimeMs = timestampMs
    }

    fun reportTouchCanceled(
        isFullCancel: Boolean,
        timestampMs: Long = System.currentTimeMillis()
    ) {
        lastPalmCancelTimeMs = timestampMs
        if (isFullCancel) {
            lastFullCancelTimeMs = timestampMs
        }
    }

    fun resetTouchCancelTimestampsForTest() {
        lastPalmCancelTimeMs = 0L
        lastFullCancelTimeMs = 0L
        lastObservedMotionToolType = 0
        lastObservedMotionToolTimeMs = 0L
    }

    fun resetPressureTelemetryForTest() {
        latestHardwarePressure = 0f
        minObservedPressure = Float.MAX_VALUE
        maxObservedPressure = 0f
        pressureSampleCount = 0
        hasReliableVariablePressure = false
        lastTelemetryPublishMs = 0L
        _capabilities.value = _capabilities.value.copy(
            pressureDetected = false,
            minObservedPressure = 0f,
            maxObservedPressure = 0f,
            lastObservedPressure = 0f,
            pressureSamplesCount = 0,
            hasReliableVariablePressure = false
        )
    }

    fun initDeviceInfo(manufacturer: String, brand: String, model: String) {
        val isHuawei = manufacturer.contains("huawei", ignoreCase = true) ||
            brand.contains("huawei", ignoreCase = true) ||
            manufacturer.contains("honor", ignoreCase = true) ||
            brand.contains("honor", ignoreCase = true)
        val label = listOf(manufacturer, model).filter { it.isNotBlank() }.joinToString(" ")
        _capabilities.value = _capabilities.value.copy(
            isHuaweiDevice = isHuawei,
            deviceModelLabel = label
        )
    }

    fun reportConnectedStylusDevices(deviceNames: List<String>) {
        val cleaned = deviceNames.map { it.trim() }.filter { it.isNotBlank() }.distinct()
        val cur = _capabilities.value
        if (cleaned != cur.connectedStylusDeviceNames) {
            _capabilities.value = cur.copy(
                connectedStylusDeviceNames = cleaned,
                stylusDetected = cur.stylusDetected || cleaned.isNotEmpty()
            )
        }
    }

    fun reportHuaweiBroadcastStatus(registered: Boolean, systemDoubleClickMode: Int) {
        val cur = _capabilities.value
        if (cur.huaweiBroadcastRegistered != registered || cur.huaweiSystemDoubleClickMode != systemDoubleClickMode) {
            _capabilities.value = cur.copy(
                huaweiBroadcastRegistered = registered,
                huaweiSystemDoubleClickMode = systemDoubleClickMode
            )
        }
    }

    fun reportHuaweiBroadcastReceived(action: String) {
        val cur = _capabilities.value
        val summary = "Broadcast: $action"
        _capabilities.value = cur.copy(
            stylusDetected = true,
            hardwareButtonDetected = true,
            huaweiBroadcastReceivedCount = cur.huaweiBroadcastReceivedCount + 1,
            lastRawEventSummary = summary
        )
        _capturedEvents.tryEmit(StylusCapturedEvent(summary = summary, keyCode = 0))
    }

    fun reportRawHardwareSignal(summary: String, keyCode: Int = 0) {
        val cur = _capabilities.value
        _capabilities.value = cur.copy(
            stylusDetected = true,
            lastRawEventSummary = summary
        )
        if (isCapturingCustomBinding || keyCode != 0) {
            _capturedEvents.tryEmit(StylusCapturedEvent(summary = summary, keyCode = keyCode))
        }
    }

    fun reportStylusSample(
        pressure: Float,
        tiltRad: Float,
        isHover: Boolean,
        isEraserToolType: Boolean
    ) {
        val normTilt = (tiltRad / 1.15f).coerceIn(0f, 1f)
        latestHardwareTilt = normTilt
        val cur = _capabilities.value

        // Track real variable pressure telemetry strictly on contact samples (hover pressure is 0)
        // without allocating or emitting StateFlow updates at 240Hz.
        var newlyReliablePressure = false
        if (!isHover && pressure.isFinite() && pressure > 0.005f) {
            val clampedP = pressure.coerceIn(0f, 2.0f)
            latestHardwarePressure = clampedP
            pressureSampleCount += 1
            if (clampedP < minObservedPressure) minObservedPressure = clampedP
            if (clampedP > maxObservedPressure) maxObservedPressure = clampedP
            val spread = maxObservedPressure - minObservedPressure
            val isNonDummyPressure = kotlin.math.abs(clampedP - 1.0f) > 0.025f
            val looksVariable = isNonDummyPressure ||
                (pressureSampleCount >= 2 && spread >= 0.04f && (minObservedPressure < 0.96f || maxObservedPressure > 1.04f))
            if (looksVariable && !hasReliableVariablePressure) {
                hasReliableVariablePressure = true
                newlyReliablePressure = true
            }
        }

        val hasRealPressure = cur.pressureDetected ||
            hasReliableVariablePressure ||
            (!isHover && pressure > 0.01f && kotlin.math.abs(pressure - 1.0f) > 0.015f)
        val hasRealTilt = cur.tiltDetected || normTilt > 0.06f
        val hasHover = cur.hoverDetected || isHover
        val hasEraser = cur.hardwareEraserModeDetected || isEraserToolType

        val nowMs = System.currentTimeMillis()
        val hasObservers = _capabilities.subscriptionCount.value > 0
        val milestoneChanged = !cur.stylusDetected ||
            hasRealPressure != cur.pressureDetected ||
            newlyReliablePressure ||
            hasEraser != cur.hardwareEraserModeDetected ||
            (hasObservers && (hasRealTilt != cur.tiltDetected || hasHover != cur.hoverDetected))
        val periodicTelemetryDue = hasObservers &&
            !isHover &&
            pressureSampleCount > cur.pressureSamplesCount &&
            (nowMs - lastTelemetryPublishMs >= 450L)

        if (milestoneChanged || periodicTelemetryDue) {
            lastTelemetryPublishMs = nowMs
            val safeMin = if (minObservedPressure == Float.MAX_VALUE) 0f else minObservedPressure
            _capabilities.value = cur.copy(
                stylusDetected = true,
                pressureDetected = hasRealPressure,
                minObservedPressure = safeMin,
                maxObservedPressure = maxObservedPressure,
                lastObservedPressure = latestHardwarePressure,
                pressureSamplesCount = pressureSampleCount,
                hasReliableVariablePressure = hasReliableVariablePressure,
                tiltDetected = hasRealTilt,
                hoverDetected = hasHover,
                hardwareEraserModeDetected = hasEraser,
                latestTiltNormalized = normTilt
            )
        }
    }

    fun reportHardwareButtonEvent(summary: String = "") {
        val cur = _capabilities.value
        if (!cur.hardwareButtonDetected || (summary.isNotBlank() && summary != cur.lastRawEventSummary)) {
            _capabilities.value = cur.copy(
                stylusDetected = true,
                hardwareButtonDetected = true,
                lastRawEventSummary = summary.ifBlank { cur.lastRawEventSummary }
            )
        }
    }

    fun emit(trigger: StylusHardwareTrigger) {
        _events.tryEmit(trigger)
    }
}

enum class StylusPressureEraserTransition {
    NONE,
    ENTER_ERASER,
    EXIT_TO_PEN
}

/**
 * Pure-Kotlin deterministic controller for opt-in Pressure-Activated Eraser on styluses
 * that report real variable contact pressure (such as Huawei M-Pencil on MatePad 11.5).
 *
 * Safety guarantees:
 * - Disabled by default (opt-in via [HandwritingToolSettings.pressureEraserEnabled]).
 * - Rejects bogus/constant `1.0f` pressure devices via [hasReliableVariablePressure].
 * - Requires sustained firm pressure ([MIN_SUSTAINED_SAMPLES] consecutive samples or >= [MIN_SUSTAINED_MS])
 *   above threshold before entering eraser mode to prevent accidental switches during bold handwriting.
 * - Uses hysteresis ([HYSTERESIS_BAND]) to avoid flickering back and forth near threshold.
 * - Always exits back to pen on [onStylusUp] when `returnToPen` is enabled.
 */
class StylusPressureEraserController {
    var isPressureEraserActive: Boolean = false
        private set

    private var consecutiveHighSamples: Int = 0
    private var firstHighSampleTimeMs: Long = -1L
    private var consecutiveLowSamples: Int = 0

    fun onStylusPressureSample(
        pressure: Float,
        timestampMs: Long,
        enabled: Boolean,
        threshold: Float,
        returnToPenOnRelax: Boolean,
        hasReliableVariablePressure: Boolean
    ): StylusPressureEraserTransition {
        if (!enabled || !hasReliableVariablePressure || !pressure.isFinite() || pressure <= 0f) {
            consecutiveHighSamples = 0
            firstHighSampleTimeMs = -1L
            consecutiveLowSamples = 0
            return if (isPressureEraserActive) {
                isPressureEraserActive = false
                StylusPressureEraserTransition.EXIT_TO_PEN
            } else {
                StylusPressureEraserTransition.NONE
            }
        }

        val safeThreshold = threshold.coerceIn(
            HandwritingToolSettings.MIN_PRESSURE_ERASER_THRESHOLD,
            HandwritingToolSettings.MAX_PRESSURE_ERASER_THRESHOLD
        )
        val exitThreshold = (safeThreshold - HYSTERESIS_BAND).coerceAtLeast(0.25f)

        if (!isPressureEraserActive) {
            if (pressure >= safeThreshold) {
                if (consecutiveHighSamples == 0) {
                    firstHighSampleTimeMs = timestampMs
                }
                consecutiveHighSamples += 1
                val heldMs = (timestampMs - firstHighSampleTimeMs).coerceAtLeast(0L)
                if (consecutiveHighSamples >= MIN_SUSTAINED_SAMPLES && heldMs >= MIN_SUSTAINED_MS) {
                    isPressureEraserActive = true
                    consecutiveHighSamples = 0
                    firstHighSampleTimeMs = -1L
                    consecutiveLowSamples = 0
                    return StylusPressureEraserTransition.ENTER_ERASER
                }
            } else {
                consecutiveHighSamples = 0
                firstHighSampleTimeMs = -1L
            }
            return StylusPressureEraserTransition.NONE
        } else {
            if (returnToPenOnRelax && pressure <= exitThreshold) {
                consecutiveLowSamples += 1
                if (consecutiveLowSamples >= MIN_RELAX_SAMPLES) {
                    isPressureEraserActive = false
                    consecutiveLowSamples = 0
                    return StylusPressureEraserTransition.EXIT_TO_PEN
                }
            } else {
                consecutiveLowSamples = 0
            }
            return StylusPressureEraserTransition.NONE
        }
    }

    fun onStylusUp(returnToPenOnLift: Boolean = true): StylusPressureEraserTransition {
        consecutiveHighSamples = 0
        firstHighSampleTimeMs = -1L
        consecutiveLowSamples = 0
        if (isPressureEraserActive && returnToPenOnLift) {
            isPressureEraserActive = false
            return StylusPressureEraserTransition.EXIT_TO_PEN
        }
        return StylusPressureEraserTransition.NONE
    }

    fun reset() {
        isPressureEraserActive = false
        consecutiveHighSamples = 0
        firstHighSampleTimeMs = -1L
        consecutiveLowSamples = 0
    }

    companion object {
        const val HYSTERESIS_BAND = 0.12f
        const val MIN_SUSTAINED_SAMPLES = 2
        const val MIN_SUSTAINED_MS = 35L
        const val MIN_RELAX_SAMPLES = 2
    }
}

/**
 * Deterministic, unit-testable state machine for hardware Stylus barrel buttons
 * (works across KeyEvents + Hover/Touch MotionEvents on Huawei, Honor, Xiaomi, OPPO, vivo, Lenovo, Samsung S Pen).
 *
 * Capabilities:
 * - Detects **Double-Tap on the Stylus Primary Barrel Button** (two quick presses within 380ms,
 *   even while hovering in mid-air without touching the screen!).
 * - Detects **Direct Capacitive Barrel Double-Tap** (`KEYCODE_STYLUS_BUTTON_TAIL`, `TERTIARY`, `F19`, `F20`).
 * - Detects **Long Press** (`>= 450ms`) on the primary barrel button.
 * - Detects **Single Click** on primary & secondary barrel buttons (debounced cleanly when double-tap is enabled,
 *   or immediate when double-tap is disabled).
 * - Deduplicates simultaneous `KeyEvent` + `MotionEvent` notifications fired by OEM stylus drivers within 45ms.
 */
class StylusHardwareButtonController(
    private val onEmitTrigger: (StylusHardwareTrigger) -> Unit,
    private val scheduleDelayed: (delayMs: Long, runnable: () -> Unit) -> () -> Unit = { _, action ->
        action()
        ({})
    }
) {
    private var primaryDownTimeMs: Long = -1L
    private var lastPrimaryDownEdgeMs: Long = -1000L
    private var lastPrimaryUpEdgeMs: Long = -1000L
    private var pendingFirstClickUpMs: Long = -1000L
    private var cancelPendingSingleClick: (() -> Unit)? = null

    private var secondaryDownTimeMs: Long = -1L
    private var lastSecondaryUpEdgeMs: Long = -1000L
    private var lastDirectDoubleTapMs: Long = -1000L

    fun onPrimaryButtonDown(eventTimeMs: Long) {
        // Deduplicate KeyEvent + MotionEvent firing on the same physical press (< 45ms apart)
        if (eventTimeMs - lastPrimaryDownEdgeMs in 0..EVENT_DEDUP_WINDOW_MS) return
        lastPrimaryDownEdgeMs = eventTimeMs
        primaryDownTimeMs = eventTimeMs
    }

    fun onPrimaryButtonUp(
        eventTimeMs: Long,
        doubleTapEnabled: Boolean = true
    ) {
        // Deduplicate KeyEvent + MotionEvent firing on the same physical release (< 45ms apart)
        if (eventTimeMs - lastPrimaryUpEdgeMs in 0..EVENT_DEDUP_WINDOW_MS) return
        lastPrimaryUpEdgeMs = eventTimeMs

        val downMs = primaryDownTimeMs
        primaryDownTimeMs = -1L
        val heldMs = if (downMs >= 0L) (eventTimeMs - downMs).coerceAtLeast(0L) else 0L

        if (heldMs >= LONG_PRESS_THRESHOLD_MS) {
            clearPendingSingleClick()
            onEmitTrigger(StylusHardwareTrigger.BUTTON_LONG_PRESS)
            return
        }

        if (doubleTapEnabled) {
            val sincePrevClick = eventTimeMs - pendingFirstClickUpMs
            if (pendingFirstClickUpMs > 0L && sincePrevClick in MIN_DOUBLE_TAP_GAP_MS..DOUBLE_TAP_WINDOW_MS) {
                clearPendingSingleClick()
                onEmitTrigger(StylusHardwareTrigger.DOUBLE_TAP)
                return
            }

            clearPendingSingleClick()
            pendingFirstClickUpMs = eventTimeMs
            cancelPendingSingleClick = scheduleDelayed(SINGLE_CLICK_DEBOUNCE_MS) {
                pendingFirstClickUpMs = -1000L
                cancelPendingSingleClick = null
                onEmitTrigger(StylusHardwareTrigger.MAIN_BUTTON_SINGLE_CLICK)
            }
        } else {
            clearPendingSingleClick()
            onEmitTrigger(StylusHardwareTrigger.MAIN_BUTTON_SINGLE_CLICK)
        }
    }

    fun onSecondaryButtonDown(eventTimeMs: Long) {
        secondaryDownTimeMs = eventTimeMs
    }

    fun onSecondaryButtonUp(
        eventTimeMs: Long,
        doubleTapFallbackWhenSecondaryUnbound: Boolean = false
    ) {
        if (eventTimeMs - lastSecondaryUpEdgeMs in 0..EVENT_DEDUP_WINDOW_MS) return
        val prevUp = lastSecondaryUpEdgeMs
        lastSecondaryUpEdgeMs = eventTimeMs
        secondaryDownTimeMs = -1L

        if (doubleTapFallbackWhenSecondaryUnbound &&
            prevUp > 0L &&
            (eventTimeMs - prevUp) in MIN_DOUBLE_TAP_GAP_MS..DOUBLE_TAP_WINDOW_MS
        ) {
            lastSecondaryUpEdgeMs = -1000L
            onEmitTrigger(StylusHardwareTrigger.DOUBLE_TAP)
            return
        }
        onEmitTrigger(StylusHardwareTrigger.SECONDARY_BUTTON_SINGLE_CLICK)
    }

    fun onDirectBarrelDoubleTap(eventTimeMs: Long) {
        if (eventTimeMs - lastDirectDoubleTapMs in 0..EVENT_DEDUP_WINDOW_MS) return
        lastDirectDoubleTapMs = eventTimeMs
        clearPendingSingleClick()
        onEmitTrigger(StylusHardwareTrigger.DOUBLE_TAP)
    }

    fun reset() {
        clearPendingSingleClick()
        primaryDownTimeMs = -1L
        secondaryDownTimeMs = -1L
    }

    private fun clearPendingSingleClick() {
        cancelPendingSingleClick?.invoke()
        cancelPendingSingleClick = null
        pendingFirstClickUpMs = -1000L
    }

    companion object {
        const val EVENT_DEDUP_WINDOW_MS = 45L
        const val MIN_DOUBLE_TAP_GAP_MS = 46L
        const val DOUBLE_TAP_WINDOW_MS = 380L
        const val SINGLE_CLICK_DEBOUNCE_MS = 340L
        const val LONG_PRESS_THRESHOLD_MS = 450L
    }
}
