package com.example.core

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.ai.AiUsageEvent
import com.example.data.ai.AiUsageStats
import com.example.data.ai.GeminiModelOption
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map

private val Context.studyPrefsDataStore by preferencesDataStore(name = "study_companion_prefs")

enum class ThemePreference(val key: String) {
    LIGHT("light"),
    DARK("dark"),
    SYSTEM("system")
}

data class AccountIdentityPreferences(
    val lastAuthenticatedUid: String = "",
    val localDataOwnerUid: String = "",
    val explicitlySignedOut: Boolean = false,
    val lastAccountEmail: String = "",
    val lastAccountDisplayName: String = "",
    val lastAccountPhotoUrl: String = ""
)

data class RootShellPreferences(
    val language: AppLanguage = AppLanguage.AR,
    val theme: ThemePreference = ThemePreference.SYSTEM,
    val keepScreenOn: Boolean = false,
    val handwritingSettings: com.example.domain.pdf.HandwritingToolSettings =
        com.example.domain.pdf.HandwritingToolSettings(),
    val accountIdentity: AccountIdentityPreferences = AccountIdentityPreferences()
)

data class CloudBackupPreferences(
    val primaryProvider: String = "GOOGLE_DRIVE",
    val googleDriveConnected: Boolean = false,
    val googleDriveEmail: String = "",
    val googleDriveRootFolderId: String = "",
    val googleDriveBackupsFolderId: String = "",
    val googleDriveLatestFolderId: String = "",
    val googleDrivePreviousFolderId: String = "",
    val googleDriveDocumentsFolderId: String = "",
    val googleDriveAttachmentsFolderId: String = "",
    val googleDriveSmartboardFolderId: String = "",
    val googleDriveExportsFolderId: String = "",
    val googleDriveManifestFileId: String = "",
    val autoBackupEnabled: Boolean = true,
    val wifiOnly: Boolean = true,
    val frequencyKey: String = "ON_CHANGES", // ON_CHANGES, DAILY, WEEKLY, MANUAL_ONLY
    val lastBackupAtMillis: Long = 0L,
    val lastBackupSizeBytes: Long = 0L,
    val lastBackupDocumentCount: Int = 0,
    val lastBackupStatus: String = "IDLE",
    val lastBackupError: String = "",
    val lastBackupSnapshotId: String = "",
    val oneDriveConnected: Boolean = false,
    val oneDriveEmail: String = "",
    val oneDriveRootFolderId: String = "",
    val initialRestoreDoneForUid: String = "",
    val driveAutoConnectDisabledForUid: String = ""
)

data class AppPreferences(
    val language: AppLanguage = AppLanguage.AR,
    val theme: ThemePreference = ThemePreference.SYSTEM,
    val selectedModel: GeminiModelOption = GeminiModelOption.GEMINI_3_1_FLASH_LITE,
    val customGeminiApiKey: String = "",
    val personalKeyEnabled: Boolean = false,
    val keepScreenOn: Boolean = false,
    val handwritingSettings: com.example.domain.pdf.HandwritingToolSettings =
        com.example.domain.pdf.HandwritingToolSettings(),
    val globalAiMemory: com.example.domain.ai.GlobalAiMemoryConfig =
        com.example.domain.ai.GlobalAiMemoryConfig(),
    val customPenPresets: List<com.example.domain.pdf.CustomPenPreset> =
        com.example.domain.pdf.CustomPenPreset.defaultPresets(),
    val favoritePenColors: List<Long> = DEFAULT_FAVORITE_PEN_COLORS,
    val workspaceSplitDisplayMode: String = "SPLIT",
    val workspaceSplitRatio: Float = 0.64f,
    val hideRepeatedInformation: Boolean = false,
    val pdfPenFloatingCorner: com.example.domain.pdf.PdfFloatingCorner =
        com.example.domain.pdf.PdfFloatingCorner.BOTTOM_RIGHT,
    val pdfUndoRedoFloatingCorner: com.example.domain.pdf.PdfFloatingCorner =
        com.example.domain.pdf.PdfFloatingCorner.BOTTOM_LEFT,
    val accountIdentity: AccountIdentityPreferences = AccountIdentityPreferences(),
    val cloudBackup: CloudBackupPreferences = CloudBackupPreferences(),
    val notificationPrefs: com.example.domain.ecosystem.NotificationPreferences =
        com.example.domain.ecosystem.NotificationPreferences(),
    val readerPrefs: com.example.domain.ecosystem.ReaderPreferences =
        com.example.domain.ecosystem.ReaderPreferences(),
    val academicLanguageConfig: AcademicLanguageConfig = AcademicLanguageConfig(),
    val semesterFolders: String = "[]",
    val followSystemLanguage: Boolean = false
) {
    companion object {
        val DEFAULT_FAVORITE_PEN_COLORS: List<Long> = listOf(
            0xFF0F172AL,
            0xFF1E3A8AL,
            0xFFD32F2FL,
            0xFF00796BL,
            0xFF7C3AEDL,
            0xFFFACC15L
        )
    }
}

class PreferencesRepository(private val context: Context) {
    private object Keys {
        val SEMESTER_FOLDERS = stringPreferencesKey("semester_folders")
        val LANGUAGE = stringPreferencesKey("app_language")
        val THEME = stringPreferencesKey("theme_preference")
        val SELECTED_MODEL = stringPreferencesKey("selected_gemini_model")
        val KEEP_SCREEN_ON = booleanPreferencesKey("keep_screen_on")

        val PEN_SENSITIVITY = androidx.datastore.preferences.core.floatPreferencesKey("hw_pen_sensitivity")
        val ERASER_SENSITIVITY = androidx.datastore.preferences.core.floatPreferencesKey("hw_eraser_sensitivity")
        val STYLUS_DOUBLE_TAP = stringPreferencesKey("hw_stylus_double_tap")
        val STYLUS_LONG_PRESS = stringPreferencesKey("hw_stylus_long_press")
        val STYLUS_MAIN_BTN = stringPreferencesKey("hw_stylus_main_btn")
        val STYLUS_SECONDARY_BTN = stringPreferencesKey("hw_stylus_secondary_btn")
        val STYLUS_SWIPE = stringPreferencesKey("hw_stylus_swipe")
        val STYLUS_CANVAS_DOUBLE_TAP = booleanPreferencesKey("hw_stylus_canvas_double_tap")
        val PALM_REJECTION_STYLUS_ONLY = booleanPreferencesKey("hw_palm_rejection_stylus_only")
        val STYLUS_CUSTOM_DOUBLE_TAP_KEYCODE = intPreferencesKey("hw_stylus_custom_double_tap_keycode")
        val INK_SMOOTHING_LEVEL = stringPreferencesKey("hw_ink_smoothing_level")
        val PRESSURE_ERASER_ENABLED = booleanPreferencesKey("hw_pressure_eraser_opt_in_v2")
        val PRESSURE_ERASER_THRESHOLD = androidx.datastore.preferences.core.floatPreferencesKey("hw_pressure_eraser_threshold_v2")
        val PRESSURE_ERASER_RETURN_TO_PEN = booleanPreferencesKey("hw_pressure_eraser_return_to_pen")

        val WORKSPACE_SPLIT_MODE = stringPreferencesKey("workspace_split_display_mode")
        val WORKSPACE_SPLIT_RATIO = androidx.datastore.preferences.core.floatPreferencesKey("workspace_split_ratio")
        val HIDE_REPEATED_INFORMATION = booleanPreferencesKey("teaching_hide_repeated_information")

        val BEAUTIFY_ENABLED = booleanPreferencesKey("hw_beautify_enabled")
        val BEAUTIFY_FONT = stringPreferencesKey("hw_beautify_font")
        val BEAUTIFY_DYNAMIC_BOLD = booleanPreferencesKey("hw_beautify_dynamic_bold")
        val BEAUTIFY_LANGUAGE = stringPreferencesKey("hw_beautify_language")
        val BEAUTIFY_UNIFY_SIZE = booleanPreferencesKey("hw_beautify_unify_size")
        val BEAUTIFY_SNAPPING = androidx.datastore.preferences.core.floatPreferencesKey("hw_beautify_snapping")

        val GLOBAL_AI_INSTRUCTIONS = stringPreferencesKey("ai_global_instructions")
        val GLOBAL_AI_MEMORY_ENABLED = booleanPreferencesKey("ai_global_memory_enabled")
        val DOCUMENT_AI_MEMORY_ENABLED = booleanPreferencesKey("ai_document_memory_enabled")
        val SESSION_CONTEXT_ENABLED = booleanPreferencesKey("ai_session_context_enabled")
        val CUSTOM_NOTES_ENABLED = booleanPreferencesKey("ai_custom_notes_enabled")

        val CUSTOM_PEN_PRESETS_JSON = stringPreferencesKey("pdf_custom_pen_presets_json")
        val FAVORITE_PEN_COLORS_CSV = stringPreferencesKey("pdf_favorite_pen_colors_csv")
        val PDF_PEN_FLOATING_CORNER = stringPreferencesKey("pdf_pen_floating_corner")
        val PDF_UNDO_REDO_FLOATING_CORNER = stringPreferencesKey("pdf_undo_redo_floating_corner")

        val TOTAL_REQUESTS = longPreferencesKey("ai_total_requests")
        val TOTAL_PROMPT_TOKENS = longPreferencesKey("ai_total_prompt_tokens")
        val TOTAL_OUTPUT_TOKENS = longPreferencesKey("ai_total_output_tokens")
        val TOTAL_THOUGHTS_TOKENS = longPreferencesKey("ai_total_thoughts_tokens")
        val TOTAL_CACHED_TOKENS = longPreferencesKey("ai_total_cached_tokens")
        val TOTAL_TOKENS = longPreferencesKey("ai_total_tokens")
        val TOTAL_ESTIMATED_TOKENS = longPreferencesKey("ai_total_estimated_tokens")
        val TOTAL_ACTUAL_TOKENS = longPreferencesKey("ai_total_actual_tokens")
        val FAILED_REQUEST_COUNT = longPreferencesKey("ai_failed_request_count")
        val RETRY_COUNT = longPreferencesKey("ai_retry_count")
        val TRUNCATED_COUNT = longPreferencesKey("ai_truncated_count")
        val LAST_MODEL_ID = stringPreferencesKey("ai_last_model_id")
        val LAST_REQUESTED_MODEL_ID = stringPreferencesKey("ai_last_requested_model_id")
        val LAST_WAS_FALLBACK = booleanPreferencesKey("ai_last_was_fallback")
        val LAST_WAS_ROUTED = booleanPreferencesKey("ai_last_was_routed")
        val LAST_ROUTING_NOTE = stringPreferencesKey("ai_last_routing_note")
        val LAST_TASK_LABEL = stringPreferencesKey("ai_last_task_label")
        val LAST_PROMPT_TOKENS = intPreferencesKey("ai_last_prompt_tokens")
        val LAST_THOUGHTS_TOKENS = intPreferencesKey("ai_last_thoughts_tokens")
        val LAST_CACHED_TOKENS = intPreferencesKey("ai_last_cached_tokens")
        val LAST_OUTPUT_TOKENS = intPreferencesKey("ai_last_output_tokens")
        val LAST_TOTAL_TOKENS = intPreferencesKey("ai_last_total_tokens")
        val CACHE_HIT_COUNT = longPreferencesKey("ai_cache_hit_count")
        val UNAVAILABLE_METADATA_COUNT = longPreferencesKey("ai_unavailable_metadata_count")
        val LAST_HAS_ACTUAL_METADATA = booleanPreferencesKey("ai_last_has_actual_metadata")
        val LAST_USED_CACHE = booleanPreferencesKey("ai_last_used_cache")

        fun modelTokensKey(modelId: String) = longPreferencesKey("ai_tokens_${modelId.replace('.', '_').replace('-', '_')}")
        fun modelRequestsKey(modelId: String) = longPreferencesKey("ai_reqs_${modelId.replace('.', '_').replace('-', '_')}")
        val EXHAUSTED_MODELS_JSON = stringPreferencesKey("firebase_ai_exhausted_models_json")

