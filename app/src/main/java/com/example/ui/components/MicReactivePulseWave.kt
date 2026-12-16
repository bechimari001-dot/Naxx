package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.EaseInOutSine
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ZoyaState
import kotlin.math.PI
import kotlin.math.sin

private val CyanGlow = Color(0xFF00F0FF)
private val MagentaGlow = Color(0xFFEC4899)
private val VioletGlow = Color(0xFFD442FF)

/**
 * Renders concentric audio-reactive sonar pulse rings and a radial glow behind the VoiceOrb
 * when Zoya is actively in [ZoyaState.LISTENING].
 */
@Composable
fun MicReactiveOrbPulse(
    state: ZoyaState,
    micLevel: Float,
    modifier: Modifier = Modifier
) {
    val isListening = state == ZoyaState.LISTENING
    val targetLevel = if (isListening) micLevel.coerceIn(0f, 1f) else 0f

    val animatedLevel by animateFloatAsState(
        targetValue = targetLevel,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "orbMicLevel"
    )

    val presenceAlpha by animateFloatAsState(
        targetValue = if (isListening) 1f else 0f,
        animationSpec = tween(durationMillis = 240, easing = EaseInOutSine),
        label = "orbListeningPresence"
    )

    if (presenceAlpha <= 0.01f) return

    val infiniteTransition = rememberInfiniteTransition(label = "micOrbSonar")
    val pulseCycle by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1900, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "pulseCycle"
    )

    Canvas(
        modifier = modifier.testTag("mic_reactive_orb_pulse")
    ) {
        val center = Offset(size.width / 2f, size.height / 2f)
        val minDim = size.minDimension
        val coreEdgeRadius = minDim * 0.305f
        val maxRippleRadius = minDim * 0.495f

        // Dynamic radial aura behind the core orb
        val auraRadius = coreEdgeRadius + (minDim * 0.17f) * (0.35f + 0.65f * animatedLevel)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    CyanGlow.copy(alpha = (0.14f + 0.32f * animatedLevel) * presenceAlpha),
                    MagentaGlow.copy(alpha = (0.08f + 0.20f * animatedLevel) * presenceAlpha),
                    Color.Transparent
                ),
                center = center,
                radius = auraRadius
            ),
            radius = auraRadius,
            center = center
        )

        // 3 staggered concentric sonar rings reacting to mic level
        val ringCount = 3
        for (i in 0 until ringCount) {
            val progress = (pulseCycle + i.toFloat() / ringCount) % 1f
            val reach = 0.55f + 0.45f * animatedLevel
            val radius = coreEdgeRadius + (maxRippleRadius - coreEdgeRadius) * progress * reach
            val fade = (1f - progress) * (1f - progress)
            val strokePx = (1.25f + 2.75f * animatedLevel) * density
            val alpha = fade * (0.20f + 0.65f * animatedLevel) * presenceAlpha
            val ringColor = if (i % 2 == 0) CyanGlow else MagentaGlow

            drawCircle(
                color = ringColor.copy(alpha = alpha.coerceIn(0f, 1f)),
                radius = radius,
                center = center,
                style = Stroke(width = strokePx)
            )
        }

        // Crisp inner reactive halo hugging the core orb
        val haloRadius = coreEdgeRadius + (2.dp.toPx() + 9.dp.toPx() * animatedLevel)
        drawCircle(
            brush = Brush.linearGradient(
                colors = listOf(
                    CyanGlow.copy(alpha = (0.35f + 0.55f * animatedLevel) * presenceAlpha),
                    MagentaGlow.copy(alpha = (0.35f + 0.55f * animatedLevel) * presenceAlpha),
                    VioletGlow.copy(alpha = (0.30f + 0.45f * animatedLevel) * presenceAlpha)
                ),
                start = Offset(center.x - haloRadius, center.y),
                end = Offset(center.x + haloRadius, center.y)
            ),
            radius = haloRadius,
            center = center,
            style = Stroke(width = (1.5f + 2.2f * animatedLevel).dp.toPx())
        )
    }
}

