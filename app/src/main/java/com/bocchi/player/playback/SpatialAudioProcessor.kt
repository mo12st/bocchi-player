package com.bocchi.player.playback

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import com.bocchi.player.data.model.EightD
import com.bocchi.player.playback.audio.AudioBlock
import com.bocchi.player.playback.audio.FloatAudioProcessor
import com.bocchi.player.playback.audio.HrtfBank
import com.bocchi.player.playback.audio.HrtfEngine
import com.bocchi.player.playback.audio.PcmBoundary
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Cheap stand-in for "spatial audio": widens the mid/side image and mixes in
 * a short, low-passed cross-feed between channels — the same trick most
 * consumer virtual-surround plugins use. O(1) per sample, no FFT or
 * convolution, so it costs nothing worth measuring on a phone CPU.
 *
 * Exists because the platform [android.media.audiofx.Virtualizer] produced no
 * audible difference on the reference device — likely swallowed by the OEM's
 * own audio effect chain — so this runs inside ExoPlayer's own audio
 * processor pipeline instead, where nothing else can intercept it.
 */
@UnstableApi
class SpatialAudioProcessor : BaseAudioProcessor() {

    @Volatile
    var enabled: Boolean = false

    /**
     * The 8D mode in force, one of [EightD]'s constants, or [EightD.OFF].
     *
     * Separate from [enabled] on purpose: [enabled] is the plain stereo
     * widener, and 8D replaces it with a moving source rather than adding to
     * it. Only one of the two shapes the block at a time.
     */
    @Volatile
    var eightDMode: Int = EightD.OFF
        set(value) {
            if (field == value) return
            field = value
            // A new mode starts from silence: carrying the last mode's reverb
            // tails and delay lines into it would sound like a glitch.
            engine = null
            hrtf = null
        }

    /**
     * Where the listener's head is, in degrees, while 360 is the mode. Written
     * from the sensor thread and read on the audio thread; null when nothing is
     * tracking, which holds the source in front.
     */
    @Volatile
    var headYaw: Float? = null

    /** Whether either shape of this processor is doing anything to the block. */
    /** Named away from isActive: the AudioProcessor base class already has one. */
    val shapesOutput: Boolean get() = enabled || EightD.isMode(eightDMode)

    private var engine: EightDEngine? = null
    private var engineMode: Int = EightD.OFF

    /** The convolution engine, when the measured responses are available. */
    private var hrtf: HrtfEngine? = null
    private var hrtfMode: Int = EightD.OFF
    private var eightDScratch: AudioBlock? = null

    /** How much wider the stereo image gets. 1.0 = untouched. */
    private val widthGain = 2.5f

    /** Makeup attenuation after widening, so the wider side energy doesn't clip. */
    private val outputGain = 0.82f

    /** How much of the delayed, low-passed opposite channel gets mixed back in. */
    private val crossfeedGain = 0.2f

    /** One-pole lowpass factor applied to the cross-fed signal — dulls it, like a far ear would. */
    private val lowpassCoeff = 0.3f

    private var sampleRate: Int = 0
    private var channelCount: Int = 0

    private var delayLeft = FloatArray(0)
    private var delayRight = FloatArray(0)
    private var delayIndex = 0
    private var lowpassLeft = 0f
    private var lowpassRight = 0f
    private val limiter = PeakLimiter()

    /**
     * Configures the Float32 DSP engine for [sampleRate] and [channelCount].
     */
    fun configure(sampleRate: Int, channelCount: Int) {
        this.sampleRate = sampleRate
        this.channelCount = channelCount
        limiter.configure(sampleRate)
        // Load and resample the head responses here, off the audio thread, so
        // the first 8D block does not pay for it mid-song.
        if (channelCount == 2 && sampleRate > 0) HrtfBank.at(sampleRate)
        if (channelCount != 2 || sampleRate <= 0) {
            delayLeft = FloatArray(0)
            delayRight = FloatArray(0)
            delayIndex = 0
            lowpassLeft = 0f
            lowpassRight = 0f
            return
        }
        val delaySamples = (sampleRate * DELAY_MS / 1000f)
            .roundToInt()
            .coerceAtLeast(1)
        if (delayLeft.size != delaySamples) {
            delayLeft = FloatArray(delaySamples)
            delayRight = FloatArray(delaySamples)
        }
        onFlush()
    }

