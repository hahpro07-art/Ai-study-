package com.example.ui.components

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.longClick
import androidx.compose.ui.unit.LayoutDirection
import com.example.core.AppLanguage
import com.example.core.stringsFor
import com.example.data.local.PdfFileEntity
import com.example.ui.screens.workspace.WorkspaceFileRowItem
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FileGestureRegressionTest {
    @get:Rule val rule = createComposeRule()
    @Test @Config(sdk = [36], qualifiers = "ldrtl-w1024dp-h768dp")
    fun arabicTapOpensAndLongPressShowsActions() = exercise(AppLanguage.AR, LayoutDirection.Rtl)

    @Test @Config(sdk = [36], qualifiers = "ldltr-w1024dp-h768dp")
    fun englishTapOpensAndLongPressShowsActions() = exercise(AppLanguage.EN, LayoutDirection.Ltr)

    private fun exercise(language: AppLanguage, direction: LayoutDirection) {
        var opens = 0
        val file = PdfFileEntity(id = "doc", subjectId = "bio", displayName = "Chapter.pdf", localPath = "/doc.pdf", pageCount = 2, fileSizeBytes = 10L, sortOrder = 0)
        rule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides direction) {
                MaterialTheme {
                    WorkspaceFileRowItem(file, false, false, 0f, false, false, false,
                        stringsFor(language), language == AppLanguage.AR, {}, {},
                        { opens++ }, {}, {}, {}, {}, {})
                }
            }
        }
        rule.onNodeWithTag("workspace_file_row_doc").performClick()
        rule.runOnIdle { assertEquals(1, opens) }
        rule.onNodeWithTag("workspace_file_row_doc").performTouchInput { longClick() }
        rule.onNodeWithText(stringsFor(language).rename).assertExists()
        rule.runOnIdle { assertEquals(1, opens) }
    }
}
