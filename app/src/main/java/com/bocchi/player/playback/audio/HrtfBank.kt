package com.bocchi.player.playback.audio

import android.content.res.AssetManager
import kotlin.math.roundToInt

/**
 * The head-related impulse responses the 8D engine places a source with.
 *
 * Measured, not modelled: these are the MIT Media Lab's KEMAR dummy-head
 * measurements (Bill Gardner and Keith Martin, 1994), whose terms are that the
 * data may be used freely provided the authors are cited — the citation lives
 * on the app's licences page. Every direction in the set carries what a real
 * head does to a sound: the near ear hears it sooner, the far ear hears it
 * quieter and duller, and the folds of the pinna notch it differently depending
 * on where it comes from. That last part is the one a pan control cannot
 * imitate, and it is most of why a convolved source sounds like it is in a room
 * and a panned one sounds like it is in your ears.
 *
 * The set ships as one binary asset, 256 taps an ear at the 44.1 kHz it was
 * measured at, and is resampled once per stream rate when a player needs it.
 * 256 taps is about 5.8 ms: long enough for the whole pinna response, short
 * enough to convolve directly on a phone CPU without an FFT.
 */
object HrtfBank {

    /** Asset path, inside `assets/`. */
    private const val ASSET = "spatial/kemar_hrtf.bin"

    private const val MAGIC = "BHR1"

    @Volatile
    private var cached: Bank? = null

    @Volatile
    private var failed = false

    /** Assets remembered by [warm], so an audio processor needs no Context. */
    @Volatile
    private var manager: AssetManager? = null

    /** Resampled copies, one per stream rate seen. */
    private val byRate = HashMap<Int, Bank>()

    /** Called once at app start: the processors run on the audio thread and have no Context. */
    fun warm(assets: AssetManager) {
        manager = assets
    }

    /** The set at [sampleRate], from the assets [warm] remembered. */
    fun at(sampleRate: Int): Bank? = manager?.let { at(it, sampleRate) }

    /**
     * The set at [sampleRate], resampled if the stream is not the 44.1 kHz the
     * measurements were taken at. Null when the asset is missing or unreadable,
     * which the caller treats as "no 8D" rather than as an error: a build
     * without the asset should still play music.
     */
    fun at(assets: AssetManager, sampleRate: Int): Bank? {
        if (failed) return null
        val source = cached ?: load(assets)?.also { cached = it } ?: run {
            failed = true
            return null
        }
        if (source.sampleRate == sampleRate) return source
        synchronized(byRate) {
            byRate[sampleRate]?.let { return it }
            val fresh = resampled(source, sampleRate)
            byRate[sampleRate] = fresh
            return fresh
        }
    }

    private fun load(assets: AssetManager): Bank? = runCatching {
        val bytes = assets.open(ASSET).use { it.readBytes() }
        if (bytes.size < 20 || String(bytes, 0, 4, Charsets.US_ASCII) != MAGIC) return null
        val header = java.nio.ByteBuffer.wrap(bytes, 4, 16).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        // Read by absolute index: the buffer's own position is irrelevant here.
        val sampleRate = header.getInt(0)
        val taps = header.getInt(4)
        val count = header.getInt(8)
        val onset = header.getInt(12)
        val expected = 20 + count * (4 + taps * 4)
        if (taps <= 0 || count <= 0 || bytes.size < expected) return null
        val directions = ArrayList<Direction>(count)
        var offset = 20
        repeat(count) {
            val elevation = readShort(bytes, offset)
            val azimuth = readShort(bytes, offset + 2)
            offset += 4
            val left = FloatArray(taps)
            val right = FloatArray(taps)
            for (i in 0 until taps) {
                left[i] = readShort(bytes, offset) / 32768f
                offset += 2
            }
            for (i in 0 until taps) {
                right[i] = readShort(bytes, offset) / 32768f
                offset += 2
            }
            directions += Direction(elevation, azimuth, left, right)
        }
        Bank(sampleRate, taps, onset, normalized(directions, taps))
    }.getOrNull()

