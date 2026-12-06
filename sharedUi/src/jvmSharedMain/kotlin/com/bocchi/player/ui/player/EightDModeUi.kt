package com.bocchi.player.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.bocchi.player.data.model.EightD
import com.bocchi.player.sharedui.resources.Res
import com.bocchi.player.sharedui.resources.eight_d_arc
import com.bocchi.player.sharedui.resources.eight_d_drift
import com.bocchi.player.sharedui.resources.eight_d_figure_eight
import com.bocchi.player.sharedui.resources.eight_d_around
import com.bocchi.player.sharedui.resources.eight_d_behind
import com.bocchi.player.sharedui.resources.eight_d_chip
import com.bocchi.player.sharedui.resources.eight_d_ear
import com.bocchi.player.sharedui.resources.eight_d_off
import com.bocchi.player.sharedui.resources.eight_d_outside
import com.bocchi.player.sharedui.resources.eight_d_subtitle
import com.bocchi.player.sharedui.resources.eight_d_surround
import com.bocchi.player.sharedui.resources.sound_chip
import com.bocchi.player.sharedui.resources.eight_d_title
import org.jetbrains.compose.resources.stringResource

/** A mode's name, as the chip and the sheet say it. */
@Composable
internal fun eightDModeName(mode: Int): String = when (mode) {
    EightD.OUTSIDE -> stringResource(Res.string.eight_d_outside)
    EightD.AROUND -> stringResource(Res.string.eight_d_around)
    EightD.BEHIND -> stringResource(Res.string.eight_d_behind)
    EightD.EAR -> stringResource(Res.string.eight_d_ear)
    EightD.SURROUND -> stringResource(Res.string.eight_d_surround)
    EightD.ARC -> stringResource(Res.string.eight_d_arc)
    EightD.FIGURE_EIGHT -> stringResource(Res.string.eight_d_figure_eight)
    EightD.DRIFT -> stringResource(Res.string.eight_d_drift)
    else -> stringResource(Res.string.eight_d_off)
}

/**
 * The 8D chip on Now Playing.
 *
 * One tap away from the whole effect, and it names the mode in force rather
 * than only saying "8D": the five modes sound different enough that which one
 * is on is the thing worth knowing at a glance. Unlit when 8D is off.
 */
@Composable
internal fun EightDChip(mode: Int, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val on = EightD.isMode(mode)
    val shape = RoundedCornerShape(50)
    Row(
        modifier = modifier
            .clip(shape)
            .background(
                if (on) MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
                else Color.White.copy(alpha = 0.08f),
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = stringResource(Res.string.eight_d_chip),
            style = MaterialTheme.typography.labelLarge,
            color = if (on) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.75f),
        )
        Text(
            text = eightDModeName(mode),
            style = MaterialTheme.typography.labelMedium,
            color = Color.White.copy(alpha = if (on) 0.9f else 0.55f),
        )
    }
}

/**
 * The sound chip, beside the 8D one: one tap from the middle of the player to
 * everything that shapes the sound — 8D, the presets, the equaliser and the
 * reverb — without leaving the track.
 */
@Composable
internal fun SoundChip(onClick: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(Color.White.copy(alpha = 0.08f))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = stringResource(Res.string.sound_chip),
            style = MaterialTheme.typography.labelLarge,
            color = Color.White.copy(alpha = 0.85f),
        )
    }
}

/**
 * The five modes and off, over the player.
 *
 * Written here rather than in the settings sheet because the effect is a
 * listening choice: it belongs where the music is, next to the track it is
 * changing.
 */
@Composable
internal fun EightDModeSheet(
    current: Int,
    onSelect: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.45f))
            .clickable(onClick = onDismiss),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp),
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 560.dp)
                // Swallows taps that land on the sheet itself, so they do not
                // reach the scrim behind it and close it.
                .pointerInput(Unit) { detectTapGestures { } },
        ) {
            Column(Modifier.padding(horizontal = 20.dp, vertical = 18.dp)) {
                Text(
                    text = stringResource(Res.string.eight_d_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = stringResource(Res.string.eight_d_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                EightDModeRow(stringResource(Res.string.eight_d_off), current == EightD.OFF) {
                    onSelect(EightD.OFF)
                }
                for (mode in 0 until EightD.COUNT) {
                    EightDModeRow(eightDModeName(mode), current == mode) { onSelect(mode) }
                }
                Spacer(Modifier.height(6.dp))
            }
        }
    }
}

@Composable
private fun EightDModeRow(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
            textAlign = TextAlign.Start,
        )
        if (selected) {
            Box(
                Modifier
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Rounded.Check,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(14.dp),
                )
            }
        }
    }
}
