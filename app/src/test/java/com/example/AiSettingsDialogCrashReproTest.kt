package com.example

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.domain.ocr.BaiduQuotaSnapshot
import com.example.ui.components.OcrEngineQuotaStatusCard
import com.example.ui.theme.StudyCompanionTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AiSettingsDialogCrashReproTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun ocrEngineQuotaStatusCardInsideDialog_doesNotCrash() {
        composeRule.setContent {
            StudyCompanionTheme {
                Dialog(
                    onDismissRequest = {},
                    properties = DialogProperties(usePlatformDefaultWidth = false)
                ) {
                    OcrEngineQuotaStatusCard(
                        isArabic = true,
                        snapshot = BaiduQuotaSnapshot(),
                        lastIngestionAudit = null
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("local_gpu_ocr_panel").assertExists()
        composeRule.onNodeWithTag("local_ocr_compatibility_card").assertExists()
        composeRule.onNodeWithTag("local_ocr_profile_battery_saver").performClick()
        composeRule.onNodeWithTag("local_ocr_only_mode_toggle").performClick()
        composeRule.onNodeWithTag("local_ocr_accel_hybrid_gpu_vision").performClick()
        composeRule.waitForIdle()
    }
}
