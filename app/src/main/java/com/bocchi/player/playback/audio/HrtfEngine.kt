package com.bocchi.player.playback.audio

import com.bocchi.player.data.model.EightD
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * 8D, done by convolution rather than by panning.
 *
 * The source is a point on a sphere around the listener's head, and the sound
 * that reaches each ear is that point's measured head-related impulse response
 * (see [HrtfBank]) — so the near ear really does hear the sound sooner, quieter
 * on the far side, and shaped by the pinna folds. Between directions the two
 * nearest responses are blended, which is what makes the movement continuous
 * instead of a series of jumps.
 *
 * Around that sits the room: a short, damped reverb with a pre-delay, mixed in
 * per mode, so a source that is far away sounds like it is in a space rather
 * than in a vacuum. Distance is a dry/wet ratio plus a dulling lowpass, which is
 * how a real room tells you something is far off.
 *
 * Cost is the honest part: two 256-tap convolutions a sample, about half a
 * million multiply-adds a second, plus a reverb. That is more than the panning
 * engine it replaces, and it is why the responses are blended every few dozen
 * samples rather than every sample, and why the bank is resampled once instead
 * of per block.
 */
class HrtfEngine(
    private val bank: HrtfBank.Bank,
    private val mode: Int,
    private val sampleRate: Int,
) {
    private val taps = bank.taps

    /** The mono signal both ears are convolved with, mirrored so a tap walk never wraps. */
    private val history = FloatArray(taps * 2)
    private var writeIndex = 0

    /** The two responses in force, blended from the nearest measured directions. */
    private val workLeft = FloatArray(taps)
    private val workRight = FloatArray(taps)

    /** Where the source is now, and where it is heading, in degrees. */
    private var elevation = 0f
    private var azimuth = 0f

    /**
     * Where the listener's head is, in degrees, for [EightD.SPATIAL_360].
     *
     * Written from the sensor thread and read on the audio thread, so it is
     * volatile rather than locked: a sample of the head's angle that is one
     * block stale is inaudible, and a lock here would block the audio thread on
     * a sensor callback. Null until there is a fix, and the mode then holds the
     * source in front rather than guessing.
     */
    @Volatile
    var headAzimuth: Float? = null

    /** How often the response pair is recomputed, in samples. */
    private val updateInterval = max(8, sampleRate / 1500)
    private var sinceUpdate = updateInterval

    private val decorrelation = FloatArray(max(8, (sampleRate * 0.0023f).toInt()))
    private var decorrelationIndex = 0

    private val preDelay = FloatArray(max(8, (sampleRate * 0.021f).toInt()))
    private var preDelayIndex = 0

    private val combsLeft: Array<Comb>
    private val combsRight: Array<Comb>
    private val allpassLeft: Array<Allpass>
    private val allpassRight: Array<Allpass>

    private var lowLeft = 0f
    private var lowRight = 0f

    /** Low-shelf state: gives back the bass the head responses take away. */
    private var shelfLeft = 0f
    private var shelfRight = 0f

    /** Peak trim, so the chain's own limiter is not asked to do this stage's work. */
    private var limiterGain = 1f

    private var time = 0L

    // Per-mode room and distance, read once per block rather than per sample.
    private val roomWet: Float
    private val roomFeedback: Float
    private val dryGain: Float
    private val distanceTone: Float
    private val sideGain: Float
    private val makeup: Float
    private val shelfAlpha: Float
    private val shelfGain: Float
    private val limiterRelease: Float

    init {
        // A small, damped room: four combs at mutually prime lengths, two
        // allpasses to smear the echoes into diffusion, and a damping factor
        // that lets the tail darken the way a real one does.
        val base = floatArrayOf(0.0191f, 0.0237f, 0.0293f, 0.0341f)
        val scale = 1.0f
        fun length(seconds: Float, extra: Int) = max(8, (seconds * scale * sampleRate).toInt() + extra)
        // Tuned against measurements of the whole engine (see the notes on
        // this file): the distance lowpass was dulling everything above 4 kHz
        // in Behind and Outside, the room was washing out the mids, and the
        // side channel was being thrown away almost entirely — which is what
        // made 8D sound thin next to Off.
        when (mode) {
            EightD.EAR -> {
                roomWet = 0.03f; roomFeedback = 0.62f; dryGain = 1f; distanceTone = 1f; sideGain = 0.35f
            }
            EightD.BEHIND -> {
                roomWet = 0.16f; roomFeedback = 0.84f; dryGain = 1f; distanceTone = 0.7f; sideGain = 0.3f
            }
            EightD.OUTSIDE -> {
                roomWet = 0.14f; roomFeedback = 0.82f; dryGain = 1f; distanceTone = 0.75f; sideGain = 0.3f
            }
            EightD.SURROUND -> {
                roomWet = 0.14f; roomFeedback = 0.8f; dryGain = 1f; distanceTone = 0.9f; sideGain = 0.4f
            }
            else -> {
                roomWet = 0.12f; roomFeedback = 0.78f; dryGain = 1f; distanceTone = 0.85f; sideGain = 0.36f
            }
        }
        // Each mode loses a different amount of level against Off — Behind the
        // most, because the head shadows both ears from behind. These bring
        // them back to within about 2 dB of the untouched signal.
        makeup = when (mode) {
            EightD.OUTSIDE -> 1.33f
            EightD.BEHIND -> 1.68f
            EightD.SURROUND, EightD.ARC, EightD.FIGURE_EIGHT, EightD.DRIFT -> 1.12f
            else -> 1f
        }
        // The measured responses are diffuse-field-ish and lose their bottom
        // octave through the head; this puts it back.
        shelfAlpha = (1.0 - kotlin.math.exp(-2.0 * PI * 200.0 / sampleRate)).toFloat()
        shelfGain = 0.78f
        limiterRelease = (1.0 - kotlin.math.exp(-1.0 / (0.12 * sampleRate))).toFloat()
        val damping = 0.28f
        combsLeft = Array(4) { Comb(length(base[it], 0), roomFeedback, damping) }
        combsRight = Array(4) { Comb(length(base[it], 29), roomFeedback, damping) }
        allpassLeft = arrayOf(Allpass(length(0.0043f, 0), 0.5f), Allpass(length(0.0017f, 0), 0.5f))
        allpassRight = arrayOf(Allpass(length(0.0043f, 13), 0.5f), Allpass(length(0.0017f, 9), 0.5f))
        updateDirection(force = true)
    }

    /** Processes [block] in place. Stereo only; anything else is left alone. */
    fun process(block: AudioBlock) {
        if (block.channelCount != 2 || block.frameCount == 0) return
        val samples = block.samples
        for (frame in 0 until block.frameCount) {
            if (sinceUpdate >= updateInterval) {
                updateDirection(force = false)
                sinceUpdate = 0
            }
            sinceUpdate++

            val left = samples[2 * frame]
            val right = samples[2 * frame + 1]
            val mid = (left + right) * 0.5f
            val side = (left - right) * 0.5f

            // Mirror the sample into both halves of the buffer so the tap walk
            // below is a straight run backwards with no wrap to test for.
            history[writeIndex] = mid
            history[writeIndex + taps] = mid
            val base = writeIndex + taps

            var outLeft = 0f
            var outRight = 0f
            var i = 0
            while (i < taps) {
                val x = history[base - i]
                outLeft += workLeft[i] * x
                outRight += workRight[i] * x
                i++
            }
            writeIndex++
            if (writeIndex == taps) writeIndex = 0

            // A little of the original width survives, decorrelated so it does
            // not collapse into the middle of the image.
            val delayed = decorrelation[decorrelationIndex]
            decorrelation[decorrelationIndex] = side
            decorrelationIndex++
            if (decorrelationIndex == decorrelation.size) decorrelationIndex = 0
            outLeft += delayed * sideGain
            outRight -= delayed * sideGain

            // Distance: duller as the source moves away, which is the cue the
            // room gives you and a volume drop alone does not.
            lowLeft += (outLeft - lowLeft) * distanceTone
            lowRight += (outRight - lowRight) * distanceTone
            outLeft = lowLeft * dryGain
            outRight = lowRight * dryGain

            if (roomWet > 0f) {
                preDelay[preDelayIndex] = (outLeft + outRight) * 0.5f
                preDelayIndex++
                if (preDelayIndex == preDelay.size) preDelayIndex = 0
                val feed = preDelay[preDelayIndex] * 0.22f
                var leftRoom = 0f
                var rightRoom = 0f
                for (comb in combsLeft) leftRoom += comb.process(feed)
                for (comb in combsRight) rightRoom += comb.process(feed)
                for (allpass in allpassLeft) leftRoom = allpass.process(leftRoom)
                for (allpass in allpassRight) rightRoom = allpass.process(rightRoom)
                outLeft += leftRoom * roomWet
                outRight += rightRoom * roomWet
            }

            // Bass the head responses and the distance filter took away.
            shelfLeft += (outLeft - shelfLeft) * shelfAlpha
            shelfRight += (outRight - shelfRight) * shelfAlpha
            outLeft = (outLeft + shelfLeft * shelfGain) * makeup
            outRight = (outRight + shelfRight * shelfGain) * makeup

            // A soft knee on the peaks the responses make, so the chain's
            // limiter — instant attack, shared with the dry path — stops
            // pumping on 8D the moment the mode is switched on.
            val peak = max(abs(outLeft), abs(outRight))
            val wanted = if (peak <= LIMIT_KNEE) 1f
            else (LIMIT_KNEE / peak).pow(1f - 1f / LIMIT_RATIO)
            limiterGain = if (wanted < limiterGain) wanted
            else limiterGain + (wanted - limiterGain) * limiterRelease
            outLeft *= limiterGain
            outRight *= limiterGain

            samples[2 * frame] = if (outLeft.isFinite()) outLeft else 0f
            samples[2 * frame + 1] = if (outRight.isFinite()) outRight else 0f
        }
    }

    /**
     * Where the source is at this instant, per mode, and the response pair that
     * goes with it.
     *
     * [force] is set at construction, where there is no time to advance from.
     */
    private fun updateDirection(force: Boolean) {
        if (!force) {
            val seconds = time.toDouble() / sampleRate
            when (mode) {
                // 360: the room does not move, the head does. The source sits
                // where the tracker says it is relative to the head, so turning
                // the phone slides the sound across the ears instead of carrying
                // it along.
                EightD.SPATIAL_360 -> {
                    azimuth = headAzimuth ?: 0f
                    elevation = 0f
                }
                // In front, a step back, breathing very slightly so it is not
                // a frozen point.
                EightD.OUTSIDE -> {
                    azimuth = (7.0 * sin(2.0 * PI * seconds / 11.0)).toFloat()
                    elevation = (4.0 * sin(2.0 * PI * seconds / 17.0)).toFloat()
                }
                // A full circle, one turn every eight seconds, at ear height.
                // (The eight-second figure is what the 45 degrees a second
                // below works out to once the clock advances properly.)
                EightD.AROUND -> {
                    azimuth = ((seconds * 45.0) % 360.0).toFloat()
                    elevation = 0f
                }
                // Behind, swaying slowly so it stays behind rather than
                // circling past the ears.
                EightD.BEHIND -> {
                    azimuth = (180.0 + 16.0 * sin(2.0 * PI * seconds / 9.0)).toFloat()
                    elevation = (5.0 * sin(2.0 * PI * seconds / 13.0)).toFloat()
                }
                // Hard between the ears, fast, which is the effect people know
                // from the old build and still ask for.
                EightD.EAR -> {
                    // The same two-second ping-pong, but the move from one ear
                    // to the other is a 150 ms sweep. A step change swaps the
                    // whole response pair between one update and the next,
                    // which is heard as a click twice a second.
                    val half = 2.0
                    val ramp = 0.15
                    val here = if (((seconds / half).toInt()) % 2 == 0) 90.0 else 270.0
                    val there = if (here == 90.0) 270.0 else 90.0
                    val at = seconds % half
                    azimuth = if (at > half - ramp) {
                        val f = (at - (half - ramp)) / ramp
                        (here + (there - here) * (0.5 - 0.5 * cos(PI * f))).toFloat()
                    } else {
                        here.toFloat()
                    }
                    elevation = 0f
                }
                // Mids circling one way, the image wide, the source sweeping
                // both round and up.
                EightD.SURROUND -> {
                    azimuth = ((seconds * -60.0) % 360.0 + 360.0).toFloat()
                    elevation = (28.0 * sin(2.0 * PI * seconds / 5.5)).toFloat()
                }
                // Front, up over the head, behind, and back underneath: the
                // path that reads as a voice passing over you.
                EightD.ARC -> {
                    val cycle = (seconds % 9.0) / 9.0
                    azimuth = (360.0 * cycle).toFloat()
                    elevation = (60.0 * sin(2.0 * PI * cycle - PI / 2)).toFloat()
                }
                // A figure eight through the front and the back.
                EightD.FIGURE_EIGHT -> {
                    val a = 2.0 * PI * seconds / 10.0
                    azimuth = ((180.0 / PI) * kotlin.math.atan2(sin(a), cos(a) * cos(a)) + 360.0).toFloat() % 360f
                    elevation = (14.0 * sin(2.0 * a)).toFloat()
                }
                // A slow, uneven wander, the way someone moves about a room
                // rather than a machine going round.
                else -> {
                    azimuth = ((seconds * 24.0) % 360.0 + 26.0 * sin(2.0 * PI * seconds / 7.3)).toFloat() % 360f
                    elevation = (18.0 * sin(2.0 * PI * seconds / 11.7)).toFloat()
                }
            }
            // One tick per response update, so the clock has to advance by the
            // samples between updates — not by one. With `time++` every motion
            // ran 29x slower than its own comment: Around took four minutes a
            // turn instead of eight seconds, and Ear's ping-pong switched once
            // a minute.
            time += updateInterval
        }
        blendResponse()
    }

    /**
     * Blends the four measured responses around the current direction into the
     * working pair. Bilinear over elevation and azimuth, with the azimuth axis
     * wrapping — a source crossing 0 degrees must not snap to the edge of the
     * set.
     */
    private fun blendResponse() {
        val elevations = bank.elevations
        val azimuths = bank.azimuths
        if (elevations.isEmpty() || azimuths.isEmpty()) return

        val e = elevation.coerceIn(elevations.first().toFloat(), elevations.last().toFloat())
        val a = ((azimuth % 360f) + 360f) % 360f

        val e0 = nearestBelow(elevations, e)
        val e1 = min(e0 + 1, elevations.lastIndex)
        val eLow = elevations[e0]
        val eHigh = elevations[e1]
        val fe = if (eHigh == eLow) 0f else ((e - eLow) / (eHigh - eLow)).coerceIn(0f, 1f)

        val a0 = nearestBelow(azimuths, a)
        val a1 = (a0 + 1) % azimuths.size
        val aLow = azimuths[a0]
        var aHigh = azimuths[a1]
        if (aHigh <= aLow) aHigh += 360
        var target = a
        if (target < aLow) target += 360
        val fa = if (aHigh == aLow) 0f else ((target - aLow) / (aHigh - aLow)).coerceIn(0f, 1f)

        val w00 = (1f - fe) * (1f - fa)
        val w01 = (1f - fe) * fa
        val w10 = fe * (1f - fa)
        val w11 = fe * fa

        java.util.Arrays.fill(workLeft, 0f)
        java.util.Arrays.fill(workRight, 0f)
        accumulate(eLow, aLow, w00)
        accumulate(eLow, aHigh % 360, w01)
        accumulate(eHigh, aLow, w10)
        accumulate(eHigh, aHigh % 360, w11)
    }

    private fun accumulate(elevation: Int, azimuth: Int, weight: Float) {
        if (weight <= 0.0005f) return
        val direction = bank.direction(elevation, azimuth) ?: return
        val left = direction.left
        val right = direction.right
        for (i in 0 until taps) {
            workLeft[i] += left[i] * weight
            workRight[i] += right[i] * weight
        }
    }

    /** Index of the largest entry at or below [value], clamped into range. */
    private fun nearestBelow(values: IntArray, value: Float): Int {
        var best = 0
        for (i in values.indices) {
            if (values[i] <= value) best = i else break
        }
        return best
    }

    fun reset() {
        history.fill(0f)
        writeIndex = 0
        java.util.Arrays.fill(workLeft, 0f)
        java.util.Arrays.fill(workRight, 0f)
        decorrelation.fill(0f)
        decorrelationIndex = 0
        preDelay.fill(0f)
        preDelayIndex = 0
        lowLeft = 0f
        lowRight = 0f
        shelfLeft = 0f
        shelfRight = 0f
        limiterGain = 1f
        for (comb in combsLeft) comb.reset()
        for (comb in combsRight) comb.reset()
        for (allpass in allpassLeft) allpass.reset()
        for (allpass in allpassRight) allpass.reset()
        time = 0
        sinceUpdate = updateInterval
        updateDirection(force = true)
    }

    private companion object {
        /** Above this the peaks start being trimmed. */
        const val LIMIT_KNEE = 0.88f

        /** How hard: 6:1, a knee rather than a brick wall. */
        const val LIMIT_RATIO = 6f
    }

    /** A feedback delay whose tail loses its top end as it decays. */
    private class Comb(private val length: Int, private val feedback: Float, private val damping: Float) {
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

    /** Schroeder's diffusion stage. */
    private class Allpass(private val length: Int, private val gain: Float) {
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
}
