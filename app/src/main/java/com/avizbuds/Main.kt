package com.avizbuds

import android.Manifest
import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.annotation.SuppressLint
import android.app.Activity
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.ColorDrawable
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.TextUtils
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowInsets
import android.view.WindowManager
import android.view.animation.LinearInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import java.lang.ref.WeakReference
import kotlin.math.abs

/**
 * Shared overlay controller for ConnectReceiver and the in-app "Preview live overlay" button.
 * Supports 3 popup designs (Bottom Card, Top Banner, Minimal Toast), swipe-to-dismiss,
 * tap-to-dismiss, reduced motion, single-instance replacement, and PendingResult cleanup.
 */
object PopupOverlayManager {
    private val main = Handler(Looper.getMainLooper())
    private var activeView: WeakReference<View>? = null
    private var activeWm: WeakReference<WindowManager>? = null
    private var activeDismiss: Runnable? = null
    private var activeFinish: (() -> Unit)? = null

    private fun removeNow(wm: WindowManager?, view: View?) {
        if (wm != null && view != null) {
            runCatching { wm.removeViewImmediate(view) }
        }
        if (activeView?.get() === view) {
            activeView = null
            activeWm = null
            activeDismiss?.let { main.removeCallbacks(it) }
            activeDismiss = null
            activeFinish?.invoke()
            activeFinish = null
        }
    }

    fun show(
        context: Context,
        device: DeviceSnapshot,
        style: PopupStyle = Prefs.popupStyle(context),
        durationMs: Long = Prefs.popupDurationMs(context),
        onDone: (() -> Unit)? = null
    ): Boolean {
        val appContext = context.applicationContext
        if (!Settings.canDrawOverlays(appContext)) {
            onDone?.invoke()
            return false
        }
        val wm = appContext.getSystemService(WindowManager::class.java)
        if (wm == null) {
            onDone?.invoke()
            return false
        }

        // Replace any existing popup cleanly so rapid reconnects never stack overlays.
        removeNow(activeWm?.get(), activeView?.get())

        val built = PopupCardFactory.build(
            appContext,
            device,
            style,
            showProgressTrack = true,
            animateRing = true
        )
        val card = built.card
        val progressFill = built.progressFill

        val isTop = style == PopupStyle.TOP_BANNER
        val maxCardWidthDp = when (style) {
            PopupStyle.BOTTOM_CARD -> 420
            PopupStyle.TOP_BANNER -> 380
            PopupStyle.MINIMAL_TOAST -> 360
        }
        val sideInsetDp = 12
        val vertPadTopDp = if (isTop) 12 else 10
        val vertPadBotDp = if (isTop) 14 else 18

        // Padded container prevents clipping slide travel and elevation shadows at window bounds.
        val wrapper = FrameLayout(appContext).apply {
            clipChildren = false
            clipToPadding = false
            setPadding(
                appContext.dp(sideInsetDp),
                appContext.dp(vertPadTopDp),
                appContext.dp(sideInsetDp),
                appContext.dp(vertPadBotDp)
            )
            addView(
                card,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.WRAP_CONTENT
                )
            )
        }

        val screenWidth = appContext.resources.displayMetrics.widthPixels
        val targetCardWidth = (screenWidth - appContext.dp(32))
            .coerceAtLeast(appContext.dp(240))
            .coerceAtMost(appContext.dp(maxCardWidthDp))
        val lp = WindowManager.LayoutParams(
            minOf(targetCardWidth + appContext.dp(sideInsetDp * 2), screenWidth),
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = (if (isTop) Gravity.TOP else Gravity.BOTTOM) or Gravity.CENTER_HORIZONTAL
            y = appContext.dp(if (isTop) 16 else 12)
        }

        val reduced = Motion.reduced(appContext)
        val startOffset = appContext.dpf(if (isTop) -16f else 16f)
        val exitOffset = appContext.dpf(if (isTop) -12f else 12f)
        if (!reduced) {
            card.alpha = 0f
            card.translationY = startOffset
        }

        var finished = false
        val finishOnce = {
            if (!finished) {
                finished = true
                onDone?.invoke()
            }
        }

        val added = runCatching { wm.addView(wrapper, lp) }.isSuccess
        if (!added) {
            finishOnce()
            return false
        }

        activeView = WeakReference(wrapper)
        activeWm = WeakReference(wm)
        activeFinish = finishOnce

        var dismissing = false
        var progressAnim: ObjectAnimator? = null
        fun dismiss(targetY: Float = exitOffset) {
            if (dismissing) return
            dismissing = true
            progressAnim?.cancel()
            activeDismiss?.let { main.removeCallbacks(it) }
            activeDismiss = null
            if (reduced) {
                removeNow(wm, wrapper)
                finishOnce()
            } else {
                AnimatorSet().apply {
                    playTogether(
                        ObjectAnimator.ofFloat(card, View.ALPHA, card.alpha, 0f),
                        ObjectAnimator.ofFloat(card, View.TRANSLATION_Y, card.translationY, targetY)
                    )
                    duration = Motion.POPUP_EXIT_MS
                    interpolator = Motion.EASE_OUT
                    addListener(object : AnimatorListenerAdapter() {
                        override fun onAnimationEnd(animation: Animator) {
                            removeNow(wm, wrapper)
                            finishOnce()
                        }
                    })
                    start()
                }
            }
        }