        // Persistent Account Identity (Phase 2 — NEVER stores tokens or passwords)
        val LAST_AUTH_UID = stringPreferencesKey("auth_last_uid")
        val LOCAL_OWNER_UID = stringPreferencesKey("auth_local_owner_uid")
        val EXPLICITLY_SIGNED_OUT = booleanPreferencesKey("auth_explicitly_signed_out")
        val LAST_ACCOUNT_EMAIL = stringPreferencesKey("auth_last_email")
        val LAST_ACCOUNT_DISPLAY_NAME = stringPreferencesKey("auth_last_display_name")
        val LAST_ACCOUNT_PHOTO_URL = stringPreferencesKey("auth_last_photo_url")

        // Cloud Backup Metadata & Settings (Phase 3-8 — NEVER stores OAuth tokens)
        val BACKUP_PRIMARY_PROVIDER = stringPreferencesKey("backup_primary_provider")
        val BACKUP_GDRIVE_CONNECTED = booleanPreferencesKey("backup_gdrive_connected")
        val BACKUP_GDRIVE_EMAIL = stringPreferencesKey("backup_gdrive_email")
        val BACKUP_GDRIVE_ROOT_ID = stringPreferencesKey("backup_gdrive_root_id")
        val BACKUP_GDRIVE_BACKUPS_ID = stringPreferencesKey("backup_gdrive_backups_id")
        val BACKUP_GDRIVE_LATEST_ID = stringPreferencesKey("backup_gdrive_latest_id")
        val BACKUP_GDRIVE_PREVIOUS_ID = stringPreferencesKey("backup_gdrive_previous_id")
        val BACKUP_GDRIVE_DOCS_ID = stringPreferencesKey("backup_gdrive_docs_id")
        val BACKUP_GDRIVE_ATTACHMENTS_ID = stringPreferencesKey("backup_gdrive_attachments_id")
        val BACKUP_GDRIVE_SMARTBOARD_ID = stringPreferencesKey("backup_gdrive_smartboard_id")
        val BACKUP_GDRIVE_EXPORTS_ID = stringPreferencesKey("backup_gdrive_exports_id")
        val BACKUP_GDRIVE_MANIFEST_ID = stringPreferencesKey("backup_gdrive_manifest_id")
        val BACKUP_AUTO_ENABLED = booleanPreferencesKey("backup_auto_enabled")
        val BACKUP_WIFI_ONLY = booleanPreferencesKey("backup_wifi_only")
        val BACKUP_FREQUENCY = stringPreferencesKey("backup_frequency")
        val BACKUP_LAST_AT_MS = longPreferencesKey("backup_last_at_ms")
        val BACKUP_LAST_SIZE_BYTES = longPreferencesKey("backup_last_size_bytes")
        val BACKUP_LAST_DOC_COUNT = intPreferencesKey("backup_last_doc_count")
        val BACKUP_LAST_STATUS = stringPreferencesKey("backup_last_status")
        val BACKUP_LAST_ERROR = stringPreferencesKey("backup_last_error")
        val BACKUP_LAST_SNAPSHOT_ID = stringPreferencesKey("backup_last_snapshot_id")
        val BACKUP_ONEDRIVE_CONNECTED = booleanPreferencesKey("backup_onedrive_connected")
        val BACKUP_ONEDRIVE_EMAIL = stringPreferencesKey("backup_onedrive_email")
        val BACKUP_ONEDRIVE_ROOT_ID = stringPreferencesKey("backup_onedrive_root_id")
        val BACKUP_INITIAL_RESTORE_UID = stringPreferencesKey("backup_initial_restore_uid")
        val BACKUP_AUTO_CONNECT_DISABLED_UID = stringPreferencesKey("backup_auto_connect_disabled_uid")
        val DELETED_SUBJECT_IDS = stringSetPreferencesKey("sync_deleted_subject_ids")
        val DELETED_PDF_IDS = stringSetPreferencesKey("sync_deleted_pdf_ids")

        // Phase 8 — Smart Notifications & Reader Ecosystem Preferences
        val NOTIF_FLASHCARDS = booleanPreferencesKey("p8_notif_flashcards")
        val NOTIF_STUDY_SESSIONS = booleanPreferencesKey("p8_notif_study_sessions")
        val NOTIF_EXAMS = booleanPreferencesKey("p8_notif_exams")
        val NOTIF_AI_PROCESSING = booleanPreferencesKey("p8_notif_ai_processing")
        val NOTIF_PROFESSOR_PLAYBACK = booleanPreferencesKey("p8_notif_professor_playback")
        val NOTIF_DAILY_SUMMARY = booleanPreferencesKey("p8_notif_daily_summary")
        val NOTIF_MISSED_REVIEW = booleanPreferencesKey("p8_notif_missed_review")
        val NOTIF_QUIET_HOURS_ENABLED = booleanPreferencesKey("p8_notif_quiet_enabled")
        val NOTIF_QUIET_START_HOUR = intPreferencesKey("p8_notif_quiet_start_hour")
        val NOTIF_QUIET_END_HOUR = intPreferencesKey("p8_notif_quiet_end_hour")
        val NOTIF_FREQUENCY = stringPreferencesKey("p8_notif_frequency")
        val NOTIF_STUDY_HOUR = intPreferencesKey("p8_notif_study_hour")
        val NOTIF_STUDY_MINUTE = intPreferencesKey("p8_notif_study_minute")
        val NOTIF_SUMMARY_HOUR = intPreferencesKey("p8_notif_summary_hour")
        val NOTIF_SUMMARY_MINUTE = intPreferencesKey("p8_notif_summary_minute")
        val NOTIF_EXAM_REMINDERS_JSON = stringPreferencesKey("p8_notif_exam_reminders_json")

        val READER_DEFAULT_PDF_BEHAVIOR = stringPreferencesKey("p8_reader_default_pdf_behavior")
        val READER_PDF_MODE = stringPreferencesKey("p8_reader_pdf_mode")
        val READER_PDF_ZOOM_PRESET = stringPreferencesKey("p8_reader_pdf_zoom_preset")
        val READER_PDF_NIGHT_MODE = booleanPreferencesKey("p8_reader_pdf_night_mode")
        val READER_PDF_LANDSCAPE = booleanPreferencesKey("p8_reader_pdf_landscape")
        val READER_DOCX_PAPER_THEME = stringPreferencesKey("p8_reader_docx_paper_theme")
        val READER_DOCX_PAGINATED = booleanPreferencesKey("p8_reader_docx_paginated")
        val READER_PPTX_NOTES = booleanPreferencesKey("p8_reader_pptx_notes")
        val READER_PROFESSOR_BG_PLAYBACK = booleanPreferencesKey("p8_reader_professor_bg_playback")

        val LEARNING_LANGUAGE = stringPreferencesKey("academic_learning_language")
        val EXAM_LANGUAGE = stringPreferencesKey("academic_exam_language")
        val EXAM_EXPLANATION_LANGUAGE = stringPreferencesKey("academic_exam_explanation_language")
        val BILINGUAL_PAIR = stringPreferencesKey("academic_bilingual_pair")
    }

    /**
     * Lightweight DataStore slice for [com.example.StudyCompanionRoot].
     * Emits ONLY when theme, language, keepScreenOn, handwriting shortcuts, or account identity change —
     * avoiding API key decryption and preventing full-app root recompositions on AI token/layout writes.
     */
    val rootShellPrefsFlow: Flow<RootShellPreferences> = context.studyPrefsDataStore.data.map { prefs ->
        val lang = AppLanguage.entries.firstOrNull { it.code == prefs[Keys.LANGUAGE] }
            ?: AppLanguage.AR
        val theme = ThemePreference.entries.firstOrNull { it.key == prefs[Keys.THEME] }
            ?: ThemePreference.SYSTEM
        val keepOn = prefs[Keys.KEEP_SCREEN_ON] ?: false
        val hwSettings = com.example.domain.pdf.HandwritingToolSettings(
            penSensitivity = (prefs[Keys.PEN_SENSITIVITY] ?: 1.0f).coerceIn(
                com.example.domain.pdf.HandwritingToolSettings.MIN_PEN_SENSITIVITY,
                com.example.domain.pdf.HandwritingToolSettings.MAX_PEN_SENSITIVITY
            ),
            eraserSensitivity = (prefs[Keys.ERASER_SENSITIVITY] ?: 1.0f).coerceIn(
                com.example.domain.pdf.HandwritingToolSettings.MIN_ERASER_SENSITIVITY,
                com.example.domain.pdf.HandwritingToolSettings.MAX_ERASER_SENSITIVITY
            ),
            stylusDoubleTapAction = com.example.domain.pdf.StylusShortcutAction.fromKey(
                prefs[Keys.STYLUS_DOUBLE_TAP],
                com.example.domain.pdf.StylusShortcutAction.TOGGLE_ERASER
            ),
            stylusButtonLongPressAction = com.example.domain.pdf.StylusShortcutAction.fromKey(
                prefs[Keys.STYLUS_LONG_PRESS],
                com.example.domain.pdf.StylusShortcutAction.NONE
            ),
            stylusMainButtonAction = com.example.domain.pdf.StylusShortcutAction.fromKey(
                prefs[Keys.STYLUS_MAIN_BTN],
                com.example.domain.pdf.StylusShortcutAction.TOGGLE_ERASER
            ),
            stylusSecondaryButtonAction = com.example.domain.pdf.StylusShortcutAction.fromKey(
                prefs[Keys.STYLUS_SECONDARY_BTN],
                com.example.domain.pdf.StylusShortcutAction.NONE
            ),
            stylusSwipeAction = com.example.domain.pdf.StylusShortcutAction.fromKey(
                prefs[Keys.STYLUS_SWIPE],
                com.example.domain.pdf.StylusShortcutAction.NONE
            ),
            enableCanvasStylusDoubleTap = prefs[Keys.STYLUS_CANVAS_DOUBLE_TAP] ?: false,
            palmRejectionStylusOnly = prefs[Keys.PALM_REJECTION_STYLUS_ONLY] ?: false,
            customDoubleTapKeyCode = prefs[Keys.STYLUS_CUSTOM_DOUBLE_TAP_KEYCODE] ?: 0,
            smoothingLevel = com.example.domain.pdf.InkSmoothingLevel.fromKey(prefs[Keys.INK_SMOOTHING_LEVEL]),
            beautification = com.example.domain.pdf.HandwritingBeautificationSettings(
                enabled = prefs[Keys.BEAUTIFY_ENABLED] ?: false,
                writingFont = com.example.domain.pdf.HandwritingStylePreset.fromKey(prefs[Keys.BEAUTIFY_FONT]),
                dynamicBold = prefs[Keys.BEAUTIFY_DYNAMIC_BOLD] ?: false,
                writingLanguage = com.example.domain.pdf.HandwritingLanguageMode.fromKey(prefs[Keys.BEAUTIFY_LANGUAGE]),
                unifySizeAndSpacing = prefs[Keys.BEAUTIFY_UNIFY_SIZE] ?: false,
                snappingIntensity = (prefs[Keys.BEAUTIFY_SNAPPING]
                    ?: com.example.domain.pdf.HandwritingBeautificationSettings.SNAP_STANDARD).coerceIn(
                    com.example.domain.pdf.HandwritingBeautificationSettings.MIN_SNAPPING,
                    com.example.domain.pdf.HandwritingBeautificationSettings.MAX_SNAPPING
                )
            ),
            pressureEraserEnabled = prefs[Keys.PRESSURE_ERASER_ENABLED] ?: false,
            pressureEraserThreshold = (prefs[Keys.PRESSURE_ERASER_THRESHOLD]
                ?: com.example.domain.pdf.HandwritingToolSettings.DEFAULT_PRESSURE_ERASER_THRESHOLD).coerceIn(
                com.example.domain.pdf.HandwritingToolSettings.MIN_PRESSURE_ERASER_THRESHOLD,
                com.example.domain.pdf.HandwritingToolSettings.MAX_PRESSURE_ERASER_THRESHOLD
            ),
            pressureEraserReturnToPen = prefs[Keys.PRESSURE_ERASER_RETURN_TO_PEN] ?: true
        )
        val identityPrefs = AccountIdentityPreferences(
            lastAuthenticatedUid = prefs[Keys.LAST_AUTH_UID].orEmpty(),
            localDataOwnerUid = prefs[Keys.LOCAL_OWNER_UID].orEmpty(),
            explicitlySignedOut = prefs[Keys.EXPLICITLY_SIGNED_OUT] ?: false,
            lastAccountEmail = prefs[Keys.LAST_ACCOUNT_EMAIL].orEmpty(),
            lastAccountDisplayName = prefs[Keys.LAST_ACCOUNT_DISPLAY_NAME].orEmpty(),
            lastAccountPhotoUrl = prefs[Keys.LAST_ACCOUNT_PHOTO_URL].orEmpty()
        )
        RootShellPreferences(
            language = lang.resolved(),
            theme = theme,
            keepScreenOn = keepOn,
            handwritingSettings = hwSettings,
            accountIdentity = identityPrefs
        )
    }.distinctUntilChanged().flowOn(Dispatchers.IO)

