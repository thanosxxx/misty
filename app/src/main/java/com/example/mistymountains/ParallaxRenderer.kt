package com.example.mistymountains

import android.content.Context
import android.graphics.*
import kotlin.math.sin

class ParallaxRenderer(context: Context) {

    private val bgBitmap: Bitmap
    private val midBitmap: Bitmap
    private val fgBitmap: Bitmap

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        colorFilter = PorterDuffColorFilter(Color.argb(60, 20, 28, 32), PorterDuff.Mode.SRC_IN)
    }
    private val groundFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#8A795D")
    }

    private var startTime = System.currentTimeMillis()
    var swipeOffset = 0.5f   // 0.0 to 1.0 from home screen swipe
    var tiltX = 0f           // -1.0 to 1.0 from accelerometer tilt

    init {
        val opts = BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.ARGB_8888 }
        bgBitmap = BitmapFactory.decodeResource(context.resources, R.drawable.layer_bg, opts)
        midBitmap = BitmapFactory.decodeResource(context.resources, R.drawable.layer_mid, opts)
        fgBitmap = BitmapFactory.decodeResource(context.resources, R.drawable.layer_fg, opts)
    }

    fun draw(canvas: Canvas, width: Int, height: Int, autoDrift: Boolean) {
        if (width <= 0 || height <= 0) return

        val elapsedSec = (System.currentTimeMillis() - startTime) / 1000.0
        val drift = if (autoDrift) {
            sin(elapsedSec * 0.22).toFloat() * 0.65f
        } else {
            sin(elapsedSec * 0.14).toFloat() * 0.18f
        }
        val combinedOffset = ((swipeOffset - 0.5f) * 2f + tiltX * 0.65f + drift).coerceIn(-1.2f, 1.2f)

        // 1. Background Layer: Distant Snow Peaks & Sky
        drawLayer(
            canvas = canvas,
            bmp = bgBitmap,
            screenW = width,
            screenH = height,
            scaleHeightRatio = 1.0f,
            bottomMarginRatio = 0.0f,
            parallaxMaxPx = width * 0.14f,
            offset = combinedOffset,
            castShadow = false
        )

        // 2. Middle Layer: Lonely Mountain Peak & Mist
        drawLayer(
            canvas = canvas,
            bmp = midBitmap,
            screenW = width,
            screenH = height,
            scaleHeightRatio = 0.62f,
            bottomMarginRatio = 0.09f,
            parallaxMaxPx = width * 0.32f,
            offset = combinedOffset,
            castShadow = true
        )

        // Warm parchment earth strip at the bottom so foreground hills sit grounded
        canvas.drawRect(0f, height * 0.91f, width.toFloat(), height.toFloat(), groundFillPaint)

        // 3. Foreground Layer: Pine Trees & Cobblestone Path
        drawLayer(
            canvas = canvas,
            bmp = fgBitmap,
            screenW = width,
            screenH = height,
            scaleHeightRatio = 0.56f,
            bottomMarginRatio = 0.02f,
            parallaxMaxPx = width * 0.55f,
            offset = combinedOffset,
            castShadow = true
        )
    }

    private fun drawLayer(
        canvas: Canvas,
        bmp: Bitmap,
        screenW: Int,
        screenH: Int,
        scaleHeightRatio: Float,
        bottomMarginRatio: Float,
        parallaxMaxPx: Float,
        offset: Float,
        castShadow: Boolean
    ) {
        val targetH = screenH * scaleHeightRatio
        val aspect = bmp.width.toFloat() / bmp.height.toFloat()
        val minRequiredW = screenW + (parallaxMaxPx * 2.4f)
        var targetW = targetH * aspect
        var finalH = targetH
        if (targetW < minRequiredW) {
            targetW = minRequiredW
            finalH = targetW / aspect
        }

        val centerX = (screenW - targetW) / 2f
        val drawX = centerX - (offset * parallaxMaxPx)
        val drawBottom = screenH * (1f - bottomMarginRatio)
        val drawTop = drawBottom - finalH

        val dst = RectF(drawX, drawTop, drawX + targetW, drawBottom)

        if (castShadow) {
            val shadowDst = RectF(dst.left - 8f, dst.top - 12f, dst.right - 8f, dst.bottom - 12f)
            canvas.drawBitmap(bmp, null, shadowDst, shadowPaint)
        }
        canvas.drawBitmap(bmp, null, dst, paint)
    }

    fun release() {
        bgBitmap.recycle()
        midBitmap.recycle()
        fgBitmap.recycle()
    }
}
