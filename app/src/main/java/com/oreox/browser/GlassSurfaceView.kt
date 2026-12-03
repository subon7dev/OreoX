package com.oreox.browser

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.os.Build
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.FrameLayout

/**
 * Reusable premium Liquid Glass surface for OreoX.
 *
 * Android has no cross-API backdrop blur for arbitrary views, so this view
 * composites a physically-inspired optical stack instead:
 *   1. Deep tinted frost base with an ambient top-to-bottom falloff
 *   2. Diagonal refraction sweep + top dome bloom
 *   3. Inner glass thickness band (bright rim, dark lower bevel)
 *   4. Bottom bounce reflection so floating panels feel seated in light
 *   5. Finger-following specular highlight
 *   6. Chromatic-aberration fringe on the side bevels
 *   7. Hairline outer rim, optional blue focus ring and soft elevation shadow
 *   8. Spring press feedback (reduced-motion aware)
 */
open class GlassSurfaceView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : FrameLayout(context, attrs, defStyleAttr) {

    var cornerRadiusDp: Float = 26f
        set(value) {
            field = value
            invalidateOutline()
            invalidate()
        }

    var isPill: Boolean = false
        set(value) {
            field = value
            invalidateOutline()
            invalidate()
        }

    var isFocusRingActive: Boolean = false
        set(value) {
            field = value
            invalidate()
        }

    var frostedDarkBase: Boolean = false
        set(value) {
            field = value
            invalidate()
        }

    /** Optional colour wash, useful for accent glass. */
    var glassTint: Int = Color.TRANSPARENT
        set(value) {
            field = value
            invalidate()
        }

    var pressable: Boolean = true

    private val density = resources.displayMetrics.density
    private val rect = RectF()
    private val innerRect = RectF()
    private val clipPath = Path()

