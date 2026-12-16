package com.example.ui.components

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoMode
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.FolderSpecial
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import com.example.automation.AutomationEngine
import com.example.automation.MaxRoutine
import com.example.automation.RoutineStore
import com.example.automation.RoutineTriggerType
import com.example.vault.SafeFileVaultManager
import com.example.vault.VaultFileItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun SmartRoutinesDialog(
    isDarkTheme: Boolean,
    onDismiss: () -> Unit,
    onFeedback: (String) -> Unit
) {
    val context = LocalContext.current
    val routines by RoutineStore.routines.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        RoutineStore.load(context)
    }

    var showCreator by remember { mutableStateOf(false) }
    var titleInput by remember { mutableStateOf("") }
    var selectedTrigger by remember { mutableStateOf(RoutineTriggerType.SCHEDULED_TIME) }
    var triggerValue by remember { mutableStateOf("08:00") }
    var actionCmd by remember { mutableStateOf("") }

    val bg = if (isDarkTheme) Color(0xFF11111B) else Color(0xFFFDFBFC)
    val cardBg = if (isDarkTheme) Color(0xFF1A1927) else Color.White
    val cardBorder = if (isDarkTheme) Color.White.copy(alpha = 0.12f) else Color(0xFFE5D4D8)
    val textPrimary = if (isDarkTheme) Color.White else Color(0xFF1F1215)
    val textSecondary = if (isDarkTheme) Color(0xFFA1A1AA) else Color(0xFF6B4C51)
    val accent = Color(0xFFE11D48)

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = bg,
            shape = RoundedCornerShape(22.dp),
            border = BorderStroke(1.dp, accent.copy(alpha = 0.4f)),
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp)
                .testTag("smart_routines_dialog")
        ) {
            Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Rounded.AutoMode, contentDescription = null, tint = accent)
                        Column {
                            Text("Smart Routines & Triggers", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = textPrimary)
                            Text("Time, Charger, Low Battery, Headphones & Wi-Fi", fontSize = 11.sp, color = textSecondary)
                        }
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close Routines", tint = textPrimary)
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                Button(
                    onClick = { showCreator = !showCreator },
                    colors = ButtonDefaults.buttonColors(containerColor = accent),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().testTag("toggle_routine_creator")
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, tint = Color.White)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (showCreator) "Hide Routine Builder" else "Add New Trigger Routine", color = Color.White, fontWeight = FontWeight.Bold)
                }

                if (showCreator) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(cardBg)
                            .border(1.dp, cardBorder, RoundedCornerShape(16.dp))
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = titleInput,
                            onValueChange = { titleInput = it },
                            label = { Text("Routine Title (e.g. Night Mode)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            RoutineTriggerType.entries.forEach { t ->
                                val selected = t == selectedTrigger
                                Surface(
                                    onClick = { selectedTrigger = t },
                                    color = if (selected) accent.copy(alpha = 0.2f) else bg,
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, if (selected) accent else cardBorder)
                                ) {
                                    Text(
                                        text = t.label,
                                        fontSize = 11.sp,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        color = if (selected) accent else textPrimary,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }
                        if (selectedTrigger == RoutineTriggerType.SCHEDULED_TIME) {
                            OutlinedTextField(
                                value = triggerValue,
                                onValueChange = { triggerValue = it },
                                label = { Text("Time (HH:mm e.g. 22:30)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        OutlinedTextField(
                            value = actionCmd,
                            onValueChange = { actionCmd = it },
                            label = { Text("Command (or 'say:Good morning Sir')") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Button(
                            onClick = {
                                val t = titleInput.trim()
                                val c = actionCmd.trim()
                                if (t.isNotEmpty() && c.isNotEmpty()) {
                                    RoutineStore.addRoutine(
                                        context,
                                        MaxRoutine(
                                            title = t,
                                            triggerType = selectedTrigger,
                                            triggerValue = if (selectedTrigger == RoutineTriggerType.SCHEDULED_TIME) triggerValue.trim() else "",
                                            actionCommand = c,
                                            enabled = true
                                        )
                                    )
                                    titleInput = ""
                                    actionCmd = ""
                                    showCreator = false
                                    onFeedback("Routine '$t' save ho gayi, Sir!")
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF10B981)),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Save Routine", color = Color.White, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(routines, key = { it.id }) { item ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(cardBg)
                                .border(1.dp, cardBorder, RoundedCornerShape(16.dp))
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(item.title, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = textPrimary)
                                val meta = if (item.triggerType == RoutineTriggerType.SCHEDULED_TIME && item.triggerValue.isNotBlank()) {
                                    "${item.triggerType.label} • ${item.triggerValue}"
                                } else {
                                    item.triggerType.label
                                }
                                Text(meta, fontSize = 11.sp, color = accent, fontWeight = FontWeight.SemiBold)
                                Text(item.actionCommand, fontSize = 11.sp, color = textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            IconButton(
                                onClick = {
                                    AutomationEngine.executeRoutine(context, item)
                                    onFeedback("Running '${item.title}', Sir!")
                                }
                            ) {
                                Icon(Icons.Rounded.PlayArrow, contentDescription = "Test Routine", tint = Color(0xFF10B981))
                            }
                            Switch(
                                checked = item.enabled,
                                onCheckedChange = { RoutineStore.toggleRoutine(context, item.id, it) }
                            )
                            IconButton(
                                onClick = { RoutineStore.deleteRoutine(context, item.id) }
                            ) {
                                Icon(Icons.Rounded.Delete, contentDescription = "Delete Routine", tint = Color(0xFFEF4444))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SafeFileVaultDialog(
    isDarkTheme: Boolean,
    onDismiss: () -> Unit,
    onFeedback: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var files by remember { mutableStateOf(SafeFileVaultManager.listVaultFiles(context)) }
    var searchQuery by remember { mutableStateOf("") }

    fun refresh() {
        files = SafeFileVaultManager.listVaultFiles(context, searchQuery)
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty()) {
            scope.launch {
                val count = withContext(Dispatchers.IO) {
                    uris.count { SafeFileVaultManager.importFromUri(context, it) != null }
                }
                refresh()
                onFeedback("$count file(s) Safe Vault me save ho gayi, Sir!")
            }
        }
    }

    val bg = if (isDarkTheme) Color(0xFF11111B) else Color(0xFFFDFBFC)
    val cardBg = if (isDarkTheme) Color(0xFF1A1927) else Color.White
    val cardBorder = if (isDarkTheme) Color.White.copy(alpha = 0.12f) else Color(0xFFE5D4D8)
    val textPrimary = if (isDarkTheme) Color.White else Color(0xFF1F1215)
    val textSecondary = if (isDarkTheme) Color(0xFFA1A1AA) else Color(0xFF6B4C51)
    val accent = Color(0xFFE11D48)

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = bg,
            shape = RoundedCornerShape(22.dp),
            border = BorderStroke(1.dp, accent.copy(alpha = 0.4f)),
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp)
                .testTag("safe_file_vault_dialog")
        ) {
            Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Rounded.FolderSpecial, contentDescription = null, tint = accent)
                        Column {
                            Text("Max Safe File Vault", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = textPrimary)
                            Text("Private SAF Vault • OCR Readout • Zip • Share", fontSize = 11.sp, color = textSecondary)
                        }
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close File Vault", tint = textPrimary)
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = { importLauncher.launch(arrayOf("*/*")) },
                        colors = ButtonDefaults.buttonColors(containerColor = accent),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f).testTag("vault_import_button")
                    ) {
                        Icon(Icons.Rounded.UploadFile, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Import Files", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }

                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                val zip = withContext(Dispatchers.IO) { SafeFileVaultManager.zipAllVaultFiles(context) }
                                refresh()
                                onFeedback(
                                    if (zip != null) "Zip ready: ${zip.name}" else "Vault khali hai, Sir!"
                                )
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f).testTag("vault_zip_all_button")
                    ) {
                        Icon(Icons.Rounded.FolderZip, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Zip All", color = textPrimary, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = {
                        searchQuery = it
                        refresh()
                    },
                    label = { Text("Search vault files...") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(10.dp))

                if (files.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(cardBg)
                            .border(1.dp, cardBorder, RoundedCornerShape(16.dp))
                            .padding(20.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Safe Vault abhi khali hai, Sir.\n'Import Files' se PDF, TXT, DOC ya Photos add karein — Max unhe OCR karke bolkar suna sakta hai, Zip bana sakta hai aur Share kar sakta hai.",
                            fontSize = 13.sp,
                            color = textSecondary
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        contentPadding = PaddingValues(vertical = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(files, key = { it.path }) { item: VaultFileItem ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(cardBg)
                                    .border(1.dp, cardBorder, RoundedCornerShape(16.dp))
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .background(accent.copy(alpha = 0.12f), CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.Rounded.FolderSpecial, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(item.name, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        text = "${item.folderLabel} • ${(item.sizeBytes / 1024).coerceAtLeast(1)} KB",
                                        fontSize = 11.sp,
                                        color = textSecondary
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        onFeedback("Reading '${item.name}', Sir...")
                                        scope.launch {
                                            val summary = withContext(Dispatchers.IO) {
                                                SafeFileVaultManager.readAloudOrSummarizeFile(context, item.path)
                                            }
                                            onFeedback(summary.take(90))
                                        }
                                    }
                                ) {
                                    Icon(Icons.Rounded.RecordVoiceOver, contentDescription = "Read Aloud", tint = Color(0xFF10B981))
                                }
                                IconButton(
                                    onClick = { SafeFileVaultManager.shareFile(context, item.path) }
                                ) {
                                    Icon(Icons.Rounded.Share, contentDescription = "Share File", tint = accent)
                                }
                                IconButton(
                                    onClick = {
                                        SafeFileVaultManager.deleteFile(context, item.path)
                                        refresh()
                                    }
                                ) {
                                    Icon(Icons.Rounded.Delete, contentDescription = "Delete File", tint = Color(0xFFEF4444))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