    val preferencesFlow: Flow<AppPreferences> = context.studyPrefsDataStore.data.map { prefs ->
        val lang = AppLanguage.entries.firstOrNull { it.code == prefs[Keys.LANGUAGE] }
            ?: AppLanguage.AR
        val theme = ThemePreference.entries.firstOrNull { it.key == prefs[Keys.THEME] }
            ?: ThemePreference.SYSTEM
        val model = GeminiModelOption.fromModelId(prefs[Keys.SELECTED_MODEL])
        val keepOn = prefs[Keys.KEEP_SCREEN_ON] ?: false
        val hwSettings = com.example.domain.pdf.HandwritingToolSettings(
            penSensitivity = (prefs[Keys.PEN_SENSITIVITY] ?: 1.0f).coerceIn(
                com.example.domain.pdf.HandwritingToolSettings.MIN_PEN_SENSITIVITY,
                com.example.domain.pdf.HandwritingToolSettings.MAX_PEN_SENSITIVITY
            ),
            eraserSensitivity = (prefs[Keys.ERASER_SENSITIVITY] ?: 1.0f).coerceIn(
                com.example.domain.pdf.HandwritingToolSettings.MIN_ERASER_SENSITIVITY,
                com.example.domain.pdf.HandwritingToolSettings.MAX_ERASER_SENSITIVITY
            ),
            stylusDoubleTapAction = com.example.domain.pdf.StylusShortcutAction.fromKey(
                prefs[Keys.STYLUS_DOUBLE_TAP],
                com.example.domain.pdf.StylusShortcutAction.TOGGLE_ERASER
            ),
            stylusButtonLongPressAction = com.example.domain.pdf.StylusShortcutAction.fromKey(
                prefs[Keys.STYLUS_LONG_PRESS],
                com.example.domain.pdf.StylusShortcutAction.NONE
            ),
            stylusMainButtonAction = com.example.domain.pdf.StylusShortcutAction.fromKey(
                prefs[Keys.STYLUS_MAIN_BTN],
                com.example.domain.pdf.StylusShortcutAction.TOGGLE_ERASER
            ),
            stylusSecondaryButtonAction = com.example.domain.pdf.StylusShortcutAction.fromKey(
                prefs[Keys.STYLUS_SECONDARY_BTN],
                com.example.domain.pdf.StylusShortcutAction.NONE
            ),
            stylusSwipeAction = com.example.domain.pdf.StylusShortcutAction.fromKey(
                prefs[Keys.STYLUS_SWIPE],
                com.example.domain.pdf.StylusShortcutAction.NONE
            ),
            enableCanvasStylusDoubleTap = prefs[Keys.STYLUS_CANVAS_DOUBLE_TAP] ?: false,
            palmRejectionStylusOnly = prefs[Keys.PALM_REJECTION_STYLUS_ONLY] ?: false,
            customDoubleTapKeyCode = prefs[Keys.STYLUS_CUSTOM_DOUBLE_TAP_KEYCODE] ?: 0,
            smoothingLevel = com.example.domain.pdf.InkSmoothingLevel.fromKey(prefs[Keys.INK_SMOOTHING_LEVEL]),
            beautification = com.example.domain.pdf.HandwritingBeautificationSettings(
                enabled = prefs[Keys.BEAUTIFY_ENABLED] ?: false,
                writingFont = com.example.domain.pdf.HandwritingStylePreset.fromKey(prefs[Keys.BEAUTIFY_FONT]),
                dynamicBold = prefs[Keys.BEAUTIFY_DYNAMIC_BOLD] ?: false,
                writingLanguage = com.example.domain.pdf.HandwritingLanguageMode.fromKey(prefs[Keys.BEAUTIFY_LANGUAGE]),
                unifySizeAndSpacing = prefs[Keys.BEAUTIFY_UNIFY_SIZE] ?: false,
                snappingIntensity = (prefs[Keys.BEAUTIFY_SNAPPING]
                    ?: com.example.domain.pdf.HandwritingBeautificationSettings.SNAP_STANDARD).coerceIn(
                    com.example.domain.pdf.HandwritingBeautificationSettings.MIN_SNAPPING,
                    com.example.domain.pdf.HandwritingBeautificationSettings.MAX_SNAPPING
                )
            ),
            pressureEraserEnabled = prefs[Keys.PRESSURE_ERASER_ENABLED] ?: false,
            pressureEraserThreshold = (prefs[Keys.PRESSURE_ERASER_THRESHOLD]
                ?: com.example.domain.pdf.HandwritingToolSettings.DEFAULT_PRESSURE_ERASER_THRESHOLD).coerceIn(
                com.example.domain.pdf.HandwritingToolSettings.MIN_PRESSURE_ERASER_THRESHOLD,
                com.example.domain.pdf.HandwritingToolSettings.MAX_PRESSURE_ERASER_THRESHOLD
            ),
            pressureEraserReturnToPen = prefs[Keys.PRESSURE_ERASER_RETURN_TO_PEN] ?: true
        )
        val globalMem = com.example.domain.ai.GlobalAiMemoryConfig(
            globalInstructions = prefs[Keys.GLOBAL_AI_INSTRUCTIONS].orEmpty(),
            globalMemoryEnabled = prefs[Keys.GLOBAL_AI_MEMORY_ENABLED] ?: true,
            documentMemoryEnabled = prefs[Keys.DOCUMENT_AI_MEMORY_ENABLED] ?: true,
            sessionContextEnabled = prefs[Keys.SESSION_CONTEXT_ENABLED] ?: true,
            customNotesEnabled = prefs[Keys.CUSTOM_NOTES_ENABLED] ?: true
        )
        val penPresets = com.example.domain.pdf.CustomPenPreset.decodeList(
            prefs[Keys.CUSTOM_PEN_PRESETS_JSON].orEmpty()
        )
        val favColorsRaw = prefs[Keys.FAVORITE_PEN_COLORS_CSV].orEmpty()
        val favColors = if (favColorsRaw.isBlank()) {
            AppPreferences.DEFAULT_FAVORITE_PEN_COLORS
        } else {
            favColorsRaw.split(",").mapNotNull { it.trim().toLongOrNull() }
                .ifEmpty { AppPreferences.DEFAULT_FAVORITE_PEN_COLORS }
        }
        val identityPrefs = AccountIdentityPreferences(
            lastAuthenticatedUid = prefs[Keys.LAST_AUTH_UID].orEmpty(),
            localDataOwnerUid = prefs[Keys.LOCAL_OWNER_UID].orEmpty(),
            explicitlySignedOut = prefs[Keys.EXPLICITLY_SIGNED_OUT] ?: false,
            lastAccountEmail = prefs[Keys.LAST_ACCOUNT_EMAIL].orEmpty(),
            lastAccountDisplayName = prefs[Keys.LAST_ACCOUNT_DISPLAY_NAME].orEmpty(),
            lastAccountPhotoUrl = prefs[Keys.LAST_ACCOUNT_PHOTO_URL].orEmpty()
        )
        val cloudBackupPrefs = CloudBackupPreferences(
            primaryProvider = prefs[Keys.BACKUP_PRIMARY_PROVIDER] ?: "GOOGLE_DRIVE",
            googleDriveConnected = prefs[Keys.BACKUP_GDRIVE_CONNECTED] ?: false,
            googleDriveEmail = prefs[Keys.BACKUP_GDRIVE_EMAIL].orEmpty(),
            googleDriveRootFolderId = prefs[Keys.BACKUP_GDRIVE_ROOT_ID].orEmpty(),
            googleDriveBackupsFolderId = prefs[Keys.BACKUP_GDRIVE_BACKUPS_ID].orEmpty(),
            googleDriveLatestFolderId = prefs[Keys.BACKUP_GDRIVE_LATEST_ID].orEmpty(),
            googleDrivePreviousFolderId = prefs[Keys.BACKUP_GDRIVE_PREVIOUS_ID].orEmpty(),
            googleDriveDocumentsFolderId = prefs[Keys.BACKUP_GDRIVE_DOCS_ID].orEmpty(),
            googleDriveAttachmentsFolderId = prefs[Keys.BACKUP_GDRIVE_ATTACHMENTS_ID].orEmpty(),
            googleDriveSmartboardFolderId = prefs[Keys.BACKUP_GDRIVE_SMARTBOARD_ID].orEmpty(),
            googleDriveExportsFolderId = prefs[Keys.BACKUP_GDRIVE_EXPORTS_ID].orEmpty(),
            googleDriveManifestFileId = prefs[Keys.BACKUP_GDRIVE_MANIFEST_ID].orEmpty(),
            autoBackupEnabled = prefs[Keys.BACKUP_AUTO_ENABLED] ?: true,
            wifiOnly = prefs[Keys.BACKUP_WIFI_ONLY] ?: true,
            frequencyKey = prefs[Keys.BACKUP_FREQUENCY] ?: "ON_CHANGES",
            lastBackupAtMillis = prefs[Keys.BACKUP_LAST_AT_MS] ?: 0L,
            lastBackupSizeBytes = prefs[Keys.BACKUP_LAST_SIZE_BYTES] ?: 0L,
            lastBackupDocumentCount = prefs[Keys.BACKUP_LAST_DOC_COUNT] ?: 0,
            lastBackupStatus = prefs[Keys.BACKUP_LAST_STATUS] ?: "IDLE",
            lastBackupError = prefs[Keys.BACKUP_LAST_ERROR].orEmpty(),
            lastBackupSnapshotId = prefs[Keys.BACKUP_LAST_SNAPSHOT_ID].orEmpty(),
            oneDriveConnected = prefs[Keys.BACKUP_ONEDRIVE_CONNECTED] ?: false,
            oneDriveEmail = prefs[Keys.BACKUP_ONEDRIVE_EMAIL].orEmpty(),
            oneDriveRootFolderId = prefs[Keys.BACKUP_ONEDRIVE_ROOT_ID].orEmpty(),
            initialRestoreDoneForUid = prefs[Keys.BACKUP_INITIAL_RESTORE_UID].orEmpty(),
            driveAutoConnectDisabledForUid = prefs[Keys.BACKUP_AUTO_CONNECT_DISABLED_UID].orEmpty()
        )
        AppPreferences(
            language = lang.resolved(),
            followSystemLanguage = lang == AppLanguage.SYSTEM,
            theme = theme,
            selectedModel = model,
            keepScreenOn = keepOn,
            handwritingSettings = hwSettings,
            globalAiMemory = globalMem,
            semesterFolders = prefs[Keys.SEMESTER_FOLDERS] ?: "[]",
            customPenPresets = penPresets,
            favoritePenColors = favColors,
            workspaceSplitDisplayMode = prefs[Keys.WORKSPACE_SPLIT_MODE] ?: "SPLIT",
            workspaceSplitRatio = (prefs[Keys.WORKSPACE_SPLIT_RATIO] ?: 0.64f).coerceIn(0.25f, 0.75f),
            hideRepeatedInformation = prefs[Keys.HIDE_REPEATED_INFORMATION] ?: false,
            pdfPenFloatingCorner = com.example.domain.pdf.PdfFloatingCorner.entries
                .firstOrNull { it.name == prefs[Keys.PDF_PEN_FLOATING_CORNER] }
                ?: com.example.domain.pdf.PdfFloatingCorner.BOTTOM_RIGHT,
            pdfUndoRedoFloatingCorner = com.example.domain.pdf.PdfFloatingCorner.entries
                .firstOrNull { it.name == prefs[Keys.PDF_UNDO_REDO_FLOATING_CORNER] }
                ?: com.example.domain.pdf.PdfFloatingCorner.BOTTOM_LEFT,
            accountIdentity = identityPrefs,
            personalKeyEnabled = !prefs[manualKeySlot(identityPrefs.lastAuthenticatedUid.ifBlank { "local_guest" })].isNullOrBlank(),
            cloudBackup = cloudBackupPrefs,
            notificationPrefs = com.example.domain.ecosystem.NotificationPreferences(
                flashcardRemindersEnabled = prefs[Keys.NOTIF_FLASHCARDS] ?: true,
                studySessionRemindersEnabled = prefs[Keys.NOTIF_STUDY_SESSIONS] ?: true,
                examRemindersEnabled = prefs[Keys.NOTIF_EXAMS] ?: true,
                aiProcessingNotificationsEnabled = prefs[Keys.NOTIF_AI_PROCESSING] ?: true,
                professorPlaybackNotificationsEnabled = prefs[Keys.NOTIF_PROFESSOR_PLAYBACK] ?: true,
                dailySummaryEnabled = prefs[Keys.NOTIF_DAILY_SUMMARY] ?: true,
                missedReviewReminderEnabled = prefs[Keys.NOTIF_MISSED_REVIEW] ?: false,
                quietHoursEnabled = prefs[Keys.NOTIF_QUIET_HOURS_ENABLED] ?: true,
                quietHoursStartHour = (prefs[Keys.NOTIF_QUIET_START_HOUR] ?: 22).coerceIn(0, 23),
                quietHoursEndHour = (prefs[Keys.NOTIF_QUIET_END_HOUR] ?: 7).coerceIn(0, 23),
                reminderFrequency = com.example.domain.ecosystem.ReminderFrequency.fromKey(prefs[Keys.NOTIF_FREQUENCY]),
                studyReminderHour = (prefs[Keys.NOTIF_STUDY_HOUR] ?: 19).coerceIn(0, 23),
                studyReminderMinute = (prefs[Keys.NOTIF_STUDY_MINUTE] ?: 0).coerceIn(0, 59),
                dailySummaryHour = (prefs[Keys.NOTIF_SUMMARY_HOUR] ?: 21).coerceIn(0, 23),
                dailySummaryMinute = (prefs[Keys.NOTIF_SUMMARY_MINUTE] ?: 0).coerceIn(0, 59),
                examReminders = com.example.domain.ecosystem.ExamReminderItem.decodeList(
                    prefs[Keys.NOTIF_EXAM_REMINDERS_JSON].orEmpty()
                )
            ),
            readerPrefs = com.example.domain.ecosystem.ReaderPreferences(
                defaultPdfOpenBehavior = com.example.domain.ecosystem.DefaultPdfOpenBehavior.fromKey(
                    prefs[Keys.READER_DEFAULT_PDF_BEHAVIOR]
                ),
                pdfReadingMode = com.example.domain.ecosystem.PdfReadingMode.fromKey(prefs[Keys.READER_PDF_MODE]),
                pdfZoomPreset = com.example.domain.ecosystem.PdfZoomPreset.fromKey(prefs[Keys.READER_PDF_ZOOM_PRESET]),
                pdfNightMode = prefs[Keys.READER_PDF_NIGHT_MODE] ?: false,
                pdfLandscapeReading = prefs[Keys.READER_PDF_LANDSCAPE] ?: false,
                docxPaperTheme = com.example.domain.ecosystem.DocxPaperTheme.fromKey(prefs[Keys.READER_DOCX_PAPER_THEME]),
                docxPaginatedMode = prefs[Keys.READER_DOCX_PAGINATED] ?: true,
                pptxShowSpeakerNotes = prefs[Keys.READER_PPTX_NOTES] ?: false,
                professorBackgroundPlaybackEnabled = prefs[Keys.READER_PROFESSOR_BG_PLAYBACK] ?: true
            ),
            academicLanguageConfig = readAcademicLanguages(prefs)
        )
    }.distinctUntilChanged().flowOn(Dispatchers.IO)

