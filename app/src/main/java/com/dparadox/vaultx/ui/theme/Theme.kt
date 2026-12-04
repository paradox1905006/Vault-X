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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/* ───────────── Vault X Design Tokens (Liquid Glass / M3) ───────────── */

object VxColor {
    val Primary = Color(0xFF1F5EFF)
    val PrimaryDark = Color(0xFF3171FF)
    val PrimaryGlow = Color(0xFF5B8CFF)
    val PrimaryGlowDark = Color(0xFF6CA2FF)
    val PrimaryDeep = Color(0xFF1447D6)
    val Violet = Color(0xFF7A5CFF)
    val HeroMid = Color(0xFF4148F5)
    val Sky = Color(0xFF2BBDF5)

    val Ink = Color(0xFF0A0C12)
    val Ink2 = Color(0xFF565E70)
    val Ink3 = Color(0xFF8A92A3)
    val Ink2Dark = Color(0xFFA6AEC0)
    val Ink3Dark = Color(0xFF6B7385)

    val BgGlassOff = Color(0xFFF5F7FB)
    val Surface2 = Color(0xFFF3F5FA)
    val SurfaceDark = Color(0xFF0B0D14)
    val Surface2Dark = Color(0xFF14171F)
    val Surface2Amoled = Color(0xFF06070B)

    val Success = Color(0xFF19C37D)
    val Warning = Color(0xFFF5A524)
    val Danger = Color(0xFFFF4D4F)

    // Category badge gradient stops (lightStop to base)
    val CatImages = Color(0xFFFF8FB6) to Color(0xFFFF4F8B)
    val CatVideos = Color(0xFFC39BFF) to Color(0xFF9B5CFF)
    val CatAudio = Color(0xFFFFC078) to Color(0xFFFF8A1F)
    val CatDocs = Color(0xFF7CCBFF) to Color(0xFF1FA2FF)
    val CatApks = Color(0xFF7BE3A8) to Color(0xFF1FC16B)
    val CatArchives = Color(0xFFFFD866) to Color(0xFFF5B301)
    val CatDownloads = Color(0xFF6FE3D4) to Color(0xFF12B8A6)
    val CatFolders = Color(0xFF5B8CFF) to Color(0xFF1F5EFF)
}

/** Legacy palette aliases kept for full compatibility across all screens. */
object VxPalette {
    val Blue = VxColor.Primary
    val BlueBright = VxColor.PrimaryDark
    val BlueDeep = VxColor.PrimaryDeep
    val Ink = VxColor.Ink
    val Navy900 = Color(0xFF000000)
    val Navy800 = VxColor.SurfaceDark
    val Navy700 = VxColor.Surface2Dark
    val Navy600 = Color(0xFF1E2433)
    val Mist = VxColor.BgGlassOff
    val Cloud = VxColor.Surface2
    val Slate = VxColor.Ink3
    val Success = VxColor.Success
    val Warning = VxColor.Warning
    val Danger = VxColor.Danger
}

object VxRadius {
    val Button = 16.dp
    val Tile = 20.dp
    val Card = 24.dp
    val Hero = 28.dp
    val Sheet = 32.dp
}

/** Spacing scale (4-pt grid). */
object VxSpace {
    val xxs = 2.dp
    val xs = 4.dp
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 20.dp
    val xxl = 24.dp
    val xxxl = 32.dp
    val screen = 16.dp
    val touch = 48.dp
}

@Immutable
data class VxStatus(
    val success: Color,
    val warning: Color,
    val danger: Color,
    val info: Color,
    val divider: Color
)

val LocalVxStatus = staticCompositionLocalOf {
    VxStatus(VxColor.Success, VxColor.Warning, VxColor.Danger, VxColor.Primary, VxColor.Ink.copy(alpha = 0.08f))
}

@Immutable
data class VxGlass(
    val blur: Dp,
    val bg: Color,
    val bgStrong: Color,
    val border: Color,
    val highlight: Color,
    val blobAlpha: Float
)

val GlassLight = VxGlass(
    blur = 22.dp,
    bg = Color.White.copy(alpha = 0.68f),
    bgStrong = Color.White.copy(alpha = 0.84f),
    border = VxColor.Ink.copy(alpha = 0.07f),
    highlight = Color.White.copy(alpha = 0.90f),
    blobAlpha = 0.34f
)

val GlassDark = VxGlass(
    blur = 22.dp,
    bg = Color.White.copy(alpha = 0.075f),
    bgStrong = Color(0xFF0C0F18).copy(alpha = 0.82f),
    border = Color.White.copy(alpha = 0.10f),
    highlight = Color.White.copy(alpha = 0.14f),
    blobAlpha = 0.26f
)

val GlassAmoled = VxGlass(
    blur = 22.dp,
    bg = Color.White.copy(alpha = 0.035f),
    bgStrong = Color.Black.copy(alpha = 0.88f),
    border = Color.White.copy(alpha = 0.12f),
    highlight = Color.White.copy(alpha = 0.08f),
    blobAlpha = 0.16f
)

val LocalVxGlass = staticCompositionLocalOf { GlassLight }

