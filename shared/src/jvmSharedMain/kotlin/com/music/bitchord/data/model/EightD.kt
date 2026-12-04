package com.music.bitchord.data.model

/**
 * 8D audio's five modes, and off.
 *
 * The numbers are what `AppSettings.eightDMode` stores and what the audio
 * engine switches on, so they are stable: adding a mode appends to this list.
 */
object EightD {
    /** No 8D. */
    const val OFF = -1

    /** A source parked in front and a little away, in a room. */
    const val OUTSIDE = 0

    /** Circling the head, one turn every six seconds. */
    const val AROUND = 1

    /** Behind the head, swaying slowly. */
    const val BEHIND = 2

    /** Hard left-right ping-pong between the ears. */
    const val EAR = 3

    /** Full surround: bass centred, mids and highs circling opposite ways. */
    const val SURROUND = 4

    const val COUNT = 5

    fun isMode(value: Int): Boolean = value in 0 until COUNT
}
