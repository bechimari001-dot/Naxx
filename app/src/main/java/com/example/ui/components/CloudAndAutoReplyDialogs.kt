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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.Logout
import androidx.compose.material.icons.rounded.MarkChatRead
import androidx.compose.material.icons.rounded.Send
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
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
import com.example.accessibility.MaxNotificationListenerService
import com.example.automation.PostCallAndHabitEngine
import com.example.automation.WhatsAppAutoReplyManager
import com.example.data.CloudSyncRepository
import com.example.data.GoogleSignInManager
import com.example.data.UserPrefsStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun WhatsAppAutoReplyDialog(
    isDarkTheme: Boolean,
    onDismiss: () -> Unit,
    onFeedback: (String) -> Unit
) {
    val context = LocalContext.current
    val recentReplies by WhatsAppAutoReplyManager.recentReplies.collectAsStateWithLifecycle()
    val habitInsights by PostCallAndHabitEngine.insights.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) { PostCallAndHabitEngine.refreshInsights(context) }

    var autoReplyEnabled by remember { mutableStateOf(UserPrefsStore.isWhatsAppAutoReplyEnabled(context)) }
    var importantOnly by remember { mutableStateOf(UserPrefsStore.isWhatsAppImportantOnly(context)) }
    var postCallMemory by remember { mutableStateOf(UserPrefsStore.isPostCallMemoryEnabled(context)) }
    var proactiveHabits by remember { mutableStateOf(UserPrefsStore.isProactiveHabitEnabled(context)) }
    var introInput by remember { mutableStateOf(UserPrefsStore.getUserIntroduction(context)) }
    val notifAllowed = MaxNotificationListenerService.isEnabled(context)

    val bg = if (isDarkTheme) Color(0xFF11111B) else Color(0xFFFDFBFC)
    val cardBg = if (isDarkTheme) Color(0xFF1A1927) else Color.White
    val cardBorder = if (isDarkTheme) Color.White.copy(alpha = 0.12f) else Color(0xFFE5D4D8)
    val textPrimary = if (isDarkTheme) Color.White else Color(0xFF1F1215)
    val textSecondary = if (isDarkTheme) Color(0xFFA1A1AA) else Color(0xFF6B4C51)
    val accent = Color(0xFF10B981)

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            color = bg,
            shape = RoundedCornerShape(22.dp),
            border = BorderStroke(1.dp, accent.copy(alpha = 0.4f)),
            modifier = Modifier.fillMaxSize().padding(16.dp).testTag("whatsapp_autoreply_dialog")
        ) {
            Column(
                modifier = Modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.MarkChatRead, contentDescription = null, tint = accent)
                        Column {
                            Text("WhatsApp & Smart Automation", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = textPrimary)
                            Text("Auto-Reply with Intro • Post-Call • Habit Engine", fontSize = 11.sp, color = textSecondary)
                        }
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close Auto-Reply", tint = textPrimary)
                    }
                }

                if (!notifAllowed) {
                    Button(
                        onClick = { MaxNotificationListenerService.openNotificationAccessSettings(context) },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFF59E0B)),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Allow Notification Access (Auto-Reply ke liye zaroori)", color = Color.Black, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                }

                Column(
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(cardBg).border(1.dp, cardBorder, RoundedCornerShape(14.dp)).padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("WhatsApp & Message Auto-Reply", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = textPrimary)
                            Text("Context samajhkar aapke intro ke saath auto-reply", fontSize = 11.sp, color = textSecondary)
                        }
                        Switch(checked = autoReplyEnabled, onCheckedChange = {
                            autoReplyEnabled = it
                            UserPrefsStore.setWhatsAppAutoReplyEnabled(context, it)
                        })
                    }

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Important Messages Only", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = textPrimary)
                            Text("Sirf urgent / direct chats par reply kare", fontSize = 11.sp, color = textSecondary)
                        }
                        Switch(checked = importantOnly, onCheckedChange = {
                            importantOnly = it
                            UserPrefsStore.setWhatsAppImportantOnly(context, it)
                        })
                    }

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Post-Call Smart Follow-Up", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = textPrimary)
                            Text("Call khatam hote hi task note puchhega", fontSize = 11.sp, color = textSecondary)
                        }
                        Switch(checked = postCallMemory, onCheckedChange = {
                            postCallMemory = it
                            UserPrefsStore.setPostCallMemoryEnabled(context, it)
                        })
                    }

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Proactive Habit Learning", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = textPrimary)
                            Text("Daily app patterns seekh kar suggestions de", fontSize = 11.sp, color = textSecondary)
                        }
                        Switch(checked = proactiveHabits, onCheckedChange = {
                            proactiveHabits = it
                            UserPrefsStore.setProactiveHabitEnabled(context, it)
                        })
                    }
                }

                Column(
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(cardBg).border(1.dp, cardBorder, RoundedCornerShape(14.dp)).padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("Your Personal Introduction (Auto-Reply Intro)", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = textPrimary)
                    OutlinedTextField(
                        value = introInput,
                        onValueChange = { introInput = it },
                        minLines = 3,
                        maxLines = 5,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = {
                            UserPrefsStore.setUserIntroduction(context, introInput)
                            onFeedback("Aapka Custom Introduction save ho gaya, Sir!")
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = accent),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Save Introduction", color = Color.White, fontWeight = FontWeight.Bold)
                    }
                }

                Text("Recent Auto-Replies (${recentReplies.size})", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = textPrimary)
                if (recentReplies.isEmpty()) {
                    Text("Abhi koi auto-reply bheja nahi gaya hai, Sir.", fontSize = 12.sp, color = textSecondary)
                } else {
                    recentReplies.take(5).forEach { ev ->
                        Column(
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(cardBg).border(1.dp, cardBorder, RoundedCornerShape(12.dp)).padding(10.dp)
                        ) {
                            Text("${ev.appLabel} -> ${ev.sender}", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = accent)
                            Text("In: ${ev.incomingText}", fontSize = 11.sp, color = textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("Sent: ${ev.sentReply}", fontSize = 11.sp, color = textPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }

                if (habitInsights.isNotEmpty()) {
                    Text("Learned Habit Patterns", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = textPrimary)
                    habitInsights.take(4).forEach { h ->
                        Row(
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(cardBg).border(1.dp, cardBorder, RoundedCornerShape(12.dp)).padding(10.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = Color(0xFFF59E0B), modifier = Modifier.size(16.dp))
                            Text(h.suggestion, fontSize = 11.sp, color = textPrimary)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun CloudBrainSyncDialog(
    isDarkTheme: Boolean,
    onDismiss: () -> Unit,
    onFeedback: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val currentUser by GoogleSignInManager.currentUser.collectAsStateWithLifecycle()
    val summary by CloudSyncRepository.syncSummary.collectAsStateWithLifecycle()
    val pings by CloudSyncRepository.cloudPings.collectAsStateWithLifecycle()

    var isBusy by remember { mutableStateOf(false) }
    var pingInput by remember { mutableStateOf("") }
    val fmt = remember { SimpleDateFormat("dd MMM, hh:mm a", Locale.US) }

    val bg = if (isDarkTheme) Color(0xFF11111B) else Color(0xFFFDFBFC)
    val cardBg = if (isDarkTheme) Color(0xFF1A1927) else Color.White
    val cardBorder = if (isDarkTheme) Color.White.copy(alpha = 0.12f) else Color(0xFFE5D4D8)
    val textPrimary = if (isDarkTheme) Color.White else Color(0xFF1F1215)
    val textSecondary = if (isDarkTheme) Color(0xFFA1A1AA) else Color(0xFF6B4C51)
    val accent = Color(0xFF6366F1)

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            color = bg,
            shape = RoundedCornerShape(22.dp),
            border = BorderStroke(1.dp, accent.copy(alpha = 0.4f)),
            modifier = Modifier.fillMaxSize().padding(16.dp).testTag("cloud_brain_dialog")
        ) {
            Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(
                            if (currentUser != null) Icons.Rounded.CloudDone else Icons.Rounded.CloudSync,
                            contentDescription = null,
                            tint = accent
                        )
                        Column {
                            Text("Multi-Device Cloud Brain", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = textPrimary)
                            Text("Memories, Tasks, Expenses & Device Pings Sync", fontSize = 11.sp, color = textSecondary)
                        }
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close Cloud Brain", tint = textPrimary)
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                val user = currentUser
                if (user == null) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(cardBg)
                            .border(1.dp, cardBorder, RoundedCornerShape(16.dp))
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            "Google Account se Sign In karein taaki aapke Memories, Tasks, Expenses aur Cross-Device Pings safe Cloud Brain me sync rahein.",
                            fontSize = 13.sp,
                            color = textSecondary
                        )
                        Button(
                            onClick = {
                                if (!isBusy) {
                                    isBusy = true
                                    scope.launch {
                                        val signInRes = GoogleSignInManager.signInWithGoogle(context)
                                        if (signInRes.isSuccess) {
                                            CloudSyncRepository.attachPingsListenerIfSignedIn(context)
                                            withContext(Dispatchers.IO) {
                                                CloudSyncRepository.fullSyncAllData(context)
                                            }
                                            onFeedback("Cloud Brain signed in & synced, Sir!")
                                        } else {
                                            onFeedback(signInRes.exceptionOrNull()?.message ?: "Sign-in cancelled")
                                        }
                                        isBusy = false
                                    }
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = accent),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth().testTag("google_signin_button")
                        ) {
                            if (isBusy) {
                                CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                            }
                            Text("Sign in with Google", color = Color.White, fontWeight = FontWeight.Bold)
                        }
                    }
                } else {
                    key(user.uid) {
                        LaunchedEffect(user.uid) {
                            CloudSyncRepository.attachPingsListenerIfSignedIn(context)
                        }

                        Column(
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(cardBg).border(1.dp, cardBorder, RoundedCornerShape(14.dp)).padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text("Signed in: ${user.email ?: user.displayName ?: "Google User"}", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color(0xFF10B981))
                            Text(summary.lastSyncMessage, fontSize = 11.sp, color = textSecondary)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                Button(
                                    onClick = {
                                        if (!isBusy) {
                                            isBusy = true
                                            scope.launch {
                                                val res = withContext(Dispatchers.IO) { CloudSyncRepository.fullSyncAllData(context) }
                                                isBusy = false
                                                onFeedback(res.fold(
                                                    onSuccess = { "Synced ${it.syncedMemories} memories & ${it.syncedTasks} tasks!" },
                                                    onFailure = { it.message ?: "Sync error" }
                                                ))
                                            }
                                        }
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = accent),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(if (isBusy) "Syncing..." else "Sync Now", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                }
                                OutlinedButton(
                                    onClick = {
                                        scope.launch {
                                            GoogleSignInManager.signOut(context)
                                            onFeedback("Signed out from Cloud Brain, Sir.")
                                        }
                                    },
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Icon(Icons.Rounded.Logout, contentDescription = "Sign Out", tint = Color(0xFFEF4444), modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Sign Out", color = Color(0xFFEF4444), fontSize = 12.sp)
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = pingInput,
                                onValueChange = { pingInput = it },
                                label = { Text("Send cross-device note / ping...") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            Button(
                                onClick = {
                                    val txt = pingInput.trim()
                                    if (txt.isNotEmpty()) {
                                        pingInput = ""
                                        scope.launch {
                                            val res = withContext(Dispatchers.IO) { CloudSyncRepository.sendCrossDevicePing(context, txt) }
                                            onFeedback(res.fold(onSuccess = { it }, onFailure = { it.message ?: "Failed" }))
                                        }
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = accent),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Icon(Icons.Rounded.Send, contentDescription = "Send Ping", tint = Color.White, modifier = Modifier.size(16.dp))
                            }
                        }

                        Spacer(modifier = Modifier.height(8.dp))

                        LazyColumn(
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            contentPadding = PaddingValues(vertical = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(pings, key = { it.id }) { p ->
                                Column(
                                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(cardBg).border(1.dp, cardBorder, RoundedCornerShape(12.dp)).padding(10.dp)
                                ) {
                                    Text("${p.deviceName} • ${fmt.format(Date(p.createdAtMs))}", fontSize = 10.sp, color = accent, fontWeight = FontWeight.Bold)
                                    Text(p.message, fontSize = 13.sp, color = textPrimary)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
