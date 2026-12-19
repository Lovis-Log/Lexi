package io.github.lovislog.lexi

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Immutable
internal data class LexiGlassColors(
    val isDark: Boolean,
    val cardFillTop: Color,
    val chrome: Color,
    val sheet: Color,
    val rimTopLeft: Color,
    val rimMiddle: Color,
    val rimBottomRight: Color,
    val shadow: Color,
    val selection: Color,
    val insetFill: Color,
    val insetBorder: Color,
    val pillBg: Color,
    val pillInk: Color,
    val positiveBg: Color,
    val positiveInk: Color,
    val warningBg: Color,
    val warningInk: Color,
    val dangerBg: Color,
    val dangerInk: Color,
    val sheetScrim: Color,
    val divider: Color,
)

internal val LocalLexiGlass = staticCompositionLocalOf { LightGlass }

internal enum class GlassVariant { CARD, CHROME, SHEET }

private fun lightPalette(accent: Accent): ColorScheme = lightColorScheme(
    primary = when (accent) {
        Accent.BLUE -> Color(0xFF0066CC)
        Accent.VIOLET -> Color(0xFF6D28D9)
        Accent.MINT -> Color(0xFF006F64)
    },
    onPrimary = Color.White,
    primaryContainer = when (accent) {
        Accent.BLUE -> Color(0xFFDCEBFF)
        Accent.VIOLET -> Color(0xFFEBE2FF)
        Accent.MINT -> Color(0xFFCFF4EC)
    },
    onPrimaryContainer = when (accent) {
        Accent.BLUE -> Color(0xFF0A3A7A)
        Accent.VIOLET -> Color(0xFF42188A)
        Accent.MINT -> Color(0xFF064E47)
    },
    secondary = Color(0xFF505159),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE8E8ED),
    onSecondaryContainer = Color(0xFF1D1D1F),
    background = Color(0xFFF5F5F7),
    onBackground = Color(0xFF1D1D1F),
    surface = Color.White,
    surfaceTint = Color.Transparent,
    surfaceContainerLow = Color(0xFFF7F7FA),
    surfaceContainerLowest = Color.White,
    onSurface = Color(0xFF1D1D1F),
    surfaceVariant = Color(0xFFEBEBF0),
    onSurfaceVariant = Color(0xFF575860),
    surfaceContainer = Color(0xFFF1F1F5),
    surfaceContainerHigh = Color(0xFFE9E9EE),
    surfaceContainerHighest = Color(0xFFE2E2E8),
    outline = Color(0xFF787881),
    outlineVariant = Color(0xFFDADAE0),
    error = Color(0xFFC82828),
    onError = Color.White,
    errorContainer = Color(0xFFFDE2E2),
    onErrorContainer = Color(0xFF8C1414),
)

private fun darkPalette(accent: Accent): ColorScheme = darkColorScheme(
    primary = when (accent) {
        Accent.BLUE -> Color(0xFF69B3FF)
        Accent.VIOLET -> Color(0xFFC3A5FF)
        Accent.MINT -> Color(0xFF62DBC5)
    },
    onPrimary = when (accent) {
        Accent.BLUE -> Color(0xFF041C3A)
        Accent.VIOLET -> Color(0xFF1F0947)
        Accent.MINT -> Color(0xFF03231F)
    },
    primaryContainer = when (accent) {
        Accent.BLUE -> Color(0xFF193A5C)
        Accent.VIOLET -> Color(0xFF372956)
        Accent.MINT -> Color(0xFF113F39)
    },
    onPrimaryContainer = when (accent) {
        Accent.BLUE -> Color(0xFFD6E9FF)
        Accent.VIOLET -> Color(0xFFECE2FF)
        Accent.MINT -> Color(0xFFC8FAF1)
    },
    secondary = Color(0xFFB6B6C0),
    onSecondary = Color(0xFF151518),
    secondaryContainer = Color(0xFF303035),
    onSecondaryContainer = Color(0xFFF4F4F7),
    background = Color(0xFF0D0D10),
    onBackground = Color(0xFFF5F5F7),
    surface = Color(0xFF1D1D21),
    surfaceTint = Color.Transparent,
    surfaceContainerLow = Color(0xFF19191C),
    surfaceContainerLowest = Color(0xFF101012),
    onSurface = Color(0xFFF5F5F7),
    surfaceVariant = Color(0xFF2C2C31),
    onSurfaceVariant = Color(0xFFB6B6BF),
    surfaceContainer = Color(0xFF242428),
    surfaceContainerHigh = Color(0xFF2B2B30),
    surfaceContainerHighest = Color(0xFF38383D),
    outline = Color(0xFF8C8C95),
    outlineVariant = Color(0xFF404046),
    error = Color(0xFFFF8A8A),
    onError = Color(0xFF470808),
    errorContainer = Color(0xFF4A1920),
    onErrorContainer = Color(0xFFFFD6D6),
)

