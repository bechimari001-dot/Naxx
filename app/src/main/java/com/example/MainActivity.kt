package com.example

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContactPage
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.accessibility.MaxAccessibilityService
import com.example.accessibility.MaxNotificationListenerService
import com.example.data.CloudSyncRepository
import com.example.data.GoogleSignInManager
import com.example.data.MaxThemeStyle
import com.example.data.UserPrefsStore
import com.example.screen.ScreenShareManager
import com.example.ui.components.ApiKeySettingsDialog
import com.example.ui.components.AutoPilotAndScamDialog
import com.example.ui.components.CameraVisionSheet
import com.example.ui.components.CloudBrainSyncDialog
import com.example.ui.components.DailyBriefingAndNotesDialog
import com.example.ui.components.DraggableThinkingMascotOverlay
import com.example.ui.components.ExpenseBrainDialog
import com.example.ui.components.HomeDashboardContent
import com.example.ui.components.MaxEliteBottomNavBar
import com.example.ui.components.MaxEliteTopBar
import com.example.ui.components.MaxTab
import com.example.ui.components.MediaSoundVideoAnalyzerDialog
import com.example.ui.components.MemoriesDialog
import com.example.ui.components.MiniWebsitePreviewDialog
import com.example.ui.components.PowerMacrosDialog
import com.example.ui.components.SafeFileVaultDialog
import com.example.ui.components.SmartRoutinesDialog
import com.example.ui.components.TaskTrackerDialog
import com.example.ui.components.VoiceInterpreterDialog
import com.example.ui.components.VoiceLockDialog
import com.example.ui.components.WhatsAppAutoReplyDialog
import com.example.ui.screens.ChatScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.UpdatesScreen
import com.example.ui.theme.DarkBgBottom
import com.example.ui.theme.DarkBgMid
import com.example.ui.theme.DarkBgTop
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.theme.NeonBgBottom
import com.example.ui.theme.NeonBgMid
import com.example.ui.theme.NeonBgTop
import com.example.ui.theme.PlayfairDisplayFamily
import com.example.ui.theme.PurpleBgBottom
import com.example.ui.theme.PurpleBgMid
import com.example.ui.theme.PurpleBgTop
import com.example.ui.theme.WarmBgBottom
import com.example.ui.theme.WarmBgMid
import com.example.ui.theme.WarmBgTop
import com.example.weather.LiveWeatherUiState
import com.example.weather.WeatherRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {

    private var openApiKeyFromIntent = mutableStateOf(false)
    private var startListeningFromIntent = mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIncomingLaunchExtras(intent)
        setContent {
            val context = LocalContext.current
            var themeStyle by remember { mutableStateOf(UserPrefsStore.getThemeStyle(context)) }
            MyApplicationTheme(themeStyle = themeStyle) {
                MaxVoiceAssistantApp(
                    themeStyle = themeStyle,
                    onSelectThemeStyle = { selected ->
                        themeStyle = selected
                        UserPrefsStore.setThemeStyle(context, selected)
                    },
                    openApiKeyRequested = openApiKeyFromIntent.value,
                    onConsumeOpenApiKeyRequest = { openApiKeyFromIntent.value = false },
                    startListeningRequested = startListeningFromIntent.value,
                    onConsumeStartListeningRequest = { startListeningFromIntent.value = false }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingLaunchExtras(intent)
    }

    private fun handleIncomingLaunchExtras(intent: Intent?) {
        if (intent == null) return
        if (intent.getBooleanExtra(EXTRA_OPEN_API_KEY_DIALOG, false)) {
            openApiKeyFromIntent.value = true
        }
        if (intent.getBooleanExtra(EXTRA_OPEN_LIVE_CAMERA, false)) {
            ZoyaStateManager.openLiveCameraVision(false)
        }
        if (intent.getBooleanExtra(EXTRA_START_LISTENING, false)) {
            startListeningFromIntent.value = true
        }
    }

    override fun onStart() {
        super.onStart()
        ZoyaStateManager.onAppForegrounded()
    }

    override fun onStop() {
        super.onStop()
        ZoyaStateManager.onAppBackgrounded()
    }

    companion object {
        const val EXTRA_OPEN_API_KEY_DIALOG = "extra_open_api_key_dialog"
        const val EXTRA_START_LISTENING = "extra_start_listening"
        const val EXTRA_OPEN_LIVE_CAMERA = "extra_open_live_camera"
    }
}

@Composable
fun MaxVoiceAssistantApp(
    themeStyle: MaxThemeStyle,
    onSelectThemeStyle: (MaxThemeStyle) -> Unit,
    openApiKeyRequested: Boolean = false,
    onConsumeOpenApiKeyRequest: () -> Unit = {},
    startListeningRequested: Boolean = false,
    onConsumeStartListeningRequest: () -> Unit = {}
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val isDarkTheme = themeStyle.isDark

    val zoyaState by ZoyaStateManager.state.collectAsStateWithLifecycle()
    val isServiceRunning by ZoyaStateManager.isServiceRunning.collectAsStateWithLifecycle()
    val transcriptText by ZoyaStateManager.lastTranscript.collectAsStateWithLifecycle()
    val userTranscript by ZoyaStateManager.userTranscript.collectAsStateWithLifecycle()
    val micLevel by ZoyaStateManager.micLevel.collectAsStateWithLifecycle()
    val wakeWordEngineState by ZoyaStateManager.wakeWordEngineState.collectAsStateWithLifecycle()
    val wakeWordDownloadProgress by ZoyaStateManager.wakeWordDownloadProgress.collectAsStateWithLifecycle()
    val hasApiKey by ZoyaStateManager.hasApiKey.collectAsStateWithLifecycle()
    val isUsingCustomApiKey by ZoyaStateManager.isUsingCustomApiKey.collectAsStateWithLifecycle()
    val isVoiceLockActive by ZoyaStateManager.isVoiceLockActive.collectAsStateWithLifecycle()
    val isScreenSharing by ScreenShareManager.isSharing.collectAsStateWithLifecycle()
    val latestWebsite by ZoyaStateManager.latestGeneratedWebsite.collectAsStateWithLifecycle()
    val isLiveCameraOpen by ZoyaStateManager.isLiveCameraOpen.collectAsStateWithLifecycle()
    val liveCameraUseFront by ZoyaStateManager.liveCameraUseFront.collectAsStateWithLifecycle()

    var currentTab by remember { mutableStateOf(MaxTab.HOME) }
    var showCaptions by remember { mutableStateOf(true) }
    var showApiKeyDialog by remember { mutableStateOf(false) }
    var showMemoriesDialog by remember { mutableStateOf(false) }
    var showVoiceLockDialog by remember { mutableStateOf(false) }
    var showWebsiteDialog by remember { mutableStateOf(false) }
    var showRoutinesDialog by remember { mutableStateOf(false) }
    var showVaultDialog by remember { mutableStateOf(false) }
    var showMacrosDialog by remember { mutableStateOf(false) }
    var showExpenseDialog by remember { mutableStateOf(false) }
    var showTaskTrackerDialog by remember { mutableStateOf(false) }
    var showAutoReplyDialog by remember { mutableStateOf(false) }
    var showCloudSyncDialog by remember { mutableStateOf(false) }
    var showAutoPilotScamDialog by remember { mutableStateOf(false) }
    var showInterpreterDialog by remember { mutableStateOf(false) }
    var showVideoSoundDialog by remember { mutableStateOf(false) }
    var showBriefingNotesDialog by remember { mutableStateOf(false) }
    var isMascotPinned by remember { mutableStateOf(false) }

    val currentCloudUser by GoogleSignInManager.currentUser.collectAsStateWithLifecycle()

    var isAccessibilityEnabled by remember { mutableStateOf(MaxAccessibilityService.isEnabled(context)) }
    var isNotificationAccessEnabled by remember { mutableStateOf(MaxNotificationListenerService.isEnabled(context)) }
    var canWriteSettings by remember { mutableStateOf(Settings.System.canWrite(context)) }

    var userName by remember { mutableStateOf(UserPrefsStore.getUserName(context)) }
    var selectedLanguage by remember { mutableStateOf(UserPrefsStore.getLanguage(context)) }
    var weatherState by remember { mutableStateOf(LiveWeatherUiState(isLoading = true)) }

    val snackbarHostState = remember { SnackbarHostState() }
    val uiScope = rememberCoroutineScope()

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                isAccessibilityEnabled = MaxAccessibilityService.isEnabled(context)
                isNotificationAccessEnabled = MaxNotificationListenerService.isEnabled(context)
                canWriteSettings = Settings.System.canWrite(context)
                MaxAccessibilityService.instance?.refreshOverlayVisibility()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            CloudSyncRepository.detachListeners()
        }
    }

    LaunchedEffect(currentCloudUser?.uid) {
        if (currentCloudUser != null) {
            CloudSyncRepository.attachPingsListenerIfSignedIn(context)
        } else {
            CloudSyncRepository.detachListeners()
        }
    }

    LaunchedEffect(latestWebsite) {
        if (latestWebsite != null) {
            showWebsiteDialog = true
        }
    }

    fun refreshWeather() {
        uiScope.launch {
            weatherState = weatherState.copy(isLoading = true)
            weatherState = withContext(Dispatchers.IO) {
                WeatherRepository.fetchCurrentWeather(context)
            }
        }
    }

    BackHandler(enabled = currentTab != MaxTab.HOME) {
        currentTab = MaxTab.HOME
    }

    LaunchedEffect(Unit) {
        ZoyaStateManager.refreshApiKeyStatus(context)
        refreshWeather()
    }

    LaunchedEffect(openApiKeyRequested) {
        if (openApiKeyRequested) {
            showApiKeyDialog = true
            onConsumeOpenApiKeyRequest()
        }
    }

    var permissionsGranted by remember { mutableStateOf(checkCorePermissionsGranted(context)) }

    LaunchedEffect(startListeningRequested, permissionsGranted) {
        if (startListeningRequested && permissionsGranted) {
            onConsumeStartListeningRequest()
            startMaxServiceAndListen(context)
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { _ ->
        permissionsGranted = checkCorePermissionsGranted(context)
        if (permissionsGranted) {
            startMaxService(context)
            refreshWeather()
        }
    }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        refreshWeather()
    }

    val homePhotoOcrLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            uiScope.launch {
                val res = withContext(Dispatchers.IO) {
                    DocumentOcrHelper.analyzeUri(context, uri)
                }
                snackbarHostState.showSnackbar(res.take(90))
            }
        }
    }

    val screenCaptureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val data = result.data
        if (result.resultCode == Activity.RESULT_OK && data != null) {
            ScreenShareManager.startScreenShare(context, result.resultCode, data)
            uiScope.launch {
                snackbarHostState.showSnackbar("Screen Vision ON — Max ab aapki screen dekh sakta hai!")
            }
        } else {
            uiScope.launch {
                snackbarHostState.showSnackbar("Screen sharing cancel ki gayi.")
            }
        }
    }

    LaunchedEffect(permissionsGranted) {
        if (permissionsGranted) {
            startMaxService(context)
        }
    }

    val backgroundGradient = when (themeStyle) {
        MaxThemeStyle.NEON -> Brush.verticalGradient(listOf(NeonBgTop, NeonBgMid, NeonBgBottom))
        MaxThemeStyle.PURPLE -> Brush.verticalGradient(listOf(PurpleBgTop, PurpleBgMid, PurpleBgBottom))
        MaxThemeStyle.DARK -> Brush.verticalGradient(listOf(DarkBgTop, DarkBgMid, DarkBgBottom))
        MaxThemeStyle.LIGHT -> Brush.verticalGradient(listOf(WarmBgTop, WarmBgMid, WarmBgBottom))
    }

    val handlePrimaryVoiceTrigger: () -> Unit = {
        if (!permissionsGranted) {
            ZoyaStateManager.updateTranscript("Pehle mic permission allow karein.")
        } else if (isServiceRunning) {
            if (zoyaState == ZoyaState.IDLE || zoyaState == ZoyaState.OFFLINE) {
                ZoyaStateManager.triggerManualWake()
            } else {
                ZoyaStateManager.stopActiveSession()
            }
        } else {
            startMaxServiceAndListen(context)
            ZoyaStateManager.updateTranscript("Max connect ho raha hai... bolne ke liye ready raho!")
        }
    }

    val handleToggleScreenShare: () -> Unit = {
        if (isScreenSharing) {
            ScreenShareManager.stopScreenShare(context)
            uiScope.launch {
                snackbarHostState.showSnackbar("Screen Vision band kar diya gaya.")
            }
        } else {
            val mpm = context.getSystemService(MediaProjectionManager::class.java)
            if (mpm != null) {
                screenCaptureLauncher.launch(mpm.createScreenCaptureIntent())
            }
        }
    }

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .testTag("root_scaffold"),
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        containerColor = Color.Transparent,
        bottomBar = {
            if (permissionsGranted) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .windowInsetsPadding(WindowInsets.navigationBars),
                    contentAlignment = Alignment.Center
                ) {
                    MaxEliteBottomNavBar(
                        currentTab = currentTab,
                        isSessionActive = zoyaState == ZoyaState.LISTENING ||
                            zoyaState == ZoyaState.THINKING ||
                            zoyaState == ZoyaState.SPEAKING,
                        isDarkTheme = isDarkTheme,
                        themeStyle = themeStyle,
                        onSelectTab = { currentTab = it },
                        onCenterMicClick = handlePrimaryVoiceTrigger
                    )
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(backgroundGradient)
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            if (!permissionsGranted) {
                PermissionsOnboardingScreen(
                    hasApiKey = hasApiKey,
                    isDarkTheme = isDarkTheme,
                    onOpenApiKeySettings = { showApiKeyDialog = true },
                    onGrantClick = {
                        val requested = mutableListOf(
                            Manifest.permission.RECORD_AUDIO,
                            Manifest.permission.READ_CONTACTS,
                            Manifest.permission.CALL_PHONE,
                            Manifest.permission.ACCESS_COARSE_LOCATION
                        )
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            requested.add(Manifest.permission.POST_NOTIFICATIONS)
                        }
                        permissionLauncher.launch(requested.toTypedArray())
                    }
                )
            } else {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    MaxEliteTopBar(
                        userName = userName,
                        isDarkTheme = isDarkTheme,
                        hasApiKey = hasApiKey,
                        onToggleCaptions = { showCaptions = !showCaptions },
                        onOpenApiKeyDialog = { showApiKeyDialog = true },
                        onOpenSettingsTab = { currentTab = MaxTab.SETTINGS }
                    )

                    when (currentTab) {
                        MaxTab.HOME -> HomeDashboardContent(
                            zoyaState = zoyaState,
                            isServiceRunning = isServiceRunning,
                            micLevel = micLevel,
                            userTranscript = userTranscript,
                            assistantTranscript = transcriptText,
                            showCaptions = showCaptions,
                            hasApiKey = hasApiKey,
                            weatherState = weatherState,
                            isScreenSharing = isScreenSharing,
                            selectedLanguage = selectedLanguage,
                            wakeWordEngineState = wakeWordEngineState,
                            wakeWordDownloadProgress = wakeWordDownloadProgress,
                            isVoiceLockActive = isVoiceLockActive,
                            isDarkTheme = isDarkTheme,
                            themeStyle = themeStyle,
                            isMascotPinned = isMascotPinned,
                            onTogglePinMascot = {
                                isMascotPinned = !isMascotPinned
                                uiScope.launch {
                                    snackbarHostState.showSnackbar(
                                        if (isMascotPinned) "Thinking Mascot ON — Drag karke kahin bhi set karein, Sir!"
                                        else "Mascot hidden (Thinking mode me auto-show hoga)."
                                    )
                                }
                            },
                            onOpenOcrScanner = {
                                homePhotoOcrLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            hasGeneratedWebsite = latestWebsite != null,
                            onOpenGeneratedWebsite = {
                                if (latestWebsite != null) {
                                    showWebsiteDialog = true
                                } else {
                                    currentTab = MaxTab.CHAT
                                    uiScope.launch {
                                        snackbarHostState.showSnackbar("Bolein ya likhein: 'Ek website banao', Sir!")
                                    }
                                }
                            },
                            onOpenLiveCamera = { ZoyaStateManager.openLiveCameraVision(false) },
                            onOpenRoutines = { showRoutinesDialog = true },
                            onOpenVault = { showVaultDialog = true },
                            onOpenMacros = { showMacrosDialog = true },
                            onOpenExpenses = { showExpenseDialog = true },
                            onOpenTaskTracker = { showTaskTrackerDialog = true },
                            onOpenAutoReply = { showAutoReplyDialog = true },
                            onOpenCloudSync = { showCloudSyncDialog = true },
                            onOpenAutoPilotAndScam = { showAutoPilotScamDialog = true },
                            onOpenInterpreter = { showInterpreterDialog = true },
                            onOpenVideoSoundExplain = { showVideoSoundDialog = true },
                            onOpenBriefingNotes = { showBriefingNotesDialog = true },
                            onOrbClick = handlePrimaryVoiceTrigger,
                            onOrbLongPress = {
                                if (isServiceRunning) {
                                    stopMaxService(context)
                                    uiScope.launch { snackbarHostState.showSnackbar("Max powered off") }
                                } else {
                                    startMaxService(context)
                                    uiScope.launch { snackbarHostState.showSnackbar("Max standby active") }
                                }
                            },
                            onOpenApiKeyDialog = { showApiKeyDialog = true },
                            onOpenVoiceLock = { showVoiceLockDialog = true },
                            onRefreshWeather = {
                                val hasLoc = ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.ACCESS_COARSE_LOCATION
                                ) == PackageManager.PERMISSION_GRANTED
                                if (!hasLoc) {
                                    locationPermissionLauncher.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
                                } else {
                                    refreshWeather()
                                }
                            },
                            onToggleScreenShare = handleToggleScreenShare,
                            onOpenMemories = { showMemoriesDialog = true },
                            onCycleLanguage = {
                                selectedLanguage = selectedLanguage.next()
                                UserPrefsStore.setLanguage(context, selectedLanguage)
                                uiScope.launch {
                                    snackbarHostState.showSnackbar("Language: ${selectedLanguage.label}")
                                }
                            },
                            modifier = Modifier.weight(1f)
                        )

                        MaxTab.CHAT -> ChatScreen(
                            isDarkTheme = isDarkTheme,
                            onOpenWebsitePreview = { showWebsiteDialog = true },
                            modifier = Modifier.weight(1f)
                        )

                        MaxTab.SETTINGS -> SettingsScreen(
                            isDarkTheme = isDarkTheme,
                            themeStyle = themeStyle,
                            onSelectThemeStyle = onSelectThemeStyle,
                            userName = userName,
                            onUserNameSaved = { userName = it },
                            selectedLanguage = selectedLanguage,
                            onCycleLanguage = {
                                selectedLanguage = selectedLanguage.next()
                                UserPrefsStore.setLanguage(context, selectedLanguage)
                            },
                            hasApiKey = hasApiKey,
                            isUsingCustomApiKey = isUsingCustomApiKey,
                            isServiceRunning = isServiceRunning,
                            wakeWordEngineState = wakeWordEngineState,
                            wakeWordDownloadProgress = wakeWordDownloadProgress,
                            isVoiceLockActive = isVoiceLockActive,
                            isAccessibilityEnabled = isAccessibilityEnabled,
                            isNotificationAccessEnabled = isNotificationAccessEnabled,
                            canWriteSettings = canWriteSettings,
                            onOpenApiKeySettings = { showApiKeyDialog = true },
                            onOpenVoiceLock = { showVoiceLockDialog = true },
                            onRequestLocationOrRefreshWeather = { refreshWeather() },
                            onShowSnackbar = { msg ->
                                uiScope.launch { snackbarHostState.showSnackbar(msg) }
                            },
                            modifier = Modifier.weight(1f),
                            onOpenRoutines = { showRoutinesDialog = true },
                            onOpenVault = { showVaultDialog = true },
                            onOpenMacros = { showMacrosDialog = true },
                            onOpenExpenses = { showExpenseDialog = true },
                            onOpenTaskTracker = { showTaskTrackerDialog = true },
                            onOpenAutoReply = { showAutoReplyDialog = true },
                            onOpenCloudSync = { showCloudSyncDialog = true },
                            onOpenAutoPilotAndScam = { showAutoPilotScamDialog = true },
                            onOpenInterpreter = { showInterpreterDialog = true },
                            onOpenVideoSoundExplain = { showVideoSoundDialog = true },
                            onOpenBriefingNotes = { showBriefingNotesDialog = true }
                        )

                        MaxTab.UPDATES -> UpdatesScreen(
                            isDarkTheme = isDarkTheme,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            // Draggable Thinking Mode Mascot + live speech caption bubble over the app UI
            DraggableThinkingMascotOverlay(
                visible = permissionsGranted && (zoyaState == ZoyaState.THINKING || isMascotPinned),
                zoyaState = zoyaState,
                userTranscript = userTranscript,
                assistantTranscript = transcriptText,
                isDarkTheme = isDarkTheme,
                onMascotTap = handlePrimaryVoiceTrigger,
                onDismissPin = { isMascotPinned = false }
            )

            if (showApiKeyDialog) {
                ApiKeySettingsDialog(
                    onDismiss = { showApiKeyDialog = false }
                )
            }

            if (showMemoriesDialog) {
                MemoriesDialog(
                    onDismiss = { showMemoriesDialog = false }
                )
            }

            if (showVoiceLockDialog) {
                VoiceLockDialog(
                    onDismiss = {
                        showVoiceLockDialog = false
                        ZoyaStateManager.refreshVoiceLockStatus(context)
                    }
                )
            }

            if (showWebsiteDialog && latestWebsite != null) {
                latestWebsite?.let { site ->
                    MiniWebsitePreviewDialog(
                        website = site,
                        isDarkTheme = isDarkTheme,
                        onDismiss = { showWebsiteDialog = false },
                        onCopied = { msg ->
                            uiScope.launch { snackbarHostState.showSnackbar(msg) }
                        }
                    )
                }
            }

            if (isLiveCameraOpen) {
                CameraVisionSheet(
                    initialUseFront = liveCameraUseFront,
                    onDismiss = { ZoyaStateManager.closeLiveCameraVision() }
                )
            }

            if (showRoutinesDialog) {
                SmartRoutinesDialog(
                    isDarkTheme = isDarkTheme,
                    onDismiss = { showRoutinesDialog = false },
                    onFeedback = { msg ->
                        uiScope.launch { snackbarHostState.showSnackbar(msg) }
                    }
                )
            }

            if (showVaultDialog) {
                SafeFileVaultDialog(
                    isDarkTheme = isDarkTheme,
                    onDismiss = { showVaultDialog = false },
                    onFeedback = { msg ->
                        uiScope.launch { snackbarHostState.showSnackbar(msg) }
                    }
                )
            }

            if (showMacrosDialog) {
                PowerMacrosDialog(
                    isDarkTheme = isDarkTheme,
                    onDismiss = { showMacrosDialog = false },
                    onFeedback = { msg ->
                        uiScope.launch { snackbarHostState.showSnackbar(msg) }
                    }
                )
            }

            if (showExpenseDialog) {
                ExpenseBrainDialog(
                    isDarkTheme = isDarkTheme,
                    onDismiss = { showExpenseDialog = false },
                    onFeedback = { msg ->
                        uiScope.launch { snackbarHostState.showSnackbar(msg) }
                    }
                )
            }

            if (showTaskTrackerDialog) {
                TaskTrackerDialog(
                    isDarkTheme = isDarkTheme,
                    onDismiss = { showTaskTrackerDialog = false },
                    onFeedback = { msg ->
                        uiScope.launch { snackbarHostState.showSnackbar(msg) }
                    }
                )
            }

            if (showAutoReplyDialog) {
                WhatsAppAutoReplyDialog(
                    isDarkTheme = isDarkTheme,
                    onDismiss = { showAutoReplyDialog = false },
                    onFeedback = { msg ->
                        uiScope.launch { snackbarHostState.showSnackbar(msg) }
                    }
                )
            }

            if (showCloudSyncDialog) {
                CloudBrainSyncDialog(
                    isDarkTheme = isDarkTheme,
                    onDismiss = { showCloudSyncDialog = false },
                    onFeedback = { msg ->
                        uiScope.launch { snackbarHostState.showSnackbar(msg) }
                    }
                )
            }

            if (showAutoPilotScamDialog) {
                AutoPilotAndScamDialog(
                    isDarkTheme = isDarkTheme,
                    onDismiss = { showAutoPilotScamDialog = false },
                    onFeedback = { msg ->
                        uiScope.launch { snackbarHostState.showSnackbar(msg) }
                    }
                )
            }

            if (showInterpreterDialog) {
                VoiceInterpreterDialog(
                    isDarkTheme = isDarkTheme,
                    onDismiss = { showInterpreterDialog = false },
                    onFeedback = { msg ->
                        uiScope.launch { snackbarHostState.showSnackbar(msg) }
                    }
                )
            }

            if (showVideoSoundDialog) {
                MediaSoundVideoAnalyzerDialog(
                    isDarkTheme = isDarkTheme,
                    onDismiss = { showVideoSoundDialog = false },
                    onFeedback = { msg ->
                        uiScope.launch { snackbarHostState.showSnackbar(msg) }
                    }
                )
            }

            if (showBriefingNotesDialog) {
                DailyBriefingAndNotesDialog(
                    isDarkTheme = isDarkTheme,
                    onDismiss = { showBriefingNotesDialog = false },
                    onFeedback = { msg ->
                        uiScope.launch { snackbarHostState.showSnackbar(msg) }
                    }
                )
            }
        }
    }
}