    val usageStatsFlow: Flow<AiUsageStats> = context.studyPrefsDataStore.data.map { prefs ->
        val perModelTokens = buildMap {
            GeminiModelOption.entries.forEach { option ->
                put(option.modelId, prefs[Keys.modelTokensKey(option.modelId)] ?: 0L)
            }
        }
        val perModelRequests = buildMap {
            GeminiModelOption.entries.forEach { option ->
                put(option.modelId, prefs[Keys.modelRequestsKey(option.modelId)] ?: 0L)
            }
        }
        AiUsageStats(
            totalRequests = prefs[Keys.TOTAL_REQUESTS] ?: 0L,
            totalPromptTokens = prefs[Keys.TOTAL_PROMPT_TOKENS] ?: 0L,
            totalOutputTokens = prefs[Keys.TOTAL_OUTPUT_TOKENS] ?: 0L,
            totalThoughtsTokens = prefs[Keys.TOTAL_THOUGHTS_TOKENS] ?: 0L,
            totalCachedTokens = prefs[Keys.TOTAL_CACHED_TOKENS] ?: 0L,
            totalTokens = prefs[Keys.TOTAL_TOKENS] ?: 0L,
            totalEstimatedTokens = prefs[Keys.TOTAL_ESTIMATED_TOKENS] ?: 0L,
            totalActualTokens = prefs[Keys.TOTAL_ACTUAL_TOKENS] ?: 0L,
            failedRequestCount = prefs[Keys.FAILED_REQUEST_COUNT] ?: 0L,
            retryCount = prefs[Keys.RETRY_COUNT] ?: 0L,
            truncatedCount = prefs[Keys.TRUNCATED_COUNT] ?: 0L,
            cacheHitCount = prefs[Keys.CACHE_HIT_COUNT] ?: 0L,
            unavailableMetadataCount = prefs[Keys.UNAVAILABLE_METADATA_COUNT] ?: 0L,
            lastHasActualUsageMetadata = prefs[Keys.LAST_HAS_ACTUAL_METADATA] ?: true,
            lastUsedCache = prefs[Keys.LAST_USED_CACHE] ?: false,
            lastModelId = prefs[Keys.LAST_MODEL_ID].orEmpty(),
            lastRequestedModelId = prefs[Keys.LAST_REQUESTED_MODEL_ID].orEmpty(),
            lastWasFallback = prefs[Keys.LAST_WAS_FALLBACK] ?: false,
            lastWasRouted = prefs[Keys.LAST_WAS_ROUTED] ?: false,
            lastRoutingNote = prefs[Keys.LAST_ROUTING_NOTE].orEmpty(),
            lastTaskLabel = prefs[Keys.LAST_TASK_LABEL].orEmpty(),
            lastPromptTokens = prefs[Keys.LAST_PROMPT_TOKENS] ?: 0,
            lastOutputTokens = prefs[Keys.LAST_OUTPUT_TOKENS] ?: 0,
            lastThoughtsTokens = prefs[Keys.LAST_THOUGHTS_TOKENS] ?: 0,
            lastCachedTokens = prefs[Keys.LAST_CACHED_TOKENS] ?: 0,
            lastTotalTokens = prefs[Keys.LAST_TOTAL_TOKENS] ?: 0,
            perModelTokens = perModelTokens,
            perModelRequests = perModelRequests
        )
    }.distinctUntilChanged().flowOn(Dispatchers.IO)

    suspend fun followsSystemLanguage(): Boolean =
        context.studyPrefsDataStore.data.first()[Keys.LANGUAGE] == AppLanguage.SYSTEM.code

    suspend fun setLanguage(language: AppLanguage) {
        context.studyPrefsDataStore.edit { it[Keys.LANGUAGE] = language.code }
    }

    suspend fun setAcademicLanguageConfig(config: AcademicLanguageConfig) {
        context.studyPrefsDataStore.edit { prefs ->
            prefs[Keys.LEARNING_LANGUAGE] = config.learningLanguage.code
            prefs[Keys.EXAM_LANGUAGE] = config.examLanguage.code
            prefs[Keys.EXAM_EXPLANATION_LANGUAGE] = config.examExplanationLanguage.code
            prefs[Keys.BILINGUAL_PAIR] = config.bilingualPair.code
        }
        AcademicLanguageRuntime.update(config)
    }

    suspend fun getAcademicLanguageConfigNow(): AcademicLanguageConfig =
        readAcademicLanguages(context.studyPrefsDataStore.data.first())

    private fun readAcademicLanguages(prefs: androidx.datastore.preferences.core.Preferences): AcademicLanguageConfig {
        return AcademicLanguageConfig(
            learningLanguage = LearningLanguage.fromCode(prefs[Keys.LEARNING_LANGUAGE]),
            examLanguage = ExamLanguage.fromCode(prefs[Keys.EXAM_LANGUAGE]),
            examExplanationLanguage = ExamExplanationLanguage.fromCode(prefs[Keys.EXAM_EXPLANATION_LANGUAGE]),
            bilingualPair = BilingualLanguagePair.fromCode(prefs[Keys.BILINGUAL_PAIR])
        ).also { AcademicLanguageRuntime.update(it) }
    }

    suspend fun setTheme(theme: ThemePreference) {
        context.studyPrefsDataStore.edit { it[Keys.THEME] = theme.key }
    }

    suspend fun setSelectedModel(model: GeminiModelOption) {
        context.studyPrefsDataStore.edit { it[Keys.SELECTED_MODEL] = model.modelId }
    }

    suspend fun setKeepScreenOn(enabled: Boolean) {
        context.studyPrefsDataStore.edit { it[Keys.KEEP_SCREEN_ON] = enabled }
    }

    suspend fun setHandwritingSettings(settings: com.example.domain.pdf.HandwritingToolSettings) {
        context.studyPrefsDataStore.edit { prefs ->
            prefs[Keys.PEN_SENSITIVITY] = settings.penSensitivity.coerceIn(
                com.example.domain.pdf.HandwritingToolSettings.MIN_PEN_SENSITIVITY,
                com.example.domain.pdf.HandwritingToolSettings.MAX_PEN_SENSITIVITY
            )
            prefs[Keys.ERASER_SENSITIVITY] = settings.eraserSensitivity.coerceIn(
                com.example.domain.pdf.HandwritingToolSettings.MIN_ERASER_SENSITIVITY,
                com.example.domain.pdf.HandwritingToolSettings.MAX_ERASER_SENSITIVITY
            )
            prefs[Keys.STYLUS_DOUBLE_TAP] = settings.stylusDoubleTapAction.name
            prefs[Keys.STYLUS_LONG_PRESS] = settings.stylusButtonLongPressAction.name
            prefs[Keys.STYLUS_MAIN_BTN] = settings.stylusMainButtonAction.name
            prefs[Keys.STYLUS_SECONDARY_BTN] = settings.stylusSecondaryButtonAction.name
            prefs[Keys.STYLUS_SWIPE] = settings.stylusSwipeAction.name
            prefs[Keys.STYLUS_CANVAS_DOUBLE_TAP] = settings.enableCanvasStylusDoubleTap
            prefs[Keys.PALM_REJECTION_STYLUS_ONLY] = settings.palmRejectionStylusOnly
            prefs[Keys.STYLUS_CUSTOM_DOUBLE_TAP_KEYCODE] = settings.customDoubleTapKeyCode
            prefs[Keys.INK_SMOOTHING_LEVEL] = settings.smoothingLevel.name
            prefs[Keys.BEAUTIFY_ENABLED] = settings.beautification.enabled
            prefs[Keys.BEAUTIFY_FONT] = settings.beautification.writingFont.name
            prefs[Keys.BEAUTIFY_DYNAMIC_BOLD] = settings.beautification.dynamicBold
            prefs[Keys.BEAUTIFY_LANGUAGE] = settings.beautification.writingLanguage.name
            prefs[Keys.BEAUTIFY_UNIFY_SIZE] = settings.beautification.unifySizeAndSpacing
            prefs[Keys.BEAUTIFY_SNAPPING] = settings.beautification.clampedIntensity
            prefs[Keys.PRESSURE_ERASER_ENABLED] = settings.pressureEraserEnabled
            prefs[Keys.PRESSURE_ERASER_THRESHOLD] = settings.clampedPressureEraserThreshold
            prefs[Keys.PRESSURE_ERASER_RETURN_TO_PEN] = settings.pressureEraserReturnToPen
        }
    }

    suspend fun setWorkspaceSplitLayout(mode: String, ratio: Float) {
        context.studyPrefsDataStore.edit { prefs ->
            prefs[Keys.WORKSPACE_SPLIT_MODE] = mode
            prefs[Keys.WORKSPACE_SPLIT_RATIO] = ratio.coerceIn(0.25f, 0.75f)
        }
    }

    suspend fun setHideRepeatedInformation(hide: Boolean) {
        context.studyPrefsDataStore.edit { prefs ->
            prefs[Keys.HIDE_REPEATED_INFORMATION] = hide
        }
    }

