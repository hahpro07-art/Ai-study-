package com.example

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.unit.LayoutDirection
import com.example.domain.pdf.ContextualHandwriting
import com.example.domain.pdf.NormalizedStrokePoint
import com.example.ui.components.pdf.PdfFocusReaderHeader
import com.example.ui.components.PdfGestureState
import com.example.ui.components.pdf.READER_ZOOM_VISIBLE_MILLIS
import com.example.ui.components.pdf.collectReaderZoomFeedback
import com.example.ui.theme.StudyCompanionTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.hypot
import java.util.concurrent.ConcurrentLinkedQueue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w840dp-h1000dp")
class ReaderFocusAndContextualInkTest {
    @get:Rule val compose = createComposeRule()

    @Test fun focusControlsHavePhysicalRightAnchorAndPageNavigationInRtl() {
        verifyFocusControls(LayoutDirection.Rtl)
    }

    @Test fun focusControlsHavePhysicalRightAnchorAndPageNavigationInLtr() {
        verifyFocusControls(LayoutDirection.Ltr)
    }

    private fun verifyFocusControls(direction: LayoutDirection) {
        val gesture = PdfGestureState()
        var opened = false
        var backed = false
        // Use a controlled suspension rather than Robolectric's wall-clock/Compose-clock mix.
        // The real 1300 ms delay is tested separately below without a UI clock.
        val gates = ConcurrentLinkedQueue<CompletableDeferred<Unit>>()
        compose.setContent {
            StudyCompanionTheme(darkTheme = false) {
                CompositionLocalProvider(LocalLayoutDirection provides direction) {
                    Box(Modifier.fillMaxSize().testTag("reader_focus_root")) {
                        PdfFocusReaderHeader("Chapter 1.pdf", 3, 20, gesture.zoomFeedbackEvents,
                            direction == LayoutDirection.Rtl,
                            { backed = true }, null, { opened = true },
                            Modifier.align(AbsoluteAlignment.TopRight),
                            awaitZoomTimeout = { duration ->
                                assertEquals(READER_ZOOM_VISIBLE_MILLIS, duration)
                                val gate = CompletableDeferred<Unit>()
                                gates.add(gate)
                                gate.await()
                            })
                    }
                }
            }
        }
        val header = compose.onNodeWithTag("reader_focus_header")
        header.assertIsDisplayed()
        val root = compose.onNodeWithTag("reader_focus_root").getUnclippedBoundsInRoot()
        assertEquals(root.right.value, header.getUnclippedBoundsInRoot().right.value, 1f)
        compose.onNodeWithTag("reader_focus_document_name").assertIsDisplayed()
        val backBounds = compose.onNodeWithTag("workspace_back_button").getUnclippedBoundsInRoot()
        val pageBounds = compose.onNodeWithTag("reader_focus_pages").getUnclippedBoundsInRoot()
        if (direction == LayoutDirection.Rtl) assertTrue(backBounds.left > pageBounds.left)
        else assertTrue(backBounds.left < pageBounds.left)
        compose.onNodeWithTag("reader_focus_pages").performClick()
        compose.onNodeWithTag("workspace_back_button").performClick()
        assertTrue(opened && backed)
        compose.onNodeWithTag("reader_focus_zoom").assertDoesNotExist()

        compose.runOnIdle {
            gesture.setViewportTransform(1.5f, 0f)
            Snapshot.sendApplyNotifications()
        }
        compose.waitUntil(timeoutMillis = 5000) { gates.size == 1 }
        compose.runOnIdle { Snapshot.sendApplyNotifications() }
        compose.onNodeWithTag("reader_focus_zoom").assertIsDisplayed()
        compose.onNodeWithText("150%").assertIsDisplayed()
        val first = checkNotNull(gates.poll())

        compose.runOnIdle {
            gesture.applyFocalZoomAndPanX(1.75f / 1.5f, 0f, 0f)
            Snapshot.sendApplyNotifications()
        }
        compose.waitUntil(timeoutMillis = 5000) { gates.size == 1 }
        val second = checkNotNull(gates.poll())
        first.complete(Unit) // cancelled earlier effect cannot dismiss the new percentage
        compose.runOnIdle { Snapshot.sendApplyNotifications() }
        compose.onNodeWithText("175%").assertIsDisplayed()
        second.complete(Unit)
        compose.waitUntil(timeoutMillis = 5000) {
            compose.runOnIdle { Snapshot.sendApplyNotifications() }
            compose.onAllNodesWithTag("reader_focus_zoom").fetchSemanticsNodes().isEmpty()
        }
        compose.onNodeWithTag("reader_focus_zoom").assertDoesNotExist()
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test fun viewportZoomEventsRestartTimeoutAndReturnToOriginalScale() = runTest {
        val gesture = PdfGestureState()
        val displayed = mutableListOf<Int?>()
        val observer = launch {
            collectReaderZoomFeedback(gesture.zoomFeedbackEvents) { displayed.add(it) }
        }
        runCurrent()
        assertTrue(displayed.isEmpty()) // no flash on reader opening

        gesture.setViewportTransform(1.5f, 0f)
        runCurrent()
        assertEquals(listOf(150), displayed)
        advanceTimeBy(1000)
        gesture.resetZoomAndPan()
        runCurrent()
        assertEquals(listOf(150, 100), displayed)
        advanceTimeBy(1299)
        runCurrent()
        assertEquals(listOf(150, 100), displayed)
        advanceTimeBy(1)
        runCurrent()
        assertEquals(listOf(150, 100, null), displayed)

        // Pan-only and sub-percent gesture deltas are not new zoom notifications.
        gesture.setViewportTransform(1.001f, 0f)
        gesture.applyHorizontalPan(20f)
        runCurrent()
        assertEquals(listOf(150, 100, null), displayed)
        // Verify actual pinch event and the resulting clamped scale.
        gesture.updateViewportSize(800f, 1000f, 800f)
        gesture.applyFocalZoomAndPanX(2f, 0f, 400f)
        runCurrent()
        assertEquals(200, displayed.last())
        assertEquals(2.002f, gesture.zoomScale, 0.01f)
        observer.cancel()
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
