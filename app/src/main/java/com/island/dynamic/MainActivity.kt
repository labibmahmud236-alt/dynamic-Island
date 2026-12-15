package com.island.dynamic

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.graphics.BitmapFactory
import android.media.projection.MediaProjectionManager
import android.os.Bundle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material3.Text
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.island.dynamic.core.util.LocaleHelper
import com.island.dynamic.domain.model.HubOverlayAction
import com.island.dynamic.domain.model.HubToolId
import com.island.dynamic.system.update.getAppUpdateManager
import com.island.dynamic.ui.components.AppUpdateModal
import com.island.dynamic.ui.hub.ExpandedToolHubPanel
import com.island.dynamic.ui.hub.GlassStudioBackdrop
import com.island.dynamic.ui.hub.LocalCrestPalette
import com.island.dynamic.ui.hub.resolveCrestPalette
import com.island.dynamic.ui.screens.AppsAndFiltersScreen
import com.island.dynamic.ui.screens.CustomizationScreen
import com.island.dynamic.ui.screens.DashboardScreen
import com.island.dynamic.ui.screens.HistoryAndAdvancedScreen
import com.island.dynamic.ui.screens.SettingsHubScreen
import com.island.dynamic.ui.state.AppsViewModel
import com.island.dynamic.ui.state.MainViewModel
import com.island.dynamic.ui.theme.DynamicIslandTheme
import com.island.dynamic.ui.wizard.FirstRunWizardScreen
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch

private enum class AppTab(val labelRes: Int, val icon: ImageVector) {
    HOME(R.string.nav_dashboard, Icons.Rounded.Home),
    HUB(R.string.nav_hub, Icons.Rounded.Dashboard),
    CUSTOMIZE(R.string.nav_customize, Icons.Rounded.Palette),
    APPS(R.string.nav_apps, Icons.Rounded.Apps),
    SETTINGS(R.string.nav_settings, Icons.Rounded.Settings)
}

@AndroidEntryPoint
class MainActivity : FragmentActivity() {

