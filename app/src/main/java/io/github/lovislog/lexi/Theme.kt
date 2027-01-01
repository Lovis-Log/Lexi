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
    val pearlFill: Color,
    val hairline: Color,
)

internal val LocalLexiGlass = staticCompositionLocalOf { LightGlass }

internal enum class GlassVariant { CARD, CHROME, SHEET }

// Light tokens aligned with Apple DESIGN.md:
// Action Blue #0066cc, Parchment #f5f5f7, Pure White #ffffff, Ink #1d1d1f, Hairline #e0e0e0.
private fun lightPalette(accent: Accent): ColorScheme = lightColorScheme(
    primary = when (accent) {
        Accent.BLUE -> Color(0xFF0066CC)
        Accent.VIOLET -> Color(0xFF6D28D9)
        Accent.MINT -> Color(0xFF006F64)
    },
    onPrimary = Color.White,
    primaryContainer = when (accent) {
        Accent.BLUE -> Color(0xFFE3F0FF)
        Accent.VIOLET -> Color(0xFFEFE6FF)
        Accent.MINT -> Color(0xFFD5F5EE)
    },
    onPrimaryContainer = when (accent) {
        Accent.BLUE -> Color(0xFF004999)
        Accent.VIOLET -> Color(0xFF42188A)
        Accent.MINT -> Color(0xFF064E47)
    },
    secondary = Color(0xFF333333),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFEAEAEF),
    onSecondaryContainer = Color(0xFF1D1D1F),
    background = Color(0xFFF5F5F7),
    onBackground = Color(0xFF1D1D1F),
    surface = Color.White,
    surfaceTint = Color.Transparent,
    surfaceContainerLow = Color(0xFFFAFAFC),
    surfaceContainerLowest = Color.White,
    onSurface = Color(0xFF1D1D1F),
    surfaceVariant = Color(0xFFECECF0),
    onSurfaceVariant = Color(0xFF63636B),
    surfaceContainer = Color(0xFFF2F2F6),
    surfaceContainerHigh = Color(0xFFEAEAEF),
    surfaceContainerHighest = Color(0xFFE0E0E6),
    outline = Color(0xFF7A7A7A),
    outlineVariant = Color(0xFFE0E0E0),
    error = Color(0xFFD32F2F),
    onError = Color.White,
    errorContainer = Color(0xFFFDE6E6),
    onErrorContainer = Color(0xFF8C1414),
)

// Dark tokens aligned with Apple DESIGN.md:
// Sky Link Blue #2997ff, Pure/Deep Black void, Tile surfaces #252527 / #272729 / #2a2a2c, Body #ffffff / #cccccc.
private fun darkPalette(accent: Accent): ColorScheme = darkColorScheme(
    primary = when (accent) {
        Accent.BLUE -> Color(0xFF2997FF)
        Accent.VIOLET -> Color(0xFFC3A5FF)
        Accent.MINT -> Color(0xFF5EE0C8)
    },
    onPrimary = when (accent) {
        Accent.BLUE -> Color(0xFF001C3A)
        Accent.VIOLET -> Color(0xFF1F0947)
        Accent.MINT -> Color(0xFF03231F)
    },
    primaryContainer = when (accent) {
        Accent.BLUE -> Color(0xFF143559)
        Accent.VIOLET -> Color(0xFF352654)
        Accent.MINT -> Color(0xFF103D37)
    },
    onPrimaryContainer = when (accent) {
        Accent.BLUE -> Color(0xFFD4EAFF)
        Accent.VIOLET -> Color(0xFFECE2FF)
        Accent.MINT -> Color(0xFFC8FAF1)
    },
    secondary = Color(0xFFCCCCCC),
    onSecondary = Color(0xFF141416),
    secondaryContainer = Color(0xFF2A2A2C),
    onSecondaryContainer = Color(0xFFFFFFFF),
    background = Color(0xFF0B0B0D),
    onBackground = Color(0xFFFFFFFF),
    surface = Color(0xFF1D1D1F),
    surfaceTint = Color.Transparent,
    surfaceContainerLow = Color(0xFF161618),
    surfaceContainerLowest = Color(0xFF000000),
    onSurface = Color(0xFFFFFFFF),
    surfaceVariant = Color(0xFF272729),
    onSurfaceVariant = Color(0xFFBBBBBF),
    surfaceContainer = Color(0xFF252527),
    surfaceContainerHigh = Color(0xFF2A2A2C),
    surfaceContainerHighest = Color(0xFF343438),
    outline = Color(0xFF8A8A92),
    outlineVariant = Color(0xFF3A3A3E),
    error = Color(0xFFFF6B6B),
    onError = Color(0xFF470808),
    errorContainer = Color(0xFF481B21),
    onErrorContainer = Color(0xFFFFD8D8),
)

