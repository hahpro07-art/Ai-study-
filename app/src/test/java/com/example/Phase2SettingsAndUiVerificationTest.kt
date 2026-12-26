package com.example

import android.content.Context
import android.content.res.Configuration
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.core.app.ApplicationProvider
import com.example.core.AcademicLanguageConfig
import com.example.core.ExamExplanationLanguage
import com.example.core.ExamLanguage
import com.example.core.LearningLanguage
import com.example.core.AppLanguage
import com.example.core.PreferencesRepository
import com.example.core.ThemePreference
import com.example.core.stringsFor
import com.example.domain.pdf.HandwritingToolSettings
import com.example.ui.components.settings.LanguageSelectionBottomSheet
import com.example.ui.components.settings.SettingsAppearanceAndLanguageCard
import com.example.ui.components.settings.SettingsCategory
import com.example.ui.screens.PenSettingsScreen
import com.example.ui.theme.StudyCompanionTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Phase2SettingsAndUiVerificationTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun personalUsageDoesNotMixAccounts() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = PreferencesRepository(context)
        val a = java.util.UUID.randomUUID().toString()
        val b = java.util.UUID.randomUUID().toString()
        repo.recordAiUsage(com.example.data.ai.AiUsageEvent("model", "question", 3, 4, 7), a)
        assertEquals(1L to 7L, repo.personalUsage(a).first())
        assertEquals(0L to 0L, repo.personalUsage(b).first())
    }

    @Test
    fun deletionNeverStartsBeforeSevenDaysOrWithAnOldSignIn() {
        val deletion = com.example.data.remote.AccountDeletion
        val request = 1800000000000L
        val deadline = request + deletion.GRACE
        assertEquals(604800000L, deletion.GRACE)
        assertFalse(deletion.eligible(deadline, deadline - 1, deadline - 1))
        assertFalse(deletion.eligible(deadline, deadline, request))
        assertFalse(deletion.eligible(0L, deadline, deadline))
        assertTrue(deletion.eligible(deadline, deadline, deadline))
    }

    @Test
    fun academicLanguagesPersistTogetherWithoutChangingTheInterface() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = PreferencesRepository(context)
        val previous = repo.getAcademicLanguageConfigNow()
        val uiLanguage = repo.rootShellPrefsFlow.first().language
        val next = AcademicLanguageConfig(
            learningLanguage = LearningLanguage.EN,
            examLanguage = ExamLanguage.AR,
            examExplanationLanguage = ExamExplanationLanguage.BILINGUAL
        )
        try {
            repo.setAcademicLanguageConfig(next)
            val reopened = PreferencesRepository(context)
            assertEquals(next, reopened.getAcademicLanguageConfigNow())
            assertEquals(next, reopened.preferencesFlow.first().academicLanguageConfig)
            assertEquals(uiLanguage, reopened.rootShellPrefsFlow.first().language)
        } finally {
            repo.setAcademicLanguageConfig(previous)
        }
    }

    @Test
    fun themeAndLanguagePersistAcrossRepositoryReads() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = PreferencesRepository(context)

        repo.setTheme(ThemePreference.DARK)
        repo.setLanguage(AppLanguage.EN)
        val afterFirstWrite = repo.rootShellPrefsFlow.first()
        assertEquals(ThemePreference.DARK, afterFirstWrite.theme)
        assertEquals(AppLanguage.EN, afterFirstWrite.language)

        // Simulate a fresh repository instance reading the persisted DataStore values
        val relaunchedRepo = PreferencesRepository(context)
        val afterRelaunch = relaunchedRepo.rootShellPrefsFlow.first()
        assertEquals(ThemePreference.DARK, afterRelaunch.theme)
        assertEquals(AppLanguage.EN, afterRelaunch.language)

        // Switch back to LIGHT and Arabic
        relaunchedRepo.setTheme(ThemePreference.LIGHT)
        relaunchedRepo.setLanguage(AppLanguage.AR)
        val afterSecondWrite = relaunchedRepo.rootShellPrefsFlow.first()
        assertEquals(ThemePreference.LIGHT, afterSecondWrite.theme)
        assertEquals(AppLanguage.AR, afterSecondWrite.language)
    }

    @Test
    fun themePreferenceSystemKeyPreservedForBackwardCompatibility() {
        assertEquals("light", ThemePreference.LIGHT.key)
        assertEquals("dark", ThemePreference.DARK.key)
        assertEquals("system", ThemePreference.SYSTEM.key)
    }

    @Test
    fun localizationResourcesResolveArabicAndEnglishProperly() {
        val context = ApplicationProvider.getApplicationContext<Context>()

        val arStrings = stringsFor(AppLanguage.AR)
        val enStrings = stringsFor(AppLanguage.EN)
        assertEquals("الإعدادات والملف الشخصي", arStrings.settingsTitle)
        assertEquals("Settings & Profile", enStrings.settingsTitle)
        assertTrue(arStrings.settingsTitle.isNotBlank())
        assertTrue(enStrings.settingsTitle.isNotBlank())
        assertFalse(arStrings.settingsTitle == enStrings.settingsTitle)
        assertFalse(arStrings.aiUsageFooterNote.contains("ChatGPT", ignoreCase = true))
        assertFalse(enStrings.aiUsageFooterNote.contains("ChatGPT", ignoreCase = true))

        val arConfig = Configuration(context.resources.configuration).apply {
            setLocale(Locale.forLanguageTag("ar"))
        }
        val arContext = context.createConfigurationContext(arConfig)
        assertEquals("KNOWRA", arContext.getString(R.string.app_name))
        assertEquals("المراجعة اليومية", arContext.getString(R.string.widget_revision_label))

        val enConfig = Configuration(context.resources.configuration).apply {
            setLocale(Locale.ENGLISH)
        }
        val enContext = context.createConfigurationContext(enConfig)
        assertEquals("KNOWRA", enContext.getString(R.string.app_name))
        assertEquals("Daily Revision", enContext.getString(R.string.widget_revision_label))
    }

    @Test
    fun settingsCategorySeparatesAiMemoryFromPenSettings() {
        val names = SettingsCategory.entries.map { it.name }.toSet()
        assertTrue(names.contains("AI_MEMORY"))
        assertTrue(names.contains("PEN_SETTINGS"))
        assertFalse(names.contains("AI_AND_TOOLS"))
    }

    @Test
    fun languageBottomSheetHasTwoChoicesAndRequiresExplicitSave() {
        var saved: AppLanguage? = null
        var dismissed = false

        composeTestRule.setContent {
            StudyCompanionTheme(darkTheme = false) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    LanguageSelectionBottomSheet(
                        currentLanguage = AppLanguage.AR,
                        onSaveLanguage = { saved = it },
                        onDismiss = { dismissed = true }
                    )
                }
            }
        }

        composeTestRule.onNodeWithTag("language_option_ar").assertIsDisplayed().assertIsSelected()
        composeTestRule.onNodeWithTag("language_option_en").assertIsDisplayed()

        // Selecting English without tapping Save must NOT persist yet
        composeTestRule.onNodeWithTag("language_option_en").performClick()
        assertNull(saved)

        // Tapping Save commits English and dismisses
        composeTestRule.onNodeWithTag("language_sheet_save_button").performClick()
        assertEquals(AppLanguage.EN, saved)
        assertTrue(dismissed)
    }

    @Test
    fun appearanceCardExposesLightDarkAndLanguageControls() {
        var selectedTheme: ThemePreference? = null
        var languageSheetOpened = false

        composeTestRule.setContent {
            StudyCompanionTheme(darkTheme = true) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    SettingsAppearanceAndLanguageCard(
                        language = AppLanguage.EN,
                        isDarkTheme = true,
                        keepScreenOn = false,
                        onSelectTheme = { selectedTheme = it },
                        onOpenLanguageSheet = { languageSheetOpened = true },
                        onToggleKeepScreenOn = {}
                    )
                }
            }
        }

        composeTestRule.onNodeWithTag("settings_theme_dark_button").assertIsSelected()
        composeTestRule.onNodeWithTag("settings_theme_light_button").performClick()
        assertEquals(ThemePreference.LIGHT, selectedTheme)

        composeTestRule.onNodeWithTag("settings_theme_dark_button").performClick()
        assertEquals(ThemePreference.DARK, selectedTheme)

        composeTestRule.onNodeWithTag("settings_language_row").performClick()
        assertTrue(languageSheetOpened)
    }

    @Test
    fun penSettingsScreenShowsRealControlsAndOmitsAutoBindTestButton() {
        var updatedSettings: HandwritingToolSettings? = null

        composeTestRule.setContent {
            StudyCompanionTheme(darkTheme = false) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    PenSettingsScreen(
                        language = AppLanguage.EN,
                        settings = HandwritingToolSettings(palmRejectionStylusOnly = true),
                        onUpdateSettings = { updatedSettings = it },
                        onBack = {}
                    )
                }
            }
        }

        composeTestRule.onNodeWithTag("pen_settings_screen").assertIsDisplayed()
        composeTestRule.onNodeWithTag("pen_settings_summary_card").assertDoesNotExist()
        composeTestRule.onNodeWithTag("pen_sensitivity_slider").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("eraser_sensitivity_slider").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("palm_rejection_stylus_only_switch").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("pressure_eraser_enabled_switch").performScrollTo().assertIsDisplayed()

        // Automatic Huawei M-Pencil diagnostic / auto-bind test UI must NOT be present
        val autoBindNodes = composeTestRule.onAllNodesWithTag("stylus_auto_bind_button").fetchSemanticsNodes()
        assertTrue("Automatic M-Pencil test/bind button should be removed", autoBindNodes.isEmpty())

        // Toggling palm rejection updates settings callback
        composeTestRule.onNodeWithTag("palm_rejection_stylus_only_switch").performScrollTo().performClick()
        assertEquals(false, updatedSettings?.palmRejectionStylusOnly)
    }
}
