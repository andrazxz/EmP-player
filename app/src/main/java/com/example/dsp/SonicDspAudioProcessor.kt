package com.example.dsp

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

/**
 * Thread-safe 10-band Peaking/Shelf Biquad EQ + Preamp Gain + Soft Limiter processor.
 * Used directly inside ExoPlayer's AudioSink (SonicDspAudioProcessor) and StemSyncPlayer
 * so the 10-band EQ works 100% reliably on every Android device regardless of OEM Audio HAL quirks.
 */
class TenBandBiquadProcessor {

    companion object {
        private val BAND_FREQS = floatArrayOf(
            32f, 64f, 125f, 250f, 500f, 1000f, 2000f, 4000f, 8000f, 16000f
        )
    }

    @Volatile
    private var eqEnabled = true

    @Volatile
    private var limiterEnabled = true

    @Volatile
    private var preampLinear = 1.0f

    @Volatile
    private var bandsDb = FloatArray(10)

    private var sampleRate = 44100

    // Separate L/R biquad states per band: [band][0=L, 1=R]
    private val filtersL = Array(10) { BiquadFilter() }
    private val filtersR = Array(10) { BiquadFilter() }

    @Volatile
    private var coeffsDirty = true

    fun configureSampleRate(newSampleRate: Int) {
        val sr = newSampleRate.coerceAtLeast(8000)
        if (sr != sampleRate) {
            sampleRate = sr
            filtersL.forEach { it.reset() }
            filtersR.forEach { it.reset() }
            coeffsDirty = true
        }
    }

    fun updateParameters(
        eqEnabled: Boolean,
        limiterEnabled: Boolean,
        preampDb: Float,
        bandsDb: List<Float>
    ) {
        this.eqEnabled = eqEnabled
        this.limiterEnabled = limiterEnabled
        this.preampLinear = 10f.pow(preampDb.coerceIn(-12f, 12f) / 20f)
        val arr = FloatArray(10) { idx -> bandsDb.getOrElse(idx) { 0f }.coerceIn(-12f, 12f) }
        this.bandsDb = arr
        coeffsDirty = true
    }

    private fun rebuildFiltersIfNeeded() {
        if (!coeffsDirty) return
        coeffsDirty = false
        val gains = bandsDb
        for (i in 0 until 10) {
            val g = gains[i]
            val q = if (i == 0 || i == 9) 0.9f else 1.41f
            filtersL[i].configurePeaking(sampleRate, BAND_FREQS[i], q, g)
            filtersR[i].configurePeaking(sampleRate, BAND_FREQS[i], q, g)
        }
    }

    fun processStereoSample(left: Float, right: Float): Pair<Float, Float> {
        rebuildFiltersIfNeeded()
        var l = left
        var r = right

        if (eqEnabled) {
            l *= preampLinear
            r *= preampLinear
            val gains = bandsDb
            for (i in 0 until 10) {
                if (kotlin.math.abs(gains[i]) > 0.05f) {
                    l = filtersL[i].process(l)
                    r = filtersR[i].process(r)
                }
            }
        }

        if (limiterEnabled) {
            l = softClipTanh(l)
            r = softClipTanh(r)
        } else {
            l = l.coerceIn(-1f, 1f)
            r = r.coerceIn(-1f, 1f)
        }
        return l to r
    }
}

@OptIn(UnstableApi::class)
class SonicDspAudioProcessor(
    private val dspProcessor: TenBandBiquadProcessor,
    private val visualizerController: AudioVisualizerController
) : BaseAudioProcessor() {

    private var activeEncoding = C.ENCODING_PCM_16BIT
    private var activeChannels = 2
    private val tapBuffer = FloatArray(512)
    private var tapIndex = 0

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT &&
            inputAudioFormat.encoding != C.ENCODING_PCM_FLOAT
        ) {
            return AudioFormat.NOT_SET
        }
        if (inputAudioFormat.channelCount < 1 || inputAudioFormat.channelCount > 2) {
            return AudioFormat.NOT_SET
        }
        activeEncoding = inputAudioFormat.encoding
        activeChannels = inputAudioFormat.channelCount
        dspProcessor.configureSampleRate(inputAudioFormat.sampleRate)
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return

        val output = replaceOutputBuffer(remaining)
        val shouldTapVis = visualizerController.shouldCapturePcmTap()

        if (activeEncoding == C.ENCODING_PCM_16BIT) {
            if (activeChannels == 2) {
                while (inputBuffer.remaining() >= 4) {
                    val lIn = inputBuffer.getShort() / 32768f
                    val rIn = inputBuffer.getShort() / 32768f
                    val (lOut, rOut) = dspProcessor.processStereoSample(lIn, rIn)

                    val sL = (lOut * 32767f).toInt().coerceIn(-32768, 32767).toShort()
                    val sR = (rOut * 32767f).toInt().coerceIn(-32768, 32767).toShort()
                    output.putShort(sL)
                    output.putShort(sR)

                    if (shouldTapVis) {
                        tapBuffer[tapIndex++] = (lOut + rOut) * 0.5f
                        if (tapIndex == tapBuffer.size) {
                            visualizerController.submitPcmFrame(tapBuffer)
                            tapIndex = 0
                        }
                    }
                }
            } else {
                while (inputBuffer.remaining() >= 2) {
                    val mIn = inputBuffer.getShort() / 32768f
                    val (mOut, _) = dspProcessor.processStereoSample(mIn, mIn)
                    val sM = (mOut * 32767f).toInt().coerceIn(-32768, 32767).toShort()
                    output.putShort(sM)
                    if (shouldTapVis) {
                        tapBuffer[tapIndex++] = mOut
                        if (tapIndex == tapBuffer.size) {
                            visualizerController.submitPcmFrame(tapBuffer)
                            tapIndex = 0
                        }
                    }
                }
            }
        } else {
            // ENCODING_PCM_FLOAT
            if (activeChannels == 2) {
                while (inputBuffer.remaining() >= 8) {
                    val lIn = inputBuffer.getFloat()
                    val rIn = inputBuffer.getFloat()
                    val (lOut, rOut) = dspProcessor.processStereoSample(lIn, rIn)
                    output.putFloat(lOut)
                    output.putFloat(rOut)
                    if (shouldTapVis) {
                        tapBuffer[tapIndex++] = (lOut + rOut) * 0.5f
                        if (tapIndex == tapBuffer.size) {
                            visualizerController.submitPcmFrame(tapBuffer)
                            tapIndex = 0
                        }
                    }
                }
            } else {
                while (inputBuffer.remaining() >= 4) {
                    val mIn = inputBuffer.getFloat()
                    val (mOut, _) = dspProcessor.processStereoSample(mIn, mIn)
                    output.putFloat(mOut)
                    if (shouldTapVis) {
                        tapBuffer[tapIndex++] = mOut
                        if (tapIndex == tapBuffer.size) {
                            visualizerController.submitPcmFrame(tapBuffer)
                            tapIndex = 0
                        }
                    }
                }
            }
        }

        // Copy any leftover odd bytes cleanly if present
        if (inputBuffer.hasRemaining()) {
            output.put(inputBuffer)
        }
        output.flip()
    }

    override fun onReset() {
        tapIndex = 0
    }
}
