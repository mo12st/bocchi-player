package com.music.bitchord.playback

import com.music.bitchord.data.model.EightD
import com.music.bitchord.playback.audio.AudioBlock
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * 8D audio: the sound is placed in a space around the listener's head and
 * moved through it.
 *
 * Five ways of moving it, because one was not enough: a source parked in front,
 * one circling the head, one behind with a slow sway, a hard ping-pong between
 * the ears, and a full surround where the bass stays centred while the mids and
 * the highs circle in opposite directions.
 *
 * The placement is done the way a head does it: interaural level difference
 * (the near ear is louder), interaural time difference (a short delay on the
 * far ear), and a duller top end as the source moves behind, plus a shared
 * reverb so the movement happens in a room rather than in a vacuum. All of it
 * in plain Kotlin over Float32 samples, so it runs on any phone and needs no
 * effect the OEM might have removed from the audio chain.
 *
 * This is not the platform's head-tracked spatializer: nothing here knows which
 * way the listener's head is pointing. It is a fixed, moving mix.
 */

/**
 * One moving source: pans with interaural level and time difference, and
 * darkens as it moves behind the head.
 */
private class Voice(private val sampleRate: Int) {
    private val delayLength = 64
    private val left = FloatArray(delayLength)
    private val right = FloatArray(delayLength)
    private var position = 0
    private var lowLeft = 0f
    private var lowRight = 0f
    var outLeft = 0f
    var outRight = 0f

    private fun tap(buffer: FloatArray, delay: Float): Float {
        val whole = delay.toInt()
        val i0 = ((position - whole) % delayLength + delayLength) % delayLength
        val i1 = ((i0 - 1) % delayLength + delayLength) % delayLength
        val fraction = delay - whole
        return buffer[i0] * (1f - fraction) + buffer[i1] * fraction
    }

    /**
     * [pan] is -1 at the left ear and +1 at the right; [behind] is 0 in front
     * and 1 directly behind; [side] feeds the side signal in with the pan.
     */
    fun process(mid: Float, side: Float, pan: Float, behind: Float, sideGain: Float, darkening: Float = 0.14f) {
        val angle = (pan + 1f) * (PI / 4).toFloat()
        left[position] = mid * cos(angle) * 1.4142f
        right[position] = mid * sin(angle) * 1.4142f
        val maxDelay = (0.0009f * sampleRate).coerceAtMost(delayLength - 2f)
        var l = tap(left, max(0f, pan) * maxDelay) + side * (sideGain + 0.2f * pan)
        var r = tap(right, max(0f, -pan) * maxDelay) - side * (sideGain - 0.2f * pan)
        position = (position + 1) % delayLength
        lowLeft += (l - lowLeft) * darkening
        lowRight += (r - lowRight) * darkening
        l += (lowLeft - l) * behind * 0.9f
        r += (lowRight - r) * behind * 0.9f
        val distance = 1f - 0.3f * behind
        outLeft = l * distance
        outRight = r * distance
    }

    fun reset() {
        left.fill(0f)
        right.fill(0f)
        position = 0
        lowLeft = 0f
        lowRight = 0f
    }
}

private class Biquad(private val b0: Float, private val b1: Float, private val b2: Float, private val a1: Float, private val a2: Float) {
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

    companion object {
        fun lowpass(frequency: Float, sampleRate: Int): Biquad {
            val w = 2.0 * PI * frequency / sampleRate
            val c = cos(w).toFloat()
            val alpha = (sin(w) / (2 * 0.7071)).toFloat()
            val a0 = 1 + alpha
            return Biquad((1 - c) / 2 / a0, (1 - c) / a0, (1 - c) / 2 / a0, -2 * c / a0, (1 - alpha) / a0)
        }
    }
}

/** Schroeder reverb building block: a feedback delay with a damped tail. */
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

/**
 * The engine itself: interleaved stereo Float32, samples in [-1, 1]. It never
 * clamps; the chain's limiter is downstream and is what keeps a hot mix from
 * clipping — see `DspChain`.
 */
class EightDEngine(private val sampleRate: Int, val mode: Int) {

    private val voiceA = Voice(sampleRate)
    private val voiceB = Voice(sampleRate)
    private val voiceC = Voice(sampleRate)
    private val splitLow = arrayOf(Biquad.lowpass(250f, sampleRate), Biquad.lowpass(250f, sampleRate))
    private val decorrelation = Allpass(max(8, (sampleRate * 0.0031f).toInt()), 0.6f)
    private val preDelay = FloatArray((sampleRate * 0.03f).toInt() + 2)
    private var preDelayPosition = 0
    private var time = 0L

    private val combsLeft: Array<Comb>
    private val combsRight: Array<Comb>
    private val allpassLeft: Array<Allpass>
    private val allpassRight: Array<Allpass>
    private val wet: Float

    init {
        // Every 8D mode sits in the same room; only the source moves.
        val feedback = 0.84f
        val scale = 1.1f
        wet = 0.2f
        val base = floatArrayOf(0.0297f, 0.0371f, 0.0411f, 0.0437f)
        fun length(seconds: Float, extra: Int) = max(8, (seconds * scale * sampleRate).toInt() + extra)
        combsLeft = Array(4) { Comb(length(base[it], 0), feedback, 0.25f) }
        combsRight = Array(4) { Comb(length(base[it], 23), feedback, 0.25f) }
        allpassLeft = arrayOf(Allpass(length(0.005f, 0), 0.5f), Allpass(length(0.0017f, 0), 0.5f))
        allpassRight = arrayOf(Allpass(length(0.005f, 11), 0.5f), Allpass(length(0.0017f, 7), 0.5f))
    }

