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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Density
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import com.bocchi.player.data.settings.AppTheme
import com.bocchi.player.data.settings.LookCorners
import com.bocchi.player.data.settings.LookLabels
import com.bocchi.player.data.settings.LookTypeScale
import com.bocchi.player.data.settings.AppTextScale
import com.bocchi.player.data.settings.ArtShape
import com.bocchi.player.data.settings.ProgressStyle
import com.bocchi.player.ui.theme.LocalCardRadius
import com.bocchi.player.ui.theme.LocalHeadingScale
import com.bocchi.player.ui.theme.LocalHeadingWeight
import com.bocchi.player.ui.theme.LocalSectionLabelCaps
import com.bocchi.player.ui.theme.LocalBarCorner
import com.bocchi.player.ui.theme.BarPill
import com.bocchi.player.ui.theme.LocalArtShape
import com.bocchi.player.ui.theme.LocalTabLabels
import com.bocchi.player.ui.theme.LocalThickProgress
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
 * The identity palette. Midnight Ink is the page, not black: a lifted base lets
 * a card sit on it as a surface rather than as a hole. Coral is the one action
 * colour, violet and cyan are the playground accents, and the solar yellow is
 * kept for highlights. The old indigo and charcoal are still here, unchanged,
 * as the Classic theme: see [fixedPalette].
 */
val IdentityInk = Color(0xFF171522)
val IdentitySurface = Color(0xFF201D2E)
val IdentityCard = Color(0xFF241F33)
val IdentityLine = Color(0xFF2C2840)
val IdentityLineSoft = Color(0xFF221E30)
val IdentityCoral = Color(0xFFFF5B76)
val IdentityCoralDeep = Color(0xFFC42F4A)
val IdentityViolet = Color(0xFFA78BFA)
val IdentityCyan = Color(0xFF45D6C5)
val IdentitySolar = Color(0xFFF6C76B)
val IdentityCloud = Color(0xFFF3F0F7)
val IdentityMuted = Color(0xFF9A93B0)

private val DarkColors = darkColorScheme(
    primary = IdentityCoral,
    onPrimary = Color(0xFF1A1017),
    primaryContainer = Color(0xFF4A1F2E),
    onPrimaryContainer = Color(0xFFFFD9DF),
    secondary = IdentityViolet,
    onSecondary = Color(0xFF17102B),
    tertiary = IdentityCyan,
    onTertiary = Color(0xFF06201D),
    background = IdentityInk,
    onBackground = IdentityCloud,
    surface = IdentitySurface,
    onSurface = IdentityCloud,
    surfaceVariant = IdentityCard,
    onSurfaceVariant = IdentityMuted,
    outline = IdentityLine,
    outlineVariant = IdentityLineSoft,
)

private val LightColors = lightColorScheme(
    primary = IdentityCoralDeep,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFFDDE3),
    onPrimaryContainer = Color(0xFF3A0A15),
    secondary = Color(0xFF6B4FD0),
    onSecondary = Color.White,
    tertiary = Color(0xFF10736A),
    onTertiary = Color.White,
    background = Color(0xFFF7F5FA),
    onBackground = Color(0xFF171522),
    surface = Color.White,
    onSurface = Color(0xFF171522),
    surfaceVariant = Color(0xFFEFEBF5),
    onSurfaceVariant = Color(0xFF5A5468),
    outline = Color(0xFFDCD6E6),
    outlineVariant = Color(0xFFEAE6F2),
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
    ColorTheme.BOCCHI, ColorTheme.CLASSIC, ColorTheme.AMOLED, ColorTheme.SPOTIFY, ColorTheme.APPLE,
    ColorTheme.YTMUSIC, ColorTheme.VINYL, ColorTheme.IPOD -> null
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

/** A look-alike theme's colours, written out; `ci/theme_contrast.py` holds the same table and checks it. */
internal class Palette(
    val primary: Color, val onPrimary: Color, val pc: Color, val opc: Color,
    val bg: Color, val surface: Color, val sv: Color, val onS: Color, val onSV: Color,
    val outline: Color, val outlineV: Color,
    // Only the themes that predate the identity palette pin a secondary; the
    // rest take the base scheme's, which is the identity's violet.
    val secondary: Color? = null, val onSecondary: Color? = null,
)

