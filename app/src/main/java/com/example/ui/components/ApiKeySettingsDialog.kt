package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ApiKeyStore
import com.example.ZoyaStateManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun ApiKeySettingsDialog(
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    @Suppress("DEPRECATION")
    val clipboardManager = LocalClipboardManager.current
    val scope = rememberCoroutineScope()

    val savedCustomKey = remember { ApiKeyStore.getCustomApiKey(context) }
    val hasBuildConfigKey = remember { ApiKeyStore.getBuildConfigApiKey().isNotBlank() }

    var inputKey by remember { mutableStateOf(savedCustomKey) }
    var showKeyText by remember { mutableStateOf(false) }
    var isVerifying by remember { mutableStateOf(false) }
    var feedbackMessage by remember { mutableStateOf<String?>(null) }
    var isErrorFeedback by remember { mutableStateOf(false) }
    var allowForceSave by remember { mutableStateOf(false) }

    val activeSourceLabel = when {
        savedCustomKey.isNotBlank() -> "App Custom Key Active (${ApiKeyStore.maskKey(savedCustomKey)})"
        hasBuildConfigKey -> "AI Studio Secret Key Active"
        else -> "Koi Gemini API Key Set Nahi Hai"
    }

    AlertDialog(
        onDismissRequest = { if (!isVerifying) onDismiss() },
        containerColor = Color(0xFF12121A),
        titleContentColor = Color.White,
        textContentColor = Color(0xFFE4E4E7),
        shape = RoundedCornerShape(24.dp),
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .background(Color(0x26EC4899), CircleShape)
                        .border(1.dp, Color(0xFFEC4899).copy(alpha = 0.5f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Key,
                        contentDescription = null,
                        tint = Color(0xFFEC4899),
                        modifier = Modifier.size(20.dp)
                    )
                }
                Column {
                    Text(
                        text = "Gemini API Key",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                    Text(
                        text = activeSourceLabel,
                        fontSize = 11.sp,
                        color = if (savedCustomKey.isNotBlank() || hasBuildConfigKey) {
                            Color(0xFF34D399)
                        } else {
                            Color(0xFFFBBF24)
                        }
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Voice aur automation chalane ke liye apna Gemini API key yahan paste karein (aistudio.google.com se mil jayega). Ye key aapke device par locally save rahegi.",
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                    color = Color(0xFFA1A1AA)
                )

                OutlinedTextField(
                    value = inputKey,
                    onValueChange = {
                        inputKey = it
                        feedbackMessage = null
                        allowForceSave = false
                    },
                    label = { Text("Gemini API Key (AIza...)", fontSize = 12.sp) },
                    placeholder = { Text("AIzaSy...", color = Color(0xFF52525B)) },
                    singleLine = true,
                    visualTransformation = if (showKeyText) {
                        VisualTransformation.None
                    } else {
                        PasswordVisualTransformation()
                    },
                    trailingIcon = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = {
                                    val clipText = clipboardManager.getText()?.text?.trim().orEmpty()
                                    if (clipText.isNotEmpty()) {
                                        inputKey = clipText
                                        feedbackMessage = "Clipboard se key paste ho gayi! Verify & Save dabaye."
                                        isErrorFeedback = false
                                        allowForceSave = false
                                    } else {
                                        feedbackMessage = "Clipboard khali hai."
                                        isErrorFeedback = true
                                    }
                                },
                                modifier = Modifier.testTag("paste_api_key_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ContentPaste,
                                    contentDescription = "Paste API Key",
                                    tint = Color(0xFF00F0FF)
                                )
                            }
                            IconButton(
                                onClick = { showKeyText = !showKeyText },
                                modifier = Modifier.testTag("toggle_api_key_visibility")
                            ) {
                                Icon(
                                    imageVector = if (showKeyText) {
                                        Icons.Rounded.VisibilityOff
                                    } else {
                                        Icons.Rounded.Visibility
                                    },
                                    contentDescription = if (showKeyText) "Hide API Key" else "Show API Key",
                                    tint = Color(0xFFA1A1AA)
                                )
                            }
                        }
                    },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        focusedBorderColor = Color(0xFF00F0FF),
                        unfocusedBorderColor = Color(0xFF27272A),
                        focusedLabelColor = Color(0xFF00F0FF),
                        unfocusedLabelColor = Color(0xFFA1A1AA),
                        cursorColor = Color(0xFF00F0FF)
                    ),
                    shape = RoundedCornerShape(14.dp),
                    textStyle = TextStyle(fontSize = 14.sp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("gemini_api_key_input")
                )

                feedbackMessage?.let { msg ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                color = if (isErrorFeedback) Color(0x26EF4444) else Color(0x2610B981),
                                shape = RoundedCornerShape(10.dp)
                            )
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = if (isErrorFeedback) Icons.Rounded.WarningAmber else Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = if (isErrorFeedback) Color(0xFFF87171) else Color(0xFF34D399),
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = msg,
                            fontSize = 12.sp,
                            lineHeight = 16.sp,
                            color = if (isErrorFeedback) Color(0xFFFCA5A5) else Color(0xFFA7F3D0)
                        )
                    }
                }

                if (allowForceSave && inputKey.trim().length >= 16) {
                    OutlinedButton(
                        onClick = {
                            ApiKeyStore.saveCustomApiKey(context, inputKey.trim())
                            ZoyaStateManager.stopActiveSession()
                            ZoyaStateManager.clearStickyErrorToIdle("API Key save ho gayi! Ab 'Hey Max' bolein ya orb tap karein.")
                            onDismiss()
                        },
                        enabled = !isVerifying,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = Color(0xFF00F0FF)
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("force_save_api_key_button")
                    ) {
                        Text("Save Anyway (Skip Check)", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }

                if (savedCustomKey.isNotBlank()) {
                    OutlinedButton(
                        onClick = {
                            ApiKeyStore.clearCustomApiKey(context)
                            inputKey = ""
                            ZoyaStateManager.stopActiveSession()
                            isErrorFeedback = false
                            allowForceSave = false
                            feedbackMessage = "Custom API key hata di gayi hai."
                        },
                        enabled = !isVerifying,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = Color(0xFFF87171)
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("clear_api_key_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.size(6.dp))
                        Text("Remove Custom Key", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val trimmed = inputKey.trim()
                    if (trimmed.isBlank()) {
                        isErrorFeedback = true
                        feedbackMessage = "Please valid Gemini API key paste karein."
                        return@Button
                    }
                    isVerifying = true
                    feedbackMessage = null
                    allowForceSave = false
                    scope.launch {
                        val result = withContext(Dispatchers.IO) {
                            ApiKeyStore.verifyGeminiApiKey(trimmed)
                        }
                        isVerifying = false
                        when (result) {
                            is ApiKeyStore.VerifyResult.Valid -> {
                                ApiKeyStore.saveCustomApiKey(context, trimmed)
                                ZoyaStateManager.stopActiveSession()
                                ZoyaStateManager.clearStickyErrorToIdle("API Key save aur verify ho gayi! Ab 'Hey Max' bolein ya orb tap karein.")
                                onDismiss()
                            }
                            is ApiKeyStore.VerifyResult.NetworkWarning -> {
                                ApiKeyStore.saveCustomApiKey(context, trimmed)
                                ZoyaStateManager.stopActiveSession()
                                ZoyaStateManager.clearStickyErrorToIdle("API Key save ho gayi! Ab 'Hey Max' bolein ya orb tap karein.")
                                onDismiss()
                            }
                            is ApiKeyStore.VerifyResult.Invalid -> {
                                isErrorFeedback = true
                                allowForceSave = true
                                feedbackMessage = "Key verify warning: ${result.reason}"
                            }
                        }
                    }
                },
                enabled = !isVerifying,
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFFEC4899),
                    contentColor = Color.White
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.testTag("save_api_key_button")
            ) {
                if (isVerifying) {
                    CircularProgressIndicator(
                        color = Color.White,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.size(8.dp))
                    Text("Checking...")
                } else {
                    Text("Verify & Save", fontWeight = FontWeight.Bold)
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isVerifying,
                modifier = Modifier.testTag("cancel_api_key_button")
            ) {
                Text("Close", color = Color(0xFFA1A1AA))
            }
        }
    )
}
