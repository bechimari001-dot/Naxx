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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Screenshot
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.VideoLibrary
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
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.AndroidSpeechDictationHelper
import com.example.voice.VoiceInterpreterAndMediaAnalyzer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class InterpreterTurn(
    val id: Long = System.currentTimeMillis(),
    val fromLang: String,
    val toLang: String,
    val original: String,
    val translated: String
)

@Composable
fun VoiceInterpreterDialog(
    isDarkTheme: Boolean,
    onDismiss: () -> Unit,
    onFeedback: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val languages = remember { listOf("Hinglish", "Hindi", "Bangla", "English", "Arabic", "Marathi", "Tamil") }

    var langA by remember { mutableStateOf("Hindi") }
    var langB by remember { mutableStateOf("English") }
    var activeDirectionAtoB by remember { mutableStateOf(true) }
    var livePreview by remember { mutableStateOf("") }
    var manualInput by remember { mutableStateOf("") }
    var isListening by remember { mutableStateOf(false) }
    var isTranslating by remember { mutableStateOf(false) }
    var turns by remember { mutableStateOf<List<InterpreterTurn>>(emptyList()) }

    val speechDictation = remember {
        AndroidSpeechDictationHelper(
            context = context,
            onPartialResult = { livePreview = it },
            onFinalResult = { spoken ->
                livePreview = ""
                val src = if (activeDirectionAtoB) langA else langB
                val dst = if (activeDirectionAtoB) langB else langA
                isTranslating = true
                scope.launch {
                    val out = withContext(Dispatchers.IO) {
                        VoiceInterpreterAndMediaAnalyzer.translateAndSpeak(context, spoken, src, dst)
                    }
                    turns = listOf(InterpreterTurn(fromLang = src, toLang = dst, original = spoken, translated = out)) + turns
                    isTranslating = false
                }
            },
            onStateChanged = { listening -> isListening = listening },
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
    val accent = Color(0xFF6366F1)

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            color = bg,
            shape = RoundedCornerShape(22.dp),
            border = BorderStroke(1.dp, accent.copy(alpha = 0.4f)),
            modifier = Modifier.fillMaxSize().padding(16.dp).testTag("voice_interpreter_dialog")
        ) {
            Column(modifier = Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.Translate, contentDescription = null, tint = accent)
                        Column {
                            Text("2-Way Real-Time Voice Interpreter", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = textPrimary)
                            Text("Bol kar turant dusri bhasha me human voice sunayein", fontSize = 11.sp, color = textSecondary)
                        }
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close", tint = textPrimary)
                    }
                }

                // Language A picker
                Text("Person A Language: $langA", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = textPrimary)
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    languages.forEach { l ->
                        Surface(
                            onClick = { langA = l },
                            color = if (langA == l) accent else cardBg,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, if (langA == l) accent else cardBorder)
                        ) {
                            Text(l, fontSize = 11.sp, color = if (langA == l) Color.White else textPrimary, modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp))
                        }
                    }
                }

                // Language B picker
                Text("Person B Language: $langB", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = textPrimary)
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    languages.forEach { l ->
                        Surface(
                            onClick = { langB = l },
                            color = if (langB == l) Color(0xFF10B981) else cardBg,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, if (langB == l) Color(0xFF10B981) else cardBorder)
                        ) {
                            Text(l, fontSize = 11.sp, color = if (langB == l) Color.White else textPrimary, modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp))
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = {
                            activeDirectionAtoB = true
                            if (isListening) speechDictation.stopDictation() else speechDictation.startDictation()
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = accent),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(if (isListening && activeDirectionAtoB) Icons.Rounded.Stop else Icons.Rounded.Mic, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("$langA -> $langB", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                    Button(
                        onClick = {
                            activeDirectionAtoB = false
                            if (isListening) speechDictation.stopDictation() else speechDictation.startDictation()
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF10B981)),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(if (isListening && !activeDirectionAtoB) Icons.Rounded.Stop else Icons.Rounded.Mic, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("$langB -> $langA", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                }

                if (livePreview.isNotBlank() || isTranslating) {
                    Text(
                        if (isTranslating) "Translating & speaking..." else "Sun raha hoon: $livePreview",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = accent
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = manualInput,
                        onValueChange = { manualInput = it },
                        label = { Text("Type text to translate ($langA -> $langB)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = {
                            val txt = manualInput.trim()
                            if (txt.isNotEmpty() && !isTranslating) {
                                manualInput = ""
                                isTranslating = true
                                scope.launch {
                                    val out = withContext(Dispatchers.IO) {
                                        VoiceInterpreterAndMediaAnalyzer.translateAndSpeak(context, txt, langA, langB)
                                    }
                                    turns = listOf(InterpreterTurn(fromLang = langA, toLang = langB, original = txt, translated = out)) + turns
                                    isTranslating = false
                                }
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = accent)
                    ) {
                        Text("Go", color = Color.White, fontWeight = FontWeight.Bold)
                    }
                }

                LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (turns.isEmpty()) {
                        item {
                            Text("Mic button dabakar bolein — Max dusri bhasha me bol kar sunayega, Sir.", fontSize = 12.sp, color = textSecondary, modifier = Modifier.padding(12.dp))
                        }
                    } else {
                        items(turns, key = { it.id }) { t ->
                            Column(
                                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(cardBg).border(1.dp, cardBorder, RoundedCornerShape(12.dp)).padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text("${t.fromLang} -> ${t.toLang}", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = accent)
                                Text(t.original, fontSize = 12.sp, color = textSecondary)
                                Text(t.translated, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = textPrimary)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun MediaSoundVideoAnalyzerDialog(
    isDarkTheme: Boolean,
    onDismiss: () -> Unit,
    onFeedback: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var questionInput by remember { mutableStateOf("") }
    var isBusy by remember { mutableStateOf(false) }
    var statusText by remember { mutableStateOf("Sir, koi bhi Video, Aas-paas ka Sound ya Phone Screen samajhne ke liye niche option chunein.") }

    val videoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null && !isBusy) {
            isBusy = true
            statusText = "Video analyze ho raha hai, Sir..."
            scope.launch {
                val res = withContext(Dispatchers.IO) {
                    VoiceInterpreterAndMediaAnalyzer.analyzeVideoUri(context, uri, questionInput)
                }
                statusText = res
                isBusy = false
            }
        }
    }

    val audioPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null && !isBusy) {
            isBusy = true
            statusText = "Audio analyze ho raha hai, Sir..."
            scope.launch {
                val res = withContext(Dispatchers.IO) {
                    VoiceInterpreterAndMediaAnalyzer.analyzeAudioUri(context, uri, questionInput)
                }
                statusText = res
                isBusy = false
            }
        }
    }

    val bg = if (isDarkTheme) Color(0xFF11111B) else Color(0xFFFDFBFC)
    val cardBg = if (isDarkTheme) Color(0xFF1A1927) else Color.White
    val cardBorder = if (isDarkTheme) Color.White.copy(alpha = 0.12f) else Color(0xFFE5D4D8)
    val textPrimary = if (isDarkTheme) Color.White else Color(0xFF1F1215)
    val textSecondary = if (isDarkTheme) Color(0xFFA1A1AA) else Color(0xFF6B4C51)
    val accent = Color(0xFF0EA5E9)

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            color = bg,
            shape = RoundedCornerShape(22.dp),
            border = BorderStroke(1.dp, accent.copy(alpha = 0.45f)),
            modifier = Modifier.fillMaxSize().padding(16.dp).testTag("video_sound_analyzer_dialog")
        ) {
            Column(
                modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.GraphicEq, contentDescription = null, tint = accent)
                        Column {
                            Text("Video, Sound & Screen Explain", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = textPrimary)
                            Text("Kuch samajh na aaye to Max dekh/sun kar samjha dega", fontSize = 11.sp, color = textSecondary)
                        }
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close", tint = textPrimary)
                    }
                }

                OutlinedTextField(
                    value = questionInput,
                    onValueChange = { questionInput = it },
                    label = { Text("Sawaal (optional, e.g. Ye kya ho raha hai?)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Button(
                    onClick = {
                        videoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly))
                    },
                    enabled = !isBusy,
                    colors = ButtonDefaults.buttonColors(containerColor = accent),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.VideoLibrary, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Pick & Explain Video", color = Color.White, fontWeight = FontWeight.Bold)
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = {
                            if (!isBusy) {
                                isBusy = true
                                statusText = "4.5 sec aas-paas ka sound record karke analyze kar raha hoon, Sir..."
                                scope.launch {
                                    val res = withContext(Dispatchers.IO) {
                                        VoiceInterpreterAndMediaAnalyzer.captureSurroundSoundAndExplain(context, questionInput)
                                    }
                                    statusText = res
                                    isBusy = false
                                }
                            }
                        },
                        enabled = !isBusy,
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF10B981)),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.GraphicEq, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Listen Sound", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }

                    OutlinedButton(
                        onClick = {
                            audioPicker.launch(arrayOf("audio/*"))
                        },
                        enabled = !isBusy,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.AudioFile, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Pick Audio", color = textPrimary, fontSize = 12.sp)
                    }
                }

                OutlinedButton(
                    onClick = {
                        if (!isBusy) {
                            isBusy = true
                            statusText = "Screen dekh kar samajh raha hoon, Sir..."
                            scope.launch {
                                val res = withContext(Dispatchers.IO) {
                                    VoiceInterpreterAndMediaAnalyzer.explainCurrentScreen(context, questionInput)
                                }
                                statusText = res
                                isBusy = false
                                onFeedback("Screen explain complete, Sir!")
                            }
                        }
                    },
                    enabled = !isBusy,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.Screenshot, contentDescription = null, tint = Color(0xFFF59E0B), modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Explain What Is On Screen Now", color = textPrimary, fontWeight = FontWeight.SemiBold)
                }

                Spacer(modifier = Modifier.height(4.dp))

                Column(
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(cardBg).border(1.dp, cardBorder, RoundedCornerShape(14.dp)).padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (isBusy) {
                            CircularProgressIndicator(color = accent, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                        }
                        Text(
                            if (isBusy) "Analyzing..." else "Max Analysis Result",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = accent
                        )
                    }
                    Text(statusText, fontSize = 13.sp, lineHeight = 19.sp, color = textPrimary)
                }
            }
        }
    }
}
