package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SmartToy
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material.icons.rounded.WbTwilight
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.AndroidSpeechDictationHelper
import com.example.DeviceTelemetryHelper
import com.example.accessibility.MaxAccessibilityService
import com.example.automation.AutonomousScreenAgent
import com.example.automation.BriefingAndNotesManager
import com.example.automation.ExtractedWorkNotesResult
import com.example.automation.GeoFenceManager
import com.example.data.UserPrefsStore
import com.example.security.ScamGuardManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun AutoPilotAndScamDialog(
    isDarkTheme: Boolean,
    onDismiss: () -> Unit,
    onFeedback: (String) -> Unit
) {
    val context = LocalContext.current
    val agentState by AutonomousScreenAgent.uiState.collectAsStateWithLifecycle()
    val zones by GeoFenceManager.zones.collectAsStateWithLifecycle()
    val alerts by ScamGuardManager.alerts.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) { GeoFenceManager.load(context) }

    var selectedSection by remember { mutableIntStateOf(0) } // 0=AutoPilot, 1=GeoFence, 2=ScamGuard
    var goalInput by remember { mutableStateOf("") }
    var geoFenceEnabled by remember { mutableStateOf(UserPrefsStore.isGeoFenceEnabled(context)) }
    var scamGuardEnabled by remember { mutableStateOf(UserPrefsStore.isScamGuardEnabled(context)) }
    val fmt = remember { SimpleDateFormat("hh:mm a", Locale.US) }

    val bg = if (isDarkTheme) Color(0xFF11111B) else Color(0xFFFDFBFC)
    val cardBg = if (isDarkTheme) Color(0xFF1A1927) else Color.White
    val cardBorder = if (isDarkTheme) Color.White.copy(alpha = 0.12f) else Color(0xFFE5D4D8)
    val textPrimary = if (isDarkTheme) Color.White else Color(0xFF1F1215)
    val textSecondary = if (isDarkTheme) Color(0xFFA1A1AA) else Color(0xFF6B4C51)
    val accent = Color(0xFFE11D48)

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            color = bg,
            shape = RoundedCornerShape(22.dp),
            border = BorderStroke(1.dp, accent.copy(alpha = 0.4f)),
            modifier = Modifier.fillMaxSize().padding(16.dp).testTag("autopilot_scam_dialog")
        ) {
            Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.SmartToy, contentDescription = null, tint = accent)
                        Column {
                            Text("Auto-Pilot, Geo-Fence & Scam Guard", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = textPrimary)
                            Text("Autonomous steps, Kaam/Home zones & phishing alert", fontSize = 11.sp, color = textSecondary)
                        }
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close", tint = textPrimary)
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("Auto-Pilot", "Geo-Fences", "Scam Guard (${alerts.size})").forEachIndexed { idx, label ->
                        val active = selectedSection == idx
                        Surface(
                            onClick = { selectedSection = idx },
                            color = if (active) accent else cardBg,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, if (active) accent else cardBorder),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = label,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (active) Color.White else textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                when (selectedSection) {
                    0 -> {
                        Column(
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(cardBg).border(1.dp, cardBorder, RoundedCornerShape(14.dp)).padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text("Multi-Step Autonomous Screen Agent", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = textPrimary)
                            Text("Payment/Delete step se pehle Max khud ruk kar aapse confirm karega.", fontSize = 11.sp, color = textSecondary)
                            OutlinedTextField(
                                value = goalInput,
                                onValueChange = { goalInput = it },
                                label = { Text("Goal (e.g. YouTube khol kar Arijit play karo)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = {
                                        if (MaxAccessibilityService.instance == null) {
                                            MaxAccessibilityService.openAccessibilitySettings(context)
                                            onFeedback("Pehle Accessibility Service ON karein, Sir.")
                                        } else if (goalInput.isNotBlank()) {
                                            AutonomousScreenAgent.startAsync(context, goalInput)
                                            onFeedback("Auto-Pilot shuru ho gaya hai, Sir!")
                                        }
                                    },
                                    enabled = !agentState.isRunning && goalInput.isNotBlank(),
                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF10B981)),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(if (agentState.isRunning) "Running..." else "Run Auto-Pilot", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                }
                                if (agentState.isRunning) {
                                    OutlinedButton(onClick = { AutonomousScreenAgent.stop() }) {
                                        Icon(Icons.Rounded.Stop, contentDescription = "Stop", tint = accent)
                                    }
                                }
                            }
                            Text("Status: ${agentState.statusLog}", fontSize = 12.sp, color = textPrimary)

                            agentState.pendingConfirmationLabel?.let { label ->
                                Surface(
                                    color = Color(0x26F59E0B),
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, Color(0xFFF59E0B)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text("Payment / Sensitive Safety Pause: $label", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color(0xFFD97706))
                                        Button(
                                            onClick = { AutonomousScreenAgent.confirmAndResume(context) },
                                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFF59E0B)),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text("Confirm & Continue", color = Color.Black, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    1 -> {
                        Row(
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(cardBg).border(1.dp, cardBorder, RoundedCornerShape(14.dp)).padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Geo-Fence Auto-Switch", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = textPrimary)
                                Text("Home ya Kaam Site pahunchte hi Macro auto-run hoga", fontSize = 11.sp, color = textSecondary)
                            }
                            Switch(checked = geoFenceEnabled, onCheckedChange = {
                                geoFenceEnabled = it
                                UserPrefsStore.setGeoFenceEnabled(context, it)
                            })
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            Button(
                                onClick = {
                                    onFeedback(GeoFenceManager.saveCurrentLocationAsZone(context, "Home", "Night Mode"))
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF6366F1)),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Rounded.LocationOn, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Save Home Here", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                            Button(
                                onClick = {
                                    onFeedback(GeoFenceManager.saveCurrentLocationAsZone(context, "Kaam Site", "Work Mode"))
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF10B981)),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Rounded.LocationOn, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Save Kaam Site", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        LazyColumn(
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            contentPadding = PaddingValues(vertical = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (zones.isEmpty()) {
                                item {
                                    Text("Koi Geo-Fence zone saved nahi hai, Sir. Apni jagah par khade hokar upar button dabayein.", fontSize = 12.sp, color = textSecondary, modifier = Modifier.padding(12.dp))
                                }
                            } else {
                                items(zones, key = { it.id }) { z ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(cardBg).border(1.dp, cardBorder, RoundedCornerShape(12.dp)).padding(10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text("${z.name} (${z.radiusMeters.toInt()}m)", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = textPrimary)
                                            Text("Macro: ${z.onEnterMacro} • ${if (z.isInsideNow) "Inside" else "Outside"}", fontSize = 11.sp, color = textSecondary)
                                        }
                                        Switch(checked = z.enabled, onCheckedChange = { GeoFenceManager.toggleZone(context, z.id, it) })
                                        IconButton(onClick = { GeoFenceManager.deleteZone(context, z.id) }) {
                                            Icon(Icons.Rounded.Delete, contentDescription = "Delete Zone", tint = Color(0xFFEF4444))
                                        }
                                    }
                                }
                            }
                        }
                    }

                    else -> {
                        Row(
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(cardBg).border(1.dp, cardBorder, RoundedCornerShape(14.dp)).padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.weight(1f)) {
                                Icon(Icons.Rounded.Shield, contentDescription = null, tint = Color(0xFFEF4444))
                                Column {
                                    Text("Real-Time Scam & Phishing Guard", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = textPrimary)
                                    Text("Fake KYC, lottery, .apk ya scam link aate hi alert dega", fontSize = 11.sp, color = textSecondary)
                                }
                            }
                            Switch(checked = scamGuardEnabled, onCheckedChange = {
                                scamGuardEnabled = it
                                UserPrefsStore.setScamGuardEnabled(context, it)
                            })
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        if (alerts.isNotEmpty()) {
                            OutlinedButton(onClick = { ScamGuardManager.clearAlerts() }, modifier = Modifier.fillMaxWidth()) {
                                Text("Clear Alerts (${alerts.size})", color = textPrimary, fontSize = 12.sp)
                            }
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        LazyColumn(
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            contentPadding = PaddingValues(vertical = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (alerts.isEmpty()) {
                                item {
                                    Text("Abhi koi khatarnak phishing ya scam link nahi mila hai, Sir. Aap surakshit hain.", fontSize = 12.sp, color = Color(0xFF10B981), modifier = Modifier.padding(12.dp))
                                }
                            } else {
                                items(alerts, key = { it.id }) { al ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color(0x1AEF4444)).border(1.dp, Color(0xFFEF4444).copy(alpha = 0.5f), RoundedCornerShape(12.dp)).padding(12.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(Icons.Rounded.Warning, contentDescription = null, tint = Color(0xFFEF4444))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text("${al.appLabel} • ${al.sender} (${fmt.format(Date(al.timestamp))})", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = textPrimary)
                                            Text(al.reason, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFFEF4444))
                                            Text(al.messagePreview, fontSize = 11.sp, color = textSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun DailyBriefingAndNotesDialog(
    isDarkTheme: Boolean,
    onDismiss: () -> Unit,
    onFeedback: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val telemetry = remember { DeviceTelemetryHelper.captureNow(context) }

    var unlockBriefingEnabled by remember { mutableStateOf(UserPrefsStore.isMorningNightBriefingEnabled(context)) }
    var notesInput by remember { mutableStateOf("") }
    var isRecordingNotes by remember { mutableStateOf(false) }
    var isProcessing by remember { mutableStateOf(false) }
    var extractedResult by remember { mutableStateOf<ExtractedWorkNotesResult?>(null) }

    val speechDictation = remember {
        AndroidSpeechDictationHelper(
            context = context,
            onPartialResult = { partial ->
                if (partial.isNotBlank()) notesInput = partial
            },
            onFinalResult = { spoken ->
                notesInput = if (notesInput.isBlank() || notesInput.startsWith(spoken.take(8))) spoken
                else "$notesInput $spoken"
            },
            onStateChanged = { listening -> isRecordingNotes = listening },
            onError = { msg -> onFeedback(msg) }
        )
    }

    DisposableEffect(Unit) {
        onDispose { speechDictation.destroy() }
    }

    val bg = if (isDarkTheme) Color(0xFF11111B) else Color(0xFFFDFBFC)
    val cardBg = if (isDarkTheme) Color(0xFF1A1927) else Color.White
    val cardBorder = if (isDarkTheme) Color.White.copy(alpha = 0.12f) else Color(0xFFE5D4D8)
    val textPrimary = if (isDarkTheme) Color.White else Color(0xFF1F1215)
    val textSecondary = if (isDarkTheme) Color(0xFFA1A1AA) else Color(0xFF6B4C51)
    val accent = Color(0xFFF59E0B)

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            color = bg,
            shape = RoundedCornerShape(22.dp),
            border = BorderStroke(1.dp, accent.copy(alpha = 0.4f)),
            modifier = Modifier.fillMaxSize().padding(16.dp).testTag("briefing_notes_dialog")
        ) {
            Column(modifier = Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.WbTwilight, contentDescription = null, tint = accent)
                        Column {
                            Text("Daily Briefing & Work Notes", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = textPrimary)
                            Text("Live clock/battery briefing & auto task extractor", fontSize = 11.sp, color = textSecondary)
                        }
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close", tint = textPrimary)
                    }
                }

                // Live Telemetry Card
                Row(
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(cardBg).border(1.dp, cardBorder, RoundedCornerShape(14.dp)).padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("${telemetry.formattedTime} • ${telemetry.formattedDate}", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = textPrimary)
                        Text(
                            "Battery: ${telemetry.batteryPercent}% (${if (telemetry.isCharging) "Charging" else "Not Charging"})",
                            fontSize = 11.sp,
                            color = Color(0xFF10B981)
                        )
                    }
                    Icon(Icons.Rounded.BatteryChargingFull, contentDescription = null, tint = Color(0xFF10B981))
                }

                // Unlock Briefing Switch + Play Now
                Column(
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(cardBg).border(1.dp, cardBorder, RoundedCornerShape(14.dp)).padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Morning & Night Unlock Briefing", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = textPrimary)
                            Text("Subah/raat phone unlock hote hi Max briefing dega", fontSize = 11.sp, color = textSecondary)
                        }
                        Switch(checked = unlockBriefingEnabled, onCheckedChange = {
                            unlockBriefingEnabled = it
                            UserPrefsStore.setMorningNightBriefingEnabled(context, it)
                        })
                    }
                    Button(
                        onClick = {
                            scope.launch {
                                isProcessing = true
                                val msg = withContext(Dispatchers.IO) { BriefingAndNotesManager.buildDailyBriefing(context, true) }
                                isProcessing = false
                                onFeedback(msg)
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = accent),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = Color.Black, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Play Briefing Now", color = Color.Black, fontWeight = FontWeight.Bold)
                    }
                }

                // Live Kaam / Meeting Notes & Task Extractor
                Column(
                    modifier = Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(cardBg).border(1.dp, cardBorder, RoundedCornerShape(14.dp)).padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Rounded.EditNote, contentDescription = null, tint = Color(0xFF6366F1))
                        Text("Live Meeting / Kaam Notes & Task Extractor", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = textPrimary)
                    }
                    OutlinedTextField(
                        value = notesInput,
                        onValueChange = { notesInput = it },
                        label = { Text("Kaam ya baatcheet ke notes likhein ya Mic se bolein...") },
                        minLines = 3,
                        maxLines = 5,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = {
                                if (isRecordingNotes) speechDictation.stopDictation()
                                else speechDictation.startDictation()
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(if (isRecordingNotes) Icons.Rounded.Stop else Icons.Rounded.Mic, contentDescription = null, tint = if (isRecordingNotes) Color(0xFFEF4444) else accent, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(if (isRecordingNotes) "Stop Mic" else "Speak Notes", color = textPrimary, fontSize = 12.sp)
                        }
                        Button(
                            onClick = {
                                if (notesInput.isNotBlank() && !isProcessing) {
                                    isProcessing = true
                                    scope.launch {
                                        val res = withContext(Dispatchers.IO) {
                                            BriefingAndNotesManager.summarizeNotesAndExtractTasks(context, notesInput)
                                        }
                                        extractedResult = res
                                        isProcessing = false
                                    }
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF6366F1)),
                            modifier = Modifier.weight(1f)
                        ) {
                            if (isProcessing) {
                                CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                            } else {
                                Text("Extract Tasks", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            }
                        }
                    }

                    extractedResult?.let { res ->
                        Column(
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(bg).padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text("Summary: ${res.summary}", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = textPrimary)
                            if (res.extractedTasks.isNotEmpty()) {
                                Text("Saved Tasks (${res.extractedTasks.size}): ${res.extractedTasks.joinToString(", ")}", fontSize = 11.sp, color = Color(0xFF10B981))
                            }
                        }
                    }
                }
            }
        }
    }
}
