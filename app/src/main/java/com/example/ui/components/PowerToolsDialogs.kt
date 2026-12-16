package com.example.ui.components

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ZoyaStateManager
import com.example.accessibility.MaxAccessibilityService
import com.example.automation.AppMacroEngine
import com.example.automation.PowerMacro
import com.example.automation.TaskTrackerManager
import com.example.data.MaxRepository
import com.example.finance.ExpenseBrainManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

@Composable
fun PowerMacrosDialog(
    isDarkTheme: Boolean,
    onDismiss: () -> Unit,
    onFeedback: (String) -> Unit
) {
    val context = LocalContext.current
    val macros by AppMacroEngine.macros.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) { AppMacroEngine.load(context) }

    var showBuilder by remember { mutableStateOf(false) }
    var macroName by remember { mutableStateOf("") }
    var macroDesc by remember { mutableStateOf("") }
    var macroCmd by remember { mutableStateOf("sys:dnd_on,sys:wa_autoreply_on") }
    var teachName by remember { mutableStateOf("Liked Songs Tap") }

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
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp)
                .testTag("power_macros_dialog")
        ) {
            Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.Bolt, contentDescription = null, tint = accent)
                        Column {
                            Text("Power Macros & Tap Recorder", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = textPrimary)
                            Text("1-word multi-app combos + teach screen taps", fontSize = 11.sp, color = textSecondary)
                        }
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close Macros", tint = textPrimary)
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Teach App Taps Card
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(cardBg)
                        .border(1.dp, Color(0xFFF59E0B).copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("Teach Max Any App (Record Screen Taps)", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = textPrimary)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = teachName,
                            onValueChange = { teachName = it },
                            label = { Text("Macro Name") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        Button(
                            onClick = {
                                val svc = MaxAccessibilityService.instance
                                if (svc == null) {
                                    MaxAccessibilityService.openAccessibilitySettings(context)
                                    onFeedback("Pehle Accessibility Service ON karein, Sir.")
                                } else {
                                    svc.startTapRecordingOverlay(teachName.ifBlank { "Custom Tap Macro" })
                                    onFeedback("Screen par taps record karein aur DONE dabayein, Sir!")
                                    onDismiss()
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFF59E0B)),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(Icons.Rounded.TouchApp, contentDescription = null, tint = Color.Black, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Record", color = Color.Black, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                OutlinedButton(
                    onClick = { showBuilder = !showBuilder },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, tint = accent, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (showBuilder) "Hide Custom Builder" else "Create Custom Power Macro", color = textPrimary, fontSize = 12.sp)
                }

                if (showBuilder) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(cardBg)
                            .border(1.dp, cardBorder, RoundedCornerShape(14.dp))
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        OutlinedTextField(
                            value = macroName,
                            onValueChange = { macroName = it },
                            label = { Text("Name (e.g. Kaam Mode)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = macroCmd,
                            onValueChange = { macroCmd = it },
                            label = { Text("Comma tokens: sys:open:Spotify, sys:volume_set:90") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Button(
                            onClick = {
                                val name = macroName.trim()
                                if (name.isNotEmpty()) {
                                    val tokens = macroCmd.split(",").map { it.trim() }.filter { it.isNotEmpty() }
                                    AppMacroEngine.addOrUpdateMacro(
                                        context,
                                        PowerMacro(
                                            name = name,
                                            description = macroDesc.ifBlank { "${tokens.size} quick steps" },
                                            actionCommands = tokens
                                        )
                                    )
                                    macroName = ""
                                    showBuilder = false
                                    onFeedback("Macro '$name' save ho gaya, Sir!")
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF10B981)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Save Power Macro", color = Color.White, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(macros, key = { it.id }) { item ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(cardBg)
                                .border(1.dp, cardBorder, RoundedCornerShape(14.dp))
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(item.name, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = textPrimary)
                                Text(item.description, fontSize = 11.sp, color = textSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                if (item.tapSteps.isNotEmpty()) {
                                    Text("${item.tapSteps.size} recorded taps", fontSize = 10.sp, color = Color(0xFFF59E0B), fontWeight = FontWeight.SemiBold)
                                }
                            }
                            IconButton(
                                onClick = {
                                    AppMacroEngine.runMacro(context, item)
                                    onFeedback("${item.name} run ho raha hai, Sir!")
                                }
                            ) {
                                Icon(Icons.Rounded.PlayArrow, contentDescription = "Run Macro", tint = Color(0xFF10B981))
                            }
                            IconButton(onClick = { AppMacroEngine.deleteMacro(context, item.id) }) {
                                Icon(Icons.Rounded.Delete, contentDescription = "Delete Macro", tint = Color(0xFFEF4444))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ExpenseBrainDialog(
    isDarkTheme: Boolean,
    onDismiss: () -> Unit,
    onFeedback: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val expenses by MaxRepository.observeExpenses(context).collectAsStateWithLifecycle(initialValue = emptyList())

    var showManual by remember { mutableStateOf(false) }
    var isScanning by remember { mutableStateOf(false) }
    var merchant by remember { mutableStateOf("") }
    var amountText by remember { mutableStateOf("") }
    var selectedCat by remember { mutableStateOf("Food") }

    val receiptPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            isScanning = true
            scope.launch {
                val res = withContext(Dispatchers.IO) { ExpenseBrainManager.extractExpenseFromImageUri(context, uri) }
                isScanning = false
                onFeedback(res)
            }
        }
    }

    val todayStart = remember {
        Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0)
        }.timeInMillis
    }
    val totalSpend = expenses.sumOf { it.amount }
    val todaySpend = expenses.filter { it.timestamp >= todayStart }.sumOf { it.amount }
    val fmt = remember { SimpleDateFormat("dd MMM, hh:mm a", Locale.US) }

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
            modifier = Modifier.fillMaxSize().padding(16.dp).testTag("expense_brain_dialog")
        ) {
            Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.AccountBalanceWallet, contentDescription = null, tint = accent)
                        Column {
                            Text("Smart UPI & Expense Brain", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = textPrimary)
                            Text("Auto-tracks UPI alerts + Receipt OCR", fontSize = 11.sp, color = textSecondary)
                        }
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close Expenses", tint = textPrimary)
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Column(
                        modifier = Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).background(cardBg).border(1.dp, cardBorder, RoundedCornerShape(14.dp)).padding(12.dp)
                    ) {
                        Text("Today", fontSize = 11.sp, color = textSecondary)
                        Text("Rs.${todaySpend.toInt()}", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = accent)
                    }
                    Column(
                        modifier = Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).background(cardBg).border(1.dp, cardBorder, RoundedCornerShape(14.dp)).padding(12.dp)
                    ) {
                        Text("Total Tracked (${expenses.size})", fontSize = 11.sp, color = textSecondary)
                        Text("Rs.${totalSpend.toInt()}", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = textPrimary)
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            receiptPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = accent),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        if (isScanning) {
                            CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                        } else {
                            Icon(Icons.Rounded.ReceiptLong, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(if (isScanning) "Scanning..." else "Scan Bill/UPI", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                    OutlinedButton(
                        onClick = { showManual = !showManual },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, tint = accent, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Add Manual", color = textPrimary, fontSize = 12.sp)
                    }
                }

                if (showManual) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Column(
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(cardBg).border(1.dp, cardBorder, RoundedCornerShape(14.dp)).padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(value = merchant, onValueChange = { merchant = it }, label = { Text("Merchant") }, singleLine = true, modifier = Modifier.weight(1.2f))
                            OutlinedTextField(value = amountText, onValueChange = { amountText = it }, label = { Text("Rs.") }, singleLine = true, modifier = Modifier.weight(0.8f))
                        }
                        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf("Food", "Travel", "Shopping", "Bills", "General").forEach { cat ->
                                Surface(
                                    onClick = { selectedCat = cat },
                                    color = if (selectedCat == cat) accent.copy(alpha = 0.2f) else bg,
                                    shape = RoundedCornerShape(8.dp),
                                    border = BorderStroke(1.dp, if (selectedCat == cat) accent else cardBorder)
                                ) {
                                    Text(cat, fontSize = 11.sp, color = textPrimary, modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp))
                                }
                            }
                        }
                        Button(
                            onClick = {
                                val amt = amountText.toDoubleOrNull() ?: 0.0
                                if (merchant.isNotBlank() && amt > 0.0) {
                                    MaxRepository.addExpenseAsync(context, merchant.trim(), amt, selectedCat)
                                    merchant = ""; amountText = ""; showManual = false
                                    onFeedback("Expense saved, Sir!")
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = accent),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Save Expense", color = Color.White, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (expenses.isEmpty()) {
                        item {
                            Text(
                                "Abhi koi expense log nahi hua hai, Sir. UPI payment notification aate hi ya bill photo scan karne par yahan save ho jayega.",
                                fontSize = 12.sp,
                                color = textSecondary,
                                modifier = Modifier.padding(16.dp)
                            )
                        }
                    } else {
                        items(expenses, key = { it.id }) { ex ->
                            Row(
                                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(cardBg).border(1.dp, cardBorder, RoundedCornerShape(14.dp)).padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("${ex.merchant} • ${ex.category}", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = textPrimary)
                                    Text(fmt.format(Date(ex.timestamp)), fontSize = 10.sp, color = textSecondary)
                                }
                                Text("Rs.${ex.amount.toInt()}", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = accent)
                                IconButton(onClick = { MaxRepository.deleteExpenseAsync(context, ex.id) }) {
                                    Icon(Icons.Rounded.Delete, contentDescription = "Delete Expense", tint = Color(0xFFEF4444), modifier = Modifier.size(18.dp))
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
fun TaskTrackerDialog(
    isDarkTheme: Boolean,
    onDismiss: () -> Unit,
    onFeedback: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val tasks by MaxRepository.observeTasks(context).collectAsStateWithLifecycle(initialValue = emptyList())
    var newTaskInput by remember { mutableStateOf("") }

    val doneCount = tasks.count { it.status == "COMPLETED" }
    val pendingCount = tasks.count { it.status == "PENDING" }
    val failedCount = tasks.count { it.status == "FAILED" }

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
            modifier = Modifier.fillMaxSize().padding(16.dp).testTag("task_tracker_dialog")
        ) {
            Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.Checklist, contentDescription = null, tint = accent)
                        Column {
                            Text("Task Memory & Status Recall", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = textPrimary)
                            Text("Done: $doneCount • Pending: $pendingCount • Failed: $failedCount", fontSize = 11.sp, color = textSecondary)
                        }
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close Tasks", tint = textPrimary)
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                Button(
                    onClick = {
                        scope.launch {
                            val report = withContext(Dispatchers.IO) { TaskTrackerManager.buildRecallReport(context) }
                            ZoyaStateManager.updateTranscript(report)
                            ZoyaStateManager.backgroundService?.speakAloud(report)
                            onFeedback(report)
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = accent),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.RecordVoiceOver, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Speak Recall Summary (Kya Hua / Baki Hai)", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                }

                Spacer(modifier = Modifier.height(8.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = newTaskInput,
                        onValueChange = { newTaskInput = it },
                        label = { Text("Add pending task...") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = {
                            if (newTaskInput.isNotBlank()) {
                                val msg = TaskTrackerManager.addManualTask(context, newTaskInput)
                                newTaskInput = ""
                                onFeedback(msg)
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF10B981)),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text("Add", color = Color.White, fontWeight = FontWeight.Bold)
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(tasks, key = { it.id }) { t ->
                        val statusColor = when (t.status) {
                            "COMPLETED" -> Color(0xFF10B981)
                            "FAILED" -> Color(0xFFEF4444)
                            else -> Color(0xFFF59E0B)
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(cardBg).border(1.dp, cardBorder, RoundedCornerShape(14.dp)).padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(t.summary, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = textPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                if (t.resultDetail.isNotBlank()) {
                                    Text(t.resultDetail, fontSize = 11.sp, color = textSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                }
                                Text(t.status, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = statusColor)
                            }
                            if (t.status != "COMPLETED") {
                                IconButton(
                                    onClick = {
                                        MaxRepository.updateTaskStatusAsync(context, t.id, "COMPLETED", "Marked done by Sir")
                                    }
                                ) {
                                    Icon(Icons.Rounded.CheckCircle, contentDescription = "Mark Done", tint = Color(0xFF10B981))
                                }
                            }
                            IconButton(onClick = { MaxRepository.deleteTaskAsync(context, t.id) }) {
                                Icon(Icons.Rounded.Delete, contentDescription = "Delete Task", tint = Color(0xFFEF4444))
                            }
                        }
                    }
                }
            }
        }
    }
}
