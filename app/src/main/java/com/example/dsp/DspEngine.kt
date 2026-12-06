package com.example.dsp

import android.media.audiofx.DynamicsProcessing
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.os.Build
import android.util.Log
import com.example.model.EqPreset
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.pow

class DspEngine {

    companion object {
        private const val TAG = "SonicRadarDSP"

        val BAND_FREQUENCIES_HZ = listOf(32, 64, 125, 250, 500, 1000, 2000, 4000, 8000, 16000)
        val BAND_LABELS = listOf("32", "64", "125", "250", "500", "1k", "2k", "4k", "8k", "16k")

        // Upper cutoff frequencies in Hz for Android DynamicsProcessing 10-band PostEQ
        private val BAND_CUTOFF_FREQUENCIES = floatArrayOf(
            45f, 90f, 180f, 355f, 710f, 1400f, 2800f, 5600f, 11200f, 20000f
        )

        val BUILT_IN_PRESETS = listOf(
            EqPreset("Flat", 0f, listOf(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f), isBuiltIn = true),
            EqPreset("Acoustic", 0.5f, listOf(2.5f, 2.0f, 1.5f, 0.5f, 1.0f, 1.5f, 2.0f, 2.5f, 2.0f, 1.5f), isBuiltIn = true),
            EqPreset("Blues/Rock", 0f, listOf(3.5f, 3.0f, 1.5f, -1.0f, -1.5f, 0.5f, 2.5f, 3.5f, 4.0f, 3.0f), isBuiltIn = true),
            EqPreset("Bass Boost", -1.5f, listOf(6.5f, 5.5f, 4.0f, 2.0f, 0.0f, 0.0f, 0.5f, 1.0f, 1.0f, 0.5f), isBuiltIn = true),
            EqPreset("Vocal Clarity", 0.5f, listOf(-3.0f, -2.5f, -1.0f, 1.0f, 3.0f, 4.5f, 5.0f, 3.5f, 1.5f, 0.5f), isBuiltIn = true)
        )
    }

    private var currentSessionId: Int = 0
    private var dynamicsProcessing: DynamicsProcessing? = null
    private var legacyEqualizer: Equalizer? = null
    private var legacyLoudness: LoudnessEnhancer? = null

    private var eqEnabled: Boolean = true
    private var limiterEnabled: Boolean = true
    private var preampDb: Float = 0f
    private var bandsDb: List<Float> = List(10) { 0f }

    private val _isAttached = MutableStateFlow(false)
    val isAttached: StateFlow<Boolean> = _isAttached.asStateFlow()

    private val _usingDynamicsProcessing = MutableStateFlow(Build.VERSION.SDK_INT >= Build.VERSION_CODES.P)
    val usingDynamicsProcessing: StateFlow<Boolean> = _usingDynamicsProcessing.asStateFlow()

    @Synchronized
    fun attachToSession(audioSessionId: Int) {
        if (audioSessionId <= 0) return
        if (audioSessionId == currentSessionId && (dynamicsProcessing != null || legacyEqualizer != null)) {
            applyCurrentSettings()
            return
        }
        release()
        currentSessionId = audioSessionId

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            try {
                val config = DynamicsProcessing.Config.Builder(
                    DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
                    2,
                    false, 0,
                    false, 0,
                    true, 10,
                    true
                )
                    .setPreferredFrameDuration(10.0f)
                    .build()

                val dp = DynamicsProcessing(0, audioSessionId, config)
                for (i in 0 until 10) {
                    val band = DynamicsProcessing.EqBand(true, BAND_CUTOFF_FREQUENCIES[i], 0f)
                    dp.setPostEqBandAllChannelsTo(i, band)
                }
                val limiter = DynamicsProcessing.Limiter(
                    true,
                    limiterEnabled,
                    0,
                    2.0f,
                    60.0f,
                    8.0f,
                    -1.5f,
                    0.0f
                )
                dp.setLimiterAllChannelsTo(limiter)
                dp.enabled = true
                dynamicsProcessing = dp
                _usingDynamicsProcessing.value = true
                _isAttached.value = true
                applyCurrentSettings()
                return
            } catch (t: Throwable) {
                Log.w(TAG, "DynamicsProcessing unavailable, falling back to legacy Equalizer", t)
            }
        }

