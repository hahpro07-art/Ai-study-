package com.example

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.WindowManager
import androidx.core.content.ContextCompat
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.FolderCopy
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.CircleShape
import com.example.ui.theme.studioHairlineBorder
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.core.AppLanguage
import com.example.core.AppPreferences
import com.example.core.NetworkMonitor
import com.example.core.PreferencesRepository
import com.example.core.ThemePreference
import com.example.core.configureAppCheck
import com.example.core.stringsFor
import com.example.data.HybridStudyRepository
import com.example.data.ai.StudyAiService
import com.example.data.backup.DriveAuthOutcome
import com.example.data.backup.ScholarAIBackupManager
import com.example.data.local.AiUsageLogEntity
import com.example.data.local.PdfAnnotationRepository
import com.example.data.local.PdfFileEntity
import com.example.data.local.PdfStorageManager
import com.example.data.local.StudyLocalDatabase
import com.example.data.remote.StudyCloudRepository
import androidx.lifecycle.lifecycleScope
import com.example.data.remote.InteractiveAuthUiState
import com.example.data.remote.StudySubject
import com.example.data.remote.attemptAutoSignIn
import com.example.data.remote.logAuthStage9Propagated
import com.example.data.remote.onGoogleSignInClicked
import com.example.data.remote.signOutUser
import com.example.domain.pdf.NativePdfTextExtractor
import kotlinx.coroutines.flow.first
import com.example.domain.pdf.PdfIngestionEngine
import com.example.domain.pdf.PdfPageRenderer
import com.example.domain.study.Sm2Scheduler
import com.example.ui.components.AccountSignInDialog
import com.example.ui.components.PickSubjectForPdfDialog
import com.example.ui.components.SubjectEditorDialog
import com.example.ui.screens.HomeworkSolverScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.StudyToolsScreen
import com.example.ui.screens.SubjectWorkspaceScreen
import com.example.ui.theme.StudyCompanionTheme
import com.example.ui.viewmodel.DataUiState
import com.example.ui.viewmodel.StudyAppViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

private enum class AppNavTab { LIBRARY, SOLVER, SETTINGS }

private val MULTI_FORMAT_MIME_TYPES = arrayOf(
    "application/pdf",
    "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
    "application/vnd.openxmlformats-officedocument.presentationml.presentation",
    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
    "application/epub+zip",
    "text/plain",
    "image/*"
)

private val PDF_ONLY_MIME_TYPES = arrayOf("application/pdf")

private val OFFICE_AND_EPUB_MIME_TYPES = arrayOf(
    "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
    "application/vnd.openxmlformats-officedocument.presentationml.presentation",
    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
    "application/epub+zip",
    "application/msword",
    "application/vnd.ms-powerpoint",
    "application/vnd.ms-excel",
    "text/plain"
)

class MainActivity : ComponentActivity() {
    internal val pendingTaskNavigationIntent = kotlinx.coroutines.flow.MutableStateFlow<Intent?>(null)
    internal val pendingEcosystemIntent = kotlinx.coroutines.flow.MutableStateFlow<Intent?>(null)
    @Volatile
    private var lastStylusScanMs: Long = 0L
    @Volatile
    private var lastReceiverBindMs: Long = 0L
    @Volatile
    private var lastHwSettingsReadMs: Long = 0L
    @Volatile
    private var lastMotionTelemetrySampleMs: Long = 0L
    private var lastObservedStylusToolType: Int = -1

    @Volatile
    internal var activePageRenderer: PdfPageRenderer? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        com.example.core.PerformanceMonitor.markAppProcessCreate()
        super.onCreate(savedInstanceState)

        // STEP 1: Mandatory App Check configuration with launch Intent before UI/ViewModels
        configureAppCheck(this, intent)

        // Initialize WIP feature flags (isolated off by default; persisted only in debug builds)
        com.example.core.FeatureFlags.init(this)

        // Capture background notification deep-link if launched from a task notification
        captureTaskNavigationIntentIfPresent(intent)

        // Initialize honest stylus device telemetry (Huawei MatePad / Samsung / Xiaomi / etc.)
        com.example.domain.pdf.StylusHardwareEventBus.initDeviceInfo(
            manufacturer = Build.MANUFACTURER.orEmpty(),
            brand = Build.BRAND.orEmpty(),
            model = Build.MODEL.orEmpty()
        )

        enableEdgeToEdge()
        applyImmersiveSystemBars()

