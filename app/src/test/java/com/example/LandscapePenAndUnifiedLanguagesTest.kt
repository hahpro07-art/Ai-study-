package com.example

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.LayoutDirection
import com.example.core.AcademicLanguageConfig
import com.example.core.AppLanguage
import com.example.core.ExamExplanationLanguage
import com.example.core.ExamLanguage
import com.example.core.LearningLanguage
import com.example.core.stringsFor
import com.example.domain.pdf.HandwritingToolSettings
import com.example.ui.components.HandwritingToolSettingsDialog
import com.example.ui.components.settings.LanguageSelectionBottomSheet
import com.example.ui.components.settings.SettingsAppearanceAndLanguageCard
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.StudyCompanionTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LandscapePenAndUnifiedLanguagesTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    @Config(qualifiers = "w412dp-h915dp-port-xxhdpi")
    fun phoneOverviewGroupsAppearanceAndAccountWithoutReaderDefaults() {
        var updatedSettings: HandwritingToolSettings? = null

        composeTestRule.setContent {
            StudyCompanionTheme(darkTheme = false) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    SettingsScreen(
                        strings = stringsFor(AppLanguage.AR),
                        language = AppLanguage.AR,
                        isDarkTheme = false,
                        keepScreenOn = false,
                        handwritingSettings = HandwritingToolSettings(palmRejectionStylusOnly = true),
                        isSignedIn = false,
                        userEmail = null,
                        subjectCount = 2,
                        dueFlashcardsCount = 5,
                        solvedHomeworkCount = 3,
                        onOpenAccountClick = {},
                        onToggleTheme = {},
                        onToggleLanguage = {},
                        onToggleKeepScreenOn = {},
                        onUpdateHandwritingSettings = { updatedSettings = it }
                    )
                }
            }
        }

        composeTestRule.onNodeWithTag("settings_category_data_backup").assertIsDisplayed()
        composeTestRule.onNodeWithTag("settings_language_row").assertDoesNotExist()
        composeTestRule.onNodeWithTag("settings_category_appearance").assertIsDisplayed().performClick()
        composeTestRule.onNodeWithTag("settings_language_row").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("settings_reader_night_mode").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("settings_reader_defaults_card").assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "w1024dp-h600dp-land")
    fun landscapeSettingsScreenOpensPenSettingsWithoutNestedScrollCrash() {
        var updatedSettings: HandwritingToolSettings? = null

        composeTestRule.setContent {
            StudyCompanionTheme(darkTheme = false) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    SettingsScreen(
                        strings = stringsFor(AppLanguage.AR),
                        language = AppLanguage.AR,
                        isDarkTheme = false,
                        keepScreenOn = false,
                        handwritingSettings = HandwritingToolSettings(palmRejectionStylusOnly = true),
                        isSignedIn = false,
                        userEmail = null,
                        subjectCount = 2,
                        dueFlashcardsCount = 5,
                        solvedHomeworkCount = 3,
                        onOpenAccountClick = {},
                        onToggleTheme = {},
                        onToggleLanguage = {},
                        onToggleKeepScreenOn = {},
                        onUpdateHandwritingSettings = { updatedSettings = it }
                    )
                }
            }
        }

        // Open Pen Settings from the wide tablet/landscape navigation rail
        composeTestRule.onNodeWithTag("settings_nav_pen_settings").assertIsDisplayed().performClick()

        // Must render PenSettingsScreen cleanly without IllegalStateException (nested verticalScroll)
        composeTestRule.onNodeWithTag("pen_settings_screen").assertIsDisplayed()
        composeTestRule.onNodeWithTag("pen_settings_summary_card").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("palm_rejection_stylus_only_switch").performScrollTo().assertIsDisplayed().performClick()
        assertEquals(false, updatedSettings?.palmRejectionStylusOnly)
        composeTestRule.onNodeWithTag("pen_sensitivity_slider").performScrollTo().assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w844dp-h390dp-land")
    fun handwritingToolSettingsDialogRendersAndScrollsOnShortLandscape() {
        var updated: HandwritingToolSettings? = null

        composeTestRule.setContent {
            StudyCompanionTheme(darkTheme = false) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    HandwritingToolSettingsDialog(
                        settings = HandwritingToolSettings(palmRejectionStylusOnly = false),
                        language = AppLanguage.AR,
                        onUpdateSettings = { updated = it },
                        onDismiss = {}
                    )
                }
            }
        }

        composeTestRule.onNodeWithTag("handwriting_tool_settings_dialog").assertIsDisplayed()
        composeTestRule.onNodeWithTag("handwriting_settings_back_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("palm_rejection_stylus_only_switch").performScrollTo().performClick()
        assertEquals(true, updated?.palmRejectionStylusOnly)
        composeTestRule.onNodeWithTag("stylus_double_tap_row").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun dockGestureDialogDoesNotExposeOrResetGeneralPenSettings() {
        val original = HandwritingToolSettings(penSensitivity = 1.5f,
            palmRejectionStylusOnly = true, enableCanvasStylusDoubleTap = true)
        var updated: HandwritingToolSettings? = null
        composeTestRule.setContent {
            StudyCompanionTheme {
                HandwritingToolSettingsDialog(original, AppLanguage.EN,
                    onUpdateSettings = { updated = it }, onDismiss = {}, gesturesOnly = true)
            }
        }
        composeTestRule.onNodeWithTag("pen_settings_summary_card").assertDoesNotExist()
        composeTestRule.onNodeWithTag("palm_rejection_stylus_only_switch").assertDoesNotExist()
        composeTestRule.onNodeWithTag("stylus_double_tap_row").assertIsDisplayed()
        composeTestRule.onNodeWithTag("handwriting_settings_reset_button").performClick()
        assertEquals(original.penSensitivity, updated?.penSensitivity)
        assertEquals(true, updated?.palmRejectionStylusOnly)
        assertEquals(false, updated?.enableCanvasStylusDoubleTap)
    }

    @Test
    fun appearanceCardHidesInlineAcademicLanguagesBehindSingleButton() {
        var openedUnifiedMenu = false

        composeTestRule.setContent {
            StudyCompanionTheme(darkTheme = false) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    SettingsAppearanceAndLanguageCard(
                        language = AppLanguage.AR,
                        isDarkTheme = false,
                        keepScreenOn = false,
                        onSelectTheme = {},
                        onOpenLanguageSheet = { openedUnifiedMenu = true },
                        onToggleKeepScreenOn = {}
                    )
                }
            }
        }

        // Inline 3 academic language selectors must NOT be visible on main Settings card
        assertTrue(composeTestRule.onAllNodesWithTag("academic_languages_section").fetchSemanticsNodes().isEmpty())
        assertTrue(composeTestRule.onAllNodesWithTag("learning_lang_bilingual").fetchSemanticsNodes().isEmpty())
        assertTrue(composeTestRule.onAllNodesWithTag("exam_lang_en").fetchSemanticsNodes().isEmpty())
        assertTrue(composeTestRule.onAllNodesWithTag("exam_explain_lang_ar").fetchSemanticsNodes().isEmpty())

        // Single dedicated button opens unified languages menu
        composeTestRule.onNodeWithTag("settings_language_row").assertIsDisplayed().performClick()
        assertTrue(openedUnifiedMenu)
    }

    @Test
    fun additionalLocalesCanBeSelectedIndependentlyInLtr() {
        var ui: AppLanguage? = null
        var config: AcademicLanguageConfig? = null
        composeTestRule.setContent {
            StudyCompanionTheme(darkTheme = false) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    LanguageSelectionBottomSheet(
                        currentLanguage = AppLanguage.EN,
                        onSaveLanguage = { ui = it },
                        onSaveAcademicConfig = { config = it },
                        onDismiss = {}
                    )
                }
            }
        }
        fun pick(prefix: String, code: String) {
            composeTestRule.onNodeWithTag("${prefix}_more").performScrollTo().performClick()
            composeTestRule.onNodeWithTag("${prefix}_$code").performScrollTo().performClick()
        }
        pick("language_option", "zh_hans")
        pick("learning_lang", "tr")
        pick("exam_lang", "es")
        pick("exam_explain_lang", "zh_hant")
        composeTestRule.onNodeWithTag("language_sheet_save_button").performClick()
        assertEquals(AppLanguage.ZH_HANS, ui)
        assertEquals(LearningLanguage.TR, config?.learningLanguage)
        assertEquals(ExamLanguage.ES, config?.examLanguage)
        assertEquals(ExamExplanationLanguage.ZH_HANT, config?.examExplanationLanguage)
    }

    @Test
    fun unifiedLanguagesSheetStagesAllFourLanguagesUntilExplicitSave() {
        var savedAppLang: AppLanguage? = null
        var savedAcademic: AcademicLanguageConfig? = null
        var dismissed = false

        composeTestRule.setContent {
            StudyCompanionTheme(darkTheme = false) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    LanguageSelectionBottomSheet(
                        currentLanguage = AppLanguage.AR,
                        initialAcademicConfig = AcademicLanguageConfig(
                            learningLanguage = LearningLanguage.AR,
                            examLanguage = ExamLanguage.EN,
                            examExplanationLanguage = ExamExplanationLanguage.AR
                        ),
                        onSaveLanguage = { savedAppLang = it },
                        onSaveAcademicConfig = { savedAcademic = it },
                        onDismiss = { dismissed = true }
                    )
                }
            }
        }

        // All 4 controls exist in the single unified sheet
        composeTestRule.onNodeWithTag("language_option_more").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("language_option_en").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("learning_lang_more").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("learning_lang_bilingual").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("exam_lang_more").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("exam_lang_ar").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("exam_explain_lang_more").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("exam_explain_lang_bilingual").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("unified_languages_preview").assertIsDisplayed()

        // Nothing committed before explicit Save
        assertNull(savedAppLang)
        assertNull(savedAcademic)

        composeTestRule.onNodeWithTag("language_sheet_save_button").performClick()

        assertEquals(AppLanguage.EN, savedAppLang)
        assertEquals(LearningLanguage.BILINGUAL, savedAcademic?.learningLanguage)
        assertEquals(ExamLanguage.AR, savedAcademic?.examLanguage)
        assertEquals(ExamExplanationLanguage.BILINGUAL, savedAcademic?.examExplanationLanguage)
        assertTrue(dismissed)
    }
}
