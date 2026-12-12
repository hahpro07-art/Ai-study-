package com.example.domain.pdf

import android.view.MotionEvent
import androidx.compose.ui.input.pointer.PointerType

enum class PdfInputHardwareSource {
    FINGER,
    STYLUS,
    ERASER,
    MOUSE,
    UNKNOWN;

    val isStylusOrEraser: Boolean
        get() = this == STYLUS || this == ERASER

    val isFingerTouch: Boolean
        get() = this == FINGER
}

/**
 * Hardware-level input routing policy separating Finger Touch from M-Pencil / Stylus & Eraser.
 *
 * Contract:
 * 1. Finger (`PointerType.Touch` / `MotionEvent.TOOL_TYPE_FINGER`) handles ONLY navigation
 *    (scroll, pinch-zoom, pan), UI/annotation taps, text selection, and selection handle dragging.
 *    Finger MUST NEVER draw freehand handwriting ink lines — even in [PdfInteractionMode.PEN].
 * 2. M-Pencil (`PointerType.Stylus` / `PointerType.Eraser`) handles freehand handwriting,
 *    drawing, erasing, lasso, and laser pointer. Stylus/Eraser MUST NEVER trigger text selection
 *    or drag text-selection handles.
 */
object PdfInputSourcePolicy {

    fun classifyPointerType(type: PointerType): PdfInputHardwareSource = when (type) {
        PointerType.Stylus -> PdfInputHardwareSource.STYLUS
        PointerType.Eraser -> PdfInputHardwareSource.ERASER
        PointerType.Touch -> PdfInputHardwareSource.FINGER
        PointerType.Mouse -> PdfInputHardwareSource.MOUSE
        else -> PdfInputHardwareSource.UNKNOWN
    }

    fun classifyMotionToolType(toolType: Int): PdfInputHardwareSource = when (toolType) {
        MotionEvent.TOOL_TYPE_STYLUS -> PdfInputHardwareSource.STYLUS
        MotionEvent.TOOL_TYPE_ERASER -> PdfInputHardwareSource.ERASER
        MotionEvent.TOOL_TYPE_FINGER -> PdfInputHardwareSource.FINGER
        MotionEvent.TOOL_TYPE_MOUSE -> PdfInputHardwareSource.MOUSE
        else -> PdfInputHardwareSource.UNKNOWN
    }

    fun canDrawOrEraseInk(
        source: PdfInputHardwareSource,
        interactionMode: PdfInteractionMode
    ): Boolean {
        // Only physical Stylus or Eraser hardware can paint freehand strokes, erase ink, lasso, or laser.
        // Finger touch NEVER draws ink in READ, PEN, or MARKUP modes.
        return source.isStylusOrEraser
    }

    fun canStartTextSelection(source: PdfInputHardwareSource): Boolean {
        // Strictly Finger (or desktop Mouse fallback), NEVER Stylus or Eraser.
        return source == PdfInputHardwareSource.FINGER || source == PdfInputHardwareSource.MOUSE
    }

    fun canDragSelectionHandle(source: PdfInputHardwareSource): Boolean {
        return source == PdfInputHardwareSource.FINGER || source == PdfInputHardwareSource.MOUSE
    }

    fun canScrollWithSinglePointer(
        source: PdfInputHardwareSource,
        isStylusActive: Boolean,
        isSelectingTextOrHandle: Boolean,
        isMultiTouchActive: Boolean
    ): Boolean {
        if (source.isStylusOrEraser) return false
        if (isStylusActive || isSelectingTextOrHandle || isMultiTouchActive) return false
        return true
    }
}

/**
 * Physical 4-corner docking positions inside the PDF viewport for floating Undo/Redo and Pen controls.
 * Using physical Left/Right avoids RTL/LTR inversion bugs when snapping after a finger drag.
 */
enum class PdfFloatingCorner(
    val isLeft: Boolean,
    val isTop: Boolean
) {
    TOP_LEFT(isLeft = true, isTop = true),
    TOP_RIGHT(isLeft = false, isTop = true),
    BOTTOM_LEFT(isLeft = true, isTop = false),
    BOTTOM_RIGHT(isLeft = false, isTop = false);

    companion object {
        fun snapToNearest(
            centerX: Float,
            centerY: Float,
            containerWidth: Float,
            containerHeight: Float
        ): PdfFloatingCorner {
            val left = centerX < containerWidth * 0.5f
            val top = centerY < containerHeight * 0.5f
            return when {
                left && top -> TOP_LEFT
                !left && top -> TOP_RIGHT
                left && !top -> BOTTOM_LEFT
                else -> BOTTOM_RIGHT
            }
        }
    }
}

