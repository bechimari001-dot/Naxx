package com.example.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DragIndicator
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.ZoyaState
import com.example.ZoyaStateManager
import com.example.data.UserPrefsStore
import kotlin.math.roundToInt

/**
 * Freely draggable Thinking Mode mascot overlay matching the user's reference artwork.
 * Can be dragged anywhere across the screen with coordinates persisted automatically,
 * and shows live speech/thinking caption bubbles right next to the mascot.
 */
@Composable
fun DraggableThinkingMascotOverlay(
    visible: Boolean,
    zoyaState: ZoyaState,
    userTranscript: String,
    assistantTranscript: String,
    isDarkTheme: Boolean,
    onMascotTap: () -> Unit,
    onDismissPin: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val density = LocalDensity.current

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn() + scaleIn(initialScale = 0.8f),
        exit = fadeOut() + scaleOut(targetScale = 0.8f),
        modifier = modifier
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val maxWidthPx = with(density) { maxWidth.toPx() }
            val maxHeightPx = with(density) { maxHeight.toPx() }
            val widgetWidthPx = with(density) { 260.dp.toPx() }
            val widgetHeightPx = with(density) { 104.dp.toPx() }

            val saved = remember { UserPrefsStore.getThinkingDragOffset(context) }
            val defaultX = (maxWidthPx - widgetWidthPx - with(density) { 12.dp.toPx() }).coerceAtLeast(16f)
            val defaultY = (maxHeightPx * 0.62f).coerceAtLeast(120f)

            var offsetX by remember {
                mutableFloatStateOf(if (saved.first != 0f) saved.first.coerceIn(8f, (maxWidthPx - 100f).coerceAtLeast(16f)) else defaultX)
            }
            var offsetY by remember {
                mutableFloatStateOf(if (saved.second != 0f) saved.second.coerceIn(60f, (maxHeightPx - 120f).coerceAtLeast(80f)) else defaultY)
            }

            val cardBg = if (isDarkTheme) Color(0xDE120E1D) else Color(0xEBFFFFFF)
            val borderBrush = Brush.linearGradient(
                listOf(Color(0xFFFFB703), Color(0xFFEC4899), Color(0xFF00F0FF))
            )
            val primaryText = if (isDarkTheme) Color.White else Color(0xFF1F1215)
            val secondaryText = if (isDarkTheme) Color(0xFFCBD5E1) else Color(0xFF6B4C51)

            val showBubbleOnLeft = offsetX > maxWidthPx * 0.35f

            Row(
                modifier = Modifier
                    .offset { IntOffset(offsetX.roundToInt(), offsetY.roundToInt()) }
                    .pointerInput(maxWidthPx, maxHeightPx) {
                        detectDragGestures(
                            onDragEnd = {
                                UserPrefsStore.saveThinkingDragOffset(context, offsetX, offsetY)
                            }
                        ) { change, dragAmount ->
                            change.consume()
                            offsetX = (offsetX + dragAmount.x).coerceIn(8f, (maxWidthPx - 96f).coerceAtLeast(16f))
                            offsetY = (offsetY + dragAmount.y).coerceIn(50f, (maxHeightPx - widgetHeightPx).coerceAtLeast(80f))
                        }
                    }
                    .testTag("draggable_thinking_mascot"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                @Composable
                fun MascotSpeechBubble() {
                    Surface(
                        color = cardBg,
                        shape = RoundedCornerShape(18.dp),
                        border = BorderStroke(1.5.dp, borderBrush),
                        shadowElevation = 10.dp,
                        modifier = Modifier.widthIn(min = 120.dp, max = 188.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Rounded.DragIndicator,
                                        contentDescription = "Drag mascot",
                                        tint = Color(0xFFF59E0B),
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Spacer(modifier = Modifier.width(3.dp))
                                    Text(
                                        text = when (zoyaState) {
                                            ZoyaState.THINKING -> "THINKING..."
                                            ZoyaState.LISTENING -> "SUN RAHA HOON"
                                            ZoyaState.SPEAKING -> "MAX REPLY"
                                            else -> "DRAG ME"
                                        },
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = Color(0xFFF59E0B),
                                        letterSpacing = 0.8.sp
                                    )
                                }
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Hide floating mascot",
                                    tint = secondaryText,
                                    modifier = Modifier
                                        .size(14.dp)
                                        .clickable { onDismissPin() }
                                )
                            }

                            if (userTranscript.isNotBlank()) {
                                Text(
                                    text = "Aap: $userTranscript",
                                    fontSize = 10.sp,
                                    color = secondaryText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Text(
                                text = assistantTranscript.ifBlank { "Sir, kahin bhi drag karke rakhein!" },
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = primaryText,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                @Composable
                fun MascotOrbAvatar() {
                    Box(
                        modifier = Modifier
                            .size(72.dp)
                            .shadow(14.dp, CircleShape, ambientColor = Color(0xFFFF9800), spotColor = Color(0xFFEC4899))
                            .clip(CircleShape)
                            .background(Color(0xFF1A0D2E))
                            .border(2.5.dp, borderBrush, CircleShape)
                            .clickable { onMascotTap() },
                        contentAlignment = Alignment.Center
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.max_thinking_mascot),
                            contentDescription = "Max Thinking Mode Mascot",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }

                if (showBubbleOnLeft) {
                    MascotSpeechBubble()
                    MascotOrbAvatar()
                } else {
                    MascotOrbAvatar()
                    MascotSpeechBubble()
                }
            }
        }
    }
}

/**
 * Interactive preview modal for websites created live by Max's HTML/CSS/JS generator tool.
 */
@Composable
fun MiniWebsitePreviewDialog(
    website: ZoyaStateManager.GeneratedWebsite,
    isDarkTheme: Boolean,
    onDismiss: () -> Unit,
    onCopied: (String) -> Unit
) {
    val context = LocalContext.current
    val bg = if (isDarkTheme) Color(0xFF11111B) else Color.White
    val textPrimary = if (isDarkTheme) Color.White else Color(0xFF1F1215)

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = bg,
            shape = RoundedCornerShape(22.dp),
            border = BorderStroke(1.dp, Color(0xFFE11D48).copy(alpha = 0.45f)),
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp)
                .testTag("mini_website_dialog")
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Public,
                            contentDescription = null,
                            tint = Color(0xFFE11D48)
                        )
                        Text(
                            text = website.title.ifBlank { "Max Website Preview" },
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close Website Preview",
                            tint = textPrimary
                        )
                    }
                }

                AndroidView(
                    factory = { ctx ->
                        WebView(ctx).apply {
                            webViewClient = WebViewClient()
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            loadDataWithBaseURL(null, website.html, "text/html", "UTF-8", null)
                        }
                    },
                    update = { webView ->
                        webView.loadDataWithBaseURL(null, website.html, "text/html", "UTF-8", null)
                    },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            cm?.setPrimaryClip(ClipData.newPlainText(website.title, website.html))
                            onCopied("Website HTML clipboard par copy ho gaya, Sir!")
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Copy HTML")
                    }

                    Button(
                        onClick = onDismiss,
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFE11D48)),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Done", color = Color.White, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
