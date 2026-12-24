package com.avizbuds

import android.Manifest
import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.app.Activity
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.content.res.ColorStateList
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.view.animation.LinearInterpolator
import android.view.animation.PathInterpolator
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.lang.ref.WeakReference

// Palette derived from the Ink dark neutral ramp (unslop direction: quiet, hardware-first).
private object Palette {
    val BG = Color.parseColor("#0B0D14")
    val CARD = Color.parseColor("#11141C")
    val RAISED = Color.parseColor("#1A1E28")
    val HAIRLINE = Color.argb(20, 238, 240, 245) // primary text at ~8%
    val TEXT_PRIMARY = Color.parseColor("#EEF0F5")
    val TEXT_SECONDARY = Color.parseColor("#A3A9B8")
    val TEXT_MUTED = Color.parseColor("#7A8296")
    val ACCENT = Color.parseColor("#4FA3E3")
    val POSITIVE = Color.parseColor("#4CC38A")
    val WARNING = Color.parseColor("#D9A043")
    val NEGATIVE = Color.parseColor("#E5484D")
    val TRACK = Color.parseColor("#232836")
    val RIPPLE_DARK = Color.argb(36, 11, 13, 20)
    val RIPPLE_LIGHT = Color.argb(26, 238, 240, 245)
}

private object Motion {
    // Single easing curve across screen and popup (adapted from unslop tokens).
    val EASE_OUT = PathInterpolator(0.22f, 1f, 0.36f, 1f)
    const val SCREEN_ENTER_MS = 320L
    const val STAGGER_MS = 45L
    const val POPUP_ENTER_MS = 320L
    const val POPUP_DWELL_MS = 4200L
    const val POPUP_EXIT_MS = 220L
    const val POPUP_DELAY_MS = 2600L

    fun reduced(c: Context): Boolean {
        if (!ValueAnimator.areAnimatorsEnabled()) return true
        val scale = runCatching {
            Settings.Global.getFloat(c.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        }.getOrDefault(1f)
        return scale == 0f
    }
}

private fun Context.dp(value: Int): Int =
    TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value.toFloat(), resources.displayMetrics).toInt()

private fun Context.dpf(value: Float): Float =
    TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value, resources.displayMetrics)

private fun mediumTypeface(): Typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
private fun regularTypeface(): Typeface = Typeface.create("sans-serif", Typeface.NORMAL)

private fun roundedBg(c: Context, fill: Int, radiusDp: Float, strokeColor: Int = Color.TRANSPARENT, strokeDp: Float = 1f) =
    GradientDrawable().apply {
        setColor(fill)
        cornerRadius = c.dpf(radiusDp)
        if (strokeColor != Color.TRANSPARENT) {
            setStroke(c.dpf(strokeDp).toInt().coerceAtLeast(1), strokeColor)
        }
    }

private fun batteryColor(level: Int): Int = when {
    level !in 0..100 -> Palette.TEXT_MUTED
    level <= 15 -> Palette.NEGATIVE
    level <= 29 -> Palette.WARNING
    else -> Palette.POSITIVE
}

fun allowed(c: Context) = Build.VERSION.SDK_INT < 31 ||
    c.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED

@SuppressLint("MissingPermission")
fun isNeckband(d: BluetoothDevice) = d.name?.contains("bullets wireless z2", ignoreCase = true) == true

@SuppressLint("MissingPermission")
fun isMine(d: BluetoothDevice) = isNeckband(d) || d.name?.contains("aviz", ignoreCase = true) == true

fun title(d: BluetoothDevice) = if (isNeckband(d)) "OnePlus Z2" else "Aviz 180"

fun subtitle(d: BluetoothDevice) = if (isNeckband(d)) "Neckband" else "Earbuds"

data class BatteryRow(val label: String, val level: Int)

fun batteryRows(d: BluetoothDevice): List<BatteryRow> =
    if (isNeckband(d)) {
        listOf(BatteryRow("Battery", battery(d)))
    } else {
        // Case battery is intentionally never fabricated: standard Android Bluetooth does not expose it.
        listOf(
            BatteryRow("Earbuds", battery(d)),
            BatteryRow("Case", -1)
        )
    }

fun status(d: BluetoothDevice): List<String> =
    batteryRows(d).map { "${it.label}: ${percent(it.level)}" }

