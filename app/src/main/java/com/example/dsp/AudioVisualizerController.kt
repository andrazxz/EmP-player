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
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sin

class AudioVisualizerController(private val context: Context) {

    companion object {
        private const val TAG = "EmpVisualizer"
        private const val FFT_BARS = 48
        private const val WAVE_POINTS = 64
        private const val MIN_UPDATE_INTERVAL_MS = 28L
    }

    private var visualizer: Visualizer? = null
    private var currentSessionId: Int = 0

    @Volatile
    private var userEnabled: Boolean = true

    @Volatile
    private var appInForeground: Boolean = true

    @Volatile
    private var audioPlaying: Boolean = false

    @Volatile
    private var lastPcmUpdateMs: Long = 0L

    @Volatile
    private var lastHardwareFftMs: Long = 0L

    private val smoothedBins = FloatArray(FFT_BARS)

    // Pre-allocated 256-point FFT buffers for zero-GC real-time PCM analysis
    private val fftN = 256
    private val fftRe = FloatArray(fftN)
    private val fftIm = FloatArray(fftN)
    private val hannWin = FloatArray(fftN) { i ->
        (0.5f * (1f - cos(2.0 * PI * i / (fftN - 1)))).toFloat()
    }

    private val _frame = MutableStateFlow(VisualizerFrame())
    val frame: StateFlow<VisualizerFrame> = _frame.asStateFlow()

