package com.example.core

/** Fit-width is the default; zooming out exposes equal margins without permitting excessive shrink. */
object PdfReadingZoom {
    const val MIN = .65f
    const val FIT = 1f
    const val MAX = 15f

    fun clamp(value: Float): Float = if (value.isFinite()) value.coerceIn(MIN, MAX) else FIT
}
