package com.bocchi.player.playback.audio

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import kotlin.math.atan2
import kotlin.math.sqrt

/**
 * Which way the phone is facing, for [com.bocchi.player.data.model.EightD.SPATIAL_360].
 *
 * The 8D modes walk a path of their own: the source moves and the listener sits
 * still. 360 is the other way round — the source is fixed in the room and the
 * listener turns, so the angle has to come from the phone itself.
 *
 * The game rotation vector is preferred over the plain one because it is built
 * from the gyroscope and the accelerometer only: no magnetometer, so it does not
 * drift toward a nearby speaker or a car door, and it does not need a compass
 * the phone may not have. Phones without it fall back to the plain rotation
 * vector, and phones with neither report [available] false — the caller says so
 * on screen rather than leaving a mode that silently does nothing.
 *
 * Angles are degrees of yaw about the vertical: 0 is the direction the phone
 * faced when the mode started, positive is turning left. [recentre] forgets
 * that origin, which is what makes the mode start with the sound in front
 * wherever the phone happened to be pointing.
 */
class HeadTracker(context: Context, private val onYaw: (Float) -> Unit) : SensorEventListener {

    private val manager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager

    private val sensor: Sensor? =
        manager?.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)
            ?: manager?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)

    /** False when this phone has no rotation sensor at all. */
    val available: Boolean get() = sensor != null

    private var running = false

    /** The yaw the mode started at, in the sensor's own frame. */
    private var origin = Float.NaN

    /** The last smoothed angle, or NaN before the first fix. */
    private var smoothed = Float.NaN

    fun start() {
        if (running) return
        val sensor = sensor ?: return
        val manager = manager ?: return
        running = true
        manager.registerListener(this, sensor, SensorManager.SENSOR_DELAY_GAME)
    }

    fun stop() {
        if (!running) return
        running = false
        manager?.unregisterListener(this)
    }

    /** Puts the sound back in front of wherever the phone is pointing now. */
    fun recentre() {
        origin = Float.NaN
        smoothed = Float.NaN
    }

    override fun onSensorChanged(event: SensorEvent) {
        val v = event.values
        if (v.size < 3) return
        // The rotation vector as a quaternion; some devices hand back only x, y
        // and z, and w follows from them because the quaternion is unit length.
        val x = v[0]
        val y = v[1]
        val z = v[2]
        val w = if (v.size >= 4) v[3] else sqrt((1f - x * x - y * y - z * z).coerceAtLeast(0f))
        val sinYaw = 2f * (w * z + x * y)
        val cosYaw = 1f - 2f * (y * y + z * z)
        val raw = Math.toDegrees(atan2(sinYaw, cosYaw).toDouble()).toFloat()
        if (origin.isNaN()) {
            origin = raw
            smoothed = 0f
            onYaw(0f)
            return
        }
        // Wrapped to -180..180 so the smoothing never takes the long way round
        // when the angle crosses the back.
        val relative = wrap(raw - origin)
        smoothed = if (smoothed.isNaN()) relative else smoothed + SMOOTHING * wrap(relative - smoothed)
        // The engine wants the source's angle: the head turned one way moves the
        // sound the other, so the sign is flipped here, once.
        onYaw(wrap(-smoothed))
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    private fun wrap(degrees: Float): Float {
        var d = degrees % 360f
        if (d > 180f) d -= 360f
        if (d < -180f) d += 360f
        return d
    }

    private companion object {
        /** Enough to take the jitter out of the sensor, not enough to lag a turn. */
        const val SMOOTHING = 0.18f
    }
}

/** Whether this phone can track a head at all, for the sheet's own wording. */
fun hasRotationSensor(context: Context): Boolean {
    val manager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager ?: return false
    return manager.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR) != null ||
        manager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR) != null
}
