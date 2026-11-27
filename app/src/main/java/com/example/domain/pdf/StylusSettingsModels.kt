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
    val stylusDoubleTapAction: StylusShortcutAction = StylusShortcutAction.UNDO,
    val stylusButtonLongPressAction: StylusShortcutAction = StylusShortcutAction.NONE,
    val stylusMainButtonAction: StylusShortcutAction = StylusShortcutAction.TOGGLE_ERASER,
    val stylusSecondaryButtonAction: StylusShortcutAction = StylusShortcutAction.NONE,
    val stylusSwipeAction: StylusShortcutAction = StylusShortcutAction.NONE,
    val enableCanvasStylusDoubleTap: Boolean = false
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

    companion object {
        const val MIN_PEN_SENSITIVITY = 0.3f
        const val MAX_PEN_SENSITIVITY = 2.0f
        const val MIN_ERASER_SENSITIVITY = 0.4f
        const val MAX_ERASER_SENSITIVITY = 2.2f
    }
}

/**
 * Lightweight event bus delivering Android Activity hardware stylus barrel button / double-tap /
 * hover button events to the active PDF viewer.
 */
object StylusHardwareEventBus {
    private val _events = MutableSharedFlow<StylusHardwareTrigger>(extraBufferCapacity = 8)
    val events: SharedFlow<StylusHardwareTrigger> = _events.asSharedFlow()

    fun emit(trigger: StylusHardwareTrigger) {
        _events.tryEmit(trigger)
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