// Refined Apple iOS 26–grade optical glass tokens: clear live backdrop refraction,
// hairline specular rim (zero chunky white fog), airy studio shadow.
private val LightGlass = LexiGlassColors(
    isDark = false,
    cardFillTop = Color(0xF2FFFFFF),
    chrome = Color(0x8AFFFFFF),
    sheet = Color(0xE8F5F5F7),
    rimTopLeft = Color(0xDBFFFFFF),
    rimMiddle = Color(0x161D1D1F),
    rimBottomRight = Color(0xADFFFFFF),
    shadow = Color(0x20000000),
    selection = Color(0xF0FFFFFF),
    insetFill = Color(0x0B1D1D1F),
    insetBorder = Color(0x121D1D1F),
    pillBg = Color(0x0E1D1D1F),
    pillInk = Color(0xFF333333),
    positiveBg = Color(0xFFDCF5E7),
    positiveInk = Color(0xFF0D633E),
    warningBg = Color(0xFFFFF1D6),
    warningInk = Color(0xFF8A4707),
    dangerBg = Color(0xFFFFE6E6),
    dangerInk = Color(0xFFA82024),
    sheetScrim = Color(0x45000000),
    divider = Color(0x1A1D1D1F),
    pearlFill = Color(0xFFFAFAFC),
    hairline = Color(0xFFE0E0E0),
)

private val DarkGlass = LexiGlassColors(
    isDark = true,
    cardFillTop = Color(0xEA1C1C1F),
    chrome = Color(0x78252528),
    sheet = Color(0xE61F1F23),
    rimTopLeft = Color(0x3DFFFFFF),
    rimMiddle = Color(0x0EFFFFFF),
    rimBottomRight = Color(0x24FFFFFF),
    shadow = Color(0x66000000),
    selection = Color(0x7408080B),
    insetFill = Color(0x14FFFFFF),
    insetBorder = Color(0x15FFFFFF),
    pillBg = Color(0x18FFFFFF),
    pillInk = Color(0xFFDDDDDF),
    positiveBg = Color(0xFF143B29),
    positiveInk = Color(0xFF72E6AC),
    warningBg = Color(0xFF402D16),
    warningInk = Color(0xFFFFCF7A),
    dangerBg = Color(0xFF481C22),
    dangerInk = Color(0xFFFF9B9B),
    sheetScrim = Color(0x88000000),
    divider = Color(0x1FFFFFFF),
    pearlFill = Color(0xFF2A2A2C),
    hairline = Color(0xFF38383C),
)

@Composable
internal fun Appearance.isDarkActive(): Boolean = when (themeMode) {
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
    ThemeMode.LIGHT -> false
    ThemeMode.DARK -> true
}

