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