        setContent {
            StudyCompanionRoot()
        }
    }

    internal fun applyImmersiveSystemBars() {
        androidx.core.view.WindowCompat.setDecorFitsSystemWindows(window, false)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        val controller = androidx.core.view.WindowCompat.getInsetsController(window, window.decorView)
        controller.systemBarsBehavior =
            androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(androidx.core.view.WindowInsetsCompat.Type.systemBars())
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (com.example.core.hasAppCheckDebugTokenExtra(intent)) {
            configureAppCheck(this, intent)
        }
        captureTaskNavigationIntentIfPresent(intent)
    }

    private fun captureTaskNavigationIntentIfPresent(intent: Intent?) {
        if (intent == null) return
        val hasTaskExtras = !intent.getStringExtra(
            com.example.domain.background.BackgroundTaskNotificationHelper.EXTRA_OPEN_TASK_SUBJECT_ID
        ).isNullOrBlank()
        if (hasTaskExtras) {
            pendingTaskNavigationIntent.value = Intent(intent)
        }

        val action = intent.action
        val isIncomingDoc = action == Intent.ACTION_VIEW ||
            action == Intent.ACTION_SEND ||
            action == Intent.ACTION_SEND_MULTIPLE
        val isEcosystemDeepLink = com.example.domain.ecosystem.StudyDeepLinkContract.isDeepLinkIntent(intent)
        if (isIncomingDoc || isEcosystemDeepLink) {
            pendingEcosystemIntent.value = Intent(intent)
        }
    }

    private val stylusUiHandler = Handler(Looper.getMainLooper())
    internal var stylusDoubleTapEnabled: Boolean = true
    internal var stylusSecondaryUnbound: Boolean = true
    internal var customStylusDoubleTapKeyCode: Int = 0
    private var motionStylusPrimaryDown: Boolean = false
    private var motionStylusSecondaryDown: Boolean = false
    private var oemStylusBroadcastReceiver: BroadcastReceiver? = null

    private val stylusButtonController = com.example.domain.pdf.StylusHardwareButtonController(
        onEmitTrigger = { trigger ->
            com.example.domain.pdf.StylusHardwareEventBus.emit(trigger)
        },
        scheduleDelayed = { delayMs, action ->
            val runnable = Runnable { action() }
            stylusUiHandler.postDelayed(runnable, delayMs)
            ({ stylusUiHandler.removeCallbacks(runnable) })
        }
    )

    private var appWentToBackground: Boolean = false
    private var lastForegroundUpdateCheckMs: Long = 0L
    @Volatile
    internal var flushReadingPositionsCallback: (() -> Unit)? = null

    override fun onResume() {
        super.onResume()
        applyImmersiveSystemBars()
        registerOemStylusBroadcastReceiver(forceRebind = false)
        scanConnectedStylusDevices()
        val updateMgr = com.example.data.update.AppUpdateManager.getInstance(this)
        updateMgr.onActivityResumed(this)
        if (appWentToBackground) {
            appWentToBackground = false
            val nowMs = System.currentTimeMillis()
            if (nowMs - lastForegroundUpdateCheckMs >= 5_000L) {
                lastForegroundUpdateCheckMs = nowMs
                lifecycleScope.launch {
                    updateMgr.checkForUpdates(isManual = false, bypassThrottle = true)
                }
            }
        }
    }

    override fun onStop() {
        appWentToBackground = true
        flushReadingPositionsCallback?.invoke()
        super.onStop()
    }

    override fun onPause() {
        flushReadingPositionsCallback?.invoke()
        unregisterOemStylusBroadcastReceiver()
        super.onPause()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            applyImmersiveSystemBars()
            // Huawei Pencil Engine SDK requirement: HwStylusService routes BUTTON_DOUBLE_PRESSED to the
            // most recently registered focused window. Re-bind whenever window focus returns after a
            // Compose Dialog or DropdownMenu popup closes!
            registerOemStylusBroadcastReceiver(forceRebind = true)
            scanConnectedStylusDevices()
        }
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        @Suppress("DEPRECATION")
        val aggressive = level >= android.content.ComponentCallbacks2.TRIM_MEMORY_BACKGROUND ||
            level == android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL ||
            level == android.content.ComponentCallbacks2.TRIM_MEMORY_COMPLETE
        // Older devices still send the fine-grained running levels.
        @Suppress("DEPRECATION")
        val shouldTrim = aggressive ||
            level == android.content.ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN ||
            level == android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW ||
            level == android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_MODERATE
        if (shouldTrim) {
            com.example.domain.office.OfficeDocumentCache.trimMemory(aggressive = aggressive)
            val renderer = activePageRenderer
            if (renderer != null) {
                lifecycleScope.launch(kotlinx.coroutines.Dispatchers.IO) {
                    runCatching { renderer.trimMemory(aggressive = aggressive) }
                }
            }
        }
    }

    override fun onDestroy() {
        activePageRenderer = null
        unregisterOemStylusBroadcastReceiver()
        stylusButtonController.reset()
        stylusUiHandler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    /**
     * Registers Huawei M-Pencil (`com.huawei.stylus.action.BUTTON_DOUBLE_PRESSED`) & OEM stylus
     * double-tap system broadcast listeners using `RECEIVER_EXPORTED` so HarmonyOS / EMUI / MagicOS
     * system stylus events reach our active study canvas immediately!
     */
    private fun registerOemStylusBroadcastReceiver(forceRebind: Boolean = false) {
        val nowUptime = android.os.SystemClock.uptimeMillis()
        if (forceRebind && oemStylusBroadcastReceiver != null) {
            // Avoid synchronous Binder unregister/register stalls during rapid HarmonyOS M-Pencil
            // attach/detach HUD popups or transient focus changes (< 2.5s).
            if (nowUptime - lastReceiverBindMs < 2_500L) {
                return
            }
            unregisterOemStylusBroadcastReceiver()
        }
        val alreadyRegistered = oemStylusBroadcastReceiver != null
        if (!alreadyRegistered) {
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(context: Context?, intent: Intent?) {
                    val action = intent?.action ?: return
                    com.example.domain.pdf.StylusHardwareEventBus.reportHuaweiBroadcastReceived(action)
                    if (stylusDoubleTapEnabled) {
                        stylusButtonController.onDirectBarrelDoubleTap(android.os.SystemClock.uptimeMillis())
                    }
                }
            }
            val filter = IntentFilter().apply {
                addAction("com.huawei.stylus.action.BUTTON_DOUBLE_PRESSED")
                addAction("com.huawei.stylus.action.DOUBLE_CLICK")
                addAction("com.huawei.android.stylus.action.DOUBLE_CLICK")
                addAction("huawei.intent.action.STYLUS_DOUBLE_CLICK")
                addAction("com.huawei.stylus.penengine.ACTION_BUTTON_DOUBLE_PRESSED")
                addAction("com.hihonor.stylus.action.BUTTON_DOUBLE_PRESSED")
                addAction("com.hihonor.stylus.action.DOUBLE_CLICK")
                addAction("com.oppo.stylus.action.DOUBLE_CLICK")
                addAction("com.xiaomi.stylus.action.DOUBLE_CLICK")
                addAction("com.samsung.android.sdk.pen.action.PEN_BUTTON_DOUBLE_CLICK")
            }
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
                } else {
                    ContextCompat.registerReceiver(
                        this,
                        receiver,
                        filter,
                        ContextCompat.RECEIVER_EXPORTED
                    )
                }
                oemStylusBroadcastReceiver = receiver
                lastReceiverBindMs = nowUptime
            }
        }
        val isRegistered = oemStylusBroadcastReceiver != null
        // Read Settings.Global off the Main Thread and throttle to >= 8s to avoid IPC churn on pen detach/attach!
        if (nowUptime - lastHwSettingsReadMs >= 8_000L || lastHwSettingsReadMs == 0L) {
            lastHwSettingsReadMs = nowUptime
            val appCtx = applicationContext
            lifecycleScope.launch(Dispatchers.IO) {
                val hwSystemMode = runCatching {
                    Settings.Global.getInt(appCtx.contentResolver, "double_click_switch_mode", -1)
                }.getOrDefault(-1)
                com.example.domain.pdf.StylusHardwareEventBus.reportHuaweiBroadcastStatus(isRegistered, hwSystemMode)
            }
        }
    }

    private fun unregisterOemStylusBroadcastReceiver() {
        val receiver = oemStylusBroadcastReceiver ?: return
        runCatching { unregisterReceiver(receiver) }
        oemStylusBroadcastReceiver = null
    }

    private fun scanConnectedStylusDevices() {
        // Throttled (>= 8s) and off Main Thread so Huawei M-Pencil magnetic attach/detach or battery popups
        // never cause Binder/InputManager IPC stutters while reading PDFs or navigating.
        val now = android.os.SystemClock.uptimeMillis()
        if (now - lastStylusScanMs < 8_000L) return
        lastStylusScanMs = now
        lifecycleScope.launch(Dispatchers.IO) {
            val stylusNames = runCatching {
                InputDevice.getDeviceIds().toList().mapNotNull { id ->
                    val dev = InputDevice.getDevice(id) ?: return@mapNotNull null
                    val src = dev.sources
                    val isStylusSource = (src and InputDevice.SOURCE_STYLUS) == InputDevice.SOURCE_STYLUS ||
                        (src and InputDevice.SOURCE_BLUETOOTH_STYLUS) == InputDevice.SOURCE_BLUETOOTH_STYLUS
                    val name = dev.name.orEmpty()
                    val looksLikePen = name.contains("pencil", ignoreCase = true) ||
                        name.contains("stylus", ignoreCase = true) ||
                        name.contains("m-pen", ignoreCase = true) ||
                        name.contains("mpencil", ignoreCase = true) ||
                        name.contains("s-pen", ignoreCase = true) ||
                        name.contains("spen", ignoreCase = true)
                    if (isStylusSource || looksLikePen) name.ifBlank { "Stylus #$id" } else null
                }
            }.getOrDefault(emptyList())
            com.example.domain.pdf.StylusHardwareEventBus.reportConnectedStylusDevices(stylusNames)
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val code = event.keyCode
        val isSystemNavOrVolumeKey = code == KeyEvent.KEYCODE_BACK ||
            code == KeyEvent.KEYCODE_HOME ||
            code == KeyEvent.KEYCODE_VOLUME_UP ||
            code == KeyEvent.KEYCODE_VOLUME_DOWN ||
            code == KeyEvent.KEYCODE_POWER ||
            code == KeyEvent.KEYCODE_APP_SWITCH

        // Live Stylus Auto-Bind Capture Mode (learns ANY hardware stylus button keyCode emitted by tablet!)
        if (com.example.domain.pdf.StylusHardwareEventBus.isCapturingCustomBinding &&
            event.action == KeyEvent.ACTION_UP &&
            !isSystemNavOrVolumeKey
        ) {
            val label = "KeyEvent: ${KeyEvent.keyCodeToString(code)} (code=$code, scan=${event.scanCode})"
            com.example.domain.pdf.StylusHardwareEventBus.reportRawHardwareSignal(label, keyCode = code)
            return true
        }

        // User-learned custom stylus double-tap keyCode
        if (customStylusDoubleTapKeyCode > 0 && code == customStylusDoubleTapKeyCode) {
            com.example.domain.pdf.StylusHardwareEventBus.reportHardwareButtonEvent(
                "Custom KeyCode $code (${KeyEvent.keyCodeToString(code)})"
            )
            if (event.action == KeyEvent.ACTION_UP && stylusDoubleTapEnabled) {
                stylusButtonController.onDirectBarrelDoubleTap(event.eventTime)
            }
            return true
        }

        when (code) {
            KeyEvent.KEYCODE_STYLUS_BUTTON_PRIMARY -> {
                com.example.domain.pdf.StylusHardwareEventBus.reportHardwareButtonEvent("KEYCODE_STYLUS_BUTTON_PRIMARY")
                if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                    stylusButtonController.onPrimaryButtonDown(event.eventTime)
                    return true
                } else if (event.action == KeyEvent.ACTION_UP) {
                    stylusButtonController.onPrimaryButtonUp(
                        eventTimeMs = event.eventTime,
                        doubleTapEnabled = stylusDoubleTapEnabled
                    )
                    return true
                }
            }
            KeyEvent.KEYCODE_STYLUS_BUTTON_SECONDARY -> {
                com.example.domain.pdf.StylusHardwareEventBus.reportHardwareButtonEvent("KEYCODE_STYLUS_BUTTON_SECONDARY")
                if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                    stylusButtonController.onSecondaryButtonDown(event.eventTime)
                    return true
                } else if (event.action == KeyEvent.ACTION_UP) {
                    stylusButtonController.onSecondaryButtonUp(
                        eventTimeMs = event.eventTime,
                        doubleTapFallbackWhenSecondaryUnbound = stylusSecondaryUnbound && stylusDoubleTapEnabled
                    )
                    return true
                }
            }
            KeyEvent.KEYCODE_STYLUS_BUTTON_TERTIARY,
            KeyEvent.KEYCODE_STYLUS_BUTTON_TAIL,
            KeyEvent.KEYCODE_F24,
            KeyEvent.KEYCODE_F23,
            KeyEvent.KEYCODE_F22,
            KeyEvent.KEYCODE_F21,
            KeyEvent.KEYCODE_F20,
            KeyEvent.KEYCODE_F19 -> {
                com.example.domain.pdf.StylusHardwareEventBus.reportHardwareButtonEvent(KeyEvent.keyCodeToString(code))
                if (event.action == KeyEvent.ACTION_UP && stylusDoubleTapEnabled) {
                    stylusButtonController.onDirectBarrelDoubleTap(event.eventTime)
                    return true
                }
            }
            else -> {
                // Automatic Huawei M-Pencil / NearLink / Bluetooth Stylus HID KeyEvent detection:
                // Avoid intercepting standard navigation/typing/media keys on composite accessories!
                val isStandardNavOrTypingKey = code == KeyEvent.KEYCODE_DPAD_UP ||
                    code == KeyEvent.KEYCODE_DPAD_DOWN ||
                    code == KeyEvent.KEYCODE_DPAD_LEFT ||
                    code == KeyEvent.KEYCODE_DPAD_RIGHT ||
                    code == KeyEvent.KEYCODE_DPAD_CENTER ||
                    code == KeyEvent.KEYCODE_ENTER ||
                    code == KeyEvent.KEYCODE_NUMPAD_ENTER ||
                    code == KeyEvent.KEYCODE_SPACE ||
                    code == KeyEvent.KEYCODE_TAB ||
                    code == KeyEvent.KEYCODE_ESCAPE ||
                    code == KeyEvent.KEYCODE_DEL ||
                    code == KeyEvent.KEYCODE_FORWARD_DEL ||
                    code == KeyEvent.KEYCODE_MENU ||
                    code == KeyEvent.KEYCODE_SEARCH ||
                    KeyEvent.isModifierKey(code)
                if (!isSystemNavOrVolumeKey && !isStandardNavOrTypingKey) {
                    val src = event.source
                    val isBtStylusSource =
                        (src and InputDevice.SOURCE_BLUETOOTH_STYLUS) == InputDevice.SOURCE_BLUETOOTH_STYLUS
                    val devName = try {
                        event.device?.name.orEmpty()
                    } catch (_: Throwable) {
                        ""
                    }
                    val isStylusDevice = isBtStylusSource ||
                        devName.contains("pencil", ignoreCase = true) ||
                        devName.contains("stylus", ignoreCase = true) ||
                        devName.contains("m-pen", ignoreCase = true) ||
                        devName.contains("mpencil", ignoreCase = true) ||
                        devName.contains("s-pen", ignoreCase = true) ||
                        devName.contains("spen", ignoreCase = true)
                    if (isStylusDevice) {
                        com.example.domain.pdf.StylusHardwareEventBus.reportHardwareButtonEvent(
                            "StylusDevice($devName): ${KeyEvent.keyCodeToString(code)} (code=$code, scan=${event.scanCode})"
                        )
                        if (event.action == KeyEvent.ACTION_UP && stylusDoubleTapEnabled) {
                            stylusButtonController.onDirectBarrelDoubleTap(event.eventTime)
                        }
                        return true
                    }
                }
            }
        }
        return super.dispatchKeyEvent(event)
    }

    override fun dispatchGenericMotionEvent(ev: MotionEvent): Boolean {
        inspectStylusMotionButtons(ev)
        return super.dispatchGenericMotionEvent(ev)
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        val actionMasked = ev.actionMasked
        if (actionMasked == MotionEvent.ACTION_CANCEL) {
            // Official Android palm rejection: OS canceled the gesture — abort tentative strokes instead of committing
            com.example.domain.pdf.StylusHardwareEventBus.reportTouchCanceled(isFullCancel = true)
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            actionMasked == MotionEvent.ACTION_POINTER_UP &&
            (ev.flags and MotionEvent.FLAG_CANCELED) != 0
        ) {
            // API 33+ palm rejection: individual palm pointer canceled while another pointer may still be active
            val idx = ev.actionIndex
            val isStylusPointer = idx in 0 until ev.pointerCount &&
                (ev.getToolType(idx) == MotionEvent.TOOL_TYPE_STYLUS ||
                    ev.getToolType(idx) == MotionEvent.TOOL_TYPE_ERASER)
            if (!isStylusPointer) {
                com.example.domain.pdf.StylusHardwareEventBus.reportTouchCanceled(isFullCancel = false)
            }
        }
        inspectStylusMotionButtons(ev)
        return super.dispatchTouchEvent(ev)
    }

    /**
     * Zero-allocation hot-path inspector for stylus hover & touch MotionEvents:
     * captures hardware pressure, tilt angle (AXIS_TILT), TOOL_TYPE_ERASER, and barrel buttons.
     */
    private fun inspectStylusMotionButtons(ev: MotionEvent) {
        val pCount = ev.pointerCount
        if (pCount <= 0) return
        var stylusIndex = -1
        var toolType = MotionEvent.TOOL_TYPE_UNKNOWN
        for (i in 0 until pCount) {
            val tt = ev.getToolType(i)
            if (tt == MotionEvent.TOOL_TYPE_STYLUS || tt == MotionEvent.TOOL_TYPE_ERASER) {
                stylusIndex = i
                toolType = tt
                break
            }
        }
        if (stylusIndex < 0) return

        val actionMasked = ev.actionMasked
        val isHover = actionMasked == MotionEvent.ACTION_HOVER_MOVE ||
            actionMasked == MotionEvent.ACTION_HOVER_ENTER ||
            actionMasked == MotionEvent.ACTION_HOVER_EXIT
        val nowMs = ev.eventTime
        val isBoundaryEvent = actionMasked == MotionEvent.ACTION_DOWN ||
            actionMasked == MotionEvent.ACTION_UP ||
            actionMasked == MotionEvent.ACTION_HOVER_ENTER ||
            actionMasked == MotionEvent.ACTION_HOVER_EXIT ||
            actionMasked == MotionEvent.ACTION_BUTTON_PRESS ||
            actionMasked == MotionEvent.ACTION_BUTTON_RELEASE ||
            toolType != lastObservedStylusToolType
        val throttleWindowMs = if (isHover) 64L else 32L
        if (isBoundaryEvent || nowMs - lastMotionTelemetrySampleMs >= throttleWindowMs) {
            lastObservedStylusToolType = toolType
            lastMotionTelemetrySampleMs = nowMs
            val tiltRad = try {
                ev.getAxisValue(MotionEvent.AXIS_TILT, stylusIndex)
            } catch (_: Throwable) {
                0f
            }
            val stylusPressure = try {
                ev.getPressure(stylusIndex)
            } catch (_: Throwable) {
                ev.pressure
            }
            com.example.domain.pdf.StylusHardwareEventBus.reportStylusSample(
                pressure = stylusPressure,
                tiltRad = tiltRad,
                isHover = isHover,
                isEraserToolType = toolType == MotionEvent.TOOL_TYPE_ERASER
            )
        }
        // Explicitly catch API 23+ ACTION_BUTTON_PRESS / ACTION_BUTTON_RELEASE (some OEM pens clear buttonState early)
        if (actionMasked == MotionEvent.ACTION_BUTTON_PRESS || actionMasked == MotionEvent.ACTION_BUTTON_RELEASE) {
            val actionBtn = ev.actionButton
            val isPress = actionMasked == MotionEvent.ACTION_BUTTON_PRESS
            if (actionBtn == MotionEvent.BUTTON_STYLUS_PRIMARY) {
                com.example.domain.pdf.StylusHardwareEventBus.reportHardwareButtonEvent("MotionEvent.BUTTON_STYLUS_PRIMARY")
                if (isPress) {
                    motionStylusPrimaryDown = true
                    stylusButtonController.onPrimaryButtonDown(nowMs)
                } else {
                    motionStylusPrimaryDown = false
                    stylusButtonController.onPrimaryButtonUp(nowMs, stylusDoubleTapEnabled)
                }
                return
            } else if (actionBtn == MotionEvent.BUTTON_STYLUS_SECONDARY) {
                com.example.domain.pdf.StylusHardwareEventBus.reportHardwareButtonEvent("MotionEvent.BUTTON_STYLUS_SECONDARY")
                if (isPress) {
                    motionStylusSecondaryDown = true
                    stylusButtonController.onSecondaryButtonDown(nowMs)
                } else {
                    motionStylusSecondaryDown = false
                    stylusButtonController.onSecondaryButtonUp(nowMs, stylusSecondaryUnbound && stylusDoubleTapEnabled)
                }
                return
            }
        }

        val primaryPressed = (ev.buttonState and MotionEvent.BUTTON_STYLUS_PRIMARY) != 0
        val secondaryPressed = (ev.buttonState and MotionEvent.BUTTON_STYLUS_SECONDARY) != 0

        if (primaryPressed || secondaryPressed) {
            com.example.domain.pdf.StylusHardwareEventBus.reportHardwareButtonEvent("MotionEvent.buttonState=${ev.buttonState}")
        }

        if (primaryPressed && !motionStylusPrimaryDown) {
            motionStylusPrimaryDown = true
            stylusButtonController.onPrimaryButtonDown(nowMs)
        } else if (!primaryPressed && motionStylusPrimaryDown) {
            motionStylusPrimaryDown = false
            stylusButtonController.onPrimaryButtonUp(
                eventTimeMs = nowMs,
                doubleTapEnabled = stylusDoubleTapEnabled
            )
        }

        if (secondaryPressed && !motionStylusSecondaryDown) {
            motionStylusSecondaryDown = true
            stylusButtonController.onSecondaryButtonDown(nowMs)
        } else if (!secondaryPressed && motionStylusSecondaryDown) {
            motionStylusSecondaryDown = false
            stylusButtonController.onSecondaryButtonUp(
                eventTimeMs = nowMs,
                doubleTapFallbackWhenSecondaryUnbound = stylusSecondaryUnbound && stylusDoubleTapEnabled
            )
        }
    }
}

