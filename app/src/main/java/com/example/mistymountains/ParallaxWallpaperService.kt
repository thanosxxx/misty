package com.example.mistymountains

import android.content.Context
import android.graphics.Canvas
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Handler
import android.os.Looper
import android.service.wallpaper.WallpaperService
import android.view.SurfaceHolder

class ParallaxWallpaperService : WallpaperService() {

    override fun onCreateEngine(): Engine = NativeParallaxEngine()

    inner class NativeParallaxEngine : Engine(), SensorEventListener {
        private var renderer: ParallaxRenderer? = null
        private val handler = Handler(Looper.getMainLooper())
        private var visible = false
        private var sensorManager: SensorManager? = null
        private var accelSensor: Sensor? = null

        private val frameRunnable = object : Runnable {
            override fun run() {
                drawFrame()
                if (visible) {
                    handler.postDelayed(this, 16)
                }
            }
        }

        override fun onCreate(surfaceHolder: SurfaceHolder?) {
            super.onCreate(surfaceHolder)
            renderer = ParallaxRenderer(this@ParallaxWallpaperService)
            sensorManager = getSystemService(Context.SENSOR_SERVICE) as? SensorManager
            accelSensor = sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        }

        override fun onVisibilityChanged(visible: Boolean) {
            this.visible = visible
            if (visible) {
                accelSensor?.let {
                    sensorManager?.registerListener(this, it, SensorManager.SENSOR_DELAY_UI)
                }
                handler.post(frameRunnable)
            } else {
                sensorManager?.unregisterListener(this)
                handler.removeCallbacks(frameRunnable)
            }
        }

        override fun onOffsetsChanged(
            xOffset: Float, yOffset: Float,
            xOffsetStep: Float, yOffsetStep: Float,
            xPixelOffset: Int, yPixelOffset: Int
        ) {
            renderer?.swipeOffset = xOffset
        }

        override fun onSensorChanged(event: SensorEvent?) {
            val x = event?.values?.getOrNull(0) ?: return
            val normalized = (-x / 6.0f).coerceIn(-1f, 1f)
            renderer?.let {
                it.tiltX = it.tiltX * 0.85f + normalized * 0.15f
            }
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

        private fun drawFrame() {
            val holder = surfaceHolder ?: return
            var canvas: Canvas? = null
            try {
                canvas = holder.lockCanvas()
                if (canvas != null) {
                    renderer?.draw(canvas, canvas.width, canvas.height, autoDrift = false)
                }
            } catch (_: Exception) {
            } finally {
                if (canvas != null) {
                    try { holder.unlockCanvasAndPost(canvas) } catch (_: Exception) {}
                }
            }
        }

        override fun onDestroy() {
            visible = false
            handler.removeCallbacks(frameRunnable)
            sensorManager?.unregisterListener(this)
            renderer?.release()
            renderer = null
            super.onDestroy()
        }
    }
}
