package com.oreox.browser

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import android.view.animation.LinearInterpolator
import java.util.Random
import kotlin.math.cos
import kotlin.math.sin

/**
 * Premium deep-space backdrop for Liquid Glass: softly blurred aurora blobs,
 * a faint film grain and a cinematic vignette. Everything drifts slowly so the
 * glass above it shimmers without ever becoming distracting.
 */
class DriftingBlobsView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val grainPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val vignettePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val sheenPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var phase = 0f
    private var animator: ValueAnimator? = null

    private data class Blob(
        val color: Int,
        val baseX: Float,
        val baseY: Float,
        val radiusFactor: Float,
        val orbitX: Float,
        val orbitY: Float,
        val speed: Float,
        val alpha: Int
    )

    private val blobs = listOf(
        Blob(ThemeTokens.BLOB_BLUE, 0.22f, 0.18f, 0.62f, 0.13f, 0.09f, 1.0f, 96),
        Blob(ThemeTokens.BLOB_VIOLET, 0.82f, 0.38f, 0.70f, 0.11f, 0.12f, -0.78f, 88),
        Blob(ThemeTokens.BLOB_CYAN, 0.38f, 0.82f, 0.56f, 0.15f, 0.10f, 0.64f, 74),
        Blob(ThemeTokens.BLOB_MAGENTA, 0.90f, 0.92f, 0.42f, 0.09f, 0.08f, -0.55f, 52),
        Blob(ThemeTokens.BLOB_INDIGO, 0.08f, 0.62f, 0.46f, 0.08f, 0.10f, 0.46f, 58)
    )

    private val grainBitmap: Bitmap by lazy {
        val size = 128
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val random = Random(1919L)
        val pixels = IntArray(size * size)
        for (index in pixels.indices) {
            val bright = random.nextFloat() > 0.42f
            val alpha = if (bright) 16 else 7
            val value = if (bright) 255 else 0
            pixels[index] = Color.argb(alpha, value, value, value)
        }
        bitmap.setPixels(pixels, 0, size, 0, 0, size, size)
        bitmap
    }

    init {
        grainPaint.shader = BitmapShader(grainBitmap, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
        grainPaint.alpha = 120
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (!ThemeTokens.isReducedMotion(context)) {
            animator = ValueAnimator.ofFloat(0f, (Math.PI * 2).toFloat()).apply {
                duration = 30_000L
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
                b.alpha,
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

        // Aurora sheen near the top, like light hitting a curved display.
        sheenPaint.shader = LinearGradient(
            0f, 0f, w * 0.9f, h * 0.34f,
            intArrayOf(
                Color.argb(16, 173, 216, 255),
                Color.argb(6, 120, 160, 255),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.48f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, w, h * 0.5f, sheenPaint)

        // Film grain keeps gradients from banding and adds a tactile finish.
        canvas.drawRect(0f, 0f, w, h, grainPaint)

        // Cinematic vignette.
        vignettePaint.shader = RadialGradient(
            w * 0.5f,
            h * 0.42f,
            maxOf(w, h) * 0.78f,
            intArrayOf(Color.TRANSPARENT, Color.argb(52, 0, 0, 0), Color.argb(150, 0, 0, 0)),
            floatArrayOf(0.42f, 0.78f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, w, h, vignettePaint)
    }
}
