package com.avizbuds

import android.Manifest
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.PixelFormat
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.lang.ref.WeakReference

/** Minimal LifecycleOwner + SavedStateRegistryOwner so ComposeView runs cleanly in WindowManager overlays. */
private class OverlayLifecycleOwner : LifecycleOwner, SavedStateRegistryOwner {
    private val lifecycleRegistry = LifecycleRegistry(this)
    private val savedStateController = SavedStateRegistryController.create(this)

    override val lifecycle: Lifecycle get() = lifecycleRegistry
    override val savedStateRegistry: SavedStateRegistry get() = savedStateController.savedStateRegistry

    fun start() {
        savedStateController.performRestore(null)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_START)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
    }

    fun destroy() {
        runCatching {
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        }
    }
}

/**
 * M3 Expressive ComposeView overlay controller for ConnectReceiver and "Test live popup".
 * Supports rounded bottom sheet slide-up (plus Banner & Minimal), M3E spring physics,
 * swipe-to-dismiss, tap-to-dismiss, single-instance replacement, and PendingResult cleanup.
 */
object PopupOverlayManager {
    private val main = Handler(Looper.getMainLooper())
    private var activeView: WeakReference<ComposeView>? = null
    private var activeOwner: OverlayLifecycleOwner? = null
    private var activeWm: WeakReference<WindowManager>? = null
    private var activeFinish: (() -> Unit)? = null

    private fun removeNow(wm: WindowManager?, view: ComposeView?) {
        if (view != null) {
            runCatching { wm?.removeViewImmediate(view) }
        }
        if (activeView?.get() === view) {
            activeOwner?.destroy()
            activeOwner = null
            activeView = null
            activeWm = null
            activeFinish?.invoke()
            activeFinish = null
        }
    }