    private val basePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ambientPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bloomPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val domePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bouncePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val specularPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val edgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 7f * density
    }
    private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1f * density
    }
    private val shadePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.1f * density
    }
    private val chromaPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.4f * density
    }
    private val focusPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.6f * density
        color = ThemeTokens.GLASS_FOCUS_RING
    }
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    private var pointerX = -1f
    private var pointerY = -1f
    private var isPointerInside = false

    init {
        setWillNotDraw(false)
        elevation = 10f * density
        clipToOutline = false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            outlineAmbientShadowColor = Color.argb(150, 0, 0, 0)
            outlineSpotShadowColor = Color.argb(190, 0, 0, 0)
        }
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                if (view.width <= 0 || view.height <= 0) return
                val radius = if (isPill) {
                    view.height / 2f
                } else {
                    cornerRadiusDp * density
                }
                outline.setRoundRect(0, 0, view.width, view.height, radius)
                outline.alpha = if (frostedDarkBase) 0.92f else 0.8f
            }
        }
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                pointerX = ev.x
                pointerY = ev.y
                isPointerInside = true
                if (pressable && !ThemeTokens.isReducedMotion(context)) {
                    animate().scaleX(ThemeTokens.PRESS_SCALE)
                        .scaleY(ThemeTokens.PRESS_SCALE)
                        .setDuration(ThemeTokens.DURATION_PRESS_MS)
                        .setInterpolator(ThemeTokens.STANDARD_EASE)
                        .start()
                }
                invalidate()
            }
            MotionEvent.ACTION_MOVE -> {
                pointerX = ev.x
                pointerY = ev.y
                invalidate()
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                isPointerInside = false
                if (pressable && !ThemeTokens.isReducedMotion(context)) {
                    animate().scaleX(1f)
                        .scaleY(1f)
                        .setDuration(360L)
                        .setInterpolator(ThemeTokens.SPRING_EASE)
                        .start()
                }
                invalidate()
            }
        }
        return super.dispatchTouchEvent(ev)
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val radius = if (isPill) h / 2f else cornerRadiusDp * density
        rect.set(0f, 0f, w, h)

        clipPath.reset()
        clipPath.addRoundRect(rect, radius, radius, Path.Direction.CW)

        val save = canvas.save()
        canvas.clipPath(clipPath)

        // 1. Frosted base — deep, slightly blue smoky glass.
        basePaint.color = if (frostedDarkBase) {
            Color.argb(236, 14, 15, 19)
        } else {
            Color.argb(206, 18, 19, 24)
        }
        canvas.drawRoundRect(rect, radius, radius, basePaint)

        if (Color.alpha(glassTint) > 0) {
            basePaint.color = glassTint
            canvas.drawRoundRect(rect, radius, radius, basePaint)
        }

        // 2. Ambient falloff: liquid glass is brighter where light enters.
        ambientPaint.shader = LinearGradient(
            0f, 0f, 0f, h,
            intArrayOf(
                Color.argb(24, 255, 255, 255),
                Color.argb(6, 255, 255, 255),
                Color.argb(14, 0, 0, 0)
            ),
            floatArrayOf(0f, 0.45f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(rect, radius, radius, ambientPaint)

        // 3. Diagonal refraction sweep.
        fillPaint.shader = LinearGradient(
            0f, 0f, w, h,
            intArrayOf(
                Color.argb(30, 255, 255, 255),
                Color.argb(10, 255, 255, 255),
                Color.argb(2, 255, 255, 255)
            ),
            floatArrayOf(0f, 0.52f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(rect, radius, radius, fillPaint)

        // 4. Top bloom + soft dome light.
        bloomPaint.shader = LinearGradient(
            0f, 0f, 0f, h * 0.62f,
            intArrayOf(Color.argb(26, 255, 255, 255), Color.TRANSPARENT),
            null,
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, w, h * 0.62f, bloomPaint)

        domePaint.shader = RadialGradient(
            w * 0.30f, -h * 0.10f, w * 0.75f,
            intArrayOf(Color.argb(20, 255, 255, 255), Color.TRANSPARENT),
            null,
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, w, h, domePaint)

        // 5. Bevelled lens edge: light bends at the top, shadow pools below.
        innerRect.set(0f, 0f, w, h)
        edgePaint.shader = LinearGradient(
            0f, 0f, 0f, h,
            intArrayOf(
                Color.argb(52, 255, 255, 255),
                Color.argb(16, 255, 255, 255),
                Color.TRANSPARENT,
                Color.argb(10, 0, 0, 0),
                Color.argb(58, 0, 0, 0)
            ),
            floatArrayOf(0f, 0.14f, 0.5f, 0.82f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(innerRect, radius, radius, edgePaint)

        // 6. Bottom inner shade for depth.
        shadePaint.shader = LinearGradient(
            0f, h * 0.70f, 0f, h,
            intArrayOf(Color.TRANSPARENT, Color.argb(26, 0, 0, 0)),
            null,
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, h * 0.70f, w, h, shadePaint)

        // 7. Bounce light reflected from the surface below the panel.
        bouncePaint.shader = RadialGradient(
            w * 0.5f, h * 1.18f, w * 0.62f,
            intArrayOf(Color.argb(16, 200, 220, 255), Color.TRANSPARENT),
            null,
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, h * 0.55f, w, h, bouncePaint)

        // 8. Finger-following specular.
        if (isPointerInside && pointerX >= 0f && pointerY >= 0f) {
            val specRadius = 130f * density
            specularPaint.shader = RadialGradient(
                pointerX,
                pointerY,
                specRadius,
                intArrayOf(
                    Color.argb(74, 255, 255, 255),
                    Color.argb(20, 255, 255, 255),
                    Color.TRANSPARENT
                ),
                floatArrayOf(0f, 0.42f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawCircle(pointerX, pointerY, specRadius, specularPaint)
        }

        canvas.restoreToCount(save)

        // 9. Chromatic aberration fringe on the side bevels.
        chromaPaint.shader = LinearGradient(
            0f, 0f, w, 0f,
            intArrayOf(
                Color.argb(40, 10, 132, 255),
                Color.argb(10, 10, 132, 255),
                Color.TRANSPARENT,
                Color.TRANSPARENT,
                Color.argb(10, 255, 159, 10),
                Color.argb(40, 255, 159, 10)
            ),
            floatArrayOf(0f, 0.14f, 0.34f, 0.66f, 0.86f, 1f),
            Shader.TileMode.CLAMP
        )
        val chromaInset = 0.8f * density
        innerRect.set(chromaInset, chromaInset, w - chromaInset, h - chromaInset)
        canvas.drawRoundRect(innerRect, radius, radius, chromaPaint)

        // 10. Soft blue glow behind the focus ring while editing the address.
        if (isFocusRingActive) {
            glowPaint.shader = RadialGradient(
                w / 2f, h / 2f, maxOf(w, h) * 0.62f,
                intArrayOf(Color.argb(40, 10, 132, 255), Color.TRANSPARENT),
                null,
                Shader.TileMode.CLAMP
            )
            canvas.drawRoundRect(innerRect, radius, radius, glowPaint)
        }

        // 11. Hairline rim (or focus ring while editing the address).
        val halfStroke = 0.75f * density
        rect.set(halfStroke, halfStroke, w - halfStroke, h - halfStroke)
        if (isFocusRingActive) {
            canvas.drawRoundRect(rect, radius, radius, focusPaint)
        } else {
            borderPaint.shader = LinearGradient(
                0f, 0f, 0f, h,
                intArrayOf(
                    ThemeTokens.GLASS_BORDER_TOP,
                    ThemeTokens.GLASS_BORDER_INNER,
                    ThemeTokens.GLASS_BORDER_BOTTOM
                ),
                floatArrayOf(0f, 0.35f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawRoundRect(rect, radius, radius, borderPaint)
        }

        super.onDraw(canvas)
    }
}
