package sr.app.mylenses.ui.motion

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.view.Surface
import android.view.View

internal fun interface TiltSource {
    fun listen(deliver: (Tilt) -> Unit): (() -> Unit)?
}

internal class PhoneTilt(private val view: View) : TiltSource {
    private val manager = view.context.applicationContext.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    private val sensor = manager?.getDefaultSensor(Sensor.TYPE_GRAVITY)
        ?: manager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    val available get() = sensor != null

    override fun listen(deliver: (Tilt) -> Unit): (() -> Unit)? {
        val service = manager ?: return null
        val input = sensor ?: return null
        val filter = GravityFilter(input.type == Sensor.TYPE_ACCELEROMETER)
        val listener = object : SensorEventListener {
            override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) = Unit

            override fun onSensorChanged(event: SensorEvent) {
                val rotation = view.display?.rotation ?: Surface.ROTATION_0
                val values = event.values
                deliver(filter.sample(values[0], values[1], values[2], rotation))
            }
        }
        // A 20 Hz request is sufficient for the slow input. Drawing uses the latest sample.
        if (!service.registerListener(listener, input, 50_000)) return null
        return { service.unregisterListener(listener) }
    }
}