// The material stays neutral when the accent changes. The backdrop supplies the colour.
private val LightGlass = LexiGlassColors(
    isDark = false,
    cardFillTop = Color(0xEFFFFFFF),
    chrome = Color(0xAAFFFFFF),
    sheet = Color(0xEDF7F7FA),
    rimTopLeft = Color.White,
    rimMiddle = Color(0x26606470),
    rimBottomRight = Color(0xD9FFFFFF),
    shadow = Color(0x80353644),
    selection = Color(0x18656575),
    insetFill = Color(0x0F343444),
    insetBorder = Color(0x10343444),
    pillBg = Color(0x10646472),
    pillInk = Color(0xFF45454D),
    positiveBg = Color(0xFFDBF4E6),
    positiveInk = Color(0xFF0E6540),
    warningBg = Color(0xFFFFF0D4),
    warningInk = Color(0xFF874607),
    dangerBg = Color(0xFFFFE5E5),
    dangerInk = Color(0xFFA42225),
    sheetScrim = Color(0x40101014),
    divider = Color(0x243C3C43),
)

private val DarkGlass = LexiGlassColors(
    isDark = true,
    cardFillTop = Color(0xE5202024),
    chrome = Color(0xAA323237),
    sheet = Color(0xE6222226),
    rimTopLeft = Color(0x6BFFFFFF),
    rimMiddle = Color(0x0DFFFFFF),
    rimBottomRight = Color(0x45FFFFFF),
    shadow = Color(0xCE000000),
    selection = Color(0x1EFFFFFF),
    insetFill = Color(0x10FFFFFF),
    insetBorder = Color(0x0DFFFFFF),
    pillBg = Color(0x16FFFFFF),
    pillInk = Color(0xFFD6D6DD),
    positiveBg = Color(0xFF153C2B),
    positiveInk = Color(0xFF78E4AE),
    warningBg = Color(0xFF412F18),
    warningInk = Color(0xFFFFCE79),
    dangerBg = Color(0xFF481E24),
    dangerInk = Color(0xFFFF9F9F),
    sheetScrim = Color(0x80000000),
    divider = Color(0x20FFFFFF),
)

@Composable
internal fun Appearance.isDarkActive(): Boolean = when (themeMode) {
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
    ThemeMode.LIGHT -> false
    ThemeMode.DARK -> true
}

