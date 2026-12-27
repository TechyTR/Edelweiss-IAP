package com.nevruz.edelweiss.iap.core.sensor

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import kotlin.math.abs
import kotlin.math.sqrt

/** In-memory sensor evidence aligned to camera timestamps; raw samples are never persisted. */
data class SensorFusionSnapshot(
    val timestampNanos: Long,
    val rotationMatrix: FloatArray?,
    val orientationRadians: FloatArray?,
    val angularVelocityRadPerSec: Float,
    val accelerationMagnitude: Float,
    val linearAccelerationMagnitude: Float,
    val ambientLux: Float?,
    val proximityCm: Float?,
    val sampleAgeMs: Long,
    val gyroSampleAgeMs: Long,
    val accelerationSampleAgeMs: Long,
    val linearAccelerationSampleAgeMs: Long,
    val lightSampleAgeMs: Long,
    val proximitySampleAgeMs: Long,
    val rotationSampleAgeMs: Long,
    val rotationTimestampNanos: Long
) {
    val isFresh: Boolean get() = sampleAgeMs in 0L..250L
    val isMoving: Boolean get() =
        (gyroSampleAgeMs in 0L..250L && angularVelocityRadPerSec >= 1.35f) ||
            (linearAccelerationSampleAgeMs in 0L..250L && linearAccelerationMagnitude >= 2.8f)
    val isNearObject: Boolean get() =
        proximitySampleAgeMs in 0L..2_000L && proximityCm != null && proximityCm < 4.5f

    fun qualityMultiplier(): Float {
        if (!isFresh) return 0.82f
        var quality = 1f
        if (lightSampleAgeMs in 0L..10_000L && ambientLux != null && ambientLux < 8f) quality *= 0.72f
        if (isNearObject) quality *= 0.82f
        if (isMoving) quality *= 0.68f
        return quality
    }
}

