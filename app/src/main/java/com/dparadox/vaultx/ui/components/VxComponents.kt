package com.dparadox.vaultx.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dparadox.vaultx.ui.theme.*

/** Vault X black squircle logo mark with blue & white X strokes. */
@Composable
fun VxLogoMark(size: Dp = 40.dp, modifier: Modifier = Modifier) {
    val radius = size * 0.30f
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(radius))
            .background(Color(0xFF0A0C12)),
        contentAlignment = Alignment.Center
    ) {
        Canvas(Modifier.size(size * 0.48f)) {
            val stroke = this.size.minDimension * 0.22f
            drawLine(
                brush = Brush.linearGradient(listOf(VxColor.PrimaryGlow, VxColor.Primary)),
                start = Offset(0f, 0f),
                end = Offset(this.size.width, this.size.height),
                strokeWidth = stroke,
                cap = StrokeCap.Round
            )
            drawLine(
                color = Color.White,
                start = Offset(this.size.width, 0f),
                end = Offset(0f, this.size.height),
                strokeWidth = stroke,
                cap = StrokeCap.Round
            )
        }
    }
}

/** Floating Liquid Glass top app bar matching the Vault X prototype. */
@Composable
fun VxTopAppBar(
    subtitle: String = "Your Files. Your Cloud.",
    onSearch: (() -> Unit)? = null,
    onSettings: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(VxRadius.Card)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = VxSpace.md, vertical = VxSpace.sm)
            .height(64.dp)
            .shadow(elevation = 10.dp, shape = shape, ambientColor = Color(0x281B2A5C), spotColor = Color(0x281B2A5C))
            .liquidGlassSurface(shape = shape, elevated = true)
            .padding(horizontal = VxSpace.md),
        verticalAlignment = Alignment.CenterVertically
    ) {
        VxLogoMark(size = 40.dp)
        Spacer(Modifier.width(VxSpace.md))
        Column(Modifier.weight(1f)) {
            Text(
                "Vault X",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1
            )
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (onSearch != null) {
            IconButton(onClick = onSearch) {
                Icon(Icons.Rounded.Search, contentDescription = "Search", tint = MaterialTheme.colorScheme.onSurface)
            }
        }
        if (onSettings != null) {
            IconButton(onClick = onSettings) {
                Icon(Icons.Rounded.Settings, contentDescription = "Settings", tint = MaterialTheme.colorScheme.onSurface)
            }
        }
    }
}

/** Large screen title with optional subtitle and trailing actions. */
@Composable
fun VxHeader(title: String, subtitle: String? = null, actions: @Composable RowScope.() -> Unit = {}) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = VxSpace.screen, end = VxSpace.sm, top = VxSpace.lg, bottom = VxSpace.md),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.headlineSmall)
            subtitle?.let {
                Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        actions()
    }
}

@Composable
fun VxSectionLabel(text: String, modifier: Modifier = Modifier, trailing: @Composable (() -> Unit)? = null) {
    Row(
        modifier.fillMaxWidth().padding(top = VxSpace.xl, bottom = VxSpace.sm),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text.uppercase(),
            style = VxOverline,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f)
        )
        trailing?.invoke()
    }
}

/** Liquid Glass surface card with 24dp radius and specular rim. */
@Composable
fun VxCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    padding: Dp = VxSpace.lg,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(VxRadius.Card)
    Column(
        modifier
            .shadow(elevation = 6.dp, shape = shape, ambientColor = Color(0x181B2A5C), spotColor = Color(0x181B2A5C))
            .liquidGlassSurface(shape = shape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(padding),
        content = content
    )
}

/** Glossy category/feature badge (140-deg gradient, white icon, 1dp inner top highlight). */
@Composable
fun VxBadge(
    icon: ImageVector,
    lightColor: Color,
    baseColor: Color,
    size: Dp = 44.dp,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(size * 0.32f)
    Box(
        modifier = modifier
            .size(size)
            .shadow(elevation = 8.dp, shape = shape, ambientColor = baseColor.copy(alpha = 0.45f), spotColor = baseColor.copy(alpha = 0.45f))
            .clip(shape)
            .background(Brush.linearGradient(colors = listOf(lightColor, baseColor)))
            .border(
                width = 1.dp,
                brush = Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.45f), Color.Transparent)),
                shape = shape
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(size * 0.52f))
    }
}

