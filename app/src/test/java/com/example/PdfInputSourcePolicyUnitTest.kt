package com.example

import android.view.MotionEvent
import androidx.compose.ui.input.pointer.PointerType
import com.example.domain.pdf.PdfInputHardwareSource
import com.example.domain.pdf.PdfInputSourcePolicy
import com.example.domain.pdf.PdfInteractionMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PdfInputSourcePolicyUnitTest {

    @Test
    fun pointerClassification_distinguishesFingerStylusEraserAndMouse() {
        assertEquals(PdfInputHardwareSource.FINGER, PdfInputSourcePolicy.classifyPointerType(PointerType.Touch))
        assertEquals(PdfInputHardwareSource.STYLUS, PdfInputSourcePolicy.classifyPointerType(PointerType.Stylus))
        assertEquals(PdfInputHardwareSource.ERASER, PdfInputSourcePolicy.classifyPointerType(PointerType.Eraser))
        assertEquals(PdfInputHardwareSource.MOUSE, PdfInputSourcePolicy.classifyPointerType(PointerType.Mouse))

        assertEquals(PdfInputHardwareSource.FINGER, PdfInputSourcePolicy.classifyMotionToolType(MotionEvent.TOOL_TYPE_FINGER))
        assertEquals(PdfInputHardwareSource.STYLUS, PdfInputSourcePolicy.classifyMotionToolType(MotionEvent.TOOL_TYPE_STYLUS))
        assertEquals(PdfInputHardwareSource.ERASER, PdfInputSourcePolicy.classifyMotionToolType(MotionEvent.TOOL_TYPE_ERASER))
    }

    @Test
    fun fingerTouch_neverDrawsHandwritingInkEvenInPenOrMarkupMode() {
        PdfInteractionMode.entries.forEach { mode ->
            assertFalse(
                "Finger MUST NEVER draw ink in $mode",
                PdfInputSourcePolicy.canDrawOrEraseInk(PdfInputHardwareSource.FINGER, mode)
            )
            assertFalse(
                "Mouse MUST NOT draw ink in $mode",
                PdfInputSourcePolicy.canDrawOrEraseInk(PdfInputHardwareSource.MOUSE, mode)
            )
            assertTrue(
                "Stylus CAN draw/annotate in $mode",
                PdfInputSourcePolicy.canDrawOrEraseInk(PdfInputHardwareSource.STYLUS, mode)
            )
            assertTrue(
                "Hardware Eraser CAN erase ink in $mode",
                PdfInputSourcePolicy.canDrawOrEraseInk(PdfInputHardwareSource.ERASER, mode)
            )
        }
    }

    @Test
    fun stylusAndEraser_neverTriggerTextSelectionOrDragSelectionHandles() {
        assertTrue(PdfInputSourcePolicy.canStartTextSelection(PdfInputHardwareSource.FINGER))
        assertTrue(PdfInputSourcePolicy.canDragSelectionHandle(PdfInputHardwareSource.FINGER))

        assertFalse(PdfInputSourcePolicy.canStartTextSelection(PdfInputHardwareSource.STYLUS))
        assertFalse(PdfInputSourcePolicy.canStartTextSelection(PdfInputHardwareSource.ERASER))
        assertFalse(PdfInputSourcePolicy.canDragSelectionHandle(PdfInputHardwareSource.STYLUS))
        assertFalse(PdfInputSourcePolicy.canDragSelectionHandle(PdfInputHardwareSource.ERASER))
    }

    @Test
    fun singlePointerScroll_allowsFingerOnlyAndYieldsWhenSelectingOrStylusActive() {
        assertTrue(
            PdfInputSourcePolicy.canScrollWithSinglePointer(
                source = PdfInputHardwareSource.FINGER,
                isStylusActive = false,
                isSelectingTextOrHandle = false,
                isMultiTouchActive = false
            )
        )
        assertFalse(
            PdfInputSourcePolicy.canScrollWithSinglePointer(
                source = PdfInputHardwareSource.STYLUS,
                isStylusActive = false,
                isSelectingTextOrHandle = false,
                isMultiTouchActive = false
            )
        )
        assertFalse(
            PdfInputSourcePolicy.canScrollWithSinglePointer(
                source = PdfInputHardwareSource.FINGER,
                isStylusActive = true,
                isSelectingTextOrHandle = false,
                isMultiTouchActive = false
            )
        )
        assertFalse(
            PdfInputSourcePolicy.canScrollWithSinglePointer(
                source = PdfInputHardwareSource.FINGER,
                isStylusActive = false,
                isSelectingTextOrHandle = true,
                isMultiTouchActive = false
            )
        )
        assertFalse(
            PdfInputSourcePolicy.canScrollWithSinglePointer(
                source = PdfInputHardwareSource.FINGER,
                isStylusActive = false,
                isSelectingTextOrHandle = false,
                isMultiTouchActive = true
            )
        )
    }
}
