package com.bocchi.player.playback

import com.bocchi.player.playback.audio.AudioBlock
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * Sound presets: the listening shapes that are not the equaliser.
 *
 * Radio, Concert, Water, Cathedral, Bass, Vocal, Night, Karaoke, Bright, Warm,
 * Wide, Mono and Lo-fi, each built from plain Kotlin filters and delays so they
 * work on any phone, in the same place in the chain as the 8D effect and before
 * the equaliser.
 *
 * These are ports of Aria's presets, with the ones that never sounded right
 * rebuilt. Karaoke is now a centre-band reducer that keeps the stereo image and
 * the bass instead of summing the sides into mono, and Cathedral and Concert
 * share a six-comb room with damping, a pre-delay and a gain-staged wet path,
 * which is what stops the tail ringing metallically over the vocal. Each preset
 * ends at roughly the level it started at; the chain's limiter still has the
 * last word.
 */
object SoundPresets {
    const val OFF = 0
    const val RADIO = 1
    const val CONCERT = 2
    const val WATER = 3
    const val CATHEDRAL = 4
    const val BASS = 5
    const val VOCAL = 6
    const val NIGHT = 7
    const val KARAOKE = 8
    const val BRIGHT = 9
    const val WARM = 10
    const val WIDE = 11
    const val MONO = 12
    const val LOFI = 13
    const val NOISY = 14
    const val COUNT = 15

    fun isValid(value: Int): Boolean = value in 0 until COUNT
}

/** A second-order section, the building block of every filter here. */
internal class DspBiquad(
    private val b0: Float,
    private val b1: Float,
    private val b2: Float,
    private val a1: Float,
    private val a2: Float,
) {
    private var x1 = 0f
    private var x2 = 0f
    private var y1 = 0f
    private var y2 = 0f

    fun process(x: Float): Float {
        val y = b0 * x + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2
        x2 = x1
        x1 = x
        y2 = y1
        y1 = y
        return y
    }

    fun reset() {
        x1 = 0f
        x2 = 0f
        y1 = 0f
        y2 = 0f
    }

    companion object {
        private const val Q_BUTTERWORTH = 0.7071

        private fun normalize(b0: Double, b1: Double, b2: Double, a0: Double, a1: Double, a2: Double) =
            DspBiquad(
                (b0 / a0).toFloat(), (b1 / a0).toFloat(), (b2 / a0).toFloat(),
                (a1 / a0).toFloat(), (a2 / a0).toFloat(),
            )

        fun lowpass(frequency: Float, sampleRate: Int): DspBiquad {
            val w = 2.0 * PI * frequency / sampleRate
            val c = cos(w).toFloat()
            val alpha = (sin(w) / (2 * Q_BUTTERWORTH)).toFloat()
            val a0 = 1 + alpha
            return DspBiquad((1 - c) / 2 / a0, (1 - c) / a0, (1 - c) / 2 / a0, -2 * c / a0, (1 - alpha) / a0)
        }

        fun highpass(frequency: Float, sampleRate: Int): DspBiquad {
            val w = 2.0 * PI * frequency / sampleRate
            val c = cos(w).toFloat()
            val alpha = (sin(w) / (2 * Q_BUTTERWORTH)).toFloat()
            val a0 = 1 + alpha
            return DspBiquad((1 + c) / 2 / a0, -(1 + c) / a0, (1 + c) / 2 / a0, -2 * c / a0, (1 - alpha) / a0)
        }

        fun peak(frequency: Float, gainDb: Float, q: Float, sampleRate: Int): DspBiquad {
            val a = 10.0.pow(gainDb / 40.0)
            val w = 2.0 * PI * frequency / sampleRate
            val c = cos(w)
            val alpha = sin(w) / (2 * q)
            return normalize(
                1 + alpha * a, -2 * c, 1 - alpha * a,
                1 + alpha / a, -2 * c, 1 - alpha / a,
            )
        }

        fun lowShelf(frequency: Float, gainDb: Float, sampleRate: Int): DspBiquad {
            val a = 10.0.pow(gainDb / 40.0)
            val w = 2.0 * PI * frequency / sampleRate
            val c = cos(w)
            val t2 = 2 * sqrt(a) * (sin(w) / 2 * sqrt(2.0))
            return normalize(
                a * ((a + 1) - (a - 1) * c + t2),
                2 * a * ((a - 1) - (a + 1) * c),
                a * ((a + 1) - (a - 1) * c - t2),
                (a + 1) + (a - 1) * c + t2,
                -2 * ((a - 1) + (a + 1) * c),
                (a + 1) + (a - 1) * c - t2,
            )
        }

        fun highShelf(frequency: Float, gainDb: Float, sampleRate: Int): DspBiquad {
            val a = 10.0.pow(gainDb / 40.0)
            val w = 2.0 * PI * frequency / sampleRate
            val c = cos(w)
            val t2 = 2 * sqrt(a) * (sin(w) / 2 * sqrt(2.0))
            return normalize(
                a * ((a + 1) + (a - 1) * c + t2),
                -2 * a * ((a - 1) + (a + 1) * c),
                a * ((a + 1) + (a - 1) * c - t2),
                (a + 1) - (a - 1) * c + t2,
                2 * ((a - 1) - (a + 1) * c),
                (a + 1) - (a - 1) * c - t2,
            )
        }
    }
}

