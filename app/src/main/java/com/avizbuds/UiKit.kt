package com.avizbuds

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.provider.Settings
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Obsidian/Ink hardware console palette combining unslop's neutral ramp discipline
 * with Earphones_1.0's electric cyan Bluetooth accent.
 */
object Palette {
    val BG = Color.parseColor("#0B0D14")
    val CARD = Color.parseColor("#11141C")
    val RAISED = Color.parseColor("#1A1E28")
    val TRACK = Color.parseColor("#232938")
    val HAIRLINE = Color.argb(22, 238, 240, 245)      // ~8.5% primary text
    val HAIRLINE_STRONG = Color.argb(38, 238, 240, 245)
    val TEXT_PRIMARY = Color.parseColor("#EEF0F5")
    val TEXT_SECONDARY = Color.parseColor("#A3A9B8")
    val TEXT_MUTED = Color.parseColor("#7A8296")
    val ACCENT = Color.parseColor("#22D3EE")          // Bluetooth cyan (Earphones_1.0)
    val ACCENT_SOFT = Color.argb(30, 34, 211, 238)
    val POSITIVE = Color.parseColor("#4CC38A")        // Battery >= 30%
    val WARNING = Color.parseColor("#D9A043")         // Battery 16–29%
    val NEGATIVE = Color.parseColor("#E5484D")        // Battery <= 15%
    val RIPPLE_DARK = Color.argb(36, 11, 13, 20)
    val RIPPLE_LIGHT = Color.argb(24, 238, 240, 245)
}

object Motion {
    // Single ease-out curve everywhere (unslop discipline, zero bounce).
    val EASE_OUT = PathInterpolator(0.22f, 1f, 0.36f, 1f)
    const val FEEDBACK_MS = 160L
    const val SWITCH_MS = 220L
    const val SCREEN_ENTER_MS = 320L
    const val STAGGER_MS = 45L
    const val RING_SWEEP_MS = 460L
    const val POPUP_ENTER_MS = 300L
    const val POPUP_EXIT_MS = 220L
    const val POPUP_DELAY_MS = 2200L

    fun reduced(c: Context): Boolean {
        if (!ValueAnimator.areAnimatorsEnabled()) return true
        val scale = runCatching {
            Settings.Global.getFloat(c.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        }.getOrDefault(1f)
        return scale == 0f
    }
}

fun Context.dp(value: Int): Int =
    TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value.toFloat(), resources.displayMetrics).toInt()

fun Context.dpf(value: Float): Float =
    TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value, resources.displayMetrics)

fun mediumTypeface(): Typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
fun regularTypeface(): Typeface = Typeface.create("sans-serif", Typeface.NORMAL)

fun roundedBg(
    c: Context,
    fill: Int,
    radiusDp: Float,
    strokeColor: Int = Color.TRANSPARENT,
    strokeDp: Float = 1f
) = GradientDrawable().apply {
    setColor(fill)
    cornerRadius = c.dpf(radiusDp)
    if (strokeColor != Color.TRANSPARENT) {
        setStroke(c.dpf(strokeDp).toInt().coerceAtLeast(1), strokeColor)
    }
}

fun batteryColor(level: Int): Int = when {
    level !in 0..100 -> Palette.TEXT_MUTED
    level <= 15 -> Palette.NEGATIVE
    level <= 29 -> Palette.WARNING
    else -> Palette.POSITIVE
}

enum class GlyphKind {
    NECKBAND, BUDS, HEADPHONES, BLUETOOTH, REFRESH, VOLUME, WAVE, STOP, EXTERNAL
}

fun DeviceKind.toGlyph(): GlyphKind = when (this) {
    DeviceKind.NECKBAND -> GlyphKind.NECKBAND
    DeviceKind.BUDS -> GlyphKind.BUDS
    DeviceKind.HEADPHONES -> GlyphKind.HEADPHONES
}

