package com.bocchi.player.ui.theme

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/*
 * What the current look asks of the screens: how round a card is, whether a
 * section label is set in spaced capitals, and how a section heading is sized
 * and weighted. Provided once at the root by the theme, read where it matters,
 * so a look reaches the shared screens without any of them knowing its name.
 */

/** The radius every card draws with. */
val LocalCardRadius = staticCompositionLocalOf { 20.dp }

/** Section labels in spaced capitals rather than sentence case. */
val LocalSectionLabelCaps = staticCompositionLocalOf { true }

/** Multiplies a section heading's size. */
val LocalHeadingScale = staticCompositionLocalOf { 1f }

val LocalHeadingWeight = staticCompositionLocalOf { FontWeight.SemiBold }

/** The value [LocalBarCorner] holds when the bar should be a full pill. */
val BarPill = 999.dp

/**
 * How round the bar's own corners are. [BarPill] means the full pill the bar
 * ships as, so a look that does not ask for anything else keeps it.
 */
val LocalBarCorner = staticCompositionLocalOf { BarPill }
