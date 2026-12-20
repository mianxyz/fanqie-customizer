package io.github.mianxyz.fanqiecustomizer

import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.ClipDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.RippleDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import kotlin.math.min
import kotlin.math.roundToInt

/** Shared monochrome frosted-glass styling for ShelfPanel and OfflinePanel. */
internal object DownloadUiStyle {
    data class Palette(val night: Boolean) {
        val cardBg: Int get() = if (night) 0xE81C1E24.toInt() else 0xEEFFFFFF.toInt()
        val cardStroke: Int get() = if (night) 0x30FFFFFF else 0x1F000000
        val surfaceBg: Int get() = if (night) 0x14FFFFFF else 0x0C181B22
        val surfaceStroke: Int get() = if (night) 0x22FFFFFF else 0x14000000
        val divider: Int get() = if (night) 0x18FFFFFF else 0x12000000
        val ink: Int get() = if (night) 0xFFF5F7FA.toInt() else 0xFF181B22.toInt()
        val sub: Int get() = if (night) 0xB3FFFFFF.toInt() else 0x99181B22.toInt()
        val muted: Int get() = if (night) 0x80FFFFFF.toInt() else 0x70181B22
        val primaryTop: Int get() = if (night) 0xF2F7F8FC.toInt() else 0xF0262A34.toInt()
        val primaryBottom: Int get() = if (night) 0xDCEEF1F6.toInt() else 0xE2181B22.toInt()
        val primaryStroke: Int get() = if (night) 0x66FFFFFF else 0x24FFFFFF
        val primaryText: Int get() = if (night) 0xFF17191F.toInt() else 0xFFFFFFFF.toInt()
        val primaryRipple: Int get() = if (night) 0x1F000000 else 0x28FFFFFF
        val secondaryBg: Int get() = if (night) 0x18FFFFFF else 0x121A1D24
        val secondaryStroke: Int get() = if (night) 0x2EFFFFFF else 0x1C000000
        val secondaryText: Int get() = if (night) 0xEBEEF1F6.toInt() else 0xFF2E333E.toInt()
        val secondaryRipple: Int get() = if (night) 0x26FFFFFF else 0x14000000
        val chipBg: Int get() = if (night) 0x24FFFFFF else 0x14181B22
        val chipStroke: Int get() = if (night) 0x38FFFFFF else 0x20000000
        val chipText: Int get() = if (night) 0xF2F4F6FA.toInt() else 0xFF1C2028.toInt()
        val progressTrack: Int get() = if (night) 0x24FFFFFF else 0x1A181B22
        val progressFill: Int get() = if (night) 0xEEF2F5FA.toInt() else 0xFF1E222A.toInt()
        val dimAmount: Float get() = if (night) 0.28f else 0.20f
        val checkTint: ColorStateList
            get() = ColorStateList(
                arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                intArrayOf(
                    if (night) 0xFFF2F5FA.toInt() else 0xFF1E222A.toInt(),
                    if (night) 0x70FFFFFF else 0x55181B22
                )
            )
    }

    fun palette(context: Context): Palette = Palette(HostTheme.isNight(context))

    fun dp(c: Context, v: Int): Int = (v * c.resources.displayMetrics.density).roundToInt()

    fun dpf(c: Context, v: Float): Float = v * c.resources.displayMetrics.density

    fun strokePx(c: Context): Int = maxOf(1, dpf(c, 0.75f).roundToInt())

    fun shape(c: Context, fill: Int, stroke: Int, radiusDp: Float): GradientDrawable =
        GradientDrawable().apply {
            setColor(fill)
            cornerRadius = dpf(c, radiusDp)
            if (stroke != 0) setStroke(strokePx(c), stroke)
        }