@Composable
fun PermissionsOnboardingScreen(
    hasApiKey: Boolean,
    isDarkTheme: Boolean,
    onOpenApiKeySettings: () -> Unit,
    onGrantClick: () -> Unit
) {
    val textPrimary = if (isDarkTheme) Color.White else Color(0xFF1F1215)
    val textSecondary = if (isDarkTheme) Color(0xFFA1A1AA) else Color(0xFF6B4C51)
    val cardBg = if (isDarkTheme) Color(0x99181520) else Color(0xBDFFFFFF)
    val cardBorder = if (isDarkTheme) Color.White.copy(alpha = 0.12f) else Color.White
    val accent = Color(0xFFE11D48)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Spacer(modifier = Modifier.height(18.dp))
            Box(
                modifier = Modifier
                    .size(88.dp)
                    .background(accent.copy(alpha = 0.14f), CircleShape)
                    .border(2.dp, accent, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Security,
                    contentDescription = null,
                    modifier = Modifier.size(44.dp),
                    tint = accent
                )
            }

            Spacer(modifier = Modifier.height(18.dp))

            Text(
                text = "Awaken Max",
                fontFamily = PlayfairDisplayFamily,
                fontSize = 32.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                color = textPrimary
            )

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = "Maps navigation, background music, WhatsApp, calls aur live screen vision ke liye basic permissions allow karein.",
                fontSize = 13.sp,
                textAlign = TextAlign.Center,
                color = textSecondary,
                lineHeight = 20.sp,
                modifier = Modifier.padding(horizontal = 8.dp)
            )

            Spacer(modifier = Modifier.height(22.dp))

            PermissionExplanationCard(
                icon = Icons.Rounded.Mic,
                title = "Microphone",
                description = "'Hey Max' wake-word aur real-time Hinglish voice chat ke liye.",
                cardBg = cardBg,
                cardBorder = cardBorder,
                textPrimary = textPrimary,
                textSecondary = textSecondary,
                accent = accent
            )
            Spacer(modifier = Modifier.height(10.dp))
            PermissionExplanationCard(
                icon = Icons.Rounded.ContactPage,
                title = "Contacts & Direct Call",
                description = "Naam bolkar phone call ya WhatsApp message bhejne ke liye.",
                cardBg = cardBg,
                cardBorder = cardBorder,
                textPrimary = textPrimary,
                textSecondary = textSecondary,
                accent = accent
            )
            Spacer(modifier = Modifier.height(10.dp))
            PermissionExplanationCard(
                icon = Icons.Rounded.LocationOn,
                title = "Coarse Location & Notifications",
                description = "Live city weather card aur background mic active rakhne ke liye.",
                cardBg = cardBg,
                cardBorder = cardBorder,
                textPrimary = textPrimary,
                textSecondary = textSecondary,
                accent = accent
            )
        }

        Spacer(modifier = Modifier.height(18.dp))

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedButton(
                onClick = onOpenApiKeySettings,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("onboarding_api_key_button"),
                border = BorderStroke(
                    width = 1.dp,
                    color = if (!hasApiKey) Color(0xFFF59E0B) else Color(0xFF10B981)
                ),
                shape = RoundedCornerShape(14.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Key,
                    contentDescription = null,
                    tint = if (!hasApiKey) Color(0xFFD97706) else Color(0xFF059669),
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (!hasApiKey) "SET GEMINI API KEY" else "GEMINI API KEY CONFIGURED ✓",
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp,
                    color = textPrimary
                )
            }

            Button(
                onClick = onGrantClick,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .testTag("grant_permissions_button"),
                colors = ButtonDefaults.buttonColors(
                    containerColor = accent,
                    contentColor = Color.White
                ),
                shape = RoundedCornerShape(16.dp)
            ) {
                Text(
                    text = "EMPOWER MAX",
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.6.sp,
                    fontSize = 14.sp
                )
            }
        }
    }
}