// Hidden Android methods. Some phones may block them, so failures return a safe value.
fun battery(d: BluetoothDevice): Int = runCatching {
    d.javaClass.getMethod("getBatteryLevel").invoke(d) as Int
}.getOrDefault(-1)

fun connected(d: BluetoothDevice): Boolean = runCatching {
    d.javaClass.getMethod("isConnected").invoke(d) as Boolean
}.getOrDefault(false)

fun percent(level: Int) = if (level in 0..100) "$level%" else "Not reported"

private enum class GlyphKind { NECKBAND, BUDS, BLUETOOTH }

/** Minimal single-stroke hardware glyph drawn natively with zero external assets. */
private class DeviceGlyphView(
    c: Context,
    private val kind: GlyphKind,
    private val tint: Int
) : View(c) {
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = tint
        style = Paint.Style.STROKE
        strokeWidth = c.dpf(1.5f)
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val path = Path()
    private val rect = RectF()

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val cx = w / 2f
        val cy = h / 2f
        val u = minOf(w, h) / 24f

        when (kind) {
            GlyphKind.NECKBAND -> {
                path.reset()
                path.moveTo(cx - 6f * u, cy + 5.5f * u)
                path.cubicTo(
                    cx - 10f * u, cy - 3f * u,
                    cx - 5f * u, cy - 8f * u,
                    cx, cy - 8f * u
                )
                path.cubicTo(
                    cx + 5f * u, cy - 8f * u,
                    cx + 10f * u, cy - 3f * u,
                    cx + 6f * u, cy + 5.5f * u
                )
                canvas.drawPath(path, stroke)
                canvas.drawCircle(cx - 6f * u, cy + 6.5f * u, 2f * u, stroke)
                canvas.drawCircle(cx + 6f * u, cy + 6.5f * u, 2f * u, stroke)
            }
            GlyphKind.BUDS -> {
                // Left earbud
                rect.set(cx - 7.5f * u, cy - 6.5f * u, cx - 1.5f * u, cy - 0.5f * u)
                canvas.drawOval(rect, stroke)
                canvas.drawLine(cx - 3.5f * u, cy - 0.5f * u, cx - 3.5f * u, cy + 7f * u, stroke)
                // Right earbud
                rect.set(cx + 1.5f * u, cy - 6.5f * u, cx + 7.5f * u, cy - 0.5f * u)
                canvas.drawOval(rect, stroke)
                canvas.drawLine(cx + 3.5f * u, cy - 0.5f * u, cx + 3.5f * u, cy + 7f * u, stroke)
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
        }
    }
}

private class StatusDotView(c: Context, private val dotColor: Int) : View(c) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = dotColor
        style = Paint.Style.FILL
    }

    override fun onDraw(canvas: Canvas) {
        val r = minOf(width, height) / 2f
        canvas.drawCircle(width / 2f, height / 2f, r, paint)
    }
}

private fun batteryMeter(c: Context, level: Int, heightDp: Int = 4): View {
    val track = android.widget.FrameLayout(c).apply {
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
            android.widget.FrameLayout.LayoutParams(
                android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                android.widget.FrameLayout.LayoutParams.MATCH_PARENT
            )
        )
    }
    return track
}

