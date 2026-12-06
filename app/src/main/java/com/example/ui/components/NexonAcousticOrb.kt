package com.example.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.AssistantStatus
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun NexonAcousticOrb(
    status: AssistantStatus,
    audioLevel: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 176.dp,
    testTagName: String = "nexon_voice_orb"
) {
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    val tertiary = MaterialTheme.colorScheme.tertiary
    val errorColor = MaterialTheme.colorScheme.error
    val surfaceColor = MaterialTheme.colorScheme.surface
    val onPrimary = MaterialTheme.colorScheme.onPrimary

    val infiniteTransition = rememberInfiniteTransition(label = "nexon_orb_motion")

    val breathe by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "orb_breathe"
    )

    val sweepAngle by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "orb_sweep"
    )

    val speakingPhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1400, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "orb_speak_phase"
    )

    val smoothLevel by animateFloatAsState(
        targetValue = when (status) {
            AssistantStatus.LISTENING -> audioLevel.coerceIn(0.08f, 1f)
            AssistantStatus.SPEAKING -> 0.55f
            AssistantStatus.SEARCHING_WEB, AssistantStatus.THINKING -> 0.35f
            else -> 0f
        },
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 260f),
        label = "orb_smooth_level"
    )

    val coreAccent = when (status) {
        AssistantStatus.ERROR -> errorColor
        AssistantStatus.LISTENING -> secondary
        AssistantStatus.SPEAKING -> primary
        else -> primary
    }

    val coreSecondary = when (status) {
        AssistantStatus.ERROR -> errorColor.copy(alpha = 0.7f)
        AssistantStatus.LISTENING -> primary
        AssistantStatus.SPEAKING -> secondary
        else -> secondary
    }

    val orbDescription = when (status) {
        AssistantStatus.LISTENING -> stringResource(R.string.cd_stop_listening)
        AssistantStatus.SPEAKING -> stringResource(R.string.cd_stop_speech)
        else -> stringResource(R.string.cd_voice_orb)
    }

    val interactionSource = remember { MutableInteractionSource() }
    val isCompact = size < 80.dp

    Box(
        modifier = modifier
            .size(size)
            .minimumInteractiveComponentSize()
            .clip(CircleShape)
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(bounded = true, color = primary),
                role = Role.Button,
                onClickLabel = orbDescription,
                onClick = onClick
            )
            .testTag(testTagName),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val canvasMin = this.size.minDimension
            val center = Offset(this.size.width / 2f, this.size.height / 2f)
            val maxRadius = canvasMin / 2f

            // Outer ambient radial aura
            val auraScale = 0.86f + (breathe * 0.08f) + (smoothLevel * 0.08f)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        coreAccent.copy(alpha = if (status == AssistantStatus.IDLE) 0.24f else 0.42f),
                        coreSecondary.copy(alpha = 0.14f),
                        Color.Transparent
                    ),
                    center = center,
                    radius = maxRadius * auraScale
                ),
                radius = maxRadius * auraScale,
                center = center
            )

            // Reactive acoustic ring(s)
            if (!isCompact) {
                val outerRingRadius = maxRadius * (0.72f + smoothLevel * 0.16f + breathe * 0.04f)
                drawCircle(
                    color = coreAccent.copy(alpha = 0.22f + smoothLevel * 0.25f),
                    radius = outerRingRadius,
                    center = center,
                    style = Stroke(width = 1.8.dp.toPx())
                )

                if (status == AssistantStatus.LISTENING || status == AssistantStatus.SPEAKING) {
                    val barCount = 28
                    val baseR = maxRadius * 0.62f
                    for (i in 0 until barCount) {
                        val angleRad = (i.toFloat() / barCount) * (2f * PI.toFloat())
                        val harmonic = sin(angleRad * 3f + speakingPhase) * 0.5f + 0.5f
                        val barLen = maxRadius * (0.06f + smoothLevel * 0.22f * (0.45f + 0.55f * harmonic))
                        val start = Offset(
                            x = center.x + cos(angleRad) * baseR,
                            y = center.y + sin(angleRad) * baseR
                        )
                        val end = Offset(
                            x = center.x + cos(angleRad) * (baseR + barLen),
                            y = center.y + sin(angleRad) * (baseR + barLen)
                        )
                        drawLine(
                            color = if (i % 2 == 0) coreAccent.copy(alpha = 0.85f) else coreSecondary.copy(alpha = 0.7f),
                            start = start,
                            end = end,
                            strokeWidth = 2.4.dp.toPx(),
                            cap = StrokeCap.Round
                        )
                    }
                }
            }

            // Searching / Thinking orbital radar arcs
            if (status == AssistantStatus.SEARCHING_WEB || status == AssistantStatus.THINKING) {
                val arcRadius = maxRadius * if (isCompact) 0.88f else 0.74f
                val topLeft = Offset(center.x - arcRadius, center.y - arcRadius)
                val arcSize = Size(arcRadius * 2f, arcRadius * 2f)
                drawArc(
                    color = primary,
                    startAngle = sweepAngle,
                    sweepAngle = 110f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = (if (isCompact) 2.2.dp else 3.dp).toPx(), cap = StrokeCap.Round)
                )
                drawArc(
                    color = secondary.copy(alpha = 0.85f),
                    startAngle = sweepAngle + 180f,
                    sweepAngle = 75f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = (if (isCompact) 2.dp else 2.6.dp).toPx(), cap = StrokeCap.Round)
                )
            }

            // Inner core sphere
            val coreRadius = maxRadius * if (isCompact) 0.76f else (0.50f + smoothLevel * 0.05f)
            drawCircle(
                brush = Brush.linearGradient(
                    colors = listOf(coreAccent, coreSecondary, tertiary),
                    start = Offset(center.x - coreRadius, center.y - coreRadius),
                    end = Offset(center.x + coreRadius, center.y + coreRadius)
                ),
                radius = coreRadius,
                center = center
            )

            // Precision glass sheen inner rim
            drawCircle(
                color = surfaceColor.copy(alpha = 0.16f),
                radius = coreRadius * 0.90f,
                center = center,
                style = Stroke(width = 1.2.dp.toPx())
            )
        }

        val icon = when (status) {
            AssistantStatus.LISTENING -> Icons.Rounded.GraphicEq
            AssistantStatus.SPEAKING -> Icons.Rounded.Stop
            AssistantStatus.SEARCHING_WEB -> Icons.Rounded.Public
            AssistantStatus.THINKING -> Icons.Rounded.GraphicEq
            AssistantStatus.IDLE, AssistantStatus.ERROR -> Icons.Rounded.Mic
        }

        Icon(
            imageVector = icon,
            contentDescription = orbDescription,
            tint = onPrimary,
            modifier = Modifier.size(if (isCompact) 24.dp else 36.dp)
        )
    }
}