@Suppress("LongLine")
private fun fixedPalette(theme: ColorTheme, dark: Boolean): Palette? = when (theme) {
    // Classic Bocchi: the indigo and charcoal the app shipped with before the
    // identity change, kept whole so the old look stays one tap away.
    ColorTheme.CLASSIC -> if (dark) Palette(primary= Color(0xFF7B6CFF), onPrimary= Color(0xFF0B0A1F), pc= Color(0xFF241F52), opc= Color(0xFFD9D3FF), bg= Color(0xFF0E1015), surface= Color(0xFF161922), sv= Color(0xFF1E222C), onS= Color(0xFFF2F3F7), onSV= Color(0xFF9AA1B2), outline= Color(0xFF313746), outlineV= Color(0xFF232833), secondary= Color(0xFFE8A33D), onSecondary= Color(0xFF221503)) else Palette(primary= Color(0xFF4B3FD0), onPrimary= Color(0xFFFFFFFF), pc= Color(0xFFE4E1FF), opc= Color(0xFF160F4D), bg= Color(0xFFF7F7FB), surface= Color(0xFFFFFFFF), sv= Color(0xFFEFEFF6), onS= Color(0xFF12141A), onSV= Color(0xFF5B6070), outline= Color(0xFFDCDEE8), outlineV= Color(0xFFE9EAF1), secondary= Color(0xFFB4690E), onSecondary= Color(0xFFFFFFFF))
    ColorTheme.SPOTIFY -> if (dark) Palette(primary= Color(0xFF1ED760), onPrimary= Color(0xFF04140A), pc= Color(0xFF124D28), opc= Color(0xFFBDF7CF), bg= Color(0xFF121212), surface= Color(0xFF181818), sv= Color(0xFF252525), onS= Color(0xFFFFFFFF), onSV= Color(0xFFB3B3B3), outline= Color(0xFF3E3E3E), outlineV= Color(0xFF2A2A2A)) else Palette(primary= Color(0xFF12803B), onPrimary= Color(0xFFFFFFFF), pc= Color(0xFFD3F5DF), opc= Color(0xFF06361A), bg= Color(0xFFFFFFFF), surface= Color(0xFFFFFFFF), sv= Color(0xFFF1F1F1), onS= Color(0xFF121212), onSV= Color(0xFF595959), outline= Color(0xFFD6D6D6), outlineV= Color(0xFFE8E8E8))
    ColorTheme.APPLE -> if (dark) Palette(primary= Color(0xFFFF5C70), onPrimary= Color(0xFF2B0007), pc= Color(0xFF5E0F1C), opc= Color(0xFFFFD9DE), bg= Color(0xFF000000), surface= Color(0xFF1C1C1E), sv= Color(0xFF2C2C2E), onS= Color(0xFFFFFFFF), onSV= Color(0xFFA1A1A6), outline= Color(0xFF3A3A3C), outlineV= Color(0xFF2C2C2E)) else Palette(primary= Color(0xFFD1213B), onPrimary= Color(0xFFFFFFFF), pc= Color(0xFFFFE0E4), opc= Color(0xFF5C0612), bg= Color(0xFFFFFFFF), surface= Color(0xFFFFFFFF), sv= Color(0xFFF2F2F7), onS= Color(0xFF1C1C1E), onSV= Color(0xFF636366), outline= Color(0xFFD1D1D6), outlineV= Color(0xFFE5E5EA))
    ColorTheme.YTMUSIC -> if (dark) Palette(primary= Color(0xFFFF4D4D), onPrimary= Color(0xFF2A0505), pc= Color(0xFF5A1414), opc= Color(0xFFFFDAD6), bg= Color(0xFF030303), surface= Color(0xFF0F0F0F), sv= Color(0xFF212121), onS= Color(0xFFFFFFFF), onSV= Color(0xFFAAAAAA), outline= Color(0xFF3D3D3D), outlineV= Color(0xFF282828)) else Palette(primary= Color(0xFFCC0000), onPrimary= Color(0xFFFFFFFF), pc= Color(0xFFFFDAD6), opc= Color(0xFF410002), bg= Color(0xFFFFFFFF), surface= Color(0xFFFFFFFF), sv= Color(0xFFF2F2F2), onS= Color(0xFF0F0F0F), onSV= Color(0xFF606060), outline= Color(0xFFD3D3D3), outlineV= Color(0xFFE5E5E5))
    ColorTheme.VINYL -> if (dark) Palette(primary= Color(0xFFE3A857), onPrimary= Color(0xFF1A1008), pc= Color(0xFF4D3418), opc= Color(0xFFF6E0BC), bg= Color(0xFF16100B), surface= Color(0xFF1F1710), sv= Color(0xFF2D2217), onS= Color(0xFFF4E8D4), onSV= Color(0xFFB9A07F), outline= Color(0xFF4A3A2A), outlineV= Color(0xFF342818)) else Palette(primary= Color(0xFF8A4A10), onPrimary= Color(0xFFFFFFFF), pc= Color(0xFFF3DDB8), opc= Color(0xFF2E1A06), bg= Color(0xFFF4EBD9), surface= Color(0xFFFAF4E7), sv= Color(0xFFEADDC3), onS= Color(0xFF2A1C10), onSV= Color(0xFF665139), outline= Color(0xFFCDB997), outlineV= Color(0xFFE0D3B7))
    ColorTheme.IPOD -> if (dark) Palette(primary= Color(0xFF6AA2FF), onPrimary= Color(0xFF061B3F), pc= Color(0xFF1D3E78), opc= Color(0xFFD6E4FF), bg= Color(0xFF17191D), surface= Color(0xFF1F2227), sv= Color(0xFF2C3037), onS= Color(0xFFF1F3F6), onSV= Color(0xFFA6ACB8), outline= Color(0xFF454B56), outlineV= Color(0xFF30353D)) else Palette(primary= Color(0xFF2B66CF), onPrimary= Color(0xFFFFFFFF), pc= Color(0xFFD8E5FB), opc= Color(0xFF0A2455), bg= Color(0xFFFFFFFF), surface= Color(0xFFF7F7F8), sv= Color(0xFFE4E6EA), onS= Color(0xFF111317), onSV= Color(0xFF555B66), outline= Color(0xFFBFC4CC), outlineV= Color(0xFFD9DCE1))
    else -> null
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
    fixedPalette(theme, dark)?.let { p ->
        return base.copy(
            primary = p.primary, onPrimary = p.onPrimary,
            secondary = p.secondary ?: base.secondary,
            onSecondary = p.onSecondary ?: base.onSecondary,
            primaryContainer = p.pc, onPrimaryContainer = p.opc,
            background = p.bg, onBackground = p.onS,
            surface = p.surface, onSurface = p.onS,
            surfaceVariant = p.sv, onSurfaceVariant = p.onSV,
            outline = p.outline, outlineVariant = p.outlineV,
        )
    }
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

/** The iPod look: small, nearly square corners everywhere, the way its list rows and buttons read. */
val IpodShapes = Shapes(
    extraSmall = RoundedCornerShape(2.dp),
    small = RoundedCornerShape(4.dp),
    medium = RoundedCornerShape(6.dp),
    large = RoundedCornerShape(8.dp),
    extraLarge = RoundedCornerShape(10.dp),
)

@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
@Composable
fun BocchiTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    font: AppFont = AppFont.DEFAULT,
    colorTheme: ColorTheme = ColorTheme.BOCCHI,
    customHue: Float = 265f,
    appTheme: AppTheme = AppTheme.CLASSIC,
    lookCorners: LookCorners = LookCorners.THEME,
    lookLabels: LookLabels = LookLabels.THEME,
    lookTypeScale: LookTypeScale = LookTypeScale.THEME,
    textScale: AppTextScale = AppTextScale.DEFAULT,
    highContrast: Boolean = false,
    artShape: ArtShape = ArtShape.ROUNDED,
    progressStyle: ProgressStyle = ProgressStyle.THIN,
    tabLabels: Boolean = true,
    content: @Composable () -> Unit,
) {
    val look = remember(appTheme) { lookFor(appTheme) }
    // A look that pins its own light or dark wins over the phone's setting:
    // Paper is a page and Poster is printed, whatever the system says.
    val dark = look.dark ?: darkTheme
    val scheme = remember(dark, colorTheme, customHue, appTheme, highContrast) {
        // Every text colour is checked against the surface it actually sits on
        // before anything is drawn — see withReadableInk. The look has already
        // laid its own surfaces over the palette by this point, so this is the
        // one place that can see both halves of the combination.
        val themed = lookScheme(colorSchemeFor(colorTheme, dark, customHue), look).withReadableInk()
        // High contrast lifts the muted greys to the scheme's own text colour
        // and strengthens the lines between surfaces. Nothing moves, only how
        // strongly it is drawn.
        if (highContrast) {
            themed.copy(
                onSurfaceVariant = themed.onSurface,
                outline = themed.onSurface.copy(alpha = 0.55f),
                outlineVariant = themed.onSurface.copy(alpha = 0.35f),
            )
        } else {
            themed
        }
    }
    // The look decides these three; a setting on top of it can override any of
    // them without changing anything else the look does, which is why they are
    // resolved here rather than inside the look.
    val cardRadius = remember(look, lookCorners) {
        when (lookCorners) {
            LookCorners.THEME -> look.cardRadius
            LookCorners.SMALL -> 6.dp
            LookCorners.MEDIUM -> 12.dp
            LookCorners.LARGE -> 22.dp
        }
    }
    val barCorner = remember(lookCorners) {
        when (lookCorners) {
            LookCorners.THEME -> BarPill
            LookCorners.SMALL -> 14.dp
            LookCorners.MEDIUM -> 22.dp
            LookCorners.LARGE -> 32.dp
        }
    }
    val labelCaps = remember(look, lookLabels) {
        when (lookLabels) {
            LookLabels.THEME -> look.sectionLabelCaps
            LookLabels.CAPS -> true
            LookLabels.NORMAL -> false
        }
    }
    val headingScale = remember(look, lookTypeScale) {
        look.headingScale * when (lookTypeScale) {
            LookTypeScale.THEME -> 1f
            LookTypeScale.SMALLER -> 0.88f
            LookTypeScale.LARGER -> 1.14f
        }
    }
    // One text scale over the whole app: the density keeps its pixel ratio and
    // only the font scale moves, so nothing but text changes size.
    val density = LocalDensity.current
    val scaledDensity = remember(density, textScale) {
        Density(density.density, density.fontScale * textScale.scale)
    }
    val covers = remember(artShape, cardRadius) {
        when (artShape) {
            ArtShape.SQUARE -> RectangleShape
            ArtShape.ROUNDED -> RoundedCornerShape(cardRadius)
            ArtShape.CIRCLE -> CircleShape
        }
    }
    CompositionLocalProvider(
        LocalDensity provides scaledDensity,
        LocalArtShape provides covers,
        LocalTabLabels provides tabLabels,
        LocalThickProgress provides (progressStyle == ProgressStyle.THICK),
        LocalCardRadius provides cardRadius,
        LocalBarCorner provides barCorner,
        LocalSectionLabelCaps provides labelCaps,
        LocalHeadingScale provides headingScale,
        LocalHeadingWeight provides look.headingWeight,
    ) {
        MaterialTheme(
            colorScheme = scheme,
            shapes = if (colorTheme == ColorTheme.IPOD) IpodShapes else look.shapes,
            // One typography for every locale: Cairo for Arabic and Latin alike,
            // same sizes, weights and line heights. No branch on language.
            typography = when (font) {
                AppFont.DEFAULT -> ArabicTypography
                AppFont.LEGACY -> LegacyTypography
            },
            content = content,
        )
    }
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

