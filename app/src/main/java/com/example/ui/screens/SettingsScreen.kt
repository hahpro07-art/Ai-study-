package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.AcademicLanguageConfig
import com.example.core.AppLanguage
import com.example.core.PreferencesRepository
import com.example.core.StudyStrings
import com.example.data.backup.BackupFrequency
import com.example.data.backup.BackupSnapshotEntry
import com.example.data.backup.CloudBackupUiState
import com.example.data.backup.ConflictResolutionStrategy
import com.example.data.local.PdfFileEntity
import com.example.core.ThemePreference
import com.example.data.update.UpdateUiState
import com.example.domain.ai.DocumentAiMemory
import com.example.domain.ai.GlobalAiMemoryConfig
import com.example.domain.pdf.HandwritingToolSettings
import com.example.ui.components.AiMemorySheetDialog
import com.example.ui.components.ConfigureUpdateEndpointDialog
import com.example.ui.components.ScholarBadgeTone
import com.example.ui.components.ScholarSectionHeader
import com.example.ui.components.materials.formatLibraryStorageBytes
import com.example.ui.components.resolveBackupExecutiveStatus
import com.example.ui.components.settings.LanguageSelectionBottomSheet
import com.example.ui.components.settings.SettingsAccountDetailContent
import com.example.ui.components.settings.SettingsAiMemoryContent
import com.example.ui.components.settings.SettingsAppearanceAndLanguageCard
import com.example.ui.components.settings.SettingsCategory
import com.example.ui.components.settings.SettingsCategoryRailRow
import com.example.ui.components.settings.SettingsDataAndBackupContent
import com.example.ui.components.settings.SettingsEcosystemAndReaderContent
import com.example.ui.components.settings.SettingsUpdatesAndAboutContent
import com.example.ui.theme.ScholarRadius
import com.example.ui.theme.ScholarSizes
import com.example.ui.theme.ScholarSpacing
import com.example.ui.theme.studioHairlineBorder