private fun buildDeviceCard(
    c: Context,
    device: BluetoothDevice,
    compact: Boolean = false
): LinearLayout {
    val isNeck = isNeckband(device)
    val rows = batteryRows(device)
    val padH = c.dp(if (compact) 16 else 20)
    val padV = c.dp(if (compact) 16 else 20)

    return LinearLayout(c).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(padH, padV, padH, padV)
        background = roundedBg(c, Palette.CARD, if (compact) 16f else 16f, Palette.HAIRLINE, 1f)
        elevation = if (compact) c.dpf(8f) else 0f

        // Header row: hardware glyph + title/subtitle + quiet connected indicator
        val header = LinearLayout(c).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL

            val glyphSize = c.dp(if (compact) 36 else 40)
            val glyphBox = android.widget.FrameLayout(c).apply {
                // Nested radius: card 16dp - small inner offset -> 10dp control box
                background = roundedBg(c, Palette.RAISED, 10f, Palette.HAIRLINE, 1f)
                addView(
                    DeviceGlyphView(c, if (isNeck) GlyphKind.NECKBAND else GlyphKind.BUDS, Palette.TEXT_PRIMARY),
                    android.widget.FrameLayout.LayoutParams(c.dp(22), c.dp(22), Gravity.CENTER)
                )
            }
            addView(glyphBox, LinearLayout.LayoutParams(glyphSize, glyphSize))

            val titleCol = LinearLayout(c).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(c.dp(12), 0, c.dp(8), 0)
                addView(TextView(c).apply {
                    text = if (compact) "${title(device)} connected" else title(device)
                    textSize = if (compact) 15f else 16f
                    typeface = mediumTypeface()
                    setTextColor(Palette.TEXT_PRIMARY)
                    includeFontPadding = false
                })
                addView(TextView(c).apply {
                    text = subtitle(device)
                    textSize = 12f
                    typeface = regularTypeface()
                    setTextColor(Palette.TEXT_MUTED)
                    setPadding(0, c.dp(2), 0, 0)
                    includeFontPadding = false
                })
            }
            addView(titleCol, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

            if (!compact) {
                val stateRow = LinearLayout(c).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    addView(
                        StatusDotView(c, Palette.POSITIVE),
                        LinearLayout.LayoutParams(c.dp(6), c.dp(6)).apply {
                            rightMargin = c.dp(6)
                        }
                    )
                    addView(TextView(c).apply {
                        text = "Connected"
                        textSize = 12f
                        typeface = regularTypeface()
                        setTextColor(Palette.TEXT_SECONDARY)
                        includeFontPadding = false
                    })
                }
                addView(stateRow)
            }
        }
        addView(header)

        // Hairline divider between header and readings
        addView(View(c).apply {
            setBackgroundColor(Palette.HAIRLINE)
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, c.dpf(1f).toInt().coerceAtLeast(1)).apply {
            topMargin = c.dp(16)
            bottomMargin = c.dp(16)
        })

        if (!compact) {
            // Primary hero battery reading on the main screen
            val primary = rows.first()
            val primaryRow = LinearLayout(c).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.BOTTOM
                addView(TextView(c).apply {
                    text = if (primary.level in 0..100) "${primary.level}%" else "—"
                    textSize = 32f
                    typeface = mediumTypeface()
                    fontFeatureSettings = "tnum"
                    letterSpacing = -0.02f
                    setTextColor(if (primary.level in 0..100) Palette.TEXT_PRIMARY else Palette.TEXT_MUTED)
                    includeFontPadding = false
                }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                addView(TextView(c).apply {
                    text = if (primary.level in 0..100) primary.label else "${primary.label} not reported"
                    textSize = 13f
                    typeface = regularTypeface()
                    setTextColor(Palette.TEXT_SECONDARY)
                    setPadding(0, 0, 0, c.dp(4))
                    includeFontPadding = false
                })
            }
            addView(primaryRow)
            addView(
                batteryMeter(c, primary.level, heightDp = 6),
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, c.dp(6)).apply {
                    topMargin = c.dp(12)
                }
            )

            // Secondary readings (e.g. Case battery — honest "Not reported" state)
            rows.drop(1).forEach { row ->
                val sec = LinearLayout(c).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(0, c.dp(16), 0, 0)
                    addView(TextView(c).apply {
                        text = row.label
                        textSize = 13f
                        typeface = regularTypeface()
                        setTextColor(Palette.TEXT_SECONDARY)
                        includeFontPadding = false
                    }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                    addView(TextView(c).apply {
                        text = percent(row.level)
                        textSize = 13f
                        typeface = regularTypeface()
                        fontFeatureSettings = "tnum"
                        setTextColor(if (row.level in 0..100) Palette.TEXT_PRIMARY else Palette.TEXT_MUTED)
                        includeFontPadding = false
                    })
                }
                addView(sec)
            }
        } else {
            // Compact popup rows with crisp horizontal meters and tabular values
            rows.forEachIndexed { idx, row ->
                val line = LinearLayout(c).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    if (idx > 0) setPadding(0, c.dp(12), 0, 0)

                    addView(TextView(c).apply {
                        text = row.label
                        textSize = 13f
                        typeface = regularTypeface()
                        setTextColor(Palette.TEXT_SECONDARY)
                        includeFontPadding = false
                    }, LinearLayout.LayoutParams(c.dp(64), LinearLayout.LayoutParams.WRAP_CONTENT))

                    addView(
                        batteryMeter(c, row.level, heightDp = 4),
                        LinearLayout.LayoutParams(0, c.dp(4), 1f).apply {
                            leftMargin = c.dp(12)
                            rightMargin = c.dp(12)
                        }
                    )

                    addView(TextView(c).apply {
                        text = percent(row.level)
                        textSize = 13f
                        typeface = mediumTypeface()
                        fontFeatureSettings = "tnum"
                        gravity = Gravity.END
                        setTextColor(if (row.level in 0..100) Palette.TEXT_PRIMARY else Palette.TEXT_MUTED)
                        includeFontPadding = false
                    }, LinearLayout.LayoutParams(c.dp(88), LinearLayout.LayoutParams.WRAP_CONTENT))
                }
                addView(line)
            }
        }
    }
}