        // Fallback for API 26-27 or devices without DynamicsProcessing HAL
        try {
            val eq = Equalizer(0, audioSessionId).apply { enabled = eqEnabled }
            legacyEqualizer = eq
            legacyLoudness = runCatching {
                LoudnessEnhancer(audioSessionId).apply { enabled = eqEnabled }
            }.getOrNull()
            _usingDynamicsProcessing.value = false
            _isAttached.value = true
            applyCurrentSettings()
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to attach legacy DSP effects", t)
            _isAttached.value = false
        }
    }

    @Synchronized
    fun updateSettings(
        eqEnabled: Boolean,
        limiterEnabled: Boolean,
        preampDb: Float,
        bandsDb: List<Float>
    ) {
        this.eqEnabled = eqEnabled
        this.limiterEnabled = limiterEnabled
        this.preampDb = preampDb.coerceIn(-12f, 12f)
        this.bandsDb = List(10) { idx ->
            bandsDb.getOrElse(idx) { 0f }.coerceIn(-12f, 12f)
        }
        applyCurrentSettings()
    }

    @Synchronized
    private fun applyCurrentSettings() {
        val dp = dynamicsProcessing
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && dp != null) {
            try {
                dp.enabled = eqEnabled || limiterEnabled
                dp.setInputGainAllChannelsTo(if (eqEnabled) preampDb else 0f)
                for (i in 0 until 10) {
                    val gain = if (eqEnabled) bandsDb[i] else 0f
                    dp.setPostEqBandAllChannelsTo(
                        i,
                        DynamicsProcessing.EqBand(eqEnabled, BAND_CUTOFF_FREQUENCIES[i], gain)
                    )
                }
                dp.setLimiterAllChannelsTo(
                    DynamicsProcessing.Limiter(
                        true,
                        limiterEnabled,
                        0,
                        2.0f,
                        60.0f,
                        8.0f,
                        -1.5f,
                        0.0f
                    )
                )
            } catch (t: Throwable) {
                Log.w(TAG, "Failed updating DynamicsProcessing", t)
            }
            return
        }

        val eq = legacyEqualizer ?: return
        try {
            eq.enabled = eqEnabled
            val numBands = eq.numberOfBands.toInt()
            val minMb = eq.bandLevelRange[0].toFloat()
            val maxMb = eq.bandLevelRange[1].toFloat()
            for (bandIdx in 0 until numBands) {
                val centerHz = eq.getCenterFreq(bandIdx.toShort()) / 1000f
                val interpolatedDb = sampleResponseAtFrequency(centerHz, bandsDb, 0f)
                val targetMb = (interpolatedDb * 100f).coerceIn(minMb, maxMb).toInt().toShort()
                eq.setBandLevel(bandIdx.toShort(), targetMb)
            }
            legacyLoudness?.let { enhancer ->
                enhancer.enabled = eqEnabled && preampDb > 0f
                enhancer.setTargetGain((preampDb.coerceAtLeast(0f) * 100f).toInt())
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Failed updating legacy Equalizer", t)
        }
    }

    @Synchronized
    fun release() {
        runCatching { dynamicsProcessing?.release() }
        runCatching { legacyEqualizer?.release() }
        runCatching { legacyLoudness?.release() }
        dynamicsProcessing = null
        legacyEqualizer = null
        legacyLoudness = null
        currentSessionId = 0
        _isAttached.value = false
    }

    /**
     * Evaluates smooth summed bell-filter frequency response in dB at any frequency (20Hz..20kHz)
     * for real-time Compose Canvas plotting.
     */
    fun sampleResponseAtFrequency(
        freqHz: Float,
        bands: List<Float>,
        preamp: Float
    ): Float {
        val logF = ln(freqHz.coerceIn(16f, 22000f))
        var sumDb = preamp
        for (i in BAND_FREQUENCIES_HZ.indices) {
            val centerLog = ln(BAND_FREQUENCIES_HZ[i].toFloat())
            val distOctaves = abs(logF - centerLog) / ln(2f)
            // Gaussian bell approximation matching 1-octave Q (~1.41)
            val weight = exp(-(distOctaves * distOctaves) / 0.65f)
            sumDb += (bands.getOrElse(i) { 0f }) * weight
        }
        return sumDb.coerceIn(-16f, 16f)
    }

    fun computeResponseCurve(
        bands: List<Float>,
        preamp: Float,
        points: Int = 96
    ): List<Pair<Float, Float>> {
        val minLog = ln(20f)
        val maxLog = ln(20000f)
        return List(points) { i ->
            val t = i.toFloat() / (points - 1).coerceAtLeast(1)
            val freq = exp(minLog + (maxLog - minLog) * t)
            val db = sampleResponseAtFrequency(freq, bands, preamp)
            t to db
        }
    }
}