/**
 * Dedicated real-time microphone wave visualizer strip displayed while Zoya is in [ZoyaState.LISTENING].
 */
@Composable
fun ListeningWaveStrip(
    isListening: Boolean,
    micLevel: Float,
    modifier: Modifier = Modifier
) {
    val animatedLevel by animateFloatAsState(
        targetValue = if (isListening) micLevel.coerceIn(0f, 1f) else 0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "stripMicLevel"
    )

    val waveDesc = stringResource(R.string.listening_wave_content_description)
    val labelText = stringResource(R.string.listening_mic_active_label)

    AnimatedVisibility(
        visible = isListening,
        enter = fadeIn(tween(220)) + expandVertically(tween(240)),
        exit = fadeOut(tween(180)) + shrinkVertically(tween(200)),
        modifier = modifier
    ) {
        val infiniteTransition = rememberInfiniteTransition(label = "listeningWaveStrip")
        val wavePhase by infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = (2.0 * PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1400, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "stripWavePhase"
        )

        Column(
            modifier = Modifier
                .widthIn(max = 360.dp)
                .fillMaxWidth()
                .background(Color(0x14FFFFFF), RoundedCornerShape(20.dp))
                .border(
                    width = 1.dp,
                    brush = Brush.horizontalGradient(
                        colors = listOf(
                            CyanGlow.copy(alpha = 0.25f + 0.35f * animatedLevel),
                            MagentaGlow.copy(alpha = 0.25f + 0.35f * animatedLevel)
                        )
                    ),
                    shape = RoundedCornerShape(20.dp)
                )
                .padding(horizontal = 16.dp, vertical = 10.dp)
                .semantics { contentDescription = waveDesc }
                .testTag("listening_wave_strip"),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .background(
                                color = CyanGlow.copy(alpha = 0.55f + 0.45f * animatedLevel),
                                shape = CircleShape
                            )
                    )
                    Text(
                        text = labelText,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFFD4D4D8),
                        letterSpacing = 1.2.sp
                    )
                }

                // Compact live level bar indicator
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    val segmentCount = 5
                    for (idx in 0 until segmentCount) {
                        val threshold = (idx + 1) / segmentCount.toFloat()
                        val active = animatedLevel >= threshold * 0.78f
                        Box(
                            modifier = Modifier
                                .width(6.dp)
                                .height(4.dp)
                                .background(
                                    color = when {
                                        !active -> Color.White.copy(alpha = 0.14f)
                                        idx >= 4 -> MagentaGlow
                                        else -> CyanGlow
                                    },
                                    shape = RoundedCornerShape(2.dp)
                                )
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(40.dp)
                    .testTag("listening_wave_canvas")
            ) {
                val width = size.width
                val height = size.height
                val centerY = height / 2f
                val barCount = 25
                val slotWidth = width / barCount
                val barWidth = (slotWidth * 0.46f).coerceIn(2.dp.toPx(), 5.dp.toPx())
                val corner = CornerRadius(barWidth / 2f, barWidth / 2f)

                // 1. Symmetrical multi-bar reactive equalizer
                for (i in 0 until barCount) {
                    val normX = (i + 0.5f) / barCount
                    val bellEnvelope = sin(normX * PI).toFloat()
                    val harmonic = 0.55f + 0.45f * sin(wavePhase * 2f + i * 0.65f)
                    val idleRipple = 0.08f + 0.06f * sin(wavePhase + i * 0.5f)
                    val energy = (idleRipple + animatedLevel * harmonic * 0.92f).coerceIn(0.06f, 1f)
                    val barHeight = (height * 0.92f * energy * (0.35f + 0.65f * bellEnvelope))
                        .coerceAtLeast(3.dp.toPx())

                    val left = i * slotWidth + (slotWidth - barWidth) / 2f
                    val top = centerY - barHeight / 2f

                    val barColor = androidx.compose.ui.graphics.lerp(
                        CyanGlow,
                        MagentaGlow,
                        normX
                    ).copy(alpha = 0.35f + 0.60f * energy)

                    drawRoundRect(
                        color = barColor,
                        topLeft = Offset(left, top),
                        size = Size(barWidth, barHeight),
                        cornerRadius = corner
                    )
                }

                // 2. Flowing harmonic sine ribbon overlaid on top
                val ribbonPath = Path()
                ribbonPath.moveTo(0f, centerY)
                val step = 4f
                var x = 0f
                val waveAmp = (3.dp.toPx() + 14.dp.toPx() * animatedLevel)
                while (x <= width) {
                    val normX = x / width
                    val envelope = sin(normX * PI).toFloat()
                    val y = centerY + sin(normX * 4f * PI.toFloat() - wavePhase) * waveAmp * envelope
                    ribbonPath.lineTo(x, y)
                    x += step
                }
                drawPath(
                    path = ribbonPath,
                    brush = Brush.horizontalGradient(
                        colors = listOf(
                            CyanGlow.copy(alpha = 0.45f + 0.45f * animatedLevel),
                            Color.White.copy(alpha = 0.40f + 0.45f * animatedLevel),
                            MagentaGlow.copy(alpha = 0.45f + 0.45f * animatedLevel)
                        )
                    ),
                    style = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round)
                )
            }
        }
    }
}