/** A feedback delay with a damped tail: one quarter of a Schroeder room. */
private class DspComb(private val length: Int, private val feedback: Float, private val damping: Float) {
    private val buffer = FloatArray(length)
    private var index = 0
    private var low = 0f

    fun process(x: Float): Float {
        val y = buffer[index]
        low = y * (1 - damping) + low * damping
        buffer[index] = x + low * feedback
        if (++index == length) index = 0
        return y
    }

    fun reset() {
        buffer.fill(0f)
        index = 0
        low = 0f
    }
}

private class DspAllpass(private val length: Int, private val gain: Float) {
    private val buffer = FloatArray(length)
    private var index = 0

    fun process(x: Float): Float {
        val delayed = buffer[index]
        val y = -x + delayed
        buffer[index] = x + delayed * gain
        if (++index == length) index = 0
        return y
    }

    fun reset() {
        buffer.fill(0f)
        index = 0
    }
}

/**
 * One preset, built for a sample rate. Samples are interleaved stereo in
 * [-1, 1]; the output is not clamped, because the chain's limiter follows.
 */
class SoundPresetsEngine(private val sampleRate: Int, val preset: Int) {

    private val radioHighpass = arrayOf(DspBiquad.highpass(380f, sampleRate), DspBiquad.highpass(380f, sampleRate))
    private val radioLowpass = arrayOf(DspBiquad.lowpass(2800f, sampleRate), DspBiquad.lowpass(2800f, sampleRate))
    private val waterLowpass = Array(2) { arrayOf(DspBiquad.lowpass(450f, sampleRate), DspBiquad.lowpass(450f, sampleRate)) }
    private val karaokeBand = arrayOf(DspBiquad.highpass(300f, sampleRate), DspBiquad.lowpass(6000f, sampleRate))

    private fun chain(vararg make: () -> DspBiquad) = Array(2) { make.map { it() } }

    private val bassChain = chain(
        { DspBiquad.lowShelf(110f, 13f, sampleRate) },
        { DspBiquad.peak(55f, 5f, 1.0f, sampleRate) },
        { DspBiquad.highShelf(7000f, 3f, sampleRate) },
    )
    private val vocalChain = chain(
        { DspBiquad.lowShelf(220f, -6f, sampleRate) },
        { DspBiquad.peak(1200f, 4f, 1.0f, sampleRate) },
        { DspBiquad.peak(2800f, 8f, 1.1f, sampleRate) },
        { DspBiquad.highShelf(6500f, 4f, sampleRate) },
    )
    private val nightChain = chain(
        { DspBiquad.lowShelf(160f, -8f, sampleRate) },
        { DspBiquad.highShelf(5500f, -3f, sampleRate) },
    )
    private val brightChain = chain(
        { DspBiquad.highShelf(3200f, 5f, sampleRate) },
        { DspBiquad.peak(7000f, 3f, 1.0f, sampleRate) },
        { DspBiquad.lowShelf(120f, -1.5f, sampleRate) },
    )
    private val warmChain = chain(
        { DspBiquad.lowShelf(260f, 4.5f, sampleRate) },
        { DspBiquad.peak(150f, 2f, 0.9f, sampleRate) },
        { DspBiquad.highShelf(6000f, -3.5f, sampleRate) },
    )
    private val lofiChain = chain(
        { DspBiquad.lowpass(4200f, sampleRate) },
        { DspBiquad.peak(900f, 3f, 0.8f, sampleRate) },
    )
    // For listening somewhere loud: the rumble and the boom that the noise
    // already covers come down, the consonants and the lead come up, and a
    // compressor holds the quiet parts above the noise floor.
    private val noisyChain = chain(
        { DspBiquad.lowShelf(140f, -4f, sampleRate) },
        { DspBiquad.peak(500f, -2f, 1.0f, sampleRate) },
        { DspBiquad.peak(2600f, 4f, 0.9f, sampleRate) },
        { DspBiquad.highShelf(7000f, 2f, sampleRate) },
    )