        // Swipe-to-dismiss (down for bottom styles, up for top banner) or tap to dismiss.
        val touchSlop = ViewConfiguration.get(appContext).scaledTouchSlop
        val dismissThreshold = appContext.dpf(40f)
        var downY = 0f
        var dragging = false
        card.setOnTouchListener { _, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downY = ev.rawY
                    dragging = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val delta = ev.rawY - downY
                    if (!dragging && abs(delta) > touchSlop) dragging = true
                    if (dragging) {
                        val constrained = if (isTop) delta.coerceAtMost(0f) else delta.coerceAtLeast(0f)
                        card.translationY = constrained
                        val frac = (abs(constrained) / appContext.dpf(120f)).coerceIn(0f, 0.7f)
                        card.alpha = 1f - frac
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    val delta = ev.rawY - downY
                    val pastThreshold = if (isTop) delta < -dismissThreshold else delta > dismissThreshold
                    if (!dragging || pastThreshold) {
                        dismiss(if (pastThreshold) (if (isTop) -appContext.dpf(48f) else appContext.dpf(48f)) else exitOffset)
                    } else {
                        AnimatorSet().apply {
                            playTogether(
                                ObjectAnimator.ofFloat(card, View.TRANSLATION_Y, card.translationY, 0f),
                                ObjectAnimator.ofFloat(card, View.ALPHA, card.alpha, 1f)
                            )
                            duration = Motion.FEEDBACK_MS
                            interpolator = Motion.EASE_OUT
                            start()
                        }
                    }
                    true
                }
                else -> false
            }
        }

        if (!reduced) {
            AnimatorSet().apply {
                playTogether(
                    ObjectAnimator.ofFloat(card, View.ALPHA, 0f, 1f),
                    ObjectAnimator.ofFloat(card, View.TRANSLATION_Y, startOffset, 0f)
                )
                duration = Motion.POPUP_ENTER_MS
                interpolator = Motion.EASE_OUT
                start()
            }
            if (progressFill != null) {
                progressAnim = ObjectAnimator.ofFloat(progressFill, View.SCALE_X, 1f, 0f).apply {
                    duration = durationMs
                    startDelay = Motion.POPUP_ENTER_MS
                    interpolator = LinearInterpolator()
                    start()
                }
            }
        }

        val autoDismiss = Runnable { dismiss() }
        activeDismiss = autoDismiss
        main.postDelayed(autoDismiss, (if (reduced) 0L else Motion.POPUP_ENTER_MS) + durationMs)
        return true
    }
}

private enum class AppTab(val label: String) {
    DEVICES("Devices"),
    POPUP("Popup"),
    AUDIO("Audio")
}

class MainActivity : Activity() {
    private var receiverRegistered = false
    private var callbackRegistered = false
    private var hasAnimatedOnce = false
    private var insetTop = 0
    private var insetBottom = 0
    private var currentTab = AppTab.DEVICES
    private var previewKind = DeviceKind.BUDS
    private var activePhaseMode: PhaseMode? = null
    private var activeVolumeSeek: WeakReference<SeekBar>? = null
    private var activeVolumePct: WeakReference<TextView>? = null
    private lateinit var phasePlayer: PhaseTestPlayer
    private lateinit var rootLayout: LinearLayout
    private lateinit var tabContainer: FrameLayout
    private lateinit var headerCountText: TextView

