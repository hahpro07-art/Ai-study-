package com.example

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.unit.LayoutDirection
import com.example.domain.pdf.ContextualHandwriting
import com.example.domain.pdf.NormalizedStrokePoint
import com.example.ui.components.pdf.PdfFocusReaderHeader
import com.example.ui.theme.StudyCompanionTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.hypot

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ReaderFocusAndContextualInkTest {
    @get:Rule val compose = createComposeRule()

    @Test fun focusControlsHavePhysicalRightAnchorAndPageNavigationInRtl() {
        val zoom = mutableFloatStateOf(1f)
        var opened = false
        var backed = false
        compose.setContent {
            StudyCompanionTheme(darkTheme = false) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    Box(Modifier.fillMaxSize()) {
                        PdfFocusReaderHeader("Chapter 1.pdf", 3, 20, { zoom.floatValue }, true,
                            { backed = true }, null, { opened = true },
                            Modifier.align(AbsoluteAlignment.TopRight))
                    }
                }
            }
        }
        compose.onNodeWithTag("reader_focus_header").assertIsDisplayed()
        compose.onNodeWithTag("reader_focus_document_name").assertIsDisplayed()
        compose.onNodeWithTag("reader_focus_pages").performClick()
        compose.onNodeWithTag("workspace_back_button").performClick()
        assertTrue(opened && backed)
        compose.onNodeWithTag("reader_focus_zoom").assertDoesNotExist()
        compose.mainClock.autoAdvance = false
        compose.runOnIdle { zoom.floatValue = 1.5f }
        compose.mainClock.advanceTimeBy(350)
        compose.waitForIdle()
        compose.onNodeWithTag("reader_focus_zoom").assertIsDisplayed()
        compose.mainClock.advanceTimeBy(2000)
        compose.waitForIdle()
        compose.onNodeWithTag("reader_focus_zoom").assertDoesNotExist()
    }

    @Test fun repeatedTokenRefinementKeepsSlantEndpointsPressureAndTilt() {
        val clean = (0..32).map { i -> NormalizedStrokePoint(.25f+i*.001f,.25f+i*.004f,.8f,.3f) }
        val rough = clean.mapIndexed { i,p -> if (i == 0 || i == 32) p else p.copy(x=p.x + if(i%2==0) .004f else -.004f) }
        val template = ContextualHandwriting.frame(clean)!!
        val improved = ContextualHandwriting.refineStroke(rough, template)
        assertNotEquals(rough, improved)
        assertEquals(rough.first(), improved.first())
        assertEquals(rough.last(), improved.last())
        improved.zip(rough).forEach { (a,b) ->
            assertEquals(a.pressure,b.pressure,0f)
            assertEquals(a.tilt,b.tilt,0f)
            assertTrue(hypot(a.x-b.x,a.y-b.y) <= .001201f)
        }
        val dot = listOf(NormalizedStrokePoint(.4f,.4f),NormalizedStrokePoint(.401f,.401f))
        assertEquals(dot, ContextualHandwriting.refineStroke(dot,template))
    }
}