    private fun Context.dpPx(v: Float): Float =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, resources.displayMetrics)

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

        main.post {
            removeNow(activeWm?.get(), activeView?.get())

            val owner = OverlayLifecycleOwner()
            owner.start()
            val isTop = style == PopupStyle.TOP_BANNER
            val startY = appContext.dpPx(if (isTop) -28f else 56f)
            val exitY = appContext.dpPx(if (isTop) -40f else 64f)
            val swipeThreshold = appContext.dpPx(48f)

            var finished = false
            val finishOnce = {
                if (!finished) {
                    finished = true
                    onDone?.invoke()
                }
            }

            val composeView = ComposeView(appContext).apply {
                setViewTreeLifecycleOwner(owner)
                setViewTreeSavedStateRegistryOwner(owner)
            }

            composeView.setContent {
                val scope = rememberCoroutineScope()
                val offsetY = remember { Animatable(startY) }
                val alpha = remember { Animatable(0f) }
                val dwell = remember { Animatable(1f) }
                var dismissing by remember { mutableStateOf(false) }

                fun dismiss() {
                    if (dismissing) return
                    dismissing = true
                    scope.launch {
                        launch { alpha.animateTo(0f, tween(180)) }
                        offsetY.animateTo(exitY, tween(200))
                        removeNow(wm, composeView)
                        finishOnce()
                    }
                }

                LaunchedEffect(Unit) {
                    launch { alpha.animateTo(1f, tween(220)) }
                    offsetY.animateTo(0f, spring(dampingRatio = 0.78f, stiffness = 280f))
                    dwell.animateTo(0f, tween(durationMillis = durationMs.toInt(), easing = LinearEasing))
                    delay(40)
                    dismiss()
                }

                AvizBudsM3ETheme(
                    context = appContext,
                    useDynamicColor = Prefs.dynamicColor(appContext)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(
                                start = 12.dp,
                                end = 12.dp,
                                top = if (isTop) 16.dp else 14.dp,
                                bottom = if (isTop) 14.dp else 20.dp
                            )
                            .graphicsLayer {
                                translationY = offsetY.value
                                this.alpha = alpha.value
                            }
                            .pointerInput(Unit) {
                                detectTapGestures(onTap = { dismiss() })
                            }
                            .pointerInput(Unit) {
                                detectVerticalDragGestures(
                                    onDragEnd = {
                                        val past = if (isTop) offsetY.value < -swipeThreshold else offsetY.value > swipeThreshold
                                        if (past) {
                                            dismiss()
                                        } else {
                                            scope.launch {
                                                offsetY.animateTo(0f, spring(dampingRatio = 0.8f, stiffness = 360f))
                                                alpha.animateTo(1f, tween(140))
                                            }
                                        }
                                    },
                                    onVerticalDrag = { _, dragAmount ->
                                        val next = if (isTop) (offsetY.value + dragAmount).coerceAtMost(0f)
                                        else (offsetY.value + dragAmount).coerceAtLeast(0f)
                                        scope.launch {
                                            offsetY.snapTo(next)
                                            val fade = (kotlin.math.abs(next) / appContext.dpPx(140f)).coerceIn(0f, 0.7f)
                                            alpha.snapTo(1f - fade)
                                        }
                                    }
                                )
                            }
                    ) {
                        PopupCardComposable(
                            device = device,
                            style = style,
                            dwellProgress = dwell.value,
                            animateRing = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            val maxCardW = appContext.dpPx(440f).toInt()
            val screenW = appContext.resources.displayMetrics.widthPixels
            val lp = WindowManager.LayoutParams(
                minOf(screenW, maxCardW),
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = (if (isTop) Gravity.TOP else Gravity.BOTTOM) or Gravity.CENTER_HORIZONTAL
            }

            val added = runCatching { wm.addView(composeView, lp) }.isSuccess
            if (!added) {
                owner.destroy()
                finishOnce()
                return@post
            }
            activeView = WeakReference(composeView)
            activeOwner = owner
            activeWm = WeakReference(wm)
            activeFinish = finishOnce
        }
        return true
    }
}

class MainActivity : ComponentActivity() {
    private var receiverRegistered = false
    private var callbackRegistered = false
    private lateinit var phasePlayer: PhaseTestPlayer

    private var btOkState by mutableStateOf(false)
    private var overlayOkState by mutableStateOf(false)
    private var devicesState by mutableStateOf<List<DeviceSnapshot>>(emptyList())
    private var eventsState by mutableStateOf<List<ActivityEntry>>(emptyList())
    private var popupStyleState by mutableStateOf(PopupStyle.BOTTOM_CARD)
    private var popupDurationState by mutableLongStateOf(4500L)
    private var autoPopupState by mutableStateOf(true)
    private var showAllState by mutableStateOf(false)
    private var dynamicColorState by mutableStateOf(false)
    private var volumeState by mutableIntStateOf(0)
    private var maxVolumeState by mutableIntStateOf(15)
    private var eqInstalledState by mutableStateOf(false)
    private var phaseModeState by mutableStateOf<PhaseMode?>(null)
    private var currentTabState by mutableStateOf(AppTab.DEVICES)
    private var previewKindState by mutableStateOf(DeviceKind.BUDS)
    private var refreshSpinState by mutableFloatStateOf(0f)

    private val audioCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) = refreshAll()
        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) = refreshAll()
    }

    private val updates = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            if (i.action == "android.media.VOLUME_CHANGED_ACTION") {
                syncVolume()
            } else {
                refreshAll()
            }
        }
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        enableEdgeToEdge()
        EqRepository.init(this)

        phasePlayer = PhaseTestPlayer { mode ->
            phaseModeState = mode
        }

        if (!btAllowed(this)) {
            requestPermissions(arrayOf(Manifest.permission.BLUETOOTH_CONNECT), 1)
        }

        refreshAll()

        setContent {
            val eqSettings by EqRepository.settings.collectAsState()
            val eqServiceRunning by EqRepository.isServiceRunning.collectAsState()
            val dspStatus by EqRepository.dspStatus.collectAsState()

            AvizBudsM3ETheme(
                context = this,
                useDynamicColor = dynamicColorState
            ) {
                AvizBudsScreen(
                    state = AppUiState(
                        btAllowed = btOkState,
                        overlayAllowed = overlayOkState,
                        devices = devicesState,
                        events = eventsState,
                        popupStyle = popupStyleState,
                        popupDurationMs = popupDurationState,
                        autoPopup = autoPopupState,
                        showAllDevices = showAllState,
                        dynamicColor = dynamicColorState,
                        volume = volumeState,
                        maxVolume = maxVolumeState,
                        eqInstalled = eqInstalledState,
                        eqSettings = eqSettings,
                        eqServiceRunning = eqServiceRunning,
                        dspStatus = dspStatus,
                        phaseMode = phaseModeState,
                        currentTab = currentTabState,
                        previewKind = previewKindState,
                        refreshSpin = refreshSpinState
                    ),
                    onTabChange = { next ->
                        if (next != AppTab.AUDIO) phasePlayer.stop()
                        currentTabState = next
                    },
                    onRefresh = {
                        refreshSpinState += 360f
                        refreshAll()
                    },
                    onRequestBt = {
                        requestPermissions(arrayOf(Manifest.permission.BLUETOOTH_CONNECT), 1)
                    },
                    onRequestOverlay = {
                        startActivity(
                            Intent(
                                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                Uri.parse("package:$packageName")
                            )
                        )
                    },
                    onVolumeChange = { vol ->
                        getSystemService(AudioManager::class.java)
                            ?.setStreamVolume(AudioManager.STREAM_MUSIC, vol, 0)
                        volumeState = vol
                    },
                    onOpenEq = {
                        packageManager.getLaunchIntentForPackage(NECKBAND_EQ_PACKAGE)?.let {
                            startActivity(it)
                        }
                    },
                    onToggleEqService = {
                        if (eqServiceRunning) {
                            EqService.stop(this)
                        } else {
                            if (Build.VERSION.SDK_INT >= 33 &&
                                checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED
                            ) {
                                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 2)
                            }
                            EqService.start(this)
                        }
                    },
                    onToggleEqMaster = { EqRepository.setMasterEnabled(it) },
                    onToggleDolby = { EqRepository.setDolbyMode(it) },
                    onApplyZ2Preset = { EqRepository.applyZ2Preset() },
                    onResetEqFlat = { EqRepository.resetFlat() },
                    onPreAmpChange = { EqRepository.setPreAmpGain(it) },
                    onBassBoostChange = { EqRepository.setBassBoostEnabled(it) },
                    onEqBandChange = { idx, gain -> EqRepository.setBandGain(idx, gain) },
                    onPopupStyleChange = {
                        Prefs.setPopupStyle(this, it)
                        popupStyleState = it
                    },
                    onPopupDurationChange = {
                        Prefs.setPopupDurationMs(this, it)
                        popupDurationState = it
                    },
                    onAutoPopupChange = {
                        Prefs.setAutoPopup(this, it)
                        autoPopupState = it
                    },
                    onTestPopup = { device ->
                        PopupOverlayManager.show(this, device, popupStyleState, popupDurationState)
                    },
                    onTogglePreviewKind = {
                        previewKindState = if (previewKindState == DeviceKind.BUDS) DeviceKind.NECKBAND else DeviceKind.BUDS
                    },
                    onToggleShowAll = {
                        Prefs.setShowAllDevices(this, it)
                        showAllState = it
                        refreshAll()
                    },
                    onToggleDynamicColor = {
                        Prefs.setDynamicColor(this, it)
                        dynamicColorState = it
                    },
                    onTogglePhase = { mode ->
                        phasePlayer.toggle(mode)
                    }
                )
            }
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
            getSystemService(AudioManager::class.java)
                ?.registerAudioDeviceCallback(audioCallback, Handler(Looper.getMainLooper()))
            callbackRegistered = true
        }
        refreshAll()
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

    @Deprecated("Deprecated in Java")
    override fun onRequestPermissionsResult(r: Int, p: Array<String>, g: IntArray) {
        super.onRequestPermissionsResult(r, p, g)
        refreshAll()
    }

    private fun syncVolume() {
        val am = getSystemService(AudioManager::class.java) ?: return
        maxVolumeState = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        volumeState = am.getStreamVolume(AudioManager.STREAM_MUSIC)
    }

    private fun refreshAll() {
        btOkState = btAllowed(this)
        overlayOkState = Settings.canDrawOverlays(this)
        popupStyleState = Prefs.popupStyle(this)
        popupDurationState = Prefs.popupDurationMs(this)
        autoPopupState = Prefs.autoPopup(this)
        showAllState = Prefs.showAllDevices(this)
        dynamicColorState = Prefs.dynamicColor(this)
        eqInstalledState = isNeckbandEqInstalled(this)
        devicesState = loadDevices(this, includeAll = showAllState)
        eventsState = Prefs.recentEvents(this)
        syncVolume()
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
            }
            BluetoothDevice.ACTION_ACL_CONNECTED -> {
                val pending = goAsync()
                val appContext = c.applicationContext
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
