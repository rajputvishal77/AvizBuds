package com.avizbuds

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln

data class EqBandSpec(
    val index: Int,
    val label: String,
    val centerHz: Float,
    val cutoffHz: Float
)

object EqConstants {
    const val MIN_GAIN_DB = -12f
    const val MAX_GAIN_DB = 12f
    const val MIN_PREAMP_DB = -12f
    const val MAX_PREAMP_DB = 12f

    // Dolby Atmos Mode ON (default): -2.5 dB headroom prevents clipping under Dolby boost
    const val DOLBY_ON_PREAMP_DB = -2.5f
    // Dolby Atmos Mode OFF: -1.0 dB for fuller output without Dolby's boost
    const val DOLBY_OFF_PREAMP_DB = -1.0f
    const val LIMITER_THRESHOLD_DB = -1.0f

    // Optional Bass Boost low-shelf (applied in DynamicsProcessing Pre-EQ)
    const val BASS_BOOST_62HZ_DB = 4.0f
    const val BASS_BOOST_125HZ_DB = 2.0f

    val EQ_BANDS: List<EqBandSpec> = listOf(
        EqBandSpec(0, "31 Hz", 31f, 44f),
        EqBandSpec(1, "62 Hz", 62f, 88f),
        EqBandSpec(2, "125 Hz", 125f, 177f),
        EqBandSpec(3, "250 Hz", 250f, 354f),
        EqBandSpec(4, "500 Hz", 500f, 707f),
        EqBandSpec(5, "1 kHz", 1000f, 1414f),
        EqBandSpec(6, "2 kHz", 2000f, 2828f),
        EqBandSpec(7, "4 kHz", 4000f, 5657f),
        EqBandSpec(8, "8 kHz", 8000f, 11314f),
        EqBandSpec(9, "16 kHz", 16000f, 20000f)
    )

    // Calibrated for modded OnePlus Bullets Wireless Z2 amp + boAt BassHeads 122 ANC drivers
    val DOLBY_ON_BAND_GAINS: List<Float> = listOf(
        1.5f, -1.5f, -2.5f, -1.0f, 0.0f, 1.0f, 2.5f, 3.0f, 1.0f, 0.0f
    )
    val DOLBY_OFF_BAND_GAINS: List<Float> = listOf(
        3.0f, 0.5f, -2.0f, -1.0f, 0.0f, 1.0f, 2.5f, 3.0f, 1.5f, 0.5f
    )
    val FLAT_BAND_GAINS: List<Float> = List(EQ_BANDS.size) { 0.0f }

    val BASS_BOOST_PRE_EQ_CUTOFFS_HZ: FloatArray = floatArrayOf(80f, 160f, 20000f)

    fun presetGainsForDolbyMode(dolbyModeEnabled: Boolean): List<Float> =
        if (dolbyModeEnabled) DOLBY_ON_BAND_GAINS else DOLBY_OFF_BAND_GAINS

    fun presetPreAmpForDolbyMode(dolbyModeEnabled: Boolean): Float =
        if (dolbyModeEnabled) DOLBY_ON_PREAMP_DB else DOLBY_OFF_PREAMP_DB
}

data class EqSettings(
    val isMasterEnabled: Boolean = true,
    val dolbyModeEnabled: Boolean = true,
    val z2BoatPresetEnabled: Boolean = true,
    val bandGains: List<Float> = EqConstants.DOLBY_ON_BAND_GAINS,
    val preAmpGainDb: Float = EqConstants.DOLBY_ON_PREAMP_DB,
    val bassBoostEnabled: Boolean = false
) {
    fun matchesZ2BoatCalibration(): Boolean {
        val targetPreAmp = EqConstants.presetPreAmpForDolbyMode(dolbyModeEnabled)
        val targetBands = EqConstants.presetGainsForDolbyMode(dolbyModeEnabled)
        if (abs(preAmpGainDb - targetPreAmp) > 0.05f) return false
        if (bandGains.size != targetBands.size) return false
        return bandGains.indices.all { idx -> abs(bandGains[idx] - targetBands[idx]) <= 0.05f }
    }

    fun computeBassBoostPreEqGains(): FloatArray =
        if (bassBoostEnabled) floatArrayOf(EqConstants.BASS_BOOST_62HZ_DB, EqConstants.BASS_BOOST_125HZ_DB, 0.0f)
        else floatArrayOf(0.0f, 0.0f, 0.0f)

    fun evaluateResponseAtHz(freqHz: Float): Float {
        if (!isMasterEnabled) return 0f
        val logF = ln(freqHz.coerceAtLeast(20f))
        var totalDb = preAmpGainDb * 0.25f

        if (bassBoostEnabled) {
            val bassDist = (logF - ln(62f)) / 0.65f
            totalDb += EqConstants.BASS_BOOST_62HZ_DB * exp(-bassDist * bassDist)
        }
        EqConstants.EQ_BANDS.forEachIndexed { index, band ->
            val gain = bandGains.getOrElse(index) { 0f }
            if (gain != 0f) {
                val dist = (logF - ln(band.centerHz)) / 0.44f
                totalDb += gain * exp(-dist * dist)
            }
        }
        return totalDb.coerceIn(-15f, 15f)
    }
}

sealed interface DspEngineStatus {
    data object Inactive : DspEngineStatus
    data object Listening : DspEngineStatus
    data class Active(val engineName: String, val sessionCount: Int, val hasControl: Boolean) : DspEngineStatus
    data class Fallback(val reason: String) : DspEngineStatus
}

fun formatDb(db: Float): String {
    val rounded = kotlin.math.round(db * 10f) / 10f
    return when {
        rounded > 0.04f -> String.format("+%.1f dB", rounded)
        rounded < -0.04f -> String.format("−%.1f dB", abs(rounded))
        else -> "0.0 dB"
    }
}