@Composable
fun SettingsScreen(
    strings: StudyStrings,
    language: AppLanguage,
    isDarkTheme: Boolean,
    keepScreenOn: Boolean,
    handwritingSettings: HandwritingToolSettings,
    isSignedIn: Boolean,
    userEmail: String?,
    globalAiMemory: GlobalAiMemoryConfig = GlobalAiMemoryConfig(),
    availableDocuments: List<PdfFileEntity> = emptyList(),
    selectedMemoryPdfId: String? = null,
    selectedDocumentAiMemory: DocumentAiMemory? = null,
    onSelectMemoryPdfId: (String?) -> Unit = {},
    onUpdateGlobalAiMemory: (GlobalAiMemoryConfig) -> Unit = {},
    onUpdateDocumentAiMemory: (pdfFileId: String, subjectId: String, instructions: String, isEnabled: Boolean) -> Unit = { _, _, _, _ -> },
    onAddDocumentMemoryNote: (pdfFileId: String, subjectId: String, title: String, content: String, pageHint: Int?) -> Unit = { _, _, _, _, _ -> },
    onDeleteDocumentMemoryNote: (pdfFileId: String, subjectId: String, noteId: String) -> Unit = { _, _, _ -> },
    subjectCount: Int,
    dueFlashcardsCount: Int,
    solvedHomeworkCount: Int,
    onOpenAccountClick: () -> Unit,
    onToggleTheme: () -> Unit,
    onToggleLanguage: () -> Unit,
    onSelectTheme: (ThemePreference) -> Unit = { onToggleTheme() },
    onSetLanguage: (AppLanguage) -> Unit = { onToggleLanguage() },
    onToggleKeepScreenOn: () -> Unit,
    onUpdateHandwritingSettings: (HandwritingToolSettings) -> Unit,
    backupUiState: CloudBackupUiState = CloudBackupUiState(),
    onConnectGoogleDrive: () -> Unit = {},
    onDisconnectGoogleDrive: () -> Unit = {},
    onBackupNow: () -> Unit = {},
    onRefreshBackupHistory: () -> Unit = {},
    onRestoreSnapshot: (BackupSnapshotEntry, ConflictResolutionStrategy) -> Unit = { _, _ -> },
    onSetAutoBackupEnabled: (Boolean) -> Unit = {},
    onSetWifiOnly: (Boolean) -> Unit = {},
    onSetBackupFrequency: (BackupFrequency) -> Unit = {},
    onClaimLocalForNewAccount: () -> Unit = {},
    onDismissAccountSwitchNotice: () -> Unit = {},
    onDisconnectOneDrive: () -> Unit = {},
    updateUiState: UpdateUiState = UpdateUiState(),
    onCheckForUpdatesClick: () -> Unit = {},
    onOpenUpdateDialogClick: () -> Unit = {},
    onSaveCustomUpdateEndpoint: (String) -> Unit = {},
    totalActiveDocsCount: Int = 0,
    trashedDocsCount: Int = 0,
    totalStorageBytes: Long = 0L,
    notificationPrefs: com.example.domain.ecosystem.NotificationPreferences =
        com.example.domain.ecosystem.NotificationPreferences(),
    readerPrefs: com.example.domain.ecosystem.ReaderPreferences =
        com.example.domain.ecosystem.ReaderPreferences(),
    onUpdateNotificationPrefs: (com.example.domain.ecosystem.NotificationPreferences) -> Unit = {},
    onUpdateReaderPrefs: (com.example.domain.ecosystem.ReaderPreferences) -> Unit = {},
    onRequestNotificationPermission: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val isAr = language == AppLanguage.AR
    val context = LocalContext.current
    val prefsRepo = remember(context) { PreferencesRepository(context.applicationContext) }
    var academicLangConfig by remember { mutableStateOf(AcademicLanguageConfig()) }
    var academicLangRefreshTick by remember { mutableIntStateOf(0) }
    LaunchedEffect(prefsRepo, academicLangRefreshTick) {
        academicLangConfig = runCatching { prefsRepo.getAcademicLanguageConfigNow() }
            .getOrDefault(AcademicLanguageConfig())
    }
    val unifiedLanguageSummary = remember(language, academicLangConfig) {
        val uiLabel = if (isAr) "العربية" else "English"
        val learning = academicLangConfig.learningLanguage.shortLabel(isAr)
        val exam = academicLangConfig.examLanguage.shortLabel(isAr)
        val explain = academicLangConfig.effectiveExplanationLanguage.shortLabel(isAr)
        if (isAr) {
            "الواجهة: $uiLabel • الشرح: $learning • الأسئلة: $exam • شرح الإجابة: $explain"
        } else {
            "UI: $uiLabel • Study: $learning • Exam: $exam • Answers: $explain"
        }
    }
    var showLanguageSheet by remember { mutableStateOf(false) }
    var showAiMemoryDialog by remember { mutableStateOf(false) }
    var showUpdateEndpointDialog by remember { mutableStateOf(false) }
    var selectedTabletCategory by rememberSaveable { mutableStateOf(SettingsCategory.ACCOUNT) }
    var activePhoneSubpage by rememberSaveable { mutableStateOf<SettingsCategory?>(null) }

    val hasActiveGlobalMemory = remember(globalAiMemory) {
        globalAiMemory.globalMemoryEnabled ||
            globalAiMemory.documentMemoryEnabled ||
            globalAiMemory.customNotesEnabled
    }

    val execBackupStatus = remember(backupUiState) { resolveBackupExecutiveStatus(backupUiState) }
    val storageFormatted = remember(totalStorageBytes, isAr) {
        formatLibraryStorageBytes(totalStorageBytes, isAr)
    }
    val themeSummaryLabel = if (isDarkTheme) {
        if (isAr) "داكن" else "Dark"
    } else {
        if (isAr) "فاتح" else "Light"
    }

    if (activePhoneSubpage != null) {
        BackHandler { activePhoneSubpage = null }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        val isWideTablet = maxWidth >= 840.dp

        LaunchedEffect(isWideTablet) {
            val pendingSubpage = activePhoneSubpage
            if (isWideTablet && pendingSubpage != null) {
                selectedTabletCategory = pendingSubpage
                activePhoneSubpage = null
            }
        }

        if (isWideTablet) {
            Row(modifier = Modifier.fillMaxSize()) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier
                        .width(288.dp)
                        .fillMaxHeight()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxHeight()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = ScholarSpacing.sm, vertical = ScholarSpacing.sm),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = strings.settingsTitle,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                        )

                        SettingsCategoryRailRow(
                            icon = Icons.Rounded.AccountCircle,
                            title = if (isAr) "الحساب والهوية" else "Account",
                            valueSummary = if (isSignedIn) userEmail.orEmpty() else strings.signInWithGoogle,
                            selected = selectedTabletCategory == SettingsCategory.ACCOUNT,
                            badgeLabel = if (isSignedIn) (if (isAr) "متصل" else "Signed In") else null,
                            badgeTone = ScholarBadgeTone.SUCCESS,
                            onClick = { selectedTabletCategory = SettingsCategory.ACCOUNT },
                            testTag = "settings_nav_account"
                        )

                        SettingsCategoryRailRow(
                            icon = Icons.Rounded.Draw,
                            title = if (isAr) "إعدادات القلم" else "Pen Settings",
                            valueSummary = if (handwritingSettings.palmRejectionStylusOnly) {
                                if (isAr) "رفض راحة اليد مفعّل" else "Palm rejection on"
                            } else {
                                if (isAr) "اللمس والقلم" else "Touch & stylus"
                            },
                            selected = selectedTabletCategory == SettingsCategory.PEN_SETTINGS,
                            onClick = { selectedTabletCategory = SettingsCategory.PEN_SETTINGS },
                            testTag = "settings_nav_pen_settings"
                        )

                        SettingsCategoryRailRow(
                            icon = if (isDarkTheme) Icons.Rounded.DarkMode else Icons.Rounded.LightMode,
                            title = if (isAr) "المظهر واللغات" else "Appearance & Languages",
                            valueSummary = "$themeSummaryLabel • ${if (isAr) "إعدادات اللغات" else "Languages"}",
                            selected = selectedTabletCategory == SettingsCategory.APPEARANCE,
                            onClick = { selectedTabletCategory = SettingsCategory.APPEARANCE },
                            testTag = "settings_nav_appearance"
                        )

                        SettingsCategoryRailRow(
                            icon = Icons.Rounded.NotificationsActive,
                            title = if (isAr) "الإشعارات والقارئ والأدوات" else "Notifications & Reader",
                            valueSummary = if (isAr) "التنبيهات، PDF، الودجات والبلاطات" else "Alerts, PDF/Office, Widgets",
                            selected = selectedTabletCategory == SettingsCategory.ECOSYSTEM_AND_READER,
                            onClick = { selectedTabletCategory = SettingsCategory.ECOSYSTEM_AND_READER },
                            testTag = "settings_nav_ecosystem_reader"
                        )

                        SettingsCategoryRailRow(
                            icon = Icons.Rounded.Psychology,
                            title = if (isAr) "ذاكرة الذكاء الاصطناعي" else "AI Memory",
                            valueSummary = if (hasActiveGlobalMemory) {
                                if (isAr) "مفعّلة" else "Active"
                            } else {
                                if (isAr) "متوقفة" else "Off"
                            },
                            selected = selectedTabletCategory == SettingsCategory.AI_MEMORY,
                            onClick = { selectedTabletCategory = SettingsCategory.AI_MEMORY },
                            testTag = "settings_nav_ai_memory"
                        )

                        SettingsCategoryRailRow(
                            icon = Icons.Rounded.Backup,
                            title = if (isAr) "التخزين والنسخ الاحتياطي" else "Data & Cloud Backup",
                            valueSummary = "$storageFormatted • ${if (isAr) execBackupStatus.labelAr else execBackupStatus.labelEn}",
                            selected = selectedTabletCategory == SettingsCategory.DATA_AND_BACKUP,
                            badgeLabel = if (execBackupStatus.isPositive) (if (isAr) "سليم" else "Safe") else null,
                            badgeTone = ScholarBadgeTone.SUCCESS,
                            onClick = { selectedTabletCategory = SettingsCategory.DATA_AND_BACKUP },
                            testTag = "settings_nav_data_backup"
                        )

                        SettingsCategoryRailRow(
                            icon = Icons.Rounded.SystemUpdate,
                            title = if (isAr) "التحديثات وحول" else "Updates & About",
                            valueSummary = "v${updateUiState.installedVersionName}",
                            selected = selectedTabletCategory == SettingsCategory.UPDATES_AND_ABOUT,
                            badgeLabel = if (updateUiState.availableManifest != null) (if (isAr) "تحديث" else "Update") else null,
                            badgeTone = ScholarBadgeTone.PRIMARY,
                            onClick = { selectedTabletCategory = SettingsCategory.UPDATES_AND_ABOUT },
                            testTag = "settings_nav_updates"
                        )
                    }
                }

                VerticalDivider(
                    thickness = 0.75.dp,
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                )

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .verticalScroll(rememberScrollState())
                        .padding(ScholarSpacing.xl),
                    contentAlignment = Alignment.TopCenter
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 800.dp),
                        verticalArrangement = Arrangement.spacedBy(ScholarSpacing.lg)
                    ) {
                        when (selectedTabletCategory) {
                            SettingsCategory.ACCOUNT -> SettingsAccountDetailContent(
                                strings = strings,
                                language = language,
                                isSignedIn = isSignedIn,
                                userEmail = userEmail,
                                backupUiState = backupUiState,
                                onOpenAccountClick = onOpenAccountClick,
                                onClaimLocalForNewAccount = onClaimLocalForNewAccount,
                                onDismissAccountSwitchNotice = onDismissAccountSwitchNotice
                            )
                            SettingsCategory.APPEARANCE -> SettingsAppearanceAndLanguageCard(
                                language = language,
                                isDarkTheme = isDarkTheme,
                                keepScreenOn = keepScreenOn,
                                onSelectTheme = onSelectTheme,
                                onOpenLanguageSheet = { showLanguageSheet = true },
                                onToggleKeepScreenOn = onToggleKeepScreenOn,
                                languageSummary = unifiedLanguageSummary
                            )
                            SettingsCategory.ECOSYSTEM_AND_READER -> SettingsEcosystemAndReaderContent(
                                language = language,
                                notificationPrefs = notificationPrefs,
                                readerPrefs = readerPrefs,
                                onUpdateNotificationPrefs = onUpdateNotificationPrefs,
                                onUpdateReaderPrefs = onUpdateReaderPrefs,
                                onRequestNotificationPermission = onRequestNotificationPermission
                            )
                            SettingsCategory.AI_MEMORY -> SettingsAiMemoryContent(
                                language = language,
                                hasActiveGlobalMemory = hasActiveGlobalMemory,
                                globalInstructionsPreview = globalAiMemory.globalInstructions,
                                onOpenAiMemoryClick = { showAiMemoryDialog = true }
                            )
                            SettingsCategory.PEN_SETTINGS -> PenSettingsScreen(
                                language = language,
                                settings = handwritingSettings,
                                onUpdateSettings = onUpdateHandwritingSettings,
                                onBack = null,
                                useInternalScroll = false
                            )
                            SettingsCategory.DATA_AND_BACKUP -> SettingsDataAndBackupContent(
                                strings = strings,
                                language = language,
                                subjectCount = subjectCount,
                                totalActiveDocsCount = totalActiveDocsCount,
                                trashedDocsCount = trashedDocsCount,
                                totalStorageBytes = totalStorageBytes,
                                backupUiState = backupUiState,
                                onOpenAccountClick = onOpenAccountClick,
                                onConnectGoogleDrive = onConnectGoogleDrive,
                                onDisconnectGoogleDrive = onDisconnectGoogleDrive,
                                onBackupNow = onBackupNow,
                                onRefreshBackupHistory = onRefreshBackupHistory,
                                onRestoreSnapshot = onRestoreSnapshot,
                                onSetAutoBackupEnabled = onSetAutoBackupEnabled,
                                onSetWifiOnly = onSetWifiOnly,
                                onSetBackupFrequency = onSetBackupFrequency,
                                onClaimLocalForNewAccount = onClaimLocalForNewAccount,
                                onDismissAccountSwitchNotice = onDismissAccountSwitchNotice,
                                onDisconnectOneDrive = onDisconnectOneDrive
                            )
                            SettingsCategory.UPDATES_AND_ABOUT -> SettingsUpdatesAndAboutContent(
                                strings = strings,
                                language = language,
                                updateUiState = updateUiState,
                                onCheckForUpdatesClick = onCheckForUpdatesClick,
                                onOpenUpdateDialogClick = onOpenUpdateDialogClick,
                                onOpenConfigureEndpoint = { showUpdateEndpointDialog = true }
                            )
                        }
                    }
                }
            }
        } else if (activePhoneSubpage == SettingsCategory.PEN_SETTINGS) {
            PenSettingsScreen(
                language = language,
                settings = handwritingSettings,
                onUpdateSettings = onUpdateHandwritingSettings,
                onBack = { activePhoneSubpage = null }
            )
        } else if (activePhoneSubpage != null) {
            val currentPage = activePhoneSubpage!!
            val subpageTitle = when (currentPage) {
                SettingsCategory.ECOSYSTEM_AND_READER -> if (isAr) "الإشعارات والقارئ والأدوات" else "Notifications & Reader"
                SettingsCategory.AI_MEMORY -> if (isAr) "ذاكرة الذكاء الاصطناعي" else "AI Memory"
                SettingsCategory.PEN_SETTINGS -> if (isAr) "إعدادات القلم" else "Pen Settings"
                SettingsCategory.DATA_AND_BACKUP -> if (isAr) "البيانات والنسخ الاحتياطي" else "Data & Cloud Backup"
                SettingsCategory.UPDATES_AND_ABOUT -> if (isAr) "التحديثات وحول التطبيق" else "Updates & About"
                SettingsCategory.ACCOUNT -> if (isAr) "الحساب" else "Account"
                SettingsCategory.APPEARANCE -> if (isAr) "المظهر واللغة" else "Appearance"
            }

            Column(modifier = Modifier.fillMaxSize()) {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    border = studioHairlineBorder(0.6f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        IconButton(
                            onClick = { activePhoneSubpage = null },
                            modifier = Modifier
                                .size(ScholarSizes.minTouchTarget)
                                .testTag("settings_subpage_back_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = if (isAr) "العودة" else "Back"
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = strings.settingsTitle,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = subpageTitle,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = ScholarSpacing.md, vertical = ScholarSpacing.md),
                    verticalArrangement = Arrangement.spacedBy(ScholarSpacing.md)
                ) {
                    when (currentPage) {
                        SettingsCategory.ECOSYSTEM_AND_READER -> SettingsEcosystemAndReaderContent(
                            language = language,
                            notificationPrefs = notificationPrefs,
                            readerPrefs = readerPrefs,
                            onUpdateNotificationPrefs = onUpdateNotificationPrefs,
                            onUpdateReaderPrefs = onUpdateReaderPrefs,
                            onRequestNotificationPermission = onRequestNotificationPermission
                        )
                        SettingsCategory.AI_MEMORY -> SettingsAiMemoryContent(
                            language = language,
                            hasActiveGlobalMemory = hasActiveGlobalMemory,
                            globalInstructionsPreview = globalAiMemory.globalInstructions,
                            onOpenAiMemoryClick = { showAiMemoryDialog = true }
                        )
                        SettingsCategory.DATA_AND_BACKUP -> SettingsDataAndBackupContent(
                            strings = strings,
                            language = language,
                            subjectCount = subjectCount,
                            totalActiveDocsCount = totalActiveDocsCount,
                            trashedDocsCount = trashedDocsCount,
                            totalStorageBytes = totalStorageBytes,
                            backupUiState = backupUiState,
                            onOpenAccountClick = onOpenAccountClick,
                            onConnectGoogleDrive = onConnectGoogleDrive,
                            onDisconnectGoogleDrive = onDisconnectGoogleDrive,
                            onBackupNow = onBackupNow,
                            onRefreshBackupHistory = onRefreshBackupHistory,
                            onRestoreSnapshot = onRestoreSnapshot,
                            onSetAutoBackupEnabled = onSetAutoBackupEnabled,
                            onSetWifiOnly = onSetWifiOnly,
                            onSetBackupFrequency = onSetBackupFrequency,
                            onClaimLocalForNewAccount = onClaimLocalForNewAccount,
                            onDismissAccountSwitchNotice = onDismissAccountSwitchNotice,
                            onDisconnectOneDrive = onDisconnectOneDrive
                        )
                        SettingsCategory.UPDATES_AND_ABOUT -> SettingsUpdatesAndAboutContent(
                            strings = strings,
                            language = language,
                            updateUiState = updateUiState,
                            onCheckForUpdatesClick = onCheckForUpdatesClick,
                            onOpenUpdateDialogClick = onOpenUpdateDialogClick,
                            onOpenConfigureEndpoint = { showUpdateEndpointDialog = true }
                        )
                        else -> Unit
                    }
                    Spacer(Modifier.height(ScholarSpacing.lg))
                }
            }
        } else {
            // Phone Overview Hub
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = ScholarSpacing.md, vertical = ScholarSpacing.md),
                verticalArrangement = Arrangement.spacedBy(ScholarSpacing.lg)
            ) {
                Text(
                    text = strings.settingsTitle,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )

                if (backupUiState.lastBackupError.isNotBlank() || updateUiState.availableManifest != null) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (backupUiState.lastBackupError.isNotBlank()) {
                            Surface(
                                shape = RoundedCornerShape(ScholarRadius.md),
                                color = MaterialTheme.colorScheme.errorContainer,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.4f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        Icons.Rounded.ErrorOutline,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.error
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = if (isAr) "تنبيه النسخ الاحتياطي" else "Backup Attention Needed",
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onErrorContainer
                                        )
                                        Text(
                                            text = backupUiState.lastBackupError,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onErrorContainer,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Button(
                                        onClick = { activePhoneSubpage = SettingsCategory.DATA_AND_BACKUP },
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                        modifier = Modifier.heightIn(min = ScholarSizes.minTouchTarget)
                                    ) {
                                        Text(if (isAr) "مراجعة" else "Inspect", style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                        }

                        updateUiState.availableManifest?.let { manifest ->
                            Surface(
                                shape = RoundedCornerShape(ScholarRadius.md),
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        Icons.Rounded.SystemUpdate,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = if (isAr) "تحديث v${manifest.versionName} متاح" else "Update v${manifest.versionName} Ready",
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = if (isAr) "اضغط لعرض التفاصيل والتثبيت" else "Tap to review release notes & install",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Button(
                                        onClick = onOpenUpdateDialogClick,
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                        modifier = Modifier.heightIn(min = ScholarSizes.minTouchTarget)
                                    ) {
                                        Text(if (isAr) "عرض" else "View", style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                        }
                    }
                }

                // 1. Unified Single Account Section
                SettingsAccountDetailContent(
                    strings = strings,
                    language = language,
                    isSignedIn = isSignedIn,
                    userEmail = userEmail,
                    backupUiState = backupUiState,
                    onOpenAccountClick = onOpenAccountClick,
                    onClaimLocalForNewAccount = onClaimLocalForNewAccount,
                    onDismissAccountSwitchNotice = onDismissAccountSwitchNotice
                )

                // 2. Essential Quick Display Controls
                SettingsAppearanceAndLanguageCard(
                    language = language,
                    isDarkTheme = isDarkTheme,
                    keepScreenOn = keepScreenOn,
                    onSelectTheme = onSelectTheme,
                    onOpenLanguageSheet = { showLanguageSheet = true },
                    onToggleKeepScreenOn = onToggleKeepScreenOn,
                    languageSummary = unifiedLanguageSummary
                )

                // 3. Organized Category Drilldowns
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    ScholarSectionHeader(
                        title = if (isAr) "المزيد" else "More"
                    )

                    SettingsCategoryRailRow(
                        icon = Icons.Rounded.NotificationsActive,
                        title = if (isAr) "الإشعارات والقارئ والأدوات" else "Notifications & Reader",
                        valueSummary = if (isAr) "التنبيهات وإعدادات القراءة والودجات" else "Alerts, reader defaults & widgets",
                        selected = false,
                        onClick = { activePhoneSubpage = SettingsCategory.ECOSYSTEM_AND_READER },
                        testTag = "settings_category_ecosystem_reader"
                    )

                    SettingsCategoryRailRow(
                        icon = Icons.Rounded.Psychology,
                        title = if (isAr) "ذاكرة الذكاء الاصطناعي" else "AI Memory",
                        valueSummary = if (hasActiveGlobalMemory) {
                            if (isAr) "تعليمات مخصصة وملاحظات" else "Instructions & notes"
                        } else {
                            if (isAr) "متوقفة" else "Paused"
                        },
                        selected = false,
                        onClick = { activePhoneSubpage = SettingsCategory.AI_MEMORY },
                        testTag = "settings_category_ai_memory"
                    )

                    SettingsCategoryRailRow(
                        icon = Icons.Rounded.Draw,
                        title = if (isAr) "إعدادات القلم" else "Pen Settings",
                        valueSummary = if (handwritingSettings.palmRejectionStylusOnly) {
                            if (isAr) "الحساسية ورفض راحة اليد" else "Sensitivity & palm rejection"
                        } else {
                            if (isAr) "الحساسية والاختصارات" else "Sensitivity & shortcuts"
                        },
                        selected = false,
                        onClick = { activePhoneSubpage = SettingsCategory.PEN_SETTINGS },
                        testTag = "settings_category_pen_settings"
                    )

                    SettingsCategoryRailRow(
                        icon = Icons.Rounded.Backup,
                        title = if (isAr) "التخزين والنسخ الاحتياطي" else "Data, Storage & Cloud Backup",
                        valueSummary = buildString {
                            append("$totalActiveDocsCount ").append(if (isAr) "ملف" else "docs")
                            append(" ($storageFormatted)")
                            append(" • ").append(if (isAr) execBackupStatus.labelAr else execBackupStatus.labelEn)
                        },
                        selected = false,
                        badgeLabel = if (execBackupStatus.isPositive) {
                            if (isAr) "محمي" else "Protected"
                        } else {
                            if (isAr) execBackupStatus.labelAr else execBackupStatus.labelEn
                        },
                        badgeTone = if (execBackupStatus.isPositive) ScholarBadgeTone.SUCCESS else ScholarBadgeTone.NEUTRAL,
                        onClick = { activePhoneSubpage = SettingsCategory.DATA_AND_BACKUP },
                        testTag = "settings_category_data_backup"
                    )

                    SettingsCategoryRailRow(
                        icon = Icons.Rounded.SystemUpdate,
                        title = if (isAr) "التحديثات وحول التطبيق" else "Updates & About",
                        valueSummary = if (isAr) {
                            "الإصدار المثبت v${updateUiState.installedVersionName}"
                        } else {
                            "Installed v${updateUiState.installedVersionName} (${updateUiState.installedVersionCode})"
                        },
                        selected = false,
                        badgeLabel = if (updateUiState.availableManifest != null) {
                            if (isAr) "تحديث جديد" else "Update Ready"
                        } else {
                            "v${updateUiState.installedVersionName}"
                        },
                        badgeTone = if (updateUiState.availableManifest != null) ScholarBadgeTone.PRIMARY else ScholarBadgeTone.NEUTRAL,
                        onClick = { activePhoneSubpage = SettingsCategory.UPDATES_AND_ABOUT },
                        testTag = "settings_category_updates_about"
                    )
                }

                Spacer(Modifier.height(ScholarSpacing.lg))
            }
        }
    }

    if (showLanguageSheet) {
        LanguageSelectionBottomSheet(
            currentLanguage = language,
            initialAcademicConfig = academicLangConfig,
            onSaveLanguage = onSetLanguage,
            onSaveAcademicConfig = { updated ->
                academicLangConfig = updated
                academicLangRefreshTick++
            },
            onDismiss = { showLanguageSheet = false }
        )
    }

    if (showAiMemoryDialog) {
        val activeMemDoc = remember(selectedMemoryPdfId, availableDocuments) {
            availableDocuments.firstOrNull { it.id == selectedMemoryPdfId }
                ?: availableDocuments.firstOrNull()
        }
        androidx.compose.runtime.LaunchedEffect(activeMemDoc?.id, selectedMemoryPdfId) {
            if (activeMemDoc != null && activeMemDoc.id != selectedMemoryPdfId) {
                onSelectMemoryPdfId(activeMemDoc.id)
            }
        }
        AiMemorySheetDialog(
            language = language,
            globalMemory = globalAiMemory,
            activePdfFileId = activeMemDoc?.id,
            activePdfFileName = activeMemDoc?.displayName,
            currentPdfPageNumber = activeMemDoc?.lastReadPage?.coerceAtLeast(1) ?: 1,
            documentMemory = selectedDocumentAiMemory,
            onUpdateGlobalMemory = onUpdateGlobalAiMemory,
            onUpdateDocumentMemory = { instructions, isEnabled ->
                activeMemDoc?.let { doc ->
                    onUpdateDocumentAiMemory(doc.id, doc.subjectId, instructions, isEnabled)
                }
            },
            onAddDocumentNote = { title, content, pageHint ->
                activeMemDoc?.let { doc ->
                    onAddDocumentMemoryNote(doc.id, doc.subjectId, title, content, pageHint)
                }
            },
            onDeleteDocumentNote = { noteId ->
                activeMemDoc?.let { doc ->
                    onDeleteDocumentMemoryNote(doc.id, doc.subjectId, noteId)
                }
            },
            onDismiss = { showAiMemoryDialog = false }
        )
    }

    if (showUpdateEndpointDialog) {
        ConfigureUpdateEndpointDialog(
            currentEndpoint = updateUiState.configuredManifestEndpoint,
            language = language,
            onSaveEndpoint = onSaveCustomUpdateEndpoint,
            onDismiss = { showUpdateEndpointDialog = false }
        )
    }
}