@Composable
private fun StudyCompanionRoot() {
    val context = LocalContext.current
    val activity = context as? ComponentActivity
    val prefsRepo = remember { PreferencesRepository(context.applicationContext) }
    val prefs by prefsRepo.rootShellPrefsFlow.collectAsStateWithLifecycle(
        initialValue = com.example.core.RootShellPreferences()
    )

    // Sync live stylus double-tap / secondary button / learned custom keyCode to MainActivity
    DisposableEffect(activity, prefs.handwritingSettings) {
        (activity as? MainActivity)?.let { mainAct ->
            mainAct.stylusDoubleTapEnabled =
                prefs.handwritingSettings.stylusDoubleTapAction != com.example.domain.pdf.StylusShortcutAction.NONE
            mainAct.stylusSecondaryUnbound =
                prefs.handwritingSettings.stylusSecondaryButtonAction == com.example.domain.pdf.StylusShortcutAction.NONE
            mainAct.customStylusDoubleTapKeyCode = prefs.handwritingSettings.customDoubleTapKeyCode
        }
        onDispose {}
    }

    // Apply "Don't Turn Off Screen" (FLAG_KEEP_SCREEN_ON) cleanly at Activity Window level
    DisposableEffect(activity, prefs.keepScreenOn) {
        val window = activity?.window
        if (window != null) {
            if (prefs.keepScreenOn) {
                window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            } else {
                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
        }
        onDispose {
            activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    val isDark = when (prefs.theme) {
        ThemePreference.DARK -> true
        ThemePreference.LIGHT -> false
        ThemePreference.SYSTEM -> isSystemInDarkTheme()
    }
    val layoutDirection = if (prefs.language.isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr

    val auth = remember { runCatching { Firebase.auth }.getOrNull() }
    val rootNetworkMonitor = remember(context) { NetworkMonitor(context) }
    val geminiAccessManager = remember(context, rootNetworkMonitor) {
        com.example.data.ai.GeminiAccessManager.getInstance(context) {
            rootNetworkMonitor.isCurrentlyOnline()
        }
    }
    var currentUser by remember { mutableStateOf(auth?.currentUser) }
    val rootCredentialManager = remember(activity, context) {
        CredentialManager.create(activity ?: context)
    }
    val rootScope = rememberCoroutineScope()
    val authExecutionScope = activity?.lifecycleScope ?: rootScope
    var attemptedStartupSilentRestore by remember { mutableStateOf(false) }
    var showAccountDialog by rememberSaveable { mutableStateOf(false) }
    var interactiveAuthState by remember { mutableStateOf(InteractiveAuthUiState()) }

    DisposableEffect(auth, geminiAccessManager) {
        val listener = FirebaseAuth.AuthStateListener { firebaseAuth ->
            val nextUser = firebaseAuth.currentUser
            currentUser = nextUser
            if (nextUser != null && nextUser.uid.isNotBlank()) {
                logAuthStage9Propagated(nextUser)
                val creationMs = nextUser.metadata?.creationTimestamp ?: 0L
                val lastSignInMs = nextUser.metadata?.lastSignInTimestamp ?: 0L
                val isNewUser = creationMs > 0L && lastSignInMs > 0L && kotlin.math.abs(lastSignInMs - creationMs) <= 10_000L
                authExecutionScope.launch {
                    geminiAccessManager.ensureInitializedForUser(
                        uid = nextUser.uid,
                        isNewUser = isNewUser
                    )
                }
            }
        }
        auth?.addAuthStateListener(listener)
        onDispose { auth?.removeAuthStateListener(listener) }
    }

    // Persistent Google session restoration on cold startup ONLY if user was previously signed in
    // and did not explicitly sign out. Never forces a login popup for local-only users.
    LaunchedEffect(
        currentUser,
        prefs.accountIdentity.lastAuthenticatedUid,
        prefs.accountIdentity.explicitlySignedOut
    ) {
        if (!attemptedStartupSilentRestore &&
            currentUser == null &&
            prefs.accountIdentity.lastAuthenticatedUid.isNotBlank() &&
            !prefs.accountIdentity.explicitlySignedOut
        ) {
            attemptedStartupSilentRestore = true
            attemptAutoSignIn(
                context = activity ?: context,
                credentialManager = rootCredentialManager,
                onAuthSuccess = { restoredUser ->
                    val confirmed = restoredUser ?: auth?.currentUser
                    currentUser = confirmed
                    logAuthStage9Propagated(confirmed)
                    if (confirmed != null && confirmed.uid.isNotBlank()) {
                        authExecutionScope.launch {
                            geminiAccessManager.ensureInitializedForUser(
                                uid = confirmed.uid,
                                isNewUser = false
                            )
                        }
                    }
                },
                onUnauthenticated = {},
                scope = authExecutionScope
            )
        }
    }

    val startInteractiveGoogleSignIn: () -> Unit = {
        if (!interactiveAuthState.isLoading) {
            interactiveAuthState = InteractiveAuthUiState(isLoading = true)
            onGoogleSignInClicked(
                context = activity ?: context,
                credentialManager = rootCredentialManager,
                onAuthSuccess = { signedInUser ->
                    val confirmed = signedInUser ?: auth?.currentUser
                    currentUser = confirmed
                    logAuthStage9Propagated(confirmed)
                    if (confirmed != null && confirmed.uid.isNotBlank()) {
                        val creationMs = confirmed.metadata?.creationTimestamp ?: 0L
                        val lastSignInMs = confirmed.metadata?.lastSignInTimestamp ?: 0L
                        val isNewUser = creationMs > 0L && lastSignInMs > 0L && kotlin.math.abs(lastSignInMs - creationMs) <= 10_000L
                        authExecutionScope.launch {
                            geminiAccessManager.ensureInitializedForUser(
                                uid = confirmed.uid,
                                isNewUser = isNewUser,
                                forceRefresh = true
                            )
                        }
                    }
                    interactiveAuthState = InteractiveAuthUiState(isLoading = false)
                    showAccountDialog = false
                },
                onAuthError = { msg ->
                    interactiveAuthState = interactiveAuthState.copy(
                        isLoading = false,
                        errorMessage = msg
                    )
                },
                scope = authExecutionScope,
                onAuthCancelled = {
                    interactiveAuthState = interactiveAuthState.copy(isLoading = false)
                },
                language = prefs.language,
                onDiagnostic = { diag ->
                    interactiveAuthState = interactiveAuthState.copy(diagnostic = diag)
                },
                onStageChanged = { stage ->
                    interactiveAuthState = interactiveAuthState.copy(
                        currentStage = stage,
                        completedStages = (interactiveAuthState.completedStages + stage).distinct()
                    )
                }
            )
        }
    }

    val isStartupReady by androidx.compose.runtime.produceState(initialValue = false, context) {
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching { prefsRepo.rootShellPrefsFlow.first() }
            runCatching { prefsRepo.getAcademicLanguageConfigNow() }
            runCatching { com.example.data.local.StudyLocalDatabase.getInstance(context.applicationContext) }
        }
        value = true
    }

    val sessionKey = currentUser?.uid ?: "local_guest"
    var isShellFullyReady by remember(sessionKey) { mutableStateOf(false) }
    val isAllStartupReady = isStartupReady && isShellFullyReady

    CompositionLocalProvider(LocalLayoutDirection provides layoutDirection) {
        StudyCompanionTheme(darkTheme = isDark) {
            Box(modifier = Modifier.fillMaxSize()) {
                if (isStartupReady) {
                    key(sessionKey) {
                        StudyAppShell(
                            currentUser = currentUser,
                            isDarkTheme = isDark,
                            showAccountDialog = showAccountDialog,
                            onSetShowAccountDialog = { show ->
                                if (!show && !interactiveAuthState.isLoading) {
                                    interactiveAuthState = interactiveAuthState.copy(
                                        errorMessage = null,
                                        diagnostic = null
                                    )
                                }
                                showAccountDialog = show
                            },
                            interactiveAuthState = interactiveAuthState,
                            onStartGoogleSignIn = startInteractiveGoogleSignIn,
                            onClearAuthError = {
                                interactiveAuthState = interactiveAuthState.copy(
                                    errorMessage = null,
                                    diagnostic = null
                                )
                            },
                            onSignedOut = {
                                geminiAccessManager.onUserSignedOut()
                                currentUser = null
                                interactiveAuthState = InteractiveAuthUiState()
                            },
                            onStartupReadinessChanged = { ready -> isShellFullyReady = ready }
                        )
                    }
                }
                com.example.ui.components.KnowraSplashOverlay(
                    visible = !isAllStartupReady,
                    isArabic = prefs.language == AppLanguage.AR,
                    statusLabel = if (!isStartupReady) {
                        if (prefs.language == AppLanguage.AR) "جارٍ تهيئة بيئة الدراسة..." else "Preparing your workspace..."
                    } else {
                        if (prefs.language == AppLanguage.AR) "جارٍ التحقق من ارتباط الملفات بالمواد..." else "Verifying files and subject bindings..."
                    }
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StudyAppShell(
    currentUser: FirebaseUser?,
    isDarkTheme: Boolean,
    showAccountDialog: Boolean,
    onSetShowAccountDialog: (Boolean) -> Unit,
    interactiveAuthState: InteractiveAuthUiState,
    onStartGoogleSignIn: () -> Unit,
    onClearAuthError: () -> Unit,
    onSignedOut: () -> Unit,
    onStartupReadinessChanged: (Boolean) -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember { CredentialManager.create(context) }
    val backupManager = remember(context) { ScholarAIBackupManager.getInstance(context) }
    val backupUiState by backupManager.uiState.collectAsStateWithLifecycle()
    val driveConsentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        backupManager.completeGoogleDriveConsent(context, result.data)
    }
    val sessionKey = currentUser?.uid ?: "local_guest"

    val viewModel: StudyAppViewModel = viewModel(
        key = sessionKey,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY])
                val databaseId = app.getString(R.string.firestore_database_id)
                val firestore = runCatching { FirebaseFirestore.getInstance(databaseId) }.getOrNull()
                val cloudRepo = StudyCloudRepository(firestore)
                val localDb = StudyLocalDatabase.getInstance(app)
                val localDao = localDb.studyLocalDao()
                val docIntelligenceDao = localDb.documentIntelligenceDao()
                val hybridRepo = HybridStudyRepository(
                    cloudRepo = cloudRepo,
                    localWorkspaceDao = localDb.workspaceLocalDao(),
                    docIntelligenceDao = docIntelligenceDao
                )
                val storageManager = PdfStorageManager(app)
                val pageRenderer = PdfPageRenderer()
                val textExtractor = NativePdfTextExtractor()
                val prefsRepo = PreferencesRepository(app)
                val networkMonitor = NetworkMonitor(app)
                val telemetryScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
                com.example.core.AiFallbackPolicy.setExhaustedPersistenceListener { map ->
                    telemetryScope.launch {
                        prefsRepo.saveExhaustedModels(map)
                    }
                }
                telemetryScope.launch {
                    val savedExhausted = prefsRepo.getExhaustedModelsNow()
                    if (savedExhausted.isNotEmpty()) {
                        com.example.core.AiFallbackPolicy.restoreExhaustedModels(savedExhausted)
                    }
                    runCatching {
                        val deletedIds = prefsRepo.getDeletedSubjectIdsNow()
                        if (deletedIds.isNotEmpty()) {
                            hybridRepo.seedDeletedSubjectIds(deletedIds)
                        }
                    }
                    runCatching { com.tom_roush.pdfbox.android.PDFBoxResourceLoader.init(app) }
                }
                val aiService = StudyAiService(
                    customApiKeyProvider = { prefsRepo.getCustomGeminiApiKeyNow() },
                    providerApiKeysProvider = { prefsRepo.getProviderApiKeysNow() },
                    isOnlineProvider = { networkMonitor.isCurrentlyOnline() },
                    onUsageRecorded = { event ->
                        telemetryScope.launch {
                            prefsRepo.recordAiUsage(event)
                            hybridRepo.recordAiUsageLog(
                                AiUsageLogEntity(
                                    id = event.requestId.ifBlank {
                                        "log_${System.currentTimeMillis()}_${java.util.UUID.randomUUID().toString().take(6)}"
                                    },
                                    operationName = event.taskLabel,
                                    subjectId = event.subjectId,
                                    modelId = event.modelId,
                                    apiRequestCount = event.apiRequestCount,
                                    inputTokens = event.promptTokens,
                                    outputTokens = event.outputTokens,
                                    totalTokens = event.totalTokens,
                                    hasActualUsageMetadata = event.usageMetadataAvailable,
                                    durationMs = event.durationMs,
                                    usedCache = event.usedCache,
                                    reusedPreviousResult = event.reusedPreviousResult,
                                    retried = event.retried,
                                    retryReason = event.retryReason,
                                    status = event.status,
                                    requestId = event.requestId,
                                    parentOperationId = event.parentOperationId,
                                    documentId = event.documentId,
                                    documentFingerprint = event.documentFingerprint,
                                    stage = event.stage.ifBlank {
                                        com.example.domain.ai.AiTaskProfile.inferFromTaskLabel(event.taskLabel).stageName
                                    },
                                    pageNumbersCsv = event.pageNumbersCsv,
                                    batchIndex = event.batchIndex,
                                    waveIndex = event.waveIndex,
                                    thinkingConfigLabel = event.thinkingConfigLabel,
                                    transport = event.transport,
                                    retryAttempt = event.retryAttempt,
                                    estimatedInputTokens = event.estimatedInputTokens,
                                    thoughtsTokens = event.thoughtsTokens,
                                    cachedContentTokens = event.cachedContentTokens,
                                    finishReason = event.finishReason,
                                    payloadHash = event.payloadHash,
                                    errorMessage = event.errorMessage
                                )
                            )
                        }
                    }
                )
                val ingestionEngine = PdfIngestionEngine(
                    storageManager = storageManager,
                    localDao = localDao,
                    pageRenderer = pageRenderer,
                    textExtractor = textExtractor,
                    aiService = aiService,
                    docIntelligenceDao = docIntelligenceDao
                )
                val annotationRepo = PdfAnnotationRepository(
                    context = app,
                    localDao = localDao,
                    pdfPageRenderer = pageRenderer
                )
                StudyAppViewModel(
                    cloudRepo = hybridRepo,
                    localDao = localDao,
                    storageManager = storageManager,
                    ingestionEngine = ingestionEngine,
                    pageRenderer = pageRenderer,
                    aiService = aiService,
                    prefsRepo = prefsRepo,
                    networkMonitor = networkMonitor,
                    currentUserId = currentUser?.uid,
                    annotationRepository = annotationRepo,
                    docIntelligenceDao = docIntelligenceDao,
                    onLocalDataMutated = { backupManager.notifyImportantDataChanged() },
                    appContext = app
                )
            }
        }
    )

    // Register live renderer for onTrimMemory eviction and record first usable frame timing
    val hostActivity = context as? MainActivity
    DisposableEffect(hostActivity, viewModel.pageRenderer) {
        hostActivity?.activePageRenderer = viewModel.pageRenderer
        onDispose {
            if (hostActivity?.activePageRenderer === viewModel.pageRenderer) {
                hostActivity.activePageRenderer = null
            }
        }
    }
    LaunchedEffect(Unit) {
        com.example.core.PerformanceMonitor.markFirstUsableFrame()
    }

    // Bind authenticated Google UID to local study ownership & enforce cross-account safety guard
    LaunchedEffect(currentUser?.uid) {
        backupManager.onAuthUserChanged(
            user = currentUser,
            claimLocalOwnershipAndSync = { uid ->
                viewModel.claimLocalOwnershipAndSync(uid)
            }
        )
    }

    // Automatically enqueue expedited cloud backup when leaving/closing the app with unsynced changes
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, backupManager) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_STOP) {
                backupManager.onAppBackgrounded()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val prefs by viewModel.preferences.collectAsStateWithLifecycle()
    val aiUsageStats by viewModel.aiUsageStats.collectAsStateWithLifecycle()
    val strings = remember(prefs.language) { stringsFor(prefs.language) }
    val isOnline by viewModel.isOnline.collectAsStateWithLifecycle()
    val subjectsState by viewModel.subjectsState.collectAsStateWithLifecycle()
    val startupReadiness by viewModel.startupReadiness.collectAsStateWithLifecycle()
    val workspace by viewModel.workspace.collectAsStateWithLifecycle()
    val libraryNavigationState by viewModel.libraryNavigationState.collectAsStateWithLifecycle()
    val backgroundTasks by viewModel.backgroundTasks.collectAsStateWithLifecycle()

    LaunchedEffect(startupReadiness.isFullyReady, subjectsState) {
        onStartupReadinessChanged(startupReadiness.isFullyReady && subjectsState !is DataUiState.Loading)
    }

    var activeNavTab by rememberSaveable { mutableStateOf(AppNavTab.LIBRARY) }
    var showCreateSubjectDialog by remember { mutableStateOf(false) }
    var subjectToEdit by remember { mutableStateOf<StudySubject?>(null) }
    var showPickSubjectForPdf by remember { mutableStateOf(false) }
    var subjectToolsTarget by remember { mutableStateOf<StudySubject?>(null) }
    var toolsBatchedExamSubjectId by remember { mutableStateOf<String?>(null) }
    var hasPromptedNotifications by rememberSaveable { mutableStateOf(false) }
    var pendingUploadSubjectId by remember { mutableStateOf<String?>(null) }
    var pendingImageSubjectId by remember { mutableStateOf<String?>(null) }
    var pendingReplaceTarget by remember { mutableStateOf<PdfFileEntity?>(null) }
    var pendingImportReview by remember {
        mutableStateOf<com.example.ui.components.materials.PendingImportReviewState?>(null)
    }
    var pendingImageImportReview by remember {
        mutableStateOf<com.example.ui.components.materials.PendingImageImportReviewState?>(null)
    }
    var incomingPreviewPayload by remember {
        mutableStateOf<com.example.domain.ecosystem.IncomingIntentPayload?>(null)
    }
    var tempOpenPdfMeta by remember {
        mutableStateOf<com.example.domain.ecosystem.IncomingFileMetadata?>(null)
    }

    // Graceful runtime POST_NOTIFICATIONS request on Android 13+ (never blocks WorkManager execution if denied!)
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ -> /* Tasks execute cleanly regardless of notification permission */ }

    // Reconcile any interrupted/Force-Stopped tasks honestly on app start + refresh ecosystem channels/widgets/shortcuts
    LaunchedEffect(sessionKey) {
        viewModel.reconcileBackgroundTasks()
        com.example.domain.ecosystem.StudyNotificationManager.ensureChannels(context, prefs.language)
        com.example.domain.ecosystem.StudyReminderWorker.schedule(context, prefs.notificationPrefs)
        viewModel.refreshEcosystemWidgetsAndShortcuts()
    }

    val hasActiveBackgroundTasks = remember(backgroundTasks) { backgroundTasks.any { it.isActive } }
    val appUpdateManager = remember(context) {
        com.example.data.update.AppUpdateManager.getInstance(context)
    }
    val updateUiState by appUpdateManager.uiState.collectAsStateWithLifecycle()

    // Ensure background update checks never interrupt an active subject workspace or AI task
    LaunchedEffect(workspace.activeSubjectId, hasActiveBackgroundTasks) {
        val isStudyingNow = !workspace.activeSubjectId.isNullOrBlank() ||
            hasActiveBackgroundTasks
        appUpdateManager.setStudySessionActive(isStudyingNow)
    }

    // Automatic update checks: immediately on app launch + every 30 minutes while app stays open
    // (foreground return after leaving the app is handled in MainActivity.onStop/onResume)
    val shellNetworkMonitor = remember(context) { NetworkMonitor(context) }
    val shellGeminiAccessManager = remember(context, shellNetworkMonitor) {
        com.example.data.ai.GeminiAccessManager.getInstance(context) {
            shellNetworkMonitor.isCurrentlyOnline()
        }
    }

    // Automatic keyless Gemini initialization & update checks on connectivity/session changes
    LaunchedEffect(sessionKey, isOnline) {
        if (!isOnline) return@LaunchedEffect
        val activeUser = currentUser
        if (activeUser != null && activeUser.uid.isNotBlank()) {
            val creationMs = activeUser.metadata?.creationTimestamp ?: 0L
            val lastSignInMs = activeUser.metadata?.lastSignInTimestamp ?: 0L
            val isNewUser = creationMs > 0L && lastSignInMs > 0L && kotlin.math.abs(lastSignInMs - creationMs) <= 10_000L
            shellGeminiAccessManager.ensureInitializedForUser(
                uid = activeUser.uid,
                isNewUser = isNewUser
            )
        }
        appUpdateManager.checkForUpdates(isManual = false, bypassThrottle = true)
        while (true) {
            kotlinx.coroutines.delay(com.example.data.update.AppUpdateManager.DEFAULT_AUTO_CHECK_INTERVAL_MS)
            appUpdateManager.checkForUpdates(isManual = false, bypassThrottle = true)
        }
    }

    // Request POST_NOTIFICATIONS politely once when the first background task becomes active on Android 13+
    LaunchedEffect(hasActiveBackgroundTasks) {
        if (hasActiveBackgroundTasks &&
            !hasPromptedNotifications &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !com.example.domain.background.BackgroundTaskNotificationHelper.hasNotificationPermission(context)
        ) {
            hasPromptedNotifications = true
            notificationPermissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    // Handle deep-link navigation when user taps a foreground or completion notification
    val mainActivity = context as? MainActivity
    DisposableEffect(mainActivity, viewModel) {
        mainActivity?.flushReadingPositionsCallback = {
            viewModel.flushPendingReadingPositions()
        }
        onDispose {
            viewModel.flushPendingReadingPositions()
            if (mainActivity?.flushReadingPositionsCallback != null) {
                mainActivity.flushReadingPositionsCallback = null
            }
        }
    }
    val pendingTaskIntent by (mainActivity?.pendingTaskNavigationIntent
        ?: remember { kotlinx.coroutines.flow.MutableStateFlow<Intent?>(null) }).collectAsStateWithLifecycle()
    LaunchedEffect(pendingTaskIntent) {
        val intent = pendingTaskIntent ?: return@LaunchedEffect
        val sid = intent.getStringExtra(
            com.example.domain.background.BackgroundTaskNotificationHelper.EXTRA_OPEN_TASK_SUBJECT_ID
        ).orEmpty()
        val did = intent.getStringExtra(
            com.example.domain.background.BackgroundTaskNotificationHelper.EXTRA_OPEN_TASK_DOC_ID
        ).orEmpty()
        val page = intent.getIntExtra(
            com.example.domain.background.BackgroundTaskNotificationHelper.EXTRA_OPEN_TASK_PAGE,
            -1
        ).takeIf { it > 0 }
        val taskId = intent.getStringExtra(
            com.example.domain.background.BackgroundTaskNotificationHelper.EXTRA_OPEN_TASK_ID
        ).orEmpty()
        val matchedTask = backgroundTasks.firstOrNull { it.taskId == taskId }
        if (matchedTask != null) {
            viewModel.openBackgroundTaskTarget(matchedTask)
        } else if (sid.isNotBlank() || did.isNotBlank()) {
            viewModel.openBackgroundTaskTargetByIds(
                subjectId = sid,
                documentId = did,
                pageNumber = page
            )
        }
        mainActivity?.pendingTaskNavigationIntent?.value = null
    }

    val pendingEcoIntent by (mainActivity?.pendingEcosystemIntent
        ?: remember { kotlinx.coroutines.flow.MutableStateFlow<Intent?>(null) }).collectAsStateWithLifecycle()
    val allActiveDocsForIncoming by viewModel.allActivePdfFiles.collectAsStateWithLifecycle()
    val subjects = (subjectsState as? DataUiState.Success)?.data.orEmpty()

    LaunchedEffect(pendingEcoIntent) {
        val ecoIntent = pendingEcoIntent ?: return@LaunchedEffect
        val deepLink = com.example.domain.ecosystem.StudyDeepLinkContract.parse(ecoIntent)
        if (deepLink != null) {
            when (deepLink.target) {
                com.example.domain.ecosystem.StudyDeepLinkContract.TARGET_DOCUMENT -> {
                    val targetSid = deepLink.subjectId.ifBlank { com.example.data.local.UNFILED_SUBJECT_ID }
                    if (deepLink.documentId.isNotBlank()) {
                        viewModel.openSubjectAtCitation(
                            subjectId = targetSid,
                            fileId = deepLink.documentId,
                            pageNumber = deepLink.pageNumber ?: 1
                        )
                    } else {
                        viewModel.openSubject(targetSid)
                    }
                }
                com.example.domain.ecosystem.StudyDeepLinkContract.TARGET_SOLVER -> {
                    activeNavTab = AppNavTab.SOLVER
                }
                com.example.domain.ecosystem.StudyDeepLinkContract.TARGET_MATERIALS -> {
                    activeNavTab = AppNavTab.LIBRARY
                }
                com.example.domain.ecosystem.StudyDeepLinkContract.TARGET_SETTINGS -> {
                    activeNavTab = AppNavTab.SETTINGS
                }
                com.example.domain.ecosystem.StudyDeepLinkContract.TARGET_SUBJECT,
                com.example.domain.ecosystem.StudyDeepLinkContract.TARGET_AI_PROFESSOR,
                com.example.domain.ecosystem.StudyDeepLinkContract.TARGET_RECENT_SESSION -> {
                    val targetSid = deepLink.subjectId.ifBlank { subjects.firstOrNull()?.id.orEmpty() }
                    if (targetSid.isNotBlank()) {
                        viewModel.openSubject(targetSid)
                    } else {
                        activeNavTab = AppNavTab.LIBRARY
                    }
                }
                com.example.domain.ecosystem.StudyDeepLinkContract.TARGET_FLASHCARDS,
                com.example.domain.ecosystem.StudyDeepLinkContract.TARGET_EXAM,
                com.example.domain.ecosystem.StudyDeepLinkContract.TARGET_STUDY_TOOLS -> {
                    val targetSubject = subjects.firstOrNull { it.id == deepLink.subjectId }
                        ?: subjects.firstOrNull()
                    if (targetSubject != null) {
                        subjectToolsTarget = targetSubject
                    } else {
                        activeNavTab = AppNavTab.LIBRARY
                    }
                }
            }
            mainActivity?.pendingEcosystemIntent?.value = null
            return@LaunchedEffect
        }

        // Otherwise handle incoming ACTION_VIEW / ACTION_SEND / ACTION_SEND_MULTIPLE
        val knownPages = allActiveDocsForIncoming.associate { it.id to it.lastReadPage.coerceAtLeast(1) }
        val payload = com.example.domain.ecosystem.IncomingDocumentIntentHandler.parseAndStageIntent(
            context = context,
            intent = ecoIntent,
            existingFiles = allActiveDocsForIncoming,
            knownReadingPagesByFileId = knownPages,
            pageRenderer = viewModel.pageRenderer
        )
        if (payload != null) {
            if (payload is com.example.domain.ecosystem.IncomingIntentPayload.OpenExternalPdf &&
                payload.file.isValid &&
                prefs.readerPrefs.defaultPdfOpenBehavior == com.example.domain.ecosystem.DefaultPdfOpenBehavior.TEMP_VIEW_FIRST
            ) {
                tempOpenPdfMeta = payload.file
            } else if (payload is com.example.domain.ecosystem.IncomingIntentPayload.OpenExternalPdf &&
                payload.file.isValid &&
                payload.file.isDuplicateOfFileId == null &&
                prefs.readerPrefs.defaultPdfOpenBehavior == com.example.domain.ecosystem.DefaultPdfOpenBehavior.AUTO_IMPORT
            ) {
                viewModel.ingestPdfsForSubject(com.example.data.local.UNFILED_SUBJECT_ID, listOf(payload.file.uri))
            } else {
                incomingPreviewPayload = payload
            }
        }
        mainActivity?.pendingEcosystemIntent?.value = null
    }
    val activeSubject = remember(subjects, workspace.activeSubjectId, workspace.selectedPdfFileId, allActiveDocsForIncoming, prefs.language) {
        if (workspace.activeSubjectId == com.example.data.local.UNFILED_SUBJECT_ID) {
            val standaloneFile = workspace.selectedPdfFileId?.let { id ->
                allActiveDocsForIncoming.firstOrNull { it.id == id }
            }
            val standaloneTitle = standaloneFile?.displayName?.removeSuffix(".pdf")?.removeSuffix(".PDF")?.trim()
                ?.takeIf { it.isNotEmpty() }
                ?: if (prefs.language == com.example.core.AppLanguage.AR) "ملف مستقل" else "Standalone File"
            StudySubject(
                id = com.example.data.local.UNFILED_SUBJECT_ID,
                title = standaloneTitle
            )
        } else {
            subjects.firstOrNull { it.id == workspace.activeSubjectId }
        }
    }

    // Zero-permission SAF Multi-Format Document Picker (PDF, DOCX, PPTX, EPUB, TXT, Images)
    val multiPdfPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        val initialSid = pendingUploadSubjectId
            ?: workspace.activeSubjectId
            ?: com.example.data.local.UNFILED_SUBJECT_ID
        pendingUploadSubjectId = null
        if (uris.isNotEmpty()) {
            scope.launch {
                val prepared = viewModel.inspectUrisForImport(context, uris)
                if (prepared.isNotEmpty()) {
                    pendingImportReview = com.example.ui.components.materials.PendingImportReviewState(
                        preparedFiles = prepared,
                        initialSubjectId = initialSid
                    )
                }
            }
        }
    }

    // Zero-permission Android Photo Picker (strictly Google Play compliant — NO READ_MEDIA_IMAGES!)
    val multiImagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 20)
    ) { uris ->
        val initialSid = pendingImageSubjectId
            ?: workspace.activeSubjectId
            ?: com.example.data.local.UNFILED_SUBJECT_ID
        pendingImageSubjectId = null
        if (uris.isNotEmpty()) {
            pendingImageImportReview = com.example.ui.components.materials.PendingImageImportReviewState(
                uris = uris,
                initialSubjectId = initialSid
            )
        }
    }

    // Zero-permission SAF Single-Document Replacement Picker
    val replacePdfPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        val target = pendingReplaceTarget
        if (target != null && uri != null) {
            viewModel.ingestPdfsForSubject(
                subjectId = target.subjectId,
                uris = listOf(uri),
                replaceFileId = target.id
            )
        }
        pendingReplaceTarget = null
    }
    AnimatedContent(
        targetState = activeSubject != null,
        transitionSpec = {
            if (targetState) {
                (fadeIn(tween(240, easing = FastOutSlowInEasing)) +
                    scaleIn(initialScale = 0.96f, animationSpec = tween(260, easing = FastOutSlowInEasing))) togetherWith
                    (fadeOut(tween(170)) +
                        scaleOut(targetScale = 1.02f, animationSpec = tween(170)))
            } else {
                (fadeIn(tween(220, easing = FastOutSlowInEasing)) +
                    scaleIn(initialScale = 0.98f, animationSpec = tween(220, easing = FastOutSlowInEasing))) togetherWith
                    (fadeOut(tween(180)) +
                        scaleOut(targetScale = 0.95f, animationSpec = tween(180)))
            }
        },
        modifier = Modifier.fillMaxSize(),
        label = "workspace_entry_transition"
    ) { isInWorkspace ->
        val currentActiveSubject = activeSubject
        if (isInWorkspace && currentActiveSubject != null) {
        // Scoped workspace collections — unsubscribed automatically when outside SubjectWorkspaceScreen!
        val subjectPdfFiles by viewModel.subjectPdfFiles.collectAsStateWithLifecycle()
        val subjectPdfPages by viewModel.subjectPdfPages.collectAsStateWithLifecycle()
        val activeFileAnnotations by viewModel.activeFileAnnotations.collectAsStateWithLifecycle()
        val activeDocumentAiMemory by viewModel.activeDocumentAiMemory.collectAsStateWithLifecycle()
        val documentIntelligenceState by viewModel.documentIntelligenceState.collectAsStateWithLifecycle()
        val pipelineSnapshots by remember(currentActiveSubject.id) {
            viewModel.observeDocumentPipelineSnapshots(currentActiveSubject.id)
        }.collectAsStateWithLifecycle(initialValue = emptyList())
        val penToolSettingsMap by viewModel.penToolSettingsMap.collectAsStateWithLifecycle()
        val annotationHistoryByFile by viewModel.annotationHistoryByFile.collectAsStateWithLifecycle()
        val subjectArtifacts by viewModel.subjectArtifacts.collectAsStateWithLifecycle()
        val subjectFlashcards by viewModel.subjectFlashcards.collectAsStateWithLifecycle()
        val subjectQuizResults by viewModel.subjectQuizResults.collectAsStateWithLifecycle()
        val subjectChatMessages by viewModel.subjectChatMessages.collectAsStateWithLifecycle()
        val subjectConversations by viewModel.subjectConversations.collectAsStateWithLifecycle()
        val activeConversationId by viewModel.activeConversationId.collectAsStateWithLifecycle()
        val hasOlderConversationMessages by viewModel.hasOlderMessagesForActiveConversation.collectAsStateWithLifecycle()
        val autonomousTutorState by viewModel.autonomousTutorState.collectAsStateWithLifecycle()
        val kbPositionsByScope by viewModel.kbPositionsByScope.collectAsStateWithLifecycle()
        val topicPositionsByKey by viewModel.topicPositionsByKey.collectAsStateWithLifecycle()

        val mergedArtifacts = remember(subjectArtifacts, workspace.localArtifactsCache) {
            if (workspace.localArtifactsCache.isEmpty()) {
                subjectArtifacts
            } else {
                val byMode = LinkedHashMap<String, com.example.data.remote.StudyArtifact>()
                subjectArtifacts.forEach { byMode[it.mode] = it }
                workspace.localArtifactsCache.forEach { (mode, localArt) ->
                    if (!byMode.containsKey(mode) || localArt.content.isNotBlank()) {
                        byMode[mode] = localArt
                    }
                }
                byMode.values.toList()
            }
        }
        val currentHistoryState = workspace.selectedPdfFileId?.let { annotationHistoryByFile[it] }
        val memoizedDeepTeachingReaderActions = remember(viewModel) {
            com.example.ui.components.DeepTeachingReaderActions(
                onMarkStoppingPoint = { explanation, sectionId, sectionTitle, sectionIndex, subsectionId, subsectionTitle, contentBlockId, positionLabel, positionIndex ->
                    viewModel.markTeachingStoppingPoint(
                        explanation = explanation,
                        sectionId = sectionId,
                        sectionTitle = sectionTitle,
                        sectionIndex = sectionIndex,
                        subsectionId = subsectionId,
                        subsectionTitle = subsectionTitle,
                        contentBlockId = contentBlockId,
                        positionLabel = positionLabel,
                        positionIndex = positionIndex
                    )
                },
                onToggleSectionCompleted = { explanation, sectionId, sectionTitle, sectionIndex, completed ->
                    viewModel.toggleTeachingSectionCompleted(
                        explanation = explanation,
                        sectionId = sectionId,
                        sectionTitle = sectionTitle,
                        sectionIndex = sectionIndex,
                        completed = completed
                    )
                },
                onMarkSectionVisited = { explanation, sectionId, sectionTitle, sectionIndex ->
                    viewModel.markTeachingSectionVisited(
                        explanation = explanation,
                        sectionId = sectionId,
                        sectionTitle = sectionTitle,
                        sectionIndex = sectionIndex
                    )
                },
                onToggleHideRepeatedInformation = { hide ->
                    viewModel.setHideRepeatedInformation(hide)
                }
            )
        }
        val memoizedClassroomActions = remember(viewModel) {
            com.example.ui.components.ClassroomActions(
                onPrepareFullLesson = { force -> viewModel.prepareFullLessonForActiveTopic(force) },
                onSwitchBoard = { boardId, speak -> viewModel.switchClassroomBoard(boardId, speak) },
                onJumpToOutlineIdea = { idx -> viewModel.jumpToOutlineIdea(idx) },
                onToggleProfessorInBoard = { viewModel.toggleProfessorInBoard() },
                onFlipProfessorSide = { viewModel.flipProfessorDockSide() },
                onOpenVoicePicker = { viewModel.setVoicePickerSheetVisible(true) },
                onRedrawActiveDiagram = { viewModel.redrawActiveBoardDiagrams() },
                onSetBoardFullscreen = { full -> viewModel.setBoardFullscreen(full) },
                onSetOutlineVisible = { visible -> viewModel.setLessonOutlineSheetVisible(visible) },
                onRecordSegmentPosition = { boardId, segIdx -> viewModel.recordActiveBoardSegmentPosition(boardId, segIdx) },
                onMarkSegmentCompleted = { boardId, segIdx -> viewModel.markClassroomSegmentCompleted(boardId, segIdx) },
                onConfirmForceNextIdea = { viewModel.confirmForceAdvanceToNextIdea() },
                onDismissIncompleteGuard = { viewModel.dismissIncompleteGuard() },
                onCompleteRemainingPoints = { viewModel.completeRemainingPointsForActiveIdea() },
                onProfessorControlAction = { act, segText -> viewModel.runProfessorControlAction(act, segText) },
                onSubmitBoardQuestionAnswer = { boardId, qId, ans -> viewModel.submitInBoardQuestionAnswer(boardId, qId, ans) },
                onRevealBoardQuestionHint = { boardId, qId -> viewModel.revealInBoardQuestionHint(boardId, qId) },
                onRetryBoardQuestion = { boardId, qId -> viewModel.retryInBoardQuestion(boardId, qId) },
                onUpdateQuizConfig = { cnt, diff, ids -> viewModel.updateInBoardQuizConfig(cnt, diff, ids) },
                onGenerateMultiQuiz = { viewModel.generateInBoardMultiQuiz() },
                onSelectQuizQuestion = { idx -> viewModel.selectInBoardQuizQuestion(idx) },
                onSelectPendingQuizOption = { qId, opt -> viewModel.selectPendingInBoardQuizOption(qId, opt) },
                onSubmitQuizAnswer = { qId, ans -> viewModel.submitInBoardQuizAnswer(qId, ans) },
                onRevealQuizHint = { qId -> viewModel.revealInBoardQuizHint(qId) },
                onFinishMultiQuiz = { viewModel.finishInBoardMultiQuiz() },
                onResetMultiQuiz = { viewModel.resetInBoardMultiQuiz() },
                onRetestWeakQuizIdeas = { viewModel.retestWeakInBoardQuizIdeas() }
            )
        }
        ActiveSubjectWorkspaceHost(
            viewModel = viewModel,
            activeSubject = currentActiveSubject,
            strings = strings,
            prefs = prefs,
            workspace = workspace,
            autonomousTutorState = autonomousTutorState,
            documentIntelligenceState = documentIntelligenceState,
            pipelineSnapshots = pipelineSnapshots,
            subjectPdfFiles = subjectPdfFiles,
            subjectPdfPages = subjectPdfPages,
            activeFileAnnotations = activeFileAnnotations,
            penToolSettingsMap = penToolSettingsMap,
            canUndoAnnotation = currentHistoryState?.canUndo == true,
            canRedoAnnotation = currentHistoryState?.canRedo == true,
            mergedArtifacts = mergedArtifacts,
            subjectFlashcards = subjectFlashcards,
            subjectQuizResults = subjectQuizResults,
            subjectChatMessages = subjectChatMessages,
            subjectConversations = subjectConversations,
            activeConversationId = activeConversationId,
            hasOlderConversationMessages = hasOlderConversationMessages,
            isOnline = isOnline,
            aiUsageStats = aiUsageStats,
            activeDocumentAiMemory = activeDocumentAiMemory,
            backgroundTasks = backgroundTasks,
            kbPositionsByScope = kbPositionsByScope,
            topicPositionsByKey = topicPositionsByKey,
            memoizedDeepTeachingReaderActions = memoizedDeepTeachingReaderActions,
            memoizedClassroomActions = memoizedClassroomActions,
            onUploadPdfs = {
                pendingUploadSubjectId = currentActiveSubject.id
                multiPdfPicker.launch(MULTI_FORMAT_MIME_TYPES)
            },
            onImportImages = {
                pendingImageSubjectId = currentActiveSubject.id
                multiImagePicker.launch(
                    androidx.activity.result.PickVisualMediaRequest(
                        ActivityResultContracts.PickVisualMedia.ImageOnly
                    )
                )
            },
            onImportPdfOnly = {
                pendingUploadSubjectId = currentActiveSubject.id
                multiPdfPicker.launch(PDF_ONLY_MIME_TYPES)
            },
            onImportOfficeOrEpub = {
                pendingUploadSubjectId = currentActiveSubject.id
                multiPdfPicker.launch(OFFICE_AND_EPUB_MIME_TYPES)
            },
            onReplacePdf = { file ->
                pendingReplaceTarget = file
                replacePdfPicker.launch(MULTI_FORMAT_MIME_TYPES)
            },
            onExportAnnotatedPdf = {
                viewModel.exportCurrentAnnotatedPdf { exportedFile ->
                    com.example.domain.pdf.PdfPrintAndShareHelper.shareDocumentFile(
                        context = context,
                        file = exportedFile,
                        displayName = exportedFile.name
                    )
                }
            }
        )
        } else {
            BackHandler(enabled = activeNavTab != AppNavTab.LIBRARY) {
                activeNavTab = AppNavTab.LIBRARY
            }

            val navItems: List<Triple<AppNavTab, String, ImageVector>> = listOf(
                Triple(AppNavTab.LIBRARY, strings.navMaterials, Icons.Rounded.FolderCopy),
                Triple(AppNavTab.SOLVER, strings.navSolver, Icons.Rounded.DocumentScanner),
                Triple(AppNavTab.SETTINGS, strings.navSettings, Icons.Rounded.Settings)
            )

            val allActivePdfFiles by viewModel.allActivePdfFiles.collectAsStateWithLifecycle()
            val trashedPdfFiles by viewModel.trashedPdfFiles.collectAsStateWithLifecycle()
            val allPipelineSnapshots by remember {
                viewModel.observeAllDocumentPipelineSnapshots()
            }.collectAsStateWithLifecycle(initialValue = emptyMap())

            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background)
            ) {
                val isWideTablet = maxWidth >= 840.dp
                val isArShell = prefs.language == com.example.core.AppLanguage.AR

                Scaffold(
                    containerColor = MaterialTheme.colorScheme.background,
                    contentWindowInsets = WindowInsets(0, 0, 0, 0),
                    topBar = {
                        // On the main Library page, render full-bleed with zero wasted outer top bar!
                        if (activeNavTab != AppNavTab.LIBRARY) {
                            Column {
                                TopAppBar(
                                    navigationIcon = {
                                        IconButton(
                                            onClick = { activeNavTab = AppNavTab.LIBRARY },
                                            modifier = Modifier
                                                .size(48.dp)
                                                .testTag("shell_back_to_library_button")
                                        ) {
                                            Icon(
                                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                                contentDescription = if (isArShell) "العودة للمواد" else "Back to Library"
                                            )
                                        }
                                    },
                                    title = {
                                        Text(
                                            text = when (activeNavTab) {
                                                AppNavTab.SOLVER -> strings.navSolver
                                                AppNavTab.SETTINGS -> strings.navSettings
                                                AppNavTab.LIBRARY -> strings.navMaterials
                                            },
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    },
                                    actions = {
                                        IconButton(
                                            onClick = { onSetShowAccountDialog(true) },
                                            modifier = Modifier
                                                .size(48.dp)
                                                .testTag("shell_account_button")
                                        ) {
                                            Surface(
                                                shape = CircleShape,
                                                color = if (currentUser != null) {
                                                    MaterialTheme.colorScheme.secondaryContainer
                                                } else {
                                                    MaterialTheme.colorScheme.surfaceContainer
                                                },
                                                border = studioHairlineBorder(if (currentUser != null) 0.9f else 0.7f),
                                                modifier = Modifier.size(34.dp)
                                            ) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    Icon(
                                                        imageVector = if (currentUser != null) Icons.Rounded.CloudDone else Icons.Rounded.AccountCircle,
                                                        contentDescription = if (currentUser != null) strings.signOut else strings.signInWithGoogle,
                                                        tint = if (currentUser != null) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
                                                        modifier = Modifier.size(19.dp)
                                                    )
                                                }
                                            }
                                        }
                                    },
                                    colors = TopAppBarDefaults.topAppBarColors(
                                        containerColor = MaterialTheme.colorScheme.surface
                                    ),
                                    windowInsets = WindowInsets(0, 0, 0, 0)
                                )
                                HorizontalDivider(
                                    thickness = 0.75.dp,
                                    color = MaterialTheme.colorScheme.outlineVariant
                                )
                            }
                        }
                    },
                    bottomBar = {
                        // On phones (< 840dp), show a clean 3-tab bottom bar (Library / Solver / Settings)
                        if (!isWideTablet) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                HorizontalDivider(
                                    thickness = 0.75.dp,
                                    color = MaterialTheme.colorScheme.outlineVariant
                                )
                                NavigationBar(
                                    containerColor = MaterialTheme.colorScheme.surface,
                                    tonalElevation = 0.dp,
                                    windowInsets = WindowInsets(0, 0, 0, 0)
                                ) {
                                    val navColors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = MaterialTheme.colorScheme.secondary,
                                        selectedTextColor = MaterialTheme.colorScheme.primary,
                                        indicatorColor = MaterialTheme.colorScheme.secondaryContainer,
                                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    navItems.forEach { (tab, label, icon) ->
                                        val isSelected = activeNavTab == tab
                                        NavigationBarItem(
                                            selected = isSelected,
                                            onClick = { activeNavTab = tab },
                                            colors = navColors,
                                            icon = {
                                                Icon(
                                                    imageVector = icon,
                                                    contentDescription = label,
                                                    modifier = Modifier.size(22.dp)
                                                )
                                            },
                                            label = {
                                                Text(
                                                    text = label,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            },
                                            modifier = Modifier.testTag("nav_tab_${tab.name.lowercase()}")
                                        )
                                    }
                                }
                            }
                        }
                    }
                ) { innerPadding ->
                    AnimatedContent(
                        targetState = activeNavTab,
                        transitionSpec = {
                            val dir = if (targetState.ordinal > initialState.ordinal) 1 else -1
                            (slideInHorizontally(
                                animationSpec = tween(260, easing = FastOutSlowInEasing),
                                initialOffsetX = { fullWidth -> dir * (fullWidth / 5) }
                            ) + fadeIn(tween(220))) togetherWith
                                (slideOutHorizontally(
                                    animationSpec = tween(220, easing = FastOutSlowInEasing),
                                    targetOffsetX = { fullWidth -> -dir * (fullWidth / 6) }
                                ) + fadeOut(tween(150)))
                        },
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding),
                        label = "main_nav_tab_transition"
                    ) { currentTab ->
                        when (currentTab) {
                            AppNavTab.LIBRARY -> {
                                val globalSearchResults by viewModel.globalSearchResults.collectAsStateWithLifecycle()
                                val isGlobalSearching by viewModel.isGlobalSearching.collectAsStateWithLifecycle()
                                val savedFilterMode = remember(libraryNavigationState.filterModeName) {
                                    runCatching {
                                        com.example.ui.components.materials.LibraryFilterMode.valueOf(
                                            libraryNavigationState.filterModeName
                                        )
                                    }.getOrNull()
                                }
                                com.example.ui.components.MaterialsLibraryScreen(
                                    strings = strings,
                                    language = prefs.language,
                                    subjects = subjects,
                                    allActivePdfFiles = allActivePdfFiles,
                                    trashedPdfFiles = trashedPdfFiles,
                                    pipelineSnapshotsByDocId = allPipelineSnapshots,
                                    pdfPageRenderer = viewModel.pageRenderer,
                                    ingestionProgress = workspace.ingestionProgress,
                                    statusBanner = workspace.statusBannerMessage,
                                    onDismissBanner = { viewModel.dismissBanner() },
                                    onOpenDocument = { sid, fileId ->
                                        viewModel.openSubject(sid, initialPdfFileId = fileId)
                                    },
                                    onOpenSubjectWorkspace = { viewModel.openSubject(it.id) },
                                    onOpenSubjectTools = { subjectToolsTarget = it },
                                    onCreateFolder = { showCreateSubjectDialog = true },
                                    onEditFolder = { subjectToEdit = it },
                                    onDeleteFolder = { viewModel.deleteSubject(it.id) },
                                    onCreateQuickNote = { targetSid ->
                                        viewModel.createQuickNote(subjectId = targetSid, openImmediately = true)
                                    },
                                    onCreateWhiteboard = { targetSid, title, template, color ->
                                        viewModel.createWhiteboard(
                                            subjectId = targetSid,
                                            title = title,
                                            template = template,
                                            paperColor = color,
                                            openImmediately = true
                                        )
                                    },
                                    onCreateNotebook = { targetSid, title, template, color, pageCount ->
                                        viewModel.createNotebook(
                                            subjectId = targetSid,
                                            title = title,
                                            template = template,
                                            paperColor = color,
                                            pageCount = pageCount,
                                            openImmediately = true
                                        )
                                    },
                                    onImportImages = { targetSid ->
                                        pendingImageSubjectId = targetSid
                                        multiImagePicker.launch(
                                            androidx.activity.result.PickVisualMediaRequest(
                                                ActivityResultContracts.PickVisualMedia.ImageOnly
                                            )
                                        )
                                    },
                                    onImportPdf = { targetSid ->
                                        pendingUploadSubjectId = targetSid
                                        multiPdfPicker.launch(PDF_ONLY_MIME_TYPES)
                                    },
                                    onImportOfficeOrEpub = { targetSid ->
                                        pendingUploadSubjectId = targetSid
                                        multiPdfPicker.launch(OFFICE_AND_EPUB_MIME_TYPES)
                                    },
                                    onMoveToTrash = { doc ->
                                        viewModel.movePdfToTrash(doc.subjectId, doc)
                                    },
                                    onRestoreFromTrash = { doc ->
                                        viewModel.restorePdfFromTrash(doc)
                                    },
                                    onDeletePermanently = { doc ->
                                        viewModel.permanentlyDeletePdf(doc)
                                    },
                                    onEmptyTrash = { viewModel.emptyPdfTrash() },
                                    onRenameDocument = { doc, newName ->
                                        viewModel.renamePdfFile(doc.id, newName)
                                    },
                                    onMoveDocumentToSubject = { doc, targetSubjectId ->
                                        viewModel.movePdfToSubject(doc, targetSubjectId)
                                    },
                                    onOpenSolver = { activeNavTab = AppNavTab.SOLVER },
                                    onOpenSettings = { activeNavTab = AppNavTab.SETTINGS },
                                    isSignedIn = currentUser != null,
                                    onOpenAccount = { onSetShowAccountDialog(true) },
                                    globalSearchResults = globalSearchResults,
                                    isGlobalSearching = isGlobalSearching,
                                    onGlobalSearchQueryChanged = { viewModel.runGlobalUnifiedSearch(it) },
                                    onOpenGlobalSearchResult = { hit ->
                                        viewModel.clearGlobalUnifiedSearch()
                                        viewModel.openSubjectAtCitation(hit.subjectId, hit.fileId, hit.pageNumber)
                                    },
                                    initialFilterMode = savedFilterMode,
                                    initialSelectedFolderId = libraryNavigationState.selectedFolderId,
                                    hasExplicitNavigationSelection = libraryNavigationState.hasExplicitSelection,
                                    onNavigationStateChanged = { mode, folderId ->
                                        viewModel.updateLibraryNavigationState(mode.name, folderId)
                                    }
                                )
                            }

                            AppNavTab.SOLVER -> {
                                val solverState by viewModel.solverState.collectAsStateWithLifecycle()
                                val homeworkHistory by viewModel.homeworkHistory.collectAsStateWithLifecycle()
                                HomeworkSolverScreen(
                                    strings = strings,
                                    language = prefs.language,
                                    solverState = solverState,
                                    history = homeworkHistory,
                                    onSolveProblem = { text, uri, subjectTag ->
                                        viewModel.solveHomework(text, uri, subjectTag, context)
                                    },
                                    onAskFollowUp = { viewModel.askHomeworkFollowUp(it) },
                                    onLoadHistoryItem = { viewModel.loadHomeworkFromHistory(it) },
                                    onDeleteHistoryItem = { viewModel.deleteHomeworkSolution(it) },
                                    onClearSolution = { viewModel.clearActiveHomework() },
                                    onOpenAiEngineClick = null
                                )
                            }

                            AppNavTab.SETTINGS -> {
                                val allLocalFlashcards by viewModel.allLocalFlashcards.collectAsStateWithLifecycle()
                                val homeworkHistory by viewModel.homeworkHistory.collectAsStateWithLifecycle()
                                var selectedMemoryPdfId by rememberSaveable { mutableStateOf<String?>(null) }
                                val selectedDocumentAiMemory by remember(selectedMemoryPdfId) {
                                    val fid = selectedMemoryPdfId
                                    if (fid.isNullOrBlank()) kotlinx.coroutines.flow.flowOf(null)
                                    else viewModel.observeDocumentAiMemory(fid)
                                }.collectAsStateWithLifecycle(initialValue = null)
                                val dueFlashcardsCount = remember(allLocalFlashcards) {
                                    allLocalFlashcards.count { Sm2Scheduler.isDue(it.nextReviewAtMillis) }
                                }
                                val totalLocalStorageBytes = remember(allActivePdfFiles, trashedPdfFiles) {
                                    allActivePdfFiles.sumOf { it.fileSizeBytes.coerceAtLeast(0L) } +
                                        trashedPdfFiles.sumOf { it.fileSizeBytes.coerceAtLeast(0L) }
                                }
                                SettingsScreen(
                                    strings = strings,
                                    language = prefs.language,
                                    isDarkTheme = isDarkTheme,
                                    keepScreenOn = prefs.keepScreenOn,
                                    handwritingSettings = prefs.handwritingSettings,
                                    isSignedIn = currentUser != null,
                                    userEmail = currentUser?.email ?: currentUser?.displayName,
                                    globalAiMemory = prefs.globalAiMemory,
                                    availableDocuments = allActivePdfFiles,
                                    selectedMemoryPdfId = selectedMemoryPdfId,
                                    selectedDocumentAiMemory = selectedDocumentAiMemory,
                                    onSelectMemoryPdfId = { selectedMemoryPdfId = it },
                                    onUpdateGlobalAiMemory = { viewModel.updateGlobalAiMemory(it) },
                                    onUpdateDocumentAiMemory = { docId, subjectId, instructions, enabled ->
                                        viewModel.updateDocumentAiMemory(
                                            instructions = instructions,
                                            isEnabled = enabled,
                                            pdfFileId = docId,
                                            subjectIdOverride = subjectId
                                        )
                                    },
                                    onAddDocumentMemoryNote = { docId, subjectId, title, content, pageHint ->
                                        viewModel.addDocumentMemoryNote(
                                            title = title,
                                            content = content,
                                            pageHint = pageHint,
                                            pdfFileId = docId,
                                            subjectIdOverride = subjectId
                                        )
                                    },
                                    onDeleteDocumentMemoryNote = { docId, subjectId, noteId ->
                                        viewModel.deleteDocumentMemoryNote(
                                            noteId = noteId,
                                            pdfFileId = docId,
                                            subjectIdOverride = subjectId
                                        )
                                    },
                                    subjectCount = subjects.size,
                                    dueFlashcardsCount = dueFlashcardsCount,
                                    solvedHomeworkCount = homeworkHistory.size,
                                    totalActiveDocsCount = allActivePdfFiles.size,
                                    trashedDocsCount = trashedPdfFiles.size,
                                    totalStorageBytes = totalLocalStorageBytes,
                                    onOpenAccountClick = { onSetShowAccountDialog(true) },
                                    onToggleTheme = { viewModel.toggleTheme(isDarkTheme) },
                                    onToggleLanguage = { viewModel.toggleLanguage() },
                                    onSelectTheme = { viewModel.setTheme(it) },
                                    onSetLanguage = { viewModel.setLanguage(it) },
                                    onToggleKeepScreenOn = { viewModel.toggleKeepScreenOn() },
                                    onUpdateHandwritingSettings = { viewModel.updateHandwritingSettings(it) },
                                    backupUiState = backupUiState,
                                    onConnectGoogleDrive = {
                                        scope.launch {
                                            when (val outcome = backupManager.beginGoogleDriveConnect(context)) {
                                                is DriveAuthOutcome.NeedsUserConsent -> {
                                                    driveConsentLauncher.launch(
                                                        IntentSenderRequest.Builder(outcome.intentSender).build()
                                                    )
                                                }
                                                is DriveAuthOutcome.Authorized,
                                                is DriveAuthOutcome.Failed -> Unit
                                            }
                                        }
                                    },
                                    onDisconnectGoogleDrive = { backupManager.disconnectGoogleDrive() },
                                    onBackupNow = { backupManager.runManualBackupNow() },
                                    onRefreshBackupHistory = { backupManager.refreshBackupHistory() },
                                    onEditSnapshot = backupManager::editSnapshot,
                                    onRestoreSnapshot = { snap, strategy ->
                                        backupManager.restoreSnapshot(snap, strategy)
                                    },
                                    onSetAutoBackupEnabled = { backupManager.setAutoBackupEnabled(it) },
                                    onSetWifiOnly = { backupManager.setWifiOnly(it) },
                                    onSetBackupFrequency = { backupManager.setBackupFrequency(it) },
                                    onClaimLocalForNewAccount = {
                                        backupManager.acknowledgeAccountSwitchAndClaimLocal { uid ->
                                            viewModel.claimLocalOwnershipAndSync(uid)
                                        }
                                    },
                                    onDismissAccountSwitchNotice = { backupManager.dismissAccountSwitchNotice() },
                                    onDisconnectOneDrive = { backupManager.disconnectOneDrive() },
                                    updateUiState = updateUiState,
                                    onCheckForUpdatesClick = {
                                        scope.launch {
                                            appUpdateManager.checkForUpdates(isManual = true)
                                        }
                                    },
                                    onOpenUpdateDialogClick = {
                                        appUpdateManager.showUpdateDialog()
                                    },
                                    onSaveCustomUpdateEndpoint = { endpoint ->
                                        appUpdateManager.setCustomManifestEndpoint(endpoint)
                                    },
                                    notificationPrefs = prefs.notificationPrefs,
                                    readerPrefs = prefs.readerPrefs,
                                    onUpdateNotificationPrefs = { viewModel.updateNotificationPreferences(it) },
                                    onUpdateReaderPrefs = { viewModel.updateReaderPreferences(it) },
                                    onRequestNotificationPermission = {
                                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                            notificationPermissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    LaunchedEffect(activeSubject?.id) {
        if (activeSubject != null) {
            subjectToolsTarget = null
        }
    }

    pendingImportReview?.let { review ->
        com.example.ui.components.materials.ImportDestinationAndConflictDialog(
            reviewState = review,
            subjects = subjects,
            language = prefs.language,
            onCreateSubjectClick = { showCreateSubjectDialog = true },
            onDismiss = { pendingImportReview = null },
            onConfirm = { targetSubjectId, resolvedFiles ->
                pendingImportReview = null
                viewModel.executePreparedImports(targetSubjectId, resolvedFiles)
                viewModel.refreshEcosystemWidgetsAndShortcuts()
            }
        )
    }

    pendingImageImportReview?.let { imageReview ->
        com.example.ui.components.materials.ImportImagesDestinationDialog(
            reviewState = imageReview,
            subjects = subjects,
            language = prefs.language,
            onCreateSubjectClick = { showCreateSubjectDialog = true },
            onDismiss = { pendingImageImportReview = null },
            onConfirm = { targetSubjectId, imageUris ->
                pendingImageImportReview = null
                viewModel.importImagesAsPdf(
                    context = context,
                    subjectId = targetSubjectId,
                    uris = imageUris,
                    openImmediately = true
                )
                viewModel.refreshEcosystemWidgetsAndShortcuts()
            }
        )
    }

    incomingPreviewPayload?.let { payload ->
        com.example.ui.ecosystem.IncomingImportPreviewDialog(
            payload = payload,
            subjects = subjects,
            language = prefs.language,
            existingFileNames = allActiveDocsForIncoming.map { it.displayName },
            onDismiss = { incomingPreviewPayload = null },
            onConfirmImportFiles = { subjectId, files, skipDuplicates ->
                val uris = files
                    .filter { it.isValid && (!skipDuplicates || it.isDuplicateOfFileId == null) }
                    .map { it.uri }
                if (uris.isNotEmpty()) {
                    viewModel.ingestPdfsForSubject(subjectId, uris)
                    viewModel.refreshEcosystemWidgetsAndShortcuts()
                }
                incomingPreviewPayload = null
            },
            onResolveAndImportFiles = { subjectId, resolutions ->
                val prepared = resolutions.map { res ->
                    val existingDup = res.file.isDuplicateOfFileId?.let { dupId ->
                        allActiveDocsForIncoming.firstOrNull { it.id == dupId }
                    }
                    com.example.domain.pdf.PreparedImportFile(
                        uri = res.file.uri,
                        displayName = res.file.displayName,
                        sizeBytes = res.file.sizeBytes,
                        contentHash = res.file.contentHash,
                        existingDuplicate = existingDup,
                        suggestedNumberedName = res.numberedCopyName,
                        choice = res.choice
                    )
                }
                incomingPreviewPayload = null
                if (prepared.isNotEmpty()) {
                    viewModel.executePreparedImports(subjectId, prepared)
                    viewModel.refreshEcosystemWidgetsAndShortcuts()
                }
            },
            onOpenPdfTemporarily = { meta ->
                incomingPreviewPayload = null
                tempOpenPdfMeta = meta
            },
            onOpenExistingDocument = { existingFileId ->
                val existing = allActiveDocsForIncoming.firstOrNull { it.id == existingFileId }
                incomingPreviewPayload = null
                if (existing != null) {
                    viewModel.openSubjectAtCitation(
                        subjectId = existing.subjectId,
                        fileId = existing.id,
                        pageNumber = existing.lastReadPage.coerceAtLeast(1)
                    )
                }
            },
            onSaveSharedTextAsMaterial = { subjectId, title, content ->
                incomingPreviewPayload = null
                viewModel.saveSharedTextAsMaterial(subjectId, title, content)
            },
            onAskAiAboutSharedText = { content ->
                incomingPreviewPayload = null
                activeNavTab = AppNavTab.SOLVER
                if (content.isNotBlank()) {
                    viewModel.solveHomework(content, null, com.example.data.ai.HomeworkSubjectTag.GENERAL, context)
                }
            },
            onCreateNoteFromSharedText = { subjectId, title, content ->
                incomingPreviewPayload = null
                viewModel.saveSharedTextAsMaterial(subjectId, title.ifBlank { "Study Note" }, content)
            }
        )
    }

    tempOpenPdfMeta?.let { meta ->
        Dialog(
            onDismissRequest = { tempOpenPdfMeta = null },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            com.example.ui.ecosystem.TemporaryPdfReaderScreen(
                fileMeta = meta,
                pageRenderer = viewModel.pageRenderer,
                language = prefs.language,
                onClose = { tempOpenPdfMeta = null },
                onImportToMaterials = { importMeta ->
                    tempOpenPdfMeta = null
                    viewModel.ingestPdfsForSubject(
                        subjectId = com.example.data.local.UNFILED_SUBJECT_ID,
                        uris = listOf(importMeta.uri)
                    )
                    viewModel.refreshEcosystemWidgetsAndShortcuts()
                },
                onSharePdf = { file, name ->
                    com.example.domain.pdf.PdfPrintAndShareHelper.shareDocumentFile(context, file, name)
                },
                onPrintPdf = { file, name ->
                    com.example.domain.pdf.PdfPrintAndShareHelper.printPdfFile(context, file, name)
                }
            )
        }
    }

    // Subject-scoped Exams, SM-2 Flashcards & Weak Topic Analytics modal (merged inside Subjects)
    subjectToolsTarget?.let { targetSubject ->
        val examLabState by viewModel.examLabState.collectAsStateWithLifecycle()
        val allLocalFlashcards by viewModel.allLocalFlashcards.collectAsStateWithLifecycle()
        val allTopicMastery by viewModel.allTopicMastery.collectAsStateWithLifecycle()
        val isArTools = prefs.language == com.example.core.AppLanguage.AR
        LaunchedEffect(targetSubject.id) { viewModel.refreshSavedBatchedExams(targetSubject.id) }

        Dialog(
            onDismissRequest = { subjectToolsTarget = null },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Surface(
                color = MaterialTheme.colorScheme.background,
                shape = RoundedCornerShape(0.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        IconButton(
                            onClick = { subjectToolsTarget = null },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("subject_tools_close_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = strings.cancel
                            )
                        }
                        Text(
                            text = if (isArTools) "الاختبارات والمراجعة — ${targetSubject.title}" else "Exams & Review — ${targetSubject.title}",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    HorizontalDivider(
                        thickness = 0.75.dp,
                        color = MaterialTheme.colorScheme.outlineVariant
                    )
                    StudyToolsScreen(
                        strings = strings,
                        language = prefs.language,
                        subjects = listOf(targetSubject),
                        examState = examLabState,
                        allFlashcards = allLocalFlashcards.filter { it.subjectId == targetSubject.id },
                        topicMastery = allTopicMastery.filter { it.subjectId == targetSubject.id },
                        savedBatchedExamsCount = workspace.savedBatchedExams.size,
                        onStartTimedExam = { subjectId, count, diff, timerMin, feedbackMode, weakOnly ->
                            viewModel.generateTimedExam(
                                subjectId = subjectId,
                                questionCount = count,
                                difficulty = diff,
                                timerMinutes = timerMin,
                                feedbackMode = feedbackMode,
                                weakTopicsOnly = weakOnly
                            )
                        },
                        onSelectExamAnswer = { qid, ans -> viewModel.setExamLabAnswer(qid, ans) },
                        onSubmitTimedExam = { viewModel.submitTimedExam() },
                        onResetTimedExam = { viewModel.resetTimedExam() },
                        onGenerateRevisionPlan = { viewModel.generateWeakTopicsRevisionPlan(it) },
                        onRateFlashcardSm2 = { cardId, quality -> viewModel.rateFlashcardSm2(cardId, quality) },
                        onOpenSubject = {
                            subjectToolsTarget = null
                            viewModel.openSubject(it.id)
                        },
                        onOpenAiEngineClick = null,
                        onOpenBatchedExam = { subjectId ->
                            toolsBatchedExamSubjectId = subjectId
                            viewModel.openBatchedExamSheet()
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }

    if (showAccountDialog) {
        AccountSignInDialog(
            strings = strings,
            language = prefs.language,
            currentUser = currentUser,
            authUiState = interactiveAuthState,
            onStartGoogleSignIn = onStartGoogleSignIn,
            onClearAuthError = onClearAuthError,
            onSignOut = {
                signOutUser(
                    credentialManager = credentialManager,
                    scope = scope,
                    onBeforeFirebaseSignOut = { backupManager.onUserSignedOut() },
                    onSignOutComplete = onSignedOut
                )
            },
            onDismiss = { onSetShowAccountDialog(false) }
        )
    }

    var showOnboardingDialog by rememberSaveable {
        mutableStateOf(
            currentUser == null && !com.example.ui.components.KnowraOnboardingPrefs.hasCompleted(context)
        )
    }
    LaunchedEffect(currentUser) {
        if (currentUser != null && showOnboardingDialog) {
            com.example.ui.components.KnowraOnboardingPrefs.markCompleted(context)
            showOnboardingDialog = false
        }
    }
    if (showOnboardingDialog && !showAccountDialog) {
        com.example.ui.components.KnowraOnboardingDialog(
            language = prefs.language,
            onSignInWithGoogle = {
                com.example.ui.components.KnowraOnboardingPrefs.markCompleted(context)
                showOnboardingDialog = false
                onStartGoogleSignIn()
            },
            onContinueOffline = {
                com.example.ui.components.KnowraOnboardingPrefs.markCompleted(context)
                showOnboardingDialog = false
            }
        )
    }

    if (showCreateSubjectDialog) {
        SubjectEditorDialog(
            strings = strings,
            onDismiss = { showCreateSubjectDialog = false },
            onConfirm = { title, desc, colorIdx, iconKey ->
                showCreateSubjectDialog = false
                viewModel.createSubject(title, desc, colorIdx, iconKey) { createdId ->
                    val hasPendingImport = pendingImportReview != null || pendingImageImportReview != null
                    if (pendingImportReview != null) {
                        pendingImportReview = pendingImportReview?.copy(initialSubjectId = createdId)
                    }
                    if (pendingImageImportReview != null) {
                        pendingImageImportReview = pendingImageImportReview?.copy(initialSubjectId = createdId)
                    }
                    if (!hasPendingImport) {
                        viewModel.openSubject(createdId)
                    }
                }
            }
        )
    }

    subjectToEdit?.let { editing ->
        SubjectEditorDialog(
            strings = strings,
            existing = editing,
            onDismiss = { subjectToEdit = null },
            onConfirm = { title, desc, colorIdx, iconKey ->
                viewModel.updateSubjectMetadata(editing.id, title, desc, colorIdx, iconKey)
                subjectToEdit = null
            }
        )
    }

    if (showPickSubjectForPdf) {
        PickSubjectForPdfDialog(
            strings = strings,
            subjects = subjects,
            onDismiss = { showPickSubjectForPdf = false },
            onSubjectPicked = { picked ->
                showPickSubjectForPdf = false
                pendingUploadSubjectId = picked.id
                multiPdfPicker.launch(MULTI_FORMAT_MIME_TYPES)
            }
        )
    }

    StudyAppGlobalDialogsHost(
        viewModel = viewModel,
        appUpdateManager = appUpdateManager,
        updateUiState = updateUiState,
        context = context,
        scope = scope,
        language = prefs.language,
        activeSubject = activeSubject,
        subjects = subjects,
        workspace = workspace,
        toolsBatchedExamSubjectId = toolsBatchedExamSubjectId,
        onClearToolsExamSubject = { toolsBatchedExamSubjectId = null }
    )
}

@Composable
private fun StudyAppGlobalDialogsHost(
    viewModel: StudyAppViewModel,
    appUpdateManager: com.example.data.update.AppUpdateManager,
    updateUiState: com.example.data.update.UpdateUiState,
    context: android.content.Context,
    scope: kotlinx.coroutines.CoroutineScope,
    language: com.example.core.AppLanguage,
    activeSubject: StudySubject?,
    subjects: List<StudySubject>,
    workspace: com.example.ui.viewmodel.WorkspaceUiState,
    toolsBatchedExamSubjectId: String?,
    onClearToolsExamSubject: () -> Unit
) {
    if (updateUiState.isDialogVisible && updateUiState.availableManifest != null) {
        com.example.ui.components.AppUpdateDialog(
            updateState = updateUiState,
            language = language,
            onUpdateNowClick = {
                scope.launch {
                    val verifyOutcome = appUpdateManager.downloadAndVerifyUpdate()
                    if (verifyOutcome is com.example.data.update.ApkVerificationOutcome.Verified) {
                        appUpdateManager.proceedToInstall(context)
                    }
                }
            },
            onInstallVerifiedApkClick = {
                appUpdateManager.proceedToInstall(context)
            },
            onGrantInstallPermissionClick = {
                appUpdateManager.openUnknownSourcesPermissionSettings(context)
            },
            onRemindMeLaterClick = {
                appUpdateManager.remindMeLater()
            }
        )
    }

    // Shared dialog host when Batched Interactive Exam is launched from Study Tools
    // (reuses the single ViewModel state owner without ejecting the user into Subject Workspace).
    if (activeSubject == null && workspace.showBatchedExamSheet) {
        val examSubject = subjects.firstOrNull { it.id == toolsBatchedExamSubjectId }
            ?: subjects.firstOrNull()
        if (examSubject != null) {
            ToolsBatchedExamHost(
                viewModel = viewModel,
                examSubject = examSubject,
                workspace = workspace,
                isArabic = language == com.example.core.AppLanguage.AR,
                onClearToolsExamSubject = onClearToolsExamSubject
            )
        }
    }
}

@Composable
private fun ToolsBatchedExamHost(
    viewModel: StudyAppViewModel,
    examSubject: StudySubject,
    workspace: com.example.ui.viewmodel.WorkspaceUiState,
    isArabic: Boolean,
    onClearToolsExamSubject: () -> Unit
) {
    val scopedSaved = com.example.domain.exam.BatchedInteractiveExamEngine.filterSessionsForSubject(
        workspace.savedBatchedExams,
        examSubject.id
    )
    val scopedActive = workspace.activeBatchedExam?.takeIf { it.blueprint.subjectId == examSubject.id }
    val scopedFiles = workspace.selectedPdfFileId?.let { emptyList<com.example.data.local.PdfFileEntity>() }.orEmpty()
    com.example.ui.components.BatchedInteractiveExamDialog(
        isArabic = isArabic,
        subjectTitle = examSubject.title,
        activeSession = scopedActive,
        savedSessions = scopedSaved,
        isGeneratingBatch = workspace.isGeneratingExamBatch,
        batchError = workspace.examBatchError,
        onStartExam = { count ->
            viewModel.startBatchedInteractiveExam(
                subjectId = examSubject.id,
                requestedCount = count,
                scopeFileId = null,
                isExplicitAllFilesScope = true
            )
        },
        onGenerateNextBatch = { viewModel.generateNextExamBatch() },
        onSelectAnswer = { idx, sel -> viewModel.selectBatchedExamAnswer(idx, sel) },
        onToggleFlag = { idx -> viewModel.toggleBatchedExamFlag(idx) },
        onNavigateToIndex = { idx -> viewModel.navigateBatchedExamIndex(idx) },
        onSubmitExam = { viewModel.submitBatchedExam() },
        onRetestWeakTopics = { viewModel.retestWeakBatchedExamTopics() },
        onResumeSavedExam = { examId -> viewModel.resumeSavedBatchedExam(examId) },
        onDeleteSavedExam = { examId -> viewModel.deleteSavedBatchedExam(examId) },
        onRegenerateSavedExam = { examId -> viewModel.regenerateBatchedExam(examId) },
        subjectFiles = scopedFiles,
        onJumpToSource = { fileName, pageNumber ->
            viewModel.closeBatchedExamSheet()
            onClearToolsExamSubject()
            viewModel.openSubject(examSubject.id)
            viewModel.jumpToCitation(fileName, pageNumber)
        },
        onClose = {
            viewModel.closeBatchedExamSheet()
            onClearToolsExamSubject()
        }
    )
}

@Composable
private fun ActiveSubjectWorkspaceHost(
    viewModel: StudyAppViewModel,
    activeSubject: StudySubject,
    strings: com.example.core.StudyStrings,
    prefs: AppPreferences,
    workspace: com.example.ui.viewmodel.WorkspaceUiState,
    autonomousTutorState: com.example.ui.viewmodel.AutonomousTutorUiState,
    documentIntelligenceState: com.example.ui.viewmodel.DocumentIntelligenceUiState,
    pipelineSnapshots: List<com.example.domain.background.DocumentPipelineSnapshot>,
    subjectPdfFiles: List<com.example.data.local.PdfFileEntity>,
    subjectPdfPages: List<com.example.data.local.PdfPageEntity>,
    activeFileAnnotations: List<com.example.domain.pdf.PdfPageAnnotation>,
    penToolSettingsMap: Map<com.example.domain.pdf.PdfAnnotationTool, com.example.domain.pdf.PenToolSettings>,
    canUndoAnnotation: Boolean,
    canRedoAnnotation: Boolean,
    mergedArtifacts: List<com.example.data.remote.StudyArtifact>,
    subjectFlashcards: List<com.example.data.remote.StudyFlashcard>,
    subjectQuizResults: List<com.example.data.remote.QuizResult>,
    subjectChatMessages: List<com.example.data.remote.TutorChatMessage>,
    subjectConversations: List<com.example.data.local.TutorConversation>,
    activeConversationId: String?,
    hasOlderConversationMessages: Boolean,
    isOnline: Boolean,
    aiUsageStats: com.example.data.ai.AiUsageStats,
    activeDocumentAiMemory: com.example.domain.ai.DocumentAiMemory?,
    backgroundTasks: List<com.example.data.local.BackgroundTaskEntity>,
    kbPositionsByScope: Map<String, com.example.data.local.KnowledgeBasePositionEntity>,
    topicPositionsByKey: Map<String, com.example.data.local.TopicReadingPositionEntity>,
    memoizedDeepTeachingReaderActions: com.example.ui.components.DeepTeachingReaderActions,
    memoizedClassroomActions: com.example.ui.components.ClassroomActions,
    onUploadPdfs: () -> Unit,
    onImportImages: () -> Unit,
    onImportPdfOnly: () -> Unit,
    onImportOfficeOrEpub: () -> Unit,
    onReplacePdf: (com.example.data.local.PdfFileEntity) -> Unit,
    onExportAnnotatedPdf: () -> Unit
) {
    val splitMode = remember(prefs.workspaceSplitDisplayMode) {
        com.example.ui.components.WorkspaceSplitDisplayMode.entries
            .firstOrNull { it.name.equals(prefs.workspaceSplitDisplayMode, ignoreCase = true) }
            ?: com.example.ui.components.WorkspaceSplitDisplayMode.SPLIT
    }

    val data = com.example.ui.screens.workspace.WorkspaceDataBundle(
        subject = activeSubject,
        strings = strings,
        language = prefs.language,
        workspace = workspace,
        autonomousTutorState = autonomousTutorState,
        documentIntelligenceState = documentIntelligenceState,
        pipelineSnapshots = pipelineSnapshots,
        pdfFiles = subjectPdfFiles,
        pdfPages = subjectPdfPages,
        pdfChunks = emptyList(),
        pdfPageRenderer = viewModel.pageRenderer,
        fileAnnotations = activeFileAnnotations,
        penToolSettingsMap = penToolSettingsMap,
        canUndoAnnotation = canUndoAnnotation,
        canRedoAnnotation = canRedoAnnotation,
        artifacts = mergedArtifacts,
        flashcards = subjectFlashcards,
        quizResults = subjectQuizResults,
        chatMessages = subjectChatMessages,
        conversations = subjectConversations,
        activeConversationId = activeConversationId,
        hasOlderConversationMessages = hasOlderConversationMessages,
        isOnline = isOnline,
        selectedModel = prefs.selectedModel,
        aiUsageStats = aiUsageStats,
        keepScreenOn = prefs.keepScreenOn,
        handwritingSettings = prefs.handwritingSettings,
        globalAiMemory = prefs.globalAiMemory,
        activeDocumentAiMemory = activeDocumentAiMemory,
        customPenPresets = prefs.customPenPresets,
        favoritePenColors = prefs.favoritePenColors,
        pdfPenFloatingCorner = prefs.pdfPenFloatingCorner,
        pdfUndoRedoFloatingCorner = prefs.pdfUndoRedoFloatingCorner,
        initialSplitDisplayMode = splitMode,
        initialSplitRatio = prefs.workspaceSplitRatio,
        backgroundTasks = backgroundTasks,
        kbPositionsByScope = kbPositionsByScope,
        topicPositionsByKey = topicPositionsByKey
    )

    val documentActions = com.example.ui.screens.workspace.WorkspaceDocumentActions(
        onUploadPdfs = onUploadPdfs,
        onCreateQuickNote = { viewModel.createQuickNote(subjectId = activeSubject.id, openImmediately = true) },
        onCreateWhiteboard = { title, template, color ->
            viewModel.createWhiteboard(
                subjectId = activeSubject.id,
                title = title,
                template = template,
                paperColor = color,
                openImmediately = true
            )
        },
        onCreateNotebook = { title, template, color, pageCount ->
            viewModel.createNotebook(
                subjectId = activeSubject.id,
                title = title,
                template = template,
                paperColor = color,
                pageCount = pageCount,
                openImmediately = true
            )
        },
        onImportImages = onImportImages,
        onImportPdfOnly = onImportPdfOnly,
        onImportOfficeOrEpub = onImportOfficeOrEpub,
        onReplacePdf = onReplacePdf,
        onRenamePdf = { id, newName -> viewModel.renamePdfFile(id, newName) },
        onReorderPdf = { id, up -> viewModel.reorderPdfFile(activeSubject.id, id, up) },
        onReorderPdfList = { orderedIds -> viewModel.setPdfOrder(activeSubject.id, orderedIds) },
        onDeletePdf = { file -> viewModel.deletePdfFile(activeSubject.id, file) },
        onSelectPdf = { id, page -> viewModel.selectPdfFile(id, page) },
        onPageChange = { page -> viewModel.goToPage(page) },
        onVisiblePageScrolled = { page -> viewModel.onVisiblePageScrolled(page) },
        onReadingViewportChanged = { docId, subjectId, pageNum, visiblePageNum, scrollPx, scrollFraction, horizPx, zoom, immediate ->
            viewModel.onReadingViewportChanged(
                documentId = docId,
                subjectId = subjectId,
                pageNumber = pageNum,
                visiblePageNumber = visiblePageNum,
                scrollOffsetPx = scrollPx,
                scrollOffsetFraction = scrollFraction,
                horizontalOffsetPx = horizPx,
                zoomScale = zoom,
                immediate = immediate
            )
        },
        onFlushReadingPositions = { viewModel.flushPendingReadingPositions() },
        onJumpToCitation = { fileName, page -> viewModel.jumpToCitation(fileName, page) },
        onNavigateToSourceAnchor = { anchor -> viewModel.navigateToSourceAnchor(anchor) },
        onDismissSourceHighlight = { viewModel.dismissSourceHighlight() },
        onReturnToPreviousPdfPosition = { viewModel.returnToPreviousPdfPosition() },
        onAddAnnotation = { viewModel.addPdfAnnotation(it) },
        onUpdateAnnotation = { viewModel.updatePdfAnnotation(it) },
        onDeleteAnnotations = { viewModel.deletePdfAnnotations(it) },
        onReplaceAnnotations = { oldList, newList -> viewModel.replacePdfAnnotations(oldList, newList) },
        onClearPageAnnotations = { pageNum -> viewModel.clearPageAnnotations(pageNum) },
        onUpdatePenToolSettings = { viewModel.updatePenToolSettings(it) },
        onUpdateHandwritingSettings = { viewModel.updateHandwritingSettings(it) },
        onUndoAnnotation = { viewModel.undoPdfAnnotation() },
        onRedoAnnotation = { viewModel.redoPdfAnnotation() },
        onRunSelectionAiAction = { action, selectedText, pageNum, surroundingText ->
            viewModel.runDocumentSelectionAiAction(
                action = action,
                selectedText = selectedText,
                pageNumber = pageNum,
                surroundingPageText = surroundingText
            )
        },
        onDismissSelectionAiResult = { viewModel.dismissSelectionAiPopup() },
        onSaveExtractedSelectionNote = { docName, pageNum, text ->
            viewModel.saveExtractedSelectionNote(
                documentName = docName,
                pageNumber = pageNum,
                extractedText = text
            )
        },
        onExportAnnotatedPdf = onExportAnnotatedPdf,
        onRunPageOcr = { viewModel.runOcrOnCurrentPage() },
        onSaveCustomPenPreset = { viewModel.saveCustomPenPreset(it) },
        onDeleteCustomPenPreset = { viewModel.deleteCustomPenPreset(it) },
        onToggleFavoritePenColor = { viewModel.toggleFavoritePenColor(it) },
        onPdfPenFloatingCornerChanged = { viewModel.setPdfPenFloatingCorner(it) },
        onPdfUndoRedoFloatingCornerChanged = { viewModel.setPdfUndoRedoFloatingCorner(it) },
        onProgrammaticNavigationSettled = { token -> viewModel.onProgrammaticNavigationSettled(token) },
        onLayoutResizeAnchorLock = { resizing -> viewModel.onLayoutResizeAnchorLock(resizing) },
        onStylusWritingStateChanged = { writing -> viewModel.onStylusWritingStateChanged(writing) },
        onAddPagesIncrementallyToKnowledgeBase = { docId, pages, generateExplanation ->
            viewModel.addPagesIncrementallyToKnowledgeBase(docId, pages, generateExplanation)
        }
    )

    val studyActions = com.example.ui.screens.workspace.WorkspaceStudyActions(
        onSelectScopeFile = { viewModel.setScopeFileId(it) },
        onToggleStudyTopicSelection = { viewModel.toggleStudyTopicSelection(it) },
        onClearStudyTopicSelection = { viewModel.clearStudyTopicSelection() },
        onSelectStudyMode = { viewModel.selectStudyMode(it) },
        onGenerateStudyMode = { focus, count, forceRefresh -> viewModel.generateActiveStudyMode(focus, count, forceRefresh) },
        onSubmitWhiteboardTurn = { idx, slide, input, isQ ->
            viewModel.submitWhiteboardStudentTurn(idx, slide, input, isQ)
        },
        onConsumeLatestProfessorReplyEvent = { viewModel.consumeLatestProfessorReplyEvent() },
        onBuildAutonomousSyllabus = { viewModel.buildFullCourseSyllabus() },
        onRunRemainingOcr = { viewModel.runRemainingOcrForActiveSubject() },
        onSelectAutonomousTopic = { viewModel.selectAutonomousTopic(it) },
        onUpdateAutonomousTopicStatus = { id, status -> viewModel.updateAutonomousTopicStatus(id, status) },
        onSelectAutonomousTeachingStyle = { viewModel.setAutonomousTeachingStyle(it) },
        onRequestNextAutonomousTurn = { input, isInt -> viewModel.requestNextAutonomousTurn(input, isInt) },
        onResumeFromInterrupt = { viewModel.resumeFromInterrupt() },
        onConsumeAutonomousTurnEvent = { viewModel.consumeAutonomousTurnEvent() },
        onTurnPresentationFinished = { viewModel.onAutonomousTurnPresentationFinished(it) },
        onToggleAutonomousAutopilot = { viewModel.toggleAutonomousAutopilot() },
        onToggleAutonomousVoiceAutoListen = { viewModel.toggleAutonomousVoiceAutoListen() },
        onToggleAutonomousLessonPause = { viewModel.toggleAutonomousLessonPause() },
        onConsumeAutoListenTrigger = { viewModel.consumeAutoListenTrigger() },
        onListeningStateChanged = { viewModel.setAutonomousListeningState(it) },
        onRetryScientificImage = { viewModel.retryScientificImage(it) },
        onClearSmartboard = { viewModel.clearAutonomousSmartboard() },
        onLoadSourcePageBitmap = { file, page -> viewModel.renderSourcePageSnapshot(file, page) },
        onSynthesizeCloudSpeech = { text, lang -> viewModel.synthesizeProfessorCloudSpeech(text, lang) },
        onSelectQuizAnswer = { qid, ans -> viewModel.setQuizAnswer(qid, ans) },
        onSubmitQuiz = { viewModel.submitActiveQuiz() },
        onResetQuiz = { viewModel.resetQuiz() },
        onToggleFlashcardMastery = { card, m -> viewModel.toggleFlashcardMastery(card, m) },
        classroomActions = memoizedClassroomActions
    )

    val tutorActions = com.example.ui.screens.workspace.WorkspaceTutorActions(
        onSelectTutorStyle = { viewModel.setTutorTeachingStyle(it) },
        onSendTutorQuestion = { viewModel.sendTutorQuestion(it) },
        onSendSmartTeacherPrompt = { prompt, intent, styleOverride ->
            viewModel.sendSmartTeacherPrompt(prompt = prompt, intent = intent, styleOverride = styleOverride)
        },
        onRetryTutorQuestion = { viewModel.retryLastTutorQuestion() },
        onClearTutorChat = { viewModel.clearSubjectChat() },
        onSelectConversation = { viewModel.selectConversation(it) },
        onNewConversation = { viewModel.startNewConversation() },
        onRenameConversation = { id, title -> viewModel.renameConversation(id, title) },
        onTogglePinConversation = { id, pinned -> viewModel.togglePinConversation(id, pinned) },
        onDeleteConversation = { viewModel.deleteConversation(it) },
        onLoadOlderMessages = { viewModel.loadOlderMessagesForActiveConversation() },
        onSetSelectedSnippet = { viewModel.setSelectedSnippet(it) },
        onCompareSelectedSnippet = { selectedText, fileName, pageNumber ->
            viewModel.compareSelectedPdfSnippet(selectedText, fileName, pageNumber)
        },
        onSaveQaAsFlashcard = { qa ->
            val cite = com.example.domain.assistant.SmartTeacherEngine.formatFlashcardSourceLabel(
                citationFileName = qa.sourceFileName.takeIf { it.isNotBlank() },
                citationPage = qa.sourcePage,
                activeScopeFileName = null,
                isExplicitAllFiles = false,
                language = prefs.language
            )
            viewModel.saveQaAsFlashcard(qa.question, qa.answer, cite)
        },
        onSaveFlashcardsBatch = { items -> viewModel.saveFlashcardsBatch(items) },
        onRateFlashcardSm2 = { cardId, quality -> viewModel.rateFlashcardSm2(cardId, quality) }
    )

    val knowledgeActions = com.example.ui.screens.workspace.WorkspaceKnowledgeActions(
        onBuildKnowledgeBase = { forceRefresh -> viewModel.buildSubjectKnowledgeBase(forceRefresh) },
        onBuildOrResumeKnowledgeMap = { fileId, force ->
            viewModel.buildOrResumeDocumentKnowledgeMap(pdfFileId = fileId, forceRebuild = force)
        },
        onCancelKnowledgeMapIndexing = { viewModel.cancelDocumentKnowledgeMapIndexing() },
        onCancelTopicTeaching = { viewModel.cancelDeepTopicTeaching() },
        onTeachTopicDeeply = { query, topicId, fileId, force ->
            viewModel.teachTopicInExtremeDetail(
                topicQuery = query,
                topicId = topicId,
                pdfFileId = fileId,
                forceRegenerate = force
            )
        },
        onTeachAllFileTopics = { fileId, force ->
            viewModel.teachAllTopicsInFileDeeply(pdfFileId = fileId, forceRegenerate = force)
        },
        onGenerateOrOpenDocumentSummary = { fileId, force, reason ->
            viewModel.generateOrOpenDocumentSummary(
                pdfFileId = fileId,
                forceRegenerate = force,
                regenerationReason = reason
            )
        },
        onExplainPageCompletely = { pageNum, fileId, force ->
            viewModel.explainPageCompletely(
                pageNumber = pageNum,
                pdfFileId = fileId,
                forceRegenerate = force
            )
        },
        onOpenCachedExplanation = { viewModel.openCachedTopicExplanation(it) },
        onDismissActiveExplanation = { viewModel.dismissActiveTopicExplanation() },
        onToggleExternalKnowledge = { viewModel.setIncludeExternalKnowledge(it) },
        onSelectExplanationVersion = { viewModel.selectExplanationVersion(it) },
        onReexplainTopic = { query, topicId, fileId, reason ->
            viewModel.teachTopicInExtremeDetail(
                topicQuery = query,
                topicId = topicId,
                pdfFileId = fileId,
                forceRegenerate = true,
                regenerationReason = reason
            )
        },
        deepTeachingReaderActions = memoizedDeepTeachingReaderActions,
        onKnowledgeBasePositionChanged = { sid, docId, tabKey, listPage, firstIdx, firstOff, topicId, expId, zoom, immediate ->
            viewModel.updateKnowledgeBasePosition(
                subjectId = sid,
                documentId = docId,
                subTabKey = tabKey,
                listPageNumber = listPage,
                firstVisibleItemIndex = firstIdx,
                firstVisibleItemScrollOffset = firstOff,
                lastOpenedTopicId = topicId,
                lastOpenedExplanationId = expId,
                zoomScale = zoom,
                immediate = immediate
            )
        },
        onTopicReadingPositionChanged = { sid, docId, topicId, expId, firstIdx, firstOff, progress, secId, secTitle, secIdx, zoom, immediate ->
            viewModel.updateTopicReadingPosition(
                subjectId = sid,
                documentId = docId,
                topicId = topicId,
                explanationId = expId,
                firstVisibleItemIndex = firstIdx,
                firstVisibleItemScrollOffset = firstOff,
                scrollProgressFraction = progress,
                sectionId = secId,
                sectionTitle = secTitle,
                sectionIndex = secIdx,
                zoomScale = zoom,
                immediate = immediate
            )
        }
    )

    val chromeActions = com.example.ui.screens.workspace.WorkspaceChromeActions(
        onBack = { viewModel.closeSubject() },
        onToggleKeepScreenOn = { viewModel.toggleKeepScreenOn() },
        onDismissBanner = { viewModel.dismissBanner() },
        onUpdateGlobalAiMemory = { viewModel.updateGlobalAiMemory(it) },
        onUpdateDocumentAiMemory = { instructions, enabled ->
            viewModel.updateDocumentAiMemory(instructions, enabled)
        },
        onAddDocumentMemoryNote = { title, content, pageHint ->
            viewModel.addDocumentMemoryNote(title, content, pageHint)
        },
        onDeleteDocumentMemoryNote = { noteId ->
            viewModel.deleteDocumentMemoryNote(noteId)
        },
        onPersistSplitLayout = { mode, ratio ->
            viewModel.updateWorkspaceSplitLayout(mode.name, ratio)
        },
        onOpenBatchedExamSheet = { viewModel.openBatchedExamSheet() },
        onCloseBatchedExamSheet = { viewModel.closeBatchedExamSheet() },
        onStartBatchedExam = { count ->
            val defaultFile = if (workspace.isExplicitAllFilesScope) null
            else workspace.scopeFileId ?: workspace.selectedPdfFileId
            viewModel.startBatchedInteractiveExam(
                subjectId = activeSubject.id,
                requestedCount = count,
                scopeFileId = defaultFile,
                isExplicitAllFilesScope = workspace.isExplicitAllFilesScope
            )
        },
        onGenerateNextExamBatch = { viewModel.generateNextExamBatch() },
        onSelectBatchedExamAnswer = { idx, sel -> viewModel.selectBatchedExamAnswer(idx, sel) },
        onToggleBatchedExamFlag = { idx -> viewModel.toggleBatchedExamFlag(idx) },
        onNavigateBatchedExamIndex = { idx -> viewModel.navigateBatchedExamIndex(idx) },
        onSubmitBatchedExam = { viewModel.submitBatchedExam() },
        onRetestWeakBatchedExamTopics = { viewModel.retestWeakBatchedExamTopics() },
        onResumeSavedBatchedExam = { examId -> viewModel.resumeSavedBatchedExam(examId) },
        onConfigureAndStartBatchedExam = { req ->
            viewModel.startBatchedInteractiveExam(
                subjectId = activeSubject.id,
                requestedCount = req.requestedCount,
                scopeFileId = req.scopeFileId,
                isExplicitAllFilesScope = req.isExplicitAllFiles,
                allowedQuestionTypes = req.allowedQuestionTypes,
                difficultyPreset = req.difficultyPreset
            )
        },
        onDeleteSavedBatchedExam = { examId -> viewModel.deleteSavedBatchedExam(examId) },
        onRegenerateSavedBatchedExam = { examId -> viewModel.regenerateBatchedExam(examId) },
        canRegenerateBatchedExam = { session -> viewModel.canRegenerateBatchedExam(session, data.pdfFiles) }
    )

    SubjectWorkspaceScreen(
        data = data,
        documentActions = documentActions,
        studyActions = studyActions,
        tutorActions = tutorActions,
        knowledgeActions = knowledgeActions,
        chromeActions = chromeActions
    )
}
