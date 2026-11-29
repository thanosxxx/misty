package com.example.mistymountains

import android.content.Context
import android.graphics.*
import kotlin.math.abs
import kotlin.math.sin

class ParallaxRenderer(context: Context) {

    private val bgBitmap: Bitmap
    private val midBitmap: Bitmap
    private val fgBitmap: Bitmap

    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val groundFillPaint = Paint().apply {
        color = Color.parseColor("#8A795D")
    }

    private var startTime = System.currentTimeMillis()

    // Target and smoothed horizontal position in [-1.0, 1.0] (0.0 = center)
    var targetOffset = 0f
    private var currentOffset = 0f

    // Precomputed layout rectangles per screen size
    private var lastW = -1
    private var lastH = -1
    private var bgRect = RectF()
    private var midRect = RectF()
    private var fgRect = RectF()
    private var bgMaxShift = 0f
    private var midMaxShift = 0f
    private var fgMaxShift = 0f

    init {
        val opts = BitmapFactory.Options().apply {
            inPreferredConfig = Bitmap.Config.ARGB_8888
            inScaled = false
        }
        bgBitmap = BitmapFactory.decodeResource(context.resources, R.drawable.layer_bg, opts)
        midBitmap = BitmapFactory.decodeResource(context.resources, R.drawable.layer_mid, opts)
        fgBitmap = BitmapFactory.decodeResource(context.resources, R.drawable.layer_fg, opts)
    }

    private fun updateGeometry(width: Int, height: Int) {
        if (width == lastW && height == lastH) return
        lastW = width
        lastH = height

        bgMaxShift = width * 0.14f
        midMaxShift = width * 0.32f
        fgMaxShift = width * 0.55f

        bgRect = computeBaseRect(bgBitmap, width, height, 1.0f, 0.0f, bgMaxShift)
        midRect = computeBaseRect(midBitmap, width, height, 0.62f, 0.09f, midMaxShift)
        fgRect = computeBaseRect(fgBitmap, width, height, 0.56f, 0.02f, fgMaxShift)
    }

    private fun computeBaseRect(
        bmp: Bitmap,
        screenW: Int,
        screenH: Int,
        scaleHeightRatio: Float,
        bottomMarginRatio: Float,
        parallaxMaxPx: Float
    ): RectF {
        val targetH = screenH * scaleHeightRatio
        val aspect = bmp.width.toFloat() / bmp.height.toFloat()
        val minRequiredW = screenW + (parallaxMaxPx * 2.2f)
        var targetW = targetH * aspect
        var finalH = targetH
        if (targetW < minRequiredW) {
            targetW = minRequiredW
            finalH = targetW / aspect
        }
        val centerX = (screenW - targetW) / 2f
        val drawBottom = screenH * (1f - bottomMarginRatio)
        val drawTop = drawBottom - finalH
        return RectF(centerX, drawTop, centerX + targetW, drawBottom)
    }

    /**
     * Advances interpolation and draws all 3 layers.
     * Returns true if still animating (needs another frame), false if settled.
     */
    fun draw(canvas: Canvas, width: Int, height: Int, autoDrift: Boolean): Boolean {
        if (width <= 0 || height <= 0) return false
        updateGeometry(width, height)

        val desired = if (autoDrift) {
            val elapsedSec = (System.currentTimeMillis() - startTime) / 1000.0
            sin(elapsedSec * 0.22).toFloat() * 0.75f
        } else {
            targetOffset.coerceIn(-1f, 1f)
        }

        // Smooth exponential damping for silky glide without step jitter
        val diff = desired - currentOffset
        if (abs(diff) > 0.0005f) {
            currentOffset += diff * 0.14f
        } else {
            currentOffset = desired
        }

        // 1. Background Sky & Distant Snow Peaks
        drawShifted(canvas, bgBitmap, bgRect, -currentOffset * bgMaxShift)

        // 2. Middle Layer: Lonely Mountain Peak & Mist (shadow pre-baked)
        drawShifted(canvas, midBitmap, midRect, -currentOffset * midMaxShift)

        // Warm parchment earth strip at bottom
        canvas.drawRect(0f, height * 0.91f, width.toFloat(), height.toFloat(), groundFillPaint)

        // 3. Foreground Layer: Pine Trees & Cobblestone Path (shadow pre-baked)
        drawShifted(canvas, fgBitmap, fgRect, -currentOffset * fgMaxShift)

        return autoDrift || abs(desired - currentOffset) > 0.0005f
    }

    private fun drawShifted(canvas: Canvas, bmp: Bitmap, base: RectF, shiftX: Float) {
        canvas.save()
        canvas.translate(shiftX, 0f)
        canvas.drawBitmap(bmp, null, base, paint)
        canvas.restore()
    }

    fun release() {
        bgBitmap.recycle()
        midBitmap.recycle()
        fgBitmap.recycle()
    }
}