// Apple typography discipline: tight negative tracking on >=17sp text, 17sp / 1.47 body,
// weight ladder 300 / 400 / 600 / 700 (avoiding ambiguous 500).
private fun TextStyle.lexi() = copy(fontFamily = FontFamily.SansSerif, fontFeatureSettings = "tnum")
private val LexiTypography = Typography().let { t ->
    Typography(
        displayLarge = t.displayLarge.lexi().copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.5).sp),
        displayMedium = t.displayMedium.lexi().copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.35).sp),
        displaySmall = t.displaySmall.lexi().copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.3).sp),
        headlineLarge = t.headlineLarge.lexi().copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.35).sp),
        headlineMedium = t.headlineMedium.lexi().copy(
            fontSize = 32.sp, lineHeight = 38.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.42).sp,
        ),
        headlineSmall = t.headlineSmall.lexi().copy(
            fontSize = 24.sp, lineHeight = 30.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.32).sp,
        ),
        titleLarge = t.titleLarge.lexi().copy(
            fontSize = 21.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.22).sp,
        ),
        titleMedium = t.titleMedium.lexi().copy(
            fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.32).sp,
        ),
        titleSmall = t.titleSmall.lexi().copy(
            fontSize = 15.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.2).sp,
        ),
        bodyLarge = t.bodyLarge.lexi().copy(
            fontSize = 17.sp, lineHeight = 25.sp, fontWeight = FontWeight.Normal, letterSpacing = (-0.32).sp,
        ),
        bodyMedium = t.bodyMedium.lexi().copy(
            fontSize = 15.sp, lineHeight = 22.sp, fontWeight = FontWeight.Normal, letterSpacing = (-0.18).sp,
        ),
        bodySmall = t.bodySmall.lexi().copy(
            fontSize = 13.sp, lineHeight = 19.sp, fontWeight = FontWeight.Normal, letterSpacing = (-0.1).sp,
        ),
        labelLarge = t.labelLarge.lexi().copy(
            fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.18).sp,
        ),
        labelMedium = t.labelMedium.lexi().copy(
            fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Normal, letterSpacing = (-0.08).sp,
        ),
        labelSmall = t.labelSmall.lexi().copy(
            fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Normal, letterSpacing = 0.sp,
        ),
    )
}

// Consistent Apple radius ladder: sm=8dp, md=11dp, lg=18dp, sheet/card=24dp, overlay=28dp.
private val LexiShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(11.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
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

@Composable
internal fun TrashMark(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier.size(20.dp)) {
        val u = size.width / 24f
        val stroke = androidx.compose.ui.graphics.drawscope.Stroke(
            width = 1.8f * u,
            cap = StrokeCap.Round,
            join = androidx.compose.ui.graphics.StrokeJoin.Round,
        )
        // Top bar / lid
        drawLine(color, Offset(4f, 6.5f) * u, Offset(20f, 6.5f) * u, stroke.width, StrokeCap.Round)
        // Lid handle
        val handle = androidx.compose.ui.graphics.Path().apply {
            moveTo(9f * u, 6.5f * u)
            lineTo(9.6f * u, 4.2f * u)
            quadraticTo(10f * u, 3.2f * u, 11f * u, 3.2f * u)
            lineTo(13f * u, 3.2f * u)
            quadraticTo(14f * u, 3.2f * u, 14.4f * u, 4.2f * u)
            lineTo(15f * u, 6.5f * u)
        }
        drawPath(handle, color, style = stroke)
        // Tapered rounded bin body
        val body = androidx.compose.ui.graphics.Path().apply {
            moveTo(6.2f * u, 6.5f * u)
            lineTo(7.4f * u, 19.2f * u)
            quadraticTo(7.6f * u, 21f * u, 9.4f * u, 21f * u)
            lineTo(14.6f * u, 21f * u)
            quadraticTo(16.4f * u, 21f * u, 16.6f * u, 19.2f * u)
            lineTo(17.8f * u, 6.5f * u)
        }
        drawPath(body, color, style = stroke)
        // Subtle inner ribs
        drawLine(color, Offset(10.2f, 10.6f) * u, Offset(10.5f, 17.2f) * u, 1.55f * u, StrokeCap.Round)
        drawLine(color, Offset(13.8f, 10.6f) * u, Offset(13.5f, 17.2f) * u, 1.55f * u, StrokeCap.Round)
    }
}
