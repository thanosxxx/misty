package com.example.mistymountains

import android.graphics.Canvas
import android.service.wallpaper.WallpaperService
import android.view.Choreographer
import android.view.MotionEvent
import android.view.SurfaceHolder
import kotlin.math.abs

class ParallaxWallpaperService : WallpaperService() {

    override fun onCreateEngine(): Engine = ActiveParallaxEngine()

    inner class ActiveParallaxEngine : Engine(), Choreographer.FrameCallback {
        private var renderer: ParallaxRenderer? = null
        private val choreographer = Choreographer.getInstance()
        private var visible = false
        private var frameScheduled = false

        private var downX = 0f
        private var downY = 0f
        private var lastX = 0f
        private var gestureCommitted = false
        private var swipeOffset = 0f
        private var lastValidLauncherOffset = 0.5f

        override fun onCreate(surfaceHolder: SurfaceHolder?) {
            super.onCreate(surfaceHolder)
            setTouchEventsEnabled(true)
            // Keep audio muted by default on home screen wallpaper unless enabled in sandbox
            renderer = ParallaxRenderer(this@ParallaxWallpaperService, enableAudio = false)
            WeatherRepository.refreshIfStale(this@ParallaxWallpaperService, force = false)
        }

        override fun onVisibilityChanged(visible: Boolean) {
            this.visible = visible
            if (visible) {
                WeatherRepository.refreshIfStale(this@ParallaxWallpaperService, force = false)
                requestNextFrame()
            } else {
                choreographer.removeFrameCallback(this)
                frameScheduled = false
            }
        }

        override fun onSurfaceChanged(holder: SurfaceHolder?, format: Int, width: Int, height: Int) {
            super.onSurfaceChanged(holder, format, width, height)
            requestNextFrame()
        }

        override fun onOffsetsChanged(
            xOffset: Float, yOffset: Float,
            xOffsetStep: Float, yOffsetStep: Float,
            xPixelOffset: Int, yPixelOffset: Int
        ) {
            if (abs(xOffset - lastValidLauncherOffset) > 0.01f && xOffsetStep > 0f && xOffsetStep < 1f) {
                lastValidLauncherOffset = xOffset
                swipeOffset = ((xOffset - 0.5f) * 2f).coerceIn(-1f, 1f)
                renderer?.targetOffset = swipeOffset
            }
        }

        override fun onTouchEvent(event: MotionEvent?) {
            super.onTouchEvent(event)
            if (event == null) return

            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.x
                    downY = event.y
                    lastX = event.x
                    gestureCommitted = false
                }
                MotionEvent.ACTION_MOVE -> {
                    val totalDx = event.x - downX
                    val totalDy = event.y - downY
                    val stepDx = event.x - lastX
                    lastX = event.x

                    if (!gestureCommitted && abs(totalDx) > 12f && abs(totalDx) > abs(totalDy) * 1.1f) {
                        gestureCommitted = true
                        val direction = if (totalDx < 0f) 1f else -1f
                        swipeOffset = (swipeOffset + direction * 0.48f).coerceIn(-1f, 1f)
                        renderer?.targetOffset = swipeOffset
                    } else if (gestureCommitted) {
                        val width = surfaceHolder?.surfaceFrame?.width()?.takeIf { it > 0 } ?: 1080
                        swipeOffset = (swipeOffset - (stepDx / (width * 0.75f))).coerceIn(-1f, 1f)
                        renderer?.targetOffset = swipeOffset
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (!gestureCommitted) {
                        val totalDx = event.x - downX
                        val totalDy = event.y - downY
                        if (abs(totalDx) > 8f && abs(totalDx) > abs(totalDy)) {
                            val direction = if (totalDx < 0f) 1f else -1f
                            swipeOffset = (swipeOffset + direction * 0.48f).coerceIn(-1f, 1f)
                            renderer?.targetOffset = swipeOffset
                        }
                    }
                    gestureCommitted = false
                }
            }
        }

        private fun requestNextFrame() {
            if (visible && !frameScheduled) {
                frameScheduled = true
                choreographer.postFrameCallback(this)
            }
        }

        override fun doFrame(frameTimeNanos: Long) {
            frameScheduled = false
            if (!visible) return

            drawFrame()
            requestNextFrame()
        }

        private fun drawFrame() {
            val holder = surfaceHolder ?: return
            var canvas: Canvas? = null
            try {
                canvas = holder.lockHardwareCanvas()
                if (canvas != null) {
                    renderer?.draw(canvas, canvas.width, canvas.height, autoDrift = false)
                }
            } catch (_: Exception) {
                try {
                    canvas = holder.lockCanvas()
                    if (canvas != null) {
                        renderer?.draw(canvas, canvas.width, canvas.height, autoDrift = false)
                    }
                } catch (_: Exception) {}
            } finally {
                if (canvas != null) {
                    try { holder.unlockCanvasAndPost(canvas) } catch (_: Exception) {}
                }
            }
        }

        override fun onDestroy() {
            visible = false
            choreographer.removeFrameCallback(this)
            frameScheduled = false
            renderer?.release()
            renderer = null
            super.onDestroy()
        }
    }
}
