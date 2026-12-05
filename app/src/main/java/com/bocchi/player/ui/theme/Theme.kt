package com.bocchi.player.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.remember
import com.bocchi.player.data.settings.ColorTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.sp
import com.bocchi.player.R
import com.bocchi.player.data.settings.AppFont

// Apple Music's signature red. No longer the primary accent, but kept for the
// spots (Replay's rank badge) that want that specific red regardless of theme.
val AccentRed = Color(0xFF5B5BD6)

/*
 * Bocchi's own palette. Charcoal, not black: black is Bocchi's, and a lifted
 * base lets a card sit on the page as a surface rather than as a hole. Indigo
 * is the accent, a warm amber the one secondary, and every grey between them
 * leans blue so the two belong to the same room.
 */
val BocchiCharcoal = Color(0xFF0E1015)
val BocchiCharcoalRaised = Color(0xFF161922)
val BocchiCharcoalCard = Color(0xFF1E222C)
val BocchiIndigo = Color(0xFF7B6CFF)
val BocchiIndigoDeep = Color(0xFF4B3FD0)
val BocchiAmber = Color(0xFFE8A33D)
val BocchiMuted = Color(0xFF9AA1B2)

private val DarkColors = darkColorScheme(
    primary = BocchiIndigo,
    onPrimary = Color(0xFF0B0A1F),
    primaryContainer = Color(0xFF241F52),
    onPrimaryContainer = Color(0xFFD9D3FF),
    secondary = BocchiAmber,
    onSecondary = Color(0xFF221503),
    background = BocchiCharcoal,
    onBackground = Color(0xFFF2F3F7),
    surface = BocchiCharcoalRaised,
    onSurface = Color(0xFFF2F3F7),
    surfaceVariant = BocchiCharcoalCard,
    onSurfaceVariant = BocchiMuted,
    outline = Color(0xFF313746),
    outlineVariant = Color(0xFF232833),
)

private val LightColors = lightColorScheme(
    primary = BocchiIndigoDeep,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE4E1FF),
    onPrimaryContainer = Color(0xFF160F4D),
    secondary = Color(0xFFB4690E),
    onSecondary = Color.White,
    background = Color(0xFFF7F7FB),
    onBackground = Color(0xFF12141A),
    surface = Color.White,
    onSurface = Color(0xFF12141A),
    surfaceVariant = Color(0xFFEFEFF6),
    onSurfaceVariant = Color(0xFF5B6070),
    outline = Color(0xFFDCDEE8),
    outlineVariant = Color(0xFFE9EAF1),
)

/**
 * SF Pro Display, the face Apple Music itself is set in, drawn one weight
 * lighter than it is asked for.
 *
 * Measured against Apple Music's own screens, every weight here came out a
 * cut heavier than the same text there: its titles are Semibold where these
 * asked for Bold, its metadata Medium where these asked for Semibold. The
 * shift is made once, in the family, so it reaches the type scale and every
 * weight set in place alike and keeps the steps between them: Heavy draws
 * Bold, Bold draws Semibold, Semibold draws Medium, Medium draws Regular.
 * Regular stays Regular — no lighter cut is bundled, and Apple's body text is
 * Regular too. A FontWeight in this app therefore names the step it sits at in
 * the scale, not the cut it draws.
 *
 * Compose synthesises nothing, so a weight outside these falls back to the
 * nearest one listed.
 */
val SFProDisplay = FontFamily(
    Font(R.font.inter_regular, FontWeight.W400),
    Font(R.font.inter_regular, FontWeight.W500),
    Font(R.font.inter_medium, FontWeight.W600),
    Font(R.font.inter_semibold, FontWeight.W700),
    Font(R.font.inter_bold, FontWeight.W800),
)

/*
 * Letter spacing measured off Apple Music's own screens: the spacing the
 * bundled Display cut needs, at the weight it draws, to set a line to the
 * width Apple sets it. Apple sets text under 20pt in SF Pro Text, which is
 * spaced looser than Display, so the small sizes open up — about +0.25 to
 * +0.4 at 12 to 14 — and the spacing closes as the size grows, to just under
 * nothing for semibold titles at 18 to 24. The large titles had nothing to
 * measure against and follow the same trend.
 */
