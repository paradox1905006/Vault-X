package com.dparadox.vaultx.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.dparadox.vaultx.ui.theme.LocalVxStatus
import com.dparadox.vaultx.ui.theme.VxOverline
import com.dparadox.vaultx.ui.theme.VxSpace

/** Large screen title with optional subtitle and trailing actions. */
@Composable
fun VxHeader(title: String, subtitle: String? = null, actions: @Composable RowScope.() -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(start = VxSpace.screen, end = VxSpace.sm, top = VxSpace.xl, bottom = VxSpace.md),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.headlineSmall)
            subtitle?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        actions()
    }
}

@Composable
fun VxSectionLabel(text: String, modifier: Modifier = Modifier, trailing: @Composable (() -> Unit)? = null) {
    Row(modifier.fillMaxWidth().padding(top = VxSpace.xl, bottom = VxSpace.sm), verticalAlignment = Alignment.CenterVertically) {
        Text(text.uppercase(), style = VxOverline, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        trailing?.invoke()
    }
}

/** Calm surface card with a hairline border (works on AMOLED where tonal elevation is invisible). */
@Composable
fun VxCard(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, padding: Dp = VxSpace.lg, content: @Composable ColumnScope.() -> Unit) {
    val shape = MaterialTheme.shapes.large
    Column(
        modifier.clip(shape).background(MaterialTheme.colorScheme.surfaceContainer)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(padding),
        content = content
    )
}

/** Rounded icon tile used in lists and shortcuts. */
@Composable
fun VxIconTile(icon: ImageVector, tint: Color = MaterialTheme.colorScheme.primary, size: Dp = 40.dp) {
    Box(Modifier.size(size).clip(RoundedCornerShape(12.dp)).background(tint.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(size * 0.5f))
    }
}

/** Standard 64dp list row: icon tile, title, supporting text, trailing slot. */
@Composable
fun VxListRow(icon: ImageVector, title: String, supporting: String? = null, tint: Color = MaterialTheme.colorScheme.primary,
              onClick: (() -> Unit)? = null, trailing: @Composable (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
        .padding(horizontal = VxSpace.lg, vertical = VxSpace.sm), verticalAlignment = Alignment.CenterVertically) {
        VxIconTile(icon, tint)
        Spacer(Modifier.width(VxSpace.md))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            supporting?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis) }
        }
        trailing?.let { Spacer(Modifier.width(VxSpace.sm)); it() }
    }
}

enum class VxTone { Neutral, Info, Success, Warning, Danger }

@Composable
fun toneColor(t: VxTone): Color {
    val s = LocalVxStatus.current
    return when (t) {
        VxTone.Info -> s.info; VxTone.Success -> s.success; VxTone.Warning -> s.warning; VxTone.Danger -> s.danger
        VxTone.Neutral -> MaterialTheme.colorScheme.onSurfaceVariant
    }
}

/** Dot + label status chip, e.g. "Connected", "Paused", "Offline". Never colour-only: always has text. */
@Composable
fun VxStatusPill(label: String, tone: VxTone) {
    val c = toneColor(tone)
    Row(Modifier.clip(CircleShape).background(c.copy(alpha = 0.12f)).padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(7.dp).clip(CircleShape).background(c))
        Spacer(Modifier.width(6.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = c)
    }
}

/** Thick rounded usage bar; turns amber above 75 % and red above 90 %. */
@Composable
fun VxUsageBar(fraction: Float, modifier: Modifier = Modifier, tone: VxTone = VxTone.Info) {
    val f = fraction.coerceIn(0f, 1f)
    val c = when { f > 0.9f -> toneColor(VxTone.Danger); f > 0.75f -> toneColor(VxTone.Warning); else -> toneColor(tone) }
    LinearProgressIndicator(progress = { f }, modifier = modifier.fillMaxWidth().height(8.dp).clip(CircleShape),
        color = c, trackColor = MaterialTheme.colorScheme.surfaceContainerHighest)
}

/** Empty / error / permission state: icon, title, plain-language message, one clear action. */
@Composable
fun VxEmptyState(icon: ImageVector, title: String, message: String, actionLabel: String? = null, tone: VxTone = VxTone.Info,
                 modifier: Modifier = Modifier, onAction: (() -> Unit)? = null) {
    Column(modifier.fillMaxWidth().padding(VxSpace.xxxl), horizontalAlignment = Alignment.CenterHorizontally) {
        VxIconTile(icon, toneColor(tone), 64.dp)
        Spacer(Modifier.height(VxSpace.lg))
        Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        Spacer(Modifier.height(VxSpace.xs))
        Text(message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(VxSpace.lg))
            Button(onAction, Modifier.heightIn(min = VxSpace.touch)) { Text(actionLabel) }
        }
    }
}
