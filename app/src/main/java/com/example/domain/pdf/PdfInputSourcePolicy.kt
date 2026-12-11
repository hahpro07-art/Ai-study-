package com.example.domain.pdf

import android.view.MotionEvent
import androidx.compose.ui.input.pointer.PointerType

/**
 * Hardware-level input source classification for ScholarAI's PDF Reader.
 *
 * Strictly separates Finger (`TOOL_TYPE_FINGER` / `PointerType.Touch`) from
 * M-Pencil / Stylus (`TOOL_TYPE_STYLUS` / `TOOL_TYPE_ERASER` / `PointerType.Stylus` / `PointerType.Eraser`).
 */
enum class PdfPointerKind {
    FINGER,
    STYLUS,
    ERASER,
    MOUSE,
    UNKNOWN;

    val isStylusFamily: Boolean
        get() = this == STYLUS || this == ERASER

    val isFingerOrMouse: Boolean
        get() = this == FINGER || this == MOUSE
}

/**
 * Authoritative pure-Kotlin input separation policy for ScholarAI PDF Reader:
 *
 * 1. **Finger (`TOOL_TYPE_FINGER` / `PointerType.Touch`)**:
 *    - Long-press on PDF text triggers Text Selection (word / sentence / paragraph).
 *    - Drags Start / End text selection handles (consuming events so page does not scroll).
 *    - Scrolls, pans, and pinch-zooms the document.
 *    - **NEVER** draws handwriting when Pen mode is active (`PdfInteractionMode.PEN`).
 *
 * 2. **Stylus / Huawei M-Pencil (`TOOL_TYPE_STYLUS` / `TOOL_TYPE_ERASER`)**:
 *    - Handles all handwriting, drawing, highlighter, lasso, laser, and eraser annotations.
 *    - Works seamlessly in both `PEN` and `READ` (instant stylus ink) modes without interference.
 *    - **NEVER** triggers text selection or drags text selection handles.
 */
object PdfInputSourcePolicy {

    fun fromMotionEventToolType(toolType: Int): PdfPointerKind = when (toolType) {
        MotionEvent.TOOL_TYPE_FINGER -> PdfPointerKind.FINGER
        MotionEvent.TOOL_TYPE_STYLUS -> PdfPointerKind.STYLUS
        MotionEvent.TOOL_TYPE_ERASER -> PdfPointerKind.ERASER
        MotionEvent.TOOL_TYPE_MOUSE -> PdfPointerKind.MOUSE
        else -> PdfPointerKind.UNKNOWN
    }

    fun fromComposePointerType(pointerType: PointerType): PdfPointerKind = when (pointerType) {
        PointerType.Touch -> PdfPointerKind.FINGER
        PointerType.Stylus -> PdfPointerKind.STYLUS
        PointerType.Eraser -> PdfPointerKind.ERASER
        PointerType.Mouse -> PdfPointerKind.MOUSE
        else -> PdfPointerKind.UNKNOWN
    }

    /**
     * Resolves pointer kind using Compose's [PointerType] and cross-checking recent raw
     * Android [MotionEvent] toolType when Compose reports [PointerType.Unknown].
     */
    fun resolvePointerKind(
        composePointerType: PointerType,
        recentMotionEventToolType: Int = MotionEvent.TOOL_TYPE_UNKNOWN,
        recentToolAgeMs: Long = Long.MAX_VALUE
    ): PdfPointerKind {
        val direct = fromComposePointerType(composePointerType)
        if (direct != PdfPointerKind.UNKNOWN) return direct
        if (recentToolAgeMs in 0L..120L) {
            return fromMotionEventToolType(recentMotionEventToolType)
        }
        return PdfPointerKind.UNKNOWN
    }

    /**
     * Text selection (long-press on PDF text) is **STRICTLY FINGER/MOUSE ONLY**.
     * Stylus (`TOOL_TYPE_STYLUS`) and Eraser (`TOOL_TYPE_ERASER`) MUST NEVER trigger text selection.
     */
    fun canTriggerTextSelection(
        kind: PdfPointerKind,
        @Suppress("UNUSED_PARAMETER") interactionMode: PdfInteractionMode = PdfInteractionMode.READ
    ): Boolean {
        if (kind.isStylusFamily) return false
        return kind == PdfPointerKind.FINGER || kind == PdfPointerKind.MOUSE
    }

    /**
     * Dragging text selection start/end handles is **STRICTLY FINGER/MOUSE ONLY**.
     * Stylus contact must immediately defer to handwriting rather than dragging text handles.
     */
    fun canDragSelectionHandle(kind: PdfPointerKind): Boolean {
        if (kind.isStylusFamily) return false
        return kind == PdfPointerKind.FINGER || kind == PdfPointerKind.MOUSE
    }

    /**
     * Handwriting / drawing / pen annotation input policy:
     * - Stylus / M-Pencil / Eraser: ALWAYS allowed to draw/annotate in both PEN and READ modes.
     * - Finger (`TOOL_TYPE_FINGER`): **STRICTLY BLOCKED** from drawing handwriting in PEN mode
     *   (and blocked in READ mode as well so finger is reserved for scroll, zoom, and text selection).
     */
    fun canDrawHandwriting(
        kind: PdfPointerKind,
        interactionMode: PdfInteractionMode
    ): Boolean = when {
        kind.isStylusFamily -> true
        kind == PdfPointerKind.FINGER -> false
        kind == PdfPointerKind.MOUSE -> interactionMode == PdfInteractionMode.PEN
        else -> false
    }

    /**
     * Determines whether single-finger vertical scroll / pan should remain enabled.
     * Disabled while actively dragging a text selection handle so handle movement never fights scrolling.
     * Enabled for Finger in both READ and PEN modes (so fingers navigate/zoom while M-Pencil writes).
     */
    fun shouldAllowFingerScroll(
        kind: PdfPointerKind,
        interactionMode: PdfInteractionMode,
        isDraggingSelectionHandle: Boolean
    ): Boolean {
        if (isDraggingSelectionHandle) return false
        if (kind.isStylusFamily) return false
        return kind == PdfPointerKind.FINGER &&
            (interactionMode == PdfInteractionMode.READ || interactionMode == PdfInteractionMode.PEN)
    }

    /**
     * Stylus contact clears any active text selection overlay so handwriting immediately
     * takes priority without visual or gesture interference.
     */
    fun shouldDismissTextSelectionOnPointerDown(kind: PdfPointerKind): Boolean =
        kind.isStylusFamily
}
