package com.example.mistymountains

import android.content.Context
import android.graphics.Canvas
import android.service.dreams.DreamService
import android.view.View

class ParallaxDreamService : DreamService() {

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        isInteractive = false
        isFullscreen = true
        setContentView(ParallaxView(this, autoDrift = true))
    }
}

class ParallaxView(context: Context, private val autoDrift: Boolean) : View(context) {
    private val renderer = ParallaxRenderer(context)

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        renderer.draw(canvas, width, height, autoDrift = autoDrift)
        postInvalidateOnAnimation()
    }

    override fun onDetachedFromWindow() {
        renderer.release()
        super.onDetachedFromWindow()
    }
}
