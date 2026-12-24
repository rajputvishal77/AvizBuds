package com.avizbuds

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.media.audiofx.AudioEffect
import android.media.audiofx.DynamicsProcessing
import android.media.audiofx.Equalizer
import android.os.Build
import android.os.IBinder
import androidx.annotation.RequiresApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

/** Receives media-player audio session broadcasts so per-app DynamicsProcessing stays attached. */
class AudioSessionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (!EqRepository.isServiceRunning.value) return
        val sessionId = intent.getIntExtra(AudioEffect.EXTRA_AUDIO_SESSION, AudioEffect.ERROR_BAD_VALUE)
        if (sessionId <= 0) return

        val action = when (intent.action) {
            AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION -> EqService.ACTION_ATTACH_SESSION
            AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION -> EqService.ACTION_DETACH_SESSION
            else -> return
        }
        runCatching {
            context.startService(
                Intent(context, EqService::class.java).apply {
                    this.action = action
                    putExtra(AudioEffect.EXTRA_AUDIO_SESSION, sessionId)
                }
            )
        }
    }
}

/**
 * Hybrid global (Session 0) + per-app DynamicsProcessing foreground service ported from Earphones_1.0.
 * Features:
 * - 10-band ISO-octave EQ (31 Hz to 16 kHz)
 * - Pre-Amp headroom (-2.5 dB Dolby ON / -1.0 dB Dolby OFF)
 * - Optional Bass Boost low-shelf in Pre-EQ (+4.0 dB @ 62 Hz, +2.0 dB @ 125 Hz)
 * - -1.0 dB Limiter stage to protect 13mm boAt drivers from clipping
 * - 1.5s Watchdog loop when Dolby Atmos Mode is ON
 * - Legacy Equalizer fallback on Android 8.x (API 26–27)
 */