    private val combsLeft: Array<DspComb>
    private val combsRight: Array<DspComb>
    private val allpassLeft: Array<DspAllpass>
    private val allpassRight: Array<DspAllpass>
    private val wet: Float
    private val dry: Float

    /** Water's wobble: a short delay line whose taps slide with an LFO. */
    private val waterBuffer = Array(2) { FloatArray(2048) }
    private var waterPosition = 0
    private var time = 0L
    private var envelope = 0f

    /** Noisy place's compressor envelope. */
    private var noisyEnvelope = 0f

    /** Lo-fi's sample-and-hold: three samples in, one out. */
    private var lofiCounter = 0
    private var lofiHeldLeft = 0f
    private var lofiHeldRight = 0f

    /** How much of the processed sound is mixed in, 0..1. */
    @Volatile
    var intensity: Float = 1f

    /** A short delay before the room answers, so the direct sound stays clear of it. */
    private var preDelay = FloatArray(1)
    private var preDelayIndex = 0
    private val roomHighpass = arrayOf(
        DspBiquad.highpass(190f, sampleRate),
        DspBiquad.highpass(190f, sampleRate),
    )

    init {
        // Feedback, size, wet, dry, damping and pre-delay per room. Cathedral
        // is longer and darker than Concert; both now damp their tails, which
        // is the difference between a room and a metal pipe.
        val feedback: Float
        val scale: Float
        val wetLevel: Float
        val dryLevel: Float
        val damping: Float
        val preDelaySeconds: Float
        when (preset) {
            SoundPresets.CONCERT -> {
                feedback = 0.86f; scale = 1.25f; wetLevel = 0.34f; dryLevel = 0.92f
                damping = 0.30f; preDelaySeconds = 0.012f
            }
            SoundPresets.CATHEDRAL -> {
                feedback = 0.90f; scale = 2.1f; wetLevel = 0.42f; dryLevel = 0.88f
                damping = 0.42f; preDelaySeconds = 0.028f
            }
            else -> {
                feedback = 0.80f; scale = 1f; wetLevel = 0f; dryLevel = 1f
                damping = 0.25f; preDelaySeconds = 0f
            }
        }
        wet = wetLevel
        dry = dryLevel
        preDelay = FloatArray(max(1, (preDelaySeconds * sampleRate).toInt()))
        // Six mutually uneven lengths: with four, the echo pattern repeats
        // often enough to be heard as a pitch, which is the metallic ring.
        val base = floatArrayOf(0.0297f, 0.0371f, 0.0411f, 0.0437f, 0.0503f, 0.0569f)
        fun length(seconds: Float, extra: Int) = max(8, (seconds * scale * sampleRate).toInt() + extra)
        combsLeft = Array(base.size) { DspComb(length(base[it], 0), feedback, damping) }
        combsRight = Array(base.size) { DspComb(length(base[it], 29), feedback, damping) }
        allpassLeft = arrayOf(DspAllpass(length(0.005f, 0), 0.5f), DspAllpass(length(0.0017f, 0), 0.5f))
        allpassRight = arrayOf(DspAllpass(length(0.005f, 13), 0.5f), DspAllpass(length(0.0017f, 9), 0.5f))
    }

    private fun run(filters: List<DspBiquad>, x: Float): Float {
        var value = x
        for (filter in filters) value = filter.process(value)
        return value
    }

    private fun soft(x: Float): Float = tanh(x)