/** Rounded glossy icon tile used in lists and shortcuts. */
@Composable
fun VxIconTile(icon: ImageVector, tint: Color = MaterialTheme.colorScheme.primary, size: Dp = 42.dp) {
    val lightStop = lerp(tint, Color.White, 0.38f)
    VxBadge(icon = icon, lightColor = lightStop, baseColor = tint, size = size)
}

/** Standard 64dp list row: glossy icon badge, title, supporting text, trailing slot. */
@Composable
fun VxListRow(
    icon: ImageVector,
    title: String,
    supporting: String? = null,
    tint: Color = MaterialTheme.colorScheme.primary,
    onClick: (() -> Unit)? = null,
    trailing: @Composable (() -> Unit)? = null
) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = VxSpace.md, vertical = VxSpace.sm),
        verticalAlignment = Alignment.CenterVertically
    ) {
        VxIconTile(icon, tint, size = 42.dp)
        Spacer(Modifier.width(VxSpace.md))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            supporting?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        trailing?.let { Spacer(Modifier.width(VxSpace.sm)); it() }
    }
}

/** Blue-to-violet hero card with specular shine and glow shadow. */
@Composable
fun VxHeroCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(VxRadius.Hero)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .shadow(elevation = 16.dp, shape = shape, ambientColor = VxColor.Primary.copy(alpha = 0.45f), spotColor = VxColor.Primary.copy(alpha = 0.50f))
            .heroCardSurface(shape)
            .padding(VxSpace.xl),
        content = content
    )
}