/** Crisp 1.5dp single-stroke geometric icons drawn natively with zero external assets. */
class DeviceGlyphView(
    c: Context,
    private val kind: GlyphKind,
    tint: Int
) : View(c) {
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = tint
        style = Paint.Style.STROKE
        strokeWidth = c.dpf(1.5f)
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = tint
        style = Paint.Style.FILL
    }
    private val path = Path()
    private val rect = RectF()

    fun setTint(color: Int) {
        stroke.color = color
        fill.color = color
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        val u = minOf(width, height) / 24f

        when (kind) {
            GlyphKind.NECKBAND -> {
                path.reset()
                path.moveTo(cx - 6f * u, cy + 5.2f * u)
                path.cubicTo(cx - 10f * u, cy - 3f * u, cx - 5f * u, cy - 8f * u, cx, cy - 8f * u)
                path.cubicTo(cx + 5f * u, cy - 8f * u, cx + 10f * u, cy - 3f * u, cx + 6f * u, cy + 5.2f * u)
                canvas.drawPath(path, stroke)
                canvas.drawCircle(cx - 6f * u, cy + 6.4f * u, 2f * u, stroke)
                canvas.drawCircle(cx + 6f * u, cy + 6.4f * u, 2f * u, stroke)
            }
            GlyphKind.BUDS -> {
                rect.set(cx - 7.5f * u, cy - 6.5f * u, cx - 1.5f * u, cy - 0.5f * u)
                canvas.drawOval(rect, stroke)
                canvas.drawLine(cx - 3.5f * u, cy - 0.5f * u, cx - 3.5f * u, cy + 7f * u, stroke)
                rect.set(cx + 1.5f * u, cy - 6.5f * u, cx + 7.5f * u, cy - 0.5f * u)
                canvas.drawOval(rect, stroke)
                canvas.drawLine(cx + 3.5f * u, cy - 0.5f * u, cx + 3.5f * u, cy + 7f * u, stroke)
            }
            GlyphKind.HEADPHONES -> {
                rect.set(cx - 7.5f * u, cy - 7f * u, cx + 7.5f * u, cy + 8f * u)
                canvas.drawArc(rect, 180f, 180f, false, stroke)
                rect.set(cx - 8f * u, cy + 0.5f * u, cx - 4.2f * u, cy + 6.5f * u)
                canvas.drawRoundRect(rect, 1.5f * u, 1.5f * u, stroke)
                rect.set(cx + 4.2f * u, cy + 0.5f * u, cx + 8f * u, cy + 6.5f * u)
                canvas.drawRoundRect(rect, 1.5f * u, 1.5f * u, stroke)
            }
            GlyphKind.BLUETOOTH -> {
                path.reset()
                path.moveTo(cx - 4.5f * u, cy - 3.5f * u)
                path.lineTo(cx + 4.5f * u, cy + 3.5f * u)
                path.lineTo(cx, cy + 8f * u)
                path.lineTo(cx, cy - 8f * u)
                path.lineTo(cx + 4.5f * u, cy - 3.5f * u)
                path.lineTo(cx - 4.5f * u, cy + 3.5f * u)
                canvas.drawPath(path, stroke)
            }
            GlyphKind.REFRESH -> {
                rect.set(cx - 6.5f * u, cy - 6.5f * u, cx + 6.5f * u, cy + 6.5f * u)
                canvas.drawArc(rect, -60f, 290f, false, stroke)
                path.reset()
                path.moveTo(cx + 2.5f * u, cy - 8f * u)
                path.lineTo(cx + 4.2f * u, cy - 4.8f * u)
                path.lineTo(cx + 0.8f * u, cy - 4.8f * u)
                canvas.drawPath(path, stroke)
            }
            GlyphKind.VOLUME -> {
                path.reset()
                path.moveTo(cx - 6.5f * u, cy - 2.5f * u)
                path.lineTo(cx - 3f * u, cy - 2.5f * u)
                path.lineTo(cx + 1.5f * u, cy - 6f * u)
                path.lineTo(cx + 1.5f * u, cy + 6f * u)
                path.lineTo(cx - 3f * u, cy + 2.5f * u)
                path.lineTo(cx - 6.5f * u, cy + 2.5f * u)
                path.close()
                canvas.drawPath(path, stroke)
                rect.set(cx + 0.5f * u, cy - 4.5f * u, cx + 6.5f * u, cy + 4.5f * u)
                canvas.drawArc(rect, -45f, 90f, false, stroke)
            }
            GlyphKind.WAVE -> {
                canvas.drawLine(cx - 7f * u, cy, cx - 5f * u, cy, stroke)
                canvas.drawLine(cx - 3f * u, cy - 4.5f * u, cx - 3f * u, cy + 4.5f * u, stroke)
                canvas.drawLine(cx, cy - 7f * u, cx, cy + 7f * u, stroke)
                canvas.drawLine(cx + 3f * u, cy - 3.5f * u, cx + 3f * u, cy + 3.5f * u, stroke)
                canvas.drawLine(cx + 5f * u, cy, cx + 7f * u, cy, stroke)
            }
            GlyphKind.STOP -> {
                rect.set(cx - 5f * u, cy - 5f * u, cx + 5f * u, cy + 5f * u)
                canvas.drawRoundRect(rect, 1.5f * u, 1.5f * u, fill)
            }
            GlyphKind.EXTERNAL -> {
                path.reset()
                path.moveTo(cx - 5f * u, cy + 5f * u)
                path.lineTo(cx + 5f * u, cy - 5f * u)
                path.moveTo(cx - 0.5f * u, cy - 5f * u)
                path.lineTo(cx + 5f * u, cy - 5f * u)
                path.lineTo(cx + 5f * u, cy + 0.5f * u)
                canvas.drawPath(path, stroke)
            }
        }
    }
}

