package com.dparadox.vaultx.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/* ───────────── Vault X design tokens ───────────── */

object VxPalette {
    val Blue = Color(0xFF2F7BFF)        // electric blue – primary actions only
    val BlueBright = Color(0xFF5B9BFF)  // primary on dark
    val BlueDeep = Color(0xFF1453D6)    // primary on light
    val Ink = Color(0xFF070A12)         // near-black navy
    val Navy900 = Color(0xFF0B1020)
    val Navy800 = Color(0xFF111829)
    val Navy700 = Color(0xFF182136)
    val Navy600 = Color(0xFF232D45)
    val Mist = Color(0xFFF5F7FB)
    val Cloud = Color(0xFFE8ECF4)
    val Slate = Color(0xFF8A94A8)
    val Success = Color(0xFF2FC38A)
    val Warning = Color(0xFFF2B33D)
    val Danger = Color(0xFFFF5A5F)
}

/** Spacing scale (4-pt grid). Use these instead of literal dp values. */
object VxSpace {
    val xxs = 2.dp; val xs = 4.dp; val sm = 8.dp; val md = 12.dp
    val lg = 16.dp; val xl = 20.dp; val xxl = 24.dp; val xxxl = 32.dp
    val screen = 20.dp          // horizontal screen gutter
    val touch = 48.dp           // minimum touch target
}

/** Status colours that Material 3 doesn't provide. */
@Immutable
data class VxStatus(val success: Color, val warning: Color, val danger: Color, val info: Color, val divider: Color)

val LocalVxStatus = staticCompositionLocalOf {
    VxStatus(VxPalette.Success, VxPalette.Warning, VxPalette.Danger, VxPalette.Blue, Color(0x1FFFFFFF))
}

val LocalLiquidGlass = staticCompositionLocalOf { true }

private val DarkScheme = darkColorScheme(
    primary = VxPalette.BlueBright, onPrimary = Color(0xFF00163F),
    primaryContainer = Color(0xFF11306E), onPrimaryContainer = Color(0xFFD9E5FF),
    secondary = Color(0xFFB4C3E6), onSecondary = Color(0xFF14203A),
    secondaryContainer = VxPalette.Navy700, onSecondaryContainer = Color(0xFFDCE4F7),
    tertiary = Color(0xFF7FD8C4), onTertiary = Color(0xFF00382D),
    background = VxPalette.Navy900, onBackground = Color(0xFFE9EDF6),
    surface = VxPalette.Navy900, onSurface = Color(0xFFE9EDF6),
    surfaceVariant = VxPalette.Navy700, onSurfaceVariant = Color(0xFFA9B3C7),
    surfaceContainerLowest = VxPalette.Ink, surfaceContainerLow = Color(0xFF0E1424),
    surfaceContainer = VxPalette.Navy800, surfaceContainerHigh = VxPalette.Navy700,
    surfaceContainerHighest = VxPalette.Navy600,
    outline = Color(0xFF3A4560), outlineVariant = Color(0xFF232C42),
    error = Color(0xFFFF8A8C), onError = Color(0xFF3F0006),
    errorContainer = Color(0xFF5C1219), onErrorContainer = Color(0xFFFFDADA),
    inverseSurface = Color(0xFFE9EDF6), inverseOnSurface = VxPalette.Navy900, inversePrimary = VxPalette.BlueDeep,
)

private val LightScheme = lightColorScheme(
    primary = VxPalette.BlueDeep, onPrimary = Color.White,
    primaryContainer = Color(0xFFDCE7FF), onPrimaryContainer = Color(0xFF001A4D),
    secondary = Color(0xFF4A5671), onSecondary = Color.White,
    secondaryContainer = VxPalette.Cloud, onSecondaryContainer = Color(0xFF16203A),
    tertiary = Color(0xFF00806A), onTertiary = Color.White,
    background = VxPalette.Mist, onBackground = Color(0xFF0D1324),
    surface = VxPalette.Mist, onSurface = Color(0xFF0D1324),
    surfaceVariant = VxPalette.Cloud, onSurfaceVariant = Color(0xFF515C74),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFFAFBFE),
    surfaceContainer = Color.White, surfaceContainerHigh = Color(0xFFEEF1F7),
    surfaceContainerHighest = Color(0xFFE4E8F1),
    outline = Color(0xFFB9C1D2), outlineVariant = Color(0xFFDDE2EC),
    error = Color(0xFFC8232C), onError = Color.White,
    errorContainer = Color(0xFFFFDAD8), onErrorContainer = Color(0xFF410006),
    inverseSurface = VxPalette.Navy800, inverseOnSurface = Color(0xFFE9EDF6), inversePrimary = VxPalette.BlueBright,
)

/** True black for OLED panels; elevation is expressed with hairline borders, not lighter greys. */
private val AmoledScheme = DarkScheme.copy(
    background = Color.Black, surface = Color.Black,
    surfaceContainerLowest = Color.Black, surfaceContainerLow = Color(0xFF05070C),
    surfaceContainer = Color(0xFF0A0D15), surfaceContainerHigh = Color(0xFF10141F),
    surfaceContainerHighest = Color(0xFF171C29), surfaceVariant = Color(0xFF10141F),
    outlineVariant = Color(0xFF1A2030),
)

private val VxType = Typography().let { t ->
    Typography(
        displaySmall = t.displaySmall.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.5).sp),
        headlineLarge = t.headlineLarge.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.5).sp),
        headlineMedium = t.headlineMedium.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.4).sp),
        headlineSmall = t.headlineSmall.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.3).sp, fontSize = 26.sp),
        titleLarge = t.titleLarge.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.2).sp),
        titleMedium = t.titleMedium.copy(fontWeight = FontWeight.SemiBold),
        titleSmall = t.titleSmall.copy(fontWeight = FontWeight.SemiBold),
        bodyLarge = t.bodyLarge, bodyMedium = t.bodyMedium, bodySmall = t.bodySmall,
        labelLarge = t.labelLarge.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 0.1.sp),
        labelMedium = t.labelMedium.copy(fontWeight = FontWeight.Medium),
        labelSmall = t.labelSmall.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 0.8.sp),
    )
}

/** Overline used for section headers ("STORAGE", "RECENT"). */
val VxOverline = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.2.sp)

private val VxShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp), small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp), large = RoundedCornerShape(20.dp), extraLarge = RoundedCornerShape(28.dp)
)

/**
 * Theme modes (stored keys unchanged): "system", "light", "dark", "amoled".
 * Vault X always uses its own brand palette instead of wallpaper colours so the identity stays recognisable.
 */
@Composable
fun VaultXTheme(mode: String, liquidGlass: Boolean = true, content: @Composable () -> Unit) {
    val dark = when (mode) { "dark", "amoled" -> true; "light" -> false; else -> isSystemInDarkTheme() }
    val scheme = when { mode == "amoled" -> AmoledScheme; dark -> DarkScheme; else -> LightScheme }
    val status = if (dark) VxStatus(VxPalette.Success, VxPalette.Warning, Color(0xFFFF7A7E), VxPalette.BlueBright, Color(0x14FFFFFF))
                 else VxStatus(Color(0xFF128A5E), Color(0xFFB07800), Color(0xFFC8232C), VxPalette.BlueDeep, Color(0x140D1324))
    androidx.compose.runtime.CompositionLocalProvider(LocalVxStatus provides status, LocalLiquidGlass provides liquidGlass) {
        MaterialTheme(colorScheme = scheme, typography = VxType, shapes = VxShapes, content = content)
    }
}