private val BocchiTypography = Typography(
    displayLarge = TextStyle(fontWeight = FontWeight.W800, fontSize = 32.sp, lineHeight = 36.sp, letterSpacing = 0.sp),
    headlineLarge = TextStyle(fontWeight = FontWeight.W800, fontSize = 27.sp, lineHeight = 32.sp, letterSpacing = 0.sp),
    headlineMedium = TextStyle(fontWeight = FontWeight.W700, fontSize = 21.sp, lineHeight = 26.sp, letterSpacing = 0.sp),
    titleLarge = TextStyle(fontWeight = FontWeight.W700, fontSize = 19.sp, lineHeight = 24.sp, letterSpacing = 0.sp),
    titleMedium = TextStyle(fontWeight = FontWeight.W600, fontSize = 16.sp, lineHeight = 21.sp, letterSpacing = 0.sp),
    bodyLarge = TextStyle(fontWeight = FontWeight.W400, fontSize = 15.sp, lineHeight = 21.sp, letterSpacing = 0.1.sp),
    bodyMedium = TextStyle(fontWeight = FontWeight.W400, fontSize = 13.sp, lineHeight = 18.sp, letterSpacing = 0.2.sp),
    labelMedium = TextStyle(fontWeight = FontWeight.W600, fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = 0.3.sp),
    labelSmall = TextStyle(fontWeight = FontWeight.W600, fontSize = 11.sp, lineHeight = 14.sp, letterSpacing = 0.4.sp),
).withFamily(SFProDisplay)

/**
 * SF Pro Display as the app first shipped it, before [SFProDisplay] moved every
 * weight a cut lighter: each weight draws its own cut, Heavy included. Kept for
 * [AppFont.LEGACY].
 */
val SFProDisplayLegacy = FontFamily(
    Font(R.font.inter_regular, FontWeight.W400),
    Font(R.font.inter_medium, FontWeight.W500),
    Font(R.font.inter_semibold, FontWeight.W600),
    Font(R.font.inter_bold, FontWeight.W700),
    Font(R.font.inter_heavy, FontWeight.W800),
)

// Heavy, tight typography — the original scale [AppFont.LEGACY] restores.
private val LegacyTypography = Typography(
    displayLarge = TextStyle(fontWeight = FontWeight.W800, fontSize = 34.sp, letterSpacing = 0.sp),
    headlineLarge = TextStyle(fontWeight = FontWeight.W800, fontSize = 30.sp, letterSpacing = 0.sp),
    headlineMedium = TextStyle(fontWeight = FontWeight.W700, fontSize = 22.sp, letterSpacing = 0.sp),
    titleLarge = TextStyle(fontWeight = FontWeight.W700, fontSize = 20.sp, letterSpacing = 0.sp),
    titleMedium = TextStyle(fontWeight = FontWeight.W600, fontSize = 16.sp, letterSpacing = 0.sp),
    bodyLarge = TextStyle(fontWeight = FontWeight.W400, fontSize = 16.sp),
    bodyMedium = TextStyle(fontWeight = FontWeight.W400, fontSize = 14.sp),
    labelMedium = TextStyle(fontWeight = FontWeight.W600, fontSize = 12.sp),
    labelSmall = TextStyle(fontWeight = FontWeight.W600, fontSize = 11.sp),
).withFamily(SFProDisplayLegacy)

@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
private val ArabicTypography: Typography by lazy { BocchiTypography.withFamily(CairoFamily) }

/** Applies [family] to every style in the scale, so nothing is left on Roboto. */
private fun Typography.withFamily(family: FontFamily) = Typography(
    displayLarge = displayLarge.copy(fontFamily = family),
    displayMedium = displayMedium.copy(fontFamily = family),
    displaySmall = displaySmall.copy(fontFamily = family),
    headlineLarge = headlineLarge.copy(fontFamily = family),
    headlineMedium = headlineMedium.copy(fontFamily = family),
    headlineSmall = headlineSmall.copy(fontFamily = family),
    titleLarge = titleLarge.copy(fontFamily = family),
    titleMedium = titleMedium.copy(fontFamily = family),
    titleSmall = titleSmall.copy(fontFamily = family),
    bodyLarge = bodyLarge.copy(fontFamily = family),
    bodyMedium = bodyMedium.copy(fontFamily = family),
    bodySmall = bodySmall.copy(fontFamily = family),
    labelLarge = labelLarge.copy(fontFamily = family),
    labelMedium = labelMedium.copy(fontFamily = family),
    labelSmall = labelSmall.copy(fontFamily = family),
)

/** Cairo (SIL OFL), full font (Arabic and Latin), used for all text on the same scale as the Latin family. */
@androidx.compose.ui.text.ExperimentalTextApi
private val CairoFamily = FontFamily(
    listOf(400, 500, 600, 700, 800).map { w ->
        Font(R.font.cairo, FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w)))
    },
)

/**
 * Bocchi's shape language: rounded, but never the pill Bocchi rounds to.
 *
 * Cards are 20dp, sheets and dialogs 28dp, chips and buttons 14dp — three
 * steps far enough apart to read as a system rather than as one radius used
 * everywhere.
 */
val BocchiShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

