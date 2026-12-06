package com.bocchi.player.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Shapes
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.bocchi.player.data.settings.AppTheme
import com.bocchi.player.ui.theme.LocalCardRadius
import com.bocchi.player.ui.theme.LocalHeadingScale
import com.bocchi.player.ui.theme.LocalHeadingWeight
import com.bocchi.player.ui.theme.LocalSectionLabelCaps

/*
 * The look, as opposed to the palette: a colour theme says which colours, and a
 * look says how they are used — the surface they are laid on, how round
 * everything is, and how a section heading is set. Two separate choices, so any
 * colour theme can sit on any look.
 */

/** Everything a look decides, with null meaning "whatever the colour theme said". */
class ThemeLook(
    val theme: AppTheme,
    /** Forces light or dark; null follows the phone and the app's own mode setting. */
    val dark: Boolean? = null,
    val background: Color? = null,
    val surface: Color? = null,
    val surfaceVariant: Color? = null,
    val onBackground: Color? = null,
    /**
     * Text on a card. Separate from [onBackground] because Poster puts a black
     * card on a paper page: the page's text is black and the card's is not.
     */
    val onSurface: Color? = null,
    val onSurfaceVariant: Color? = null,
    val outline: Color? = null,
    val cardRadius: Dp = 12.dp,
    /** Section labels in spaced capitals rather than sentence case. */
    val sectionLabelCaps: Boolean = true,
    /** Multiplies the section heading size. */
    val headingScale: Float = 1f,
    val headingWeight: FontWeight = FontWeight.SemiBold,
    val shapes: Shapes = BocchiShapes,
)

private val PaperShapes = Shapes(
    extraSmall = RoundedCornerShape(3.dp),
    small = RoundedCornerShape(6.dp),
    medium = RoundedCornerShape(8.dp),
    large = RoundedCornerShape(10.dp),
    extraLarge = RoundedCornerShape(14.dp),
)