    private val audioCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) = renderTab(animate = false)
        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) = renderTab(animate = false)
    }

    private val updates = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            if (i.action == "android.media.VOLUME_CHANGED_ACTION") {
                syncVolumeUi()
            } else {
                renderTab(animate = false)
            }
        }
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        window.setBackgroundDrawable(ColorDrawable(Palette.BG))
        @Suppress("DEPRECATION")
        window.statusBarColor = Palette.BG
        @Suppress("DEPRECATION")
        window.navigationBarColor = Palette.BG

        phasePlayer = PhaseTestPlayer { mode ->
            activePhaseMode = mode
            if (!isFinishing && !isDestroyed && receiverRegistered && currentTab == AppTab.AUDIO) {
                renderTab(animate = false)
            }
        }

        buildShell()

        if (!btAllowed(this)) {
            requestPermissions(arrayOf(Manifest.permission.BLUETOOTH_CONNECT), 1)
        }
    }

    override fun onResume() {
        super.onResume()
        val f = IntentFilter().apply {
            addAction("android.bluetooth.device.action.BATTERY_LEVEL_CHANGED")
            addAction(BluetoothDevice.ACTION_ACL_CONNECTED)
            addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED)
            addAction("android.media.VOLUME_CHANGED_ACTION")
        }
        if (!receiverRegistered) {
            if (Build.VERSION.SDK_INT >= 33) registerReceiver(updates, f, RECEIVER_EXPORTED)
            else registerReceiver(updates, f)
            receiverRegistered = true
        }
        if (!callbackRegistered) {
            getSystemService(AudioManager::class.java)?.registerAudioDeviceCallback(audioCallback, Handler(Looper.getMainLooper()))
            callbackRegistered = true
        }
        renderTab(animate = !hasAnimatedOnce)
    }

    override fun onPause() {
        phasePlayer.stop()
        if (receiverRegistered) {
            runCatching { unregisterReceiver(updates) }
            receiverRegistered = false
        }
        if (callbackRegistered) {
            runCatching { getSystemService(AudioManager::class.java)?.unregisterAudioDeviceCallback(audioCallback) }
            callbackRegistered = false
        }
        super.onPause()
    }

    override fun onRequestPermissionsResult(r: Int, p: Array<out String>, g: IntArray) =
        renderTab(animate = false)

    private fun buildShell() {
        rootLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), maxOf(insetTop, dp(24)) + dp(16), dp(20), maxOf(insetBottom, dp(24)) + dp(16))
        }

        // Header row: wordmark + quiet status counter + refresh button
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL

            val titleCol = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
                addView(TextView(this@MainActivity).apply {
                    text = "Aviz Buds"
                    textSize = 21f
                    typeface = mediumTypeface()
                    letterSpacing = -0.01f
                    setTextColor(Palette.TEXT_PRIMARY)
                    includeFontPadding = false
                })
                headerCountText = TextView(this@MainActivity).apply {
                    text = "Checking Bluetooth"
                    textSize = 12f
                    typeface = regularTypeface()
                    fontFeatureSettings = "tnum"
                    setTextColor(Palette.TEXT_MUTED)
                    setPadding(0, dp(3), 0, 0)
                    includeFontPadding = false
                }
                addView(headerCountText)
            }
            addView(titleCol, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

            val refreshBtn = FrameLayout(this@MainActivity).apply {
                background = roundedBg(this@MainActivity, Palette.CARD, 10f, Palette.HAIRLINE, 1f)
                isClickable = true
                isFocusable = true
                contentDescription = "Refresh devices"
                addView(
                    DeviceGlyphView(this@MainActivity, GlyphKind.REFRESH, Palette.TEXT_SECONDARY),
                    FrameLayout.LayoutParams(dp(18), dp(18), Gravity.CENTER)
                )
                setOnClickListener {
                    if (!Motion.reduced(this@MainActivity)) {
                        getChildAt(0)?.animate()?.rotationBy(360f)?.setDuration(380L)
                            ?.setInterpolator(Motion.EASE_OUT)?.start()
                    }
                    renderTab(animate = false)
                }
            }
            addView(refreshBtn, LinearLayout.LayoutParams(dp(38), dp(38)))
        }
        rootLayout.addView(header)

        // Sliding segmented tab switcher (open-ui 1785809512)
        val tabPicker = SegmentedPicker(
            this,
            AppTab.values().map { it.label },
            selectedIndex = currentTab.ordinal
        ) { idx ->
            val next = AppTab.values()[idx]
            if (next != AppTab.AUDIO) phasePlayer.stop()
            currentTab = next
            renderTab(animate = true)
        }
        rootLayout.addView(
            tabPicker,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(20) }
        )

        tabContainer = FrameLayout(this)
        rootLayout.addView(
            tabContainer,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(20) }
        )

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
                rootLayout.setPadding(
                    dp(20),
                    maxOf(insetTop, dp(24)) + dp(16),
                    dp(20),
                    maxOf(insetBottom, dp(24)) + dp(20)
                )
                insets
            }
            addView(rootLayout)
        }

        setContentView(scroll)
    }

    private fun renderTab(animate: Boolean) {
        val btOk = btAllowed(this)
        val showAll = Prefs.showAllDevices(this)
        val devices = loadDevices(this, includeAll = showAll)
        val connectedDevices = devices.filter { it.connected }
        val offlineDevices = devices.filter { !it.connected }

        headerCountText.text = when {
            !btOk && connectedDevices.isEmpty() -> "Nearby devices permission needed"
            connectedDevices.isEmpty() -> "No earphones connected"
            connectedDevices.size == 1 -> "${connectedDevices[0].displayName} · Connected"
            else -> "${connectedDevices.size} devices connected"
        }

        val page = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val animItems = mutableListOf<View>()

        when (currentTab) {
            AppTab.DEVICES -> buildDevicesTab(page, animItems, btOk, connectedDevices, offlineDevices)
            AppTab.POPUP -> buildPopupTab(page, animItems, connectedDevices.firstOrNull())
            AppTab.AUDIO -> buildAudioTab(page, animItems, connectedDevices.firstOrNull())
        }

        tabContainer.removeAllViews()
        tabContainer.addView(page)

        if (animate && !Motion.reduced(this)) {
            hasAnimatedOnce = true
            animItems.take(6).forEachIndexed { idx, v ->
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

    private fun buildDevicesTab(
        page: LinearLayout,
        animItems: MutableList<View>,
        btOk: Boolean,
        connected: List<DeviceSnapshot>,
        offline: List<DeviceSnapshot>
    ) {
        if (connected.isEmpty()) {
            val empty = buildEmptyCard(
                if (!btOk) "Nearby devices access required" else "No earphones connected",
                if (!btOk) "Allow Nearby devices permission to read battery levels and paired status"
                else "Turn on Aviz 180 or OnePlus Z2, or enable all Bluetooth audio in the Audio tab"
            )
            page.addView(empty)
            animItems += empty
        } else {
            connected.forEachIndexed { idx, d ->
                val card = buildHeroDeviceCard(d)
                page.addView(
                    card,
                    LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { if (idx > 0) topMargin = dp(12) }
                )
                animItems += card
            }
        }

        // Permission setup card when either permission is missing
        val overlayOk = Settings.canDrawOverlays(this)
        if (!btOk || !overlayOk) {
            val setup = sectionCard("Setup").apply {
                if (!btOk) {
                    addView(helperCopy("Allow Nearby devices to detect connected earbuds and read battery", topDp = 6, botDp = 12))
                    addView(actionButton(this@MainActivity, "Allow Nearby devices", primary = true) {
                        requestPermissions(arrayOf(Manifest.permission.BLUETOOTH_CONNECT), 1)
                    })
                }
                if (!overlayOk) {
                    addView(helperCopy("Allow Display over other apps so connection popups appear automatically", topDp = if (!btOk) 16 else 6, botDp = 12))
                    addView(actionButton(this@MainActivity, "Allow connection popup", primary = btOk) {
                        openOverlaySettings()
                    })
                }
            }
            page.addView(setup, marginTop(20))
            animItems += setup
        }

        // Paired / offline devices with last-known battery
        if (offline.isNotEmpty()) {
            val label = sectionLabel("Paired")
            page.addView(label, marginTop(24))
            animItems += label

            offline.forEachIndexed { idx, d ->
                val row = buildOfflineDeviceCard(d)
                page.addView(row, marginTop(if (idx == 0) 8 else 8))
                animItems += row
            }
        }

        // Recent connection events
        val events = Prefs.recentEvents(this)
        if (events.isNotEmpty()) {
            val label = sectionLabel("Recent activity")
            page.addView(label, marginTop(24))
            animItems += label

            val logCard = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(16), dp(12), dp(16), dp(12))
                background = roundedBg(this@MainActivity, Palette.CARD, 16f, Palette.HAIRLINE, 1f)

                events.take(5).forEachIndexed { idx, ev ->
                    if (idx > 0) {
                        addView(View(this@MainActivity).apply { setBackgroundColor(Palette.HAIRLINE) },
                            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 1).apply {
                                topMargin = dp(10); bottomMargin = dp(10)
                            })
                    }
                    val line = LinearLayout(this@MainActivity).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        addView(
                            StatusDotView(this@MainActivity, if (ev.event == "Connected") Palette.POSITIVE else Palette.TEXT_MUTED),
                            LinearLayout.LayoutParams(dp(6), dp(6)).apply { rightMargin = dp(10) }
                        )
                        val textCol = LinearLayout(this@MainActivity).apply {
                            orientation = LinearLayout.VERTICAL
                            addView(TextView(this@MainActivity).apply {
                                text = "${ev.name} · ${ev.event}"
                                textSize = 13f
                                typeface = mediumTypeface()
                                setTextColor(Palette.TEXT_PRIMARY)
                                maxLines = 1
                                ellipsize = TextUtils.TruncateAt.END
                                includeFontPadding = false
                            })
                            addView(TextView(this@MainActivity).apply {
                                text = if (ev.battery in 0..100) "${ev.battery}% battery" else "Battery not reported"
                                textSize = 12f
                                typeface = regularTypeface()
                                fontFeatureSettings = "tnum"
                                setTextColor(Palette.TEXT_MUTED)
                                setPadding(0, dp(2), 0, 0)
                                includeFontPadding = false
                            })
                        }
                        addView(textCol, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                        addView(TextView(this@MainActivity).apply {
                            text = formatRelativeTime(ev.timestampMs)
                            textSize = 11f
                            typeface = regularTypeface()
                            fontFeatureSettings = "tnum"
                            setTextColor(Palette.TEXT_MUTED)
                            includeFontPadding = false
                        })
                    }
                    addView(line)
                }
            }
            page.addView(logCard, marginTop(8))
            animItems += logCard
        }

        // Quiet footer
        val footer = TextView(this).apply {
            text = "Aviz Buds 1.2 · com.avizbuds"
            textSize = 12f
            typeface = regularTypeface()
            setTextColor(Palette.TEXT_MUTED)
            includeFontPadding = false
        }
        page.addView(footer, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(24); leftMargin = dp(4)
        })
        animItems += footer
    }

    private fun buildHeroDeviceCard(d: DeviceSnapshot): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(20), dp(20), dp(20))
            background = roundedBg(this@MainActivity, Palette.CARD, 20f, Palette.HAIRLINE_STRONG, 1f)

            // Top row: glyph + name/chips + animated circular battery ring
            val top = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL

                val glyphBox = FrameLayout(this@MainActivity).apply {
                    background = roundedBg(this@MainActivity, Palette.RAISED, 12f, Palette.HAIRLINE, 1f)
                    addView(
                        DeviceGlyphView(this@MainActivity, d.kind.toGlyph(), Palette.TEXT_PRIMARY),
                        FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER)
                    )
                }
                addView(glyphBox, LinearLayout.LayoutParams(dp(46), dp(46)))

                val info = LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(12), 0, dp(12), 0)
                    addView(TextView(this@MainActivity).apply {
                        text = d.displayName
                        textSize = 17f
                        typeface = mediumTypeface()
                        setTextColor(Palette.TEXT_PRIMARY)
                        maxLines = 1
                        ellipsize = TextUtils.TruncateAt.END
                        includeFontPadding = false
                    })
                    val chips = LinearLayout(this@MainActivity).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        setPadding(0, dp(6), 0, 0)
                        addView(statusChip(this@MainActivity, d.connectionType, accent = d.isActiveOutput))
                        if (d.isActiveOutput) {
                            addView(
                                statusChip(this@MainActivity, "Active output", accent = false),
                                LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                                    leftMargin = dp(6)
                                }
                            )
                        }
                    }
                    addView(chips)
                }
                addView(info, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

                addView(
                    BatteryRingView(this@MainActivity, d.battery, strokeDp = 4.5f, labelSizeSp = 15f, showCenterText = true, animateOnAttach = true),
                    LinearLayout.LayoutParams(dp(58), dp(58))
                )
            }
            addView(top)

            // Hairline divider
            addView(View(this@MainActivity).apply { setBackgroundColor(Palette.HAIRLINE) },
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 1).apply {
                    topMargin = dp(16); bottomMargin = dp(14)
                })

            // Battery detail rows
            d.rows().forEachIndexed { idx, row ->
                val line = LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    if (idx > 0) setPadding(0, dp(10), 0, 0)

                    addView(TextView(this@MainActivity).apply {
                        text = row.label
                        textSize = 13f
                        typeface = regularTypeface()
                        setTextColor(Palette.TEXT_SECONDARY)
                        includeFontPadding = false
                    }, LinearLayout.LayoutParams(dp(72), LinearLayout.LayoutParams.WRAP_CONTENT))

                    addView(
                        batteryMeter(this@MainActivity, row.level, heightDp = 5),
                        LinearLayout.LayoutParams(0, dp(5), 1f).apply { leftMargin = dp(12); rightMargin = dp(12) }
                    )

                    addView(TextView(this@MainActivity).apply {
                        text = formatPercent(row.level)
                        textSize = 13f
                        typeface = mediumTypeface()
                        fontFeatureSettings = "tnum"
                        gravity = Gravity.END
                        setTextColor(if (row.level in 0..100) Palette.TEXT_PRIMARY else Palette.TEXT_MUTED)
                        includeFontPadding = false
                    }, LinearLayout.LayoutParams(dp(84), LinearLayout.LayoutParams.WRAP_CONTENT))
                }
                addView(line)
            }

            // Inline media volume slider for quick control
            val volumeBlock = buildVolumeControl()
            addView(volumeBlock, marginTop(16))

            // Quick launch into Earphones_1.0 (Neckband EQ) when installed for OnePlus Z2
            if (d.kind == DeviceKind.NECKBAND && isNeckbandEqInstalled(this@MainActivity)) {
                addView(
                    actionButton(this@MainActivity, "Open Neckband EQ", primary = false, activeAccent = true, icon = GlyphKind.EXTERNAL) {
                        launchNeckbandEq()
                    },
                    marginTop(14)
                )
            }
        }
    }

    private fun buildOfflineDeviceCard(d: DeviceSnapshot): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(16), dp(14), dp(16), dp(14))
        background = roundedBg(this@MainActivity, Palette.CARD, 16f, Palette.HAIRLINE, 1f)

        val glyphBox = FrameLayout(this@MainActivity).apply {
            background = roundedBg(this@MainActivity, Palette.RAISED, 10f, Palette.HAIRLINE, 1f)
            addView(
                DeviceGlyphView(this@MainActivity, d.kind.toGlyph(), Palette.TEXT_MUTED),
                FrameLayout.LayoutParams(dp(20), dp(20), Gravity.CENTER)
            )
        }
        addView(glyphBox, LinearLayout.LayoutParams(dp(38), dp(38)))

        val col = LinearLayout(this@MainActivity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), 0, dp(12), 0)
            addView(TextView(this@MainActivity).apply {
                text = d.displayName
                textSize = 14f
                typeface = mediumTypeface()
                setTextColor(Palette.TEXT_PRIMARY)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                includeFontPadding = false
            })
            addView(TextView(this@MainActivity).apply {
                text = "Offline · ${formatRelativeTime(d.lastSeenMs)}"
                textSize = 12f
                typeface = regularTypeface()
                fontFeatureSettings = "tnum"
                setTextColor(Palette.TEXT_MUTED)
                setPadding(0, dp(2), 0, 0)
                includeFontPadding = false
            })
        }
        addView(col, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

        val lastBat = if (d.lastKnownBattery in 0..100) "Last ${d.lastKnownBattery}%" else "—"
        addView(TextView(this@MainActivity).apply {
            text = lastBat
            textSize = 12f
            typeface = regularTypeface()
            fontFeatureSettings = "tnum"
            setTextColor(Palette.TEXT_MUTED)
            includeFontPadding = false
        })
    }

    private fun buildPopupTab(
        page: LinearLayout,
        animItems: MutableList<View>,
        liveDevice: DeviceSnapshot?
    ) {
        val style = Prefs.popupStyle(this)
        val durationMs = Prefs.popupDurationMs(this)
        val autoEnabled = Prefs.autoPopup(this)
        val overlayOk = Settings.canDrawOverlays(this)
        val previewDevice = liveDevice ?: samplePreviewDevice(previewKind)

        // Inline interactive preview stage
        val stage = FrameLayout(this).apply {
            setPadding(dp(14), dp(14), dp(14), dp(14))
            background = roundedBg(this@MainActivity, Color.parseColor("#07090F"), 20f, Palette.HAIRLINE, 1f)
            minimumHeight = dp(176)
        }
        val stageHint = TextView(this).apply {
            text = "Preview · ${style.label}"
            textSize = 11f
            typeface = regularTypeface()
            setTextColor(Palette.TEXT_MUTED)
            includeFontPadding = false
        }
        stage.addView(
            stageHint,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                (if (style == PopupStyle.TOP_BANNER) Gravity.BOTTOM else Gravity.TOP) or Gravity.CENTER_HORIZONTAL)
        )

        val previewCard = PopupCardFactory.build(
            this,
            previewDevice,
            style,
            showProgressTrack = true,
            animateRing = true
        ).card
        stage.addView(
            previewCard,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                (if (style == PopupStyle.TOP_BANNER) Gravity.TOP else Gravity.BOTTOM) or Gravity.CENTER_HORIZONTAL
            ).apply {
                if (style == PopupStyle.TOP_BANNER) topMargin = dp(4) else bottomMargin = dp(4)
            }
        )
        page.addView(stage)
        animItems += stage

        // Preview live overlay button + sample device toggle
        val btnRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(
                actionButton(
                    this@MainActivity,
                    if (overlayOk) "Test live popup" else "Allow popup overlay",
                    primary = true
                ) {
                    if (overlayOk) {
                        PopupOverlayManager.show(this@MainActivity, previewDevice, style, durationMs)
                    } else {
                        openOverlaySettings()
                    }
                },
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            )
            if (liveDevice == null) {
                addView(
                    actionButton(
                        this@MainActivity,
                        if (previewKind == DeviceKind.BUDS) "Try Z2" else "Try Aviz",
                        primary = false
                    ) {
                        previewKind = if (previewKind == DeviceKind.BUDS) DeviceKind.NECKBAND else DeviceKind.BUDS
                        renderTab(animate = false)
                    },
                    LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                        leftMargin = dp(10)
                    }
                )
            }
        }
        page.addView(btnRow, marginTop(14))
        animItems += btnRow

        // Popup style picker
        val styleLabel = sectionLabel("Style")
        page.addView(styleLabel, marginTop(22))
        animItems += styleLabel

        val stylePicker = SegmentedPicker(
            this,
            PopupStyle.values().map { it.label },
            style.ordinal
        ) { idx ->
            Prefs.setPopupStyle(this, PopupStyle.values()[idx])
            renderTab(animate = false)
        }
        page.addView(stylePicker, marginTop(8))
        animItems += stylePicker

        // Popup duration picker
        val durations = listOf(3000L to "3s", 4500L to "4.5s", 6000L to "6s")
        val durIdx = durations.indexOfFirst { it.first == durationMs }.takeIf { it >= 0 } ?: 1
        val durLabel = sectionLabel("Auto-dismiss delay")
        page.addView(durLabel, marginTop(20))
        animItems += durLabel

        val durPicker = SegmentedPicker(this, durations.map { it.second }, durIdx) { idx ->
            Prefs.setPopupDurationMs(this, durations[idx].first)
        }
        page.addView(durPicker, marginTop(8))
        animItems += durPicker

        // Behavior toggles card
        val behaviorCard = sectionCard("Behavior").apply {
            addView(
                toggleRow(
                    this@MainActivity,
                    "Auto popup on connect",
                    "Show the battery overlay when earphones connect",
                    autoEnabled
                ) { Prefs.setAutoPopup(this@MainActivity, it) },
                marginTop(6)
            )
            addView(helperCopy("Swipe away (or tap) any live popup to dismiss early. Motion respects system reduced-motion settings.", topDp = 8, botDp = 0))
        }
        page.addView(behaviorCard, marginTop(20))
        animItems += behaviorCard
    }

    private fun buildAudioTab(
        page: LinearLayout,
        animItems: MutableList<View>,
        liveDevice: DeviceSnapshot?
    ) {
        // Quick volume card
        val volumeCard = sectionCard("Output & volume").apply {
            addView(helperCopy(
                if (liveDevice != null) "Routing to ${liveDevice.displayName} (${liveDevice.connectionType})"
                else "No active Bluetooth audio output detected",
                topDp = 4, botDp = 12
            ))
            addView(buildVolumeControl())
        }
        page.addView(volumeCard)
        animItems += volumeCard

        // Stereo L/R & 80 Hz Phase Check adapted from Earphones_1.0
        val phaseCard = sectionCard("Stereo L/R & phase check").apply {
            addView(helperCopy("Verify driver polarity on modded neckbands or earbuds (3s gentle tone)", topDp = 4, botDp = 12))

            val row1 = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                addView(phaseButton(PhaseMode.LEFT, "Left · 440 Hz"), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                addView(phaseButton(PhaseMode.RIGHT, "Right · 440 Hz"), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = dp(10) })
            }
            addView(row1)

            val row2 = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                addView(phaseButton(PhaseMode.IN_PHASE, "In-Phase · 80 Hz"), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                addView(phaseButton(PhaseMode.OUT_OF_PHASE, "Out-of-Phase"), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = dp(10) })
            }
            addView(row2, marginTop(10))

            addView(helperCopy("If Out-of-Phase sounds louder or bassier than In-Phase, swap the + and − leads on the right driver", topDp = 12, botDp = 0))
        }
        page.addView(phaseCard, marginTop(16))
        animItems += phaseCard

        // Discovery & Earphones_1.0 companion card
        val eqInstalled = isNeckbandEqInstalled(this)
        val settingsCard = sectionCard("Devices & companion").apply {
            addView(
                toggleRow(
                    this@MainActivity,
                    "Show all Bluetooth audio",
                    "Include other paired headphones and speakers alongside Aviz 180 and OnePlus Z2",
                    Prefs.showAllDevices(this@MainActivity)
                ) {
                    Prefs.setShowAllDevices(this@MainActivity, it)
                    renderTab(animate = false)
                },
                marginTop(6)
            )
            if (eqInstalled) {
                addView(View(this@MainActivity).apply { setBackgroundColor(Palette.HAIRLINE) },
                    LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 1).apply {
                        topMargin = dp(12); bottomMargin = dp(12)
                    })
                addView(actionButton(this@MainActivity, "Open Neckband EQ (Earphones 1.0)", primary = false, activeAccent = true, icon = GlyphKind.EXTERNAL) {
                    launchNeckbandEq()
                })
            } else {
                addView(helperCopy("Separate package from Earphones_1.0 (Neckband EQ) so both apps stay installed side by side", topDp = 10, botDp = 0))
            }
        }
        page.addView(settingsCard, marginTop(16))
        animItems += settingsCard
    }

    private fun phaseButton(mode: PhaseMode, label: String): LinearLayout {
        val active = activePhaseMode == mode
        return actionButton(
            this,
            if (active) "Stop" else label,
            primary = false,
            activeAccent = active,
            icon = if (active) GlyphKind.STOP else GlyphKind.WAVE
        ) {
            phasePlayer.toggle(mode)
        }
    }

    private fun syncVolumeUi() {
        val am = getSystemService(AudioManager::class.java) ?: return
        val maxVol = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val curVol = am.getStreamVolume(AudioManager.STREAM_MUSIC)
        activeVolumeSeek?.get()?.let { sb ->
            if (sb.progress != curVol) sb.progress = curVol
        }
        activeVolumePct?.get()?.text = "${(curVol * 100) / maxVol}%"
    }

    private fun buildVolumeControl(): LinearLayout {
        val am = getSystemService(AudioManager::class.java)
        val maxVol = am?.getStreamMaxVolume(AudioManager.STREAM_MUSIC)?.coerceAtLeast(1) ?: 15
        val curVol = am?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: 0
        val pctLabel = TextView(this).apply {
            text = "${(curVol * 100) / maxVol}%"
            textSize = 12f
            typeface = mediumTypeface()
            fontFeatureSettings = "tnum"
            setTextColor(Palette.TEXT_PRIMARY)
            includeFontPadding = false
        }

        val seek = SeekBar(this).apply {
            max = maxVol
            progress = curVol
            progressTintList = android.content.res.ColorStateList.valueOf(Palette.ACCENT)
            thumbTintList = android.content.res.ColorStateList.valueOf(Palette.TEXT_PRIMARY)
            progressBackgroundTintList = android.content.res.ColorStateList.valueOf(Palette.TRACK)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, value: Int, fromUser: Boolean) {
                    pctLabel.text = "${(value * 100) / maxVol}%"
                    if (fromUser) {
                        am?.setStreamVolume(AudioManager.STREAM_MUSIC, value, 0)
                    }
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        }
        activeVolumeSeek = WeakReference(seek)
        activeVolumePct = WeakReference(pctLabel)

        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val topRow = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                addView(
                    DeviceGlyphView(this@MainActivity, GlyphKind.VOLUME, Palette.TEXT_MUTED),
                    LinearLayout.LayoutParams(dp(16), dp(16)).apply { rightMargin = dp(8) }
                )
                addView(TextView(this@MainActivity).apply {
                    text = "Media volume"
                    textSize = 12f
                    typeface = regularTypeface()
                    setTextColor(Palette.TEXT_SECONDARY)
                    includeFontPadding = false
                }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                addView(pctLabel)
            }
            addView(topRow)
            addView(seek, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(4)
            })
        }
    }

    private fun buildEmptyCard(heading: String, detail: String): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(20), dp(22), dp(20), dp(22))
        background = roundedBg(this@MainActivity, Palette.CARD, 20f, Palette.HAIRLINE, 1f)

        val glyphBox = FrameLayout(this@MainActivity).apply {
            background = roundedBg(this@MainActivity, Palette.RAISED, 12f, Palette.HAIRLINE, 1f)
            addView(
                DeviceGlyphView(this@MainActivity, GlyphKind.BLUETOOTH, Palette.TEXT_MUTED),
                FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER)
            )
        }
        addView(glyphBox, LinearLayout.LayoutParams(dp(42), dp(42)))
        addView(TextView(this@MainActivity).apply {
            text = heading
            textSize = 16f
            typeface = mediumTypeface()
            setTextColor(Palette.TEXT_PRIMARY)
            setPadding(0, dp(16), 0, 0)
            includeFontPadding = false
        })
        addView(helperCopy(detail, topDp = 6, botDp = 0))
    }

    private fun sectionCard(title: String): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(18), dp(16), dp(18), dp(16))
        background = roundedBg(this@MainActivity, Palette.CARD, 16f, Palette.HAIRLINE, 1f)
        addView(TextView(this@MainActivity).apply {
            text = title
            textSize = 13f
            typeface = mediumTypeface()
            setTextColor(Palette.TEXT_SECONDARY)
            includeFontPadding = false
        })
    }

    private fun sectionLabel(title: String): TextView = TextView(this).apply {
        text = title
        textSize = 13f
        typeface = mediumTypeface()
        setTextColor(Palette.TEXT_SECONDARY)
        setPadding(dp(4), 0, 0, 0)
        includeFontPadding = false
    }

    private fun helperCopy(copy: String, topDp: Int, botDp: Int): TextView = TextView(this).apply {
        text = copy
        textSize = 13f
        typeface = regularTypeface()
        setTextColor(Palette.TEXT_MUTED)
        setLineSpacing(dpf(3f), 1f)
        setPadding(0, dp(topDp), 0, dp(botDp))
        includeFontPadding = false
    }

    private fun marginTop(dpVal: Int) = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT,
        LinearLayout.LayoutParams.WRAP_CONTENT
    ).apply { topMargin = dp(dpVal) }

    private fun openOverlaySettings() {
        startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
    }

    private fun launchNeckbandEq() {
        val intent = packageManager.getLaunchIntentForPackage(NECKBAND_EQ_PACKAGE) ?: return
        startActivity(intent)
    }
}

class ConnectReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        @Suppress("DEPRECATION")
        val d = i.getParcelableExtra<BluetoothDevice>(BluetoothDevice.EXTRA_DEVICE) ?: return
        if (!btAllowed(c)) return

        val rawName = runCatching { d.name }.getOrNull().orEmpty()
        val match = Prefs.showAllDevices(c) || isMineName(rawName)
        if (!match) return

        val disp = displayNameFor(rawName)
        val addr = runCatching { d.address }.getOrNull().orEmpty()

        when (i.action) {
            BluetoothDevice.ACTION_ACL_DISCONNECTED -> {
                val hist = Prefs.historyFor(c, addr)
                Prefs.recordEvent(c, disp, "Disconnected", hist?.lastBattery ?: -1)
                return
            }
            BluetoothDevice.ACTION_ACL_CONNECTED -> {
                val pending = goAsync()
                val appContext = c.applicationContext
                // Wait briefly for the earbuds to report their initial battery level.
                Handler(Looper.getMainLooper()).postDelayed({
                    val snap = snapshotForDevice(appContext, d)
                    Prefs.recordEvent(appContext, snap.displayName, "Connected", snap.battery)
                    if (!Prefs.autoPopup(appContext) || !Settings.canDrawOverlays(appContext)) {
                        runCatching { pending.finish() }
                        return@postDelayed
                    }
                    PopupOverlayManager.show(
                        appContext,
                        snap,
                        Prefs.popupStyle(appContext),
                        Prefs.popupDurationMs(appContext)
                    ) {
                        runCatching { pending.finish() }
                    }
                }, 1800L)
            }
        }
    }
}
