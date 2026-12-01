package com.example.mistymountains

import android.content.Context
import android.graphics.*
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random

class ParallaxRenderer(private val context: Context, private val enableAudio: Boolean = false) {

    private data class TreeSpec(
        val resId: Int,
        val leftRatio: Float,
        val topRatio: Float,
        val rightRatio: Float,
        val bottomRatio: Float,
        val anchorXRatio: Float,
        val anchorYRatio: Float,
        val freqScale: Float,
        val phaseOffset: Float
    )

    private data class RainDrop(
        var x: Float,
        var y: Float,
        var speedScale: Float,
        var lengthScale: Float,
        var alpha: Int
    )

    private data class SnowFlake(
        var x: Float,
        var y: Float,
        var radius: Float,
        var speedScale: Float,
        var swayFreq: Float,
        var swayPhase: Float,
        var alpha: Int
    )

    private val treeSpecs = listOf(
        TreeSpec(R.drawable.tree_0, 0.48833f, 0.57449f, 0.54583f, 0.89015f, 0.51750f, 0.88258f, 0.70f, 0.00f),
        TreeSpec(R.drawable.tree_1, 0.57667f, 0.67551f, 0.62000f, 0.88384f, 0.59833f, 0.87626f, 0.87f, 1.35f),
        TreeSpec(R.drawable.tree_2, 0.62000f, 0.47348f, 0.71833f, 0.89015f, 0.66750f, 0.88258f, 1.04f, 2.70f),
        TreeSpec(R.drawable.tree_3, 0.75167f, 0.70707f, 0.79333f, 0.89015f, 0.77167f, 0.88258f, 1.21f, 4.05f),
        TreeSpec(R.drawable.tree_4, 0.82333f, 0.60606f, 0.89583f, 0.90278f, 0.85917f, 0.89520f, 1.38f, 5.40f)
    )

    private val lakeFrameIds = listOf(
        R.drawable.lake_frame_0,
        R.drawable.lake_frame_1,
        R.drawable.lake_frame_2,
        R.drawable.lake_frame_3,
        R.drawable.lake_frame_4,
        R.drawable.lake_frame_5
    )

    private val bgBitmap: Bitmap
    private val cloudsBitmap: Bitmap
    private val midBitmap: Bitmap
    private val fgGroundBitmap: Bitmap
    private val birdBitmap: Bitmap
    private val lakeFrames: List<Bitmap>
    private val treeBitmaps: List<Bitmap>

    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val cloudPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val lakeCrossfadePaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val groundFillPaint = Paint()

    // Precipitation & Thunderstorm paints
    private val rainPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val snowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val lightningBoltPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val lightningFlashPaint = Paint().apply {
        style = Paint.Style.FILL
    }

    // ColorMatrix filters for Night, Sunny, and Overcast/Storm lighting simulation
    private val nightFilter: ColorMatrixColorFilter
    private val sunnyFilter: ColorMatrixColorFilter
    private val overcastFilter: ColorMatrixColorFilter

    // Smoothly interpolated atmosphere values
    private var nightFactor = 0f
    private var sunnyFactor = 0f
    private var overcastFactor = 0f
    private var smoothedWindKmh = 14f

    // Accumulated continuous phases
    private var cloudScrollPx = 0f
    private var lakePhase = 0.0
    private var windPhase = 0.0

    // Rain & Snow particle pools (normalized 0..1 coordinates)
    private val backRain = List(85) {
        RainDrop(Random.nextFloat(), Random.nextFloat(), 0.7f + Random.nextFloat() * 0.4f, 0.7f + Random.nextFloat() * 0.4f, 95 + Random.nextInt(55))
    }
    private val frontRain = List(65) {
        RainDrop(Random.nextFloat(), Random.nextFloat(), 1.1f + Random.nextFloat() * 0.5f, 1.1f + Random.nextFloat() * 0.5f, 140 + Random.nextInt(75))
    }
    private val backSnow = List(70) {
        SnowFlake(Random.nextFloat(), Random.nextFloat(), 2.2f + Random.nextFloat() * 2.0f, 0.65f + Random.nextFloat() * 0.4f, 1.2f + Random.nextFloat(), Random.nextFloat() * 6.28f, 130 + Random.nextInt(70))
    }
    private val frontSnow = List(55) {
        SnowFlake(Random.nextFloat(), Random.nextFloat(), 4.0f + Random.nextFloat() * 3.2f, 1.05f + Random.nextFloat() * 0.5f, 1.6f + Random.nextFloat(), Random.nextFloat() * 6.28f, 185 + Random.nextInt(70))
    }