    suspend fun setSemesterFolders(value: String) {
        context.studyPrefsDataStore.edit { it[Keys.SEMESTER_FOLDERS] = value }
    }

    suspend fun setGlobalAiMemory(config: com.example.domain.ai.GlobalAiMemoryConfig) {
        context.studyPrefsDataStore.edit { prefs ->
            prefs[Keys.GLOBAL_AI_INSTRUCTIONS] = config.globalInstructions.trim().take(4000)
            prefs[Keys.GLOBAL_AI_MEMORY_ENABLED] = config.globalMemoryEnabled
            prefs[Keys.DOCUMENT_AI_MEMORY_ENABLED] = config.documentMemoryEnabled
            prefs[Keys.SESSION_CONTEXT_ENABLED] = config.sessionContextEnabled
            prefs[Keys.CUSTOM_NOTES_ENABLED] = config.customNotesEnabled
        }
    }

    suspend fun setCustomPenPresets(presets: List<com.example.domain.pdf.CustomPenPreset>) {
        val safe = presets.take(12)
        context.studyPrefsDataStore.edit { prefs ->
            prefs[Keys.CUSTOM_PEN_PRESETS_JSON] = com.example.domain.pdf.CustomPenPreset.encodeList(safe)
        }
    }

    suspend fun setFavoritePenColors(colors: List<Long>) {
        val safe = colors.distinct().take(12)
        context.studyPrefsDataStore.edit { prefs ->
            prefs[Keys.FAVORITE_PEN_COLORS_CSV] = safe.joinToString(",")
        }
    }

    suspend fun setPdfPenFloatingCorner(corner: com.example.domain.pdf.PdfFloatingCorner) {
        context.studyPrefsDataStore.edit { prefs ->
            prefs[Keys.PDF_PEN_FLOATING_CORNER] = corner.name
        }
    }

    suspend fun setPdfUndoRedoFloatingCorner(corner: com.example.domain.pdf.PdfFloatingCorner) {
        context.studyPrefsDataStore.edit { prefs ->
            prefs[Keys.PDF_UNDO_REDO_FLOATING_CORNER] = corner.name
        }
    }

    // Deliberately separate from the retired device-wide preference. Never expose the
    // credential in UI state, backups or logs. Only opt in for the current signed-in account.
    fun manualOwner(): String {
        if (com.google.firebase.FirebaseApp.getApps(context).isEmpty()) return "local_guest"
        return com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid ?: "local_guest"
    }

    private fun manualKeySlot(owner: String) = stringPreferencesKey("manual_gemini_v2_" + owner)

    suspend fun hasManualKey(): Boolean {
        val owner = manualOwner()
        return !context.studyPrefsDataStore.data.first()[manualKeySlot(owner)].isNullOrBlank()
    }

    suspend fun manualKey(expectedOwner: String? = null): String {
        val owner = manualOwner()
        check(expectedOwner == null || owner == expectedOwner) { "Session changed" }
        val encrypted = context.studyPrefsDataStore.data.first()[manualKeySlot(owner)] ?: return ""
        check(SecureLocalKeyCipher.isEncrypted(encrypted)) { "Invalid API key storage" }
        val value = SecureLocalKeyCipher.decryptOrPlaintext(encrypted)
        check(value.isNotBlank() && manualOwner() == owner) { "Cannot read API key" }
        return value
    }

    suspend fun changeManualKey(input: String, owner: String) = kotlinx.coroutines.withContext(Dispatchers.IO) {
        check(manualOwner() == owner) { "Session changed" }
        val clean = input.trim()
        require(clean.isEmpty() || (clean.length in 10..512 &&
            !SecureLocalKeyCipher.isEncrypted(clean) && clean.none { it.isWhitespace() || it in ",;" }))
        val encrypted = if (clean.isEmpty()) null else SecureLocalKeyCipher.encrypt(clean)
        context.studyPrefsDataStore.edit { prefs ->
            check(manualOwner() == owner) { "Session changed" }
            if (encrypted == null) prefs.remove(manualKeySlot(owner))
            else prefs[manualKeySlot(owner)] = encrypted
            prefs.remove(Keys.EXHAUSTED_MODELS_JSON)
        }
        AiFallbackPolicy.clearExhaustedModels()
    }

    suspend fun getExhaustedModelsNow(nowMs: Long = System.currentTimeMillis()): Map<String, Pair<Long, String>> {
        val raw = context.studyPrefsDataStore.data.first()[Keys.EXHAUSTED_MODELS_JSON].orEmpty()
        if (raw.isBlank()) return emptyMap()
        return runCatching {
            val root = org.json.JSONObject(raw)
            val result = linkedMapOf<String, Pair<Long, String>>()
            val keys = root.keys()
            while (keys.hasNext()) {
                val modelId = keys.next()
                val item = root.optJSONObject(modelId) ?: continue
                val untilMs = item.optLong("untilMs", 0L)
                val reason = item.optString("reason")
                if (untilMs > nowMs) {
                    result[modelId] = untilMs to reason
                }
            }
            result
        }.getOrDefault(emptyMap())
    }

    suspend fun saveExhaustedModels(entries: Map<String, Pair<Long, String>>) {
        val encoded = runCatching {
            val root = org.json.JSONObject()
            for ((modelId, pair) in entries) {
                root.put(
                    modelId,
                    org.json.JSONObject()
                        .put("untilMs", pair.first)
                        .put("reason", pair.second.take(140))
                )
            }
            root.toString()
        }.getOrNull() ?: return
        context.studyPrefsDataStore.edit { prefs ->
            if (entries.isEmpty()) {
                prefs.remove(Keys.EXHAUSTED_MODELS_JSON)
            } else {
                prefs[Keys.EXHAUSTED_MODELS_JSON] = encoded
            }
        }
    }

    suspend fun recordAiUsage(event: AiUsageEvent, expectedOwner: String? = null) {
        if (expectedOwner != null && manualOwner() != expectedOwner) return
        if (expectedOwner != null) com.example.data.ai.ProUsage.record(context, expectedOwner, event)
        val safePrompt = if (event.usageMetadataAvailable) event.promptTokens.coerceAtLeast(0) else 0
        val safeOutput = if (event.usageMetadataAvailable) event.outputTokens.coerceAtLeast(0) else 0
        val safeThoughts = if (event.usageMetadataAvailable) event.thoughtsTokens.coerceAtLeast(0) else 0
        val safeCached = if (event.usageMetadataAvailable) event.cachedContentTokens.coerceAtLeast(0) else 0
        val safeTotal = if (event.usageMetadataAvailable) {
            event.totalTokens.coerceAtLeast(safePrompt + safeOutput + safeThoughts)
        } else {
            event.estimatedInputTokens.coerceAtLeast(0)
        }
        val apiCount = event.apiRequestCount.coerceAtLeast(0)
        val statusUpper = event.status.uppercase()
        val finishUpper = event.finishReason.uppercase()
        val isFailure = statusUpper.contains("FAIL") || statusUpper.contains("ERROR") || statusUpper.contains("TIMEOUT")
        val isTruncated = finishUpper.contains("MAX_TOKENS") || statusUpper.contains("TRUNCAT")

        context.studyPrefsDataStore.edit { prefs ->
            if (expectedOwner != null && manualOwner() != expectedOwner) return@edit
            prefs[Keys.TOTAL_REQUESTS] = (prefs[Keys.TOTAL_REQUESTS] ?: 0L) + apiCount.toLong()
            if (event.usedCache) {
                prefs[Keys.CACHE_HIT_COUNT] = (prefs[Keys.CACHE_HIT_COUNT] ?: 0L) + 1L
            }
            if (apiCount > 0 && !event.usageMetadataAvailable) {
                prefs[Keys.UNAVAILABLE_METADATA_COUNT] = (prefs[Keys.UNAVAILABLE_METADATA_COUNT] ?: 0L) + 1L
                prefs[Keys.TOTAL_ESTIMATED_TOKENS] = (prefs[Keys.TOTAL_ESTIMATED_TOKENS] ?: 0L) + safeTotal.toLong()
            }
            if (isFailure && apiCount > 0) {
                prefs[Keys.FAILED_REQUEST_COUNT] = (prefs[Keys.FAILED_REQUEST_COUNT] ?: 0L) + 1L
            }
            if ((event.retried || event.retryAttempt > 0) && apiCount > 0) {
                prefs[Keys.RETRY_COUNT] = (prefs[Keys.RETRY_COUNT] ?: 0L) + 1L
            }
            if (isTruncated && apiCount > 0) {
                prefs[Keys.TRUNCATED_COUNT] = (prefs[Keys.TRUNCATED_COUNT] ?: 0L) + 1L
            }
            if (event.usageMetadataAvailable) {
                prefs[Keys.TOTAL_PROMPT_TOKENS] = (prefs[Keys.TOTAL_PROMPT_TOKENS] ?: 0L) + safePrompt.toLong()
                prefs[Keys.TOTAL_OUTPUT_TOKENS] = (prefs[Keys.TOTAL_OUTPUT_TOKENS] ?: 0L) + safeOutput.toLong()
                prefs[Keys.TOTAL_THOUGHTS_TOKENS] = (prefs[Keys.TOTAL_THOUGHTS_TOKENS] ?: 0L) + safeThoughts.toLong()
                prefs[Keys.TOTAL_CACHED_TOKENS] = (prefs[Keys.TOTAL_CACHED_TOKENS] ?: 0L) + safeCached.toLong()
                prefs[Keys.TOTAL_ACTUAL_TOKENS] = (prefs[Keys.TOTAL_ACTUAL_TOKENS] ?: 0L) + safeTotal.toLong()
                prefs[Keys.TOTAL_TOKENS] = (prefs[Keys.TOTAL_TOKENS] ?: 0L) + safeTotal.toLong()
            }
            // Only update "last successful operation" metadata when the request actually succeeded!
            if (!isFailure) {
                prefs[Keys.LAST_MODEL_ID] = event.modelId
                prefs[Keys.LAST_REQUESTED_MODEL_ID] = event.requestedModelId.ifBlank { event.modelId }
                prefs[Keys.LAST_WAS_FALLBACK] = event.wasFallback
                prefs[Keys.LAST_WAS_ROUTED] = event.wasRouted
                prefs[Keys.LAST_ROUTING_NOTE] = event.routingNote.take(180)
                prefs[Keys.LAST_TASK_LABEL] = event.taskLabel
                prefs[Keys.LAST_PROMPT_TOKENS] = safePrompt
                prefs[Keys.LAST_OUTPUT_TOKENS] = safeOutput
                prefs[Keys.LAST_THOUGHTS_TOKENS] = safeThoughts
                prefs[Keys.LAST_CACHED_TOKENS] = safeCached
                prefs[Keys.LAST_TOTAL_TOKENS] = safeTotal
                prefs[Keys.LAST_HAS_ACTUAL_METADATA] = event.usageMetadataAvailable
                prefs[Keys.LAST_USED_CACHE] = event.usedCache
            }

            if (apiCount > 0 && event.modelId.isNotBlank()) {
                val mTokKey = Keys.modelTokensKey(event.modelId)
                val mReqKey = Keys.modelRequestsKey(event.modelId)
                if (event.usageMetadataAvailable) {
                    prefs[mTokKey] = (prefs[mTokKey] ?: 0L) + safeTotal.toLong()
                }
                prefs[mReqKey] = (prefs[mReqKey] ?: 0L) + apiCount.toLong()
            }
        }
    }

