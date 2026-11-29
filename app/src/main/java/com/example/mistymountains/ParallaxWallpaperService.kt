package com.example.mistymountains

import android.graphics.Canvas
import android.service.wallpaper.WallpaperService
import android.view.Choreographer
import android.view.MotionEvent
import android.view.SurfaceHolder

class ParallaxWallpaperService : WallpaperService() {

    override fun onCreateEngine(): Engine = SwipeParallaxEngine()

    inner class SwipeParallaxEngine : Engine(), Choreographer.FrameCallback {
        private var renderer: ParallaxRenderer? = null
        private val choreographer = Choreographer.getInstance()
        private var visible = false
        private var frameScheduled = false

        // Direct touch swipe tracking (works even on 1-page launchers)
        private var lastTouchX = 0f
        private var touchSwipeOffset = 0f
        private var hasLauncherPages = false

        override fun onCreate(surfaceHolder: SurfaceHolder?) {
            super.onCreate(surfaceHolder)
            setTouchEventsEnabled(true)
            renderer = ParallaxRenderer(this@ParallaxWallpaperService)
        }

        override fun onVisibilityChanged(visible: Boolean) {
            this.visible = visible
            if (visible) {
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
            // xOffsetStep > 0 means launcher has multiple home pages
            if (xOffsetStep > 0f && xOffsetStep < 1f) {
                hasLauncherPages = true
                renderer?.targetOffset = (xOffset - 0.5f) * 2f
                requestNextFrame()
            }
        }

        override fun onTouchEvent(event: MotionEvent?) {
            super.onTouchEvent(event)
            if (event == null || hasLauncherPages) return

            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    lastTouchX = event.x
                }
                MotionEvent.ACTION_MOVE -> {
                    val width = surfaceHolder?.surfaceFrame?.width()?.takeIf { it > 0 } ?: 1080
                    val dx = event.x - lastTouchX
                    lastTouchX = event.x
                    // Dragging finger right reveals left scenery (-offset), dragging left reveals right (+offset)
                    touchSwipeOffset = (touchSwipeOffset - (dx / (width * 0.65f))).coerceIn(-1f, 1f)
                    renderer?.targetOffset = touchSwipeOffset
                    requestNextFrame()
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

            val stillMoving = drawFrame()
            if (stillMoving) {
                requestNextFrame()
            }
        }

        private fun drawFrame(): Boolean {
            val holder = surfaceHolder ?: return false
            var canvas: Canvas? = null
            var stillMoving = false
            try {
                // Hardware-accelerated canvas for smooth 60/120Hz GPU rendering
                canvas = holder.lockHardwareCanvas()
                if (canvas != null) {
                    stillMoving = renderer?.draw(canvas, canvas.width, canvas.height, autoDrift = false) ?: false
                }
            } catch (_: Exception) {
                try {
                    canvas = holder.lockCanvas()
                    if (canvas != null) {
                        stillMoving = renderer?.draw(canvas, canvas.width, canvas.height, autoDrift = false) ?: false
                    }
                } catch (_: Exception) {}
            } finally {
                if (canvas != null) {
                    try { holder.unlockCanvasAndPost(canvas) } catch (_: Exception) {}
                }
            }
            return stillMoving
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