/** Solid white button for primary action inside a Hero card. */
@Composable
fun VxHeroSolidButton(
    text: String,
    icon: ImageVector? = null,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    stacked: Boolean = false
) {
    val shape = RoundedCornerShape(VxRadius.Button)
    Surface(
        onClick = onClick,
        modifier = modifier.height(if (stacked) 68.dp else 48.dp),
        shape = shape,
        color = Color.White,
        contentColor = VxColor.PrimaryDeep
    ) {
        if (stacked) {
            Column(
                Modifier.fillMaxSize().padding(horizontal = 8.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                icon?.let { Icon(it, null, Modifier.size(20.dp)); Spacer(Modifier.height(4.dp)) }
                Text(text, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        } else {
            Row(
                Modifier.fillMaxSize().padding(horizontal = 14.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                icon?.let { Icon(it, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)) }
                Text(text, style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** Translucent glass button for secondary action inside a Hero card. */
@Composable
fun VxHeroGlassButton(
    text: String,
    icon: ImageVector? = null,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    stacked: Boolean = false
) {
    val shape = RoundedCornerShape(VxRadius.Button)
    Surface(
        onClick = onClick,
        modifier = modifier
            .height(if (stacked) 68.dp else 48.dp)
            .border(1.dp, Color.White.copy(alpha = 0.28f), shape),
        shape = shape,
        color = Color.White.copy(alpha = 0.18f),
        contentColor = Color.White
    ) {
        if (stacked) {
            Column(
                Modifier.fillMaxSize().padding(horizontal = 8.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                icon?.let { Icon(it, null, Modifier.size(20.dp)); Spacer(Modifier.height(4.dp)) }
                Text(text, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        } else {
            Row(
                Modifier.fillMaxSize().padding(horizontal = 14.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                icon?.let { Icon(it, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)) }
                Text(text, style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** Gradient primary CTA button (52dp height, 16dp radius). */
@Composable
fun VxPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true
) {
    val shape = RoundedCornerShape(VxRadius.Button)
    val brush = Brush.linearGradient(
        if (enabled) listOf(VxColor.PrimaryGlow, VxColor.Primary)
        else listOf(VxColor.Ink3.copy(alpha = 0.4f), VxColor.Ink3.copy(alpha = 0.4f))
    )
    Box(
        modifier = modifier
            .height(52.dp)
            .shadow(if (enabled) 10.dp else 0.dp, shape, ambientColor = VxColor.Primary.copy(alpha = 0.45f), spotColor = VxColor.Primary.copy(alpha = 0.45f))
            .clip(shape)
            .background(brush)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = VxSpace.xl),
        contentAlignment = Alignment.Center
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
            icon?.let { Icon(it, null, tint = Color.White, modifier = Modifier.size(20.dp)); Spacer(Modifier.width(8.dp)) }
            Text(text, style = MaterialTheme.typography.labelLarge.copy(fontSize = 15.sp), color = Color.White, maxLines = 1)
        }
    }
}

/** Floating glass segmented pill switcher with gradientPrimary active thumb. */
@Composable
fun VxSegmentedPill(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val outerShape = RoundedCornerShape(VxRadius.Tile)
    val innerShape = RoundedCornerShape(VxRadius.Button)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .liquidGlassSurface(shape = outerShape, elevated = true)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        options.forEachIndexed { index, label ->
            val selected = index == selectedIndex
            val textColor by animateColorAsState(
                if (selected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                label = "seg_text"
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(40.dp)
                    .clip(innerShape)
                    .then(
                        if (selected) Modifier.background(Brush.linearGradient(listOf(VxColor.PrimaryGlow, VxColor.Primary)))
                        else Modifier
                    )
                    .clickable { onSelect(index) },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    label,
                    style = MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp),
                    color = textColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

enum class VxTone { Neutral, Info, Success, Warning, Danger }

@Composable
fun toneColor(t: VxTone): Color {
    val s = LocalVxStatus.current
    return when (t) {
        VxTone.Info -> s.info
        VxTone.Success -> s.success
        VxTone.Warning -> s.warning
        VxTone.Danger -> s.danger
        VxTone.Neutral -> MaterialTheme.colorScheme.onSurfaceVariant
    }
}

/** Dot + label status pill, 24dp high, 14% tint. */
@Composable
fun VxStatusPill(label: String, tone: VxTone, modifier: Modifier = Modifier) {
    val c = toneColor(tone)
    Row(
        modifier
            .heightIn(min = 24.dp)
            .clip(CircleShape)
            .background(c.copy(alpha = 0.14f))
            .padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(6.dp).clip(CircleShape).background(c))
        Spacer(Modifier.width(6.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = c, maxLines = 1)
    }
}

/** Thick rounded usage bar; turns amber above 75 % and red above 90 %. */
@Composable
fun VxUsageBar(fraction: Float, modifier: Modifier = Modifier, tone: VxTone = VxTone.Info) {
    val f = fraction.coerceIn(0f, 1f)
    val c = when {
        f > 0.9f -> toneColor(VxTone.Danger)
        f > 0.75f -> toneColor(VxTone.Warning)
        else -> toneColor(tone)
    }
    LinearProgressIndicator(
        progress = { f },
        modifier = modifier.fillMaxWidth().height(8.dp).clip(CircleShape),
        color = c,
        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
    )
}

/** Empty / error / permission state inside a calm glass card. */
@Composable
fun VxEmptyState(
    icon: ImageVector,
    title: String,
    message: String,
    actionLabel: String? = null,
    tone: VxTone = VxTone.Info,
    modifier: Modifier = Modifier,
    onAction: (() -> Unit)? = null
) {
    VxCard(modifier = modifier.fillMaxWidth(), padding = VxSpace.xxl) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            VxIconTile(icon, toneColor(tone), 68.dp)
            Spacer(Modifier.height(VxSpace.lg))
            Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
            Spacer(Modifier.height(VxSpace.xs))
            Text(
                message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            if (actionLabel != null && onAction != null) {
                Spacer(Modifier.height(VxSpace.xl))
                VxPrimaryButton(text = actionLabel, onClick = onAction, modifier = Modifier.fillMaxWidth())
            }
        }
    }
}