    /**
     * Processes interleaved Float32 audio samples in [block] in-place.
     * Preserves dynamic headroom without clamping to [-1.0f, +1.0f].
     */
    fun process(block: AudioBlock) {
        if (block.frameCount == 0) return
        if (block.channelCount != 2) return // Both shapes need a left and a right
        val eightD = eightDMode
        if (EightD.isMode(eightD)) {
            // Measured head responses first: they are what puts the source in a
            // room instead of panning it between the ears.
            val bank = HrtfBank.at(sampleRate)
            if (bank != null) {
                if (hrtf == null || hrtfMode != eightD) {
                    hrtf = HrtfEngine(bank, eightD, sampleRate)
                    hrtfMode = eightD
                    engine = null
                }
                hrtf?.headAzimuth = headYaw
                hrtf?.process(block)
                return
            }
            // Nothing measured to convolve with: the panning engine still runs,
            // so a build without the responses still has 8D.
            if (engine == null || engineMode != eightD) {
                engine = EightDEngine(sampleRate, eightD)
                engineMode = eightD
            }
            engine?.process(block)
            return
        }
        if (!enabled) return

        val delaySize = delayLeft.size
        if (delaySize == 0) return

        val totalSamples = block.frameCount * 2
        var idx = 0
        var dIdx = delayIndex
        var lpL = lowpassLeft
        var lpR = lowpassRight

        while (idx < totalSamples) {
            val left = block.samples[idx]
            val right = block.samples[idx + 1]

            val mid = (left + right) * 0.5f
            val side = (left - right) * 0.5f * widthGain
            var widenedLeft = mid + side
            var widenedRight = mid - side

            val delayedRight = delayRight[dIdx]
            val delayedLeft = delayLeft[dIdx]
            lpL += lowpassCoeff * (delayedRight - lpL)
            lpR += lowpassCoeff * (delayedLeft - lpR)
            widenedLeft += lpL * crossfeedGain
            widenedRight += lpR * crossfeedGain

            delayLeft[dIdx] = left
            delayRight[dIdx] = right
            dIdx = (dIdx + 1) % delaySize

            // Headroom is preserved: no clamping to [-1.0f, +1.0f]
            block.samples[idx] = widenedLeft * outputGain
            block.samples[idx + 1] = widenedRight * outputGain
            idx += 2
        }

        delayIndex = dIdx
        lowpassLeft = lpL
        lowpassRight = lpR
    }

