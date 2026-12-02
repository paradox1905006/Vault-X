package com.dparadox.vaultx.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp
import com.dparadox.vaultx.ui.theme.LocalLiquidGlass
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Ambient animated liquid-glass background with softly drifting translucent light orbs.
 * Renders a plain theme background when Liquid Glass animation is turned off.
 */
@Composable
fun LiquidGlassBackground(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val enabled = LocalLiquidGlass.current
    val cs = MaterialTheme.colorScheme
    Box(modifier.fillMaxSize().background(cs.background)) {
        if (enabled) {
            val transition = rememberInfiniteTransition(label = "liquid_glass_bg")
            val phase by transition.animateFloat(
                initialValue = 0f,
                targetValue = (2.0 * PI).toFloat(),
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 14000, easing = LinearEasing),
                    repeatMode = RepeatMode.Restart,
                ),
                label = "liquid_phase",
            )
            val pulse by transition.animateFloat(
                initialValue = 0.85f,
                targetValue = 1.15f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 6500, easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Reverse,
                ),
                label = "liquid_pulse",
            )
            val primaryOrb = cs.primary
            val tertiaryOrb = cs.tertiary
            val secondaryOrb = cs.secondary
            Canvas(Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                val minDim = minOf(w, h)

                val c1 = Offset(
                    x = w * (0.25f + 0.18f * cos(phase)),
                    y = h * (0.18f + 0.10f * sin(phase * 1.2f)),
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(primaryOrb.copy(alpha = 0.22f), Color.Transparent),
                        center = c1,
                        radius = minDim * 0.72f * pulse,
                    ),
                    radius = minDim * 0.72f * pulse,
                    center = c1,
                )

                val c2 = Offset(
                    x = w * (0.78f + 0.16f * sin(phase)),
                    y = h * (0.52f + 0.14f * cos(phase * 0.9f)),
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(tertiaryOrb.copy(alpha = 0.18f), Color.Transparent),
                        center = c2,
                        radius = minDim * 0.65f * (2f - pulse),
                    ),
                    radius = minDim * 0.65f * (2f - pulse),
                    center = c2,
                )

                val c3 = Offset(
                    x = w * (0.45f + 0.20f * cos(phase + 2.1f)),
                    y = h * (0.86f + 0.08f * sin(phase + 1.4f)),
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(secondaryOrb.copy(alpha = 0.15f), Color.Transparent),
                        center = c3,
                        radius = minDim * 0.60f * pulse,
                    ),
                    radius = minDim * 0.60f * pulse,
                    center = c3,
                )
            }
        }
        content()
    }
}

/**
 * Translucent glass surface with a subtle animated specular sheen and luminous rim border.
 * Falls back to the standard solid card styling when Liquid Glass animation is disabled.
 */
fun Modifier.liquidGlassSurface(shape: Shape): Modifier = composed {
    val enabled = LocalLiquidGlass.current
    val cs = MaterialTheme.colorScheme
    if (!enabled) {
        return@composed this
            .clip(shape)
            .background(cs.surfaceContainer)
            .border(1.dp, cs.outlineVariant, shape)
    }

    val transition = rememberInfiniteTransition(label = "liquid_glass_sheen")
    val sheen by transition.animateFloat(
        initialValue = -0.35f,
        targetValue = 1.35f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 5200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "sheen_pos",
    )

    val glassFill = Brush.linearGradient(
        colors = listOf(
            cs.surfaceContainer.copy(alpha = 0.72f),
            cs.surfaceContainerHigh.copy(alpha = 0.56f),
            cs.surfaceContainer.copy(alpha = 0.68f),
        )
    )
    val glassBorder = Brush.linearGradient(
        colors = listOf(
            Color.White.copy(alpha = 0.34f),
            cs.primary.copy(alpha = 0.22f),
            cs.outlineVariant.copy(alpha = 0.40f),
        )
    )

    this
        .clip(shape)
        .background(glassFill)
        .drawWithContent {
            drawContent()
            val x = size.width * sheen
            val sweep = Brush.linearGradient(
                colors = listOf(
                    Color.Transparent,
                    Color.White.copy(alpha = 0.11f),
                    Color.Transparent,
                ),
                start = Offset(x - size.width * 0.35f, 0f),
                end = Offset(x + size.width * 0.35f, size.height),
            )
            drawRect(brush = sweep)
        }
        .border(1.dp, glassBorder, shape)
}