private fun buildEmptyCard(c: Context, heading: String, detail: String): LinearLayout =
    LinearLayout(c).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(c.dp(20), c.dp(24), c.dp(20), c.dp(24))
        background = roundedBg(c, Palette.CARD, 16f, Palette.HAIRLINE, 1f)

        val glyphBox = android.widget.FrameLayout(c).apply {
            background = roundedBg(c, Palette.RAISED, 10f, Palette.HAIRLINE, 1f)
            addView(
                DeviceGlyphView(c, GlyphKind.BLUETOOTH, Palette.TEXT_MUTED),
                android.widget.FrameLayout.LayoutParams(c.dp(22), c.dp(22), Gravity.CENTER)
            )
        }
        addView(glyphBox, LinearLayout.LayoutParams(c.dp(40), c.dp(40)))

        addView(TextView(c).apply {
            text = heading
            textSize = 16f
            typeface = mediumTypeface()
            setTextColor(Palette.TEXT_PRIMARY)
            setPadding(0, c.dp(16), 0, 0)
            includeFontPadding = false
        })
        addView(TextView(c).apply {
            text = detail
            textSize = 14f
            typeface = regularTypeface()
            setTextColor(Palette.TEXT_SECONDARY)
            setLineSpacing(c.dpf(3f), 1f)
            setPadding(0, c.dp(6), 0, 0)
            includeFontPadding = false
        })
    }

private fun buildActionButton(
    c: Context,
    label: String,
    primary: Boolean,
    onClick: () -> Unit
): TextView {
    val bg = if (primary) Palette.TEXT_PRIMARY else Palette.RAISED
    val fg = if (primary) Palette.BG else Palette.TEXT_PRIMARY
    val ripple = if (primary) Palette.RIPPLE_DARK else Palette.RIPPLE_LIGHT
    val stroke = if (primary) Color.TRANSPARENT else Palette.HAIRLINE

    return TextView(c).apply {
        text = label
        textSize = 14f
        typeface = mediumTypeface()
        setTextColor(fg)
        gravity = Gravity.CENTER
        minHeight = c.dp(44)
        setPadding(c.dp(16), c.dp(12), c.dp(16), c.dp(12))
        isClickable = true
        isFocusable = true
        background = RippleDrawable(
            ColorStateList.valueOf(ripple),
            roundedBg(c, bg, 10f, stroke, 1f),
            roundedBg(c, Color.WHITE, 10f)
        )
        setOnClickListener {
            if (!Motion.reduced(c)) {
                animate().scaleX(0.98f).scaleY(0.98f).setDuration(90L).setInterpolator(Motion.EASE_OUT)
                    .withEndAction {
                        animate().scaleX(1f).scaleY(1f).setDuration(140L).setInterpolator(Motion.EASE_OUT).start()
                    }.start()
            }
            onClick()
        }
    }
}

class MainActivity : Activity() {
    private var receiverRegistered = false
    private var hasAnimatedOnce = false
    private var insetTop = 0
    private var insetBottom = 0

