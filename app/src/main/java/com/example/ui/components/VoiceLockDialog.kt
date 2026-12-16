package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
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
import com.example.ZoyaStateManager
import com.example.voice.OwnerVoiceprintManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.sqrt

@Composable
fun VoiceLockDialog(
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var hasProfile by remember { mutableStateOf(OwnerVoiceprintManager.hasEnrolledProfile(context)) }
    var voiceLockEnabled by remember { mutableStateOf(OwnerVoiceprintManager.isVoiceLockEnabled(context)) }
    var strictMode by remember { mutableStateOf(OwnerVoiceprintManager.isStrictMode(context)) }

    var isRecordingSample by remember { mutableStateOf(false) }
    var isTestingVoice by remember { mutableStateOf(false) }
    var liveEnergy by remember { mutableFloatStateOf(0f) }
    var statusText by remember {
        mutableStateOf(
            if (hasProfile) {
                "Aapka Voiceprint saved hai, Sir! Max sirf aapki awaaz pehchanega."
            } else {
                "Apni awaaz ke 3 chhote samples record karein taki Max sirf aapki (Sir) awaaz pehchane."
            }
        )
    }

    val capturedSamples = remember { mutableStateListOf<Pair<ShortArray, Int>>() }
    var stepIndex by remember { mutableIntStateOf(0) }

    val prompts = listOf(
        "Sample 1: Bolein — 'Hey Max, main Sir bol raha hoon'",
        "Sample 2: Bolein — 'Max, Patna ki location lagao'",
        "Sample 3: Bolein — 'Max, mera favorite song chala do'"
    )

    DisposableEffect(Unit) {
        onDispose {
            ZoyaStateManager.enrollmentFrameListener = null
        }
    }

    fun capturePcmWindow(durationMs: Long, onCaptured: (ShortArray, Int) -> Unit) {
        if (!ZoyaStateManager.isServiceRunning.value) {
            statusText = "Pehle Home par orb tap karke Max microphone service start karein, Sir."
            return
        }
        val maxSamples = 16000 * 3
        val buffer = ShortArray(maxSamples)
        var writePos = 0

        ZoyaStateManager.enrollmentFrameListener = { chunk, len ->
            var sumSq = 0.0
            for (i in 0 until len) {
                val s = chunk[i].toDouble()
                sumSq += s * s
            }
            val rms = sqrt(sumSq / len.coerceAtLeast(1)).toFloat()
            liveEnergy = (rms / 2800f).coerceIn(0f, 1f)

            val remaining = maxSamples - writePos
            val toCopy = len.coerceAtMost(remaining)
            if (toCopy > 0) {
                System.arraycopy(chunk, 0, buffer, writePos, toCopy)
                writePos += toCopy
            }
        }

        scope.launch {
            delay(durationMs)
            ZoyaStateManager.enrollmentFrameListener = null
            liveEnergy = 0f
            onCaptured(buffer, writePos)
        }
    }

    val accent = Color(0xFFE11D48)

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = Color(0xFF15131E),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("voice_lock_dialog")
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .background(accent.copy(alpha = 0.18f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Shield,
                            contentDescription = null,
                            tint = accent
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Voice Lock (Sir Only)",
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                        Text(
                            text = if (voiceLockEnabled) "ACTIVE — Sirf aapki awaaz" else "Sirf apni voice train karein",
                            fontSize = 11.sp,
                            color = if (voiceLockEnabled) Color(0xFF34D399) else Color(0xFFA1A1AA)
                        )
                    }
                }

                Text(
                    text = statusText,
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                    color = Color(0xFFE4E4E7)
                )

                if (isRecordingSample || isTestingVoice) {
                    LinearProgressIndicator(
                        progress = { liveEnergy },
                        color = Color(0xFF10B981),
                        trackColor = Color.White.copy(alpha = 0.12f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(RoundedCornerShape(999.dp))
                    )
                }

                if (!hasProfile || capturedSamples.isNotEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color.White.copy(alpha = 0.05f))
                            .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(14.dp))
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = prompts.getOrElse(stepIndex) { "Ready to save voiceprint!" },
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color(0xFFFDA4AF)
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            repeat(3) { idx ->
                                val done = idx < capturedSamples.size
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = if (done) Icons.Rounded.CheckCircle else Icons.Rounded.GraphicEq,
                                        contentDescription = null,
                                        tint = if (done) Color(0xFF10B981) else Color(0xFF71717A),
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = "#${idx + 1}",
                                        fontSize = 11.sp,
                                        color = if (done) Color(0xFF34D399) else Color(0xFFA1A1AA)
                                    )
                                }
                            }
                        }
                        Button(
                            onClick = {
                                if (isRecordingSample) return@Button
                                isRecordingSample = true
                                statusText = "Sun raha hoon Sir... abhi bolein (2.4 sec)..."
                                capturePcmWindow(2400L) { buf, len ->
                                    scope.launch {
                                        val valid = withContext(Dispatchers.Default) {
                                            OwnerVoiceprintManager.extractFeatureFromPcm(buf, len) != null
                                        }
                                        isRecordingSample = false
                                        if (!valid) {
                                            statusText = "Awaaz thodi tez aur clear bolein, Sir. Dobara try karein."
                                        } else {
                                            capturedSamples.add(buf to len)
                                            stepIndex = capturedSamples.size
                                            if (capturedSamples.size >= 3) {
                                                val enrolled = withContext(Dispatchers.Default) {
                                                    OwnerVoiceprintManager.enrollFromSegments(
                                                        context,
                                                        capturedSamples.toList()
                                                    )
                                                }
                                                capturedSamples.clear()
                                                stepIndex = 0
                                                if (enrolled != null) {
                                                    hasProfile = true
                                                    voiceLockEnabled = true
                                                    ZoyaStateManager.refreshVoiceLockStatus(context)
                                                    statusText = "Voice Lock Activate ho gaya, Sir! (Pitch ~${enrolled.pitchHzMean.toInt()}Hz). Ab Max sirf aapki awaaz pehchanega."
                                                } else {
                                                    statusText = "Voiceprint save nahi ho paya, Sir. Dobara try karein."
                                                }
                                            } else {
                                                statusText = "Sample ${capturedSamples.size}/3 saved ✓ Ab agla bolein, Sir!"
                                            }
                                        }
                                    }
                                }
                            },
                            enabled = !isRecordingSample && !isTestingVoice,
                            colors = ButtonDefaults.buttonColors(containerColor = accent),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("voice_lock_record_button")
                        ) {
                            Icon(Icons.Rounded.Mic, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (isRecordingSample) {
                                    "Recording Sample ${capturedSamples.size + 1}..."
                                } else {
                                    "Record Voice Sample ${capturedSamples.size + 1}/3"
                                },
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                if (hasProfile) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Sir-Only Voice Filter", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                            Text("Dusre logon ki awaaz block karein", fontSize = 11.sp, color = Color(0xFFA1A1AA))
                        }
                        Switch(
                            checked = voiceLockEnabled,
                            onCheckedChange = { checked ->
                                voiceLockEnabled = checked
                                OwnerVoiceprintManager.setVoiceLockEnabled(context, checked)
                                ZoyaStateManager.refreshVoiceLockStatus(context)
                            }
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Strict Match Mode", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                            Text("Higher threshold for noisy rooms", fontSize = 11.sp, color = Color(0xFFA1A1AA))
                        }
                        Switch(
                            checked = strictMode,
                            onCheckedChange = { checked ->
                                strictMode = checked
                                OwnerVoiceprintManager.setStrictMode(context, checked)
                            }
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                if (isTestingVoice) return@OutlinedButton
                                isTestingVoice = true
                                statusText = "Testing voice match, Sir... 2 sec bolein..."
                                capturePcmWindow(1900L) { buf, len ->
                                    scope.launch {
                                        val res = withContext(Dispatchers.Default) {
                                            OwnerVoiceprintManager.verifySpeaker(context, buf, len)
                                        }
                                        isTestingVoice = false
                                        val pct = (res.score * 100).toInt()
                                        statusText = if (res.isMatch) {
                                            "Verified Sir ✓ Match Score: $pct% (Aapki awaaz pehchan li!)"
                                        } else {
                                            "Not Matched ($pct%) — Awaaz profile se alag lagi."
                                        }
                                    }
                                }
                            },
                            enabled = !isTestingVoice && !isRecordingSample,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.2f)),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.RecordVoiceOver, contentDescription = null, modifier = Modifier.size(16.dp), tint = Color.White)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Test Voice", color = Color.White, fontSize = 12.sp)
                        }

                        OutlinedButton(
                            onClick = {
                                OwnerVoiceprintManager.clearProfile(context)
                                hasProfile = false
                                voiceLockEnabled = false
                                capturedSamples.clear()
                                stepIndex = 0
                                ZoyaStateManager.refreshVoiceLockStatus(context)
                                statusText = "Purana voiceprint delete kiya gaya, Sir. Ab naye 3 samples record karein."
                            },
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, Color(0xFFF43F5E).copy(alpha = 0.5f))
                        ) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Reset Voiceprint", tint = Color(0xFFF43F5E), modifier = Modifier.size(18.dp))
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onDismiss) {
                        Text("Done", color = Color(0xFFFDA4AF), fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
