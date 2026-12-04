package com.dparadox.vaultx.ui.theme

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

val LocalLiquidGlass = staticCompositionLocalOf { false }

/**
 * Full-app ambient liquid aurora backdrop matching Vault X design tokens:
 * 3 soft radial light orbs (primary blue, violet, sky) drifting slowly over 26s / 32s / 38s.
 */
@Composable
fun LiquidGlassBackdrop(
    enabled: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val bg = MaterialTheme.colorScheme.background
    val glass = LocalVxGlass.current
    val primary = MaterialTheme.colorScheme.primary

    Box(modifier = modifier.fillMaxSize().background(bg)) {
        if (enabled && glass.blobAlpha > 0f) {
            val transition = rememberInfiniteTransition(label = "vx_ambient_blobs")
            val t1 by transition.animateFloat(
                initialValue = 0f,
                targetValue = (2.0 * PI).toFloat(),
                animationSpec = infiniteRepeatable(tween(26000, easing = LinearEasing), RepeatMode.Restart),
                label = "blob1"
            )
            val t2 by transition.animateFloat(
                initialValue = 0f,
                targetValue = (2.0 * PI).toFloat(),
                animationSpec = infiniteRepeatable(tween(32000, easing = LinearEasing), RepeatMode.Restart),
                label = "blob2"
            )
            val t3 by transition.animateFloat(
                initialValue = 0f,
                targetValue = (2.0 * PI).toFloat(),
                animationSpec = infiniteRepeatable(tween(38000, easing = LinearEasing), RepeatMode.Restart),
                label = "blob3"
            )

            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                val baseRadius = maxOf(w, h) * 0.56f
                val a = glass.blobAlpha

                val c1 = Offset(w * (0.18f + 0.16f * cos(t1)), h * (0.12f + 0.10f * sin(t1)))
                val c2 = Offset(w * (0.86f + 0.14f * sin(t2)), h * (0.42f + 0.14f * cos(t2)))
                val c3 = Offset(w * (0.28f + 0.18f * sin(t3)), h * (0.86f + 0.10f * cos(t3)))

                drawCircle(
                    brush = Brush.radialGradient(listOf(primary.copy(alpha = a), Color.Transparent), center = c1, radius = baseRadius),
                    radius = baseRadius,
                    center = c1
                )
                drawCircle(
                    brush = Brush.radialGradient(listOf(VxColor.Violet.copy(alpha = a * 0.88f), Color.Transparent), center = c2, radius = baseRadius * 0.92f),
                    radius = baseRadius * 0.92f,
                    center = c2
                )
                drawCircle(
                    brush = Brush.radialGradient(listOf(VxColor.Sky.copy(alpha = a * 0.78f), Color.Transparent), center = c3, radius = baseRadius * 0.86f),
                    radius = baseRadius * 0.86f,
                    center = c3
                )
            }
        }
        content()
    }
}

/**
 * Frosted Liquid Glass surface: translucent fill, 1dp outer hairline, 1dp inner top specular highlight.
 * Falls back cleanly to solid surfaceContainer when Liquid Glass is off.
 */
fun Modifier.liquidGlassSurface(
    shape: Shape,
    elevated: Boolean = false
): Modifier = composed {
    val enabled = LocalLiquidGlass.current
    val cs = MaterialTheme.colorScheme
    val glass = LocalVxGlass.current
    if (!enabled) {
        return@composed this
            .clip(shape)
            .background(cs.surfaceContainer)
            .border(1.dp, cs.outlineVariant, shape)
    }

    val fill = if (elevated) glass.bgStrong else glass.bg
    this
        .clip(shape)
        .background(fill)
        .border(
            width = 1.dp,
            brush = Brush.verticalGradient(
                colors = listOf(glass.highlight, glass.border, glass.border)
            ),
            shape = shape
        )
}

/**
 * Hero card surface: 135-deg blue-to-violet gradient, radial ambient highlights,
 * 1dp specular rim, and subtle 7s sweeping shine band.
 */
fun Modifier.heroCardSurface(shape: Shape): Modifier = composed {
    val enabled = LocalLiquidGlass.current
    val transition = rememberInfiniteTransition(label = "vx_hero_shine")
    val shinePos by transition.animateFloat(
        initialValue = -0.6f,
        targetValue = 1.8f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 7000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "shine"
    )

    this
        .clip(shape)
        .background(
            Brush.linearGradient(
                colors = listOf(VxColor.Primary, VxColor.HeroMid, VxColor.Violet)
            )
        )
        .drawWithContent {
            // Top-right soft white radial highlight
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color.White.copy(alpha = 0.24f), Color.Transparent),
                    center = Offset(size.width * 0.92f, size.height * 0.08f),
                    radius = size.width * 0.65f
                ),
                radius = size.width * 0.65f,
                center = Offset(size.width * 0.92f, size.height * 0.08f)
            )
            // Bottom-left violet ambient glow
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(VxColor.Violet.copy(alpha = 0.42f), Color.Transparent),
                    center = Offset(size.width * 0.10f, size.height * 0.95f),
                    radius = size.width * 0.65f
                ),
                radius = size.width * 0.65f,
                center = Offset(size.width * 0.10f, size.height * 0.95f)
            )
            drawContent()
            if (enabled) {
                val x = size.width * shinePos
                drawRect(
                    brush = Brush.linearGradient(
                        colors = listOf(Color.Transparent, Color.White.copy(alpha = 0.16f), Color.Transparent),
                        start = Offset(x - size.width * 0.28f, 0f),
                        end = Offset(x + size.width * 0.28f, size.height)
                    )
                )
            }
        }
        .border(
            width = 1.dp,
            brush = Brush.verticalGradient(
                colors = listOf(Color.White.copy(alpha = 0.38f), Color.White.copy(alpha = 0.18f))
            ),
            shape = shape
        )
}