    fun process(block: AudioBlock) {
        if (block.channelCount != 2 || block.frameCount == 0) return
        if (preset == SoundPresets.OFF) return
        val samples = block.samples
        val mix = intensity.coerceIn(0f, 1f)
        for (frame in 0 until block.frameCount) {
            val left = samples[2 * frame]
            val right = samples[2 * frame + 1]
            var outLeft = left
            var outRight = right

            when (preset) {
                SoundPresets.RADIO -> {
                    var mid = (left + right) * 0.5f
                    mid = radioHighpass[1].process(radioHighpass[0].process(mid))
                    mid = radioLowpass[1].process(radioLowpass[0].process(mid))
                    // The saturation is what makes it a radio, and it is also
                    // what used to lose the level: tanh compresses peaks, so the
                    // make-up gain has to be applied after it, not before.
                    val saturated = tanh(mid * 2.6f)
                    val makeup = 1.15f
                    outLeft = saturated * makeup
                    outRight = saturated * makeup
                }
                SoundPresets.WATER -> {
                    val filteredLeft = waterLowpass[1][0].process(waterLowpass[0][0].process(left))
                    val filteredRight = waterLowpass[1][1].process(waterLowpass[0][1].process(right))
                    waterBuffer[0][waterPosition] = filteredLeft
                    waterBuffer[1][waterPosition] = filteredRight
                    val phase = 2.0 * PI * 0.35 * time / sampleRate
                    time++
                    fun tap(channel: Int, offset: Double): Float {
                        val delay = sampleRate * 0.014 + sampleRate * 0.006 * sin(phase + offset)
                        val position = waterPosition - delay
                        val whole = kotlin.math.floor(position).toInt()
                        val fraction = (position - whole).toFloat()
                        val a = waterBuffer[channel][((whole % 2048) + 2048) % 2048]
                        val b = waterBuffer[channel][(((whole + 1) % 2048) + 2048) % 2048]
                        return a * (1 - fraction) + b * fraction
                    }
                    waterPosition = (waterPosition + 1) % 2048
                    // Mixed, not summed: the old version added the dry and the
                    // wobbling copy at nearly full gain and clipped.
                    outLeft = filteredLeft * 0.45f + tap(0, 0.0) * 0.75f
                    outRight = filteredRight * 0.45f + tap(1, 1.6) * 0.75f
                }
                SoundPresets.CONCERT, SoundPresets.CATHEDRAL -> {
                    val input = (left + right) * 0.5f
                    // Pre-delay: the room answers a few milliseconds after the
                    // direct sound instead of on top of it, which is what keeps
                    // a vocal intelligible in a big space.
                    var feed = input
                    if (preDelay.isNotEmpty()) {
                        preDelay[preDelayIndex] = input
                        preDelayIndex++
                        if (preDelayIndex == preDelay.size) preDelayIndex = 0
                        feed = preDelay[preDelayIndex]
                    }
                    feed *= 0.24f
                    var leftRoom = 0f
                    var rightRoom = 0f
                    for (comb in combsLeft) leftRoom += comb.process(feed)
                    for (comb in combsRight) rightRoom += comb.process(feed)
                    for (allpass in allpassLeft) leftRoom = allpass.process(leftRoom)
                    for (allpass in allpassRight) rightRoom = allpass.process(rightRoom)
                    // Six combs sum to a lot of level: the wet is scaled to the
                    // count rather than left to swamp the dry signal.
                    val wetGain = wet * 0.55f
                    outLeft = left * dry + roomHighpass[0].process(leftRoom) * wetGain
                    outRight = right * dry + roomHighpass[1].process(rightRoom) * wetGain
                }
                SoundPresets.BASS -> {
                    outLeft = soft(run(bassChain[0], left * 0.7f) * 1.25f)
                    outRight = soft(run(bassChain[1], right * 0.7f) * 1.25f)
                }
                SoundPresets.VOCAL -> {
                    outLeft = soft(run(vocalChain[0], left) * 1.05f)
                    outRight = soft(run(vocalChain[1], right) * 1.05f)
                }
                SoundPresets.NIGHT -> {
                    // A slow compressor: loud passages come down, quiet ones
                    // stay where they are, which is the whole point at night.
                    val level = abs(left + right) * 0.5f
                    envelope += (level - envelope) * (if (level > envelope) 0.004f else 0.0003f)
                    val threshold = 0.1f
                    val gain = if (envelope > threshold) (envelope / threshold).pow(-0.75f) else 1f
                    outLeft = soft(run(nightChain[0], left) * gain * 2.2f)
                    outRight = soft(run(nightChain[1], right) * gain * 2.2f)
                }
                SoundPresets.KARAOKE -> {
                    // A centred voice is the same in both channels, so it is the
                    // centre that has to go — but only in the band a voice lives
                    // in. The old version kept the sides alone, which threw away
                    // the bass (centred too), collapsed the image to mono and
                    // left the thin, hollow thing everyone heard. This keeps the
                    // bass, keeps the stereo width, and takes the middle out
                    // between 300 Hz and 6 kHz, where a lead vocal sits.
                    val mid = (left + right) * 0.5f
                    val side = (left - right) * 0.5f
                    val band = karaokeBand[1].process(karaokeBand[0].process(mid))
                    val kept = mid - band * 0.9f
                    outLeft = kept + side * 1.25f
                    outRight = kept - side * 1.25f
                }
                SoundPresets.BRIGHT -> {
                    outLeft = soft(run(brightChain[0], left) * 1.05f)
                    outRight = soft(run(brightChain[1], right) * 1.05f)
                }
                SoundPresets.WARM -> {
                    outLeft = soft(run(warmChain[0], left) * 1.1f)
                    outRight = soft(run(warmChain[1], right) * 1.1f)
                }
                SoundPresets.WIDE -> {
                    // Side gain only: the centre is what carries the vocal and
                    // the bass, so widening is a matter of pushing the sides out
                    // and taking the level back down to match.
                    val mid = (left + right) * 0.5f
                    val side = (left - right) * 0.5f * 1.75f
                    outLeft = (mid + side) * 0.82f
                    outRight = (mid - side) * 0.82f
                }
                SoundPresets.MONO -> {
                    val mid = (left + right) * 0.5f
                    outLeft = mid
                    outRight = mid
                }
                SoundPresets.NOISY -> {
                    // Downward compression with a fast attack: quiet detail is
                    // lifted above the noise, and peaks are held back rather
                    // than the whole thing being turned up and clipped.
                    val level = abs(left + right) * 0.5f
                    noisyEnvelope += (level - noisyEnvelope) * (if (level > noisyEnvelope) 0.02f else 0.0008f)
                    val threshold = 0.06f
                    val gain = if (noisyEnvelope > threshold) (noisyEnvelope / threshold).pow(-0.66f) else 1f
                    outLeft = soft(run(noisyChain[0], left) * gain * 1.5f)
                    outRight = soft(run(noisyChain[1], right) * gain * 1.5f)
                }
                SoundPresets.LOFI -> {
                    // Bandwidth down, then hold every third sample: the two
                    // together are what an old sampler sounds like, and neither
                    // alone gets there.
                    lofiCounter++
                    if (lofiCounter >= 3) {
                        lofiCounter = 0
                        lofiHeldLeft = soft(run(lofiChain[0], left) * 1.6f) * 0.62f
                        lofiHeldRight = soft(run(lofiChain[1], right) * 1.6f) * 0.62f
                    }
                    outLeft = lofiHeldLeft
                    outRight = lofiHeldRight
                }
            }

            if (mix < 0.999f) {
                outLeft = left + (outLeft - left) * mix
                outRight = right + (outRight - right) * mix
            }
            samples[2 * frame] = if (outLeft.isFinite()) outLeft else 0f
            samples[2 * frame + 1] = if (outRight.isFinite()) outRight else 0f
        }
    }

