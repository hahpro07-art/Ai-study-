package com.example

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.unit.LayoutDirection
import com.example.ui.components.KnowraSplashOverlay
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w1280dp-h800dp-land-xhdpi")
class KnowraSplashTest {
    @get:Rule val compose = createComposeRule()

    @Test fun tabletRtl() = checkSplash(LayoutDirection.Rtl)
    @Test fun tabletLtr() = checkSplash(LayoutDirection.Ltr)

    private fun checkSplash(direction: LayoutDirection) {
        val visible = mutableStateOf(true)
        compose.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides direction) {
                KnowraSplashOverlay(visible.value)
            }
        }
        val mark = compose.onNodeWithContentDescription("KNOWRA")
        mark.assertIsDisplayed()
        compose.runOnIdle { visible.value = false }
        mark.assertDoesNotExist()
    }
}