class EqService : Service() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val dspLock = Any()

    private var globalDynamics: DynamicsProcessing? = null
    private val activeDynamics = ConcurrentHashMap<Int, DynamicsProcessing>()

    private var globalLegacyEq: Equalizer? = null
    private val activeLegacy = ConcurrentHashMap<Int, Equalizer>()

    private var sessionReceiverRegistered = false
    private var watchdogJob: Job? = null
    private var lastApplied: EqSettings? = null

    private val sessionReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val id = intent.getIntExtra(AudioEffect.EXTRA_AUDIO_SESSION, AudioEffect.ERROR_BAD_VALUE)
            if (id <= 0) return
            when (intent.action) {
                AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION -> attachAppSession(id)
                AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION -> detachAppSession(id)
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        EqRepository.init(this)
        createChannel()
        registerSessionReceiver()
        EqRepository.updateServiceRunning(true)

        val settings = EqRepository.settings.value
        val notif = buildNotification(settings)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        } else {
            startForeground(NOTIF_ID, notif)
        }

        applyAll(settings, forceAll = true)
        syncWatchdog(settings.dolbyModeEnabled)
        observeSettings()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_TOGGLE_MASTER -> EqRepository.setMasterEnabled(!EqRepository.settings.value.isMasterEnabled)
            ACTION_ATTACH_SESSION -> {
                val id = intent.getIntExtra(AudioEffect.EXTRA_AUDIO_SESSION, AudioEffect.ERROR_BAD_VALUE)
                if (id > 0) attachAppSession(id)
            }
            ACTION_DETACH_SESSION -> {
                val id = intent.getIntExtra(AudioEffect.EXTRA_AUDIO_SESSION, AudioEffect.ERROR_BAD_VALUE)
                if (id > 0) detachAppSession(id)
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        pauseWatchdog()
        unregisterSessionReceiver()
        releaseAllSessions()
        EqRepository.updateServiceRunning(false)
        EqRepository.updateDspStatus(DspEngineStatus.Inactive)
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun observeSettings() {
        serviceScope.launch {
            EqRepository.settings.collect { settings ->
                syncWatchdog(settings.dolbyModeEnabled)
                applyAll(settings, forceAll = false)
                updateNotification(settings)
                publishStatus()
            }
        }
    }

    private fun registerSessionReceiver() {
        if (sessionReceiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION)
            addAction(AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION)
        }
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(sessionReceiver, filter, RECEIVER_EXPORTED)
        else registerReceiver(sessionReceiver, filter)
        sessionReceiverRegistered = true
    }

    private fun unregisterSessionReceiver() {
        if (!sessionReceiverRegistered) return
        runCatching { unregisterReceiver(sessionReceiver) }
        sessionReceiverRegistered = false
    }

    private fun syncWatchdog(dolbyEnabled: Boolean) {
        if (dolbyEnabled) startWatchdog() else pauseWatchdog()
    }

    private fun startWatchdog() {
        if (watchdogJob?.isActive == true) return
        watchdogJob = serviceScope.launch {
            while (isActive) {
                delay(WATCHDOG_INTERVAL_MS)
                val settings = EqRepository.settings.value
                if (!settings.isMasterEnabled || !settings.dolbyModeEnabled) continue
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    synchronized(dspLock) {
                        val lostGlobal = globalDynamics?.let { !runCatching { it.hasControl() }.getOrDefault(false) } ?: true
                        if (lostGlobal) recreateGlobalLocked(settings)
                    }
                }
                publishStatus()
            }
        }
    }

    private fun pauseWatchdog() {
        watchdogJob?.cancel()
        watchdogJob = null
    }

    private fun applyAll(settings: EqSettings, forceAll: Boolean) {
        synchronized(dspLock) {
            val prev = lastApplied
            if (!forceAll && prev == settings) return

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val dp = globalDynamics
                if (dp == null || !applyDynamics(dp, settings, prev, forceAll)) {
                    recreateGlobalLocked(settings)
                }
                val dead = mutableListOf<Int>()
                activeDynamics.forEach { (id, sessionDp) ->
                    if (!applyDynamics(sessionDp, settings, prev, forceAll)) dead += id
                }
                dead.forEach { id ->
                    activeDynamics.remove(id)?.let { runCatching { it.enabled = false; it.release() } }
                }
            } else {
                val eq = globalLegacyEq
                if (eq == null || !applyLegacy(eq, settings)) recreateGlobalLocked(settings)
                val dead = mutableListOf<Int>()
                activeLegacy.forEach { (id, sessionEq) ->
                    if (!applyLegacy(sessionEq, settings)) dead += id
                }
                dead.forEach { id ->
                    activeLegacy.remove(id)?.let { runCatching { it.enabled = false; it.release() } }
                }
            }
            lastApplied = settings
        }
    }

    private fun recreateGlobalLocked(settings: EqSettings) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            runCatching { globalDynamics?.enabled = false; globalDynamics?.release() }
            globalDynamics = runCatching {
                createDynamics(GLOBAL_SESSION_ID).also { applyDynamics(it, settings, null, true) }
            }.getOrNull()
        } else {
            runCatching { globalLegacyEq?.enabled = false; globalLegacyEq?.release() }
            globalLegacyEq = runCatching {
                Equalizer(DSP_PRIORITY, GLOBAL_SESSION_ID).also { applyLegacy(it, settings) }
            }.getOrNull()
        }
    }

    private fun attachAppSession(sessionId: Int) {
        val settings = EqRepository.settings.value
        synchronized(dspLock) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                if (activeDynamics.containsKey(sessionId)) return
                runCatching {
                    val dp = createDynamics(sessionId)
                    applyDynamics(dp, settings, null, true)
                    activeDynamics[sessionId] = dp
                }
            } else {
                if (activeLegacy.containsKey(sessionId)) return
                runCatching {
                    val eq = Equalizer(DSP_PRIORITY, sessionId)
                    applyLegacy(eq, settings)
                    activeLegacy[sessionId] = eq
                }
            }
        }
        publishStatus()
    }

    private fun detachAppSession(sessionId: Int) {
        synchronized(dspLock) {
            activeDynamics.remove(sessionId)?.let { runCatching { it.enabled = false; it.release() } }
            activeLegacy.remove(sessionId)?.let { runCatching { it.enabled = false; it.release() } }
        }
        publishStatus()
    }

    private fun releaseAllSessions() {
        synchronized(dspLock) {
            runCatching { globalDynamics?.enabled = false; globalDynamics?.release() }
            globalDynamics = null
            activeDynamics.values.forEach { runCatching { it.enabled = false; it.release() } }
            activeDynamics.clear()
            runCatching { globalLegacyEq?.enabled = false; globalLegacyEq?.release() }
            globalLegacyEq = null
            activeLegacy.values.forEach { runCatching { it.enabled = false; it.release() } }
            activeLegacy.clear()
        }
    }

    @RequiresApi(Build.VERSION_CODES.P)
    private fun createDynamics(sessionId: Int): DynamicsProcessing {
        val config = DynamicsProcessing.Config.Builder(
            DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
            CHANNEL_COUNT,
            true,
            EqConstants.BASS_BOOST_PRE_EQ_CUTOFFS_HZ.size,
            false,
            0,
            true,
            EqConstants.EQ_BANDS.size,
            true
        ).build()

        val dp = DynamicsProcessing(DSP_PRIORITY, sessionId, config)
        dp.setControlStatusListener { _, _ -> publishStatus() }
        val limiter = DynamicsProcessing.Limiter(
            true, true, 0, 1.0f, 60.0f, 10.0f, EqConstants.LIMITER_THRESHOLD_DB, 0.0f
        )
        dp.setLimiterAllChannelsTo(limiter)
        return dp
    }

    @RequiresApi(Build.VERSION_CODES.P)
    private fun applyDynamics(
        dp: DynamicsProcessing,
        settings: EqSettings,
        previous: EqSettings?,
        forceAll: Boolean
    ): Boolean = try {
        if (forceAll || previous?.isMasterEnabled != settings.isMasterEnabled) {
            dp.enabled = settings.isMasterEnabled
        }
        if (!settings.isMasterEnabled) {
            true
        } else {
            val reEnabled = previous?.isMasterEnabled == false
            if (forceAll || reEnabled || previous?.preAmpGainDb != settings.preAmpGainDb) {
                dp.setInputGainAllChannelsTo(settings.preAmpGainDb)
            }
            if (forceAll || reEnabled || previous?.bassBoostEnabled != settings.bassBoostEnabled) {
                val bassGains = settings.computeBassBoostPreEqGains()
                val preEq = DynamicsProcessing.Eq(true, settings.bassBoostEnabled, EqConstants.BASS_BOOST_PRE_EQ_CUTOFFS_HZ.size)
                EqConstants.BASS_BOOST_PRE_EQ_CUTOFFS_HZ.forEachIndexed { i, cutoff ->
                    preEq.setBand(i, DynamicsProcessing.EqBand(true, cutoff, bassGains[i]))
                }
                dp.setPreEqAllChannelsTo(preEq)
            }
            if (forceAll || reEnabled || previous?.bandGains != settings.bandGains) {
                val postEq = DynamicsProcessing.Eq(true, true, EqConstants.EQ_BANDS.size)
                EqConstants.EQ_BANDS.forEachIndexed { i, spec ->
                    postEq.setBand(i, DynamicsProcessing.EqBand(true, spec.cutoffHz, settings.bandGains.getOrElse(i) { 0f }))
                }
                dp.setPostEqAllChannelsTo(postEq)
            }
            true
        }
    } catch (_: Exception) {
        false
    }

    private fun applyLegacy(eq: Equalizer, settings: EqSettings): Boolean = try {
        eq.enabled = settings.isMasterEnabled
        if (settings.isMasterEnabled) {
            val range = eq.bandLevelRange
            val bands = eq.numberOfBands.toInt()
            for (b in 0 until bands) {
                val centerHz = eq.getCenterFreq(b.toShort()) / 1000f
                val targetDb = settings.evaluateResponseAtHz(centerHz)
                val mb = (targetDb * 100f).toInt().coerceIn(range[0].toInt(), range[1].toInt()).toShort()
                eq.setBandLevel(b.toShort(), mb)
            }
        }
        true
    } catch (_: Exception) {
        false
    }

    private fun publishStatus() {
        val settings = EqRepository.settings.value
        if (!settings.isMasterEnabled) {
            EqRepository.updateDspStatus(DspEngineStatus.Listening)
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val count = (if (globalDynamics != null) 1 else 0) + activeDynamics.size
            val hasCtrl = globalDynamics?.let { runCatching { it.hasControl() }.getOrDefault(false) } ?: false
            if (count > 0) {
                EqRepository.updateDspStatus(DspEngineStatus.Active("DynamicsProcessing", count, hasCtrl))
            } else {
                EqRepository.updateDspStatus(DspEngineStatus.Fallback("No DSP session available on this device"))
            }
        } else {
            val count = (if (globalLegacyEq != null) 1 else 0) + activeLegacy.size
            EqRepository.updateDspStatus(
                if (count > 0) DspEngineStatus.Active("Legacy Equalizer", count, true)
                else DspEngineStatus.Fallback("Equalizer unavailable")
            )
        }
    }

    private fun createChannel() {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        val ch = NotificationChannel(CHANNEL_ID, "Neckband EQ Engine", NotificationManager.IMPORTANCE_LOW).apply {
            description = "Keeps the 10-band Neckband EQ active in the background"
            setShowBadge(false)
        }
        nm.createNotificationChannel(ch)
    }

    private fun updateNotification(settings: EqSettings) {
        getSystemService(NotificationManager::class.java)?.notify(NOTIF_ID, buildNotification(settings))
    }

    private fun buildNotification(settings: EqSettings): Notification {
        val openPi = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val togglePi = PendingIntent.getService(
            this, 1, Intent(this, EqService::class.java).apply { action = ACTION_TOGGLE_MASTER },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopPi = PendingIntent.getService(
            this, 2, Intent(this, EqService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val status = when {
            !settings.isMasterEnabled -> "Bypassed"
            settings.dolbyModeEnabled -> "Active · Dolby ON (−2.5 dB)"
            else -> "Active · Dolby OFF (−1.0 dB)"
        }
        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_silent_mode_off)
            .setContentTitle("Aviz Buds · Neckband EQ")
            .setContentText(status)
            .setContentIntent(openPi)
            .setOngoing(true)
            .addAction(Notification.Action.Builder(null, if (settings.isMasterEnabled) "Bypass" else "Enable", togglePi).build())
            .addAction(Notification.Action.Builder(null, "Stop", stopPi).build())
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "aviz_neckband_eq_channel"
        private const val NOTIF_ID = 4201
        private const val GLOBAL_SESSION_ID = 0
        private const val CHANNEL_COUNT = 2
        private const val DSP_PRIORITY = Int.MAX_VALUE
        private const val WATCHDOG_INTERVAL_MS = 1500L

        const val ACTION_STOP = "com.avizbuds.eq.STOP"
        const val ACTION_TOGGLE_MASTER = "com.avizbuds.eq.TOGGLE_MASTER"
        const val ACTION_ATTACH_SESSION = "com.avizbuds.eq.ATTACH_SESSION"
        const val ACTION_DETACH_SESSION = "com.avizbuds.eq.DETACH_SESSION"

        fun start(context: Context) {
            val intent = Intent(context, EqService::class.java)
            context.startForegroundService(intent)
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, EqService::class.java))
        }
    }
}
