package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.AddToHomeScreen
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Navigation
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.AutoMode
import androidx.compose.material.icons.rounded.BrightnessHigh
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.FolderSpecial
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.ImageSearch
import androidx.compose.material.icons.rounded.MarkChatRead
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.SmartToy
import androidx.compose.material.icons.rounded.Sos
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.WbTwilight
import androidx.compose.material3.Slider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableFloatStateOf
import com.example.AndroidSpeechDictationHelper
import com.example.DocumentOcrHelper
import com.example.TextChatClient
import com.example.WakeWordEngineState
import com.example.ZoyaQuickSettingsTileService
import com.example.ZoyaStateManager
import com.example.accessibility.MaxAccessibilityService
import com.example.accessibility.MaxNotificationListenerService
import com.example.data.MaxLanguage
import com.example.data.MaxRepository
import com.example.data.MaxThemeStyle
import com.example.data.MaxVoiceMood
import com.example.data.MaxVoiceProfile
import com.example.data.UserPrefsStore
import com.example.ui.components.WakeWordStatusBadge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ChatScreen(
    isDarkTheme: Boolean,
    modifier: Modifier = Modifier,
    onOpenWebsitePreview: () -> Unit = {}
) {
    val context = LocalContext.current
    val messages by MaxRepository.observeChatMessages(context).collectAsStateWithLifecycle(initialValue = emptyList())
    val latestWebsite by ZoyaStateManager.latestGeneratedWebsite.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var inputText by remember { mutableStateOf("") }
    var isSending by remember { mutableStateOf(false) }
    var isDictating by remember { mutableStateOf(false) }

    val cardBg = if (isDarkTheme) Color(0xB315141D) else Color(0xC7FFFFFF)
    val cardBorder = if (isDarkTheme) Color.White.copy(alpha = 0.1f) else Color.White.copy(alpha = 0.9f)
    val textPrimary = if (isDarkTheme) Color.White else Color(0xFF1F1215)
    val textSecondary = if (isDarkTheme) Color(0xFFA1A1AA) else Color(0xFF6B4C51)
    val accent = MaterialTheme.colorScheme.primary

    val speechDictation = remember {
        AndroidSpeechDictationHelper(
            context = context,
            onPartialResult = { partial -> inputText = partial },
            onFinalResult = { spoken ->
                inputText = ""
                if (!isSending) {
                    isSending = true
                    scope.launch {
                        withContext(Dispatchers.IO) {
                            TextChatClient.sendUserText(context, spoken)
                        }
                        isSending = false
                    }
                }
            },
            onStateChanged = { listening -> isDictating = listening },
            onError = { msg ->
                ZoyaStateManager.updateTranscript(msg)
            }
        )
    }

    DisposableEffect(Unit) {
        onDispose { speechDictation.destroy() }
    }

    val photoOcrLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null && !isSending) {
            isSending = true
            scope.launch {
                withContext(Dispatchers.IO) {
                    DocumentOcrHelper.analyzeUri(context, uri)
                }
                isSending = false
            }
        }
    }

    val docOcrLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null && !isSending) {
            isSending = true
            scope.launch {
                withContext(Dispatchers.IO) {
                    DocumentOcrHelper.analyzeUri(context, uri)
                }
                isSending = false
            }
        }
    }

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.size - 1)
        }
    }

    val quickPrompts = listOf(
        "Flashlight on karo",
        "YouTube pe Arijit Singh chalao",
        "Spotify pe gaana bajao",
        "Screenshot lo",
        "Ad skip karo",
        "Ek modern portfolio website banao"
    )

    Column(
        modifier = modifier
            .fillMaxSize()
            .widthIn(max = 600.dp)
            .padding(horizontal = 16.dp)
            .testTag("chat_screen")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Max Live Conversation",
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                color = textPrimary
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = {
                        photoOcrLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    }
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ImageSearch,
                        contentDescription = "Scan Photo OCR",
                        tint = accent
                    )
                }
                IconButton(
                    onClick = {
                        docOcrLauncher.launch(arrayOf("application/pdf", "text/*", "application/msword"))
                    }
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Description,
                        contentDescription = "Read PDF or Document",
                        tint = accent
                    )
                }
                if (latestWebsite != null) {
                    IconButton(onClick = onOpenWebsitePreview) {
                        Icon(
                            imageVector = Icons.Rounded.Public,
                            contentDescription = "Preview Created Website",
                            tint = Color(0xFF10B981)
                        )
                    }
                }
                if (messages.isNotEmpty()) {
                    IconButton(onClick = { MaxRepository.clearChatAsync(context) }) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteSweep,
                            contentDescription = "Clear Chat History",
                            tint = textSecondary
                        )
                    }
                }
            }
        }

        // Quick command chips
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            quickPrompts.forEach { prompt ->
                Surface(
                    onClick = {
                        if (!isSending) {
                            isSending = true
                            scope.launch {
                                withContext(Dispatchers.IO) {
                                    TextChatClient.sendUserText(context, prompt)
                                }
                                isSending = false
                            }
                        }
                    },
                    color = cardBg,
                    shape = RoundedCornerShape(999.dp),
                    border = BorderStroke(1.dp, accent.copy(alpha = 0.25f))
                ) {
                    Text(
                        text = prompt,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        color = textPrimary,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                    )
                }
            }
        }

        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (messages.isEmpty()) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(20.dp))
                            .background(cardBg)
                            .border(1.dp, cardBorder, RoundedCornerShape(20.dp))
                            .padding(20.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Max se voice ya text me baat karein — jaise 'Patna ki location lagao' ya 'Background pe song chala do'. Sabhi chats yahan save rahengi.",
                            fontSize = 13.sp,
                            color = textSecondary
                        )
                    }
                }
            } else {
                items(messages, key = { it.id }) { msg ->
                    val isUser = msg.role == "user"
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start
                    ) {
                        Box(
                            modifier = Modifier
                                .widthIn(max = 290.dp)
                                .clip(
                                    RoundedCornerShape(
                                        topStart = 18.dp,
                                        topEnd = 18.dp,
                                        bottomStart = if (isUser) 18.dp else 4.dp,
                                        bottomEnd = if (isUser) 4.dp else 18.dp
                                    )
                                )
                                .background(
                                    if (isUser) accent else cardBg
                                )
                                .then(
                                    if (!isUser) Modifier.border(1.dp, cardBorder, RoundedCornerShape(18.dp))
                                    else Modifier
                                )
                                .padding(horizontal = 14.dp, vertical = 10.dp)
                        ) {
                            Text(
                                text = msg.text,
                                fontSize = 13.sp,
                                lineHeight = 19.sp,
                                color = if (isUser) Color.White else textPrimary
                            )
                        }
                    }
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Surface(
                onClick = {
                    if (isDictating) speechDictation.stopDictation()
                    else speechDictation.startDictation()
                },
                shape = CircleShape,
                color = if (isDictating) Color(0xFF10B981) else cardBg,
                border = BorderStroke(1.dp, if (isDictating) Color(0xFF10B981) else cardBorder),
                modifier = Modifier
                    .size(48.dp)
                    .testTag("chat_voice_dictate_button")
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = if (isDictating) Icons.Rounded.Stop else Icons.Rounded.Mic,
                        contentDescription = if (isDictating) "Stop Voice Dictation" else "High-Accuracy Google Voice Dictation",
                        tint = if (isDictating) Color.White else accent,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            OutlinedTextField(
                value = inputText,
                onValueChange = { inputText = it },
                placeholder = {
                    Text(
                        if (isDictating) "Sun raha hoon, Sir..." else "Max ko message ya command likhein...",
                        fontSize = 13.sp
                    )
                },
                singleLine = true,
                shape = RoundedCornerShape(24.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = cardBg,
                    unfocusedContainerColor = cardBg,
                    focusedBorderColor = accent,
                    unfocusedBorderColor = cardBorder,
                    focusedTextColor = textPrimary,
                    unfocusedTextColor = textPrimary
                ),
                modifier = Modifier
                    .weight(1f)
                    .testTag("chat_text_input")
            )

            Surface(
                onClick = {
                    val toSend = inputText.trim()
                    if (toSend.isNotEmpty() && !isSending) {
                        inputText = ""
                        isSending = true
                        scope.launch {
                            withContext(Dispatchers.IO) {
                                TextChatClient.sendUserText(context, toSend)
                            }
                            isSending = false
                        }
                    }
                },
                shape = CircleShape,
                color = accent,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("chat_send_button")
            ) {
                Box(contentAlignment = Alignment.Center) {
                    if (isSending) {
                        CircularProgressIndicator(
                            color = Color.White,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(20.dp)
                        )
                    } else {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Send,
                            contentDescription = "Send message to Max",
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun UpdatesScreen(
    isDarkTheme: Boolean,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val logs by MaxRepository.observeActivityLogs(context).collectAsStateWithLifecycle(initialValue = emptyList())
    val timeFormatter = remember { SimpleDateFormat("hh:mm a", Locale.getDefault()) }

    val cardBg = if (isDarkTheme) Color(0xB315141D) else Color(0xC7FFFFFF)
    val cardBorder = if (isDarkTheme) Color.White.copy(alpha = 0.1f) else Color.White.copy(alpha = 0.9f)
    val textPrimary = if (isDarkTheme) Color.White else Color(0xFF1F1215)
    val textSecondary = if (isDarkTheme) Color(0xFFA1A1AA) else Color(0xFF6B4C51)
    val accent = Color(0xFFE11D48)

    Column(
        modifier = modifier
            .fillMaxSize()
            .widthIn(max = 600.dp)
            .padding(horizontal = 16.dp)
            .testTag("updates_screen")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "Automation Updates",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = textPrimary
                )
                Text(
                    text = "Maps, Music, Calls & UI Actions performed by Max",
                    fontSize = 11.sp,
                    color = textSecondary
                )
            }
            if (logs.isNotEmpty()) {
                IconButton(onClick = { MaxRepository.clearActivityLogsAsync(context) }) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteSweep,
                        contentDescription = "Clear Updates",
                        tint = textSecondary
                    )
                }
            }
        }

        if (logs.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(cardBg)
                    .border(1.dp, cardBorder, RoundedCornerShape(20.dp))
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = Icons.Rounded.NotificationsActive,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(32.dp)
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Abhi koi automation task log nahi hua hai.\nMax ko bolein: 'Patna ki location lagao' ya 'Background pe song chala do'!",
                        fontSize = 13.sp,
                        color = textSecondary
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(logs, key = { it.id }) { entry ->
                    val icon = when (entry.category) {
                        "Navigation" -> Icons.Rounded.Navigation
                        "Music" -> Icons.Rounded.MusicNote
                        "Call" -> Icons.Rounded.Call
                        "Memory" -> Icons.Rounded.Psychology
                        "UI" -> Icons.Rounded.Bolt
                        else -> Icons.Rounded.AutoAwesome
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(cardBg)
                            .border(1.dp, cardBorder, RoundedCornerShape(18.dp))
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .background(accent.copy(alpha = 0.12f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(20.dp))
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = entry.title,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = textPrimary
                            )
                            Text(
                                text = entry.detail,
                                fontSize = 12.sp,
                                color = textSecondary
                            )
                        }
                        Text(
                            text = timeFormatter.format(Date(entry.timestamp)),
                            fontSize = 10.sp,
                            color = textSecondary
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun SettingsScreen(
    isDarkTheme: Boolean,
    themeStyle: MaxThemeStyle,
    onSelectThemeStyle: (MaxThemeStyle) -> Unit,
    userName: String,
    onUserNameSaved: (String) -> Unit,
    selectedLanguage: MaxLanguage,
    onCycleLanguage: () -> Unit,
    hasApiKey: Boolean,
    isUsingCustomApiKey: Boolean,
    isServiceRunning: Boolean,
    wakeWordEngineState: WakeWordEngineState,
    wakeWordDownloadProgress: Int,
    isVoiceLockActive: Boolean,
    isAccessibilityEnabled: Boolean,
    isNotificationAccessEnabled: Boolean,
    canWriteSettings: Boolean,
    onOpenApiKeySettings: () -> Unit,
    onOpenVoiceLock: () -> Unit,
    onRequestLocationOrRefreshWeather: (String) -> Unit,
    onShowSnackbar: (String) -> Unit,
    modifier: Modifier = Modifier,
    onOpenRoutines: () -> Unit = {},
    onOpenVault: () -> Unit = {},
    onOpenMacros: () -> Unit = {},
    onOpenExpenses: () -> Unit = {},
    onOpenTaskTracker: () -> Unit = {},
    onOpenAutoReply: () -> Unit = {},
    onOpenCloudSync: () -> Unit = {},
    onOpenAutoPilotAndScam: () -> Unit = {},
    onOpenInterpreter: () -> Unit = {},
    onOpenVideoSoundExplain: () -> Unit = {},
    onOpenBriefingNotes: () -> Unit = {}
) {
    val context = LocalContext.current
    var nameInput by remember(userName) { mutableStateOf(userName) }
    var cityInput by remember { mutableStateOf(UserPrefsStore.getManualCity(context)) }
    val savedSos = remember { UserPrefsStore.getSosContacts(context) }
    var sosContact1 by remember { mutableStateOf(savedSos.first) }
    var sosContact2 by remember { mutableStateOf(savedSos.second) }

    var floatingBubbleEnabled by remember { mutableStateOf(UserPrefsStore.isFloatingBubbleEnabled(context)) }
    var floatingCaptionsEnabled by remember { mutableStateOf(UserPrefsStore.isFloatingCaptionsEnabled(context)) }
    var edgeGlowEnabled by remember { mutableStateOf(UserPrefsStore.isEdgeGlowEnabled(context)) }

    var selectedVoiceProfile by remember { mutableStateOf(UserPrefsStore.getVoiceProfile(context)) }
    var selectedVoiceMood by remember { mutableStateOf(UserPrefsStore.getVoiceMood(context)) }
    var wakeSensitivity by remember { mutableFloatStateOf(UserPrefsStore.getWakeWordSensitivity(context)) }
    var convoGuardEnabled by remember { mutableStateOf(UserPrefsStore.isAutoConversationGuardEnabled(context)) }
    var instantBargeInEnabled by remember { mutableStateOf(UserPrefsStore.isInstantBargeInEnabled(context)) }
    var callerAnnouncerEnabled by remember { mutableStateOf(UserPrefsStore.isCallerAnnouncerEnabled(context)) }
    var autoQuietEnabled by remember { mutableStateOf(UserPrefsStore.isSingleTurnAutoQuietEnabled(context)) }
    var briefingEnabled by remember { mutableStateOf(UserPrefsStore.isMorningNightBriefingEnabled(context)) }
    var scamGuardEnabled by remember { mutableStateOf(UserPrefsStore.isScamGuardEnabled(context)) }
    var geoFenceEnabled by remember { mutableStateOf(UserPrefsStore.isGeoFenceEnabled(context)) }
    var earbudsWakeEnabled by remember { mutableStateOf(UserPrefsStore.isEarbudsWakeEnabled(context)) }

    val cardBg = if (isDarkTheme) Color(0xB315141D) else Color(0xC7FFFFFF)
    val cardBorder = if (isDarkTheme) Color.White.copy(alpha = 0.1f) else Color.White.copy(alpha = 0.9f)
    val textPrimary = if (isDarkTheme) Color.White else Color(0xFF1F1215)
    val textSecondary = if (isDarkTheme) Color(0xFFA1A1AA) else Color(0xFF6B4C51)
    val accent = MaterialTheme.colorScheme.primary

    Column(
        modifier = modifier
            .fillMaxSize()
            .widthIn(max = 600.dp)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .testTag("settings_screen"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "Max Control Center",
            fontSize = 17.sp,
            fontWeight = FontWeight.Bold,
            color = textPrimary
        )

        // 1. Gemini API Key Card
        Surface(
            onClick = onOpenApiKeySettings,
            color = cardBg,
            shape = RoundedCornerShape(18.dp),
            border = BorderStroke(1.dp, if (!hasApiKey) Color(0xFFF59E0B) else cardBorder),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("settings_api_key_card")
        ) {
            Row(
                modifier = Modifier.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .background(accent.copy(alpha = 0.12f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.Key, contentDescription = null, tint = accent)
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Gemini API Key",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = textPrimary
                    )
                    Text(
                        text = when {
                            !hasApiKey -> "Missing — Tap to paste your Gemini API Key"
                            isUsingCustomApiKey -> "Custom API Key Saved & Active"
                            else -> "Environment Key Active (Tap to override)"
                        },
                        fontSize = 12.sp,
                        color = if (!hasApiKey) Color(0xFFD97706) else Color(0xFF059669)
                    )
                }
            }
        }

        // 1b. Owner Voiceprint Lock ("Sirf meri awaaz pehchane")
        Surface(
            onClick = onOpenVoiceLock,
            color = cardBg,
            shape = RoundedCornerShape(18.dp),
            border = BorderStroke(
                1.dp,
                if (isVoiceLockActive) Color(0xFF10B981).copy(alpha = 0.7f) else cardBorder
            ),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("settings_voice_lock_card")
        ) {
            Row(
                modifier = Modifier.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .background(
                            if (isVoiceLockActive) Color(0x2610B981) else accent.copy(alpha = 0.12f),
                            CircleShape
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Rounded.Shield,
                        contentDescription = null,
                        tint = if (isVoiceLockActive) Color(0xFF059669) else accent
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Voice Lock (Sirf Meri Awaaz)",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = textPrimary
                    )
                    Text(
                        text = if (isVoiceLockActive) {
                            "ACTIVE ✓ — Max sirf aapki (Sir) awaaz par respond karega"
                        } else {
                            "Tap karke apni awaaz enroll karein (baki logon ko ignore karega)"
                        },
                        fontSize = 12.sp,
                        color = if (isVoiceLockActive) Color(0xFF059669) else textSecondary
                    )
                }
            }
        }

        // 2. Accessibility UI Automation, Rainbow Edge Glow & Floating Captions
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(cardBg)
                .border(1.dp, cardBorder, RoundedCornerShape(18.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(Icons.Rounded.AccessibilityNew, contentDescription = null, tint = accent)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "System Automation, Mascot & Edge Glow",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = textPrimary
                    )
                    Text(
                        text = if (isAccessibilityEnabled) {
                            "Enabled ✓ — Auto-tap, swipe, screenshot, lock & floating overlay active"
                        } else {
                            "Enable Accessibility so Max can click apps, swipe Reels/Shorts & show screen overlay"
                        },
                        fontSize = 11.sp,
                        color = if (isAccessibilityEnabled) Color(0xFF059669) else textSecondary
                    )
                }
            }

            Button(
                onClick = { MaxAccessibilityService.openAccessibilitySettings(context) },
                colors = ButtonDefaults.buttonColors(containerColor = accent),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("open_accessibility_settings_button")
            ) {
                Text(
                    text = if (isAccessibilityEnabled) "Accessibility Service Active ✓" else "Enable Accessibility Automation",
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Floating Mascot over Apps", fontSize = 13.sp, color = textPrimary)
                Switch(
                    checked = floatingBubbleEnabled,
                    onCheckedChange = { checked ->
                        floatingBubbleEnabled = checked
                        UserPrefsStore.setFloatingBubbleEnabled(context, checked)
                        MaxAccessibilityService.instance?.refreshOverlayVisibility()
                    }
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Screen Speech Captions Bubble", fontSize = 13.sp, color = textPrimary)
                Switch(
                    checked = floatingCaptionsEnabled,
                    onCheckedChange = { checked ->
                        floatingCaptionsEnabled = checked
                        UserPrefsStore.setFloatingCaptionsEnabled(context, checked)
                        MaxAccessibilityService.instance?.refreshOverlayVisibility()
                    }
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Rainbow Neon Screen Edge Glow", fontSize = 13.sp, color = textPrimary)
                Switch(
                    checked = edgeGlowEnabled,
                    onCheckedChange = { checked ->
                        edgeGlowEnabled = checked
                        UserPrefsStore.setEdgeGlowEnabled(context, checked)
                        MaxAccessibilityService.instance?.refreshOverlayVisibility()
                    }
                )
            }
        }

        // 2b. Notification Reader & Brightness Control Access
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(cardBg)
                .border(1.dp, cardBorder, RoundedCornerShape(18.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.NotificationsActive, contentDescription = null, tint = accent)
                    Column {
                        Text("Notifications & Missed Calls Reader", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = textPrimary)
                        Text(
                            if (isNotificationAccessEnabled) "Allowed ✓ (OTP Privacy Protected)" else "Tap Allow to read/clear notifications",
                            fontSize = 11.sp,
                            color = if (isNotificationAccessEnabled) Color(0xFF059669) else textSecondary
                        )
                    }
                }
                OutlinedButton(
                    onClick = { MaxNotificationListenerService.openNotificationAccessSettings(context) },
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text(if (isNotificationAccessEnabled) "Active ✓" else "Allow", fontSize = 12.sp)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.BrightnessHigh, contentDescription = null, tint = accent)
                    Column {
                        Text("Direct Brightness Control", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = textPrimary)
                        Text(
                            if (canWriteSettings) "Write Settings Allowed ✓" else "Tap Allow for instant voice brightness",
                            fontSize = 11.sp,
                            color = if (canWriteSettings) Color(0xFF059669) else textSecondary
                        )
                    }
                }
                OutlinedButton(
                    onClick = {
                        try {
                            val intent = Intent(
                                Settings.ACTION_MANAGE_WRITE_SETTINGS,
                                Uri.parse("package:${context.packageName}")
                            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            context.startActivity(intent)
                        } catch (_: Exception) {
                            onShowSnackbar("System Settings > Modify System Settings se allow karein, Sir.")
                        }
                    },
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text(if (canWriteSettings) "Active ✓" else "Allow", fontSize = 12.sp)
                }
            }
        }

        // 3. Emergency SOS 2 Contacts
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(cardBg)
                .border(1.dp, cardBorder, RoundedCornerShape(18.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Rounded.Sos, contentDescription = null, tint = Color(0xFFEF4444))
                Text("Emergency SOS Contacts (Max 2)", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = textPrimary)
            }
            OutlinedTextField(
                value = sosContact1,
                onValueChange = { sosContact1 = it },
                label = { Text("SOS Number 1 (with country code)") },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = sosContact2,
                onValueChange = { sosContact2 = it },
                label = { Text("SOS Number 2 (optional)") },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            )
            Button(
                onClick = {
                    UserPrefsStore.setSosContacts(context, sosContact1, sosContact2)
                    onShowSnackbar("SOS Contacts saved, Sir!")
                },
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEF4444)),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Save SOS Contacts", color = Color.White, fontWeight = FontWeight.Bold)
            }
        }

        // 4. Personalization (User Name + Weather City)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(cardBg)
                .border(1.dp, cardBorder, RoundedCornerShape(18.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Rounded.Person, contentDescription = null, tint = accent)
                Text("Personalization & Weather", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = textPrimary)
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = nameInput,
                    onValueChange = { nameInput = it },
                    label = { Text("Your Title (e.g. Sir)") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f)
                )
                Button(
                    onClick = {
                        UserPrefsStore.setUserName(context, nameInput)
                        onUserNameSaved(UserPrefsStore.getUserName(context))
                        onShowSnackbar("Greeting name saved!")
                    },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = accent)
                ) {
                    Text("Save", color = Color.White)
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = cityInput,
                    onValueChange = { cityInput = it },
                    label = { Text("City override (optional)") },
                    placeholder = { Text("Auto GPS / e.g. Munger, Patna") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f)
                )
                Button(
                    onClick = {
                        UserPrefsStore.setManualCity(context, cityInput)
                        onRequestLocationOrRefreshWeather(cityInput)
                        onShowSnackbar("Weather updated!")
                    },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = accent)
                ) {
                    Icon(Icons.Rounded.LocationOn, contentDescription = "Update City Weather", tint = Color.White)
                }
            }
        }

        // 5. Language, 4 Themes, Speech Accuracy & Quick Tile
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(cardBg)
                .border(1.dp, cardBorder, RoundedCornerShape(18.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onCycleLanguage() },
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Rounded.Translate, contentDescription = null, tint = accent)
                    Text("Voice Language", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = textPrimary)
                }
                Text(
                    text = "${selectedLanguage.label} (Tap to switch)",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = accent
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Rounded.Palette, contentDescription = null, tint = accent)
                Text("App Theme", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = textPrimary)
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                MaxThemeStyle.entries.forEach { style ->
                    val selected = style == themeStyle
                    Surface(
                        onClick = { onSelectThemeStyle(style) },
                        color = if (selected) accent.copy(alpha = 0.2f) else cardBg,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, if (selected) accent else cardBorder)
                    ) {
                        Text(
                            text = style.label,
                            fontSize = 12.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            color = if (selected) accent else textPrimary,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                }
            }

            // 5b. Voice Profile, Mood, Wake Sensitivity & Smart Conversation Guards
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Rounded.GraphicEq, contentDescription = null, tint = accent)
                Text("Max Voice Profile & Mood", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = textPrimary)
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                MaxVoiceProfile.entries.forEach { profile ->
                    val selected = profile == selectedVoiceProfile
                    Surface(
                        onClick = {
                            selectedVoiceProfile = profile
                            UserPrefsStore.setVoiceProfile(context, profile)
                            onShowSnackbar("Voice set to ${profile.label}, Sir!")
                        },
                        color = if (selected) accent.copy(alpha = 0.2f) else cardBg,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, if (selected) accent else cardBorder)
                    ) {
                        Text(
                            text = profile.label,
                            fontSize = 12.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            color = if (selected) accent else textPrimary,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                MaxVoiceMood.entries.forEach { mood ->
                    val selected = mood == selectedVoiceMood
                    Surface(
                        onClick = {
                            selectedVoiceMood = mood
                            UserPrefsStore.setVoiceMood(context, mood)
                            onShowSnackbar("Voice mood: ${mood.label}")
                        },
                        color = if (selected) accent.copy(alpha = 0.2f) else cardBg,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, if (selected) accent else cardBorder)
                    ) {
                        Text(
                            text = mood.label,
                            fontSize = 12.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            color = if (selected) accent else textPrimary,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                }
            }

            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("'MAX' Wake-Word Sensitivity", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = textPrimary)
                    Text("${(wakeSensitivity * 100).toInt()}%", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = accent)
                }
                Slider(
                    value = wakeSensitivity,
                    onValueChange = { value ->
                        wakeSensitivity = value
                        UserPrefsStore.setWakeWordSensitivity(context, value)
                    },
                    valueRange = 0.2f..1.0f,
                    modifier = Modifier.testTag("wake_sensitivity_slider")
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Auto Human-Conversation Guard", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = textPrimary)
                    Text("Dusre se baat karte waqt Max beech me nahi bolega", fontSize = 11.sp, color = textSecondary)
                }
                Switch(
                    checked = convoGuardEnabled,
                    onCheckedChange = {
                        convoGuardEnabled = it
                        UserPrefsStore.setAutoConversationGuardEnabled(context, it)
                    }
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Instant Barge-In (Bolte hi Chup)", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = textPrimary)
                    Text("Max ke bolte waqt aap bolein toh turant ruk kar sunega", fontSize = 11.sp, color = textSecondary)
                }
                Switch(
                    checked = instantBargeInEnabled,
                    onCheckedChange = {
                        instantBargeInEnabled = it
                        UserPrefsStore.setInstantBargeInEnabled(context, it)
                    }
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Incoming Caller-Name Announcer", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = textPrimary)
                    Text("Phone call aane par caller ka naam bolkar batayega", fontSize = 11.sp, color = textSecondary)
                }
                Switch(
                    checked = callerAnnouncerEnabled,
                    onCheckedChange = {
                        callerAnnouncerEnabled = it
                        UserPrefsStore.setCallerAnnouncerEnabled(context, it)
                    }
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onOpenRoutines,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.AutoMode, contentDescription = null, tint = accent, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Routines", color = textPrimary, fontSize = 12.sp)
                }
                OutlinedButton(
                    onClick = onOpenVault,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.FolderSpecial, contentDescription = null, tint = accent, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Safe Vault", color = textPrimary, fontSize = 12.sp)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onOpenMacros,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.Bolt, contentDescription = null, tint = Color(0xFFF59E0B), modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Power Macros", color = textPrimary, fontSize = 12.sp)
                }
                OutlinedButton(
                    onClick = onOpenExpenses,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.AccountBalanceWallet, contentDescription = null, tint = Color(0xFF10B981), modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("UPI Expenses", color = textPrimary, fontSize = 12.sp)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onOpenTaskTracker,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.Checklist, contentDescription = null, tint = accent, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Task Recall", color = textPrimary, fontSize = 12.sp)
                }
                OutlinedButton(
                    onClick = onOpenAutoReply,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.MarkChatRead, contentDescription = null, tint = Color(0xFF10B981), modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("WA Auto-Reply", color = textPrimary, fontSize = 12.sp)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Direct Answer & Auto-Quiet Mode", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = textPrimary)
                    Text("Seedha jawab dekar apne aap chup ho jayega", fontSize = 11.sp, color = textSecondary)
                }
                Switch(
                    checked = autoQuietEnabled,
                    onCheckedChange = {
                        autoQuietEnabled = it
                        UserPrefsStore.setSingleTurnAutoQuietEnabled(context, it)
                    }
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Earbuds Instant Wake (BT Headset)", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = textPrimary)
                    Text("Earbuds/Headset button dabane par Max turant sunega", fontSize = 11.sp, color = textSecondary)
                }
                Switch(
                    checked = earbudsWakeEnabled,
                    onCheckedChange = {
                        earbudsWakeEnabled = it
                        UserPrefsStore.setEarbudsWakeEnabled(context, it)
                    }
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Morning & Night Unlock Briefing", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = textPrimary)
                    Text("Subah/raat unlock par Date, Time, Battery & Kaam briefing", fontSize = 11.sp, color = textSecondary)
                }
                Switch(
                    checked = briefingEnabled,
                    onCheckedChange = {
                        briefingEnabled = it
                        UserPrefsStore.setMorningNightBriefingEnabled(context, it)
                    }
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Scam & Phishing Link Guard", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = textPrimary)
                    Text("Fake KYC, UPI scam ya .apk link par turant alert", fontSize = 11.sp, color = textSecondary)
                }
                Switch(
                    checked = scamGuardEnabled,
                    onCheckedChange = {
                        scamGuardEnabled = it
                        UserPrefsStore.setScamGuardEnabled(context, it)
                    }
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Geo-Fence Work/Home Auto-Mode", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = textPrimary)
                    Text("Kaam Site ya Ghar pahunchte hi Macro auto-run", fontSize = 11.sp, color = textSecondary)
                }
                Switch(
                    checked = geoFenceEnabled,
                    onCheckedChange = {
                        geoFenceEnabled = it
                        UserPrefsStore.setGeoFenceEnabled(context, it)
                    }
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onOpenAutoPilotAndScam,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.SmartToy, contentDescription = null, tint = accent, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Auto-Pilot / Scam", color = textPrimary, fontSize = 12.sp)
                }
                OutlinedButton(
                    onClick = onOpenBriefingNotes,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.WbTwilight, contentDescription = null, tint = Color(0xFFF59E0B), modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Briefing / Notes", color = textPrimary, fontSize = 12.sp)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onOpenInterpreter,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.Translate, contentDescription = null, tint = Color(0xFF6366F1), modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Interpreter", color = textPrimary, fontSize = 12.sp)
                }
                OutlinedButton(
                    onClick = onOpenVideoSoundExplain,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.GraphicEq, contentDescription = null, tint = Color(0xFF0EA5E9), modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Video / Sound", color = textPrimary, fontSize = 12.sp)
                }
            }

            OutlinedButton(
                onClick = onOpenCloudSync,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Rounded.CloudSync, contentDescription = null, tint = Color(0xFF6366F1), modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Multi-Device Cloud Brain (Google Sign-In & Sync)", color = textPrimary, fontSize = 12.sp)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Rounded.Mic, contentDescription = null, tint = Color(0xFF10B981))
                Column {
                    Text("High-Accuracy Speech Engine", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = textPrimary)
                    Text(
                        "VOICE_RECOGNITION hardware filter + 220ms Gemini Live Native Audio + Google SpeechRecognizer (Hindi/Bangla/English)",
                        fontSize = 11.sp,
                        color = textSecondary
                    )
                }
            }

            OutlinedButton(
                onClick = {
                    ZoyaQuickSettingsTileService.requestAddTileToQuickSettings(context) { msg ->
                        onShowSnackbar(msg)
                    }
                },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Rounded.AddToHomeScreen, contentDescription = null, tint = accent)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Add 'Max Listening' Quick Settings Tile", color = textPrimary)
            }

            WakeWordStatusBadge(
                isServiceRunning = isServiceRunning,
                engineState = wakeWordEngineState,
                downloadProgress = wakeWordDownloadProgress,
                onRetryClick = { ZoyaStateManager.retryWakeWordModelDownload() },
                modifier = Modifier.fillMaxWidth()
            )
        }

        Spacer(modifier = Modifier.height(12.dp))
    }
}