/**
 * Compact status pill indicating the active local "Hey Zoya" wake-word engine mode.
 */
@Composable
fun WakeWordStatusBadge(
    isServiceRunning: Boolean,
    engineState: com.example.WakeWordEngineState,
    downloadProgress: Int,
    onRetryClick: () -> Unit,
    isDarkTheme: Boolean = true,
    modifier: Modifier = Modifier
) {
    if (!isServiceRunning || engineState == com.example.WakeWordEngineState.INACTIVE) return

    val statusText = when (engineState) {
        com.example.WakeWordEngineState.VOSK_READY -> stringResource(R.string.wake_word_vosk_ready)
        com.example.WakeWordEngineState.DOWNLOADING_MODEL -> stringResource(R.string.wake_word_downloading, downloadProgress)
        com.example.WakeWordEngineState.ACOUSTIC_FALLBACK -> stringResource(R.string.wake_word_acoustic_ready)
        com.example.WakeWordEngineState.INACTIVE -> ""
    }

    val badgeColor = when (engineState) {
        com.example.WakeWordEngineState.VOSK_READY -> Color(0xFF10B981)
        com.example.WakeWordEngineState.DOWNLOADING_MODEL -> CyanGlow
        com.example.WakeWordEngineState.ACOUSTIC_FALLBACK -> MagentaGlow
        com.example.WakeWordEngineState.INACTIVE -> Color.Gray
    }

    val isRetryClickable = engineState == com.example.WakeWordEngineState.ACOUSTIC_FALLBACK
    val bgColor = if (isDarkTheme) Color(0x14FFFFFF) else Color(0xB8FFFFFF)
    val labelColor = if (isDarkTheme) Color(0xFFE4E4E7) else Color(0xFF4A252C)

    Box(
        modifier = modifier
            .then(
                if (isRetryClickable) {
                    Modifier
                        .minimumInteractiveComponentSize()
                        .clickable(onClick = onRetryClick)
                } else {
                    Modifier
                }
            )
            .testTag("wake_word_status_badge"),
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier
                .background(bgColor, RoundedCornerShape(999.dp))
                .border(1.dp, badgeColor.copy(alpha = 0.45f), RoundedCornerShape(999.dp))
                .padding(horizontal = 12.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .background(badgeColor, CircleShape)
            )
            Text(
                text = statusText,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                color = labelColor,
                letterSpacing = 0.9.sp
            )
        }
    }
}

