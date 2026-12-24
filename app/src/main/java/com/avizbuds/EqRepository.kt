package com.avizbuds

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Lightweight SharedPreferences-backed repository for the integrated Neckband EQ engine.
 * Keeps zero extra database/DataStore dependencies while staying reactive via StateFlow.
 */
object EqRepository {
    private const val FILE = "aviz_neckband_eq_prefs"
    private const val KEY_MASTER = "eq_master"
    private const val KEY_DOLBY = "eq_dolby_mode"
    private const val KEY_PRESET = "eq_z2_preset"
    private const val KEY_PREAMP = "eq_preamp_db"
    private const val KEY_BASS = "eq_bass_boost"
    private const val KEY_BAND_PREFIX = "eq_band_"

    @Volatile private var appContext: Context? = null
    @Volatile private var initialized = false

    private val _settings = MutableStateFlow(EqSettings())
    val settings: StateFlow<EqSettings> = _settings.asStateFlow()

    private val _isServiceRunning = MutableStateFlow(false)
    val isServiceRunning: StateFlow<Boolean> = _isServiceRunning.asStateFlow()

    private val _dspStatus = MutableStateFlow<DspEngineStatus>(DspEngineStatus.Inactive)
    val dspStatus: StateFlow<DspEngineStatus> = _dspStatus.asStateFlow()

    fun init(context: Context) {
        val ctx = context.applicationContext
        appContext = ctx
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            initialized = true
            val sp = ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            val dolby = sp.getBoolean(KEY_DOLBY, true)
            val defaultBands = EqConstants.presetGainsForDolbyMode(dolby)
            val defaultPre = EqConstants.presetPreAmpForDolbyMode(dolby)
            val bands = EqConstants.EQ_BANDS.mapIndexed { idx, _ ->
                sp.getFloat("$KEY_BAND_PREFIX$idx", defaultBands[idx])
                    .coerceIn(EqConstants.MIN_GAIN_DB, EqConstants.MAX_GAIN_DB)
            }
            val pre = sp.getFloat(KEY_PREAMP, defaultPre)
                .coerceIn(EqConstants.MIN_PREAMP_DB, EqConstants.MAX_PREAMP_DB)
            _settings.value = EqSettings(
                isMasterEnabled = sp.getBoolean(KEY_MASTER, true),
                dolbyModeEnabled = dolby,
                z2BoatPresetEnabled = sp.getBoolean(KEY_PRESET, true),
                bandGains = bands,
                preAmpGainDb = pre,
                bassBoostEnabled = sp.getBoolean(KEY_BASS, false)
            )
        }
    }

    fun setMasterEnabled(enabled: Boolean) = update { it.copy(isMasterEnabled = enabled) }

    fun setDolbyMode(enabled: Boolean) = update { cur ->
        cur.copy(
            dolbyModeEnabled = enabled,
            z2BoatPresetEnabled = true,
            preAmpGainDb = EqConstants.presetPreAmpForDolbyMode(enabled),
            bandGains = EqConstants.presetGainsForDolbyMode(enabled)
        )
    }

    fun applyZ2Preset() = update { cur ->
        cur.copy(
            z2BoatPresetEnabled = true,
            preAmpGainDb = EqConstants.presetPreAmpForDolbyMode(cur.dolbyModeEnabled),
            bandGains = EqConstants.presetGainsForDolbyMode(cur.dolbyModeEnabled)
        )
    }

    fun resetFlat() = update { cur ->
        cur.copy(
            z2BoatPresetEnabled = false,
            preAmpGainDb = 0.0f,
            bandGains = EqConstants.FLAT_BAND_GAINS
        )
    }

    fun setBandGain(index: Int, gainDb: Float) {
        val clamped = gainDb.coerceIn(EqConstants.MIN_GAIN_DB, EqConstants.MAX_GAIN_DB)
        update { cur ->
            val nextBands = cur.bandGains.toMutableList()
            if (index in nextBands.indices) nextBands[index] = clamped
            val next = cur.copy(bandGains = nextBands)
            next.copy(z2BoatPresetEnabled = next.matchesZ2BoatCalibration())
        }
    }

    fun setPreAmpGain(gainDb: Float) {
        val clamped = gainDb.coerceIn(EqConstants.MIN_PREAMP_DB, EqConstants.MAX_PREAMP_DB)
        update { cur ->
            val next = cur.copy(preAmpGainDb = clamped)
            next.copy(z2BoatPresetEnabled = next.matchesZ2BoatCalibration())
        }
    }

    fun setBassBoostEnabled(enabled: Boolean) = update { it.copy(bassBoostEnabled = enabled) }

    fun updateServiceRunning(running: Boolean) {
        _isServiceRunning.value = running
    }

    fun updateDspStatus(status: DspEngineStatus) {
        _dspStatus.value = status
    }

    private fun update(transform: (EqSettings) -> EqSettings) {
        _settings.update(transform)
        val snap = _settings.value
        val ctx = appContext ?: return
        val edit = ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit()
        edit.putBoolean(KEY_MASTER, snap.isMasterEnabled)
            .putBoolean(KEY_DOLBY, snap.dolbyModeEnabled)
            .putBoolean(KEY_PRESET, snap.z2BoatPresetEnabled)
            .putFloat(KEY_PREAMP, snap.preAmpGainDb)
            .putBoolean(KEY_BASS, snap.bassBoostEnabled)
        snap.bandGains.forEachIndexed { idx, v -> edit.putFloat("$KEY_BAND_PREFIX$idx", v) }
        edit.apply()
    }
}
