package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ZoyaState
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.PlusJakartaFamily

@Composable
fun LiveHinglishCaptionsPanel(
    userTranscript: String,
    zoyaTranscript: String,
    zoyaState: ZoyaState,
    isDarkTheme: Boolean = false,
    onAssistantCardClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .widthIn(max = 600.dp)
            .animateContentSize(animationSpec = tween(220))
            .testTag("live_hinglish_captions_panel"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (userTranscript.isNotBlank() || zoyaState == ZoyaState.LISTENING) {
            UserHinglishCaptionCard(
                userTranscript = userTranscript,
                isListening = zoyaState == ZoyaState.LISTENING,
                isOffline = zoyaState == ZoyaState.OFFLINE,
                isDarkTheme = isDarkTheme
            )
        }

        AssistantHinglishCaptionCard(
            zoyaTranscript = zoyaTranscript,
            zoyaState = zoyaState,
            isDarkTheme = isDarkTheme,
            onClick = onAssistantCardClick
        )
    }
}

@Composable
private fun UserHinglishCaptionCard(
    userTranscript: String,
    isListening: Boolean,
    isOffline: Boolean,
    isDarkTheme: Boolean
) {
    val accentColor = if (isDarkTheme) Color(0xFF00F0FF) else Color(0xFF059669)
    val borderColor by animateColorAsState(
        targetValue = if (isListening) accentColor.copy(alpha = 0.55f)
        else if (isDarkTheme) Color.White.copy(alpha = 0.1f) else Color.White.copy(alpha = 0.85f),
        animationSpec = tween(250),
        label = "userCaptionBorder"
    )
    val scrollState = rememberScrollState()
    LaunchedEffect(userTranscript) {
        if (scrollState.maxValue > 0) {
            scrollState.animateScrollTo(scrollState.maxValue)
        }
    }

    val badgeTitle = when {
        isOffline -> "AAP • OFFLINE"
        isListening -> "AAP BOL RAHE HAIN • HINGLISH"
        else -> "AAPKA COMMAND • HINGLISH"
    }

    val displayText = when {
        userTranscript.isNotBlank() -> userTranscript
        isListening -> "Sun raha hoon... aap jo bolenge yahan Hinglish me dikhega."
        else -> "Bolne ke liye 'Hey Max' bolein ya orb tap karein..."
    }

    val cardBg = if (isDarkTheme) Color(0xCC12141E) else Color(0xB8FFFFFF)
    val primaryText = if (isDarkTheme) Color.White else Color(0xFF1F1215)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(cardBg)
            .border(1.dp, borderColor, RoundedCornerShape(18.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp)
            .testTag("user_caption_card")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .background(
                        color = if (isListening) accentColor else Color(0xFF94A3B8),
                        shape = CircleShape
                    )
            )
            Icon(
                imageVector = Icons.Rounded.Mic,
                contentDescription = "User Speech Caption",
                tint = if (isListening) accentColor else Color(0xFF64748B),
                modifier = Modifier.size(13.dp)
            )
            Text(
                text = badgeTitle,
                style = TextStyle(
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.0.sp,
                    color = if (isListening) accentColor else Color(0xFF64748B)
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Spacer(modifier = Modifier.size(4.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 52.dp)
                .verticalScroll(scrollState)
        ) {
            Text(
                text = displayText,
                style = TextStyle(
                    fontFamily = PlusJakartaFamily,
                    fontSize = 13.sp,
                    fontWeight = if (userTranscript.isNotBlank()) FontWeight.Medium else FontWeight.Normal,
                    fontStyle = if (userTranscript.isBlank()) FontStyle.Italic else FontStyle.Normal,
                    lineHeight = 18.sp,
                    color = if (userTranscript.isNotBlank()) primaryText else primaryText.copy(alpha = 0.6f)
                ),
                modifier = Modifier.testTag("user_caption_text")
            )
        }
    }
}

@Composable
private fun AssistantHinglishCaptionCard(
    zoyaTranscript: String,
    zoyaState: ZoyaState,
    isDarkTheme: Boolean,
    onClick: (() -> Unit)? = null
) {
    val accentPink = Color(0xFFE11D48)
    val isActive = zoyaState == ZoyaState.SPEAKING || zoyaState == ZoyaState.THINKING
    val borderColor by animateColorAsState(
        targetValue = if (isActive) accentPink.copy(alpha = 0.55f)
        else if (isDarkTheme) Color.White.copy(alpha = 0.1f) else Color.White.copy(alpha = 0.9f),
        animationSpec = tween(250),
        label = "maxCaptionBorder"
    )
    val scrollState = rememberScrollState()
    LaunchedEffect(zoyaTranscript) {
        if (scrollState.maxValue > 0) {
            scrollState.animateScrollTo(scrollState.maxValue)
        }
    }

    val badgeTitle = when (zoyaState) {
        ZoyaState.OFFLINE -> "MAX • OFFLINE"
        ZoyaState.IDLE -> "MAX • HINGLISH"
        ZoyaState.LISTENING -> "MAX • SUN RAHA HAI"
        ZoyaState.THINKING -> "MAX SOCH RAHA HAI..."
        ZoyaState.SPEAKING -> "MAX BOL RAHA HAI • HINGLISH"
    }

    val displayText = if (zoyaTranscript.isBlank()) {
        "Main Max hoon, bolo kya help karun?"
    } else {
        zoyaTranscript.trim().removeSurrounding("\"")
    }

    val cardBg = if (isDarkTheme) Color(0xCC18111C) else Color(0xC7FFFFFF)
    val primaryText = if (isDarkTheme) Color.White else Color(0xFF1F1215)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(cardBg)
            .border(1.dp, borderColor, RoundedCornerShape(18.dp))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 14.dp, vertical = 10.dp)
            .testTag("transcript_card")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .background(
                        color = if (isActive) accentPink else Color(0xFF9D174D),
                        shape = CircleShape
                    )
            )
            Icon(
                imageVector = Icons.Rounded.AutoAwesome,
                contentDescription = "Max Assistant Caption",
                tint = if (isActive) accentPink else Color(0xFF9D174D),
                modifier = Modifier.size(13.dp)
            )
            Text(
                text = badgeTitle,
                style = TextStyle(
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.0.sp,
                    color = if (isActive) accentPink else Color(0xFF9D174D)
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Spacer(modifier = Modifier.size(4.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 66.dp)
                .verticalScroll(scrollState)
        ) {
            Text(
                text = displayText,
                style = TextStyle(
                    fontFamily = PlusJakartaFamily,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    lineHeight = 20.sp,
                    color = if (zoyaState == ZoyaState.OFFLINE) primaryText.copy(alpha = 0.65f) else primaryText
                ),
                modifier = Modifier.testTag("transcript_text")
            )
        }
    }
}
