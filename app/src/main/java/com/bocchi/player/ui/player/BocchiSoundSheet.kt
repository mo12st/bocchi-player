package com.bocchi.player.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.min
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bocchi.player.R
import com.bocchi.player.data.model.EightD
import com.bocchi.player.playback.audio.hasRotationSensor
import com.bocchi.player.data.settings.AppSettings
import com.bocchi.player.playback.EqLayout
import com.bocchi.player.playback.SoundPresets

/**
 * Every sound control in one place, over the player.
 *
 * The player had the 8D chip and the presets in Settings, which meant a
 * listener shaping the sound had to leave the music to do it. This is one
 * scrollable sheet: 8D and its five modes, the presets, the seven-band
 * equaliser with a bass slider, and the reverb dial. Everything writes to the
 * settings the playback service already watches, so each change is heard while
 * the sheet is still open and nothing stops the track.
 */
@Composable
fun BocchiSoundSheet(onDismiss: () -> Unit) {
    val eightD by AppSettings.eightDMode.collectAsStateWithLifecycle()
    val preset by AppSettings.soundPreset.collectAsStateWithLifecycle()
    val eqEnabled by AppSettings.equalizerEnabled.collectAsStateWithLifecycle()
    val bands by AppSettings.equalizerBands.collectAsStateWithLifecycle()
    val reverb by AppSettings.reverbMix.collectAsStateWithLifecycle()

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.5f))
            .clickable(onClick = onDismiss),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 560.dp)
                .heightIn(max = 620.dp)
                .pointerInput(Unit) { detectTapGestures { } },
        ) {
            Column(
                Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 18.dp),
            ) {
                Text(
                    text = stringResource(R.string.sound_sheet_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.sound_sheet_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                GroupHeader(stringResource(R.string.sound_group_8d))
                ChipRow(
                    labels = buildList {
                        add(stringResource(R.string.sound_preset_off))
                        for (mode in 0 until EightD.COUNT) add(eightDModeLabel(mode))
                    },
                    selected = eightD + 1,
                    onSelect = { index -> AppSettings.setEightDMode(if (index == 0) EightD.OFF else index - 1) },
                )
                // 360 needs the phone's own rotation to do anything at all. A
                // phone without it is told so here, rather than being left with a
                // mode that looks chosen and does nothing.
                if (eightD == EightD.SPATIAL_360 && !hasRotationSensor(LocalContext.current)) {
                    Text(
                        text = stringResource(R.string.eight_d_360_no_sensor),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }

                GroupHeader(stringResource(R.string.sound_group_presets))
                ChipRow(
                    labels = buildList {
                        add(stringResource(R.string.sound_preset_off))
                        for (value in 1 until SoundPresets.COUNT) add(presetLabel(value))
                    },
                    selected = preset,
                    onSelect = { index -> AppSettings.setSoundPreset(index) },
                )

                GroupHeader(stringResource(R.string.sound_group_eq))
                ToggleRow(
                    label = stringResource(R.string.sound_eq_enabled),
                    checked = eqEnabled,
                    onChecked = { AppSettings.setEqualizerEnabled(it) },
                )
                bands.forEachIndexed { index, value ->
                    SliderRow(
                        label = bandLabel(index),
                        value = value,
                        range = -EqLayout.MANUAL_RANGE_DB..EqLayout.MANUAL_RANGE_DB,
                        valueText = "${value.toInt()} dB",
                        enabled = eqEnabled,
                        onChange = { next ->
                            val updated = bands.toMutableList()
                            updated[index] = next
                            AppSettings.setEqualizerBands(updated)
                        },
                    )
                }
                // The bass slider is the three low bands moving together, which
                // is what a listener means by "more bass" — the same thing the
                // Bass boost preset does, but by hand.
                SliderRow(
                    label = stringResource(R.string.sound_bass),
                    value = bands.take(3).average().toFloat(),
                    range = -EqLayout.MANUAL_RANGE_DB..EqLayout.MANUAL_RANGE_DB,
                    valueText = "${bands.take(3).average().toInt()} dB",
                    enabled = eqEnabled,
                    onChange = { next ->
                        val updated = bands.toMutableList()
                        for (index in 0 until 3) updated[index] = next
                        AppSettings.setEqualizerBands(updated)
                    },
                )

                GroupHeader(stringResource(R.string.sound_group_reverb))
                SliderRow(
                    label = stringResource(R.string.sound_reverb_amount),
                    value = reverb,
                    range = 0f..1f,
                    valueText = "${(reverb * 100).toInt()}%",
                    enabled = true,
                    onChange = { AppSettings.setReverbMix(it) },
                )
                Text(
                    text = stringResource(R.string.sound_reverb_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
                Spacer(Modifier.height(10.dp))
            }
        }
    }
}

@Composable
private fun eightDModeLabel(mode: Int): String = when (mode) {
    EightD.OUTSIDE -> stringResource(R.string.eight_d_outside)
    EightD.AROUND -> stringResource(R.string.eight_d_around)
    EightD.BEHIND -> stringResource(R.string.eight_d_behind)
    EightD.EAR -> stringResource(R.string.eight_d_ear)
    EightD.SURROUND -> stringResource(R.string.eight_d_surround)
    EightD.ARC -> stringResource(R.string.eight_d_arc)
    EightD.FIGURE_EIGHT -> stringResource(R.string.eight_d_figure_eight)
    EightD.DRIFT -> stringResource(R.string.eight_d_drift)
    EightD.SPATIAL_360 -> stringResource(R.string.eight_d_360)
    else -> stringResource(R.string.sound_preset_off)
}

@Composable
private fun presetLabel(value: Int): String = when (value) {
    SoundPresets.RADIO -> stringResource(R.string.sound_preset_radio)
    SoundPresets.CONCERT -> stringResource(R.string.sound_preset_concert)
    SoundPresets.WATER -> stringResource(R.string.sound_preset_water)
    SoundPresets.CATHEDRAL -> stringResource(R.string.sound_preset_cathedral)
    SoundPresets.BASS -> stringResource(R.string.sound_preset_bass)
    SoundPresets.BRIGHT -> stringResource(R.string.sound_preset_bright)
    SoundPresets.WARM -> stringResource(R.string.sound_preset_warm)
    SoundPresets.WIDE -> stringResource(R.string.sound_preset_wide)
    SoundPresets.MONO -> stringResource(R.string.sound_preset_mono)
    SoundPresets.LOFI -> stringResource(R.string.sound_preset_lofi)
    SoundPresets.NOISY -> stringResource(R.string.sound_preset_noisy)
    SoundPresets.VOCAL -> stringResource(R.string.sound_preset_vocal)
    SoundPresets.NIGHT -> stringResource(R.string.sound_preset_night)
    SoundPresets.KARAOKE -> stringResource(R.string.sound_preset_karaoke)
    else -> stringResource(R.string.sound_preset_off)
}

private fun bandLabel(index: Int): String = when (EqLayout.MANUAL_BANDS_HZ.getOrNull(index) ?: 0f) {
    60f -> "60 Hz"
    150f -> "150 Hz"
    400f -> "400 Hz"
    1_000f -> "1 kHz"
    2_500f -> "2.5 kHz"
    6_000f -> "6 kHz"
    14_000f -> "14 kHz"
    else -> "${(EqLayout.MANUAL_BANDS_HZ.getOrNull(index) ?: 0f).toInt()} Hz"
}

@Composable
private fun GroupHeader(text: String) {
    Spacer(Modifier.height(18.dp))
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(bottom = 8.dp),
    )
}

@Composable
private fun ChipRow(labels: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    // Wrapped rather than scrolled sideways. A sideways row cuts its last
    // chip in half at the edge ("In your", "Cathedra"), which reads as a
    // broken control; wrapping shows every choice at once.
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        labels.forEachIndexed { index, label ->
            val on = index == selected
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(
                        if (on) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.surfaceVariant,
                    )
                    .clickable { onSelect(index) }
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            )
        }
    }
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, onChecked: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
            textAlign = TextAlign.Start,
        )
        Switch(checked = checked, onCheckedChange = onChecked)
    }
}