    suspend fun resetAiUsage() {
        context.studyPrefsDataStore.edit { prefs ->
            prefs[Keys.TOTAL_REQUESTS] = 0L
            prefs[Keys.TOTAL_PROMPT_TOKENS] = 0L
            prefs[Keys.TOTAL_OUTPUT_TOKENS] = 0L
            prefs[Keys.TOTAL_THOUGHTS_TOKENS] = 0L
            prefs[Keys.TOTAL_CACHED_TOKENS] = 0L
            prefs[Keys.TOTAL_TOKENS] = 0L
            prefs[Keys.TOTAL_ESTIMATED_TOKENS] = 0L
            prefs[Keys.TOTAL_ACTUAL_TOKENS] = 0L
            prefs[Keys.FAILED_REQUEST_COUNT] = 0L
            prefs[Keys.RETRY_COUNT] = 0L
            prefs[Keys.TRUNCATED_COUNT] = 0L
            prefs[Keys.CACHE_HIT_COUNT] = 0L
            prefs[Keys.UNAVAILABLE_METADATA_COUNT] = 0L
            prefs[Keys.LAST_HAS_ACTUAL_METADATA] = true
            prefs[Keys.LAST_USED_CACHE] = false
            prefs[Keys.LAST_MODEL_ID] = ""
            prefs[Keys.LAST_REQUESTED_MODEL_ID] = ""
            prefs[Keys.LAST_WAS_FALLBACK] = false
            prefs[Keys.LAST_WAS_ROUTED] = false
            prefs[Keys.LAST_ROUTING_NOTE] = ""
            prefs[Keys.LAST_TASK_LABEL] = ""
            prefs[Keys.LAST_PROMPT_TOKENS] = 0
            prefs[Keys.LAST_OUTPUT_TOKENS] = 0
            prefs[Keys.LAST_THOUGHTS_TOKENS] = 0
            prefs[Keys.LAST_CACHED_TOKENS] = 0
            prefs[Keys.LAST_TOTAL_TOKENS] = 0
            GeminiModelOption.entries.forEach { option ->
                prefs[Keys.modelTokensKey(option.modelId)] = 0L
                prefs[Keys.modelRequestsKey(option.modelId)] = 0L
            }
        }
    }

    suspend fun getPreferencesNow(): AppPreferences = preferencesFlow.first()

    // --- ACCOUNT IDENTITY PERSISTENCE ---
    suspend fun recordAuthenticatedUser(
        uid: String,
        email: String,
        displayName: String,
        photoUrl: String,
        claimLocalOwnershipIfUnassigned: Boolean = true
    ) {
        if (uid.isBlank()) return
        context.studyPrefsDataStore.edit { prefs ->
            prefs[Keys.LAST_AUTH_UID] = uid
            prefs[Keys.EXPLICITLY_SIGNED_OUT] = false
            prefs[Keys.LAST_ACCOUNT_EMAIL] = email.trim().take(200)
            prefs[Keys.LAST_ACCOUNT_DISPLAY_NAME] = displayName.trim().take(120)
            prefs[Keys.LAST_ACCOUNT_PHOTO_URL] = photoUrl.trim().take(500)
            val existingOwner = prefs[Keys.LOCAL_OWNER_UID].orEmpty()
            if (claimLocalOwnershipIfUnassigned && existingOwner.isBlank()) {
                prefs[Keys.LOCAL_OWNER_UID] = uid
            }
        }
    }

    suspend fun setLocalDataOwnerUid(uid: String) {
        context.studyPrefsDataStore.edit { prefs ->
            prefs[Keys.LOCAL_OWNER_UID] = uid.trim()
        }
    }

    suspend fun recordExplicitSignOut() {
        context.studyPrefsDataStore.edit { prefs ->
            prefs[Keys.EXPLICITLY_SIGNED_OUT] = true
            prefs[Keys.BACKUP_GDRIVE_CONNECTED] = false
            prefs[Keys.BACKUP_GDRIVE_EMAIL] = ""
        }
    }

    // --- CLOUD BACKUP SETTINGS & REMOTE IDS ---
    suspend fun updateGoogleDriveConnection(
        connected: Boolean,
        email: String = "",
        clearFolderIds: Boolean = false
    ) {
        context.studyPrefsDataStore.edit { prefs ->
            prefs[Keys.BACKUP_GDRIVE_CONNECTED] = connected
            if (connected && email.isNotBlank()) {
                prefs[Keys.BACKUP_GDRIVE_EMAIL] = email.trim().take(200)
            } else if (!connected) {
                prefs[Keys.BACKUP_GDRIVE_EMAIL] = ""
            }
            if (clearFolderIds) {
                prefs.remove(Keys.BACKUP_GDRIVE_ROOT_ID)
                prefs.remove(Keys.BACKUP_GDRIVE_BACKUPS_ID)
                prefs.remove(Keys.BACKUP_GDRIVE_LATEST_ID)
                prefs.remove(Keys.BACKUP_GDRIVE_PREVIOUS_ID)
                prefs.remove(Keys.BACKUP_GDRIVE_DOCS_ID)
                prefs.remove(Keys.BACKUP_GDRIVE_ATTACHMENTS_ID)
                prefs.remove(Keys.BACKUP_GDRIVE_SMARTBOARD_ID)
                prefs.remove(Keys.BACKUP_GDRIVE_EXPORTS_ID)
                prefs.remove(Keys.BACKUP_GDRIVE_MANIFEST_ID)
            }
        }
    }

    suspend fun saveGoogleDriveFolderIds(
        rootFolderId: String,
        backupsFolderId: String,
        latestFolderId: String,
        previousFolderId: String,
        documentsFolderId: String,
        attachmentsFolderId: String,
        smartboardFolderId: String,
        exportsFolderId: String,
        manifestFileId: String
    ) {
        context.studyPrefsDataStore.edit { prefs ->
            if (rootFolderId.isNotBlank()) prefs[Keys.BACKUP_GDRIVE_ROOT_ID] = rootFolderId
            if (backupsFolderId.isNotBlank()) prefs[Keys.BACKUP_GDRIVE_BACKUPS_ID] = backupsFolderId
            if (latestFolderId.isNotBlank()) prefs[Keys.BACKUP_GDRIVE_LATEST_ID] = latestFolderId
            if (previousFolderId.isNotBlank()) prefs[Keys.BACKUP_GDRIVE_PREVIOUS_ID] = previousFolderId
            if (documentsFolderId.isNotBlank()) prefs[Keys.BACKUP_GDRIVE_DOCS_ID] = documentsFolderId
            if (attachmentsFolderId.isNotBlank()) prefs[Keys.BACKUP_GDRIVE_ATTACHMENTS_ID] = attachmentsFolderId
            if (smartboardFolderId.isNotBlank()) prefs[Keys.BACKUP_GDRIVE_SMARTBOARD_ID] = smartboardFolderId
            if (exportsFolderId.isNotBlank()) prefs[Keys.BACKUP_GDRIVE_EXPORTS_ID] = exportsFolderId
            if (manifestFileId.isNotBlank()) prefs[Keys.BACKUP_GDRIVE_MANIFEST_ID] = manifestFileId
        }
    }

    suspend fun setBackupOptions(
        autoBackupEnabled: Boolean? = null,
        wifiOnly: Boolean? = null,
        frequencyKey: String? = null,
        primaryProvider: String? = null
    ) {
        context.studyPrefsDataStore.edit { prefs ->
            autoBackupEnabled?.let { prefs[Keys.BACKUP_AUTO_ENABLED] = it }
            wifiOnly?.let { prefs[Keys.BACKUP_WIFI_ONLY] = it }
            frequencyKey?.let { prefs[Keys.BACKUP_FREQUENCY] = it }
            primaryProvider?.let { prefs[Keys.BACKUP_PRIMARY_PROVIDER] = it }
        }
    }

    suspend fun recordBackupRunStatus(
        status: String,
        timestampMillis: Long? = null,
        sizeBytes: Long? = null,
        documentCount: Int? = null,
        snapshotId: String? = null,
        errorMessage: String = ""
    ) {
        context.studyPrefsDataStore.edit { prefs ->
            prefs[Keys.BACKUP_LAST_STATUS] = status
            prefs[Keys.BACKUP_LAST_ERROR] = errorMessage.take(300)
            timestampMillis?.let { prefs[Keys.BACKUP_LAST_AT_MS] = it }
            sizeBytes?.let { prefs[Keys.BACKUP_LAST_SIZE_BYTES] = it.coerceAtLeast(0L) }
            documentCount?.let { prefs[Keys.BACKUP_LAST_DOC_COUNT] = it.coerceAtLeast(0) }
            snapshotId?.let { prefs[Keys.BACKUP_LAST_SNAPSHOT_ID] = it.take(80) }
        }
    }

    suspend fun updateOneDriveConnection(
        connected: Boolean,
        email: String = "",
        rootFolderId: String = ""
    ) {
        context.studyPrefsDataStore.edit { prefs ->
            prefs[Keys.BACKUP_ONEDRIVE_CONNECTED] = connected
            prefs[Keys.BACKUP_ONEDRIVE_EMAIL] = if (connected) email.trim().take(200) else ""
            if (connected && rootFolderId.isNotBlank()) {
                prefs[Keys.BACKUP_ONEDRIVE_ROOT_ID] = rootFolderId
            } else if (!connected) {
                prefs.remove(Keys.BACKUP_ONEDRIVE_ROOT_ID)
            }
        }
    }

    suspend fun markInitialRestoreDoneForUid(uid: String) {
        if (uid.isBlank()) return
        context.studyPrefsDataStore.edit { prefs ->
            prefs[Keys.BACKUP_INITIAL_RESTORE_UID] = uid
        }
    }

    suspend fun resetInitialRestoreForUid(uid: String) {
        context.studyPrefsDataStore.edit { prefs ->
            if (prefs[Keys.BACKUP_INITIAL_RESTORE_UID] == uid) prefs.remove(Keys.BACKUP_INITIAL_RESTORE_UID)
        }
    }

    suspend fun setDriveAutoConnectDisabledForUid(uid: String?) {
        context.studyPrefsDataStore.edit { prefs ->
            if (uid.isNullOrBlank()) prefs.remove(Keys.BACKUP_AUTO_CONNECT_DISABLED_UID)
            else prefs[Keys.BACKUP_AUTO_CONNECT_DISABLED_UID] = uid
        }
    }

    suspend fun getDeletedSubjectIdsNow(): Set<String> =
        context.studyPrefsDataStore.data.first()[Keys.DELETED_SUBJECT_IDS].orEmpty()

    suspend fun getDeletedPdfIdsNow(): Set<String> =
        context.studyPrefsDataStore.data.first()[Keys.DELETED_PDF_IDS].orEmpty()

    suspend fun addDeletedSubjectTombstone(subjectId: String, pdfIds: Collection<String> = emptyList()) {
        if (subjectId.isBlank() && pdfIds.isEmpty()) return
        context.studyPrefsDataStore.edit { prefs ->
            if (subjectId.isNotBlank()) {
                val updatedSubjects = prefs[Keys.DELETED_SUBJECT_IDS].orEmpty().toMutableSet()
                updatedSubjects.add(subjectId)
                prefs[Keys.DELETED_SUBJECT_IDS] = updatedSubjects
            }
            if (pdfIds.isNotEmpty()) {
                val updatedPdfs = prefs[Keys.DELETED_PDF_IDS].orEmpty().toMutableSet()
                updatedPdfs.addAll(pdfIds.filter { it.isNotBlank() })
                prefs[Keys.DELETED_PDF_IDS] = updatedPdfs
            }
        }
    }

    suspend fun addDeletedPdfTombstones(pdfIds: Collection<String>) {
        val clean = pdfIds.filter { it.isNotBlank() }
        if (clean.isEmpty()) return
        context.studyPrefsDataStore.edit { prefs ->
            val updated = prefs[Keys.DELETED_PDF_IDS].orEmpty().toMutableSet()
            updated.addAll(clean)
            prefs[Keys.DELETED_PDF_IDS] = updated
        }
    }

    suspend fun mergeDeletedTombstones(subjectIds: Set<String>, pdfIds: Set<String>) {
        if (subjectIds.isEmpty() && pdfIds.isEmpty()) return
        context.studyPrefsDataStore.edit { prefs ->
            if (subjectIds.isNotEmpty()) {
                prefs[Keys.DELETED_SUBJECT_IDS] = prefs[Keys.DELETED_SUBJECT_IDS].orEmpty() + subjectIds
            }
            if (pdfIds.isNotEmpty()) {
                prefs[Keys.DELETED_PDF_IDS] = prefs[Keys.DELETED_PDF_IDS].orEmpty() + pdfIds
            }
        }
    }

    /**
     * Exports ONLY safe, non-sensitive user study/UI preferences for cloud backup.
     * STRICTLY EXCLUDES customGeminiApiKey, auth tokens, passwords, and device-specific Drive IDs.
     */
    suspend fun exportSafePreferencesMap(): Map<String, String> =
        SafePreferencesBackupCodec.toSafeExportMap(getPreferencesNow())