    fun reset() {
        for (filter in radioHighpass + radioLowpass + karaokeBand) filter.reset()
        for (pair in waterLowpass) for (filter in pair) filter.reset()
        for (side in bassChain + vocalChain + nightChain) for (filter in side) filter.reset()
        for (comb in combsLeft) comb.reset()
        for (comb in combsRight) comb.reset()
        for (allpass in allpassLeft) allpass.reset()
        for (allpass in allpassRight) allpass.reset()
        for (buffer in waterBuffer) buffer.fill(0f)
        waterPosition = 0
        time = 0
        envelope = 0f
    }
}

/**
 * A standalone Schroeder room for the reverb dial.
 *
 * Four parallel combs into two allpasses per channel, the same shape Cathedral
 * is built from, with the wet level set by [mix]. Only the wet signal is added
 * to the dry one, so the effect can be taken to full wet without ducking the
 * music.
 */
internal class DspRoom(sampleRate: Int, mix: Float) {
    private val combLengths = listOf(0.0297f, 0.0371f, 0.0411f, 0.0437f)
    private val allpassLengths = listOf(0.005f, 0.0017f)
    private val combsLeft = combLengths.map { DspComb((sampleRate * it).toInt(), 0.84f, 0.2f) }
    private val combsRight = combLengths.map { DspComb((sampleRate * it * 1.03f).toInt(), 0.84f, 0.2f) }
    private val allpassLeft = allpassLengths.map { DspAllpass((sampleRate * it).toInt(), 0.5f) }
    private val allpassRight = allpassLengths.map { DspAllpass((sampleRate * it).toInt(), 0.5f) }