class SensorFusionController(context: Context) : SensorEventListener, AutoCloseable {
    private val manager = context.applicationContext.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val rotationSensor = manager.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)
        ?: manager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
    private val gyroSensor = manager.getDefaultSensor(Sensor.TYPE_GYROSCOPE)
    private val accelerometer = manager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private val linearAccelerationSensor = manager.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION)
    private val lightSensor = manager.getDefaultSensor(Sensor.TYPE_LIGHT)
    private val proximitySensor = manager.getDefaultSensor(Sensor.TYPE_PROXIMITY)

    @Volatile private var rotation: FloatArray? = null
    @Volatile private var orientation: FloatArray? = null
    @Volatile private var gyroMagnitude = 0f
    @Volatile private var accelerationMagnitude = SensorManager.GRAVITY_EARTH
    @Volatile private var linearAccelerationMagnitude = 0f
    @Volatile private var lux: Float? = null
    @Volatile private var proximity: Float? = null
    @Volatile private var lastTimestampNanos = 0L
    @Volatile private var rotationTimestampNanos = 0L
    @Volatile private var gyroTimestampNanos = 0L
    @Volatile private var accelerationTimestampNanos = 0L
    @Volatile private var linearAccelerationTimestampNanos = 0L
    @Volatile private var lightTimestampNanos = 0L
    @Volatile private var proximityTimestampNanos = 0L
    @Volatile private var registered = false
    private var sensorThread: HandlerThread? = null

    @Synchronized
    fun start() {
        if (registered) return
        val thread = HandlerThread("IAP-SensorFusion").apply { start() }
        val handler = Handler(thread.looper)
        var any = false
        listOfNotNull(rotationSensor, gyroSensor, accelerometer, linearAccelerationSensor, lightSensor, proximitySensor)
            .distinctBy { it.type }
            .forEach { sensor ->
                any = manager.registerListener(this, sensor, SensorManager.SENSOR_DELAY_GAME, handler) || any
            }
        if (any) {
            sensorThread = thread
            registered = true
        } else {
            thread.quitSafely()
        }
    }

    @Synchronized
    fun stop() {
        if (!registered) return
        manager.unregisterListener(this)
        registered = false
        sensorThread?.quitSafely()
        sensorThread = null
        lastTimestampNanos = 0L
        rotationTimestampNanos = 0L
        gyroTimestampNanos = 0L
        accelerationTimestampNanos = 0L
        linearAccelerationTimestampNanos = 0L
        lightTimestampNanos = 0L
        proximityTimestampNanos = 0L
        gyroMagnitude = 0f
        accelerationMagnitude = SensorManager.GRAVITY_EARTH
        linearAccelerationMagnitude = 0f
        lux = null
        proximity = null
        rotation = null
        orientation = null
    }

    fun snapshot(atNanos: Long = SystemClock.elapsedRealtimeNanos()): SensorFusionSnapshot {
        val sampleTime = lastTimestampNanos
        return SensorFusionSnapshot(
            timestampNanos = sampleTime,
            rotationMatrix = rotation?.copyOf(),
            orientationRadians = orientation?.copyOf(),
            angularVelocityRadPerSec = gyroMagnitude,
            accelerationMagnitude = accelerationMagnitude,
            linearAccelerationMagnitude = linearAccelerationMagnitude,
            ambientLux = lux,
            proximityCm = proximity,
            sampleAgeMs = sampleAge(sampleTime, atNanos),
            gyroSampleAgeMs = sampleAge(gyroTimestampNanos, atNanos),
            accelerationSampleAgeMs = sampleAge(accelerationTimestampNanos, atNanos),
            linearAccelerationSampleAgeMs = sampleAge(linearAccelerationTimestampNanos, atNanos),
            lightSampleAgeMs = sampleAge(lightTimestampNanos, atNanos),
            proximitySampleAgeMs = sampleAge(proximityTimestampNanos, atNanos),
            rotationSampleAgeMs = sampleAge(rotationTimestampNanos, atNanos),
            rotationTimestampNanos = rotationTimestampNanos
        )
    }

    private fun sampleAge(eventTime: Long, now: Long): Long =
        if (eventTime <= 0L || now < eventTime) Long.MAX_VALUE
        else (now - eventTime) / 1_000_000L

    override fun onSensorChanged(event: SensorEvent) {
        val values = event.values
        when (event.sensor.type) {
            Sensor.TYPE_GAME_ROTATION_VECTOR, Sensor.TYPE_ROTATION_VECTOR -> {
                rotationTimestampNanos = event.timestamp
                val matrix = FloatArray(9)
                SensorManager.getRotationMatrixFromVector(matrix, values)
                val angles = FloatArray(3)
                SensorManager.getOrientation(matrix, angles)
                rotation = matrix
                orientation = angles
            }
            Sensor.TYPE_GYROSCOPE -> {
                gyroTimestampNanos = event.timestamp
                if (values.size >= 3) {
                    gyroMagnitude = sqrt(values[0] * values[0] + values[1] * values[1] + values[2] * values[2])
                }
            }
            Sensor.TYPE_ACCELEROMETER -> {
                accelerationTimestampNanos = event.timestamp
                if (values.size >= 3) {
                    accelerationMagnitude = sqrt(values[0] * values[0] + values[1] * values[1] + values[2] * values[2])
                }
            }
            Sensor.TYPE_LINEAR_ACCELERATION -> {
                linearAccelerationTimestampNanos = event.timestamp
                if (values.size >= 3) {
                    linearAccelerationMagnitude = sqrt(
                        values[0] * values[0] + values[1] * values[1] + values[2] * values[2]
                    )
                }
            }
            Sensor.TYPE_LIGHT -> {
                lightTimestampNanos = event.timestamp
                lux = values.firstOrNull()?.coerceAtLeast(0f)
            }
            Sensor.TYPE_PROXIMITY -> {
                proximityTimestampNanos = event.timestamp
                proximity = values.firstOrNull()?.coerceAtLeast(0f)
            }
        }
        lastTimestampNanos = maxOf(lastTimestampNanos, event.timestamp)
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    override fun close() = stop()
}
