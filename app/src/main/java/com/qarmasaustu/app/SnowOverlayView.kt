package com.qarmasaustu.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.os.SystemClock
import android.view.View
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

class SnowOverlayView(context: Context) : View(context) {

    private data class Flake(
        var x: Float,
        var y: Float,
        var radius: Float,
        var speedY: Float,
        var driftPhase: Float,
        var driftSpeed: Float,
        var driftAmp: Float,
        var alpha: Int,
        var layer: Int // 0 = far, 1 = mid, 2 = near
    )

    private data class SprayParticle(
        var x: Float,
        var y: Float,
        var vx: Float,
        var vy: Float,
        var radius: Float,
        var life: Float,
        var maxLife: Float
    )

    private class SnowLedge(
        val rect: RectF,
        val heights: FloatArray,
        val stepPx: Float,
        val maxHeight: Float
    )

    private val density = resources.displayMetrics.density
    private val flakes = mutableListOf<Flake>()
    private val sprays = mutableListOf<SprayParticle>()
    private val ledges = mutableListOf<SnowLedge>()

    private var bottomDrift: FloatArray = FloatArray(0)
    private var bottomStepPx: Float = 6f * density
    private val bottomMaxHeight: Float = 38f * density

    private var isPaused: Boolean = false
    private var isSnowVisible: Boolean = true
    private var lastFrameMs: Long = 0L
    private var elapsedTime: Float = 0f

    // Snowplow animation state
    private var plowActive: Boolean = false
    private var plowX: Float = -120f * density
    private val plowWidth: Float = 76f * density
    private val plowHeight: Float = 38f * density
    private var plowWheelAngle: Float = 0f

