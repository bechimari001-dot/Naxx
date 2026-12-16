package com.example.ui.components

import androidx.compose.animation.animateColorAsState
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
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ZoyaState
import com.example.data.MaxThemeStyle
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

private data class SpherePoint(
    val x: Float,
    val y: Float,
    val z: Float,
    val phaseOffset: Float
)

/**
 * 3D dotted particle-matrix sphere orb matching Video 2's signature visual centerpiece.
 * Displays the glowing Thinking Mode Mascot inside the orb core during THINKING state.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ParticleMatrixOrb(
    state: ZoyaState,
    micLevel: Float,
    isDarkTheme: Boolean,
    onOrbClick: () -> Unit,
    onOrbLongPress: () -> Unit,
    modifier: Modifier = Modifier,
    themeStyle: MaxThemeStyle = if (isDarkTheme) MaxThemeStyle.DARK else MaxThemeStyle.LIGHT
) {
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }

    val points = remember {
        val count = 270
        val goldenAngle = (PI * (3.0 - sqrt(5.0))).toFloat()
        List(count) { i ->
            val y = 1f - (i / (count - 1).toFloat()) * 2f
            val r = sqrt((1f - y * y).coerceAtLeast(0f))
            val theta = goldenAngle * i
            SpherePoint(
                x = cos(theta) * r,
                y = y,
                z = sin(theta) * r,
                phaseOffset = (i % 19) * 0.34f
            )
        }
    }

    val animatedMic by animateFloatAsState(
        targetValue = if (state == ZoyaState.LISTENING) micLevel.coerceIn(0f, 1f) else 0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "particleMic"
    )

    val infiniteTransition = rememberInfiniteTransition(label = "particleSphere")
    val spinAngle by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = when (state) {
                    ZoyaState.THINKING -> 4200
                    ZoyaState.SPEAKING -> 6200
                    ZoyaState.LISTENING -> 7600
                    ZoyaState.IDLE -> 11500
                    ZoyaState.OFFLINE -> 18000
                },
                easing = LinearEasing
            ),
            repeatMode = RepeatMode.Restart
        ),
        label = "sphereSpin"
    )

    val wavePulse by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1900, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "sphereWave"
    )

    val breathe by infiniteTransition.animateFloat(
        initialValue = 0.96f,
        targetValue = 1.04f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1700, easing = EaseInOutSine),
            repeatMode = RepeatMode.Reverse
        ),
        label = "sphereBreathe"
    )

    val themeIdlePrimary = when (themeStyle) {
        MaxThemeStyle.NEON -> Color(0xFF00F0FF)
        MaxThemeStyle.PURPLE -> Color(0xFFA855F7)
        else -> Color(0xFFE11D48)
    }
    val themeIdleSecondary = when (themeStyle) {
        MaxThemeStyle.NEON -> Color(0xFFEC4899)
        MaxThemeStyle.PURPLE -> Color(0xFFF472B6)
        else -> Color(0xFFFB7185)
    }

    val primaryAccent by animateColorAsState(
        targetValue = when (state) {
            ZoyaState.OFFLINE -> if (isDarkTheme) Color(0xFF71717A) else Color(0xFFA88B8E)
            ZoyaState.IDLE -> themeIdlePrimary
            ZoyaState.LISTENING -> Color(0xFF10B981)
            ZoyaState.THINKING -> Color(0xFFF59E0B)
            ZoyaState.SPEAKING -> if (themeStyle == MaxThemeStyle.NEON) Color(0xFF00F0FF) else Color(0xFFBE123C)
        },
        animationSpec = tween(300),
        label = "orbPrimaryColor"
    )

    val secondaryAccent by animateColorAsState(
        targetValue = when (state) {
            ZoyaState.OFFLINE -> if (isDarkTheme) Color(0xFF3F3F46) else Color(0xFFD6B5B8)
            ZoyaState.IDLE -> themeIdleSecondary
            ZoyaState.LISTENING -> Color(0xFF00D2B8)
            ZoyaState.THINKING -> Color(0xFFEC4899)
            ZoyaState.SPEAKING -> Color(0xFF7C3AED)
        },
        animationSpec = tween(300),
        label = "orbSecondaryColor"
    )

    Box(
        modifier = modifier
            .size(248.dp)
            .clip(CircleShape)
            .combinedClickable(
                interactionSource = interactionSource,
                indication = ripple(bounded = true, color = primaryAccent.copy(alpha = 0.25f)),
                onClick = onOrbClick,
                onLongClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onOrbLongPress()
                }
            )
            .semantics { contentDescription = "Max 3D Voice Orb" }
            .testTag("voice_orb_container"),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cx = size.width / 2f
            val cy = size.height / 2f
            val minDim = size.minDimension

            val dynamicBoost = when (state) {
                ZoyaState.LISTENING -> 1f + animatedMic * 0.14f
                ZoyaState.SPEAKING -> 1.04f + 0.04f * sin(wavePulse * 2f)
                ZoyaState.THINKING -> breathe * 1.02f
                ZoyaState.IDLE -> breathe
                ZoyaState.OFFLINE -> 0.96f
            }

            val sphereRadius = minDim * 0.34f * dynamicBoost
            val haloRadius = minDim * 0.485f

            // Outer glowing soft radial atmosphere
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        primaryAccent.copy(alpha = if (state == ZoyaState.OFFLINE) 0.10f else 0.34f + animatedMic * 0.22f),
                        secondaryAccent.copy(alpha = if (state == ZoyaState.OFFLINE) 0.05f else 0.18f),
                        Color.Transparent
                    ),
                    center = Offset(cx, cy),
                    radius = haloRadius
                ),
                radius = haloRadius,
                center = Offset(cx, cy)
            )

            // Crisp translucent inner sphere backing (gives the glowing glassy core look in Video 2)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        if (isDarkTheme) Color(0x6627121E) else Color(0x88FFE4E6),
                        primaryAccent.copy(alpha = if (state == ZoyaState.OFFLINE) 0.08f else 0.24f),
                        secondaryAccent.copy(alpha = if (state == ZoyaState.OFFLINE) 0.04f else 0.14f)
                    ),
                    center = Offset(cx, cy),
                    radius = sphereRadius * 1.08f
                ),
                radius = sphereRadius * 1.06f,
                center = Offset(cx, cy)
            )

            // Outer concentric state ring
            val ringStroke = (2.dp.toPx() + animatedMic * 3.dp.toPx())
            drawCircle(
                color = primaryAccent.copy(alpha = if (state == ZoyaState.OFFLINE) 0.18f else 0.45f + animatedMic * 0.35f),
                radius = sphereRadius * 1.15f,
                center = Offset(cx, cy),
                style = Stroke(width = ringStroke)
            )

            // Second reactive sonar ring when listening or speaking
            if (state == ZoyaState.LISTENING || state == ZoyaState.SPEAKING) {
                val rippleProgress = (wavePulse / (2f * PI.toFloat()))
                val rippleRadius = sphereRadius * (1.12f + rippleProgress * (0.20f + animatedMic * 0.15f))
                val rippleAlpha = (1f - rippleProgress) * (0.40f + animatedMic * 0.35f)
                drawCircle(
                    color = secondaryAccent.copy(alpha = rippleAlpha.coerceIn(0f, 1f)),
                    radius = rippleRadius,
                    center = Offset(cx, cy),
                    style = Stroke(width = 1.8.dp.toPx())
                )
            }

            // 3D rotation matrices around Y and tilted X axis
            val cosY = cos(spinAngle)
            val sinY = sin(spinAngle)
            val tiltX = 0.28f + 0.08f * sin(spinAngle * 0.5f)
            val cosX = cos(tiltX)
            val sinX = sin(tiltX)

            val projected = points.map { pt ->
                val rippleAmp = when (state) {
                    ZoyaState.LISTENING -> 0.04f + animatedMic * 0.16f
                    ZoyaState.SPEAKING -> 0.09f
                    ZoyaState.THINKING -> 0.06f
                    else -> 0.015f
                }
                val rScale = 1f + rippleAmp * sin(wavePulse * 2f + pt.phaseOffset + pt.y * 3f)
                val px = pt.x * rScale
                val py = pt.y * rScale
                val pz = pt.z * rScale

                // Rotate Y
                val rx = px * cosY + pz * sinY
                val rz1 = -px * sinY + pz * cosY
                // Rotate X
                val ry = py * cosX - rz1 * sinX
                val rz = py * sinX + rz1 * cosX

                Triple(rx, ry, rz)
            }.sortedBy { it.third } // Back-to-front painter's order

            val cameraDist = 2.6f
            for ((rx, ry, rz) in projected) {
                val depthFactor = (cameraDist / (cameraDist - rz)).coerceIn(0.6f, 1.45f)
                val sx = cx + rx * sphereRadius * depthFactor
                val sy = cy + ry * sphereRadius * depthFactor

                // Normalize z from -1..1 -> 0..1 for alpha and particle radius
                val frontNorm = ((rz + 1f) * 0.5f).coerceIn(0f, 1f)
                val dotRadius = (1.35.dp.toPx() + frontNorm * 2.15.dp.toPx()) *
                    (1f + animatedMic * 0.25f)
                val dotAlpha = (0.16f + frontNorm * 0.78f).coerceIn(0.12f, 0.96f)

                val color = if ((rx + ry) > 0f) {
                    androidx.compose.ui.graphics.lerp(primaryAccent, Color(0xFF4A0418), (1f - frontNorm) * 0.35f)
                } else {
                    androidx.compose.ui.graphics.lerp(secondaryAccent, primaryAccent, frontNorm)
                }

                drawCircle(
                    color = color.copy(alpha = dotAlpha),
                    radius = dotRadius,
                    center = Offset(sx, sy)
                )
            }
        }

        AnimatedVisibility(
            visible = state == ZoyaState.THINKING,
            enter = fadeIn(tween(220)) + scaleIn(initialScale = 0.72f),
            exit = fadeOut(tween(220)) + scaleOut(targetScale = 0.72f)
        ) {
            Box(
                modifier = Modifier
                    .size(116.dp)
                    .shadow(18.dp, CircleShape, ambientColor = Color(0xFFF59E0B), spotColor = Color(0xFFEC4899))
                    .clip(CircleShape)
                    .border(
                        2.5.dp,
                        Brush.sweepGradient(listOf(Color(0xFFFFB703), Color(0xFFEC4899), Color(0xFF00F0FF), Color(0xFFFFB703))),
                        CircleShape
                    ),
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
    }
}
