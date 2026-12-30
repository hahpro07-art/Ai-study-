package com.example.ui.screens

import com.example.ui.components.KnowraAlert as AlertDialog
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.*
import com.example.ui.components.ReaderIcons
import com.example.ui.components.readerSurface
import com.example.ui.components.readerEntrance
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import kotlinx.coroutines.launch
import com.example.data.backup.BackupFrequency
import com.example.data.backup.BackupSnapshotEntry
import com.example.data.backup.CloudBackupUiState
import com.example.data.backup.ConflictResolutionStrategy
import com.example.core.ThemePreference
import com.example.data.update.UpdateUiState
import com.example.domain.ai.GlobalAiMemoryConfig
import com.example.domain.pdf.HandwritingToolSettings
import com.example.ui.components.AiMemorySheetDialog
import com.example.ui.components.ConfigureUpdateEndpointDialog
import com.example.ui.components.ScholarBadgeTone
import com.example.ui.components.settings.LanguageSelectionBottomSheet
import com.example.ui.components.settings.SettingsAccountDetailContent
import com.example.ui.components.settings.SettingsAppearanceAndLanguageCard
import com.example.ui.components.settings.SettingsCategory
import com.example.ui.components.settings.SettingsCategoryRailRow
import com.example.ui.components.settings.SettingsDataAndBackupContent
import com.example.ui.components.settings.SettingsEcosystemAndReaderContent
import com.example.ui.components.settings.SettingsUpdatesAndAboutContent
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
    onUpdateGlobalAiMemory: (GlobalAiMemoryConfig) -> Unit = {},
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
    onEditSnapshot: (String, String?, (Boolean) -> Unit) -> Unit = { _, _, done -> done(false) },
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
    val scope = rememberCoroutineScope()
    val prefsRepo = remember(context) { PreferencesRepository(context.applicationContext) }
    var followSystem by remember { mutableStateOf(false) }
    var academicLanguageConfig by remember { mutableStateOf(AcademicLanguageConfig()) }
    LaunchedEffect(prefsRepo, language) {
        followSystem = prefsRepo.followsSystemLanguage()
        academicLanguageConfig = runCatching { prefsRepo.getAcademicLanguageConfigNow() }
            .getOrDefault(AcademicLanguageConfig())
    }
    var showLanguageSheet by remember { mutableStateOf(false) }
    var showAiMemoryDialog by remember { mutableStateOf(false) }
    var showUpdateEndpointDialog by remember { mutableStateOf(false) }
    var selectedTabletCategory by rememberSaveable { mutableStateOf(SettingsCategory.DATA_AND_BACKUP) }
    var activePhoneSubpage by rememberSaveable { mutableStateOf<SettingsCategory?>(null) }

    val hasActiveGlobalMemory = globalAiMemory.globalMemoryEnabled && globalAiMemory.globalInstructions.isNotBlank()

    val themeSummaryLabel = if (isDarkTheme) {
        if (isAr) "داكن" else "Dark"
    } else {
        if (isAr) "فاتح" else "Light"
    }

    if (activePhoneSubpage != null) {
        BackHandler { activePhoneSubpage = null }
    }

    val accountAndBackup: @Composable () -> Unit = {
        Column(verticalArrangement = Arrangement.spacedBy(ScholarSpacing.md)) {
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
            SettingsDataAndBackupContent(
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
                onEditSnapshot = onEditSnapshot,
                onRestoreSnapshot = onRestoreSnapshot,
                onSetAutoBackupEnabled = onSetAutoBackupEnabled,
                onSetWifiOnly = onSetWifiOnly,
                onSetBackupFrequency = onSetBackupFrequency,
                onClaimLocalForNewAccount = onClaimLocalForNewAccount,
                onDismissAccountSwitchNotice = onDismissAccountSwitchNotice,
                onDisconnectOneDrive = onDisconnectOneDrive
            )
        }
    }

    val appearance: @Composable () -> Unit = {
        Column(verticalArrangement = Arrangement.spacedBy(ScholarSpacing.md)) {
            SettingsAppearanceAndLanguageCard(
                language = language,
                isDarkTheme = isDarkTheme,
                keepScreenOn = keepScreenOn,
                onSelectTheme = onSelectTheme,
                onOpenLanguageSheet = { showLanguageSheet = true },
                onToggleKeepScreenOn = onToggleKeepScreenOn
            )
            com.example.ui.components.settings.NightReadingSetting(language, readerPrefs, onUpdateReaderPrefs)
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        val isWideTablet = maxWidth >= 840.dp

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
                            title = if (isAr) "الحساب والنسخ الاحتياطي" else "Account & backup",
                            valueSummary = if (isSignedIn) userEmail.orEmpty() else strings.signInWithGoogle,
                            selected = selectedTabletCategory == SettingsCategory.DATA_AND_BACKUP,
                            badgeLabel = if (isSignedIn) (if (isAr) "متصل" else "Signed In") else null,
                            badgeTone = ScholarBadgeTone.SUCCESS,
                            onClick = { selectedTabletCategory = SettingsCategory.DATA_AND_BACKUP },
                            testTag = "settings_nav_account"
                        )

                        SettingsCategoryRailRow(
                            icon = ReaderIcons.PencilLine,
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
                            title = if (isAr) "المظهر واللغات" else if (language == AppLanguage.EN) "Appearance & languages" else strings.settingsAppearanceSection,
                            valueSummary = "$themeSummaryLabel • ${language.nativeName}",
                            selected = selectedTabletCategory == SettingsCategory.APPEARANCE,
                            onClick = { selectedTabletCategory = SettingsCategory.APPEARANCE },
                            testTag = "settings_nav_appearance"
                        )

                        SettingsCategoryRailRow(
                            icon = ReaderIcons.Bell,
                            title = if (isAr) "الإشعارات" else "Notifications",
                            valueSummary = if (notificationPrefs.examRemindersEnabled) (if (isAr) "مفعلة" else "On") else (if (isAr) "متوقفة" else "Off"),
                            selected = selectedTabletCategory == SettingsCategory.NOTIFICATIONS,
                            onClick = { selectedTabletCategory = SettingsCategory.NOTIFICATIONS },
                            testTag = "settings_nav_ecosystem_reader"
                        )

                        SettingsCategoryRailRow(
                            icon = ReaderIcons.BrainCircuit,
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
                        GeminiKeySetting(prefsRepo, isAr, userEmail)

                        SettingsCategoryRailRow(
                            icon = ReaderIcons.Update,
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
                            .widthIn(max = 800.dp).readerEntrance(selectedTabletCategory),
                        verticalArrangement = Arrangement.spacedBy(ScholarSpacing.lg)
                    ) {
                        when (selectedTabletCategory) {
                            SettingsCategory.APPEARANCE -> appearance()
                            SettingsCategory.NOTIFICATIONS -> SettingsEcosystemAndReaderContent(
                                language = language,
                                notificationPrefs = notificationPrefs,
                                onUpdateNotificationPrefs = onUpdateNotificationPrefs,
                                onRequestNotificationPermission = onRequestNotificationPermission
                            )
                            SettingsCategory.AI_MEMORY -> AiMemorySheetDialog(
                                language = language, globalMemory = globalAiMemory,
                                onUpdateGlobalMemory = onUpdateGlobalAiMemory, onDismiss = {}, embedded = true
                            )
                            SettingsCategory.PEN_SETTINGS -> PenSettingsScreen(
                                language = language,
                                settings = handwritingSettings,
                                onUpdateSettings = onUpdateHandwritingSettings,
                                onBack = null
                            )
                            SettingsCategory.DATA_AND_BACKUP -> accountAndBackup()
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
                SettingsCategory.NOTIFICATIONS -> if (isAr) "الإشعارات" else "Notifications"
                SettingsCategory.AI_MEMORY -> if (isAr) "ذاكرة الذكاء الاصطناعي" else "AI Memory"
                SettingsCategory.PEN_SETTINGS -> if (isAr) "إعدادات القلم" else "Pen Settings"
                SettingsCategory.DATA_AND_BACKUP -> if (isAr) "الحساب والنسخ الاحتياطي" else "Account & backup"
                SettingsCategory.UPDATES_AND_ABOUT -> if (isAr) "التحديثات وحول التطبيق" else "Updates & About"
                SettingsCategory.APPEARANCE -> if (isAr) "المظهر واللغات" else if (language == AppLanguage.EN) "Appearance" else strings.settingsAppearanceSection
            }

            Column(modifier = Modifier.fillMaxSize().readerEntrance(currentPage)) {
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
                        SettingsCategory.NOTIFICATIONS -> SettingsEcosystemAndReaderContent(
                            language = language,
                            notificationPrefs = notificationPrefs,
                            onUpdateNotificationPrefs = onUpdateNotificationPrefs,
                            onRequestNotificationPermission = onRequestNotificationPermission
                        )
                        SettingsCategory.AI_MEMORY -> Unit
                        SettingsCategory.APPEARANCE -> appearance()
                        SettingsCategory.DATA_AND_BACKUP -> accountAndBackup()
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

                SettingsCategoryRailRow(
                    icon = Icons.Rounded.AccountCircle,
                    title = if (isAr) "الحساب والنسخ الاحتياطي" else "Account & backup",
                    valueSummary = if (isSignedIn) userEmail.orEmpty() else strings.signInWithGoogle,
                    selected = false,
                    onClick = { activePhoneSubpage = SettingsCategory.DATA_AND_BACKUP },
                    testTag = "settings_category_data_backup"
                )
                SettingsCategoryRailRow(
                    icon = if (isDarkTheme) Icons.Rounded.DarkMode else Icons.Rounded.LightMode,
                    title = if (isAr) "المظهر واللغات" else if (language == AppLanguage.EN) "Appearance & languages" else strings.settingsAppearanceSection,
                    valueSummary = "$themeSummaryLabel • ${language.nativeName}",
                    selected = false,
                    onClick = { activePhoneSubpage = SettingsCategory.APPEARANCE },
                    testTag = "settings_category_appearance"
                )

                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SettingsCategoryRailRow(
                        icon = ReaderIcons.Bell,
                        title = if (isAr) "الإشعارات" else "Notifications",
                        valueSummary = if (notificationPrefs.examRemindersEnabled) (if (isAr) "مفعلة" else "On") else (if (isAr) "متوقفة" else "Off"),
                        selected = false,
                        onClick = { activePhoneSubpage = SettingsCategory.NOTIFICATIONS },
                        testTag = "settings_category_ecosystem_reader"
                    )

                    SettingsCategoryRailRow(
                        icon = ReaderIcons.BrainCircuit,
                        title = if (isAr) "ذاكرة الذكاء الاصطناعي" else "AI Memory",
                        valueSummary = if (hasActiveGlobalMemory) {
                            if (isAr) "تعليمات مخصصة وملاحظات" else "Instructions & notes"
                        } else {
                            if (isAr) "متوقفة" else "Paused"
                        },
                        selected = false,
                        onClick = { showAiMemoryDialog = true },
                        testTag = "settings_category_ai_memory"
                    )
                    GeminiKeySetting(prefsRepo, isAr, userEmail)

                    SettingsCategoryRailRow(
                        icon = ReaderIcons.PencilLine,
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
                        icon = ReaderIcons.Update,
                        title = if (isAr) "التحديثات وحول التطبيق" else "Updates & About",
                        valueSummary = "v${updateUiState.installedVersionName}",
                        selected = false,
                        badgeLabel = if (updateUiState.availableManifest != null) (if (isAr) "تحديث" else "Update") else null,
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
            currentLanguage = if (followSystem) AppLanguage.SYSTEM else language,
            initialAcademicConfig = academicLanguageConfig,
            onSaveLanguage = { followSystem = it == AppLanguage.SYSTEM; onSetLanguage(it) },
            onSaveAcademicConfig = { nextConfig ->
                academicLanguageConfig = nextConfig
                scope.launch {
                    prefsRepo.setAcademicLanguageConfig(nextConfig)
                }
            },
            onDismiss = { showLanguageSheet = false }
        )
    }

    if (showAiMemoryDialog) {
        AiMemorySheetDialog(
            language = language,
            globalMemory = globalAiMemory,
            onUpdateGlobalMemory = onUpdateGlobalAiMemory,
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


@Composable
private fun GeminiKeySetting(repo: PreferencesRepository, ar: Boolean, account: String?) {
    val owner = remember(account, repo) { repo.manualOwner() }
    var active by remember(owner) { mutableStateOf(false) }
    var open by remember(owner) { mutableStateOf(false) }
    LaunchedEffect(owner) { active = repo.hasManualKey() }
    SettingsCategoryRailRow(
        icon = ReaderIcons.KeyRound,
        title = if (ar) "مفتاح Gemini API" else "Gemini API key",
        valueSummary = if (active) (if (ar) "مفتاح شخصي مفعّل" else "Personal key active") else "Firebase AI Logic",
        selected = false, onClick = { open = true }, testTag = "settings_gemini_key"
    )
    if (!open) return
    val scope = rememberCoroutineScope()
    var draft by remember(owner) { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf("") }
    fun applyKey(value: String) {
        busy = true
        notice = ""
        scope.launch {
            try {
                if (value.isNotEmpty()) {
                    if (value.length !in 10..512 || value.any { it.isWhitespace() || it in ",;" } ||
                        com.example.core.SecureLocalKeyCipher.isEncrypted(value)) {
                        notice = if (ar) "أدخل مفتاحًا واحدًا صالحًا" else "Enter one valid key"
                        return@launch
                    }
                    val test = com.example.data.ai.GeminiDirectRestClient.testApiKey(value)
                    if (test.isFailure) {
                        val code = (test.exceptionOrNull() as? com.example.data.ai.GeminiApiHttpException)?.statusCode
                        notice = when (code) {
                            400, 401, 403 -> if (ar) "تحقق من المفتاح وصلاحيات Gemini" else "Check your key and Gemini permissions"
                            429 -> if (ar) "بلغت حد الاستخدام. حاول لاحقًا" else "Rate limit reached. Try later"
                            else -> if (ar) "تعذّر التحقق. افحص الاتصال وحاول مجددًا" else "Could not verify. Check your connection and retry"
                        }
                        return@launch
                    }
                }
                repo.changeManualKey(value, owner)
                active = value.isNotEmpty()
                draft = ""
                open = false
            } catch (cancel: kotlinx.coroutines.CancellationException) {
                throw cancel
            } catch (_: Exception) {
                notice = if (ar) "تعذّر حفظ التغيير بأمان" else "Could not save securely"
            } finally { busy = false }
        }
    }
    AlertDialog(
        shape = androidx.compose.foundation.shape.RoundedCornerShape(24.dp),
        onDismissRequest = { if (!busy) open = false },
        containerColor = readerSurface,
        tonalElevation = 0.dp,
        icon = { androidx.compose.material3.Icon(ReaderIcons.KeyRound, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(32.dp)) },
        title = { Text(if (ar) "مفتاح Gemini API" else "Gemini API key", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(Modifier.readerEntrance(owner).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                androidx.compose.material3.Surface(
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = .48f),
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp)
                ) {
                    Text(if (active) (if (ar) "المفتاح الشخصي مفعّل" else "Personal key active")
                        else (if (ar) "حاليًا تستخدم Firebase AI Logic" else "Currently using Firebase AI Logic"),
                        modifier = Modifier.fillMaxWidth().padding(14.dp), style = MaterialTheme.typography.labelLarge)
                }
                androidx.compose.material3.OutlinedTextField(
                    modifier = Modifier.fillMaxWidth(),
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp),
                    value = draft, onValueChange = { draft = it.take(513) }, singleLine = true, enabled = !busy,
                    label = { Text(if (ar) "ألصق مفتاحك هنا" else "Paste your key") },
                    visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                        keyboardType = androidx.compose.ui.text.input.KeyboardType.Password
                    )
                )
                Text(if (ar) "محفوظ على هذا الجهاز فقط. تُحسب الطلبات على مفتاحك." else
                    "Stored on this device only. Requests use your key’s quota.", style = MaterialTheme.typography.bodySmall)
                if (notice.isNotEmpty()) Text(notice, color = MaterialTheme.colorScheme.error)
                if (active) androidx.compose.material3.TextButton(enabled = !busy, onClick = { applyKey("") }) {
                    Text(if (ar) "حذف المفتاح والعودة إلى Firebase" else "Remove key and use Firebase")
                }
            }
        },
        confirmButton = {
            androidx.compose.material3.Button(modifier = Modifier.fillMaxWidth(), enabled = draft.isNotBlank() && !busy, onClick = { applyKey(draft.trim()) }) {
                if (busy) androidx.compose.material3.CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                else Text(if (ar) "تحقق وحفظ" else "Verify & save")
            }
        },
        dismissButton = { androidx.compose.material3.TextButton(enabled = !busy, onClick = { open = false }) {
            Text(if (ar) "إلغاء" else "Cancel")
        } }
    )
}
