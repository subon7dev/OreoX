package com.oreox.browser

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.view.MotionEvent
import android.widget.FrameLayout

/**
 * Reusable Liquid Glass Surface for OreoX.
 *
 * Platform Blur & Glass Implementation Notes (Android 8.0+ / API 26+):
 * - Android's View system does not expose a cross-API real-time backdrop-filter blur
 *   (RenderEffect on API 31+ blurs the view's own content rather than arbitrary views behind it
 *   without a dedicated RenderNode / Surface pipeline).
 * - To maintain 60fps performance and full Android 8.0–15 compatibility with zero memory bloat,
 *   GlassSurfaceView renders a multi-layered optical glass stack:
 *   1. Soft drop shadow (28% black)
 *   2. Diagonal translucent white gradient fill (10% -> 18% white)
 *   3. Interactive 130dp radial specular highlight following pointer/finger coordinates
 *   4. 1dp inner border (18% white) + brighter 1.5dp top inner rim (60% white) + faint bottom rim
 *   5. Optional 1.5dp white focus ring (used when editing the address pill)
 *   6. Spring-based 0.92x press feedback (respecting reduced-motion accessibility settings).
 */
open class GlassSurfaceView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : FrameLayout(context, attrs, defStyleAttr) {

    var cornerRadiusDp: Float = 26f
        set(value) {
            field = value
            invalidate()
        }

    var isPill: Boolean = false
        set(value) {
            field = value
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

    var pressable: Boolean = true

    private val density = resources.displayMetrics.density
    private val rect = RectF()
    private val clipPath = Path()

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val darkBasePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(224, 18, 21, 29) // Frosted dark Safari-style base
    }
    private val specularPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1f * density
        color = ThemeTokens.GLASS_BORDER_INNER
    }
    private val topEdgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.5f * density
        color = ThemeTokens.GLASS_BORDER_TOP
    }
    private val bottomEdgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1f * density
        color = ThemeTokens.GLASS_BORDER_BOTTOM
    }
    private val focusPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.5f * density
        color = ThemeTokens.GLASS_FOCUS_RING
    }

    private var pointerX = -1f
    private var pointerY = -1f
    private var isPointerInside = false

    init {
        setWillNotDraw(false)
        elevation = 8f * density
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
                        .setDuration(320L)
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

        // 0. Optional frosted dark base (prevents background text bleed-through in bars/panels)
        if (frostedDarkBase) {
            canvas.drawRoundRect(rect, radius, radius, darkBasePaint)
        }

        // 1. Diagonal translucent glass fill (18% -> 8% white)
        fillPaint.shader = LinearGradient(
            0f, 0f, w, h,
            intArrayOf(
                Color.argb(52, 255, 255, 255),
                Color.argb(22, 255, 255, 255)
            ),
            null,
            Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(rect, radius, radius, fillPaint)

        // 2. Specular radial highlight following finger
        if (isPointerInside && pointerX >= 0f && pointerY >= 0f) {
            val specRadius = 130f * density
            specularPaint.shader = RadialGradient(
                pointerX,
                pointerY,
                specRadius,
                intArrayOf(Color.argb(72, 255, 255, 255), Color.TRANSPARENT),
                floatArrayOf(0f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawCircle(pointerX, pointerY, specRadius, specularPaint)
        }

        // 3. Top bright inner edge (~60% white) + faint bottom inner edge
        val insetTop = 0.75f * density
        canvas.drawLine(
            radius * 0.45f,
            insetTop,
            w - radius * 0.45f,
            insetTop,
            topEdgePaint
        )
        val insetBottom = h - 0.75f * density
        canvas.drawLine(
            radius * 0.45f,
            insetBottom,
            w - radius * 0.45f,
            insetBottom,
            bottomEdgePaint
        )

        canvas.restoreToCount(save)

        // 4. 1px inner border (18% white) or 1.5px white focus ring
        val halfStroke = 0.75f * density
        rect.set(halfStroke, halfStroke, w - halfStroke, h - halfStroke)
        canvas.drawRoundRect(
            rect,
            radius,
            radius,
            if (isFocusRingActive) focusPaint else borderPaint
        )

        super.onDraw(canvas)
    }
}