    fun pillGradient(c: Context, top: Int, bottom: Int, stroke: Int, radiusDp: Float): GradientDrawable =
        GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(top, bottom)).apply {
            cornerRadius = dpf(c, radiusDp)
            if (stroke != 0) setStroke(strokePx(c), stroke)
        }

    fun ripple(c: Context, base: Drawable, rippleColor: Int, radiusDp: Float): RippleDrawable =
        RippleDrawable(
            ColorStateList.valueOf(rippleColor),
            base,
            shape(c, 0xFFFFFFFF.toInt(), 0, radiusDp)
        )

    fun chipDrawable(c: Context, p: Palette, radiusDp: Float = 16f): RippleDrawable =
        ripple(c, shape(c, p.chipBg, p.chipStroke, radiusDp), p.secondaryRipple, radiusDp)

    fun pillButton(
        c: Context,
        p: Palette,
        text: String,
        primary: Boolean,
        heightDp: Int = 44,
        textSizeSp: Float = 14f,
        click: View.OnClickListener? = null
    ): TextView = TextView(c).apply {
        val radius = heightDp * 0.5f
        this.text = text
        textSize = textSizeSp
        typeface = Typeface.DEFAULT_BOLD
        gravity = Gravity.CENTER
        minHeight = dp(c, heightDp)
        setPadding(dp(c, 14), dp(c, 8), dp(c, 14), dp(c, 8))
        setTextColor(if (primary) p.primaryText else p.secondaryText)
        val base = if (primary) {
            pillGradient(c, p.primaryTop, p.primaryBottom, p.primaryStroke, radius)
        } else {
            shape(c, p.secondaryBg, p.secondaryStroke, radius)
        }
        background = ripple(c, base, if (primary) p.primaryRipple else p.secondaryRipple, radius)
        isFocusable = true
        if (click != null) setOnClickListener(click)
    }

    fun closePill(c: Context, p: Palette, onClose: () -> Unit): TextView = TextView(c).apply {
        text = "×"
        textSize = 18f
        gravity = Gravity.CENTER
        setTextColor(p.sub)
        contentDescription = "关闭"
        background = ripple(c, shape(c, p.surfaceBg, p.surfaceStroke, 16f), p.secondaryRipple, 16f)
        setOnClickListener { onClose() }
    }

    fun surfaceCard(c: Context, p: Palette, radiusDp: Float = 18f): LinearLayout = LinearLayout(c).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(c, 15), dp(c, 13), dp(c, 15), dp(c, 13))
        background = shape(c, p.surfaceBg, p.surfaceStroke, radiusDp)
    }

    fun glassCard(c: Context, p: Palette, radiusDp: Float = 28f): LinearLayout = LinearLayout(c).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(c, 22), dp(c, 20), dp(c, 22), dp(c, 20))
        background = shape(c, p.cardBg, p.cardStroke, radiusDp)
        elevation = dpf(c, 8f)
    }

    fun progressBar(c: Context, p: Palette): ProgressBar =
        ProgressBar(c, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 1000
            val track = shape(c, p.progressTrack, 0, 4f)
            val fill = ClipDrawable(
                shape(c, p.progressFill, 0, 4f),
                Gravity.START,
                ClipDrawable.HORIZONTAL
            )
            progressDrawable = LayerDrawable(arrayOf(track, fill)).apply {
                setId(0, android.R.id.background)
                setId(1, android.R.id.progress)
            }
            isIndeterminate = false
        }

    fun checkBox(c: Context, p: Palette, text: String, checked: Boolean): CheckBox = CheckBox(c).apply {
        this.text = text
        this.isChecked = checked
        setTextColor(p.ink)
        textSize = 14f
        buttonTintList = p.checkTint
        minHeight = dp(c, 40)
        setPadding(dp(c, 6), 0, dp(c, 8), 0)
    }

    fun hairline(c: Context, p: Palette): View = View(c).apply {
        setBackgroundColor(p.divider)
    }

    fun attachGlassDialog(a: Activity, d: Dialog, card: LinearLayout, p: Palette): Window? {
        d.requestWindowFeature(Window.FEATURE_NO_TITLE)
        d.setContentView(card)
        val w = d.window
        if (w != null) {
            w.setBackgroundDrawableResource(android.R.color.transparent)
            w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            val lp = w.attributes
            lp.dimAmount = p.dimAmount
            w.attributes = lp
        }
        GlobalGlassSurfaces.decorateDialog(a, card)
        return w
    }

    fun layoutDialog(a: Activity, w: Window?, maxWidthDp: Int = 360) {
        if (w == null) return
        val maxW = min(dp(a, maxWidthDp), a.resources.displayMetrics.widthPixels - dp(a, 36))
        w.setLayout(maxW, ViewGroup.LayoutParams.WRAP_CONTENT)
    }

    fun showNotice(
        a: Activity,
        titleText: String,
        messageText: String,
        confirmText: String,
        cancelText: String? = null,
        onConfirm: (() -> Unit)? = null
    ): Dialog {
        val p = palette(a)
        val d = Dialog(a)
        val card = glassCard(a, p, 26f).apply {
            setPadding(dp(a, 22), dp(a, 22), dp(a, 22), dp(a, 20))
        }
        card.addView(TextView(a).apply {
            text = titleText
            textSize = 17f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(p.ink)
            gravity = Gravity.CENTER_HORIZONTAL
        })
        card.addView(TextView(a).apply {
            text = messageText
            textSize = 13.5f
            setTextColor(p.sub)
            gravity = Gravity.CENTER_HORIZONTAL
            setLineSpacing(dpf(a, 2f), 1f)
            setPadding(0, dp(a, 10), 0, dp(a, 20))
        })
        val row = LinearLayout(a).apply { orientation = LinearLayout.HORIZONTAL }
        if (cancelText != null) {
            val cancelBtn = pillButton(a, p, cancelText, false, 42, 14f) { d.dismiss() }
            row.addView(cancelBtn, LinearLayout.LayoutParams(0, dp(a, 42), 1f).apply {
                rightMargin = dp(a, 10)
            })
        }
        val okBtn = pillButton(a, p, confirmText, true, 42, 14f) {
            d.dismiss()
            onConfirm?.invoke()
        }
        row.addView(okBtn, LinearLayout.LayoutParams(0, dp(a, 42), 1f))
        card.addView(row, LinearLayout.LayoutParams(-1, -2))
        val w = attachGlassDialog(a, d, card, p)
        d.show()
        layoutDialog(a, w, 310)
        return d
    }
}