    // Reusable Paint & Path objects (zero per-frame allocations)
    private val flakeGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.FILL
    }
    private val flakeCorePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.FILL
    }
    private val driftFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(242, 244, 250, 255)
        style = Paint.Style.FILL
    }
    private val driftHighlightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(185, 255, 255, 255)
        style = Paint.Style.STROKE
        strokeWidth = 2f * density
        strokeCap = Paint.Cap.ROUND
    }
    private val driftShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(75, 140, 185, 225)
        style = Paint.Style.FILL
    }
    private val plowBodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(245, 158, 11)
        style = Paint.Style.FILL
    }
    private val plowCabinPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(217, 119, 6)
        style = Paint.Style.FILL
    }
    private val plowWindowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(186, 230, 253)
        style = Paint.Style.FILL
    }
    private val plowBladePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(203, 213, 225)
        style = Paint.Style.FILL
    }
    private val plowWheelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(30, 41, 59)
        style = Paint.Style.FILL
    }
    private val plowHubPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(148, 163, 184)
        style = Paint.Style.FILL
    }
    private val beaconPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val headlightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private val driftPath = Path()
    private val highlightPath = Path()
    private val headlightPath = Path()
    private val bladePath = Path()
    private val tempRect = RectF()

    init {
        setWillNotDraw(false)
        setBackgroundColor(Color.TRANSPARENT)
    }

    fun setPaused(paused: Boolean) {
        isPaused = paused
        if (!paused) {
            lastFrameMs = SystemClock.uptimeMillis()
            postInvalidateOnAnimation()
        }
    }

    fun updateVisibilityRule() {
        val shouldShow = !SnowStateRepository.homeScreenOnly || SnowStateRepository.isOnHomeScreen
        if (isSnowVisible != shouldShow) {
            isSnowVisible = shouldShow
            visibility = if (shouldShow) VISIBLE else INVISIBLE
            if (shouldShow && !isPaused) {
                lastFrameMs = SystemClock.uptimeMillis()
                postInvalidateOnAnimation()
            }
        }
    }

    fun updateIconLedges(newRects: List<RectF>) {
        if (!SnowStateRepository.accumulateOnIcons) {
            ledges.clear()
            return
        }
        val step = 5f * density
        val maxH = 12f * density
        val updated = mutableListOf<SnowLedge>()

        for (rect in newRects) {
            if (rect.width() < 28f * density) continue
            // Try to preserve existing snow if an icon stayed roughly in place
            val existing = ledges.firstOrNull {
                abs(it.rect.left - rect.left) < 14f * density &&
                    abs(it.rect.top - rect.top) < 14f * density &&
                    abs(it.rect.width() - rect.width()) < 18f * density
            }
            if (existing != null) {
                updated.add(existing)
            } else {
                val count = max(6, (rect.width() / step).toInt() + 1)
                updated.add(SnowLedge(RectF(rect), FloatArray(count), step, maxH))
            }
        }
        ledges.clear()
        ledges.addAll(updated)
    }

    fun triggerSnowplow() {
        if (!plowActive) {
            plowActive = true
            plowX = -plowWidth - 30f * density
        }
    }

    fun triggerShakeDrop() {
        // Shake accumulated snow off all icons and partially loosen bottom drift
        for (ledge in ledges) {
            for (i in ledge.heights.indices) {
                val h = ledge.heights[i]
                if (h > 1.5f * density) {
                    if (Random.nextFloat() < 0.65f && sprays.size < 220) {
                        val px = ledge.rect.left + i * ledge.stepPx
                        val py = ledge.rect.top - h * 0.5f
                        sprays.add(
                            SprayParticle(
                                x = px,
                                y = py,
                                vx = (Random.nextFloat() - 0.5f) * 140f * density,
                                vy = Random.nextFloat() * 40f * density,
                                radius = (2.2f + Random.nextFloat() * 3.0f) * density,
                                life = 0f,
                                maxLife = 0.7f + Random.nextFloat() * 0.7f
                            )
                        )
                    }
                    ledge.heights[i] *= 0.12f
                }
            }
        }
        for (i in bottomDrift.indices) {
            bottomDrift[i] *= 0.65f
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w <= 0 || h <= 0) return
        val bins = max(24, (w / bottomStepPx).toInt() + 1)
        bottomDrift = FloatArray(bins)
        syncFlakeCount(w, h, scatterY = true)
    }

    private fun targetFlakeCount(): Int {
        val base = (SnowStateRepository.snowIntensity * 1.45f).toInt().coerceIn(18, 160)
        return if (SnowStateRepository.isBlizzard) (base * 2.1f).toInt().coerceAtMost(280) else base
    }

    private fun syncFlakeCount(w: Int, h: Int, scatterY: Boolean) {
        val target = targetFlakeCount()
        while (flakes.size < target) {
            flakes.add(createFlake(w, h, scatterY))
        }
        if (flakes.size > target) {
            flakes.subList(target, flakes.size).clear()
        }
    }

    private fun createFlake(w: Int, h: Int, scatterY: Boolean): Flake {
        val layer = when {
            Random.nextFloat() < 0.35f -> 0
            Random.nextFloat() < 0.75f -> 1
            else -> 2
        }
        val sizeScale = 0.55f + (SnowStateRepository.flakeSizePercent / 100f) * 0.95f
        val baseRadius = when (layer) {
            0 -> (1.4f + Random.nextFloat() * 1.2f)
            1 -> (2.3f + Random.nextFloat() * 1.6f)
            else -> (3.5f + Random.nextFloat() * 2.1f)
        } * density * sizeScale

        val baseSpeed = when (layer) {
            0 -> (32f + Random.nextFloat() * 22f)
            1 -> (54f + Random.nextFloat() * 34f)
            else -> (78f + Random.nextFloat() * 44f)
        } * density

        val alpha = when (layer) {
            0 -> Random.nextInt(110, 175)
            1 -> Random.nextInt(170, 225)
            else -> Random.nextInt(215, 255)
        }

        return Flake(
            x = Random.nextFloat() * w,
            y = if (scatterY) Random.nextFloat() * h else -Random.nextFloat() * 60f * density - baseRadius,
            radius = baseRadius,
            speedY = baseSpeed,
            driftPhase = Random.nextFloat() * (2f * PI.toFloat()),
            driftSpeed = 0.8f + Random.nextFloat() * 1.4f,
            driftAmp = (10f + Random.nextFloat() * 18f) * density,
            alpha = alpha,
            layer = layer
        )
    }

    private fun resetFlake(flake: Flake, w: Int) {
        val blizzard = SnowStateRepository.isBlizzard
        flake.x = if (blizzard) {
            Random.nextFloat() * (w * 1.35f) - w * 0.35f
        } else {
            Random.nextFloat() * w
        }
        flake.y = -flake.radius - Random.nextFloat() * 40f * density
        val sizeScale = 0.55f + (SnowStateRepository.flakeSizePercent / 100f) * 0.95f
        flake.radius = when (flake.layer) {
            0 -> (1.4f + Random.nextFloat() * 1.2f)
            1 -> (2.3f + Random.nextFloat() * 1.6f)
            else -> (3.5f + Random.nextFloat() * 2.1f)
        } * density * sizeScale
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width
        val h = height
        if (w <= 0 || h <= 0) return

        val now = SystemClock.uptimeMillis()
        val dt = if (lastFrameMs == 0L) 0.016f else ((now - lastFrameMs) / 1000f).coerceIn(0.001f, 0.05f)
        lastFrameMs = now

        if (!isPaused && isSnowVisible) {
            elapsedTime += dt
            updateSimulation(w, h, dt)
        }

        if (isSnowVisible) {
            drawLedgeDrifts(canvas)
            drawBottomDrift(canvas, w, h)
            drawFlakes(canvas)
            drawSprays(canvas)
            if (plowActive) {
                drawSnowplow(canvas, h)
            }
        }

        if (!isPaused && isSnowVisible) {
            postInvalidateOnAnimation()
        }
    }

    private fun updateSimulation(w: Int, h: Int, dt: Float) {
        syncFlakeCount(w, h, scatterY = false)

        val blizzard = SnowStateRepository.isBlizzard
        val speedMult = if (blizzard) 2.25f else 1.0f
        val windPx = if (blizzard) {
            (115f + 35f * sin(elapsedTime * 1.7f)) * density
        } else {
            (12f * sin(elapsedTime * 0.45f)) * density
        }

        val accumEnabled = SnowStateRepository.accumulateOnIcons

        for (flake in flakes) {
            val prevY = flake.y
            flake.driftPhase += flake.driftSpeed * dt
            val sway = cos(flake.driftPhase) * flake.driftAmp * dt
            flake.x += sway + windPx * dt * (0.6f + flake.layer * 0.25f)
            flake.y += flake.speedY * speedMult * dt

            // Wrap horizontally
            if (flake.x > w + 18f * density) flake.x = -12f * density
            if (flake.x < -18f * density) flake.x = w + 12f * density

            var landed = false

            // Check landing on icon ledges (only mid/near layers or 40% of far flakes so snow passes behind/around naturally)
            if (accumEnabled && ledges.isNotEmpty() && (flake.layer >= 1 || Random.nextFloat() < 0.35f)) {
                for (ledge in ledges) {
                    val r = ledge.rect
                    if (flake.x >= r.left + 2f * density && flake.x <= r.right - 2f * density) {
                        val bin = ((flake.x - r.left) / ledge.stepPx).toInt().coerceIn(0, ledge.heights.size - 1)
                        val surfaceY = r.top - ledge.heights[bin]
                        if (prevY <= surfaceY + 4f * density && flake.y >= surfaceY) {
                            // 55% chance to stick on icon edge so lower icons also receive snow
                            if (Random.nextFloat() < 0.55f) {
                                depositSnow(ledge.heights, bin, flake.radius * 0.48f, ledge.maxHeight)
                                landed = true
                                break
                            }
                        }
                    }
                }
            }

            // Check landing on bottom screen drift
            if (!landed && bottomDrift.isNotEmpty()) {
                val bin = (flake.x / bottomStepPx).toInt().coerceIn(0, bottomDrift.size - 1)
                val surfaceY = h - bottomDrift[bin]
                if (flake.y >= surfaceY) {
                    depositSnow(bottomDrift, bin, flake.radius * 0.36f, bottomMaxHeight)
                    landed = true
                }
            }

            if (landed || flake.y > h + 16f * density) {
                resetFlake(flake, w)
            }
        }

        // Gentle relaxation of drifts so peaks stay smooth and organic
        relaxArray(bottomDrift, 0.08f)
        for (ledge in ledges) {
            relaxArray(ledge.heights, 0.12f)
        }

        // Update snowplow
        if (plowActive) {
            val plowSpeed = 210f * density
            plowX += plowSpeed * dt
            plowWheelAngle += plowSpeed * dt * 0.08f

            val bladeFrontX = plowX + plowWidth + 14f * density

            // Clear bottom drift ahead of blade
            if (bottomDrift.isNotEmpty()) {
                val startBin = ((plowX + plowWidth * 0.55f) / bottomStepPx).toInt().coerceIn(0, bottomDrift.size - 1)
                val endBin = (bladeFrontX / bottomStepPx).toInt().coerceIn(0, bottomDrift.size - 1)
                for (i in startBin..endBin) {
                    val cleared = bottomDrift[i]
                    if (cleared > 1f * density) {
                        bottomDrift[i] = 0f
                        if (sprays.size < 220 && Random.nextFloat() < 0.7f) {
                            sprays.add(
                                SprayParticle(
                                    x = bladeFrontX,
                                    y = h - cleared * 0.6f - 4f * density,
                                    vx = (65f + Random.nextFloat() * 140f) * density,
                                    vy = -(85f + Random.nextFloat() * 135f) * density,
                                    radius = (2.0f + Random.nextFloat() * 3.0f) * density,
                                    life = 0f,
                                    maxLife = 0.45f + Random.nextFloat() * 0.45f
                                )
                            )
                        }
                    }
                }
            }

            // Sweep snow off icons as plow passes under their X coordinate
            for (ledge in ledges) {
                if (ledge.rect.centerX() <= bladeFrontX) {
                    for (i in ledge.heights.indices) {
                        val cleared = ledge.heights[i]
                        if (cleared > 1f * density) {
                            ledge.heights[i] = 0f
                            if (sprays.size < 220 && Random.nextFloat() < 0.4f) {
                                sprays.add(
                                    SprayParticle(
                                        x = ledge.rect.left + i * ledge.stepPx,
                                        y = ledge.rect.top - cleared * 0.5f,
                                        vx = (40f + Random.nextFloat() * 90f) * density,
                                        vy = -(30f + Random.nextFloat() * 70f) * density,
                                        radius = (1.8f + Random.nextFloat() * 2.5f) * density,
                                        life = 0f,
                                        maxLife = 0.5f + Random.nextFloat() * 0.4f
                                    )
                                )
                            }
                        }
                    }
                }
            }

            if (plowX > w + 60f * density) {
                plowActive = false
            }
        }

        // Update spray / falling snow chunks
        val gravity = 390f * density
        val iter = sprays.iterator()
        while (iter.hasNext()) {
            val p = iter.next()
            p.life += dt
            if (p.life >= p.maxLife || p.y > h + 20f * density) {
                iter.remove()
            } else {
                p.vy += gravity * dt
                p.x += p.vx * dt
                p.y += p.vy * dt
            }
        }
    }

    private fun depositSnow(arr: FloatArray, index: Int, amount: Float, maxH: Float) {
        if (arr.isEmpty()) return
        val n = arr.size
        arr[index] = min(maxH, arr[index] + amount)
        if (index > 0) arr[index - 1] = min(maxH, arr[index - 1] + amount * 0.55f)
        if (index + 1 < n) arr[index + 1] = min(maxH, arr[index + 1] + amount * 0.55f)
        if (index > 1) arr[index - 2] = min(maxH, arr[index - 2] + amount * 0.2f)
        if (index + 2 < n) arr[index + 2] = min(maxH, arr[index + 2] + amount * 0.2f)
    }

    private fun relaxArray(arr: FloatArray, factor: Float) {
        if (arr.size < 3) return
        for (i in 1 until arr.size - 1) {
            val avg = (arr[i - 1] + arr[i + 1]) * 0.5f
            if (arr[i] > avg + 1.5f * density) {
                val diff = (arr[i] - avg) * factor
                arr[i] -= diff
                arr[i - 1] += diff * 0.5f
                arr[i + 1] += diff * 0.5f
            }
        }
    }

    private fun drawFlakes(canvas: Canvas) {
        for (flake in flakes) {
            // Soft outer glow
            flakeGlowPaint.alpha = (flake.alpha * 0.30f).toInt()
            canvas.drawCircle(flake.x, flake.y, flake.radius * 1.85f, flakeGlowPaint)
            // Crisp snow core
            flakeCorePaint.alpha = flake.alpha
            canvas.drawCircle(flake.x, flake.y, flake.radius, flakeCorePaint)
        }
    }

    private fun drawLedgeDrifts(canvas: Canvas) {
        if (!SnowStateRepository.accumulateOnIcons) return
        for (ledge in ledges) {
            val heights = ledge.heights
            var hasSnow = false
            for (h in heights) {
                if (h > 0.7f * density) {
                    hasSnow = true
                    break
                }
            }
            if (!hasSnow) continue

            val left = ledge.rect.left + 3f * density
            val baseY = ledge.rect.top + 1.5f * density
            val step = (ledge.rect.width() - 6f * density) / max(1, heights.size - 1)

            driftPath.reset()
            highlightPath.reset()

            driftPath.moveTo(left, baseY)
            var prevX = left
            var prevY = baseY - heights[0] * 0.35f
            driftPath.lineTo(prevX, prevY)
            highlightPath.moveTo(prevX, prevY)

            for (i in 1 until heights.size) {
                val edgeTaper = if (i == heights.size - 1) 0.35f else 1f
                val x = left + i * step
                val y = baseY - heights[i] * edgeTaper
                val midX = (prevX + x) * 0.5f
                val midY = (prevY + y) * 0.5f
                driftPath.quadTo(prevX, prevY, midX, midY)
                highlightPath.quadTo(prevX, prevY, midX, midY)
                prevX = x
                prevY = y
            }
            driftPath.lineTo(prevX, prevY)
            driftPath.lineTo(left + (heights.size - 1) * step, baseY)
            driftPath.close()

            canvas.drawPath(driftPath, driftFillPaint)
            canvas.drawPath(highlightPath, driftHighlightPaint)
        }
    }

    private fun drawBottomDrift(canvas: Canvas, w: Int, h: Int) {
        if (bottomDrift.isEmpty()) return
        var maxH = 0f
        for (v in bottomDrift) if (v > maxH) maxH = v
        if (maxH < 0.8f * density) return

        val baseY = h.toFloat()
        driftPath.reset()
        highlightPath.reset()

        driftPath.moveTo(0f, baseY)
        var prevX = 0f
        var prevY = baseY - bottomDrift[0]
        driftPath.lineTo(prevX, prevY)
        highlightPath.moveTo(prevX, prevY)

        for (i in 1 until bottomDrift.size) {
            val x = min(w.toFloat(), i * bottomStepPx)
            val y = baseY - bottomDrift[i]
            val midX = (prevX + x) * 0.5f
            val midY = (prevY + y) * 0.5f
            driftPath.quadTo(prevX, prevY, midX, midY)
            highlightPath.quadTo(prevX, prevY, midX, midY)
            prevX = x
            prevY = y
        }
        driftPath.lineTo(w.toFloat(), prevY)
        driftPath.lineTo(w.toFloat(), baseY)
        driftPath.close()

        canvas.drawPath(driftPath, driftFillPaint)
        canvas.drawPath(highlightPath, driftHighlightPaint)

        // Subtle cool bottom shadow tint
        tempRect.set(0f, baseY - maxH * 0.25f, w.toFloat(), baseY)
        canvas.drawRect(tempRect, driftShadowPaint)
    }

    private fun drawSprays(canvas: Canvas) {
        for (p in sprays) {
            val progress = (p.life / p.maxLife).coerceIn(0f, 1f)
            flakeCorePaint.alpha = ((1f - progress) * 235f).toInt()
            canvas.drawCircle(p.x, p.y, p.radius * (1f - progress * 0.35f), flakeCorePaint)
        }
    }

    private fun drawSnowplow(canvas: Canvas, h: Int) {
        val groundY = h - 4f * density
        val left = plowX
        val bodyBottom = groundY - 9f * density
        val bodyTop = bodyBottom - plowHeight * 0.58f

        // Headlight glow beam
        val lightStartX = left + plowWidth + 2f * density
        val lightStartY = bodyBottom - 11f * density
        headlightPath.reset()
        headlightPath.moveTo(lightStartX, lightStartY - 3f * density)
        headlightPath.lineTo(lightStartX + 95f * density, lightStartY - 22f * density)
        headlightPath.lineTo(lightStartX + 95f * density, groundY)
        headlightPath.lineTo(lightStartX, lightStartY + 5f * density)
        headlightPath.close()
        headlightPaint.shader = LinearGradient(
            lightStartX, lightStartY,
            lightStartX + 95f * density, lightStartY,
            Color.argb(135, 254, 240, 138),
            Color.argb(0, 254, 240, 138),
            Shader.TileMode.CLAMP
        )
        canvas.drawPath(headlightPath, headlightPaint)

        // Truck bed
        tempRect.set(left, bodyTop, left + plowWidth * 0.56f, bodyBottom)
        canvas.drawRoundRect(tempRect, 4f * density, 4f * density, plowBodyPaint)

        // Cabin
        tempRect.set(left + plowWidth * 0.48f, bodyTop - 13f * density, left + plowWidth * 0.94f, bodyBottom)
        canvas.drawRoundRect(tempRect, 5f * density, 5f * density, plowCabinPaint)

        // Windshield
        tempRect.set(left + plowWidth * 0.62f, bodyTop - 9f * density, left + plowWidth * 0.89f, bodyTop + 4f * density)
        canvas.drawRoundRect(tempRect, 3f * density, 3f * density, plowWindowPaint)

        // Flashing amber roof beacon
        val flash = ((sin(elapsedTime * 16.0) + 1.0) * 0.5).toFloat()
        val bx = left + plowWidth * 0.66f
        val by = bodyTop - 16f * density
        beaconPaint.color = Color.argb((70 + flash * 140).toInt(), 251, 191, 36)
        canvas.drawCircle(bx, by, (6f + flash * 5f) * density, beaconPaint)
        beaconPaint.color = Color.rgb(254, 240, 138)
        canvas.drawCircle(bx, by, 3.2f * density, beaconPaint)

        // Curved steel snowplow blade
        val bladeBaseX = left + plowWidth * 0.94f
        bladePath.reset()
        bladePath.moveTo(bladeBaseX, bodyBottom - 16f * density)
        bladePath.quadTo(
            bladeBaseX + 12f * density, bodyBottom - 6f * density,
            bladeBaseX + 18f * density, groundY
        )
        bladePath.lineTo(bladeBaseX + 10f * density, groundY)
        bladePath.quadTo(
            bladeBaseX + 4f * density, bodyBottom - 6f * density,
            bladeBaseX - 3f * density, bodyBottom - 14f * density
        )
        bladePath.close()
        canvas.drawPath(bladePath, plowBladePaint)

        // Wheels
        val wheelR = 8.5f * density
        val wheelY = groundY - wheelR
        val w1x = left + plowWidth * 0.22f
        val w2x = left + plowWidth * 0.74f
        canvas.drawCircle(w1x, wheelY, wheelR, plowWheelPaint)
        canvas.drawCircle(w2x, wheelY, wheelR, plowWheelPaint)
        canvas.drawCircle(w1x, wheelY, wheelR * 0.45f, plowHubPaint)
        canvas.drawCircle(w2x, wheelY, wheelR * 0.45f, plowHubPaint)
    }
}