class StatusDotView(c: Context, private val dotColor: Int) : View(c) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = dotColor
        style = Paint.Style.FILL
    }
    override fun onDraw(canvas: Canvas) {
        val r = minOf(width, height) / 2f
        canvas.drawCircle(width / 2f, height / 2f, r, paint)
    }
}

/**
 * Circular arc battery gauge adapted from open-ui 1464571919's progress-fill cue,
 * rendered with unslop's quiet matte styling and ease-out sweep (no bounce/confetti).
 */
class BatteryRingView(
    c: Context,
    private val level: Int,
    private val strokeDp: Float = 4f,
    private val labelSizeSp: Float = 13f,
    private val showCenterText: Boolean = true,
    animateOnAttach: Boolean = false
) : View(c) {
    private var progress = if (level in 0..100) {
        if (animateOnAttach && !Motion.reduced(c)) 0f else level / 100f
    } else 0f
    private val shouldAnimate = animateOnAttach && level in 0..100 && !Motion.reduced(c)
    private var animator: ValueAnimator? = null

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Palette.TRACK
        style = Paint.Style.STROKE
        strokeWidth = c.dpf(strokeDp)
        strokeCap = Paint.Cap.ROUND
    }
    private val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = batteryColor(level)
        style = Paint.Style.STROKE
        strokeWidth = c.dpf(strokeDp)
        strokeCap = Paint.Cap.ROUND
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = if (level in 0..100) Palette.TEXT_PRIMARY else Palette.TEXT_MUTED
        textAlign = Paint.Align.CENTER
        typeface = mediumTypeface()
        textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, labelSizeSp, c.resources.displayMetrics)
        fontFeatureSettings = "tnum"
    }
    private val rect = RectF()

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (shouldAnimate) {
            animator?.cancel()
            animator = ValueAnimator.ofFloat(0f, level / 100f).apply {
                duration = Motion.RING_SWEEP_MS
                interpolator = Motion.EASE_OUT
                addUpdateListener {
                    progress = it.animatedValue as Float
                    invalidate()
                }
                start()
            }
        }
    }

    override fun onDetachedFromWindow() {
        animator?.cancel()
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        val inset = trackPaint.strokeWidth / 2f + context.dpf(1f)
        rect.set(inset, inset, width - inset, height - inset)
        canvas.drawArc(rect, 0f, 360f, false, trackPaint)
        if (level in 0..100 && progress > 0.005f) {
            canvas.drawArc(rect, -90f, progress * 360f, false, arcPaint)
        }
        if (showCenterText) {
            val label = if (level in 0..100) "$level" else "—"
            val y = height / 2f - (textPaint.descent() + textPaint.ascent()) / 2f
            canvas.drawText(label, width / 2f, y, textPaint)
        }
    }
}