    // Lightning & Thunder state
    private var nextLightningMs = System.currentTimeMillis() + 2500L
    private var lightningStartMs = 0L
    private var lightningDurationMs = 450L
    private val lightningPath = Path()
    private val lightningBranchPath = Path()

    private val startTimeMs = System.currentTimeMillis()
    private var lastFrameMs = startTimeMs
    private var lastWeatherCheckMs = 0L
    private var cachedWeather = WeatherRepository.getEffectiveWeather(context)

    var targetOffset = 0f
    private var currentOffset = 0f

    // Randomly flying bird state
    private var birdX = 0.52f
    private var birdY = 0.24f
    private var birdTargetX = 0.78f
    private var birdTargetY = 0.18f
    private var birdVelX = 0.04f
    private var birdVelY = 0.0f
    private var birdFacingRight = true
    private var nextBirdRetargetMs = startTimeMs + 3500L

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
        cloudsBitmap = BitmapFactory.decodeResource(context.resources, R.drawable.sprite_clouds, opts)
        midBitmap = BitmapFactory.decodeResource(context.resources, R.drawable.layer_mid, opts)
        fgGroundBitmap = BitmapFactory.decodeResource(context.resources, R.drawable.layer_fg_ground, opts)
        birdBitmap = BitmapFactory.decodeResource(context.resources, R.drawable.sprite_bird, opts)
        lakeFrames = lakeFrameIds.map { BitmapFactory.decodeResource(context.resources, it, opts) }
        treeBitmaps = treeSpecs.map { BitmapFactory.decodeResource(context.resources, it.resId, opts) }

        // 1. Night Filter: cool indigo moonlight tint
        nightFilter = ColorMatrixColorFilter(ColorMatrix(floatArrayOf(
            0.34f, 0.06f, 0.10f, 0f, -14f,
            0.05f, 0.42f, 0.14f, 0f, -10f,
            0.12f, 0.20f, 0.68f, 0f,  12f,
            0f,    0f,    0f,    1f,   0f
        )))

        // 2. Sunny Filter: warm golden sunlight boost
        val sunnySat = ColorMatrix().apply { setSaturation(1.26f) }
        val sunnyWarm = ColorMatrix(floatArrayOf(
            1.12f, 0f,    0f,    0f,  12f,
            0f,    1.07f, 0f,    0f,   8f,
            0f,    0f,    0.94f, 0f,  -4f,
            0f,    0f,    0f,    1f,   0f
        ))
        sunnyWarm.preConcat(sunnySat)
        sunnyFilter = ColorMatrixColorFilter(sunnyWarm)