    private val updates = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) = show(animate = false)
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        window.setBackgroundDrawable(ColorDrawable(Palette.BG))
        @Suppress("DEPRECATION")
        window.statusBarColor = Palette.BG
        @Suppress("DEPRECATION")
        window.navigationBarColor = Palette.BG
        if (!allowed(this)) {
            requestPermissions(arrayOf(Manifest.permission.BLUETOOTH_CONNECT), 1)
        }
    }

    override fun onResume() {
        super.onResume()
        val f = IntentFilter().apply {
            addAction("android.bluetooth.device.action.BATTERY_LEVEL_CHANGED")
            addAction(BluetoothDevice.ACTION_ACL_CONNECTED)
            addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED)
        }
        if (!receiverRegistered) {
            if (Build.VERSION.SDK_INT >= 33) registerReceiver(updates, f, RECEIVER_EXPORTED)
            else registerReceiver(updates, f)
            receiverRegistered = true
        }
        show(animate = !hasAnimatedOnce)
    }

    override fun onPause() {
        if (receiverRegistered) {
            runCatching { unregisterReceiver(updates) }
            receiverRegistered = false
        }
        super.onPause()
    }

    override fun onRequestPermissionsResult(r: Int, p: Array<out String>, g: IntArray) = show(animate = false)

    @SuppressLint("MissingPermission")
    private fun show(animate: Boolean) {
        val btAllowed = allowed(this)
        val overlayAllowed = Settings.canDrawOverlays(this)
        val devices = if (!btAllowed) {
            emptyList()
        } else {
            getSystemService(BluetoothManager::class.java)?.adapter?.bondedDevices
                ?.filter { isMine(it) && connected(it) }
                ?.sortedBy { title(it) }
                .orEmpty()
        }

        val animatedItems = mutableListOf<View>()

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val topPad = maxOf(insetTop, dp(24)) + dp(24)
            val botPad = maxOf(insetBottom, dp(24)) + dp(16)
            setPadding(dp(20), topPad, dp(20), botPad)
        }

        // Top wordmark header
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(TextView(this@MainActivity).apply {
                text = "Aviz Buds"
                textSize = 20f
                typeface = mediumTypeface()
                letterSpacing = -0.01f
                setTextColor(Palette.TEXT_PRIMARY)
                includeFontPadding = false
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

            addView(TextView(this@MainActivity).apply {
                text = when {
                    !btAllowed -> "Permission needed"
                    devices.isEmpty() -> "No device"
                    devices.size == 1 -> "1 connected"
                    else -> "${devices.size} connected"
                }
                textSize = 12f
                typeface = regularTypeface()
                fontFeatureSettings = "tnum"
                setTextColor(Palette.TEXT_MUTED)
                includeFontPadding = false
            })
        }
        content.addView(header)
        animatedItems += header

        // Cards block
        val cardsGap = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(20) }

        if (devices.isEmpty()) {
            val emptyCard = if (!btAllowed) {
                buildEmptyCard(
                    this,
                    "Nearby devices access required",
                    "Allow Nearby devices permission to read battery levels from your earphones"
                )
            } else {
                buildEmptyCard(
                    this,
                    "No earphones connected",
                    "Turn on Aviz 180 or OnePlus Z2 to view battery status here"
                )
            }
            content.addView(emptyCard, cardsGap)
            animatedItems += emptyCard
        } else {
            devices.forEachIndexed { i, device ->
                val card = buildDeviceCard(this, device, compact = false)
                val lp = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(if (i == 0) 20 else 12) }
                content.addView(card, lp)
                animatedItems += card
            }
        }

        // Actions / permissions section
        if (!btAllowed || !overlayAllowed) {
            val actionGroup = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(16), dp(16), dp(16), dp(16))
                background = roundedBg(this@MainActivity, Palette.CARD, 16f, Palette.HAIRLINE, 1f)

                addView(TextView(this@MainActivity).apply {
                    text = "Setup"
                    textSize = 13f
                    typeface = mediumTypeface()
                    setTextColor(Palette.TEXT_SECONDARY)
                    includeFontPadding = false
                })

                if (!btAllowed) {
                    addView(TextView(this@MainActivity).apply {
                        text = "Required to detect connected earbuds and read battery"
                        textSize = 13f
                        typeface = regularTypeface()
                        setTextColor(Palette.TEXT_MUTED)
                        setPadding(0, dp(4), 0, dp(12))
                        includeFontPadding = false
                    })
                    addView(buildActionButton(this@MainActivity, "Allow Nearby devices", primary = true) {
                        requestPermissions(arrayOf(Manifest.permission.BLUETOOTH_CONNECT), 1)
                    })
                }

                if (!overlayAllowed) {
                    addView(TextView(this@MainActivity).apply {
                        text = "Display a battery card at the bottom when your earphones connect"
                        textSize = 13f
                        typeface = regularTypeface()
                        setTextColor(Palette.TEXT_MUTED)
                        setPadding(0, dp(if (!btAllowed) 16 else 4), 0, dp(12))
                        includeFontPadding = false
                    })
                    addView(buildActionButton(this@MainActivity, "Allow connection popup", primary = btAllowed) {
                        startActivity(
                            Intent(
                                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                Uri.parse("package:$packageName")
                            )
                        )
                    })
                }
            }
            content.addView(
                actionGroup,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(24) }
            )
            animatedItems += actionGroup
        }

        // Quiet supported-devices footer
        val footer = TextView(this).apply {
            text = "Supported: Aviz 180 and OnePlus Bullets Wireless Z2"
            textSize = 12f
            typeface = regularTypeface()
            setTextColor(Palette.TEXT_MUTED)
            includeFontPadding = false
        }
        content.addView(
            footer,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(24)
                leftMargin = dp(4)
            }
        )
        animatedItems += footer

        val scroll = ScrollView(this).apply {
            setBackgroundColor(Palette.BG)
            isFillViewport = true
            isVerticalScrollBarEnabled = false
            setOnApplyWindowInsetsListener { _, insets ->
                if (Build.VERSION.SDK_INT >= 30) {
                    val bars = insets.getInsets(WindowInsets.Type.systemBars())
                    insetTop = bars.top
                    insetBottom = bars.bottom
                } else {
                    @Suppress("DEPRECATION")
                    insetTop = insets.systemWindowInsetTop
                    @Suppress("DEPRECATION")
                    insetBottom = insets.systemWindowInsetBottom
                }
                content.setPadding(
                    dp(20),
                    maxOf(insetTop, dp(24)) + dp(24),
                    dp(20),
                    maxOf(insetBottom, dp(24)) + dp(16)
                )
                insets
            }
            addView(content)
        }

        setContentView(scroll)

        // Single restrained entrance on launch: fade + 8dp rise, 45ms stagger, no bounce.
        if (animate && !Motion.reduced(this)) {
            hasAnimatedOnce = true
            animatedItems.take(6).forEachIndexed { idx, v ->
                v.alpha = 0f
                v.translationY = dpf(8f)
                v.animate()
                    .alpha(1f)
                    .translationY(0f)
                    .setDuration(Motion.SCREEN_ENTER_MS)
                    .setStartDelay(idx * Motion.STAGGER_MS)
                    .setInterpolator(Motion.EASE_OUT)
                    .start()
            }
        } else {
            hasAnimatedOnce = true
        }
    }
}

