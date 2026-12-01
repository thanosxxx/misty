package com.example.mistymountains

import android.content.Context
import android.graphics.Canvas
import android.service.dreams.DreamService
import android.view.MotionEvent
import android.view.View

class ParallaxDreamService : DreamService() {

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        isInteractive = false
        isFullscreen = true
        WeatherRepository.refreshIfStale(this, force = false)
        setContentView(ParallaxView(this, autoDrift = true, enableAudio = false))
    }
}

class ParallaxView(
    context: Context,
    private val autoDrift: Boolean,
    enableAudio: Boolean = false
) : View(context) {
    private val renderer = ParallaxRenderer(context, enableAudio = enableAudio)
    private var lastX = 0f
    private var manualOffset = 0f
    private var userInteracting = false

    init {
        setLayerType(LAYER_TYPE_HARDWARE, null)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (autoDrift) return super.onTouchEvent(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                lastX = event.x
                userInteracting = true
            }
            MotionEvent.ACTION_MOVE -> {
                val w = width.takeIf { it > 0 } ?: 1080
                val dx = event.x - lastX
                lastX = event.x
                manualOffset = (manualOffset - (dx / (w * 0.55f))).coerceIn(-1f, 1f)
                renderer.targetOffset = manualOffset
            }
        }
        return true
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val useDrift = autoDrift && !userInteracting
        renderer.draw(canvas, width, height, autoDrift = useDrift)
        postInvalidateOnAnimation()
    }

    override fun onDetachedFromWindow() {
        renderer.release()
        super.onDetachedFromWindow()
    }
}