    @Volatile
    var mix: Float = mix

    fun process(block: AudioBlock) {
        val wet = mix.coerceIn(0f, 1f) * 0.9f
        if (wet <= 0f) return
        val samples = block.samples
        for (frame in 0 until block.frameCount) {
            val left = samples[2 * frame]
            val right = samples[2 * frame + 1]
            val input = (left + right) * 0.5f * 0.3f
            var leftRoom = 0f
            var rightRoom = 0f
            for (comb in combsLeft) leftRoom += comb.process(input)
            for (comb in combsRight) rightRoom += comb.process(input)
            for (allpass in allpassLeft) leftRoom = allpass.process(leftRoom)
            for (allpass in allpassRight) rightRoom = allpass.process(rightRoom)
            val outLeft = left + leftRoom * wet
            val outRight = right + rightRoom * wet
            samples[2 * frame] = if (outLeft.isFinite()) outLeft else left
            samples[2 * frame + 1] = if (outRight.isFinite()) outRight else right
        }
    }

    fun reset() {
        for (comb in combsLeft + combsRight) comb.reset()
        for (allpass in allpassLeft + allpassRight) allpass.reset()
    }
}

/** The chain stage: one engine per sample rate and preset, rebuilt on change. */
class SoundPresetsProcessor {

    @Volatile
    var preset: Int = SoundPresets.OFF
        set(value) {
            if (field == value) return
            field = value
            engine = null
        }

    /**
     * How much room is added after the preset: 0 is dry, 1 a full hall.
     *
     * Its own dial rather than a preset, because the room is a matter of taste
     * on top of whatever shape is chosen — a listener may want Cathedral's tail
     * without Cathedral's darkness, or a little room on a flat chain. The room
     * is the same four combs and two allpasses Cathedral uses, so the two agree.
     */
    @Volatile
    var reverbMix: Float = 0f
        set(value) {
            val clamped = value.coerceIn(0f, 1f)
            if (field == clamped) return
            field = clamped
            if (clamped == 0f) room = null
        }

    val isActive: Boolean get() = preset != SoundPresets.OFF || reverbMix > 0f

    private var room: DspRoom? = null

    private var sampleRate: Int = 0
    private var engine: SoundPresetsEngine? = null
    private var enginePreset: Int = -1

    fun configure(sampleRate: Int, channelCount: Int) {
        this.sampleRate = sampleRate
        engine = null
        enginePreset = -1
        room = null
    }

    fun process(block: AudioBlock) {
        if (!isActive || block.channelCount != 2 || block.frameCount == 0) return
        val rate = sampleRate.takeIf { it > 0 } ?: 44_100
        if (preset != SoundPresets.OFF && (engine == null || enginePreset != preset)) {
            engine = SoundPresetsEngine(rate, preset)
            enginePreset = preset
        }
        if (preset != SoundPresets.OFF) engine?.process(block)
        val mix = reverbMix
        if (mix > 0f) {
            val stage = room ?: DspRoom(rate, mix).also { room = it }
            stage.mix = mix
            stage.process(block)
        }
    }

    fun flush() {
        engine?.reset()
        room?.reset()
    }

    fun reset() {
        engine = null
        enginePreset = -1
        room = null
        sampleRate = 0
    }
}