private val LightScheme = lightColorScheme(
    primary = VxColor.Primary,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDCE7FF),
    onPrimaryContainer = VxColor.PrimaryDeep,
    secondary = VxColor.Ink2,
    onSecondary = Color.White,
    secondaryContainer = VxColor.Surface2,
    onSecondaryContainer = VxColor.Ink,
    tertiary = VxColor.Violet,
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFECE7FF),
    onTertiaryContainer = Color(0xFF2B1B7A),
    background = Color.White,
    onBackground = VxColor.Ink,
    surface = Color.White,
    onSurface = VxColor.Ink,
    surfaceVariant = VxColor.Surface2,
    onSurfaceVariant = VxColor.Ink2,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFFAFBFE),
    surfaceContainer = Color.White,
    surfaceContainerHigh = VxColor.Surface2,
    surfaceContainerHighest = Color(0xFFE7ECF5),
    outline = VxColor.Ink3,
    outlineVariant = VxColor.Ink.copy(alpha = 0.08f),
    error = VxColor.Danger,
    onError = Color.White,
    errorContainer = Color(0xFFFFE5E6),
    onErrorContainer = Color(0xFF6B0A0D),
    inverseSurface = VxColor.Ink,
    inverseOnSurface = Color.White,
    inversePrimary = VxColor.PrimaryGlow,
)

private val DarkScheme = darkColorScheme(
    primary = VxColor.PrimaryDark,
    onPrimary = Color.White,
    primaryContainer = Color(0xFF132C66),
    onPrimaryContainer = Color(0xFFD9E5FF),
    secondary = VxColor.Ink2Dark,
    onSecondary = Color.Black,
    secondaryContainer = VxColor.Surface2Dark,
    onSecondaryContainer = Color.White,
    tertiary = VxColor.Violet,
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFF281D59),
    onTertiaryContainer = Color(0xFFE5DEFF),
    background = Color.Black,
    onBackground = Color.White,
    surface = Color.Black,
    onSurface = Color.White,
    surfaceVariant = VxColor.Surface2Dark,
    onSurfaceVariant = VxColor.Ink2Dark,
    surfaceContainerLowest = Color.Black,
    surfaceContainerLow = Color(0xFF07090F),
    surfaceContainer = VxColor.SurfaceDark,
    surfaceContainerHigh = VxColor.Surface2Dark,
    surfaceContainerHighest = Color(0xFF1D2230),
    outline = VxColor.Ink3Dark,
    outlineVariant = Color.White.copy(alpha = 0.09f),
    error = VxColor.Danger,
    onError = Color.White,
    errorContainer = Color(0xFF4F1316),
    onErrorContainer = Color(0xFFFFDADA),
    inverseSurface = Color.White,
    inverseOnSurface = VxColor.Ink,
    inversePrimary = VxColor.PrimaryGlowDark,
)

private val AmoledScheme = DarkScheme.copy(
    background = Color.Black,
    surface = Color.Black,
    surfaceContainerLowest = Color.Black,
    surfaceContainerLow = Color.Black,
    surfaceContainer = Color.Black,
    surfaceContainerHigh = VxColor.Surface2Amoled,
    surfaceContainerHighest = Color(0xFF10131C),
    surfaceVariant = VxColor.Surface2Amoled,
    outlineVariant = Color.White.copy(alpha = 0.11f),
)

private val VxType = Typography(
    displaySmall = TextStyle(fontSize = 44.sp, lineHeight = 48.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-1.3).sp),
    headlineLarge = TextStyle(fontSize = 32.sp, lineHeight = 38.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.7).sp),
    headlineMedium = TextStyle(fontSize = 28.sp, lineHeight = 34.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.56).sp),
    headlineSmall = TextStyle(fontSize = 24.sp, lineHeight = 30.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.4).sp),
    titleLarge = TextStyle(fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.33).sp),
    titleMedium = TextStyle(fontSize = 17.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.17).sp),
    titleSmall = TextStyle(fontSize = 15.sp, lineHeight = 22.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.sp),
    bodyLarge = TextStyle(fontSize = 15.sp, lineHeight = 22.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.sp),
    bodySmall = TextStyle(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.sp),
    labelLarge = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.sp),
    labelMedium = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.sp),
    labelSmall = TextStyle(fontSize = 11.sp, lineHeight = 16.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.1.sp),
)

val VxOverline = TextStyle(fontSize = 11.sp, lineHeight = 16.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.1.sp)

val VxShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun VaultXTheme(mode: String, liquidGlass: Boolean = false, content: @Composable () -> Unit) {
    val dark = when (mode) {
        "dark", "amoled" -> true
        "light" -> false
        else -> isSystemInDarkTheme()
    }
    val baseScheme = when {
        mode == "amoled" -> AmoledScheme
        dark -> DarkScheme
        else -> LightScheme
    }
    val scheme = if (!liquidGlass && !dark) baseScheme.copy(background = VxColor.BgGlassOff, surface = VxColor.BgGlassOff) else baseScheme
    val glass = when {
        mode == "amoled" -> GlassAmoled
        dark -> GlassDark
        else -> GlassLight
    }
    val status = if (dark) {
        VxStatus(VxColor.Success, VxColor.Warning, VxColor.Danger, VxColor.PrimaryDark, Color.White.copy(alpha = 0.09f))
    } else {
        VxStatus(VxColor.Success, VxColor.Warning, VxColor.Danger, VxColor.Primary, VxColor.Ink.copy(alpha = 0.08f))
    }

    androidx.compose.runtime.CompositionLocalProvider(
        LocalVxStatus provides status,
        LocalLiquidGlass provides liquidGlass,
        LocalVxGlass provides glass
    ) {
        MaterialTheme(colorScheme = scheme, typography = VxType, shapes = VxShapes, content = content)
    }
}