    /** Processes [block] in place. Stereo only; anything else is left alone. */
    fun process(block: AudioBlock) {
        if (block.channelCount != 2 || block.frameCount == 0) return
        val samples = block.samples
        for (frame in 0 until block.frameCount) {
            val left = samples[2 * frame]
            val right = samples[2 * frame + 1]
            var outLeft = left
            var outRight = right

            val mid = (left + right) * 0.5f
            val side = (left - right) * 0.5f
            val seconds = (time++).toDouble() / sampleRate
            var room: Float

            when (mode) {
                EightD.OUTSIDE -> {
                    // A source in front and slightly away: a pre-delayed room,
                    // softened highs, and a narrower image than the rest.
                    preDelay[preDelayPosition] = mid
                    val delayed = preDelay[(preDelayPosition + 1) % preDelay.size]
                    preDelayPosition = (preDelayPosition + 1) % preDelay.size
                    voiceA.process(mid * 0.8f, side, 0f, 0.25f, 0.45f, 0.2f)
                    outLeft = voiceA.outLeft
                    outRight = voiceA.outRight
                    val input = delayed * 0.5f
                    var leftRoom = 0f
                    var rightRoom = 0f
                    for (comb in combsLeft) leftRoom += comb.process(input * 0.25f)
                    for (comb in combsRight) rightRoom += comb.process(input * 0.25f)
                    outLeft += leftRoom * wet * 3.2f
                    outRight += rightRoom * wet * 3.2f
                    room = 0f
                }
                EightD.AROUND -> {
                    val angle = 2.0 * PI * seconds / 6.0
                    val pan = sin(angle).toFloat()
                    val behind = max(0f, -cos(angle).toFloat())
                    voiceA.process(mid, side, pan, behind, 0.25f)
                    outLeft = voiceA.outLeft
                    outRight = voiceA.outRight
                    room = wet * (0.8f + 1.6f * behind)
                }
                EightD.BEHIND -> {
                    // Parked behind the head with a slow sway, so it stays
                    // behind rather than circling.
                    val pan = (0.2 * sin(2.0 * PI * seconds / 7.0)).toFloat()
                    voiceA.process(mid, side, pan, 1f, 0.15f, 0.09f)
                    outLeft = voiceA.outLeft
                    outRight = voiceA.outRight
                    room = wet * 2.6f
                }
                EightD.EAR -> {
                    // Hard ping-pong between the ears, no front/back colouring.
                    val triangle = (2.0 / PI * kotlin.math.asin(sin(2.0 * PI * seconds / 4.0))).toFloat()
                    voiceA.process(mid, side * 0.5f, triangle, 0f, 0.1f)
                    outLeft = voiceA.outLeft * 1.1f
                    outRight = voiceA.outRight * 1.1f
                    room = 0f
                }
                else -> {
                    // Surround: the bass stays centred, the mids circle one way
                    // and the highs the other, and the sides are decorrelated.
                    val low = splitLow[1].process(splitLow[0].process(mid))
                    val high = mid - low
                    val first = 2.0 * PI * seconds / 7.0
                    val second = -2.0 * PI * seconds / 4.5 + 2.0
                    voiceA.process(high * 0.65f, 0f, sin(first).toFloat(), max(0f, -cos(first).toFloat()), 0f)
                    voiceB.process(high * 0.65f, 0f, sin(second).toFloat(), max(0f, -cos(second).toFloat()), 0f)
                    val spread = decorrelation.process(side) * 1.1f
                    outLeft = voiceA.outLeft + voiceB.outLeft + low * 0.9f + spread * 0.6f
                    outRight = voiceA.outRight + voiceB.outRight + low * 0.9f - spread * 0.6f
                    room = wet * 2.2f
                }
            }

            if (room > 0f) {
                val input = (outLeft + outRight) * 0.5f * 0.25f
                var leftRoom = 0f
                var rightRoom = 0f
                for (comb in combsLeft) leftRoom += comb.process(input)
                for (comb in combsRight) rightRoom += comb.process(input)
                for (allpass in allpassLeft) leftRoom = allpass.process(leftRoom)
                for (allpass in allpassRight) rightRoom = allpass.process(rightRoom)
                outLeft = outLeft * 1.1f + leftRoom * room
                outRight = outRight * 1.1f + rightRoom * room
            }

            // A NaN or an infinity from a pathological input would poison the
            // reverb's feedback buffers for the rest of the track.
            samples[2 * frame] = if (outLeft.isFinite()) outLeft else 0f
            samples[2 * frame + 1] = if (outRight.isFinite()) outRight else 0f
        }
    }

    fun reset() {
        voiceA.reset()
        voiceB.reset()
        voiceC.reset()
        decorrelation.reset()
        for (comb in combsLeft) comb.reset()
        for (comb in combsRight) comb.reset()
        for (allpass in allpassLeft) allpass.reset()
        for (allpass in allpassRight) allpass.reset()
        preDelay.fill(0f)
        preDelayPosition = 0
        time = 0
    }
}
