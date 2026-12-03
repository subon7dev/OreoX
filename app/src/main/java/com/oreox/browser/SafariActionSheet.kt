package com.oreox.browser

import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.DrawableRes
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetDialogFragment

/**
 * iOS Safari style action sheet: grouped rows, inline icons and a blue Cancel button.
 */
class SafariActionSheet(
    private val titleText: String? = null,
    private val actions: List<Action>
) : BottomSheetDialogFragment() {

    data class Action(
        val label: String,
        @DrawableRes val iconRes: Int,
        val tint: Int = ThemeTokens.ACCENT_BLUE,
        val checked: Boolean = false,
        val destructive: Boolean = false,
        val onClick: () -> Unit
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setStyle(STYLE_NORMAL, R.style.Theme_OreoX_BottomSheet)
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        val context = requireContext()
        val density = resources.displayMetrics.density
        fun dp(value: Int) = (value * density).toInt()

        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = ContextCompat.getDrawable(context, R.drawable.bg_ios_sheet)
            setPadding(0, dp(8), 0, dp(14))
        }

        val handle = View(context).apply {
            background = ContextCompat.getDrawable(context, R.drawable.bg_ios_handle)
            layoutParams = LinearLayout.LayoutParams(dp(36), dp(5)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
            }
        }
        root.addView(handle)

        if (!titleText.isNullOrBlank()) {
            root.addView(TextView(context).apply {
                text = titleText
                setTextColor(ThemeTokens.TEXT_SECONDARY)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                gravity = Gravity.CENTER
                maxLines = 1
                setPadding(dp(24), dp(14), dp(24), dp(12))
            })
        } else {
            root.addView(View(context).apply {
                layoutParams = LinearLayout.LayoutParams(1, dp(14))
            })
        }

        val group = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = ContextCompat.getDrawable(context, R.drawable.bg_ios_group)
            clipToOutline = true
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                setMargins(dp(12), 0, dp(12), 0)
            }
        }

        actions.forEachIndexed { index, action ->
            if (index > 0) {
                group.addView(View(context).apply {
                    setBackgroundColor(ContextCompat.getColor(context, R.color.ios_separator))
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        dp(1)
                    ).apply { marginStart = dp(52) }
                })
            }

            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(12), 0, dp(16), 0)
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    dp(54)
                )
                isClickable = true
                isFocusable = true
                foreground = selectableItemBackground(context)
            }

            val iconHolder = FrameLayout(context).apply {
                background = ContextCompat.getDrawable(context, R.drawable.bg_ios_action_icon)
                layoutParams = LinearLayout.LayoutParams(dp(30), dp(30))
            }
            iconHolder.addView(ImageView(context).apply {
                setImageResource(action.iconRes)
                setColorFilter(
                    if (action.destructive) {
                        ContextCompat.getColor(context, R.color.oreo_red)
                    } else {
                        action.tint
                    }
                )
                layoutParams = FrameLayout.LayoutParams(dp(18), dp(18), Gravity.CENTER)
            })

            val label = TextView(context).apply {
                text = action.label
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
                setTextColor(
                    if (action.destructive) {
                        ContextCompat.getColor(context, R.color.oreo_red)
                    } else {
                        ThemeTokens.TEXT_PRIMARY
                    }
                )
                maxLines = 1
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                    .apply { marginStart = dp(10) }
            }
            row.addView(iconHolder)
            row.addView(label)

            if (action.checked) {
                row.addView(ImageView(context).apply {
                    setImageResource(R.drawable.ic_safari_checkmark)
                    setColorFilter(ThemeTokens.ACCENT_BLUE)
                    layoutParams = LinearLayout.LayoutParams(dp(18), dp(18))
                })
            }

            row.setOnClickListener {
                dismissAllowingStateLoss()
                action.onClick()
            }
            group.addView(row)
        }
        root.addView(group)

        val cancel = TextView(context).apply {
            text = "Cancel"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
            setTextColor(ThemeTokens.ACCENT_BLUE)
            gravity = Gravity.CENTER
            background = ContextCompat.getDrawable(context, R.drawable.bg_ios_group)
            isClickable = true
            isFocusable = true
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(54)
            ).apply {
                setMargins(dp(12), dp(8), dp(12), 0)
            }
            setOnClickListener { dismissAllowingStateLoss() }
        }
        root.addView(cancel)

        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val nav = insets.getInsets(WindowInsetsCompat.Type.systemBars()).bottom
            view.setPadding(0, dp(8), 0, dp(14) + nav)
            insets
        }

        return root
    }

    override fun onStart() {
        super.onStart()
        val sheet = dialog as? BottomSheetDialog ?: return
        sheet.behavior.state = BottomSheetBehavior.STATE_EXPANDED
        sheet.behavior.skipCollapsed = true
        sheet.behavior.isDraggable = true
        sheet.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        sheet.window?.setDimAmount(0.32f)
        sheet.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)
            ?.setBackgroundColor(Color.TRANSPARENT)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching {
                sheet.window?.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
                sheet.window?.setBackgroundBlurRadius((30 * resources.displayMetrics.density).toInt())
            }
        }
    }
}

private fun selectableItemBackground(context: android.content.Context): android.graphics.drawable.Drawable? {
    val outValue = TypedValue()
    val found = context.theme.resolveAttribute(
        android.R.attr.selectableItemBackground,
        outValue,
        true
    )
    return if (found && outValue.resourceId != 0) {
        ContextCompat.getDrawable(context, outValue.resourceId)
    } else {
        null
    }
}