fun batteryMeter(c: Context, level: Int, heightDp: Int = 5): View {
    val track = FrameLayout(c).apply {
        background = roundedBg(c, Palette.TRACK, heightDp / 2f)
        clipChildren = true
        clipToOutline = true
    }
    if (level in 0..100) {
        val fill = View(c).apply {
            background = roundedBg(c, batteryColor(level), heightDp / 2f)
            pivotX = 0f
            scaleX = (level / 100f).coerceIn(0f, 1f)
        }
        track.addView(
            fill,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        )
    }
    return track
}

fun statusChip(c: Context, text: String, accent: Boolean = false): TextView = TextView(c).apply {
    this.text = text
    textSize = 11f
    typeface = mediumTypeface()
    fontFeatureSettings = "tnum"
    setTextColor(if (accent) Palette.ACCENT else Palette.TEXT_SECONDARY)
    setPadding(c.dp(8), c.dp(4), c.dp(8), c.dp(4))
    includeFontPadding = false
    background = roundedBg(
        c,
        if (accent) Palette.ACCENT_SOFT else Palette.RAISED,
        6f,
        if (accent) Color.argb(65, 34, 211, 238) else Palette.HAIRLINE,
        1f
    )
}

/**
 * Sliding-indicator segmented control inspired by open-ui 1785809512
 * (Nothing X Theme Picker Interaction): selection pill smoothly glides to the tapped option.
 */