private fun TextStyle.lexi() = copy(fontFamily = FontFamily.SansSerif, fontFeatureSettings = "tnum", letterSpacing = 0.sp)
private val LexiTypography = Typography().let { t ->
    Typography(
        displayLarge = t.displayLarge.lexi(), displayMedium = t.displayMedium.lexi(), displaySmall = t.displaySmall.lexi(),
        headlineLarge = t.headlineLarge.lexi(), headlineMedium = t.headlineMedium.lexi().copy(fontSize = 32.sp, lineHeight = 40.sp, letterSpacing = (-0.5).sp), headlineSmall = t.headlineSmall.lexi(),
        titleLarge = t.titleLarge.lexi(), titleMedium = t.titleMedium.lexi().copy(fontSize = 17.sp),
        titleSmall = t.titleSmall.lexi().copy(fontSize = 15.sp, lineHeight = 21.sp, fontWeight = FontWeight.Medium),
        bodyLarge = t.bodyLarge.lexi().copy(fontSize = 17.sp, lineHeight = 25.sp), bodyMedium = t.bodyMedium.lexi(), bodySmall = t.bodySmall.lexi().copy(fontSize = 13.sp, lineHeight = 18.sp),
        labelLarge = t.labelLarge.lexi(), labelMedium = t.labelMedium.lexi(), labelSmall = t.labelSmall.lexi(),
    )
}

private val LexiShapes = Shapes(
    extraSmall = RoundedCornerShape(12.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
internal fun LexiTheme(appearance: Appearance, content: @Composable () -> Unit) {
    val dark = appearance.isDarkActive()
    val colors = remember(appearance.accent, dark) {
        if (dark) darkPalette(appearance.accent) else lightPalette(appearance.accent)
    }
    val glass = if (dark) DarkGlass else LightGlass
    CompositionLocalProvider(LocalAppearance provides appearance, LocalLexiGlass provides glass) {
        MaterialTheme(colorScheme = colors, typography = LexiTypography, shapes = LexiShapes, content = content)
    }
}

@Composable
internal fun LookupReading(content: @Composable () -> Unit) {
    val base = MaterialTheme.typography
    val scale = LocalAppearance.current.readingSize.scale
    val typography = remember(base, scale) {
        fun TextStyle.scaled() = copy(
            fontSize = fontSize * scale,
            lineHeight = lineHeight * scale,
        )
        base.copy(
            headlineSmall = base.headlineSmall.scaled(),
            titleMedium = base.titleMedium.copy(fontSize = 18.sp, lineHeight = 24.sp).scaled(),
            titleSmall = base.titleSmall.scaled(),
            bodyLarge = base.bodyLarge.scaled(),
            bodyMedium = base.bodyMedium.scaled(),
            bodySmall = base.bodySmall.scaled(),
            labelLarge = base.labelLarge.scaled(),
            labelMedium = base.labelMedium.scaled(),
        )
    }
    MaterialTheme(typography = typography, content = content)
}

@Composable
internal fun FrostedCard(
    modifier: Modifier = Modifier,
    radius: Int = 18,
    variant: GlassVariant = GlassVariant.CARD,
    useSceneBackdrop: Boolean = false,
    content: @Composable BoxScope.() -> Unit,
) {
    LiquidGlassBackdrop(
        modifier = modifier,
        shape = RoundedCornerShape(radius.dp),
        cornerRadius = radius.dp,
        variant = variant,
        useSceneBackdrop = useSceneBackdrop,
        content = content,
    )
}

@Composable
internal fun CrossMark(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier.size(16.dp)) {
        val pad = size.minDimension * 0.24f
        val stroke = 1.8.dp.toPx()
        drawLine(color, Offset(pad, pad), Offset(size.width - pad, size.height - pad), stroke, StrokeCap.Round)
        drawLine(color, Offset(size.width - pad, pad), Offset(pad, size.height - pad), stroke, StrokeCap.Round)
    }
}

@Composable
internal fun CheckMark(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier.size(16.dp)) {
        val stroke = 1.8.dp.toPx()
        val p1 = Offset(size.width * 0.18f, size.height * 0.54f)
        val p2 = Offset(size.width * 0.42f, size.height * 0.76f)
        val p3 = Offset(size.width * 0.84f, size.height * 0.26f)
        drawLine(color, p1, p2, stroke, StrokeCap.Round)
        drawLine(color, p2, p3, stroke, StrokeCap.Round)
    }
}