    /**
     * Applies restored safe user preferences WITHOUT ever touching customGeminiApiKey or auth state.
     */
    suspend fun applyRestoredSafePreferences(map: Map<String, String>) {
        if (map.isEmpty()) return
        val current = getPreferencesNow()
        val restored = SafePreferencesBackupCodec.applySafeExportMap(current, map)
        setLanguage(if (restored.followSystemLanguage) AppLanguage.SYSTEM else restored.language)
        setAcademicLanguageConfig(restored.academicLanguageConfig)
        setNotificationPreferences(restored.notificationPrefs)
        setReaderPreferences(restored.readerPrefs)
        setBackupOptions(autoBackupEnabled = restored.cloudBackup.autoBackupEnabled, wifiOnly = restored.cloudBackup.wifiOnly, frequencyKey = restored.cloudBackup.frequencyKey)
        setTheme(restored.theme)
        setSelectedModel(restored.selectedModel)
        setKeepScreenOn(restored.keepScreenOn)
        setHandwritingSettings(restored.handwritingSettings)
        setGlobalAiMemory(restored.globalAiMemory)
        setSemesterFolders(restored.semesterFolders)
        setCustomPenPresets(restored.customPenPresets)
        setFavoritePenColors(restored.favoritePenColors)
        setWorkspaceSplitLayout(restored.workspaceSplitDisplayMode, restored.workspaceSplitRatio)
        setHideRepeatedInformation(restored.hideRepeatedInformation)
        setPdfPenFloatingCorner(restored.pdfPenFloatingCorner)
        setPdfUndoRedoFloatingCorner(restored.pdfUndoRedoFloatingCorner)
    }

    // --- PHASE 8: SMART NOTIFICATIONS & READER PREFERENCES ---
    suspend fun setNotificationPreferences(notif: com.example.domain.ecosystem.NotificationPreferences) {
        context.studyPrefsDataStore.edit { prefs ->
            prefs[Keys.NOTIF_FLASHCARDS] = notif.flashcardRemindersEnabled
            prefs[Keys.NOTIF_STUDY_SESSIONS] = notif.studySessionRemindersEnabled
            prefs[Keys.NOTIF_EXAMS] = notif.examRemindersEnabled
            prefs[Keys.NOTIF_AI_PROCESSING] = notif.aiProcessingNotificationsEnabled
            prefs[Keys.NOTIF_PROFESSOR_PLAYBACK] = notif.professorPlaybackNotificationsEnabled
            prefs[Keys.NOTIF_DAILY_SUMMARY] = notif.dailySummaryEnabled
            prefs[Keys.NOTIF_MISSED_REVIEW] = notif.missedReviewReminderEnabled
            prefs[Keys.NOTIF_QUIET_HOURS_ENABLED] = notif.quietHoursEnabled
            prefs[Keys.NOTIF_QUIET_START_HOUR] = notif.quietHoursStartHour.coerceIn(0, 23)
            prefs[Keys.NOTIF_QUIET_END_HOUR] = notif.quietHoursEndHour.coerceIn(0, 23)
            prefs[Keys.NOTIF_FREQUENCY] = notif.reminderFrequency.key
            prefs[Keys.NOTIF_STUDY_HOUR] = notif.studyReminderHour.coerceIn(0, 23)
            prefs[Keys.NOTIF_STUDY_MINUTE] = notif.studyReminderMinute.coerceIn(0, 59)
            prefs[Keys.NOTIF_SUMMARY_HOUR] = notif.dailySummaryHour.coerceIn(0, 23)
            prefs[Keys.NOTIF_SUMMARY_MINUTE] = notif.dailySummaryMinute.coerceIn(0, 59)
            prefs[Keys.NOTIF_EXAM_REMINDERS_JSON] = com.example.domain.ecosystem.ExamReminderItem.encodeList(
                notif.examReminders
            )
        }
    }

    suspend fun setReaderPreferences(reader: com.example.domain.ecosystem.ReaderPreferences) {
        context.studyPrefsDataStore.edit { prefs ->
            prefs[Keys.READER_DEFAULT_PDF_BEHAVIOR] = reader.defaultPdfOpenBehavior.key
            prefs[Keys.READER_PDF_MODE] = reader.pdfReadingMode.key
            prefs[Keys.READER_PDF_ZOOM_PRESET] = reader.pdfZoomPreset.key
            prefs[Keys.READER_PDF_NIGHT_MODE] = reader.pdfNightMode
            prefs[Keys.READER_PDF_LANDSCAPE] = reader.pdfLandscapeReading
            prefs[Keys.READER_DOCX_PAPER_THEME] = reader.docxPaperTheme.key
            prefs[Keys.READER_DOCX_PAGINATED] = reader.docxPaginatedMode
            prefs[Keys.READER_PPTX_NOTES] = reader.pptxShowSpeakerNotes
            prefs[Keys.READER_PROFESSOR_BG_PLAYBACK] = reader.professorBackgroundPlaybackEnabled
        }
    }
}

/**
 * Pure-Kotlin serializer/sanitizer for backed-up user preferences.
 * Guarantees that API keys, passwords, OAuth tokens, and secret credentials are NEVER exported or overwritten.
 */
object SafePreferencesBackupCodec {
    private val FORBIDDEN_KEY_SUBSTRINGS = listOf(
        "api_key", "apikey", "token", "secret", "password", "credential", "auth"
    )

    fun isSafePreferenceKey(key: String): Boolean {
        val lower = key.lowercase()
        return FORBIDDEN_KEY_SUBSTRINGS.none { lower.contains(it) }
    }

    fun toSafeExportMap(prefs: AppPreferences): Map<String, String> = linkedMapOf(
        "backup_auto_enabled" to prefs.cloudBackup.autoBackupEnabled.toString(),
        "backup_wifi_only" to prefs.cloudBackup.wifiOnly.toString(),
        "backup_frequency" to prefs.cloudBackup.frequencyKey,
        "reader_pdf_night" to prefs.readerPrefs.pdfNightMode.toString(),
        "reader_pdf_mode" to prefs.readerPrefs.pdfReadingMode.key,
        "reader_zoom" to prefs.readerPrefs.pdfZoomPreset.key,
        "reader_pdf_landscape" to prefs.readerPrefs.pdfLandscapeReading.toString(),
        "reader_default_open" to prefs.readerPrefs.defaultPdfOpenBehavior.key,
        "reader_docx_theme" to prefs.readerPrefs.docxPaperTheme.key,
        "reader_docx_paginated" to prefs.readerPrefs.docxPaginatedMode.toString(),
        "reader_pptx_notes" to prefs.readerPrefs.pptxShowSpeakerNotes.toString(),
        "reader_background_playback" to prefs.readerPrefs.professorBackgroundPlaybackEnabled.toString(),
        "notification_flashcards" to prefs.notificationPrefs.flashcardRemindersEnabled.toString(),
        "notification_study" to prefs.notificationPrefs.studySessionRemindersEnabled.toString(),
        "notification_exams" to prefs.notificationPrefs.examRemindersEnabled.toString(),
        "notification_ai" to prefs.notificationPrefs.aiProcessingNotificationsEnabled.toString(),
        "notification_professor" to prefs.notificationPrefs.professorPlaybackNotificationsEnabled.toString(),
        "notification_summary" to prefs.notificationPrefs.dailySummaryEnabled.toString(),
        "notification_missed_review" to prefs.notificationPrefs.missedReviewReminderEnabled.toString(),
        "notification_quiet_hours" to prefs.notificationPrefs.quietHoursEnabled.toString(),
        "notification_quiet_start" to prefs.notificationPrefs.quietHoursStartHour.toString(),
        "notification_quiet_end" to prefs.notificationPrefs.quietHoursEndHour.toString(),
        "notification_frequency" to prefs.notificationPrefs.reminderFrequency.key,
        "notification_study_hour" to prefs.notificationPrefs.studyReminderHour.toString(),
        "notification_study_minute" to prefs.notificationPrefs.studyReminderMinute.toString(),
        "notification_summary_hour" to prefs.notificationPrefs.dailySummaryHour.toString(),
        "notification_summary_minute" to prefs.notificationPrefs.dailySummaryMinute.toString(),
        "notification_exam_reminders" to runCatching { com.example.domain.ecosystem.ExamReminderItem.encodeList(prefs.notificationPrefs.examReminders) }.getOrDefault("[]"),
        "semester_folders" to prefs.semesterFolders,
        "language" to if (prefs.followSystemLanguage) AppLanguage.SYSTEM.code else prefs.language.code,
        "academic_learning_language" to prefs.academicLanguageConfig.learningLanguage.code,
        "academic_exam_language" to prefs.academicLanguageConfig.examLanguage.code,
        "academic_exam_explanation_language" to prefs.academicLanguageConfig.examExplanationLanguage.code,
        "academic_bilingual_pair" to prefs.academicLanguageConfig.bilingualPair.code,
        "theme" to prefs.theme.key,
        "selected_model" to prefs.selectedModel.modelId,
        "keep_screen_on" to prefs.keepScreenOn.toString(),
        "workspace_split_mode" to prefs.workspaceSplitDisplayMode,
        "workspace_split_ratio" to prefs.workspaceSplitRatio.toString(),
        "teaching_hide_repeated_information" to prefs.hideRepeatedInformation.toString(),
        "hw_pen_sensitivity" to prefs.handwritingSettings.penSensitivity.toString(),
        "hw_eraser_sensitivity" to prefs.handwritingSettings.eraserSensitivity.toString(),
        "hw_stylus_double_tap" to prefs.handwritingSettings.stylusDoubleTapAction.name,
        "hw_stylus_long_press" to prefs.handwritingSettings.stylusButtonLongPressAction.name,
        "hw_stylus_main_btn" to prefs.handwritingSettings.stylusMainButtonAction.name,
        "hw_stylus_secondary_btn" to prefs.handwritingSettings.stylusSecondaryButtonAction.name,
        "hw_stylus_swipe" to prefs.handwritingSettings.stylusSwipeAction.name,
        "hw_stylus_canvas_double_tap" to prefs.handwritingSettings.enableCanvasStylusDoubleTap.toString(),
        "hw_palm_rejection_stylus_only" to prefs.handwritingSettings.palmRejectionStylusOnly.toString(),
        "hw_ink_smoothing_level" to prefs.handwritingSettings.smoothingLevel.name,
        "hw_beautify_enabled" to prefs.handwritingSettings.beautification.enabled.toString(),
        "hw_beautify_font" to prefs.handwritingSettings.beautification.writingFont.name,
        "hw_beautify_dynamic_bold" to prefs.handwritingSettings.beautification.dynamicBold.toString(),
        "hw_beautify_language" to prefs.handwritingSettings.beautification.writingLanguage.name,
        "hw_beautify_unify_size" to prefs.handwritingSettings.beautification.unifySizeAndSpacing.toString(),
        "hw_beautify_snapping" to prefs.handwritingSettings.beautification.snappingIntensity.toString(),
        "hw_pressure_eraser_enabled" to prefs.handwritingSettings.pressureEraserEnabled.toString(),
        "hw_pressure_eraser_threshold" to prefs.handwritingSettings.clampedPressureEraserThreshold.toString(),
        "hw_pressure_eraser_return_to_pen" to prefs.handwritingSettings.pressureEraserReturnToPen.toString(),
        "ai_global_instructions" to prefs.globalAiMemory.globalInstructions,
        "ai_global_memory_enabled" to prefs.globalAiMemory.globalMemoryEnabled.toString(),
        "ai_document_memory_enabled" to prefs.globalAiMemory.documentMemoryEnabled.toString(),
        "ai_session_context_enabled" to prefs.globalAiMemory.sessionContextEnabled.toString(),
        "ai_custom_notes_enabled" to prefs.globalAiMemory.customNotesEnabled.toString(),
        "pdf_custom_pen_presets_json" to runCatching {
            com.example.domain.pdf.CustomPenPreset.encodeList(prefs.customPenPresets)
        }.getOrDefault(""),
        "pdf_favorite_pen_colors_csv" to prefs.favoritePenColors.joinToString(","),
        "pdf_pen_floating_corner" to prefs.pdfPenFloatingCorner.name,
        "pdf_undo_redo_floating_corner" to prefs.pdfUndoRedoFloatingCorner.name
    ).filterKeys { isSafePreferenceKey(it) }

