package io.github.lovislog.lexi

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Immutable
internal data class LexiGlassColors(
    val isDark: Boolean,
    // Fallback fills (API 26–30)
    val cardFillTop: Color,
    val cardFillBottom: Color,
    val chromeFillTop: Color,
    val chromeFillBottom: Color,
    val sheetFillTop: Color,
    val sheetFillBottom: Color,
    // Refined iOS 26 translucent material layers over live GPU blur/refraction
    val realCardTintTop: Color,
    val realCardTintBottom: Color,
    val realChromeTintTop: Color,
    val realChromeTintBottom: Color,
    val realSheetTintTop: Color,
    val realSheetTintBottom: Color,
    // Calm hairline card rims
    val cardRimTop: Color,
    val cardRimBottom: Color,
    // Active sliding capsule (iOS 26 dock / segmented pill)
    val lensFillTop: Color,
    val lensFillBottom: Color,
    val lensRimTop: Color,
    val lensRimBottom: Color,
    // Floating chrome specular rim & soft shadow
    val rimTopLeft: Color,
    val rimMiddle: Color,
    val rimBottomRight: Color,
    val shadowAmbient: Color,
    val shadowSpot: Color,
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

internal val LocalLexiGlass = staticCompositionLocalOf { lightGlass(Accent.BLUE) }

internal enum class GlassVariant { CARD, CHROME, SHEET }

private fun lightPalette(accent: Accent): ColorScheme = lightColorScheme(
    primary = when (accent) {
        Accent.BLUE -> Color(0xFF007AFF)
        Accent.VIOLET -> Color(0xFF6D28D9)
        Accent.MINT -> Color(0xFF0D8B80)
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
    secondary = Color(0xFF4B5B73),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE7EEF8),
    onSecondaryContainer = Color(0xFF101828),
    background = Color(0xFFF2F5FA),
    onBackground = Color(0xFF0D1522),
    surface = Color(0xFFFCFDFE),
    onSurface = Color(0xFF0D1522),
    surfaceVariant = Color(0xFFE9EFF8),
    onSurfaceVariant = Color(0xFF526177),
    surfaceContainer = Color(0xFFF0F4FA),
    surfaceContainerHigh = Color(0xFFE7EEF7),
    surfaceContainerHighest = Color(0xFFDEE7F3),
    outline = Color(0xFF72829A),
    outlineVariant = Color(0xFFD5DFEC),
    error = Color(0xFFC82828),
    onError = Color.White,
    errorContainer = Color(0xFFFDE2E2),
    onErrorContainer = Color(0xFF8C1414),
)

private fun darkPalette(accent: Accent): ColorScheme = darkColorScheme(
    primary = when (accent) {
        Accent.BLUE -> Color(0xFF58A6FF)
        Accent.VIOLET -> Color(0xFFB794FF)
        Accent.MINT -> Color(0xFF3FDCC6)
    },
    onPrimary = when (accent) {
        Accent.BLUE -> Color(0xFF041C3A)
        Accent.VIOLET -> Color(0xFF1F0947)
        Accent.MINT -> Color(0xFF03231F)
    },
    primaryContainer = when (accent) {
        Accent.BLUE -> Color(0xFF173157)
        Accent.VIOLET -> Color(0xFF2B1C54)
        Accent.MINT -> Color(0xFF0E3533)
    },
    onPrimaryContainer = when (accent) {
        Accent.BLUE -> Color(0xFFD6E9FF)
        Accent.VIOLET -> Color(0xFFECE2FF)
        Accent.MINT -> Color(0xFFC8FAF1)
    },
    secondary = Color(0xFF94A7C2),
    onSecondary = Color(0xFF0B1220),
    secondaryContainer = Color(0xFF1B2436),
    onSecondaryContainer = Color(0xFFE2EBF8),
    background = Color(0xFF090C12),
    onBackground = Color(0xFFF2F5FA),
    surface = Color(0xFF121722),
    onSurface = Color(0xFFF2F5FA),
    surfaceVariant = Color(0xFF1A2231),
    onSurfaceVariant = Color(0xFF98A7BE),
    surfaceContainer = Color(0xFF141A26),
    surfaceContainerHigh = Color(0xFF1B2333),
    surfaceContainerHighest = Color(0xFF232D41),
    outline = Color(0xFF637692),
    outlineVariant = Color(0xFF29354B),
    error = Color(0xFFFF8A8A),
    onError = Color(0xFF470808),
    errorContainer = Color(0xFF4A1920),
    onErrorContainer = Color(0xFFFFD6D6),
)

private fun lightGlass(accent: Accent): LexiGlassColors {
    val tint = when (accent) {
        Accent.BLUE -> Color(0xFF007AFF)
        Accent.VIOLET -> Color(0xFF7C3AED)
        Accent.MINT -> Color(0xFF0D9488)
    }
    return LexiGlassColors(
        isDark = false,
        cardFillTop = Color.White.copy(alpha = 0.86f),
        cardFillBottom = Color.White.copy(alpha = 0.78f),
        chromeFillTop = Color.White.copy(alpha = 0.88f),
        chromeFillBottom = Color(0xFFF7FAFF).copy(alpha = 0.80f),
        sheetFillTop = Color.White.copy(alpha = 0.96f),
        sheetFillBottom = Color(0xFFF7FAFF).copy(alpha = 0.94f),
        // Calm, airy Apple surfaces for cards; clear crystal refraction for floating chrome!
        realCardTintTop = Color.White.copy(alpha = 0.74f),
        realCardTintBottom = Color.White.copy(alpha = 0.66f),
        realChromeTintTop = Color.White.copy(alpha = 0.56f),
        realChromeTintBottom = Color(0xFFF5F8FD).copy(alpha = 0.44f),
        realSheetTintTop = Color.White.copy(alpha = 0.82f),
        realSheetTintBottom = Color(0xFFF5F8FD).copy(alpha = 0.76f),
        cardRimTop = Color.White.copy(alpha = 0.88f),
        cardRimBottom = Color(0xFF94A8C4).copy(alpha = 0.16f),
        lensFillTop = Color.White.copy(alpha = 0.82f),
        lensFillBottom = Color.White.copy(alpha = 0.64f),
        lensRimTop = Color.White.copy(alpha = 0.96f),
        lensRimBottom = Color(0xFF8AA0BE).copy(alpha = 0.22f),
        rimTopLeft = Color.White.copy(alpha = 0.94f),
        rimMiddle = Color.White.copy(alpha = 0.36f),
        rimBottomRight = tint.copy(alpha = 0.16f),
        shadowAmbient = Color(0xFF2C4263).copy(alpha = 0.08f),
        shadowSpot = Color(0xFF1F3352).copy(alpha = 0.10f),
        insetFill = Color(0xFFEDF2FA).copy(alpha = 0.72f),
        insetBorder = Color(0xFFCBD8EA).copy(alpha = 0.45f),
        pillBg = Color(0xFFE9EFF8).copy(alpha = 0.82f),
        pillInk = Color(0xFF3E4E66),
        positiveBg = Color(0xFFD9F7E9),
        positiveInk = Color(0xFF065F46),
        warningBg = Color(0xFFFFF1D0),
        warningInk = Color(0xFF8C4A08),
        dangerBg = Color(0xFFFDE2E0),
        dangerInk = Color(0xFF9F1D1D),
        sheetScrim = Color(0xFF0C182B).copy(alpha = 0.22f),
        divider = Color(0xFF7B90AE).copy(alpha = 0.18f),
    )
}

private fun darkGlass(accent: Accent): LexiGlassColors {
    val tint = when (accent) {
        Accent.BLUE -> Color(0xFF58A6FF)
        Accent.VIOLET -> Color(0xFFA78BFA)
        Accent.MINT -> Color(0xFF2DD4BF)
    }
    return LexiGlassColors(
        isDark = true,
        cardFillTop = Color(0xFF1A2130).copy(alpha = 0.84f),
        cardFillBottom = Color(0xFF141A26).copy(alpha = 0.78f),
        chromeFillTop = Color(0xFF1E2636).copy(alpha = 0.86f),
        chromeFillBottom = Color(0xFF151C29).copy(alpha = 0.78f),
        sheetFillTop = Color(0xFF161D2B).copy(alpha = 0.96f),
        sheetFillBottom = Color(0xFF111722).copy(alpha = 0.94f),
        // Quiet obsidian glass cards + crystal-clear dark smoked floating chrome!
        realCardTintTop = Color(0xFF1A2232).copy(alpha = 0.66f),
        realCardTintBottom = Color(0xFF131926).copy(alpha = 0.58f),
        realChromeTintTop = Color(0xFF1E2738).copy(alpha = 0.52f),
        realChromeTintBottom = Color(0xFF131926).copy(alpha = 0.40f),
        realSheetTintTop = Color(0xFF182030).copy(alpha = 0.84f),
        realSheetTintBottom = Color(0xFF111724).copy(alpha = 0.78f),
        cardRimTop = Color.White.copy(alpha = 0.13f),
        cardRimBottom = Color.White.copy(alpha = 0.04f),
        lensFillTop = Color.White.copy(alpha = 0.15f),
        lensFillBottom = Color.White.copy(alpha = 0.08f),
        lensRimTop = Color.White.copy(alpha = 0.28f),
        lensRimBottom = Color.White.copy(alpha = 0.08f),
        rimTopLeft = Color.White.copy(alpha = 0.24f),
        rimMiddle = Color.White.copy(alpha = 0.08f),
        rimBottomRight = tint.copy(alpha = 0.18f),
        shadowAmbient = Color.Black.copy(alpha = 0.36f),
        shadowSpot = Color.Black.copy(alpha = 0.44f),
        insetFill = Color(0xFF1E2738).copy(alpha = 0.62f),
        insetBorder = Color.White.copy(alpha = 0.09f),
        pillBg = Color(0xFF202A3C).copy(alpha = 0.78f),
        pillInk = Color(0xFFC8D6EA),
        positiveBg = Color(0xFF103A2D),
        positiveInk = Color(0xFF6EE7B7),
        warningBg = Color(0xFF3E2A0F),
        warningInk = Color(0xFFFCD34D),
        dangerBg = Color(0xFF471A21),
        dangerInk = Color(0xFFFCA5A5),
        sheetScrim = Color.Black.copy(alpha = 0.46f),
        divider = Color.White.copy(alpha = 0.09f),
    )
}

@Composable
internal fun Appearance.isDarkActive(): Boolean = when (themeMode) {
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
    ThemeMode.LIGHT -> false
    ThemeMode.DARK -> true
}

private fun TextStyle.lexi() = copy(fontFamily = FontFamily.SansSerif, fontFeatureSettings = "tnum")
private val LexiTypography = Typography().let { t ->
    Typography(
        displayLarge = t.displayLarge.lexi(), displayMedium = t.displayMedium.lexi(), displaySmall = t.displaySmall.lexi(),
        headlineLarge = t.headlineLarge.lexi(), headlineMedium = t.headlineMedium.lexi(), headlineSmall = t.headlineSmall.lexi(),
        titleLarge = t.titleLarge.lexi(), titleMedium = t.titleMedium.lexi(), titleSmall = t.titleSmall.lexi(),
        bodyLarge = t.bodyLarge.lexi(), bodyMedium = t.bodyMedium.lexi(), bodySmall = t.bodySmall.lexi(),
        labelLarge = t.labelLarge.lexi(), labelMedium = t.labelMedium.lexi(), labelSmall = t.labelSmall.lexi(),
    )
}

@Composable
internal fun LexiTheme(appearance: Appearance, content: @Composable () -> Unit) {
    val dark = appearance.isDarkActive()
    val colors = remember(appearance.accent, dark) {
        if (dark) darkPalette(appearance.accent) else lightPalette(appearance.accent)
    }
    val glass = remember(appearance.accent, dark) {
        if (dark) darkGlass(appearance.accent) else lightGlass(appearance.accent)
    }
    CompositionLocalProvider(LocalAppearance provides appearance, LocalLexiGlass provides glass) {
        MaterialTheme(colorScheme = colors, typography = LexiTypography, content = content)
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
    radius: Int = 22,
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
internal fun LiquidGlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(22.dp),
    cornerRadius: Dp = 22.dp,
    variant: GlassVariant = GlassVariant.CARD,
    useSceneBackdrop: Boolean = variant != GlassVariant.CARD,
    elevation: Dp = when (variant) {
        GlassVariant.CARD -> 4.dp
        GlassVariant.CHROME -> 12.dp
        GlassVariant.SHEET -> 18.dp
    },
    content: @Composable BoxScope.() -> Unit,
) {
    LiquidGlassBackdrop(
        modifier = modifier,
        shape = shape,
        cornerRadius = cornerRadius,
        variant = variant,
        useSceneBackdrop = useSceneBackdrop,
        elevation = elevation,
        content = content,
    )
}

@Composable
internal fun CrossMark(color: Color, modifier: Modifier = Modifier.size(16.dp)) {
    Canvas(modifier) {
        val pad = size.minDimension * 0.24f
        val stroke = 1.8.dp.toPx()
        drawLine(color, Offset(pad, pad), Offset(size.width - pad, size.height - pad), stroke, StrokeCap.Round)
        drawLine(color, Offset(size.width - pad, pad), Offset(pad, size.height - pad), stroke, StrokeCap.Round)
    }
}

@Composable
internal fun CheckMark(color: Color, modifier: Modifier = Modifier.size(16.dp)) {
    Canvas(modifier) {
        val stroke = 1.8.dp.toPx()
        val p1 = Offset(size.width * 0.18f, size.height * 0.54f)
        val p2 = Offset(size.width * 0.42f, size.height * 0.76f)
        val p3 = Offset(size.width * 0.84f, size.height * 0.26f)
        drawLine(color, p1, p2, stroke, StrokeCap.Round)
        drawLine(color, p2, p3, stroke, StrokeCap.Round)
    }
}
