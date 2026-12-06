package com.example.dsp

import android.media.audiofx.DynamicsProcessing
import android.os.Build
import android.util.Log
import com.example.model.EqPreset
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln

class DspEngine {

    companion object {
        private const val TAG = "EmpDSP"

        val BAND_FREQUENCIES_HZ = listOf(32, 64, 125, 250, 500, 1000, 2000, 4000, 8000, 16000)
        val BAND_LABELS = listOf("32", "64", "125", "250", "500", "1k", "2k", "4k", "8k", "16k")

        val BUILT_IN_PRESETS = listOf(
            EqPreset("Flat", 0f, listOf(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f), isBuiltIn = true),
            EqPreset("Acoustic", 0.5f, listOf(2.5f, 2.0f, 1.5f, 0.5f, 1.0f, 1.5f, 2.0f, 2.5f, 2.0f, 1.5f), isBuiltIn = true),
            EqPreset("Blues/Rock", 0f, listOf(3.5f, 3.0f, 1.5f, -1.0f, -1.5f, 0.5f, 2.5f, 3.5f, 4.0f, 3.0f), isBuiltIn = true),
            EqPreset("Bass Boost", -1.5f, listOf(6.5f, 5.5f, 4.0f, 2.0f, 0.0f, 0.0f, 0.5f, 1.0f, 1.0f, 0.5f), isBuiltIn = true),
            EqPreset("Vocal Clarity", 0.5f, listOf(-3.0f, -2.5f, -1.0f, 1.0f, 3.0f, 4.5f, 5.0f, 3.5f, 1.5f, 0.5f), isBuiltIn = true)
        )
    }

    val pcmEqualizerProcessor = TenBandBiquadProcessor()

    private var currentSessionId: Int = 0
    private var dynamicsProcessing: DynamicsProcessing? = null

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
        if (audioSessionId == currentSessionId && dynamicsProcessing != null) {
            applyCurrentSettings()
            return
        }
        release()
        currentSessionId = audioSessionId
        _isAttached.value = true

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            try {
                // Attach DynamicsProcessing Soft Limiter on sessionId for Dolby Atmos downstream safety
                // while TenBandBiquadProcessor executes sample-accurate 10-band EQ in PCM AudioSink.
                val limiterConfig = DynamicsProcessing.Limiter(
                    true,
                    limiterEnabled,
                    0,
                    2.0f,
                    60.0f,
                    8.0f,
                    -1.2f,
                    0.0f
                )
                val config = DynamicsProcessing.Config.Builder(
                    DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
                    2,
                    false, 0,
                    false, 0,
                    false, 0,
                    true
                )
                    .setLimiterAllChannelsTo(limiterConfig)
                    .setPreferredFrameDuration(10.0f)
                    .build()

                val dp = DynamicsProcessing(0, audioSessionId, config)
                dp.enabled = limiterEnabled
                dynamicsProcessing = dp
                _usingDynamicsProcessing.value = true
                applyCurrentSettings()
            } catch (t: Throwable) {
                Log.w(TAG, "DynamicsProcessing limiter unavailable, PCM soft limiter remains active", t)
            }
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
        pcmEqualizerProcessor.updateParameters(
            eqEnabled = this.eqEnabled,
            limiterEnabled = this.limiterEnabled,
            preampDb = this.preampDb,
            bandsDb = this.bandsDb
        )
        applyCurrentSettings()
    }

    @Synchronized
    private fun applyCurrentSettings() {
        val dp = dynamicsProcessing ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            try {
                dp.enabled = limiterEnabled
                dp.setLimiterAllChannelsTo(
                    DynamicsProcessing.Limiter(
                        true,
                        limiterEnabled,
                        0,
                        2.0f,
                        60.0f,
                        8.0f,
                        -1.2f,
                        0.0f
                    )
                )
            } catch (t: Throwable) {
                Log.w(TAG, "Failed updating DynamicsProcessing limiter", t)
            }
        }
    }

    @Synchronized
    fun release() {
        runCatching { dynamicsProcessing?.release() }
        dynamicsProcessing = null
        currentSessionId = 0
        _isAttached.value = false
    }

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
