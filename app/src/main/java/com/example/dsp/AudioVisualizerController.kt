package com.example.dsp

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.audiofx.Visualizer
import android.util.Log
import androidx.core.content.ContextCompat
import com.example.model.VisualizerFrame
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.pow

class AudioVisualizerController(private val context: Context) {

    companion object {
        private const val TAG = "SonicRadarVisualizer"
        private const val FFT_BARS = 48
        private const val WAVE_POINTS = 64
    }

    private var visualizer: Visualizer? = null
    private var currentSessionId: Int = 0

    private var userEnabled: Boolean = true
    private var appInForeground: Boolean = true
    private var audioPlaying: Boolean = false

    private val smoothedBins = FloatArray(FFT_BARS)

    private val _frame = MutableStateFlow(VisualizerFrame())
    val frame: StateFlow<VisualizerFrame> = _frame.asStateFlow()

    @Synchronized
    fun attachToSession(audioSessionId: Int) {
        if (audioSessionId <= 0) return
        if (audioSessionId == currentSessionId && visualizer != null) {
            refreshActivationState()
            return
        }
        release()
        currentSessionId = audioSessionId
        createVisualizerIfPermitted()
        refreshActivationState()
    }

    @Synchronized
    fun setUserEnabled(enabled: Boolean) {
        userEnabled = enabled
        refreshActivationState()
    }

    @Synchronized
    fun setAppForeground(inForeground: Boolean) {
        appInForeground = inForeground
        refreshActivationState()
    }

    @Synchronized
    fun setAudioPlaying(isPlaying: Boolean) {
        audioPlaying = isPlaying
        refreshActivationState()
    }

    fun hasRecordAudioPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
    }

    @Synchronized
    fun onPermissionGranted() {
        if (visualizer == null && currentSessionId > 0) {
            createVisualizerIfPermitted()
        }
        refreshActivationState()
    }

    private fun createVisualizerIfPermitted() {
        if (!hasRecordAudioPermission() || currentSessionId <= 0) return
        try {
            val captureSizeRange = Visualizer.getCaptureSizeRange()
            val targetSize = captureSizeRange[1].coerceIn(256, 1024)
            val vis = Visualizer(currentSessionId).apply {
                enabled = false
                captureSize = targetSize
                scalingMode = Visualizer.SCALING_MODE_NORMALIZED
                setDataCaptureListener(
                    object : Visualizer.OnDataCaptureListener {
                        override fun onWaveFormDataCapture(
                            visualizer: Visualizer?,
                            waveform: ByteArray?,
                            samplingRate: Int
                        ) {
                            if (waveform == null || waveform.isEmpty()) return
                            updateWaveform(waveform)
                        }

                        override fun onFftDataCapture(
                            visualizer: Visualizer?,
                            fft: ByteArray?,
                            samplingRate: Int
                        ) {
                            if (fft == null || fft.size < 4) return
                            updateFft(fft)
                        }
                    },
                    Visualizer.getMaxCaptureRate() / 2,
                    true,
                    true
                )
            }
            visualizer = vis
        } catch (t: Throwable) {
            Log.w(TAG, "Unable to initialize Visualizer for session $currentSessionId", t)
            visualizer = null
        }
    }

    @Synchronized
    private fun refreshActivationState() {
        val shouldEnable = userEnabled && appInForeground && audioPlaying && hasRecordAudioPermission()
        if (shouldEnable && visualizer == null && currentSessionId > 0) {
            createVisualizerIfPermitted()
        }
        val vis = visualizer
        if (vis != null) {
            try {
                if (vis.enabled != shouldEnable) {
                    vis.enabled = shouldEnable
                }
            } catch (t: Throwable) {
                Log.w(TAG, "Error toggling visualizer.enabled=$shouldEnable", t)
            }
        }
        if (!shouldEnable) {
            smoothedBins.fill(0f)
            _frame.value = VisualizerFrame(isCapturing = false)
        } else {
            _frame.value = _frame.value.copy(isCapturing = true)
        }
    }

    private fun updateWaveform(waveform: ByteArray) {
        val step = (waveform.size.toFloat() / WAVE_POINTS).coerceAtLeast(1f)
        var peak = 0f
        val points = List(WAVE_POINTS) { i ->
            val idx = (i * step).toInt().coerceIn(0, waveform.lastIndex)
            val sample = ((waveform[idx].toInt() and 0xFF) - 128) / 128f
            val absVal = kotlin.math.abs(sample)
            if (absVal > peak) peak = absVal
            sample
        }
        _frame.value = _frame.value.copy(
            waveform = points,
            peakLevel = peak,
            isCapturing = true
        )
    }

    private fun updateFft(fft: ByteArray) {
        val numComplexBins = fft.size / 2
        if (numComplexBins < 4) return

        val magnitudes = FloatArray(numComplexBins)
        // DC bin
        magnitudes[0] = kotlin.math.abs(fft[0].toFloat())
        for (k in 1 until numComplexBins) {
            val real = fft[2 * k].toFloat()
            val imag = fft[2 * k + 1].toFloat()
            magnitudes[k] = hypot(real, imag)
        }

        // Map bins logarithmically into 48 display bars
        val bars = List(FFT_BARS) { barIdx ->
            val t0 = barIdx.toFloat() / FFT_BARS
            val t1 = (barIdx + 1).toFloat() / FFT_BARS
            val idxStart = (1f * (numComplexBins - 1).toFloat().pow(t0)).toInt().coerceIn(1, numComplexBins - 1)
            val idxEnd = (1f * (numComplexBins - 1).toFloat().pow(t1)).toInt().coerceIn(idxStart, numComplexBins - 1)
            var maxMag = 0f
            for (k in idxStart..idxEnd) {
                if (magnitudes[k] > maxMag) maxMag = magnitudes[k]
            }
            val dbNorm = (ln(1f + maxMag * 0.65f) / ln(1f + 90f)).coerceIn(0f, 1f)
            val prev = smoothedBins[barIdx]
            val smoothed = if (dbNorm > prev) prev * 0.35f + dbNorm * 0.65f else prev * 0.72f + dbNorm * 0.28f
            smoothedBins[barIdx] = smoothed
            smoothed
        }

        _frame.value = _frame.value.copy(
            fftBins = bars,
            isCapturing = true
        )
    }

    @Synchronized
    fun release() {
        try {
            visualizer?.enabled = false
            visualizer?.release()
        } catch (_: Throwable) {
        }
        visualizer = null
        currentSessionId = 0
        smoothedBins.fill(0f)
        _frame.value = VisualizerFrame(isCapturing = false)
    }
}
