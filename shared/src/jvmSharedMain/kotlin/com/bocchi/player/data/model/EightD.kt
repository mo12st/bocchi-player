package com.bocchi.player.data.model

/**
 * 8D audio's modes, and off.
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

    /** Front, up over the head, behind, and back underneath. */
    const val ARC = 5

    /** A figure eight through the front and the back of the head. */
    const val FIGURE_EIGHT = 6

    /** A slow, uneven wander, the way someone moves about a room. */
    const val DRIFT = 7

    /**
     * 360: the source stands still in the room and the phone's own rotation is
     * the listener's head. Turning the phone turns the head, so the sound stays
     * where it was put instead of following the screen — the way a pair of 360
     * headphones behaves. The only mode whose direction comes from outside the
     * engine; see HeadTracker.
     */
    const val SPATIAL_360 = 8

    const val COUNT = 9

    fun isMode(value: Int): Boolean = value in 0 until COUNT
}
