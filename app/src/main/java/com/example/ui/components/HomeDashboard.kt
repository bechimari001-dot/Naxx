package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.CastConnected
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.NotificationsNone
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoMode
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.FolderSpecial
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.MarkChatRead
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.SmartToy
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.WbTwilight
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.example.DeviceTelemetryHelper
import com.example.WakeWordEngineState
import com.example.ZoyaState
import com.example.ZoyaStateManager
import com.example.data.MaxLanguage
import com.example.data.MaxThemeStyle
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.PlayfairDisplayFamily
import com.example.ui.theme.PlusJakartaFamily
import com.example.weather.LiveWeatherUiState
import java.util.Calendar

enum class MaxTab(val label: String) {
    HOME("Home"),
    CHAT("Chat"),
    SETTINGS("Settings"),
    UPDATES("Updates")
}

@Composable
fun MaxEliteTopBar(
    userName: String,
    isDarkTheme: Boolean,
    hasApiKey: Boolean,
    onToggleCaptions: () -> Unit,
    onOpenApiKeyDialog: () -> Unit,
    onOpenSettingsTab: () -> Unit,
    modifier: Modifier = Modifier
) {
    val greeting = rememberTimeGreeting(userName)
    val glassBg = if (isDarkTheme) Color(0x991E1B26) else Color(0xBDFFFFFF)
    val glassBorder = if (isDarkTheme) Color.White.copy(alpha = 0.14f) else Color.White
    val primaryText = if (isDarkTheme) Color.White else Color(0xFF1F1215)
    val secondaryText = if (isDarkTheme) Color(0xFFA1A1AA) else Color(0xFF6B4C51)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .widthIn(max = 600.dp)
            .padding(horizontal = 18.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(
            onClick = onToggleCaptions,
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(glassBg)
                .border(1.dp, glassBorder, CircleShape)
                .testTag("top_menu_button")
        ) {
            Icon(
                imageVector = Icons.Rounded.Menu,
                contentDescription = "Toggle Captions",
                tint = primaryText,
                modifier = Modifier.size(20.dp)
            )
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = "Max",
                fontFamily = PlayfairDisplayFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 28.sp,
                color = primaryText
            )
            Text(
                text = greeting,
                fontFamily = PlusJakartaFamily,
                fontWeight = FontWeight.Medium,
                fontSize = 12.sp,
                color = secondaryText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (!hasApiKey) {
                IconButton(
                    onClick = onOpenApiKeyDialog,
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(Color(0x33F59E0B))
                        .border(1.dp, Color(0xFFF59E0B), CircleShape)
                        .testTag("api_key_settings_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Key,
                        contentDescription = "Add Gemini API Key",
                        tint = Color(0xFFD97706),
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
            IconButton(
                onClick = onOpenSettingsTab,
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(glassBg)
                    .border(1.dp, glassBorder, CircleShape)
                    .testTag("top_settings_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Settings,
                    contentDescription = "Open Settings",
                    tint = primaryText,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
fun HomeDashboardContent(
    zoyaState: ZoyaState,
    isServiceRunning: Boolean,
    micLevel: Float,
    userTranscript: String,
    assistantTranscript: String,
    showCaptions: Boolean,
    hasApiKey: Boolean,
    weatherState: LiveWeatherUiState,
    isScreenSharing: Boolean,
    selectedLanguage: MaxLanguage,
    wakeWordEngineState: WakeWordEngineState,
    wakeWordDownloadProgress: Int,
    isVoiceLockActive: Boolean,
    isDarkTheme: Boolean,
    onOrbClick: () -> Unit,
    onOrbLongPress: () -> Unit,
    onOpenApiKeyDialog: () -> Unit,
    onOpenVoiceLock: () -> Unit,
    onRefreshWeather: () -> Unit,
    onToggleScreenShare: () -> Unit,
    onOpenMemories: () -> Unit,
    onCycleLanguage: () -> Unit,
    modifier: Modifier = Modifier,
    themeStyle: MaxThemeStyle = if (isDarkTheme) MaxThemeStyle.DARK else MaxThemeStyle.LIGHT,
    isMascotPinned: Boolean = false,
    onTogglePinMascot: () -> Unit = {},
    onOpenOcrScanner: () -> Unit = {},
    hasGeneratedWebsite: Boolean = false,
    onOpenGeneratedWebsite: () -> Unit = {},
    onOpenLiveCamera: () -> Unit = {},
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
    var liveTelemetry by remember { mutableStateOf(DeviceTelemetryHelper.captureNow(context)) }
    LaunchedEffect(Unit) {
        while (true) {
            liveTelemetry = DeviceTelemetryHelper.captureNow(context)
            kotlinx.coroutines.delay(25_000L)
        }
    }
    val cardBg = if (isDarkTheme) Color(0xB315141D) else Color(0xBDFFFFFF)
    val cardBorder = if (isDarkTheme) Color.White.copy(alpha = 0.12f) else Color.White
    val textPrimary = if (isDarkTheme) Color.White else Color(0xFF1F1215)
    val textSecondary = if (isDarkTheme) Color(0xFFA1A1AA) else Color(0xFF6B4C51)
    val accent = when (themeStyle) {
        MaxThemeStyle.NEON -> Color(0xFF00F0FF)
        MaxThemeStyle.PURPLE -> Color(0xFFA855F7)
        else -> Color(0xFFE11D48)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .widthIn(max = 600.dp)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (!hasApiKey || assistantTranscript.contains("API key", ignoreCase = true)) {
            Surface(
                onClick = onOpenApiKeyDialog,
                color = Color(0x33F59E0B),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, Color(0xFFF59E0B).copy(alpha = 0.8f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp)
                    .testTag("missing_api_key_cta")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Key,
                        contentDescription = "Set Gemini API Key",
                        tint = Color(0xFFD97706),
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (!hasApiKey) {
                            "Gemini API Key Dalein (Tap Here)"
                        } else {
                            "Gemini API Key Verify / Update Karein"
                        },
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = textPrimary
                    )
                }
            }
        }

        // Hero 3D Particle Matrix Sphere Orb (Video 2 centerpiece)
        ParticleMatrixOrb(
            state = zoyaState,
            micLevel = micLevel,
            isDarkTheme = isDarkTheme,
            themeStyle = themeStyle,
            onOrbClick = onOrbClick,
            onOrbLongPress = onOrbLongPress
        )

        // Status Pill (Video 2 exact telemetry capsule)
        val dotColor = when {
            !isServiceRunning || zoyaState == ZoyaState.OFFLINE -> Color(0xFF71717A)
            zoyaState == ZoyaState.IDLE -> Color(0xFF10B981)
            zoyaState == ZoyaState.LISTENING -> Color(0xFF059669)
            zoyaState == ZoyaState.THINKING -> Color(0xFFF59E0B)
            zoyaState == ZoyaState.SPEAKING -> Color(0xFFE11D48)
            else -> Color(0xFF10B981)
        }
        val statusLabel = when {
            !isServiceRunning || zoyaState == ZoyaState.OFFLINE -> "OFFLINE • TAP TO START"
            zoyaState == ZoyaState.IDLE -> "MIC ON • READY"
            zoyaState == ZoyaState.LISTENING -> "MIC ON • LISTENING..."
            zoyaState == ZoyaState.THINKING -> "THINKING..."
            zoyaState == ZoyaState.SPEAKING -> "MAX SPEAKING..."
            else -> "MIC ON • READY"
        }
        val subHint = when {
            !isServiceRunning || zoyaState == ZoyaState.OFFLINE -> "Tap orb or mic below to awaken Max"
            zoyaState == ZoyaState.IDLE -> "Say 'Max' or tap orb • Auto conversation guard ON"
            zoyaState == ZoyaState.LISTENING -> "Speak now • Tap to mute • Hold to power off"
            zoyaState == ZoyaState.THINKING -> "Processing request..."
            zoyaState == ZoyaState.SPEAKING -> "Tap mic to interrupt"
            else -> ""
        }

        Surface(
            onClick = onOrbClick,
            color = cardBg,
            shape = RoundedCornerShape(999.dp),
            border = BorderStroke(1.dp, cardBorder),
            modifier = Modifier.testTag("status_pill")
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .background(dotColor, CircleShape)
                )
                Text(
                    text = statusLabel,
                    fontFamily = JetBrainsMonoFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp,
                    letterSpacing = 1.1.sp,
                    color = textPrimary
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = subHint,
            fontFamily = PlusJakartaFamily,
            fontSize = 11.sp,
            color = textSecondary
        )
        Text(
            text = "${liveTelemetry.formattedTime} • ${liveTelemetry.formattedDate} • Battery ${liveTelemetry.batteryPercent}%${if (liveTelemetry.isCharging) " ⚡" else ""}",
            fontFamily = JetBrainsMonoFamily,
            fontSize = 10.sp,
            color = accent,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )

        Spacer(modifier = Modifier.height(8.dp))

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            WakeWordStatusBadge(
                isServiceRunning = isServiceRunning,
                engineState = wakeWordEngineState,
                downloadProgress = wakeWordDownloadProgress,
                isDarkTheme = isDarkTheme,
                onRetryClick = { ZoyaStateManager.retryWakeWordModelDownload() }
            )

            Surface(
                onClick = onOpenVoiceLock,
                color = if (isVoiceLockActive) Color(0x2610B981) else cardBg,
                shape = RoundedCornerShape(999.dp),
                border = BorderStroke(
                    1.dp,
                    if (isVoiceLockActive) Color(0xFF10B981).copy(alpha = 0.7f) else cardBorder
                ),
                modifier = Modifier.testTag("home_voice_lock_chip")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Shield,
                        contentDescription = "Voice Lock",
                        tint = if (isVoiceLockActive) Color(0xFF059669) else textSecondary,
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = if (isVoiceLockActive) "SIR VOICE LOCK ✓" else "VOICE LOCK",
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isVoiceLockActive) Color(0xFF059669) else textSecondary
                    )
                }
            }
        }

        // Real-time Hinglish Dual Captions
        if (showCaptions || userTranscript.isNotBlank() || zoyaState == ZoyaState.LISTENING || zoyaState == ZoyaState.SPEAKING) {
            Spacer(modifier = Modifier.height(10.dp))
            LiveHinglishCaptionsPanel(
                userTranscript = userTranscript,
                zoyaTranscript = assistantTranscript,
                zoyaState = zoyaState,
                isDarkTheme = isDarkTheme,
                onAssistantCardClick = if (!hasApiKey || assistantTranscript.contains("API key", ignoreCase = true)) {
                    onOpenApiKeyDialog
                } else null
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Live Weather Card (Video 2 exact horizontal split layout)
        Surface(
            onClick = onRefreshWeather,
            color = cardBg,
            shape = RoundedCornerShape(22.dp),
            border = BorderStroke(1.dp, cardBorder),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("weather_card")
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    if (weatherState.isLoading) {
                        CircularProgressIndicator(
                            color = accent,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(28.dp)
                        )
                    } else {
                        Text(
                            text = weatherState.temperatureC?.let { "${it}°C" } ?: "--°C",
                            fontFamily = PlusJakartaFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 28.sp,
                            color = textPrimary
                        )
                    }

                    Column {
                        Text(
                            text = "${weatherState.conditionLabel} • ${weatherState.locationLabel}",
                            fontFamily = PlusJakartaFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp,
                            color = textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val metaLine = if (weatherState.temperatureC != null) {
                            buildString {
                                weatherState.feelsLikeC?.let { append("Feels ${it}°") }
                                if (weatherState.highC != null && weatherState.lowC != null) {
                                    append(" • H ${weatherState.highC}° L ${weatherState.lowC}°")
                                }
                                weatherState.humidityPercent?.let { append(" • $it% humidity") }
                            }
                        } else {
                            "Tap to load live local weather"
                        }
                        Text(
                            text = metaLine,
                            fontFamily = PlusJakartaFamily,
                            fontSize = 11.sp,
                            color = textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Icon(
                    imageVector = Icons.Rounded.WbSunny,
                    contentDescription = "Weather Icon",
                    tint = Color(0xFFF59E0B),
                    modifier = Modifier.size(26.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // 3 Quick Action Tiles Row (Video 2 exact layout: Screen, Memories, Language)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            QuickFeatureTile(
                icon = if (isScreenSharing) Icons.Rounded.CastConnected else Icons.Rounded.Cast,
                title = "Screen",
                subtitle = if (isScreenSharing) "Live Vision ✓" else "Share screen",
                isActive = isScreenSharing,
                cardBg = cardBg,
                cardBorder = cardBorder,
                textPrimary = textPrimary,
                textSecondary = textSecondary,
                accent = accent,
                onClick = onToggleScreenShare,
                modifier = Modifier
                    .weight(1f)
                    .testTag("tile_screen_share")
            )

            QuickFeatureTile(
                icon = Icons.Rounded.Psychology,
                title = "Memories",
                subtitle = "Recall Core",
                isActive = false,
                cardBg = cardBg,
                cardBorder = cardBorder,
                textPrimary = textPrimary,
                textSecondary = textSecondary,
                accent = accent,
                onClick = onOpenMemories,
                modifier = Modifier
                    .weight(1f)
                    .testTag("tile_memories")
            )

            QuickFeatureTile(
                icon = Icons.Rounded.Translate,
                title = "Language",
                subtitle = selectedLanguage.label,
                isActive = false,
                cardBg = cardBg,
                cardBorder = cardBorder,
                textPrimary = textPrimary,
                textSecondary = textSecondary,
                accent = accent,
                onClick = onCycleLanguage,
                modifier = Modifier
                    .weight(1f)
                    .testTag("tile_language")
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            QuickFeatureTile(
                icon = Icons.Rounded.DocumentScanner,
                title = "OCR Scan",
                subtitle = "Photo / PDF",
                isActive = false,
                cardBg = cardBg,
                cardBorder = cardBorder,
                textPrimary = textPrimary,
                textSecondary = textSecondary,
                accent = accent,
                onClick = onOpenOcrScanner,
                modifier = Modifier
                    .weight(1f)
                    .testTag("tile_ocr_scan")
            )

            QuickFeatureTile(
                icon = Icons.Rounded.AutoAwesome,
                title = "Mascot",
                subtitle = if (isMascotPinned) "Drag ON ✓" else "Drag Doll",
                isActive = isMascotPinned,
                cardBg = cardBg,
                cardBorder = cardBorder,
                textPrimary = textPrimary,
                textSecondary = textSecondary,
                accent = Color(0xFFF59E0B),
                onClick = onTogglePinMascot,
                modifier = Modifier
                    .weight(1f)
                    .testTag("tile_pin_mascot")
            )

            QuickFeatureTile(
                icon = Icons.Rounded.Public,
                title = "Web Studio",
                subtitle = if (hasGeneratedWebsite) "Open Site ✓" else "Build Site",
                isActive = hasGeneratedWebsite,
                cardBg = cardBg,
                cardBorder = cardBorder,
                textPrimary = textPrimary,
                textSecondary = textSecondary,
                accent = accent,
                onClick = onOpenGeneratedWebsite,
                modifier = Modifier
                    .weight(1f)
                    .testTag("tile_web_studio")
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            QuickFeatureTile(
                icon = Icons.Rounded.Videocam,
                title = "Live Cam",
                subtitle = "Camera Vision",
                isActive = false,
                cardBg = cardBg,
                cardBorder = cardBorder,
                textPrimary = textPrimary,
                textSecondary = textSecondary,
                accent = Color(0xFF00F0FF),
                onClick = onOpenLiveCamera,
                modifier = Modifier
                    .weight(1f)
                    .testTag("tile_live_camera")
            )

            QuickFeatureTile(
                icon = Icons.Rounded.AutoMode,
                title = "Routines",
                subtitle = "Smart Triggers",
                isActive = false,
                cardBg = cardBg,
                cardBorder = cardBorder,
                textPrimary = textPrimary,
                textSecondary = textSecondary,
                accent = accent,
                onClick = onOpenRoutines,
                modifier = Modifier
                    .weight(1f)
                    .testTag("tile_routines")
            )

            QuickFeatureTile(
                icon = Icons.Rounded.FolderSpecial,
                title = "File Vault",
                subtitle = "Docs / Zip",
                isActive = false,
                cardBg = cardBg,
                cardBorder = cardBorder,
                textPrimary = textPrimary,
                textSecondary = textSecondary,
                accent = accent,
                onClick = onOpenVault,
                modifier = Modifier
                    .weight(1f)
                    .testTag("tile_file_vault")
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            QuickFeatureTile(
                icon = Icons.Rounded.Bolt,
                title = "Macros",
                subtitle = "1-Tap & Teach",
                isActive = false,
                cardBg = cardBg,
                cardBorder = cardBorder,
                textPrimary = textPrimary,
                textSecondary = textSecondary,
                accent = Color(0xFFF59E0B),
                onClick = onOpenMacros,
                modifier = Modifier
                    .weight(1f)
                    .testTag("tile_macros")
            )

            QuickFeatureTile(
                icon = Icons.Rounded.AccountBalanceWallet,
                title = "Expenses",
                subtitle = "UPI & Bills",
                isActive = false,
                cardBg = cardBg,
                cardBorder = cardBorder,
                textPrimary = textPrimary,
                textSecondary = textSecondary,
                accent = Color(0xFF10B981),
                onClick = onOpenExpenses,
                modifier = Modifier
                    .weight(1f)
                    .testTag("tile_expenses")
            )

            QuickFeatureTile(
                icon = Icons.Rounded.Checklist,
                title = "Task Recall",
                subtitle = "Done / Pending",
                isActive = false,
                cardBg = cardBg,
                cardBorder = cardBorder,
                textPrimary = textPrimary,
                textSecondary = textSecondary,
                accent = accent,
                onClick = onOpenTaskTracker,
                modifier = Modifier
                    .weight(1f)
                    .testTag("tile_task_recall")
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            QuickFeatureTile(
                icon = Icons.Rounded.MarkChatRead,
                title = "WA Auto-Reply",
                subtitle = "Intro & Post-Call",
                isActive = false,
                cardBg = cardBg,
                cardBorder = cardBorder,
                textPrimary = textPrimary,
                textSecondary = textSecondary,
                accent = Color(0xFF10B981),
                onClick = onOpenAutoReply,
                modifier = Modifier
                    .weight(1f)
                    .testTag("tile_wa_autoreply")
            )

            QuickFeatureTile(
                icon = Icons.Rounded.CloudSync,
                title = "Cloud Brain",
                subtitle = "Google Sync",
                isActive = false,
                cardBg = cardBg,
                cardBorder = cardBorder,
                textPrimary = textPrimary,
                textSecondary = textSecondary,
                accent = Color(0xFF6366F1),
                onClick = onOpenCloudSync,
                modifier = Modifier
                    .weight(1f)
                    .testTag("tile_cloud_brain")
            )

            QuickFeatureTile(
                icon = Icons.Rounded.SmartToy,
                title = "Auto-Pilot",
                subtitle = "Agent & Guard",
                isActive = false,
                cardBg = cardBg,
                cardBorder = cardBorder,
                textPrimary = textPrimary,
                textSecondary = textSecondary,
                accent = accent,
                onClick = onOpenAutoPilotAndScam,
                modifier = Modifier
                    .weight(1f)
                    .testTag("tile_autopilot")
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            QuickFeatureTile(
                icon = Icons.Rounded.Translate,
                title = "Interpreter",
                subtitle = "2-Way Voice",
                isActive = false,
                cardBg = cardBg,
                cardBorder = cardBorder,
                textPrimary = textPrimary,
                textSecondary = textSecondary,
                accent = Color(0xFF6366F1),
                onClick = onOpenInterpreter,
                modifier = Modifier
                    .weight(1f)
                    .testTag("tile_interpreter")
            )

            QuickFeatureTile(
                icon = Icons.Rounded.GraphicEq,
                title = "Video/Sound",
                subtitle = "AI Explain",
                isActive = false,
                cardBg = cardBg,
                cardBorder = cardBorder,
                textPrimary = textPrimary,
                textSecondary = textSecondary,
                accent = Color(0xFF0EA5E9),
                onClick = onOpenVideoSoundExplain,
                modifier = Modifier
                    .weight(1f)
                    .testTag("tile_video_sound")
            )

            QuickFeatureTile(
                icon = Icons.Rounded.WbTwilight,
                title = "Briefing",
                subtitle = "Notes & Clock",
                isActive = false,
                cardBg = cardBg,
                cardBorder = cardBorder,
                textPrimary = textPrimary,
                textSecondary = textSecondary,
                accent = Color(0xFFF59E0B),
                onClick = onOpenBriefingNotes,
                modifier = Modifier
                    .weight(1f)
                    .testTag("tile_briefing_notes")
            )
        }

        Spacer(modifier = Modifier.height(14.dp))
    }
}

@Composable
private fun QuickFeatureTile(
    icon: ImageVector,
    title: String,
    subtitle: String,
    isActive: Boolean,
    cardBg: Color,
    cardBorder: Color,
    textPrimary: Color,
    textSecondary: Color,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        color = if (isActive) accent.copy(alpha = 0.14f) else cardBg,
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, if (isActive) accent.copy(alpha = 0.7f) else cardBorder),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = title,
                tint = if (isActive) accent else textPrimary,
                modifier = Modifier.size(20.dp)
            )
            Column {
                Text(
                    text = title,
                    fontFamily = PlusJakartaFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    color = textPrimary,
                    maxLines = 1
                )
                Text(
                    text = subtitle,
                    fontFamily = PlusJakartaFamily,
                    fontSize = 11.sp,
                    color = if (isActive) accent else textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun MaxEliteBottomNavBar(
    currentTab: MaxTab,
    isSessionActive: Boolean,
    isDarkTheme: Boolean,
    onSelectTab: (MaxTab) -> Unit,
    onCenterMicClick: () -> Unit,
    modifier: Modifier = Modifier,
    themeStyle: MaxThemeStyle = if (isDarkTheme) MaxThemeStyle.DARK else MaxThemeStyle.LIGHT
) {
    val barBg = if (isDarkTheme) Color(0xE614121B) else Color(0xDEFFFFFF)
    val barBorder = if (isDarkTheme) Color.White.copy(alpha = 0.12f) else Color.White
    val activeColor = when (themeStyle) {
        MaxThemeStyle.NEON -> Color(0xFF00F0FF)
        MaxThemeStyle.PURPLE -> Color(0xFFA855F7)
        else -> Color(0xFFE11D48)
    }
    val inactiveColor = if (isDarkTheme) Color(0xFFA1A1AA) else Color(0xFF7E5E63)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .widthIn(max = 600.dp)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(28.dp))
                .background(barBg)
                .border(1.dp, barBorder, RoundedCornerShape(28.dp))
                .padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceAround,
            verticalAlignment = Alignment.CenterVertically
        ) {
            BottomNavTabItem(
                icon = Icons.Rounded.Home,
                label = "Home",
                selected = currentTab == MaxTab.HOME,
                activeColor = activeColor,
                inactiveColor = inactiveColor,
                onClick = { onSelectTab(MaxTab.HOME) },
                modifier = Modifier.testTag("nav_home")
            )
            BottomNavTabItem(
                icon = Icons.Rounded.ChatBubbleOutline,
                label = "Chat",
                selected = currentTab == MaxTab.CHAT,
                activeColor = activeColor,
                inactiveColor = inactiveColor,
                onClick = { onSelectTab(MaxTab.CHAT) },
                modifier = Modifier.testTag("nav_chat")
            )

            // Center Raised Coral/Crimson Mic FAB (exact Video 2 bottom center button)
            Surface(
                onClick = onCenterMicClick,
                shape = CircleShape,
                color = if (isSessionActive) Color(0xFFBE123C) else activeColor,
                shadowElevation = 8.dp,
                modifier = Modifier
                    .size(54.dp)
                    .shadow(
                        elevation = 10.dp,
                        shape = CircleShape,
                        ambientColor = activeColor,
                        spotColor = activeColor
                    )
                    .testTag("zoya_center_trigger")
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = if (isSessionActive) Icons.Rounded.Stop else Icons.Rounded.Mic,
                        contentDescription = if (isSessionActive) "Stop Max Session" else "Start Max Voice",
                        tint = Color.White,
                        modifier = Modifier.size(26.dp)
                    )
                }
            }

            BottomNavTabItem(
                icon = Icons.Rounded.Settings,
                label = "Settings",
                selected = currentTab == MaxTab.SETTINGS,
                activeColor = activeColor,
                inactiveColor = inactiveColor,
                onClick = { onSelectTab(MaxTab.SETTINGS) },
                modifier = Modifier.testTag("nav_settings")
            )
            BottomNavTabItem(
                icon = Icons.Rounded.NotificationsNone,
                label = "Updates",
                selected = currentTab == MaxTab.UPDATES,
                activeColor = activeColor,
                inactiveColor = inactiveColor,
                onClick = { onSelectTab(MaxTab.UPDATES) },
                modifier = Modifier.testTag("nav_updates")
            )
        }
    }
}

@Composable
private fun BottomNavTabItem(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    activeColor: Color,
    inactiveColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tint = if (selected) activeColor else inactiveColor
    Column(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = tint,
            modifier = Modifier.size(22.dp)
        )
        Text(
            text = label,
            fontFamily = PlusJakartaFamily,
            fontSize = 10.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = tint
        )
    }
}

private fun rememberTimeGreeting(userName: String): String {
    val cal = Calendar.getInstance(java.util.TimeZone.getTimeZone("Asia/Kolkata"))
    val hour = cal.get(Calendar.HOUR_OF_DAY)
    val prefix = when (hour) {
        in 4..11 -> "Good morning"
        in 12..16 -> "Good afternoon"
        else -> "Good evening"
    }
    return "$prefix, $userName"
}
