package com.example.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.example.ui.theme.CyanAccent
import com.example.ui.theme.NeonEmerald
import com.example.ui.theme.SaffronLight
import com.example.ui.theme.SaffronPrimary
import com.example.ui.theme.VioletLight
import com.example.ui.theme.VioletSecondary
import com.example.viewmodel.AssistantStatus
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun VoiceOrbVisualizer(
    status: AssistantStatus,
    amplitude: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "OrbTransitions")

    val rotation by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 6000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "rotation"
    )

    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 0.95f,
        targetValue = 1.08f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse"
    )

    val rippleAlpha by infiniteTransition.animateFloat(
        initialValue = 0.6f,
        targetValue = 0.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "rippleAlpha"
    )

    val rippleRadiusFactor by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = 1.45f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "rippleRadiusFactor"
    )

    val primaryColor = when (status) {
        AssistantStatus.LISTENING -> CyanAccent
        AssistantStatus.SPEAKING -> SaffronPrimary
        AssistantStatus.PROCESSING -> VioletSecondary
        AssistantStatus.EXECUTING_ACTION -> NeonEmerald
        else -> SaffronPrimary
    }

    val secondaryColor = when (status) {
        AssistantStatus.LISTENING -> SaffronLight
        AssistantStatus.SPEAKING -> VioletLight
        AssistantStatus.PROCESSING -> CyanAccent
        AssistantStatus.EXECUTING_ACTION -> CyanAccent
        else -> VioletSecondary
    }

    Box(
        modifier = modifier
            .size(220.dp)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(220.dp)) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val baseRadius = (size.minDimension / 2f) * 0.52f
            val dynamicRadius = baseRadius * (if (status == AssistantStatus.LISTENING || status == AssistantStatus.SPEAKING) {
                1f + (amplitude * 0.45f)
            } else {
                pulseScale
            })

            // Outer energy ripples when active
            if (status == AssistantStatus.LISTENING || status == AssistantStatus.SPEAKING) {
                drawCircle(
                    color = primaryColor.copy(alpha = rippleAlpha * 0.4f),
                    radius = dynamicRadius * rippleRadiusFactor,
                    center = center,
                    style = Stroke(width = 3.dp.toPx())
                )
                drawCircle(
                    color = secondaryColor.copy(alpha = rippleAlpha * 0.25f),
                    radius = dynamicRadius * (rippleRadiusFactor * 1.18f),
                    center = center,
                    style = Stroke(width = 1.5.dp.toPx())
                )
            }

            // Glow ring background
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        primaryColor.copy(alpha = 0.35f),
                        secondaryColor.copy(alpha = 0.15f),
                        Color.Transparent
                    ),
                    center = center,
                    radius = dynamicRadius * 1.5f
                ),
                radius = dynamicRadius * 1.5f,
                center = center
            )

            // Animated Sine Wave Aura
            val wavePath = Path()
            val points = 72
            val angleStep = (2 * PI / points).toFloat()
            val waveAmplitude = if (status == AssistantStatus.LISTENING || status == AssistantStatus.SPEAKING) {
                8.dp.toPx() + (amplitude * 24.dp.toPx())
            } else {
                4.dp.toPx()
            }

            for (i in 0..points) {
                val angle = i * angleStep
                val rotAngle = angle + Math.toRadians(rotation.toDouble()).toFloat()
                val waveOffset = sin(angle * 6 + Math.toRadians(rotation * 2.5).toFloat()) * waveAmplitude
                val r = dynamicRadius + waveOffset
                val x = center.x + r * cos(rotAngle)
                val y = center.y + r * sin(rotAngle)

                if (i == 0) {
                    wavePath.moveTo(x, y)
                } else {
                    wavePath.lineTo(x, y)
                }
            }
            wavePath.close()

            drawPath(
                path = wavePath,
                brush = Brush.sweepGradient(
                    colors = listOf(primaryColor, secondaryColor, CyanAccent, primaryColor),
                    center = center
                ),
                style = Stroke(width = 3.5.dp.toPx())
            )

            // Inner Orb core
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.95f),
                        secondaryColor.copy(alpha = 0.85f),
                        primaryColor.copy(alpha = 0.9f),
                        Color(0xFF0F0C20)
                    ),
                    center = Offset(center.x - dynamicRadius * 0.25f, center.y - dynamicRadius * 0.25f),
                    radius = dynamicRadius
                ),
                radius = dynamicRadius * 0.85f,
                center = center
            )

            // Inner highlight sphere
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color.White.copy(alpha = 0.5f), Color.Transparent),
                    center = Offset(center.x - dynamicRadius * 0.35f, center.y - dynamicRadius * 0.35f),
                    radius = dynamicRadius * 0.45f
                ),
                radius = dynamicRadius * 0.45f,
                center = Offset(center.x - dynamicRadius * 0.25f, center.y - dynamicRadius * 0.25f)
            )
        }
    }
}