    private val externalIntentState = mutableStateOf<Intent?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        externalIntentState.value = intent
        setContent {
            DynamicIslandRoot(
                incomingIntent = externalIntentState.value,
                onIntentConsumed = { externalIntentState.value = null }
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        externalIntentState.value = intent
    }
}

@Composable
private fun DynamicIslandRoot(
    incomingIntent: Intent?,
    onIntentConsumed: () -> Unit,
    mainViewModel: MainViewModel = hiltViewModel(),
    appsViewModel: AppsViewModel = hiltViewModel()
) {
    val scope = rememberCoroutineScope()
    val uiState by mainViewModel.uiState.collectAsStateWithLifecycle()
    val health by mainViewModel.permissionHealth.collectAsStateWithLifecycle()
    val history by mainViewModel.notificationHistory.collectAsStateWithLifecycle()
    val advancedBar by mainViewModel.advancedBarInfo.collectAsStateWithLifecycle()
    val crashLogs by mainViewModel.crashLogs.collectAsStateWithLifecycle()
    val feedback by mainViewModel.feedbackBanner.collectAsStateWithLifecycle()

    val appRows by appsViewModel.appRows.collectAsStateWithLifecycle()
    val searchQuery by appsViewModel.searchQuery.collectAsStateWithLifecycle()

    val baseContext = LocalContext.current
    val localizedCtx = remember(uiState.settings.appLanguage) {
        LocaleHelper.localizedContext(baseContext, uiState.settings.appLanguage)
    }
    val updateManager = remember(baseContext) { getAppUpdateManager(baseContext) }
    val updateState by updateManager.state.collectAsStateWithLifecycle()

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        mainViewModel.refreshStatus()
        updateManager.onResumeCheckInstallPermission()
        // Automatically check GitHub Releases every time user enters the app and pop open Update Modal immediately!
        updateManager.checkForUpdatesOnAppOpen()
    }

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(feedback) {
        val msg = feedback
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            mainViewModel.clearFeedbackBanner()
        }
    }

    var currentTab by rememberSaveable { mutableStateOf(AppTab.HOME) }
    var showWizardOverlay by rememberSaveable { mutableStateOf(false) }
    var manualWizardRequested by rememberSaveable { mutableStateOf(false) }
    var wizardDismissedOnce by rememberSaveable { mutableStateOf(false) }
    var settingsSubTab by rememberSaveable { mutableIntStateOf(0) } // 0=Crest Settings, 1=History & Icon Blacklist

    // Only auto-open the 5-page First-Run Setup Wizard on a brand-new fresh install AFTER settings
    // finish loading from disk AND only when setup hasn't been completed and core permissions aren't granted yet!
    // Never re-open the Setup Wizard after an app update!
    val alreadyConfigured = uiState.settings.hubSetupCompleted ||
        uiState.settings.onboardingCompleted ||
        mainViewModel.isSetupCompletedSync() ||
        health.minimumReady

    LaunchedEffect(uiState.isSettingsLoaded, alreadyConfigured, wizardDismissedOnce, manualWizardRequested) {
        if (manualWizardRequested) {
            showWizardOverlay = true
        } else if (alreadyConfigured) {
            showWizardOverlay = false
            if (uiState.isSettingsLoaded && (!uiState.settings.hubSetupCompleted || !uiState.settings.onboardingCompleted)) {
                mainViewModel.markOnboardingCompleted()
            }
        } else if (uiState.isSettingsLoaded && !wizardDismissedOnce) {
            showWizardOverlay = true
        }
    }

    val palette = remember(
        uiState.settings.hubColorPreset,
        uiState.settings.hubStyleMode,
        uiState.settings.hubPureBlack,
        uiState.settings.hubGlassGlossiness
    ) {
        resolveCrestPalette(uiState.settings)
    }

    var pendingRecordFps by remember { mutableIntStateOf(30) }
    var pendingRecordMic by remember { mutableStateOf(false) }
    var launchedSongInternalAudioFromOverlay by remember { mutableStateOf(false) }

    val convertFilesPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) {
            mainViewModel.toolHubManager.conversionManager.addUris(uris)
        }
    }
    val convertFolderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            runCatching {
                baseContext.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            }
            mainViewModel.updateSettings { it.copy(converterOutputFolderUri = uri.toString()) }
        }
    }
    val shelfFilesPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) {
            mainViewModel.toolHubManager.shelfManager.addUris(uris)
        }
    }
    val wallpaperFolderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            runCatching {
                baseContext.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            mainViewModel.updateSettings { it.copy(wallpaperFolderUri = uri.toString()) }
        }
    }
    val downloaderCookiesPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            com.island.dynamic.tools.downloader.getVideoDownloadManager(baseContext).importCookiesFromUri(uri)
        }
    }
    val colorImagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            runCatching {
                baseContext.contentResolver.openInputStream(uri)?.use { ins ->
                    val bmp = BitmapFactory.decodeStream(ins)
                    if (bmp != null) {
                        val px = bmp.getPixel(bmp.width / 2, bmp.height / 2)
                        val hex = String.format("#%06X", 0xFFFFFF and px)
                        mainViewModel.toolHubManager.coordinator.setPickedColorHex(hex)
                        bmp.recycle()
                    }
                }
            }
        }
    }
    val screenRecordLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        val data = res.data
        if (res.resultCode == Activity.RESULT_OK && data != null) {
            mainViewModel.toolHubManager.captureManager.startScreenRecordingWithProjection(
                res.resultCode,
                data,
                fps = pendingRecordFps,
                includeMic = pendingRecordMic
            )
        }
    }
    val songInternalAudioLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        val data = res.data
        val fromOverlay = launchedSongInternalAudioFromOverlay
        launchedSongInternalAudioFromOverlay = false
        if (res.resultCode == Activity.RESULT_OK && data != null) {
            com.island.dynamic.tools.music.getSongRecognizerManager(baseContext)
                .startInternalAudioCapture(res.resultCode, data)
            if (fromOverlay) {
                (baseContext as? Activity)?.moveTaskToBack(true)
            }
        }
    }
    val runtimePermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            mainViewModel.toolHubManager.refreshCalendarEvents()
        }
    }
    val mediaPermissionsLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        mainViewModel.refreshStatus()
    }

    // Handle external deep links from ShareTargetActivity or Floating Overlay actions
    LaunchedEffect(incomingIntent) {
        if (incomingIntent == null) return@LaunchedEffect
        val openToolName = incomingIntent.getStringExtra("open_hub_tool")
        val openSettings = incomingIntent.getBooleanExtra("open_hub_settings", false)
        val hubActionName = incomingIntent.getStringExtra("hub_action")
        val legacyFilePicker = incomingIntent.getBooleanExtra("trigger_file_picker", false)
        if (!openToolName.isNullOrBlank()) {
            val tool = HubToolId.entries.firstOrNull { it.name == openToolName } ?: HubToolId.OVERVIEW
            mainViewModel.selectHubTool(tool)
            currentTab = AppTab.HUB
            showWizardOverlay = false
        } else if (openSettings) {
            currentTab = AppTab.SETTINGS
            settingsSubTab = 0
            showWizardOverlay = false
        }

        val resolvedAction = HubOverlayAction.entries.firstOrNull { it.name == hubActionName }
            ?: if (legacyFilePicker) HubOverlayAction.PICK_CONVERT_FILES else null
        when (resolvedAction) {
            HubOverlayAction.PICK_CONVERT_FILES -> convertFilesPicker.launch(arrayOf("*/*"))
            HubOverlayAction.PICK_CONVERTER_FOLDER -> convertFolderPicker.launch(null)
            HubOverlayAction.PICK_SHELF_FILES -> shelfFilesPicker.launch(arrayOf("*/*"))
            HubOverlayAction.PICK_WALLPAPER_FOLDER -> wallpaperFolderPicker.launch(null)
            HubOverlayAction.PICK_DOWNLOADER_COOKIES -> downloaderCookiesPicker.launch(arrayOf("text/*", "*/*"))
            HubOverlayAction.PICK_COLOR_FROM_IMAGE -> colorImagePicker.launch("image/*")
            HubOverlayAction.START_SCREEN_RECORD -> {
                pendingRecordFps = incomingIntent.getIntExtra("hub_record_fps", 30)
                pendingRecordMic = incomingIntent.getBooleanExtra("hub_record_mic", false)
                val mpm = baseContext.getSystemService(MediaProjectionManager::class.java)
                mpm?.createScreenCaptureIntent()?.let { screenRecordLauncher.launch(it) }
            }
            HubOverlayAction.START_SONG_INTERNAL_AUDIO -> {
                launchedSongInternalAudioFromOverlay = true
                val mpm = baseContext.getSystemService(MediaProjectionManager::class.java)
                mpm?.createScreenCaptureIntent()?.let { songInternalAudioLauncher.launch(it) }
            }
            HubOverlayAction.REQUEST_MIC_PERMISSION -> runtimePermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            HubOverlayAction.REQUEST_CAMERA_PERMISSION -> runtimePermissionLauncher.launch(Manifest.permission.CAMERA)
            HubOverlayAction.REQUEST_CALENDAR_PERMISSION -> runtimePermissionLauncher.launch(Manifest.permission.READ_CALENDAR)
            HubOverlayAction.REQUEST_MEDIA_STORAGE_PERMISSION -> mediaPermissionsLauncher.launch(
                com.island.dynamic.tools.music.LocalDeviceMediaRepository.requiredMediaPermissions()
            )
            null -> Unit
        }
        onIntentConsumed()
    }

    CompositionLocalProvider(
        LocalContext provides localizedCtx,
        LocalConfiguration provides localizedCtx.resources.configuration,
        LocalCrestPalette provides palette
    ) {
        DynamicIslandTheme(palette = palette) {
            if (showWizardOverlay) {
                FirstRunWizardScreen(
                    hub = mainViewModel.toolHubManager,
                    settings = uiState.settings,
                    permissionHealth = health,
                    onRefreshPermissions = { mainViewModel.refreshStatus() },
                    onFinish = {
                        wizardDismissedOnce = true
                        manualWizardRequested = false
                        showWizardOverlay = false
                        mainViewModel.markOnboardingCompleted()
                        currentTab = AppTab.HOME
                    }
                )
            } else {
                val navSurfaceColor = if (palette.isGlass) {
                    palette.card.copy(alpha = palette.glassMetrics.inAppCardAlpha)
                } else {
                    palette.card
                }
                Box(modifier = Modifier.fillMaxSize()) {
                    if (palette.isGlass) {
                        GlassStudioBackdrop(palette = palette)
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(palette.ambientBackgroundBrush())
                        )
                    }
                    Scaffold(
                        containerColor = androidx.compose.ui.graphics.Color.Transparent,
                        contentColor = palette.textPrimary,
                        snackbarHost = { SnackbarHost(snackbarHostState) },
                        bottomBar = {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                HorizontalDivider(
                                    thickness = 1.dp,
                                    color = palette.border.copy(alpha = if (palette.isGlass) palette.glassMetrics.rimHighlightAlpha * 0.65f else 0.55f)
                                )
                                NavigationBar(
                                    containerColor = navSurfaceColor,
                                    contentColor = palette.textPrimary
                                ) {
                                    AppTab.entries.forEach { tab ->
                                        NavigationBarItem(
                                            selected = currentTab == tab,
                                            onClick = { currentTab = tab },
                                            icon = { Icon(tab.icon, contentDescription = null) },
                                            label = { Text(stringResource(tab.labelRes), fontSize = 10.sp, maxLines = 1) },
                                            colors = NavigationBarItemDefaults.colors(
                                                selectedIconColor = palette.activePillFg,
                                                selectedTextColor = if (palette.isLight) palette.textPrimary else palette.activePillBg,
                                                indicatorColor = palette.activePillBg,
                                                unselectedIconColor = palette.textSecondary,
                                                unselectedTextColor = palette.textSecondary
                                            )
                                        )
                                    }
                                }
                            }
                        }
                    ) { innerPadding ->
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(innerPadding)
                        ) {
                        when (currentTab) {
                            AppTab.HOME -> DashboardScreen(
                                uiState = uiState,
                                health = health,
                                viewModel = mainViewModel,
                                onOpenSetupWizard = {
                                    manualWizardRequested = true
                                    showWizardOverlay = true
                                }
                            )

                            AppTab.HUB -> ExpandedToolHubPanel(
                                hub = mainViewModel.toolHubManager,
                                uiState = uiState,
                                activeTool = uiState.activeHubTool,
                                isPinned = uiState.isHubPinned,
                                onSelectTool = { mainViewModel.selectInAppHubTool(it) },
                                onTogglePin = { mainViewModel.toggleHubPin() },
                                onOpenSettings = {
                                    currentTab = AppTab.SETTINGS
                                    settingsSubTab = 0
                                },
                                onCollapse = { currentTab = AppTab.HOME }
                            )

                            AppTab.CUSTOMIZE -> CustomizationScreen(
                                uiState = uiState,
                                installedApps = appRows.map { it.app },
                                viewModel = mainViewModel
                            )

                            AppTab.APPS -> AppsAndFiltersScreen(
                                settings = uiState.settings,
                                appRows = appRows,
                                searchQuery = searchQuery,
                                onSearchChange = { appsViewModel.setSearchQuery(it) },
                                onUpdateAppRule = { appsViewModel.updateRule(it) },
                                onUpdateSettings = { mainViewModel.updateSettings(it) }
                            )

                            AppTab.SETTINGS -> Column(modifier = Modifier.fillMaxSize()) {
                                TabRow(
                                    selectedTabIndex = settingsSubTab,
                                    modifier = Modifier.fillMaxWidth(),
                                    containerColor = navSurfaceColor,
                                    contentColor = if (palette.isLight) palette.textPrimary else palette.activePillBg,
                                    indicator = { tabPositions ->
                                        if (settingsSubTab < tabPositions.size) {
                                            TabRowDefaults.SecondaryIndicator(
                                                modifier = Modifier.tabIndicatorOffset(tabPositions[settingsSubTab]),
                                                color = palette.activePillBg
                                            )
                                        }
                                    },
                                    divider = {
                                        HorizontalDivider(thickness = 1.dp, color = palette.border.copy(alpha = 0.55f))
                                    }
                                ) {
                                    Tab(
                                        selected = settingsSubTab == 0,
                                        onClick = { settingsSubTab = 0 },
                                        text = { Text("Hub Settings", fontSize = 12.sp) }
                                    )
                                    Tab(
                                        selected = settingsSubTab == 1,
                                        onClick = { settingsSubTab = 1 },
                                        icon = { Icon(Icons.Rounded.History, contentDescription = null) },
                                        text = { Text("History & Bar Mods", fontSize = 12.sp) }
                                    )
                                }
                                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                                    if (settingsSubTab == 0) {
                                        SettingsHubScreen(
                                            hub = mainViewModel.toolHubManager,
                                            settings = uiState.settings,
                                            crashLogs = crashLogs,
                                            onRunSetupAgain = {
                                                manualWizardRequested = true
                                                showWizardOverlay = true
                                            },
                                            onOpenLegacyCustomize = { currentTab = AppTab.CUSTOMIZE },
                                            onExportJsonCopy = {
                                                scope.launch {
                                                    val dump = mainViewModel.exportSettingsJson()
                                                    mainViewModel.copyText("Dynamic Island Settings JSON", dump)
                                                }
                                            },
                                            onImportJson = { raw -> mainViewModel.importSettingsJson(raw) },
                                            onResetAll = { mainViewModel.resetSettings() },
                                            onClearCrashLogs = { mainViewModel.clearCrashLogs() }
                                        )
                                    } else {
                                        HistoryAndAdvancedScreen(
                                            uiState = uiState,
                                            history = history,
                                            advancedBar = advancedBar,
                                            crashLogs = crashLogs,
                                            viewModel = mainViewModel
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                }
            }

            if (updateState.updateAvailable && !updateState.dismissedForSession) {
                AppUpdateModal(
                    state = updateState,
                    onStartUpdate = { updateManager.downloadAndInstallUpdate() },
                    onCancelDownload = { updateManager.cancelDownload() },
                    onOpenInstallPermission = { updateManager.openInstallUnknownAppsSettings() },
                    onDismiss = { updateManager.dismissForSession() }
                )
            }
        }
    }
}