@Composable
fun PermissionExplanationCard(
    icon: ImageVector,
    title: String,
    description: String,
    cardBg: Color,
    cardBorder: Color,
    textPrimary: Color,
    textSecondary: Color,
    accent: Color
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(cardBg, RoundedCornerShape(16.dp))
            .border(1.dp, cardBorder, RoundedCornerShape(16.dp))
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .background(accent.copy(alpha = 0.12f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(20.dp), tint = accent)
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = textPrimary)
            Spacer(modifier = Modifier.height(2.dp))
            Text(text = description, fontSize = 12.sp, color = textSecondary, lineHeight = 16.sp)
        }
    }
}

private fun checkCorePermissionsGranted(context: Context): Boolean {
    val required = mutableListOf(
        Manifest.permission.RECORD_AUDIO,
        Manifest.permission.READ_CONTACTS,
        Manifest.permission.CALL_PHONE
    )
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        required.add(Manifest.permission.POST_NOTIFICATIONS)
    }
    return required.all {
        ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
    }
}

private fun startMaxService(context: Context) {
    val intent = Intent(context, BackgroundAudioService::class.java)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        context.startForegroundService(intent)
    } else {
        context.startService(intent)
    }
}

private fun startMaxServiceAndListen(context: Context) {
    val intent = Intent(context, BackgroundAudioService::class.java).apply {
        action = BackgroundAudioService.ACTION_START_AND_LISTEN
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        context.startForegroundService(intent)
    } else {
        context.startService(intent)
    }
}

private fun stopMaxService(context: Context) {
    val intent = Intent(context, BackgroundAudioService::class.java)
    context.stopService(intent)
}