    fun applySafeExportMap(current: AppPreferences, rawMap: Map<String, String>): AppPreferences {
        val safeMap = rawMap.filterKeys { isSafePreferenceKey(it) }
        val lang = AppLanguage.entries.firstOrNull { it.code == safeMap["language"] } ?: if (current.followSystemLanguage) AppLanguage.SYSTEM else current.language
        val curAcademic = current.academicLanguageConfig
        val restoredAcademic = AcademicLanguageConfig(
            learningLanguage = safeMap["academic_learning_language"]
                ?.takeIf { it.isNotBlank() }
                ?.let { LearningLanguage.fromCode(it) }
                ?: curAcademic.learningLanguage,
            examLanguage = safeMap["academic_exam_language"]
                ?.takeIf { it.isNotBlank() }
                ?.let { ExamLanguage.fromCode(it) }
                ?: curAcademic.examLanguage,
            examExplanationLanguage = safeMap["academic_exam_explanation_language"]
                ?.takeIf { it.isNotBlank() }
                ?.let { ExamExplanationLanguage.fromCode(it) }
                ?: curAcademic.examExplanationLanguage,
            bilingualPair = safeMap["academic_bilingual_pair"]?.let(BilingualLanguagePair::fromCode) ?: curAcademic.bilingualPair
        )
        val theme = ThemePreference.entries.firstOrNull { it.key == safeMap["theme"] } ?: current.theme
        val model = safeMap["selected_model"]?.let { GeminiModelOption.fromModelId(it) } ?: current.selectedModel
        val keepScreenOn = safeMap["keep_screen_on"]?.toBooleanStrictOrNull() ?: current.keepScreenOn
        val splitMode = safeMap["workspace_split_mode"]?.takeIf { it.isNotBlank() } ?: current.workspaceSplitDisplayMode
        val splitRatio = safeMap["workspace_split_ratio"]?.toFloatOrNull()?.coerceIn(0.25f, 0.75f)
            ?: current.workspaceSplitRatio
        val hideRepeatedInfo = safeMap["teaching_hide_repeated_information"]?.toBooleanStrictOrNull()
            ?: current.hideRepeatedInformation

        val hw = current.handwritingSettings
        val restoredHw = hw.copy(
            penSensitivity = safeMap["hw_pen_sensitivity"]?.toFloatOrNull() ?: hw.penSensitivity,
            eraserSensitivity = safeMap["hw_eraser_sensitivity"]?.toFloatOrNull() ?: hw.eraserSensitivity,
            stylusDoubleTapAction = com.example.domain.pdf.StylusShortcutAction.fromKey(
                safeMap["hw_stylus_double_tap"],
                hw.stylusDoubleTapAction
            ),
            stylusButtonLongPressAction = com.example.domain.pdf.StylusShortcutAction.fromKey(
                safeMap["hw_stylus_long_press"],
                hw.stylusButtonLongPressAction
            ),
            stylusMainButtonAction = com.example.domain.pdf.StylusShortcutAction.fromKey(
                safeMap["hw_stylus_main_btn"],
                hw.stylusMainButtonAction
            ),
            stylusSecondaryButtonAction = com.example.domain.pdf.StylusShortcutAction.fromKey(
                safeMap["hw_stylus_secondary_btn"],
                hw.stylusSecondaryButtonAction
            ),
            stylusSwipeAction = com.example.domain.pdf.StylusShortcutAction.fromKey(
                safeMap["hw_stylus_swipe"],
                hw.stylusSwipeAction
            ),
            enableCanvasStylusDoubleTap = safeMap["hw_stylus_canvas_double_tap"]?.toBooleanStrictOrNull()
                ?: hw.enableCanvasStylusDoubleTap,
            palmRejectionStylusOnly = safeMap["hw_palm_rejection_stylus_only"]?.toBooleanStrictOrNull()
                ?: hw.palmRejectionStylusOnly,
            smoothingLevel = safeMap["hw_ink_smoothing_level"]?.let {
                com.example.domain.pdf.InkSmoothingLevel.fromKey(it)
            } ?: hw.smoothingLevel,
            beautification = hw.beautification.copy(
                enabled = safeMap["hw_beautify_enabled"]?.toBooleanStrictOrNull() ?: hw.beautification.enabled,
                writingFont = safeMap["hw_beautify_font"]?.let {
                    com.example.domain.pdf.HandwritingStylePreset.fromKey(it)
                } ?: hw.beautification.writingFont,
                dynamicBold = safeMap["hw_beautify_dynamic_bold"]?.toBooleanStrictOrNull()
                    ?: hw.beautification.dynamicBold,
                writingLanguage = safeMap["hw_beautify_language"]?.let {
                    com.example.domain.pdf.HandwritingLanguageMode.fromKey(it)
                } ?: hw.beautification.writingLanguage,
                unifySizeAndSpacing = safeMap["hw_beautify_unify_size"]?.toBooleanStrictOrNull()
                    ?: hw.beautification.unifySizeAndSpacing,
                snappingIntensity = safeMap["hw_beautify_snapping"]?.toFloatOrNull()
                    ?: hw.beautification.snappingIntensity
            ),
            pressureEraserEnabled = safeMap["hw_pressure_eraser_enabled"]?.toBooleanStrictOrNull()
                ?: hw.pressureEraserEnabled,
            pressureEraserThreshold = (safeMap["hw_pressure_eraser_threshold"]?.toFloatOrNull()
                ?: hw.pressureEraserThreshold).coerceIn(
                com.example.domain.pdf.HandwritingToolSettings.MIN_PRESSURE_ERASER_THRESHOLD,
                com.example.domain.pdf.HandwritingToolSettings.MAX_PRESSURE_ERASER_THRESHOLD
            ),
            pressureEraserReturnToPen = safeMap["hw_pressure_eraser_return_to_pen"]?.toBooleanStrictOrNull()
                ?: hw.pressureEraserReturnToPen
        )

        val mem = current.globalAiMemory
        val restoredMem = mem.copy(
            globalInstructions = safeMap["ai_global_instructions"] ?: mem.globalInstructions,
            globalMemoryEnabled = safeMap["ai_global_memory_enabled"]?.toBooleanStrictOrNull()
                ?: mem.globalMemoryEnabled,
            documentMemoryEnabled = safeMap["ai_document_memory_enabled"]?.toBooleanStrictOrNull()
                ?: mem.documentMemoryEnabled,
            sessionContextEnabled = safeMap["ai_session_context_enabled"]?.toBooleanStrictOrNull()
                ?: mem.sessionContextEnabled,
            customNotesEnabled = safeMap["ai_custom_notes_enabled"]?.toBooleanStrictOrNull()
                ?: mem.customNotesEnabled
        )

        val restoredPresets = safeMap["pdf_custom_pen_presets_json"]
            ?.takeIf { it.isNotBlank() }
            ?.let { raw -> runCatching { com.example.domain.pdf.CustomPenPreset.decodeList(raw) }.getOrNull() }
            ?: current.customPenPresets

        val restoredColors = safeMap["pdf_favorite_pen_colors_csv"]
            ?.takeIf { it.isNotBlank() }
            ?.split(",")
            ?.mapNotNull { it.trim().toLongOrNull() }
            ?.takeIf { it.isNotEmpty() }
            ?: current.favoritePenColors

        val restoredPenCorner = safeMap["pdf_pen_floating_corner"]
            ?.let { name -> com.example.domain.pdf.PdfFloatingCorner.entries.firstOrNull { it.name == name } }
            ?: current.pdfPenFloatingCorner
        val restoredUndoCorner = safeMap["pdf_undo_redo_floating_corner"]
            ?.let { name -> com.example.domain.pdf.PdfFloatingCorner.entries.firstOrNull { it.name == name } }
            ?: current.pdfUndoRedoFloatingCorner

        fun bool(key: String, current: Boolean) = safeMap[key]?.toBooleanStrictOrNull() ?: current
        fun hour(key: String, current: Int) = safeMap[key]?.toIntOrNull()?.coerceIn(0, 23) ?: current
        fun minute(key: String, current: Int) = safeMap[key]?.toIntOrNull()?.coerceIn(0, 59) ?: current
        val n = current.notificationPrefs
        val restoredNotifications = n.copy(
            flashcardRemindersEnabled = bool("notification_flashcards", n.flashcardRemindersEnabled),
            studySessionRemindersEnabled = bool("notification_study", n.studySessionRemindersEnabled),
            examRemindersEnabled = bool("notification_exams", n.examRemindersEnabled),
            aiProcessingNotificationsEnabled = bool("notification_ai", n.aiProcessingNotificationsEnabled),
            professorPlaybackNotificationsEnabled = bool("notification_professor", n.professorPlaybackNotificationsEnabled),
            dailySummaryEnabled = bool("notification_summary", n.dailySummaryEnabled),
            missedReviewReminderEnabled = bool("notification_missed_review", n.missedReviewReminderEnabled),
            quietHoursEnabled = bool("notification_quiet_hours", n.quietHoursEnabled),
            quietHoursStartHour = hour("notification_quiet_start", n.quietHoursStartHour),
            quietHoursEndHour = hour("notification_quiet_end", n.quietHoursEndHour),
            reminderFrequency = com.example.domain.ecosystem.ReminderFrequency.entries.firstOrNull { it.key == safeMap["notification_frequency"] } ?: n.reminderFrequency,
            studyReminderHour = hour("notification_study_hour", n.studyReminderHour),
            studyReminderMinute = minute("notification_study_minute", n.studyReminderMinute),
            dailySummaryHour = hour("notification_summary_hour", n.dailySummaryHour),
            dailySummaryMinute = minute("notification_summary_minute", n.dailySummaryMinute),
            examReminders = safeMap["notification_exam_reminders"]?.let {
                runCatching { com.example.domain.ecosystem.ExamReminderItem.decodeList(it) }.getOrNull()
            } ?: n.examReminders
        )
        val r = current.readerPrefs
        val restoredReader = r.copy(
            pdfNightMode = bool("reader_pdf_night", r.pdfNightMode),
            pdfReadingMode = com.example.domain.ecosystem.PdfReadingMode.entries.firstOrNull { it.key == safeMap["reader_pdf_mode"] } ?: r.pdfReadingMode,
            pdfZoomPreset = com.example.domain.ecosystem.PdfZoomPreset.entries.firstOrNull { it.key == safeMap["reader_zoom"] } ?: r.pdfZoomPreset,
            pdfLandscapeReading = bool("reader_pdf_landscape", r.pdfLandscapeReading),
            defaultPdfOpenBehavior = com.example.domain.ecosystem.DefaultPdfOpenBehavior.entries.firstOrNull { it.key == safeMap["reader_default_open"] } ?: r.defaultPdfOpenBehavior,
            docxPaperTheme = com.example.domain.ecosystem.DocxPaperTheme.entries.firstOrNull { it.key == safeMap["reader_docx_theme"] } ?: r.docxPaperTheme,
            docxPaginatedMode = bool("reader_docx_paginated", r.docxPaginatedMode),
            pptxShowSpeakerNotes = bool("reader_pptx_notes", r.pptxShowSpeakerNotes),
            professorBackgroundPlaybackEnabled = bool("reader_background_playback", r.professorBackgroundPlaybackEnabled)
        )
        val cb = current.cloudBackup
        val restoredBackupOptions = cb.copy(
            autoBackupEnabled = bool("backup_auto_enabled", cb.autoBackupEnabled),
            wifiOnly = bool("backup_wifi_only", cb.wifiOnly),
            frequencyKey = safeMap["backup_frequency"]?.takeIf { it in setOf("ON_CHANGES", "DAILY", "WEEKLY", "MANUAL_ONLY") } ?: cb.frequencyKey
        )

        // Preserve all local provider API keys (Gemini/OpenAI/DeepSeek/Anthropic), accountIdentity, and cloudBackup untouched!
        return current.copy(
            language = lang.resolved(),
            followSystemLanguage = lang == AppLanguage.SYSTEM,
            theme = theme,
            selectedModel = model,
            keepScreenOn = keepScreenOn,
            handwritingSettings = restoredHw,
            globalAiMemory = restoredMem,
            customPenPresets = restoredPresets,
            favoritePenColors = restoredColors,
            workspaceSplitDisplayMode = splitMode,
            workspaceSplitRatio = splitRatio,
            hideRepeatedInformation = hideRepeatedInfo,
            pdfPenFloatingCorner = restoredPenCorner,
            pdfUndoRedoFloatingCorner = restoredUndoCorner,
            semesterFolders = safeMap["semester_folders"] ?: current.semesterFolders,
            notificationPrefs = restoredNotifications,
            readerPrefs = restoredReader,
            cloudBackup = restoredBackupOptions,
            academicLanguageConfig = restoredAcademic
        )
    }
}