/** Hue in degrees for each named colour theme; Bocchi and AMOLED keep the indigo palette. */
internal fun ColorTheme.hue(custom: Float): Float? = when (this) {
    ColorTheme.BOCCHI, ColorTheme.AMOLED -> null
    ColorTheme.OCEAN -> 192f
    ColorTheme.FOREST -> 140f
    ColorTheme.ROSE -> 338f
    ColorTheme.SUNSET -> 24f
    ColorTheme.CUSTOM -> custom
}

/** A light-mode accent for [h], darkened step by step until white text on it has contrast 4.8 or better. */
private fun lightAccent(h: Float): Color {
    var v = 0.55f
    while (v > 0.2f) {
        val c = hsv(h, 0.85f, v)
        if (1.05f / (c.luminance() + 0.05f) >= 4.8f) return c
        v -= 0.01f
    }
    return hsv(h, 0.85f, 0.2f)
}

private fun hsv(h: Float, s: Float, v: Float) = Color.hsv(((h % 360f) + 360f) % 360f, s, v)

/**
 * The scheme for one colour theme. Every colour is derived from one hue with
 * fixed saturation and value, so each theme has the same contrast as the
 * indigo one: text on the accent and on the surfaces is checked in
 * `ci/theme_contrast.py`, which mirrors these numbers.
 */
internal fun colorSchemeFor(theme: ColorTheme, dark: Boolean, customHue: Float): ColorScheme {
    val base = if (dark) DarkColors else LightColors
    if (dark && theme == ColorTheme.AMOLED) {
        return base.copy(
            background = Color.Black,
            surface = Color(0xFF0A0A0C),
            surfaceVariant = Color(0xFF16171C),
            outline = Color(0xFF2A2D38),
            outlineVariant = Color(0xFF1B1D25),
        )
    }
    val h = theme.hue(customHue) ?: return base
    // A custom accent keeps the neutral charcoal; the named colours tint it too.
    val tinted = theme != ColorTheme.CUSTOM
    return if (dark) {
        base.copy(
            primary = hsv(h, 0.55f, 1.0f),
            onPrimary = hsv(h, 0.6f, 0.10f),
            primaryContainer = hsv(h, 0.6f, 0.32f),
            onPrimaryContainer = hsv(h, 0.15f, 1.0f),
            background = if (tinted) hsv(h, 0.30f, 0.07f) else base.background,
            surface = if (tinted) hsv(h, 0.28f, 0.10f) else base.surface,
            surfaceVariant = if (tinted) hsv(h, 0.24f, 0.15f) else base.surfaceVariant,
            outline = if (tinted) hsv(h, 0.22f, 0.25f) else base.outline,
            outlineVariant = if (tinted) hsv(h, 0.22f, 0.17f) else base.outlineVariant,
        )
    } else {
        base.copy(
            primary = lightAccent(h),
            onPrimary = Color.White,
            primaryContainer = hsv(h, 0.14f, 1.0f),
            onPrimaryContainer = hsv(h, 0.90f, 0.22f),
            background = if (tinted) hsv(h, 0.03f, 0.98f) else base.background,
            surfaceVariant = if (tinted) hsv(h, 0.05f, 0.95f) else base.surfaceVariant,
            outlineVariant = if (tinted) hsv(h, 0.07f, 0.92f) else base.outlineVariant,
        )
    }
}

@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
@Composable
fun BocchiTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    font: AppFont = AppFont.DEFAULT,
    colorTheme: ColorTheme = ColorTheme.BOCCHI,
    customHue: Float = 265f,
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = remember(darkTheme, colorTheme, customHue) { colorSchemeFor(colorTheme, darkTheme, customHue) },
        shapes = BocchiShapes,
        // One typography for every locale: Cairo for Arabic and Latin alike,
        // same sizes, weights and line heights. No branch on language.
        typography = when (font) {
            AppFont.DEFAULT -> ArabicTypography
            AppFont.LEGACY -> LegacyTypography
        },
        content = content,
    )
}

/**
 * Draws the status and navigation bar glyphs dark or light.
 *
 * `enableEdgeToEdge()` decides this from the *system* dark-mode setting, which
 * is the wrong input the moment the in-app theme disagrees with it: Light theme
 * on a phone in dark mode left white icons on a white bar, invisible. The bars
 * have to follow the content the app is actually painting. The player supplies
 * its own stable light-icon value and paints contrast behind it; every other
 * surface follows the theme. Hence a parameter rather than reading it here.
 */
@Composable
fun SystemBarIcons(dark: Boolean) {
    val view = LocalView.current
    if (view.isInEditMode) return
    val window = findWindow(view) ?: return
    SideEffect {
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = dark
            isAppearanceLightNavigationBars = dark
        }
    }
}