        // 3. Overcast / Storm Filter: cool moody slate atmosphere for rain, storms & snow
        val overcastSat = ColorMatrix().apply { setSaturation(0.72f) }
        val overcastDim = ColorMatrix(floatArrayOf(
            0.78f, 0.03f, 0.05f, 0f, -8f,
            0.03f, 0.81f, 0.06f, 0f, -6f,
            0.05f, 0.08f, 0.88f, 0f,  2f,
            0f,    0f,    0f,    1f,  0f
        ))
        overcastDim.preConcat(overcastSat)
        overcastFilter = ColorMatrixColorFilter(overcastDim)
    }

    private fun updateGeometry(width: Int, height: Int) {
        if (width == lastW && height == lastH) return
        lastW = width
        lastH = height

        bgMaxShift = width * 0.36f
        midMaxShift = width * 0.78f
        fgMaxShift = width * 1.28f

        bgRect = computeBaseRect(bgBitmap, width, height, 1.0f, 0.0f, bgMaxShift)
        midRect = computeBaseRect(midBitmap, width, height, 0.62f, 0.09f, midMaxShift)
        fgRect = computeBaseRect(fgGroundBitmap, width, height, 0.56f, 0.02f, fgMaxShift)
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
        val minRequiredW = screenW + (parallaxMaxPx * 2.15f)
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

    fun draw(canvas: Canvas, width: Int, height: Int, autoDrift: Boolean): Boolean {
        if (width <= 0 || height <= 0) return false
        updateGeometry(width, height)

        val nowMs = System.currentTimeMillis()
        val dt = ((nowMs - lastFrameMs) / 1000f).coerceIn(0.001f, 0.05f)
        lastFrameMs = nowMs
        val elapsedSec = (nowMs - startTimeMs) / 1000.0

        if (nowMs - lastWeatherCheckMs > 400L) {
            lastWeatherCheckMs = nowMs
            cachedWeather = WeatherRepository.getEffectiveWeather(context)
            if (cachedWeather.mode == SceneMode.LIVE) {
                WeatherRepository.refreshIfStale(context, force = false)
            }
        }

        // Smoothly transition atmosphere parameters
        val targetNight = if (cachedWeather.isNight) 1f else 0f
        val targetSunny = if (cachedWeather.isSunny) 1f else 0f
        val targetOvercast = if (cachedWeather.isOvercast) 1f else 0f

        nightFactor += (targetNight - nightFactor) * (dt * 3.0f)
        sunnyFactor += (targetSunny - sunnyFactor) * (dt * 3.0f)
        overcastFactor += (targetOvercast - overcastFactor) * (dt * 3.0f)
        smoothedWindKmh += (cachedWeather.windKmh - smoothedWindKmh) * (dt * 2.5f)

        val windFactor = (smoothedWindKmh / 15f).coerceIn(0.05f, 3.5f)

        windPhase += dt * (0.65 + windFactor * 1.15)
        lakePhase += dt * (1.8 + windFactor * 3.4)

        val activeFilter: ColorFilter? = when {
            nightFactor > 0.5f -> nightFilter
            overcastFactor > 0.5f -> overcastFilter
            sunnyFactor > 0.5f -> sunnyFilter
            else -> null
        }
        paint.colorFilter = activeFilter
        lakeCrossfadePaint.colorFilter = activeFilter

        // Adjust bottom earth fill strip to match Night / Overcast / Sunny / Default
        groundFillPaint.color = when {
            nightFactor > 0.5f -> Color.parseColor("#2A3240")
            overcastFactor > 0.5f -> Color.parseColor("#6B6456")
            sunnyFactor > 0.5f -> Color.parseColor("#9B8662")
            else -> Color.parseColor("#8A795D")
        }

        val desired = if (autoDrift) {
            sin(elapsedSec * 0.22).toFloat() * 0.85f
        } else {
            targetOffset.coerceIn(-1f, 1f)
        }

        val diff = desired - currentOffset
        if (abs(diff) > 0.0005f) {
            currentOffset += diff * 0.12f
        } else {
            currentOffset = desired
        }

        val bgShift = -currentOffset * bgMaxShift
        val midShift = -currentOffset * midMaxShift
        val fgShift = -currentOffset * fgMaxShift

        // 1. Clean Cloudless Background Sky & Distant Snow Peaks
        canvas.save()
        canvas.translate(bgShift, 0f)
        canvas.drawBitmap(bgBitmap, null, bgRect, paint)
        canvas.restore()

        // 2. Drifting Clouds (hidden in Sunny mode, darker & faster during Storms)
        drawDriftingClouds(canvas, dt, bgShift * 1.12f, windFactor, activeFilter)

        // 3. Lightning Bolt & Sky Flash (when Storm mode is active)
        if (cachedWeather.precipitation == PrecipitationType.STORM) {
            updateAndDrawLightning(canvas, width, height, nowMs, bgShift * 1.15f)
        }

        // 4. Randomly Flying Bird (seeks shelter during heavy storms/rain)
        if (cachedWeather.precipitation != PrecipitationType.STORM) {
            updateAndDrawBird(canvas, width, height, nowMs, dt, elapsedSec, bgShift * 1.24f)
        }

        // 5. Middle Layer: Mountain Peak + Wind-Driven Rippling Lake Sprite
        drawMidLayerWithAnimatedLake(canvas, midShift)

        // 6. Mid-depth Precipitation Layer (behind foreground trees for 3D depth)
        drawPrecipitation(canvas, width, height, dt, elapsedSec, windFactor, midShift * 0.85f, isForeground = false)

        // Warm parchment earth strip at bottom
        canvas.drawRect(0f, height * 0.91f, width.toFloat(), height.toFloat(), groundFillPaint)

        // 7. Foreground Layer: Cobblestone Hill + Wind-Force Swaying Pine Trees
        drawForegroundWithSwayingTrees(canvas, fgShift, windFactor)

        // 8. Foreground Precipitation Layer (in front of trees)
        drawPrecipitation(canvas, width, height, dt, elapsedSec, windFactor, fgShift * 0.65f, isForeground = true)

        return true
    }

    private fun drawDriftingClouds(
        canvas: Canvas,
        dt: Float,
        parallaxShift: Float,
        windFactor: Float,
        activeFilter: ColorFilter?
    ) {
        val cloudVisibility = (1f - sunnyFactor).coerceIn(0f, 1f)
        val cloudW = bgRect.width()
        val cloudH = bgRect.height() * (cloudsBitmap.height.toFloat() / bgBitmap.height.toFloat())

        val speedPxPerSec = 10f + windFactor * 22f
        cloudScrollPx = (cloudScrollPx + dt * speedPxPerSec) % cloudW

        if (cloudVisibility <= 0.01f) return

        cloudPaint.colorFilter = activeFilter
        cloudPaint.alpha = (250f * cloudVisibility).toInt().coerceIn(0, 255)

        val topY = bgRect.top
        val baseX = bgRect.left + parallaxShift + cloudScrollPx

        val dst1 = RectF(baseX - cloudW, topY, baseX, topY + cloudH)
        val dst2 = RectF(baseX, topY, baseX + cloudW, topY + cloudH)
        canvas.drawBitmap(cloudsBitmap, null, dst1, cloudPaint)
        canvas.drawBitmap(cloudsBitmap, null, dst2, cloudPaint)
    }

    private fun updateAndDrawLightning(
        canvas: Canvas,
        width: Int,
        height: Int,
        nowMs: Long,
        parallaxShift: Float
    ) {
        if (nowMs >= nextLightningMs) {
            lightningStartMs = nowMs
            lightningDurationMs = Random.nextLong(360L, 620L)
            nextLightningMs = nowMs + Random.nextLong(3800L, 9500L)
            buildLightningBolt(width, height, parallaxShift)

            if (enableAudio && WeatherRepository.isThunderSoundEnabled(context)) {
                ThunderSoundPlayer.playThunder(intensity = 0.85f)
            }
        }

        val age = nowMs - lightningStartMs
        if (age in 0..lightningDurationMs) {
            val p = age.toFloat() / lightningDurationMs.toFloat()
            // Double-flicker lightning envelope (bright initial strike + secondary restrike)
            val intensity = when {
                p < 0.14f -> 1.0f
                p < 0.26f -> 0.25f
                p < 0.42f -> 0.88f
                else -> (1.0f - (p - 0.42f) / 0.58f).coerceIn(0f, 1f)
            }

            // Full-screen atmospheric sheet flash
            val flashAlpha = (intensity * 95f).toInt().coerceIn(0, 255)
            lightningFlashPaint.color = Color.argb(flashAlpha, 225, 238, 255)
            canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), lightningFlashPaint)

            // Outer blue-violet glow around lightning bolt
            lightningBoltPaint.color = Color.argb((intensity * 150f).toInt(), 165, 195, 255)
            lightningBoltPaint.strokeWidth = 11f
            canvas.drawPath(lightningPath, lightningBoltPaint)

            // Crisp white-hot core bolt + branch
            lightningBoltPaint.color = Color.argb((intensity * 255f).toInt(), 252, 254, 255)
            lightningBoltPaint.strokeWidth = 3.5f
            canvas.drawPath(lightningPath, lightningBoltPaint)

            lightningBoltPaint.strokeWidth = 2.0f
            canvas.drawPath(lightningBranchPath, lightningBoltPaint)
        }
    }

    private fun buildLightningBolt(width: Int, height: Int, parallaxShift: Float) {
        lightningPath.reset()
        lightningBranchPath.reset()

        var curX = width * (0.18f + Random.nextFloat() * 0.64f) + parallaxShift * 0.4f
        var curY = height * 0.04f
        val endY = height * (0.44f + Random.nextFloat() * 0.12f)
        val steps = 11
        val stepY = (endY - curY) / steps

        lightningPath.moveTo(curX, curY)
        for (i in 1..steps) {
            curX += (Random.nextFloat() - 0.5f) * (width * 0.065f)
            curY += stepY
            lightningPath.lineTo(curX, curY)

            // Forked branch halfway down
            if (i == 4) {
                var bx = curX
                var by = curY
                val branchDir = if (Random.nextBoolean()) 1f else -1f
                lightningBranchPath.moveTo(bx, by)
                for (b in 1..4) {
                    bx += branchDir * (width * (0.02f + Random.nextFloat() * 0.03f))
                    by += stepY * 0.85f
                    lightningBranchPath.lineTo(bx, by)
                }
            }
        }
    }

    private fun drawPrecipitation(
        canvas: Canvas,
        width: Int,
        height: Int,
        dt: Float,
        elapsedSec: Double,
        windFactor: Float,
        parallaxShift: Float,
        isForeground: Boolean
    ) {
        val precip = cachedWeather.precipitation
        if (precip == PrecipitationType.NONE) return

        when (precip) {
            PrecipitationType.RAIN, PrecipitationType.STORM -> {
                val isStorm = (precip == PrecipitationType.STORM)
                val drops = if (isForeground) frontRain else backRain
                val baseSpeedY = if (isStorm) 1.35f else 0.95f
                val slantRatio = (0.12f + windFactor * 0.16f).coerceIn(0.08f, 0.55f)

                rainPaint.strokeWidth = if (isForeground) 2.6f else 1.5f

                for (drop in drops) {
                    val vy = baseSpeedY * drop.speedScale
                    val vx = vy * slantRatio
                    drop.y += vy * dt
                    drop.x += vx * dt

                    if (drop.y > 1.05f) {
                        drop.y -= 1.10f
                        drop.x = Random.nextFloat()
                    }
                    if (drop.x > 1.15f) drop.x -= 1.25f

                    val sx = ((drop.x * width * 1.2f) - width * 0.1f) + parallaxShift
                    val sy = drop.y * height
                    val streakLen = (if (isForeground) 34f else 20f) * drop.lengthScale * (if (isStorm) 1.25f else 1.0f)
                    val ex = sx - streakLen * slantRatio
                    val ey = sy - streakLen

                    rainPaint.color = Color.argb(drop.alpha, 218, 232, 245)
                    canvas.drawLine(sx, sy, ex, ey, rainPaint)
                }
            }
            PrecipitationType.SNOW -> {
                val flakes = if (isForeground) frontSnow else backSnow
                val baseFallSpeed = 0.09f
                val windDriftX = 0.04f + windFactor * 0.08f

                for (flake in flakes) {
                    flake.y += baseFallSpeed * flake.speedScale * dt
                    val flutter = sin(elapsedSec * flake.swayFreq + flake.swayPhase).toFloat() * 0.04f
                    flake.x += (windDriftX + flutter) * dt

                    if (flake.y > 1.04f) {
                        flake.y = -0.04f
                        flake.x = Random.nextFloat()
                    }
                    if (flake.x > 1.12f) flake.x -= 1.20f
                    if (flake.x < -0.10f) flake.x += 1.20f

                    val sx = ((flake.x * width * 1.15f) - width * 0.075f) + parallaxShift
                    val sy = flake.y * height

                    snowPaint.color = Color.argb(flake.alpha, 250, 252, 255)
                    canvas.drawCircle(sx, sy, flake.radius, snowPaint)
                }
            }
            PrecipitationType.NONE -> {}
        }
    }

    private fun drawMidLayerWithAnimatedLake(canvas: Canvas, midShift: Float) {
        canvas.save()
        canvas.translate(midShift, 0f)

        canvas.drawBitmap(midBitmap, null, midRect, paint)

        val mw = midRect.width()
        val mh = midRect.height()
        val lakeDst = RectF(
            midRect.left + mw * 0.16667f,
            midRect.top + mh * 0.60990f,
            midRect.left + mw * 0.98333f,
            midRect.top + mh * 0.86881f
        )

        val framePos = lakePhase % lakeFrames.size
        val idxA = framePos.toInt() % lakeFrames.size
        val idxB = (idxA + 1) % lakeFrames.size
        val frac = (framePos - idxA).toFloat()

        canvas.drawBitmap(lakeFrames[idxA], null, lakeDst, paint)
        lakeCrossfadePaint.alpha = (frac * 255f).toInt().coerceIn(0, 255)
        canvas.drawBitmap(lakeFrames[idxB], null, lakeDst, lakeCrossfadePaint)

        canvas.restore()
    }

    private fun updateAndDrawBird(
        canvas: Canvas,
        width: Int,
        height: Int,
        nowMs: Long,
        dt: Float,
        elapsedSec: Double,
        parallaxShift: Float
    ) {
        val dx = birdTargetX - birdX
        val dy = birdTargetY - birdY
        val distToTarget = hypot(dx, dy)

        if (nowMs >= nextBirdRetargetMs || distToTarget < 0.04f) {
            birdTargetX = Random.nextFloat() * 1.30f - 0.15f
            birdTargetY = 0.09f + Random.nextFloat() * 0.22f
            nextBirdRetargetMs = nowMs + Random.nextLong(3200L, 6800L)
        }

        val desiredSpeed = 0.055f
        val angle = kotlin.math.atan2(dy.toDouble(), dx.toDouble())
        val targetVx = (cos(angle) * desiredSpeed).toFloat()
        val targetVy = (sin(angle) * desiredSpeed * 0.65).toFloat()

        birdVelX += (targetVx - birdVelX) * (dt * 1.4f)
        birdVelY += (targetVy - birdVelY) * (dt * 1.4f)

        birdX += birdVelX * dt
        birdY += birdVelY * dt + (sin(elapsedSec * 2.1) * 0.004 * dt).toFloat()

        if (abs(birdVelX) > 0.004f) {
            birdFacingRight = birdVelX >= 0f
        }

        val flapCycle = (elapsedSec * 1.35) % 4.0
        val flapStretchY = if (flapCycle < 1.3) {
            1.0f + sin(flapCycle * Math.PI * 6.0).toFloat() * 0.28f
        } else {
            1.0f + sin(elapsedSec * 2.0).toFloat() * 0.05f
        }

        val screenX = (birdX * width) + parallaxShift
        val screenY = (birdY * height) + sin(elapsedSec * 1.8).toFloat() * (height * 0.008f)

        val birdDrawW = width * 0.13f
        val birdDrawH = birdDrawW * (birdBitmap.height.toFloat() / birdBitmap.width.toFloat())
        val bankAngle = (birdVelY * 140f).coerceIn(-16f, 16f) + sin(elapsedSec * 1.5).toFloat() * 3.5f

        canvas.save()
        canvas.translate(screenX, screenY)
        canvas.rotate(bankAngle)
        val dirScaleX = if (birdFacingRight) 1f else -1f
        canvas.scale(dirScaleX, flapStretchY)

        val dst = RectF(-birdDrawW / 2f, -birdDrawH / 2f, birdDrawW / 2f, birdDrawH / 2f)
        canvas.drawBitmap(birdBitmap, null, dst, paint)
        canvas.restore()
    }

    private fun drawForegroundWithSwayingTrees(canvas: Canvas, fgShift: Float, windFactor: Float) {
        canvas.save()
        canvas.translate(fgShift, 0f)

        canvas.drawBitmap(fgGroundBitmap, null, fgRect, paint)

        val steadyLeanDeg = (windFactor - 0.3f).coerceAtLeast(0f) * 2.2f
        val gustEnvelope = (0.60 + 0.40 * sin(windPhase * 0.31) * cos(windPhase * 0.19)).toFloat()
        val maxSwayDeg = (0.6f + windFactor * 2.6f).coerceIn(0.4f, 8.5f)

        val fgW = fgRect.width()
        val fgH = fgRect.height()

        for (i in treeSpecs.indices) {
            val spec = treeSpecs[i]
            val bmp = treeBitmaps[i]

            val left = fgRect.left + spec.leftRatio * fgW
            val top = fgRect.top + spec.topRatio * fgH
            val right = fgRect.left + spec.rightRatio * fgW
            val bottom = fgRect.top + spec.bottomRatio * fgH

            val pivotX = fgRect.left + spec.anchorXRatio * fgW
            val pivotY = fgRect.top + spec.anchorYRatio * fgH

            val primarySway = sin(windPhase * spec.freqScale + spec.phaseOffset).toFloat()
            val flutter = sin(windPhase * 2.3 * spec.freqScale + spec.phaseOffset * 1.7f).toFloat() * 0.25f
            val swayAngleDeg = steadyLeanDeg + (primarySway + flutter) * maxSwayDeg * gustEnvelope

            canvas.save()
            canvas.rotate(swayAngleDeg, pivotX, pivotY)
            val dst = RectF(left, top, right, bottom)
            canvas.drawBitmap(bmp, null, dst, paint)
            canvas.restore()
        }

        canvas.restore()
    }

    fun release() {
        bgBitmap.recycle()
        cloudsBitmap.recycle()
        midBitmap.recycle()
        fgGroundBitmap.recycle()
        birdBitmap.recycle()
        lakeFrames.forEach { it.recycle() }
        treeBitmaps.forEach { it.recycle() }
    }
}