private val GlassShapes = Shapes(
    extraSmall = RoundedCornerShape(14.dp),
    small = RoundedCornerShape(18.dp),
    medium = RoundedCornerShape(24.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(40.dp),
)

private val PosterShapes = Shapes(
    extraSmall = RoundedCornerShape(1.dp),
    small = RoundedCornerShape(2.dp),
    medium = RoundedCornerShape(3.dp),
    large = RoundedCornerShape(4.dp),
    extraLarge = RoundedCornerShape(6.dp),
)

fun lookFor(theme: AppTheme): ThemeLook = when (theme) {
    // Classic: exactly what the colour theme asks for, and nothing more.
    AppTheme.CLASSIC -> ThemeLook(AppTheme.CLASSIC)

    // Paper: a warm page, hairline edges, tighter corners, heavier headings and
    // sentence-case labels. Nothing on it glows, so nothing here is dark.
    AppTheme.PAPER -> ThemeLook(
        theme = AppTheme.PAPER,
        dark = false,
        background = Color(0xFFF4EEE3),
        surface = Color(0xFFFFFCF6),
        surfaceVariant = Color(0xFFF0E8DA),
        onBackground = Color(0xFF1E1B16),
        onSurfaceVariant = Color(0xFF7A7166),
        outline = Color(0xFFD6CCBC),
        cardRadius = 6.dp,
        sectionLabelCaps = false,
        headingScale = 0.94f,
        headingWeight = FontWeight.W700,
        shapes = PaperShapes,
    )

    // Deep Glass: a cool, near-black room with everything rounder and the
    // headings a size up.
    AppTheme.GLASS -> ThemeLook(
        theme = AppTheme.GLASS,
        dark = true,
        background = Color(0xFF0B0E13),
        surface = Color(0xFF1E2630),
        surfaceVariant = Color(0xFF1A222B),
        onBackground = Color(0xFFEEF4F6),
        onSurfaceVariant = Color(0xFF8B9AA6),
        outline = Color(0xFF303C48),
        cardRadius = 22.dp,
        sectionLabelCaps = true,
        headingScale = 1.06f,
        headingWeight = FontWeight.W800,
        shapes = GlassShapes,
    )

    // Poster: hard corners, black hairlines, one loud accent, big tight headings.
    //
    // The cards are a warm light grey rather than black. Black cards on a paper
    // page left every muted line outside a card — the section labels and the
    // subtitles — too faint to read on the page, because one scheme cannot be
    // dark for the page and light for the card at the same time. The poster
    // character is in the corners, the rules and the type, and it survives.
    AppTheme.POSTER -> ThemeLook(
        theme = AppTheme.POSTER,
        dark = false,
        background = Color(0xFFF2F2EF),
        surface = Color(0xFFE9E6DF),
        surfaceVariant = Color(0xFFE9E6DF),
        onBackground = Color(0xFF111111),
        onSurface = Color(0xFF111111),
        onSurfaceVariant = Color(0xFF5F5F5A),
        outline = Color(0xFF111111),
        cardRadius = 2.dp,
        sectionLabelCaps = true,
        headingScale = 1.08f,
        headingWeight = FontWeight.W800,
        shapes = PosterShapes,
    )
}

/** The colour theme's scheme with the look's surfaces laid over it. */
fun lookScheme(base: ColorScheme, look: ThemeLook): ColorScheme {
    if (look.background == null) return base
    return base.copy(
        background = look.background,
        surface = look.surface ?: base.surface,
        surfaceVariant = look.surfaceVariant ?: base.surfaceVariant,
        onBackground = look.onBackground ?: base.onBackground,
        onSurface = look.onSurface ?: look.onBackground ?: base.onSurface,
        onSurfaceVariant = look.onSurfaceVariant ?: base.onSurfaceVariant,
        outline = look.outline ?: base.outline,
    )
}

/*
 * Readability, derived from the surface rather than trusted from the palette.
 *
 * A colour theme names one set of text colours for one background. A look can
 * swap the background and the cards underneath those colours without touching
 * them, and the two choices are independent: any colour theme can sit on any
 * look. So a pair that reads perfectly in one combination can be white on cream
 * in another — which is how a Settings page can lose its own labels.
 *
 * These three functions close that hole at the one place every scheme passes
 * through. A colour that already reads is left exactly as the palette wrote it;
 * only a colour that does not read is replaced, by one derived from the surface
 * it is actually drawn on.
 */

/** Perceived lightness, 0 for black and 1 for white, as WCAG defines it. */
private fun Color.lightness(): Float {
    fun c(u: Float): Float =
        if (u <= 0.03928f) u / 12.92f else Math.pow(((u + 0.055) / 1.055).toDouble(), 2.4).toFloat()
    return 0.2126f * c(red) + 0.7152f * c(green) + 0.0722f * c(blue)
}

private fun contrastOf(a: Color, b: Color): Float {
    val la = a.lightness()
    val lb = b.lightness()
    val hi = if (la > lb) la else lb
    val lo = if (la > lb) lb else la
    return (hi + 0.05f) / (lo + 0.05f)
}

/** The ink a surface asks for: near-black on a light one, near-white on a dark one. */
private fun inkFor(surface: Color): Color =
    if (surface.lightness() > 0.42f) Color(0xFF111111) else Color(0xFFF6F6F3)

/** [inkFor] pulled a quarter of the way back toward the surface, for muted text. */
private fun mutedInkFor(surface: Color): Color {
    val ink = inkFor(surface)
    return Color(
        red = ink.red * 0.75f + surface.red * 0.25f,
        green = ink.green * 0.75f + surface.green * 0.25f,
        blue = ink.blue * 0.75f + surface.blue * 0.25f,
        alpha = 1f,
    )
}

private fun blend(a: Color, b: Color, t: Float): Color = Color(
    red = a.red * (1f - t) + b.red * t,
    green = a.green * (1f - t) + b.green * t,
    blue = a.blue * (1f - t) + b.blue * t,
    alpha = a.alpha,
)

/**
 * [preferred] when it reads on every one of [surfaces]; otherwise an ink taken
 * from the surface it reads worst on. [min] decides which ink: the text colour
 * for body copy, the softer one for a muted line.
 */
private fun readableInk(preferred: Color, min: Float, surfaces: List<Color>): Color {
    if (surfaces.all { contrastOf(it, preferred) >= min }) return preferred
    var worst = surfaces.first()
    for (s in surfaces) if (contrastOf(s, preferred) < contrastOf(worst, preferred)) worst = s
    return if (min >= 4f) inkFor(worst) else mutedInkFor(worst)
}

/**
 * The accent kept, but made to read: stepped toward the surface's ink until it
 * clears [min] against every surface it is drawn on. A hue is identity, so the
 * hue survives; only its lightness moves, and only when it has to.
 */
private fun legibleAccent(accent: Color, min: Float, surfaces: List<Color>): Color {
    if (surfaces.all { contrastOf(it, accent) >= min }) return accent
    var worst = surfaces.first()
    for (s in surfaces) if (contrastOf(s, accent) < contrastOf(worst, accent)) worst = s
    val toward = inkFor(worst)
    var out = accent
    repeat(16) {
        out = blend(out, toward, 0.14f)
        if (contrastOf(worst, out) >= min) return out
    }
    return toward
}

/**
 * Every text colour checked against the surface it is actually drawn on.
 *
 * Applied after the look has laid its surfaces over the palette, so it covers
 * the page background, the cards and the muted lines alike, and it covers the
 * accent too — a light accent on a paper page is the same failure as grey text
 * on a cream one. Nothing that already reads is touched.
 */
fun ColorScheme.withReadableInk(): ColorScheme {
    val accent = legibleAccent(primary, 3f, listOf(background, surface, surfaceVariant))
    return copy(
        primary = accent,
        onPrimary = readableInk(onPrimary, 4.5f, listOf(accent)),
        onBackground = readableInk(onBackground, 4.5f, listOf(background)),
        onSurface = readableInk(onSurface, 4.5f, listOf(surface, surfaceVariant)),
        onSurfaceVariant = readableInk(onSurfaceVariant, 3.2f, listOf(background, surface, surfaceVariant)),
    )
}
