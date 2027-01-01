package com.example.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class KnowraDesignSystemTest {
    @Test fun layoutUsesEightPointGridAndSharedTouchSizes() {
        listOf(ScholarSpacing.xs, ScholarSpacing.sm, ScholarSpacing.md, ScholarSpacing.lg,
            ScholarSpacing.xl, ScholarSpacing.xxl, ScholarSpacing.section, ScholarSpacing.page,
            ScholarSizes.minTouchTarget, ScholarSizes.buttonHeight, ScholarSizes.inputMinHeight,
            ScholarSizes.compactButtonHeight).forEach {
            assertEquals(0f, it.value % SCHOLAR_LAYOUT_GRID_DP, 0f)
        }
        assertEquals(4.dp, ScholarSpacing.xxs)
        assertEquals(48.dp, ScholarSizes.minTouchTarget)
        assertEquals(24.dp, ScholarRadius.lg)
        assertTrue(ScholarElevation.floating > ScholarElevation.raised)
    }

    private fun contrast(a: Color, b: Color): Float {
        val bright = maxOf(a.luminance(), b.luminance())
        val dark = minOf(a.luminance(), b.luminance())
        return (bright + .05f) / (dark + .05f)
    }

    @Test fun solidNeutralSurfacesAndAccessibleInk() {
        val light = listOf(KnowraSurface, SoftPaperLow, SoftStone, SoftPaperHigh)
        val dark = listOf(DeepSlate, SlateSurface, ElevatedSlate, HighestSlate)
        assertTrue(light.zipWithNext().all { (a,b) -> a.luminance() > b.luminance() })
        assertTrue(dark.zipWithNext().all { (a,b) -> a.luminance() < b.luminance() })
        assertTrue(light.all { contrast(it, KnowraInkPrimary) >= 4.5f })
        assertTrue(dark.all { contrast(it, DarkTextPrimary) >= 4.5f })
        assertTrue(contrast(KnowraElectricBlueAccessible, Color.White) >= 4.5f)
        assertTrue(contrast(KnowraIceCyan, KnowraMidnightNavy) >= 4.5f)
    }

    @Test fun typographyKeepsHierarchyAndReadableLineHeight() {
        assertTrue(Typography.displayLarge.fontSize > Typography.headlineLarge.fontSize)
        assertTrue(Typography.headlineLarge.fontSize > Typography.titleLarge.fontSize)
        assertTrue(Typography.titleLarge.fontSize > Typography.bodyMedium.fontSize)
        assertTrue(Typography.bodyMedium.fontSize > Typography.labelMedium.fontSize)
        assertEquals(24.sp, Typography.bodyLarge.lineHeight)
        assertEquals(20.sp, Typography.bodyMedium.lineHeight)
    }
}
