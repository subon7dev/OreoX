package com.oreox.browser

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import android.view.animation.LinearInterpolator
import kotlin.math.cos
import kotlin.math.sin

/**
 * Pure black (#000000) backdrop with 3 large, softly blurred, slowly drifting
 * silver/slate blobs behind all Liquid Glass surfaces.
 */
class DriftingBlobsView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var phase = 0f
    private var animator: ValueAnimator? = null

    private data class Blob(
        val color: Int,
        val baseX: Float,
        val baseY: Float,
        val radiusFactor: Float,
        val orbitX: Float,
        val orbitY: Float,
        val speed: Float
    )

    private val blobs = listOf(
        Blob(ThemeTokens.BLOB_SLATE_1, 0.25f, 0.22f, 0.55f, 0.12f, 0.08f, 1.0f),
        Blob(ThemeTokens.BLOB_SLATE_2, 0.78f, 0.45f, 0.62f, 0.10f, 0.11f, -0.8f),
        Blob(ThemeTokens.BLOB_SILVER, 0.42f, 0.80f, 0.50f, 0.14f, 0.09f, 0.65f)
    )

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (!ThemeTokens.isReducedMotion(context)) {
            animator = ValueAnimator.ofFloat(0f, (Math.PI * 2).toFloat()).apply {
                duration = 24_000L
                repeatCount = ValueAnimator.INFINITE
                interpolator = LinearInterpolator()
                addUpdateListener {
                    phase = it.animatedValue as Float
                    invalidate()
                }
                start()
            }
        }
    }

    override fun onDetachedFromWindow() {
        animator?.cancel()
        animator = null
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawColor(ThemeTokens.BG_BLACK)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val minDim = minOf(w, h)
        for (b in blobs) {
            val cx = w * (b.baseX + b.orbitX * cos((phase * b.speed).toDouble()).toFloat())
            val cy = h * (b.baseY + b.orbitY * sin((phase * b.speed).toDouble()).toFloat())
            val r = minDim * b.radiusFactor

            val centerColor = Color.argb(
                115,
                Color.red(b.color),
                Color.green(b.color),
                Color.blue(b.color)
            )
            paint.shader = RadialGradient(
                cx,
                cy,
                r,
                intArrayOf(centerColor, Color.TRANSPARENT),
                floatArrayOf(0f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawCircle(cx, cy, r, paint)
        }
    }
}