/**
 * Overlay connection card shown on ACL_CONNECTED.
 * Motion adapted from open-ui references 1412971450 (bottom toast slide + fade, clean hit area)
 * and 1948942812 (progress-backed dwell + smooth dismiss, reduced-motion check),
 * using unslop's single ease-out curve without bounce.
 */
class ConnectReceiver : BroadcastReceiver() {
    companion object {
        private val main = Handler(Looper.getMainLooper())
        private var activeView: WeakReference<View>? = null
        private var activeWindowManager: WeakReference<WindowManager>? = null
        private var activeDismissRunnable: Runnable? = null
        private var activeFinish: (() -> Unit)? = null

        private fun removeNow(wm: WindowManager?, view: View?) {
            if (wm != null && view != null) {
                runCatching { wm.removeViewImmediate(view) }
            }
            if (activeView?.get() === view) {
                activeView = null
                activeWindowManager = null
                activeDismissRunnable?.let { main.removeCallbacks(it) }
                activeDismissRunnable = null
                activeFinish?.invoke()
                activeFinish = null
            }
        }
    }

    override fun onReceive(c: Context, i: Intent) {
        if (i.action != BluetoothDevice.ACTION_ACL_CONNECTED) return
        @Suppress("DEPRECATION")
        val d = i.getParcelableExtra<BluetoothDevice>(BluetoothDevice.EXTRA_DEVICE) ?: return
        if (!allowed(c) || !isMine(d) || !Settings.canDrawOverlays(c)) return

        val pending = goAsync()
        val appContext = c.applicationContext

        // Wait briefly for the earbuds to report their initial battery level.
        main.postDelayed({
            val wm = appContext.getSystemService(WindowManager::class.java)
            if (wm == null) {
                runCatching { pending.finish() }
                return@postDelayed
            }

            // Replace any prior popup cleanly so rapid reconnects never stack overlays or leak PendingResult.
            removeNow(activeWindowManager?.get(), activeView?.get())

            val card = buildDeviceCard(appContext, d, compact = true).apply {
                // Clip children so the bottom dwell bar aligns cleanly with the card's rounded bottom edge.
                clipChildren = true
                clipToOutline = true
            }

            // Quiet 2dp dwell progress strip (transform scaleX only, zero layout animation).
            val progressTrack = android.widget.FrameLayout(appContext).apply {
                background = roundedBg(appContext, Palette.TRACK, 1f)
            }
            val progressFill = View(appContext).apply {
                background = roundedBg(appContext, Palette.ACCENT, 1f)
                pivotX = 0f
                scaleX = 1f
            }
            progressTrack.addView(
                progressFill,
                android.widget.FrameLayout.LayoutParams(
                    android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                    android.widget.FrameLayout.LayoutParams.MATCH_PARENT
                )
            )
            card.addView(
                progressTrack,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    appContext.dp(2)
                ).apply { topMargin = appContext.dp(14) }
            )

            // Padded container prevents clipping the 12dp slide motion and elevation shadow at the window edge.
            val wrapper = android.widget.FrameLayout(appContext).apply {
                clipChildren = false
                clipToPadding = false
                setPadding(appContext.dp(12), appContext.dp(8), appContext.dp(12), appContext.dp(16))
                addView(
                    card,
                    android.widget.FrameLayout.LayoutParams(
                        android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                        android.widget.FrameLayout.LayoutParams.WRAP_CONTENT
                    )
                )
            }

            val screenWidth = appContext.resources.displayMetrics.widthPixels
            val cardWidth = (screenWidth - appContext.dp(32)).coerceAtLeast(appContext.dp(240))
            val targetWrapperWidth = minOf(cardWidth, appContext.dp(420)) + appContext.dp(24)
            val lp = WindowManager.LayoutParams(
                minOf(targetWrapperWidth, screenWidth),
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                y = appContext.dp(12)
            }

            val reduced = Motion.reduced(appContext)
            if (!reduced) {
                card.alpha = 0f
                card.translationY = appContext.dpf(12f)
            }

            var finished = false
            val finishPending = {
                if (!finished) {
                    finished = true
                    runCatching { pending.finish() }
                }
            }

            val added = runCatching { wm.addView(wrapper, lp) }.isSuccess
            if (!added) {
                finishPending()
                return@postDelayed
            }

            activeView = WeakReference(wrapper)
            activeWindowManager = WeakReference(wm)
            activeFinish = finishPending

            var dismissing = false
            fun dismiss() {
                if (dismissing) return
                dismissing = true
                activeDismissRunnable?.let { main.removeCallbacks(it) }
                activeDismissRunnable = null
                if (reduced) {
                    removeNow(wm, wrapper)
                    finishPending()
                } else {
                    AnimatorSet().apply {
                        playTogether(
                            ObjectAnimator.ofFloat(card, View.ALPHA, card.alpha, 0f),
                            ObjectAnimator.ofFloat(card, View.TRANSLATION_Y, card.translationY, appContext.dpf(10f))
                        )
                        duration = Motion.POPUP_EXIT_MS
                        interpolator = Motion.EASE_OUT
                        addListener(object : AnimatorListenerAdapter() {
                            override fun onAnimationEnd(animation: Animator) {
                                removeNow(wm, wrapper)
                                finishPending()
                            }
                        })
                        start()
                    }
                }
            }

            // Tap card to dismiss immediately.
            card.setOnClickListener { dismiss() }

            if (!reduced) {
                AnimatorSet().apply {
                    playTogether(
                        ObjectAnimator.ofFloat(card, View.ALPHA, 0f, 1f),
                        ObjectAnimator.ofFloat(card, View.TRANSLATION_Y, appContext.dpf(12f), 0f)
                    )
                    duration = Motion.POPUP_ENTER_MS
                    interpolator = Motion.EASE_OUT
                    start()
                }
                ObjectAnimator.ofFloat(progressFill, View.SCALE_X, 1f, 0f).apply {
                    duration = Motion.POPUP_DWELL_MS
                    startDelay = Motion.POPUP_ENTER_MS
                    interpolator = LinearInterpolator()
                    start()
                }
            }

            val autoDismiss = Runnable { dismiss() }
            activeDismissRunnable = autoDismiss
            main.postDelayed(autoDismiss, Motion.POPUP_ENTER_MS + Motion.POPUP_DWELL_MS)
        }, Motion.POPUP_DELAY_MS)
    }
}