    /**
     * Stereo 16-bit only: the widening is written in terms of a left and a
     * right sample, and there is no mid/side of a mono voice note or of a 5.1
     * mix to widen.
     *
     * Bowing out with [AudioProcessor.AudioFormat.NOT_SET] rather than an
     * [AudioProcessor.UnhandledAudioFormatException] is what keeps those
     * tracks playable at all.
     * [DefaultAudioSink][androidx.media3.exoplayer.audio.DefaultAudioSink]
     * configures every processor in its chain whether or not the effect is
     * switched on, and a throw from any
     * of them fails the whole sink — the renderer dies with
     * "MediaCodecAudioRenderer error" before a sample is written. NOT_SET
     * means "inactive for this format" and the chain routes around this
     * processor instead.
     *
     * Nothing from YouTube is anything but stereo, so this only ever showed
     * itself on files from the device: every mono or multichannel track in the
     * local library failed to play while downloads were fine.
     */
    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT || inputAudioFormat.channelCount != 2) {
            return AudioProcessor.AudioFormat.NOT_SET
        }
        configure(inputAudioFormat.sampleRate, inputAudioFormat.channelCount)
        return inputAudioFormat
    }

    override fun onFlush() {
        engine?.reset()
        hrtf?.reset()
        delayLeft.fill(0f)
        delayRight.fill(0f)
        delayIndex = 0
        lowpassLeft = 0f
        lowpassRight = 0f
        limiter.reset()
    }

    override fun onReset() {
        engine = null
        engineMode = EightD.OFF
        hrtf = null
        hrtfMode = EightD.OFF
        delayLeft = FloatArray(0)
        delayRight = FloatArray(0)
        delayIndex = 0
        lowpassLeft = 0f
        lowpassRight = 0f
        channelCount = 0
        sampleRate = 0
        limiter.reset()
    }

    override fun queueInput(inputBuffer: java.nio.ByteBuffer) {
        val frameCount = inputBuffer.remaining() / BYTES_PER_FRAME
        if (frameCount == 0) return
        val outputBuffer = replaceOutputBuffer(frameCount * BYTES_PER_FRAME)

        val eightD = eightDMode
        if (EightD.isMode(eightD)) {
            if (engine == null || engineMode != eightD) {
                engine = EightDEngine(inputAudioFormatSampleRate(), eightD)
                engineMode = eightD
            }
            inputBuffer.order(ByteOrder.nativeOrder())
            // Reused across calls: the audio thread must not allocate per buffer.
            val block = eightDScratch?.takeIf { it.capacityFrames >= frameCount }
                ?: AudioBlock(channelCount = 2, capacityFrames = frameCount).also { eightDScratch = it }
            for (i in 0 until frameCount * 2) block.samples[i] = inputBuffer.short / 32768f
            block.setFrameCount(frameCount)
            engine?.process(block)
            outputBuffer.order(ByteOrder.nativeOrder())
            for (i in 0 until frameCount * 2) {
                outputBuffer.putShort(PcmBoundary.clamp16FromFloat(block.samples[i]))
            }
            outputBuffer.flip()
            return
        }

        if (!enabled) {
            outputBuffer.put(inputBuffer)
            outputBuffer.flip()
            return
        }

        inputBuffer.order(ByteOrder.nativeOrder())
        outputBuffer.order(ByteOrder.nativeOrder())

        val delaySize = delayLeft.size
        if (delaySize == 0) {
            outputBuffer.put(inputBuffer)
            outputBuffer.flip()
            return
        }

        var dIdx = delayIndex
        var lpL = lowpassLeft
        var lpR = lowpassRight
        val invScale = 1.0f / 32768.0f

        repeat(frameCount) {
            val left = inputBuffer.short.toFloat() * invScale
            val right = inputBuffer.short.toFloat() * invScale

            val mid = (left + right) * 0.5f
            val side = (left - right) * 0.5f * widthGain
            var widenedLeft = mid + side
            var widenedRight = mid - side

            val delayedRight = delayRight[dIdx]
            val delayedLeft = delayLeft[dIdx]
            lpL += lowpassCoeff * (delayedRight - lpL)
            lpR += lowpassCoeff * (delayedLeft - lpR)
            widenedLeft += lpL * crossfeedGain
            widenedRight += lpR * crossfeedGain

            delayLeft[dIdx] = left
            delayRight[dIdx] = right
            dIdx = (dIdx + 1) % delaySize

            val scaledLeft = widenedLeft * outputGain
            val scaledRight = widenedRight * outputGain
            val peak = maxOf(abs(scaledLeft), abs(scaledRight))
            val limiterGain = limiter.gainFor(peak)

            outputBuffer.putShort(PcmBoundary.clamp16FromFloat(scaledLeft * limiterGain))
            outputBuffer.putShort(PcmBoundary.clamp16FromFloat(scaledRight * limiterGain))
        }
        delayIndex = dIdx
        lowpassLeft = lpL
        lowpassRight = lpR

        outputBuffer.flip()
    }

    /** The rate the sink was configured with, or a plain 44.1k before that. */
    private fun inputAudioFormatSampleRate(): Int = sampleRate.takeIf { it > 0 } ?: 44_100

    private companion object {
        const val BYTES_PER_FRAME = 4 // stereo, 16-bit
        const val DELAY_MS = 15
    }
}