    /**
     * One polarity, one loudness, for every direction in the set.
     *
     * Two things in the measurements as shipped were wrong for the engine that
     * blends them. Their polarity was not consistent — 98 of the 168 directions
     * had their first arrival negative — so blending two neighbouring
     * directions could partly cancel instead of crossfading, which is heard as
     * a hollow dip in the image as the source passes. And their total energy
     * varied by 7.5 dB from direction to direction, so the loudness of the
     * effect swung with the movement rather than only its position.
     *
     * Flipping each response to a positive first arrival fixes the first, and
     * scaling each *pair* to unit energy fixes the second while leaving the
     * left/right balance — the interaural level difference, which is the cue
     * that tells you where the sound is — exactly as measured.
     */
    private fun normalized(directions: List<Direction>, taps: Int): List<Direction> =
        directions.map { direction ->
            val left = direction.left
            val right = direction.right
            var index = 0
            var peak = 0f
            var inLeft = true
            for (i in 0 until taps) {
                val magnitude = kotlin.math.abs(left[i])
                if (magnitude > peak) {
                    peak = magnitude
                    index = i
                    inLeft = true
                }
            }
            for (i in 0 until taps) {
                val magnitude = kotlin.math.abs(right[i])
                if (magnitude > peak) {
                    peak = magnitude
                    index = i
                    inLeft = false
                }
            }
            val sign = if ((if (inLeft) left[index] else right[index]) >= 0f) 1f else -1f
            var energy = 0.0
            for (i in 0 until taps) {
                energy += left[i] * left[i] + right[i] * right[i]
            }
            val scale = if (energy > 0.0) (sign / kotlin.math.sqrt(energy)).toFloat() else 0f
            Direction(
                direction.elevation,
                direction.azimuth,
                FloatArray(taps) { left[it] * scale },
                FloatArray(taps) { right[it] * scale },
            )
        }

    private fun readShort(bytes: ByteArray, at: Int): Int =
        ((bytes[at].toInt() and 0xFF) or (bytes[at + 1].toInt() shl 8)).let {
            if (it >= 0x8000) it - 0x10000 else it
        }

    /**
     * The same set at another rate, by linear interpolation of each impulse
     * response. Crude next to a proper resampler, and good enough: what must
     * survive is where the first arrival sits and where the notches fall, both
     * of which a straight interpolation of a 5.8 ms response keeps to within a
     * fraction of a sample.
     */
    private fun resampled(source: Bank, sampleRate: Int): Bank {
        val ratio = sampleRate.toDouble() / source.sampleRate
        val taps = (source.taps * ratio).roundToInt()
        val directions = source.directions.map { direction ->
            Direction(
                direction.elevation,
                direction.azimuth,
                resample(direction.left, taps, ratio),
                resample(direction.right, taps, ratio),
            )
        }
        return Bank(sampleRate, taps, (source.onset * ratio).roundToInt(), directions)
    }

    private fun resample(input: FloatArray, taps: Int, ratio: Double): FloatArray {
        val out = FloatArray(taps)
        for (i in 0 until taps) {
            val at = i / ratio
            val whole = at.toInt()
            val fraction = (at - whole).toFloat()
            val a = input.getOrElse(whole) { 0f }
            val b = input.getOrElse(whole + 1) { 0f }
            out[i] = a + (b - a) * fraction
        }
        return out
    }

    /** One measured direction: the two ears' impulse responses. */
    class Direction(
        val elevation: Int,
        val azimuth: Int,
        val left: FloatArray,
        val right: FloatArray,
    )

    /** The whole set, at one sample rate. */
    class Bank(
        val sampleRate: Int,
        val taps: Int,
        val onset: Int,
        val directions: List<Direction>,
    ) {
        /** Elevations present, ascending. */
        val elevations: IntArray = directions.map { it.elevation }.distinct().sorted().toIntArray()

        /** Azimuths present, ascending, 0..355. */
        val azimuths: IntArray = directions.map { it.azimuth }.distinct().sorted().toIntArray()

        private val byKey: Map<Long, Direction> = directions.associateBy { key(it.elevation, it.azimuth) }

        fun direction(elevation: Int, azimuth: Int): Direction? =
            byKey[key(elevation, azimuth)]

        private fun key(elevation: Int, azimuth: Int): Long =
            (elevation.toLong() shl 32) or (azimuth.toLong() and 0xFFFFFFFFL)
    }
}