class SegmentedPicker(
    c: Context,
    private val options: List<String>,
    selectedIndex: Int,
    private val onSelect: (Int) -> Unit
) : FrameLayout(c) {
    private val indicator = View(c)
    private val row = LinearLayout(c)
    private val labels = mutableListOf<TextView>()
    private var currentIdx = selectedIndex.coerceIn(0, (options.size - 1).coerceAtLeast(0))

    init {
        val pad = c.dp(4)
        setPadding(pad, pad, pad, pad)
        background = roundedBg(c, Palette.CARD, 12f, Palette.HAIRLINE, 1f)

        indicator.background = roundedBg(c, Palette.RAISED, 8f, Palette.HAIRLINE_STRONG, 1f)
        addView(indicator, LayoutParams(0, LayoutParams.MATCH_PARENT))

        row.orientation = LinearLayout.HORIZONTAL
        options.forEachIndexed { idx, label ->
            val tv = TextView(c).apply {
                text = label
                textSize = 13f
                typeface = mediumTypeface()
                gravity = Gravity.CENTER
                minHeight = c.dp(36)
                includeFontPadding = false
                setTextColor(if (idx == currentIdx) Palette.TEXT_PRIMARY else Palette.TEXT_MUTED)
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    if (idx != currentIdx) {
                        select(idx, animate = true)
                        onSelect(idx)
                    }
                }
            }
            labels += tv
            row.addView(tv, LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        }
        addView(row, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
    }

    fun select(idx: Int, animate: Boolean = false) {
        currentIdx = idx.coerceIn(0, (options.size - 1).coerceAtLeast(0))
        labels.forEachIndexed { i, tv ->
            tv.setTextColor(if (i == currentIdx) Palette.TEXT_PRIMARY else Palette.TEXT_MUTED)
        }
        if (width > 0) positionIndicator(animate && !Motion.reduced(context))
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        val innerW = (width - paddingLeft - paddingRight).coerceAtLeast(0)
        val itemW = if (options.isNotEmpty()) innerW / options.size else 0
        val lp = indicator.layoutParams
        if (lp.width != itemW) {
            lp.width = itemW
            indicator.layoutParams = lp
        }
        positionIndicator(animate = false)
    }

    private fun positionIndicator(animate: Boolean) {
        val innerW = (width - paddingLeft - paddingRight).coerceAtLeast(0)
        val itemW = if (options.isNotEmpty()) innerW / options.size.toFloat() else 0f
        val targetX = itemW * currentIdx
        if (animate) {
            indicator.animate().translationX(targetX).setDuration(Motion.SWITCH_MS)
                .setInterpolator(Motion.EASE_OUT).start()
        } else {
            indicator.translationX = targetX
        }
    }
}

/** Minimal animated toggle switch with smooth ease-out thumb glide. */
class MinimalSwitch(
    c: Context,
    initial: Boolean,
    private val onChanged: (Boolean) -> Unit
) : View(c) {
    private var checked = initial
    private var pos = if (initial) 1f else 0f
    private var anim: ValueAnimator? = null
    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = c.dpf(1f)
        color = Palette.HAIRLINE_STRONG
    }
    private val knobPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()

    init {
        isClickable = true
        isFocusable = true
        minimumWidth = c.dp(44)
        minimumHeight = c.dp(26)
        setOnClickListener {
            checked = !checked
            animateTo(if (checked) 1f else 0f)
            onChanged(checked)
        }
    }

    private fun animateTo(target: Float) {
        anim?.cancel()
        if (Motion.reduced(context)) {
            pos = target
            invalidate()
            return
        }
        anim = ValueAnimator.ofFloat(pos, target).apply {
            duration = Motion.FEEDBACK_MS
            interpolator = Motion.EASE_OUT
            addUpdateListener {
                pos = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(context.dp(44), context.dp(26))
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val r = h / 2f
        val halfStroke = borderPaint.strokeWidth / 2f
        rect.set(halfStroke, halfStroke, w - halfStroke, h - halfStroke)
        trackPaint.color = blendColor(Palette.RAISED, Palette.ACCENT, pos)
        canvas.drawRoundRect(rect, r, r, trackPaint)
        if (pos < 0.99f) {
            borderPaint.alpha = ((1f - pos) * 255).toInt().coerceIn(0, 255)
            canvas.drawRoundRect(rect, r, r, borderPaint)
        }
        val pad = context.dpf(3f)
        val knobR = (h - pad * 2f) / 2f
        val cx = pad + knobR + pos * (w - pad * 2f - knobR * 2f)
        knobPaint.color = blendColor(Palette.TEXT_SECONDARY, Palette.BG, pos)
        canvas.drawCircle(cx, h / 2f, knobR, knobPaint)
    }

    private fun blendColor(from: Int, to: Int, t: Float): Int {
        val a = (Color.alpha(from) + (Color.alpha(to) - Color.alpha(from)) * t).toInt()
        val r = (Color.red(from) + (Color.red(to) - Color.red(from)) * t).toInt()
        val g = (Color.green(from) + (Color.green(to) - Color.green(from)) * t).toInt()
        val b = (Color.blue(from) + (Color.blue(to) - Color.blue(from)) * t).toInt()
        return Color.argb(a, r, g, b)
    }
}

fun actionButton(
    c: Context,
    label: String,
    primary: Boolean,
    activeAccent: Boolean = false,
    icon: GlyphKind? = null,
    onClick: () -> Unit
): LinearLayout {
    val bg = when {
        primary -> Palette.TEXT_PRIMARY
        activeAccent -> Palette.ACCENT_SOFT
        else -> Palette.RAISED
    }
    val fg = when {
        primary -> Palette.BG
        activeAccent -> Palette.ACCENT
        else -> Palette.TEXT_PRIMARY
    }
    val stroke = when {
        primary -> Color.TRANSPARENT
        activeAccent -> Color.argb(80, 34, 211, 238)
        else -> Palette.HAIRLINE
    }
    val ripple = if (primary) Palette.RIPPLE_DARK else Palette.RIPPLE_LIGHT

    return LinearLayout(c).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER
        minimumHeight = c.dp(44)
        setPadding(c.dp(14), c.dp(10), c.dp(14), c.dp(10))
        isClickable = true
        isFocusable = true
        background = RippleDrawable(
            ColorStateList.valueOf(ripple),
            roundedBg(c, bg, 10f, stroke, 1f),
            roundedBg(c, Color.WHITE, 10f)
        )
        if (icon != null) {
            addView(
                DeviceGlyphView(c, icon, fg),
                LinearLayout.LayoutParams(c.dp(16), c.dp(16)).apply { rightMargin = c.dp(8) }
            )
        }
        addView(TextView(c).apply {
            text = label
            textSize = 13f
            typeface = mediumTypeface()
            setTextColor(fg)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            includeFontPadding = false
        })
        setOnClickListener {
            if (!Motion.reduced(c)) {
                animate().scaleX(0.98f).scaleY(0.98f).setDuration(80L).setInterpolator(Motion.EASE_OUT)
                    .withEndAction {
                        animate().scaleX(1f).scaleY(1f).setDuration(140L).setInterpolator(Motion.EASE_OUT).start()
                    }.start()
            }
            onClick()
        }
    }
}

fun toggleRow(
    c: Context,
    title: String,
    subtitle: String,
    checked: Boolean,
    onChanged: (Boolean) -> Unit
): LinearLayout = LinearLayout(c).apply {
    orientation = LinearLayout.HORIZONTAL
    gravity = Gravity.CENTER_VERTICAL
    setPadding(0, c.dp(8), 0, c.dp(8))

    val col = LinearLayout(c).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(0, 0, c.dp(12), 0)
        addView(TextView(c).apply {
            text = title
            textSize = 14f
            typeface = mediumTypeface()
            setTextColor(Palette.TEXT_PRIMARY)
            includeFontPadding = false
        })
        addView(TextView(c).apply {
            text = subtitle
            textSize = 12f
            typeface = regularTypeface()
            setTextColor(Palette.TEXT_MUTED)
            setPadding(0, c.dp(2), 0, 0)
            includeFontPadding = false
        })
    }
    addView(col, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
    addView(MinimalSwitch(c, checked, onChanged))
}

data class BuiltPopup(val card: LinearLayout, val progressFill: View?)

/**
 * Shared factory for all 3 connection popup styles, used by both the live system overlay
 * and the interactive inline preview inside the Popup tab.
 *
 * Styles adapted from open-ui references:
 * - BOTTOM_CARD (1412971450 + 1464571919): bottom sheet toast + arc battery ring + dwell strip
 * - TOP_BANNER (1948942812): sleek top slide capsule with inline battery arc + edge progress
 * - MINIMAL_TOAST (1714813952 + 1412971450): compact single-row bottom capsule
 */
object PopupCardFactory {
    fun build(
        c: Context,
        device: DeviceSnapshot,
        style: PopupStyle,
        showProgressTrack: Boolean = true,
        animateRing: Boolean = true
    ): BuiltPopup = when (style) {
        PopupStyle.BOTTOM_CARD -> buildBottomCard(c, device, showProgressTrack, animateRing)
        PopupStyle.TOP_BANNER -> buildTopBanner(c, device, showProgressTrack, animateRing)
        PopupStyle.MINIMAL_TOAST -> buildMinimalToast(c, device, showProgressTrack)
    }

    private fun buildBottomCard(
        c: Context,
        d: DeviceSnapshot,
        showProgressTrack: Boolean,
        animateRing: Boolean
    ): BuiltPopup {
        val card = LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(c.dp(18), c.dp(16), c.dp(18), c.dp(14))
            background = roundedBg(c, Palette.CARD, 20f, Palette.HAIRLINE_STRONG, 1f)
            elevation = c.dpf(10f)
        }

        // Subtle drag handle cue for swipe-to-dismiss discoverability.
        val handle = View(c).apply {
            background = roundedBg(c, Palette.HAIRLINE_STRONG, 2f)
        }
        card.addView(
            handle,
            LinearLayout.LayoutParams(c.dp(32), c.dp(3)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                bottomMargin = c.dp(12)
            }
        )

        val top = LinearLayout(c).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL

            val glyphBox = FrameLayout(c).apply {
                background = roundedBg(c, Palette.RAISED, 12f, Palette.HAIRLINE, 1f)
                addView(
                    DeviceGlyphView(c, d.kind.toGlyph(), Palette.TEXT_PRIMARY),
                    FrameLayout.LayoutParams(c.dp(22), c.dp(22), Gravity.CENTER)
                )
            }
            addView(glyphBox, LinearLayout.LayoutParams(c.dp(44), c.dp(44)))

            val titleCol = LinearLayout(c).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(c.dp(12), 0, c.dp(12), 0)
                addView(TextView(c).apply {
                    text = d.displayName
                    textSize = 16f
                    typeface = mediumTypeface()
                    setTextColor(Palette.TEXT_PRIMARY)
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    includeFontPadding = false
                })
                val meta = LinearLayout(c).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(0, c.dp(4), 0, 0)
                    addView(
                        StatusDotView(c, Palette.POSITIVE),
                        LinearLayout.LayoutParams(c.dp(6), c.dp(6)).apply { rightMargin = c.dp(6) }
                    )
                    addView(TextView(c).apply {
                        text = "Connected · ${d.connectionType}"
                        textSize = 12f
                        typeface = regularTypeface()
                        setTextColor(Palette.TEXT_SECONDARY)
                        includeFontPadding = false
                    })
                }
                addView(meta)
            }
            addView(titleCol, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

            addView(
                BatteryRingView(c, d.battery, strokeDp = 4f, labelSizeSp = 13f, showCenterText = true, animateOnAttach = animateRing),
                LinearLayout.LayoutParams(c.dp(48), c.dp(48))
            )
        }
        card.addView(top)

        // Compact secondary row(s)
        val rows = d.rows()
        val detailLine = LinearLayout(c).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, c.dp(12), 0, 0)
            rows.forEachIndexed { idx, r ->
                if (idx > 0) {
                    addView(View(c).apply {
                        setBackgroundColor(Palette.HAIRLINE)
                    }, LinearLayout.LayoutParams(c.dp(1), c.dp(12)).apply {
                        leftMargin = c.dp(12)
                        rightMargin = c.dp(12)
                    })
                }
                addView(TextView(c).apply {
                    text = "${r.label}: "
                    textSize = 12f
                    typeface = regularTypeface()
                    setTextColor(Palette.TEXT_MUTED)
                    includeFontPadding = false
                })
                addView(TextView(c).apply {
                    text = formatPercent(r.level)
                    textSize = 12f
                    typeface = mediumTypeface()
                    fontFeatureSettings = "tnum"
                    setTextColor(if (r.level in 0..100) Palette.TEXT_PRIMARY else Palette.TEXT_MUTED)
                    includeFontPadding = false
                })
            }
        }
        card.addView(detailLine)

        val progressFill = if (showProgressTrack) addProgressStrip(c, card, topMarginDp = 14) else null
        return BuiltPopup(card, progressFill)
    }

    private fun buildTopBanner(
        c: Context,
        d: DeviceSnapshot,
        showProgressTrack: Boolean,
        animateRing: Boolean
    ): BuiltPopup {
        val card = LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(c.dp(14), c.dp(12), c.dp(14), c.dp(10))
            background = roundedBg(c, Palette.CARD, 24f, Palette.HAIRLINE_STRONG, 1f)
            elevation = c.dpf(10f)
        }

        val row = LinearLayout(c).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL

            val glyphBox = FrameLayout(c).apply {
                background = roundedBg(c, Palette.RAISED, 14f, Palette.HAIRLINE, 1f)
                addView(
                    DeviceGlyphView(c, d.kind.toGlyph(), Palette.ACCENT),
                    FrameLayout.LayoutParams(c.dp(18), c.dp(18), Gravity.CENTER)
                )
            }
            addView(glyphBox, LinearLayout.LayoutParams(c.dp(34), c.dp(34)))

            val col = LinearLayout(c).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(c.dp(10), 0, c.dp(10), 0)
                addView(TextView(c).apply {
                    text = d.displayName
                    textSize = 14f
                    typeface = mediumTypeface()
                    setTextColor(Palette.TEXT_PRIMARY)
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    includeFontPadding = false
                })
                addView(TextView(c).apply {
                    text = if (d.supportsCaseRow) "Connected · Case not reported" else "Connected · ${d.connectionType}"
                    textSize = 11f
                    typeface = regularTypeface()
                    setTextColor(Palette.TEXT_MUTED)
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    setPadding(0, c.dp(2), 0, 0)
                    includeFontPadding = false
                })
            }
            addView(col, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

            addView(
                BatteryRingView(c, d.battery, strokeDp = 3f, labelSizeSp = 10f, showCenterText = true, animateOnAttach = animateRing),
                LinearLayout.LayoutParams(c.dp(34), c.dp(34))
            )
        }
        card.addView(row)

        val progressFill = if (showProgressTrack) addProgressStrip(c, card, topMarginDp = 10) else null
        return BuiltPopup(card, progressFill)
    }

    private fun buildMinimalToast(
        c: Context,
        d: DeviceSnapshot,
        showProgressTrack: Boolean
    ): BuiltPopup {
        val card = LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(c.dp(14), c.dp(10), c.dp(14), c.dp(10))
            background = roundedBg(c, Palette.CARD, 22f, Palette.HAIRLINE_STRONG, 1f)
            elevation = c.dpf(8f)
        }

        val row = LinearLayout(c).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL

            addView(
                DeviceGlyphView(c, d.kind.toGlyph(), Palette.TEXT_PRIMARY),
                LinearLayout.LayoutParams(c.dp(18), c.dp(18)).apply { rightMargin = c.dp(10) }
            )
            addView(TextView(c).apply {
                text = d.displayName
                textSize = 14f
                typeface = mediumTypeface()
                setTextColor(Palette.TEXT_PRIMARY)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                includeFontPadding = false
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

            addView(
                StatusDotView(c, batteryColor(d.battery)),
                LinearLayout.LayoutParams(c.dp(6), c.dp(6)).apply {
                    leftMargin = c.dp(10)
                    rightMargin = c.dp(6)
                }
            )
            addView(TextView(c).apply {
                text = if (d.battery in 0..100) "${d.battery}%" else "Connected"
                textSize = 13f
                typeface = mediumTypeface()
                fontFeatureSettings = "tnum"
                setTextColor(if (d.battery in 0..100) Palette.TEXT_PRIMARY else Palette.TEXT_SECONDARY)
                includeFontPadding = false
            })
        }
        card.addView(row)

        val progressFill = if (showProgressTrack) addProgressStrip(c, card, topMarginDp = 8) else null
        return BuiltPopup(card, progressFill)
    }

    private fun addProgressStrip(c: Context, parent: LinearLayout, topMarginDp: Int): View {
        val track = FrameLayout(c).apply {
            background = roundedBg(c, Palette.TRACK, 1f)
        }
        val fill = View(c).apply {
            background = roundedBg(c, Palette.ACCENT, 1f)
            pivotX = 0f
            scaleX = 1f
        }
        track.addView(
            fill,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        )
        parent.addView(
            track,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, c.dp(2)).apply {
                topMargin = c.dp(topMarginDp)
            }
        )
        return fill
    }
}
