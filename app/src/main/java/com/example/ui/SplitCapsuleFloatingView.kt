package com.example.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.view.View
import android.view.animation.LinearInterpolator
import kotlin.math.sin

/**
 * Animated Concept 3 Split Capsule brand mark used directly as the floating overlay button.
 * The diagonal negative-space channel divides the capsule into two halves matching its geometry:
 * right half (voice) and left half (one-shot MediaProjection screenshot).
 */
class SplitCapsuleFloatingView(context: Context) : View(context) {

    private val density = context.resources.displayMetrics.density
    private val leftPath = Path()
    private val rightPath = Path()
    private val sliverPath = Path()
    private val arcRect = RectF()
    private val ringRect = RectF()

    private val capsuleFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = COLOR_CAPSULE_DARK
    }

    private val capsuleStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.25f * density
        color = COLOR_CAPSULE_RIM
    }

    private val riddleRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.6f * density
        color = COLOR_GOLD
    }

    private val sliverPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = COLOR_GOLD
    }

    private val iconDotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = COLOR_IVORY
    }

    private val iconStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.55f * density
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = COLOR_IVORY_MUTED
    }

    private var currentState: PillState = PillState.IDLE
    private var riddlesModeActive: Boolean = false
    private var showScreenshotHalf: Boolean = true
    private var liveAmplitude: Float = 0f
    private var phase: Float = 0f
    private var animator: ValueAnimator? = null
    private val shimmerMatrix = Matrix()
    private val shimmerShader = LinearGradient(
        0f,
        -10f,
        0f,
        10f,
        intArrayOf(COLOR_GOLD_DIM, COLOR_IVORY, COLOR_GOLD_DIM),
        floatArrayOf(0f, 0.5f, 1f),
        Shader.TileMode.CLAMP,
    )

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        restartAnimationForState()
    }

    fun updateState(state: PillState) {
        if (currentState == state) return
        currentState = state
        if (state != PillState.RECORDING && state != PillState.CORRECTION_RECORDING) {
            liveAmplitude = 0f
        }
        restartAnimationForState()
        invalidate()
    }

    fun setRiddlesMode(active: Boolean) {
        if (riddlesModeActive == active) return
        riddlesModeActive = active
        invalidate()
    }

    fun setShowScreenshotHalf(show: Boolean) {
        if (showScreenshotHalf == show) return
        showScreenshotHalf = show
        invalidate()
    }

    fun updateAmplitude(normalized: Float) {
        liveAmplitude = normalized.coerceIn(0f, 1f)
        if (currentState == PillState.RECORDING || currentState == PillState.CORRECTION_RECORDING) {
            invalidate()
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        restartAnimationForState()
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        if (visibility == VISIBLE) {
            restartAnimationForState()
        } else {
            stopAnimator()
        }
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        if (isShown) {
            if (animator == null) restartAnimationForState()
        } else {
            stopAnimator()
        }
    }

    override fun onDetachedFromWindow() {
        stopAnimator()
        super.onDetachedFromWindow()
    }

    private fun stopAnimator() {
        animator?.cancel()
        animator = null
    }

    private fun restartAnimationForState() {
        stopAnimator()
        if (!isAttachedToWindow || !isShown) return
        val duration = when (currentState) {
            PillState.IDLE -> if (riddlesModeActive) 2200L else 3000L
            PillState.RECORDING, PillState.CORRECTION_RECORDING -> 760L
            PillState.SENDING -> 1150L
        }
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            this.duration = duration
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener { anim ->
                phase = anim.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val pad = 4f * density
        val drawW = (w - pad * 2f).coerceAtLeast(10f)
        val drawH = (h - pad * 2f).coerceAtLeast(10f)
        val scale = minOf(drawW / 60f, drawH / 30f)
        val ox = (w - 60f * scale) / 2f
        val oy = (h - 30f * scale) / 2f

        fun tx(x: Float): Float = ox + (x - 24f) * scale
        fun ty(y: Float): Float = oy + (y - 39f) * scale

        val pulseWave = 0.5f + 0.5f * sin(phase * Math.PI * 2.0).toFloat()
        val ampBoost = if (currentState == PillState.RECORDING || currentState == PillState.CORRECTION_RECORDING) {
            (0.25f + liveAmplitude * 0.75f)
        } else {
            0f
        }
        val slitExpand = ampBoost * 1.15f

        // Subtle outer matte-gold ring when Riddle Mode is active
        if (riddlesModeActive) {
            val ringPad = 2.2f * density
            ringRect.set(
                tx(24f) - ringPad,
                ty(39f) - ringPad,
                tx(84f) + ringPad,
                ty(69f) + ringPad,
            )
            riddleRingPaint.alpha = (155 + (pulseWave * 75).toInt()).coerceIn(0, 255)
            riddleRingPaint.color = when (currentState) {
                PillState.RECORDING, PillState.CORRECTION_RECORDING -> COLOR_CRIMSON
                else -> COLOR_GOLD
            }
            val r = ringRect.height() / 2f
            canvas.drawRoundRect(ringRect, r, r, riddleRingPaint)
        }

        // Capsule halves (Concept 3 exact geometry)
        capsuleFillPaint.color = if (riddlesModeActive) COLOR_CAPSULE_RIDDLE else COLOR_CAPSULE_DARK
        capsuleStrokePaint.color = when {
            currentState == PillState.RECORDING || currentState == PillState.CORRECTION_RECORDING -> COLOR_CRIMSON_SOFT
            riddlesModeActive -> COLOR_GOLD_SOFT
            else -> COLOR_CAPSULE_RIM
        }

        leftPath.reset()
        leftPath.moveTo(tx(39f), ty(39f))
        leftPath.lineTo(tx(55.5f - slitExpand * 0.5f), ty(39f))
        leftPath.lineTo(tx(46.5f - slitExpand * 0.5f), ty(69f))
        leftPath.lineTo(tx(39f), ty(69f))
        arcRect.set(tx(24f), ty(39f), tx(54f), ty(69f))
        leftPath.arcTo(arcRect, 90f, 180f, false)
        leftPath.close()

        rightPath.reset()
        rightPath.moveTo(tx(61.5f + slitExpand * 0.5f), ty(39f))
        rightPath.lineTo(tx(69f), ty(39f))
        arcRect.set(tx(54f), ty(39f), tx(84f), ty(69f))
        rightPath.arcTo(arcRect, -90f, 180f, false)
        rightPath.lineTo(tx(52.5f + slitExpand * 0.5f), ty(69f))
        rightPath.close()

        canvas.drawPath(leftPath, capsuleFillPaint)
        canvas.drawPath(rightPath, capsuleFillPaint)
        canvas.drawPath(leftPath, capsuleStrokePaint)
        canvas.drawPath(rightPath, capsuleStrokePaint)

        // Contained animated diagonal sliver
        val sliverHalfExtra = ampBoost * 0.85f
        val yInset = if (currentState == PillState.IDLE) {
            (1f - pulseWave) * 1.4f
        } else {
            0f
        }
        sliverPath.reset()
        sliverPath.moveTo(tx(56.05f - sliverHalfExtra), ty(43.5f + yInset))
        sliverPath.lineTo(tx(58.25f + sliverHalfExtra), ty(43.5f + yInset))
        sliverPath.lineTo(tx(51.95f + sliverHalfExtra), ty(64.5f - yInset))
        sliverPath.lineTo(tx(49.75f - sliverHalfExtra), ty(64.5f - yInset))
        sliverPath.close()

        when (currentState) {
            PillState.IDLE -> {
                sliverPaint.shader = null
                sliverPaint.color = COLOR_GOLD
                sliverPaint.alpha = if (riddlesModeActive) {
                    (205 + (pulseWave * 50).toInt()).coerceIn(0, 255)
                } else {
                    (175 + (pulseWave * 75).toInt()).coerceIn(0, 255)
                }
            }
            PillState.RECORDING, PillState.CORRECTION_RECORDING -> {
                sliverPaint.shader = null
                sliverPaint.color = if (currentState == PillState.CORRECTION_RECORDING) COLOR_GOLD else COLOR_CRIMSON
                sliverPaint.alpha = (210 + (pulseWave * 45).toInt()).coerceIn(0, 255)
            }
            PillState.SENDING -> {
                val sweepY = ty(36f + phase * 40f)
                sliverPaint.alpha = 255
                shimmerMatrix.setScale(1f, scale.coerceAtLeast(0.1f))
                shimmerMatrix.postTranslate(tx(54f), sweepY)
                shimmerShader.setLocalMatrix(shimmerMatrix)
                sliverPaint.shader = shimmerShader
            }
        }
        canvas.drawPath(sliverPath, sliverPaint)

        // Minimal micro-glyphs inside halves so split-tap actions are immediately recognizable
        // Right half: mic dot + tiny stand arc
        val micCx = tx(70.5f)
        val micCy = ty(53.5f)
        val micColor = when (currentState) {
            PillState.RECORDING -> COLOR_CRIMSON
            PillState.CORRECTION_RECORDING -> COLOR_GOLD
            else -> COLOR_IVORY
        }
        iconDotPaint.color = micColor
        canvas.drawCircle(micCx, micCy - 1.5f * scale, 2.35f * scale, iconDotPaint)
        iconStrokePaint.color = micColor
        arcRect.set(
            micCx - 3.7f * scale,
            micCy - 3.2f * scale,
            micCx + 3.7f * scale,
            micCy + 3.2f * scale,
        )
        canvas.drawArc(arcRect, 15f, 150f, false, iconStrokePaint)

        // Left half: subtle camera frame mark for MediaProjection screenshot
        if (showScreenshotHalf) {
            val camCx = tx(38.0f)
            val camCy = ty(54.0f)
            val half = 3.8f * scale
            iconStrokePaint.color = COLOR_IVORY_MUTED
            arcRect.set(camCx - half, camCy - half * 0.85f, camCx + half, camCy + half * 0.85f)
            canvas.drawRoundRect(arcRect, 1.5f * scale, 1.5f * scale, iconStrokePaint)
            iconDotPaint.color = if (riddlesModeActive) COLOR_GOLD else COLOR_IVORY_MUTED
            canvas.drawCircle(camCx, camCy, 1.4f * scale, iconDotPaint)
        }
    }

    companion object {
        private const val COLOR_CAPSULE_DARK = 0xEE111214.toInt()
        private const val COLOR_CAPSULE_RIDDLE = 0xF5191B1F.toInt()
        private const val COLOR_CAPSULE_RIM = 0x55F4EFE6.toInt()
        private const val COLOR_GOLD = 0xFFC7AB70.toInt()
        private const val COLOR_GOLD_SOFT = 0x99C7AB70.toInt()
        private const val COLOR_GOLD_DIM = 0xFF8A6D3B.toInt()
        private const val COLOR_IVORY = 0xFFF4EFE6.toInt()
        private const val COLOR_IVORY_MUTED = 0xCCF4EFE6.toInt()
        private const val COLOR_CRIMSON = 0xFFA63434.toInt()
        private const val COLOR_CRIMSON_SOFT = 0xBBA63434.toInt()
    }
}