/**
 * A bipolar slider: the fill grows from the centre towards the thumb, and the
 * tick in the middle is the zero line, so the value is where the thumb is.
 */
@Composable
private fun BandSlider(
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    enabled: Boolean,
    onChange: (Float) -> Unit,
) {
    val span = (range.endInclusive - range.start).takeIf { it != 0f } ?: 1f
    val fraction = ((value - range.start) / span).coerceIn(0f, 1f)
    val active = if (enabled) 1f else 0.35f
    val track = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.18f * active)
    val fill = MaterialTheme.colorScheme.primary.copy(alpha = active)
    val thumb = MaterialTheme.colorScheme.onSurface.copy(alpha = active)
    val zero = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f * active)
    var width by remember { mutableFloatStateOf(0f) }
    val thumbRadius = 7.dp
    val padPx = with(androidx.compose.ui.platform.LocalDensity.current) { thumbRadius.toPx() }
    fun valueAt(x: Float, w: Float): Float {
        if (w <= 0f) return value
        val usable = (w - padPx * 2).coerceAtLeast(1f)
        val f = ((x - padPx) / usable).coerceIn(0f, 1f)
        return range.start + span * f
    }
    Box(
        Modifier
            .fillMaxWidth()
            .height(38.dp)
            .onSizeChanged { width = it.width.toFloat() }
            .pointerInput(enabled, range, width) {
                if (!enabled) return@pointerInput
                detectTapGestures { offset -> onChange(valueAt(offset.x, width)) }
            }
            .pointerInput(enabled, range, width) {
                if (!enabled) return@pointerInput
                detectDragGestures { change, _ ->
                    onChange(valueAt(change.position.x, width))
                }
            },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val cy = size.height / 2f
            val pad = thumbRadius.toPx()
            val left = pad
            val right = size.width - pad
            val mid = (left + right) / 2f
            val x = left + (right - left) * fraction
            drawLine(track, Offset(left, cy), Offset(right, cy), strokeWidth = 4.dp.toPx(), cap = StrokeCap.Round)
            drawLine(
                fill,
                Offset(min(mid, x), cy),
                Offset(kotlin.math.max(mid, x), cy),
                strokeWidth = 4.dp.toPx(),
                cap = StrokeCap.Round,
            )
            drawLine(zero, Offset(mid, cy - 8.dp.toPx()), Offset(mid, cy + 8.dp.toPx()), strokeWidth = 1.5.dp.toPx())
            drawCircle(thumb, radius = pad, center = Offset(x, cy))
        }
    }
}

@Composable
private fun SliderRow(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    valueText: String,
    enabled: Boolean,
    onChange: (Float) -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (enabled) 1f else 0.45f),
                modifier = Modifier.weight(1f),
            )
            Text(
                text = valueText,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        // Drawn here rather than with Material's slider: that one puts a bar
        // where the thumb is and a dot at each end of the track, so a band at
        // 0 dB looked like a control at maximum with a second marker stranded
        // in the middle. This one has a centre tick and one thumb, and they are
        // the same number by construction.
        BandSlider(value = value, range = range, enabled = enabled, onChange = onChange)
    }
}