    fun shouldCapturePcmTap(): Boolean {
        return userEnabled && appInForeground && audioPlaying
    }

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
                            val now = System.currentTimeMillis()
                            if (now - lastPcmUpdateMs > 120L && hasNonZeroBytes(waveform)) {
                                updateWaveformFromBytes(waveform)
                            }
                        }

                        override fun onFftDataCapture(
                            visualizer: Visualizer?,
                            fft: ByteArray?,
                            samplingRate: Int
                        ) {
                            if (fft == null || fft.size < 4) return
                            if (hasNonZeroBytes(fft)) {
                                lastHardwareFftMs = System.currentTimeMillis()
                                updateFftFromBytes(fft)
                            }
                        }
                    },
                    Visualizer.getMaxCaptureRate() / 2,
                    true,
                    true
                )
            }
            visualizer = vis
        } catch (t: Throwable) {
            Log.w(TAG, "Hardware Visualizer unavailable, using real-time PCM FFT tap", t)
            visualizer = null
        }
    }

    private fun hasNonZeroBytes(data: ByteArray): Boolean {
        for (i in 0 until minOf(data.size, 32)) {
            if (data[i].toInt() != 0 && data[i].toInt() != -128) return true
        }
        return false
    }

    /**
     * Called directly from SonicDspAudioProcessor and StemSyncPlayer when Visualizer is ON.
     * Guarantees responsive, beat-synced spectrum & waveform even when OEM HAL blocks Visualizer().
     */
    fun submitPcmFrame(samples: FloatArray) {
        if (!shouldCapturePcmTap() || samples.size < fftN) return
        val now = System.currentTimeMillis()
        if (now - lastPcmUpdateMs < MIN_UPDATE_INTERVAL_MS) return
        lastPcmUpdateMs = now

        // Extract waveform points
        var peak = 0f
        val step = samples.size.toFloat() / WAVE_POINTS
        val wavePoints = List(WAVE_POINTS) { i ->
            val v = samples[(i * step).toInt().coerceIn(0, samples.lastIndex)]
            val av = abs(v)
            if (av > peak) peak = av
            v.coerceIn(-1f, 1f)
        }

        // Compute 256-point Radix-2 FFT on the latest 256 samples
        val start = samples.size - fftN
        for (i in 0 until fftN) {
            fftRe[i] = samples[start + i] * hannWin[i]
            fftIm[i] = 0f
        }
        radix2Fft(fftRe, fftIm)

        val halfBins = fftN / 2
        val bars = List(FFT_BARS) { barIdx ->
            val t0 = barIdx.toFloat() / FFT_BARS
            val t1 = (barIdx + 1).toFloat() / FFT_BARS
            val idxStart = (1f * (halfBins - 1).toFloat().pow(t0)).toInt().coerceIn(1, halfBins - 1)
            val idxEnd = (1f * (halfBins - 1).toFloat().pow(t1)).toInt().coerceIn(idxStart, halfBins - 1)
            var maxMag = 0f
            for (k in idxStart..idxEnd) {
                val mag = hypot(fftRe[k], fftIm[k])
                if (mag > maxMag) maxMag = mag
            }
            // Scale smoothly to 0..1
            val norm = (ln(1f + maxMag * 2.4f) / ln(1f + 38f)).coerceIn(0f, 1f)
            val prev = smoothedBins[barIdx]
            val smooth = if (norm > prev) prev * 0.25f + norm * 0.75f else prev * 0.72f + norm * 0.28f
            smoothedBins[barIdx] = smooth
            smooth
        }

        _frame.value = VisualizerFrame(
            fftBins = bars,
            waveform = wavePoints,
            peakLevel = peak,
            isCapturing = true
        )
    }

    @Synchronized
    private fun refreshActivationState() {
        val hwAllowed = userEnabled && appInForeground && audioPlaying && hasRecordAudioPermission()
        if (hwAllowed && visualizer == null && currentSessionId > 0) {
            createVisualizerIfPermitted()
        }
        val vis = visualizer
        if (vis != null) {
            try {
                if (vis.enabled != hwAllowed) {
                    vis.enabled = hwAllowed
                }
            } catch (t: Throwable) {
                Log.w(TAG, "Error toggling visualizer.enabled=$hwAllowed", t)
            }
        }
        if (!shouldCapturePcmTap()) {
            smoothedBins.fill(0f)
            _frame.value = VisualizerFrame(isCapturing = false)
        } else {
            _frame.value = _frame.value.copy(isCapturing = true)
        }
    }

    private fun updateWaveformFromBytes(waveform: ByteArray) {
        val step = (waveform.size.toFloat() / WAVE_POINTS).coerceAtLeast(1f)
        var peak = 0f
        val points = List(WAVE_POINTS) { i ->
            val idx = (i * step).toInt().coerceIn(0, waveform.lastIndex)
            val sample = ((waveform[idx].toInt() and 0xFF) - 128) / 128f
            val absVal = abs(sample)
            if (absVal > peak) peak = absVal
            sample
        }
        _frame.value = _frame.value.copy(waveform = points, peakLevel = peak, isCapturing = true)
    }

    private fun updateFftFromBytes(fft: ByteArray) {
        // If PCM tap is actively delivering real-time frames, prefer PCM tap to avoid jitter
        if (System.currentTimeMillis() - lastPcmUpdateMs < 150L) return

        val numComplexBins = fft.size / 2
        if (numComplexBins < 4) return

        val magnitudes = FloatArray(numComplexBins)
        magnitudes[0] = abs(fft[0].toFloat())
        for (k in 1 until numComplexBins) {
            magnitudes[k] = hypot(fft[2 * k].toFloat(), fft[2 * k + 1].toFloat())
        }

        val bars = List(FFT_BARS) { barIdx ->
            val t0 = barIdx.toFloat() / FFT_BARS
            val t1 = (barIdx + 1).toFloat() / FFT_BARS
            val idxStart = (1f * (numComplexBins - 1).toFloat().pow(t0)).toInt().coerceIn(1, numComplexBins - 1)
            val idxEnd = (1f * (numComplexBins - 1).toFloat().pow(t1)).toInt().coerceIn(idxStart, numComplexBins - 1)
            var maxMag = 0f
            for (k in idxStart..idxEnd) {
                if (magnitudes[k] > maxMag) maxMag = magnitudes[k]
            }
            val dbNorm = (ln(1f + maxMag * 0.75f) / ln(1f + 85f)).coerceIn(0f, 1f)
            val prev = smoothedBins[barIdx]
            val smoothed = if (dbNorm > prev) prev * 0.30f + dbNorm * 0.70f else prev * 0.72f + dbNorm * 0.28f
            smoothedBins[barIdx] = smoothed
            smoothed
        }

        _frame.value = _frame.value.copy(fftBins = bars, isCapturing = true)
    }

    private fun radix2Fft(re: FloatArray, im: FloatArray) {
        val n = re.size
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while ((j and bit) != 0) {
                j = j xor bit
                bit = bit shr 1
            }
            j = j xor bit
            if (i < j) {
                val tr = re[i]; re[i] = re[j]; re[j] = tr
                val ti = im[i]; im[i] = im[j]; im[j] = ti
            }
        }
        var len = 2
        while (len <= n) {
            val ang = (-2.0 * PI / len).toFloat()
            val wLenRe = cos(ang)
            val wLenIm = sin(ang)
            var i = 0
            while (i < n) {
                var wRe = 1f
                var wIm = 0f
                val half = len / 2
                for (k in 0 until half) {
                    val uRe = re[i + k]
                    val uIm = im[i + k]
                    val vRe = re[i + k + half] * wRe - im[i + k + half] * wIm
                    val vIm = re[i + k + half] * wIm + im[i + k + half] * wRe
                    re[i + k] = uRe + vRe
                    im[i + k] = uIm + vIm
                    re[i + k + half] = uRe - vRe
                    im[i + k + half] = uIm - vIm
                    val nextWRe = wRe * wLenRe - wIm * wLenIm
                    wIm = wRe * wLenIm + wIm * wLenRe
                    wRe = nextWRe
                }
                i += len
            }
            len = len shl 1
        }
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
