package com.example.dsp

import com.example.model.StemType
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Clean, zero-static STFT (Short-Time Fourier Transform) 7-Stem Source Separator.
 *
 * Uses:
 * - 2048-point Radix-2 FFT with 75% overlap (hop = 512) and Hann-squared COLA normalization
 * - Stereo complex packing (L + i*R) for 2x throughput with exact stereo phase
 * - 9-frame Harmonic-Percussive Source Separation (HPSS) via time/frequency median filtering
 * - Smoothed Stereo Azimuth (Mid vs Side) & raised-cosine spectral Wiener masks summing to 1.0
 */
class StftStemSeparator {

    companion object {
        const val FFT_SIZE = 2048
        const val HOP_SIZE = 512
        const val HALF_BINS = FFT_SIZE / 2 + 1 // 1025 bins
        private const val HPSS_FRAMES = 9
        private const val HPSS_CENTER = HPSS_FRAMES / 2 // 4
        private const val COLA_NORM = 1.5f // sum of Hann^2 at 75% overlap
    }

    private val hannWindow = FloatArray(FFT_SIZE) { n ->
        (0.5 * (1.0 - cos(2.0 * PI * n / FFT_SIZE))).toFloat()
    }

    // Precomputed twiddle tables for fast Radix-2 FFT
    private val cosTable = FloatArray(FFT_SIZE / 2) { k -> cos(2.0 * PI * k / FFT_SIZE).toFloat() }
    private val sinTable = FloatArray(FFT_SIZE / 2) { k -> sin(2.0 * PI * k / FFT_SIZE).toFloat() }

    private class RingFrame {
        val lRe = FloatArray(HALF_BINS)
        val lIm = FloatArray(HALF_BINS)
        val rRe = FloatArray(HALF_BINS)
        val rIm = FloatArray(HALF_BINS)
        val magTotal = FloatArray(HALF_BINS)
    }

    fun separateStereoPcmToWavs(
        stereoInterleaved: ShortArray,
        totalFrames: Int,
        sampleRate: Int,
        outputFiles: Map<StemType, File>,
        onProgress: (Float) -> Unit
    ) {
        val stems = StemType.entries
        val stemCount = stems.size
        val dataBytes = totalFrames.toLong() * 4L

        val streams = stems.map { stem ->
            val f = outputFiles.getValue(stem)
            val bos = BufferedOutputStream(FileOutputStream(f), 32_768)
            writeWavHeader(bos, sampleRate, 2, 16, dataBytes)
            bos
        }

        // Overlap-add buffers per stem
        val olaL = Array(stemCount) { FloatArray(FFT_SIZE) }
        val olaR = Array(stemCount) { FloatArray(FFT_SIZE) }
        val pcmChunk = Array(stemCount) { ByteArray(HOP_SIZE * 4) }

        // Precompute frequency bin mappings
        val binFreqs = FloatArray(HALF_BINS) { k -> k * sampleRate.toFloat() / FFT_SIZE }
        val bandWeights = precomputeBandWeights(binFreqs)

        val ring = Array(HPSS_FRAMES) { RingFrame() }
        var ringCount = 0
        var writtenFrames = 0

        val fftRe = FloatArray(FFT_SIZE)
        val fftIm = FloatArray(FFT_SIZE)
        val ifftRe = FloatArray(FFT_SIZE)
        val ifftIm = FloatArray(FFT_SIZE)

        // Scratch arrays for HPSS median and smoothed masks
        val timeScratch = FloatArray(HPSS_FRAMES)
        val freqScratch = FloatArray(9)
        val hPower = FloatArray(HALF_BINS)
        val pPower = FloatArray(HALF_BINS)
        val centerSmooth = FloatArray(HALF_BINS)
        val maskBuf = Array(stemCount) { FloatArray(HALF_BINS) }

        val paddedTotalHops = ((totalFrames + FFT_SIZE) / HOP_SIZE) + HPSS_CENTER + 1
        var hopIndex = 0

        try {
            while (writtenFrames < totalFrames) {
                val frameStart = hopIndex * HOP_SIZE - FFT_SIZE / 2
                // Pack L + i*R into complex FFT input with Hann window
                for (n in 0 until FFT_SIZE) {
                    val sampleIdx = frameStart + n
                    val w = hannWindow[n]
                    if (sampleIdx in 0 until totalFrames) {
                        fftRe[n] = (stereoInterleaved[sampleIdx * 2] / 32768f) * w
                        fftIm[n] = (stereoInterleaved[sampleIdx * 2 + 1] / 32768f) * w
                    } else {
                        fftRe[n] = 0f
                        fftIm[n] = 0f
                    }
                }

                fftInPlace(fftRe, fftIm, inverse = false)

                val slot = ring[hopIndex % HPSS_FRAMES]
                unpackStereoSpectrum(fftRe, fftIm, slot)

                ringCount++
                if (ringCount > HPSS_CENTER) {
                    val centerSlot = ring[(hopIndex - HPSS_CENTER) % HPSS_FRAMES]
                    val filledFrames = min(ringCount, HPSS_FRAMES)

                    // 1. HPSS time & frequency medians
                    for (k in 0 until HALF_BINS) {
                        for (t in 0 until filledFrames) {
                            timeScratch[t] = ring[t].magTotal[k]
                        }
                        val hMed = quickMedian(timeScratch, filledFrames)
                        hPower[k] = hMed * hMed

                        var fCount = 0
                        val kLo = (k - 4).coerceAtLeast(0)
                        val kHi = (k + 4).coerceAtMost(HALF_BINS - 1)
                        for (kf in kLo..kHi) {
                            freqScratch[fCount++] = centerSlot.magTotal[kf]
                        }
                        val pMed = quickMedian(freqScratch, fCount)
                        pPower[k] = pMed * pMed
                    }

                    // 2. Smooth stereo center ratio across 3 adjacent bins to eliminate musical noise
                    for (k in 0 until HALF_BINS) {
                        var midSum = 0f
                        var sideSum = 0f
                        val kLo = (k - 1).coerceAtLeast(0)
                        val kHi = (k + 1).coerceAtMost(HALF_BINS - 1)
                        for (kf in kLo..kHi) {
                            val mRe = (centerSlot.lRe[kf] + centerSlot.rRe[kf]) * 0.5f
                            val mIm = (centerSlot.lIm[kf] + centerSlot.rIm[kf]) * 0.5f
                            val sRe = (centerSlot.lRe[kf] - centerSlot.rRe[kf]) * 0.5f
                            val sIm = (centerSlot.lIm[kf] - centerSlot.rIm[kf]) * 0.5f
                            midSum += mRe * mRe + mIm * mIm
                            sideSum += sRe * sRe + sIm * sIm
                        }
                        centerSmooth[k] = (midSum / (midSum + sideSum + 1e-12f)).coerceIn(0f, 1f)
                    }

                    // 3. Compute 7 mutually exclusive Wiener spectral masks (sum == 1.0)
                    for (k in 0 until HALF_BINS) {
                        val hp = hPower[k]
                        val pp = pPower[k]
                        val percussiveMask = pp / (hp + pp + 1e-12f)
                        val harmonicMask = 1f - percussiveMask

                        val c = centerSmooth[k]
                        val side = 1f - c
                        val cVocal = c * c * sqrt(c) // sharp center focus for vocal
                        val cStereoBalance = 4f * c * side // peaks when stereo has both mid and side

                        // Indices match StemType.entries order:
                        // 0:VOCAL, 1:MELODY, 2:RHYTHM_GUITAR, 3:BASS, 4:PIANO, 5:DRUMS, 6:OTHER
                        val mVocal = harmonicMask * bandWeights[0][k] * (0.08f + 0.92f * cVocal)
                        val mMelody = harmonicMask * bandWeights[1][k] * (0.20f + 0.80f * (1f - cVocal))
                        val mRhythm = harmonicMask * bandWeights[2][k] * (0.15f + 0.85f * side * sqrt(side))
                        val mBass = harmonicMask * bandWeights[3][k] * (0.35f + 0.65f * c)
                        val mPiano = harmonicMask * bandWeights[4][k] * (0.25f + 0.75f * cStereoBalance)
                        val mDrums = percussiveMask * (0.25f + 0.75f * bandWeights[5][k])
                        val mOther = harmonicMask * bandWeights[6][k] * (0.20f + 0.80f * side * side) + 0.01f

                        val totalMask = mVocal + mMelody + mRhythm + mBass + mPiano + mDrums + mOther + 1e-9f
                        maskBuf[0][k] = mVocal / totalMask
                        maskBuf[1][k] = mMelody / totalMask
                        maskBuf[2][k] = mRhythm / totalMask
                        maskBuf[3][k] = mBass / totalMask
                        maskBuf[4][k] = mPiano / totalMask
                        maskBuf[5][k] = mDrums / totalMask
                        maskBuf[6][k] = mOther / totalMask
                    }

                    // 4. Synthesize each stem via packed L + i*R inverse FFT + Hann overlap-add
                    for (sIdx in 0 until stemCount) {
                        val stemMasks = maskBuf[sIdx]
                        val isCenterMidOnly = (sIdx == 0) // Vocal uses pure center-extracted Mid to suppress panned instruments
                        val isSideWeighted = (sIdx == 2 || sIdx == 6) // Rhythm guitar & ambience emphasize stereo side

                        packMaskedSpectrum(
                            frame = centerSlot,
                            masks = stemMasks,
                            centerOnly = isCenterMidOnly,
                            sideBoost = isSideWeighted,
                            outRe = ifftRe,
                            outIm = ifftIm
                        )

                        fftInPlace(ifftRe, ifftIm, inverse = true)

                        val curOlaL = olaL[sIdx]
                        val curOlaR = olaR[sIdx]
                        for (n in 0 until FFT_SIZE) {
                            val w = hannWindow[n] / COLA_NORM
                            curOlaL[n] += ifftRe[n] * w
                            curOlaR[n] += ifftIm[n] * w
                        }
                    }

                    // Output HOP_SIZE frames once initial half-window latency has passed
                    val outputFrameStart = (hopIndex - HPSS_CENTER) * HOP_SIZE - FFT_SIZE / 2
                    if (outputFrameStart >= 0) {
                        val framesToEmit = min(HOP_SIZE, totalFrames - writtenFrames)
                        if (framesToEmit > 0) {
                            for (sIdx in 0 until stemCount) {
                                val curOlaL = olaL[sIdx]
                                val curOlaR = olaR[sIdx]
                                val buf = pcmChunk[sIdx]
                                for (n in 0 until framesToEmit) {
                                    val sL = (softClipTanh(curOlaL[n]) * 32767f)
                                        .toInt()
                                        .coerceIn(-32768, 32767)
                                    val sR = (softClipTanh(curOlaR[n]) * 32767f)
                                        .toInt()
                                        .coerceIn(-32768, 32767)
                                    val off = n * 4
                                    buf[off] = (sL and 0xFF).toByte()
                                    buf[off + 1] = ((sL shr 8) and 0xFF).toByte()
                                    buf[off + 2] = (sR and 0xFF).toByte()
                                    buf[off + 3] = ((sR shr 8) and 0xFF).toByte()
                                }
                                streams[sIdx].write(buf, 0, framesToEmit * 4)
                            }
                            writtenFrames += framesToEmit
                        }
                    }

                    // Shift overlap-add buffers left by HOP_SIZE
                    for (sIdx in 0 until stemCount) {
                        val curOlaL = olaL[sIdx]
                        val curOlaR = olaR[sIdx]
                        System.arraycopy(curOlaL, HOP_SIZE, curOlaL, 0, FFT_SIZE - HOP_SIZE)
                        System.arraycopy(curOlaR, HOP_SIZE, curOlaR, 0, FFT_SIZE - HOP_SIZE)
                        curOlaL.fill(0f, FFT_SIZE - HOP_SIZE, FFT_SIZE)
                        curOlaR.fill(0f, FFT_SIZE - HOP_SIZE, FFT_SIZE)
                    }
                }

                hopIndex++
                if (hopIndex % 40 == 0) {
                    onProgress((writtenFrames.toFloat() / totalFrames.coerceAtLeast(1)).coerceIn(0f, 1f))
                }
            }
        } finally {
            streams.forEach { s ->
                runCatching {
                    s.flush()
                    s.close()
                }
            }
        }
    }

    private fun unpackStereoSpectrum(zRe: FloatArray, zIm: FloatArray, out: RingFrame) {
        // DC bin (k = 0) and Nyquist (k = N/2) are purely real for L and R
        out.lRe[0] = zRe[0]
        out.lIm[0] = 0f
        out.rRe[0] = zIm[0]
        out.rIm[0] = 0f
        out.magTotal[0] = kotlin.math.abs(zRe[0]) + kotlin.math.abs(zIm[0])

        val half = FFT_SIZE / 2
        out.lRe[half] = zRe[half]
        out.lIm[half] = 0f
        out.rRe[half] = zIm[half]
        out.rIm[half] = 0f
        out.magTotal[half] = kotlin.math.abs(zRe[half]) + kotlin.math.abs(zIm[half])

        for (k in 1 until half) {
            val mk = FFT_SIZE - k
            val zkr = zRe[k]
            val zki = zIm[k]
            val zmr = zRe[mk]
            val zmi = zIm[mk]

            val lr = 0.5f * (zkr + zmr)
            val li = 0.5f * (zki - zmi)
            val rr = 0.5f * (zki + zmi)
            val ri = 0.5f * (zmr - zkr)

            out.lRe[k] = lr
            out.lIm[k] = li
            out.rRe[k] = rr
            out.rIm[k] = ri
            out.magTotal[k] = sqrt(lr * lr + li * li + rr * rr + ri * ri)
        }
    }

    private fun packMaskedSpectrum(
        frame: RingFrame,
        masks: FloatArray,
        centerOnly: Boolean,
        sideBoost: Boolean,
        outRe: FloatArray,
        outIm: FloatArray
    ) {
        val half = FFT_SIZE / 2

        fun computeLR(k: Int): Pair<FloatArray, FloatArray> {
            val m = masks[k]
            var lr = frame.lRe[k] * m
            var li = frame.lIm[k] * m
            var rr = frame.rRe[k] * m
            var ri = frame.rIm[k] * m

            if (centerOnly) {
                val midR = (lr + rr) * 0.5f
                val midI = (li + ri) * 0.5f
                lr = midR
                rr = midR
                li = midI
                ri = midI
            } else if (sideBoost) {
                val midR = (lr + rr) * 0.5f
                val midI = (li + ri) * 0.5f
                val sideR = (lr - rr) * 0.5f
                val sideI = (li - ri) * 0.5f
                lr = midR * 0.35f + sideR * 1.15f
                li = midI * 0.35f + sideI * 1.15f
                rr = midR * 0.35f - sideR * 1.15f
                ri = midI * 0.35f - sideI * 1.15f
            }
            return floatArrayOf(lr, li) to floatArrayOf(rr, ri)
        }

        // Pack Z = L + i*R -> Z[k] = (L_r - R_i) + i*(L_i + R_r)
        outRe[0] = frame.lRe[0] * masks[0]
        outIm[0] = frame.rRe[0] * masks[0]
        outRe[half] = frame.lRe[half] * masks[half]
        outIm[half] = frame.rRe[half] * masks[half]

        for (k in 1 until half) {
            val m = masks[k]
            var lr = frame.lRe[k] * m
            var li = frame.lIm[k] * m
            var rr = frame.rRe[k] * m
            var ri = frame.rIm[k] * m

            if (centerOnly) {
                val midR = (lr + rr) * 0.5f
                val midI = (li + ri) * 0.5f
                lr = midR; rr = midR
                li = midI; ri = midI
            } else if (sideBoost) {
                val midR = (lr + rr) * 0.5f
                val midI = (li + ri) * 0.5f
                val sideR = (lr - rr) * 0.5f
                val sideI = (li - ri) * 0.5f
                lr = midR * 0.35f + sideR * 1.15f
                li = midI * 0.35f + sideI * 1.15f
                rr = midR * 0.35f - sideR * 1.15f
                ri = midI * 0.35f - sideI * 1.15f
            }

            // Z[k] = L[k] + i * R[k]
            outRe[k] = lr - ri
            outIm[k] = li + rr
            // Z[N-k] = conj(L[k]) + i * conj(R[k])
            outRe[FFT_SIZE - k] = lr + ri
            outIm[FFT_SIZE - k] = rr - li
        }
    }

    private fun precomputeBandWeights(freqs: FloatArray): Array<FloatArray> {
        val out = Array(7) { FloatArray(HALF_BINS) }
        for (k in freqs.indices) {
            val f = freqs[k].coerceAtLeast(20f)
            // 0: Vocal (220Hz .. 4800Hz)
            out[0][k] = bandBell(f, 220f, 4800f, 0.35f)
            // 1: Melody / Lead Guitar (850Hz .. 5400Hz)
            out[1][k] = bandBell(f, 850f, 5400f, 0.35f)
            // 2: Rhythm Guitar (240Hz .. 2300Hz)
            out[2][k] = bandBell(f, 240f, 2300f, 0.35f)
            // 3: Bass (< 200Hz)
            out[3][k] = bandLowPass(f, 195f, 0.45f)
            // 4: Piano / Keys (300Hz .. 6200Hz)
            out[4][k] = bandBell(f, 300f, 6200f, 0.35f)
            // 5: Drums (Kick < 150Hz + Snare 180..2500Hz + Hats > 4500Hz)
            out[5][k] = (bandLowPass(f, 155f, 0.4f) + bandBell(f, 190f, 2600f, 0.3f) * 0.75f + bandHighPass(f, 4200f, 0.4f))
                .coerceIn(0f, 1f)
            // 6: Other / Ambience (> 320Hz air & tails)
            out[6][k] = (bandHighPass(f, 5200f, 0.4f) * 0.85f + bandBell(f, 320f, 3600f, 0.4f) * 0.35f)
                .coerceIn(0f, 1f)
        }
        return out
    }

    private fun bandBell(f: Float, lowHz: Float, highHz: Float, slopeOct: Float): Float {
        return bandHighPass(f, lowHz, slopeOct) * bandLowPass(f, highHz, slopeOct)
    }

    private fun bandLowPass(f: Float, cutoffHz: Float, slopeOct: Float): Float {
        val dist = (ln(f) - ln(cutoffHz)) / ln(2f)
        return 1f / (1f + exp(dist / slopeOct))
    }

    private fun bandHighPass(f: Float, cutoffHz: Float, slopeOct: Float): Float {
        val dist = (ln(cutoffHz) - ln(f)) / ln(2f)
        return 1f / (1f + exp(dist / slopeOct))
    }

    private fun quickMedian(arr: FloatArray, len: Int): Float {
        if (len <= 0) return 0f
        if (len == 1) return arr[0]
        // Insertion sort on tiny 3..9 element scratch array (zero allocation)
        for (i in 1 until len) {
            val key = arr[i]
            var j = i - 1
            while (j >= 0 && arr[j] > key) {
                arr[j + 1] = arr[j]
                j--
            }
            arr[j + 1] = key
        }
        return arr[len / 2]
    }

    private fun fftInPlace(re: FloatArray, im: FloatArray, inverse: Boolean) {
        val n = FFT_SIZE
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
            val half = len shr 1
            val step = n / len
            var i = 0
            while (i < n) {
                var tableIdx = 0
                for (k in 0 until half) {
                    val wRe = cosTable[tableIdx]
                    val wIm = if (inverse) sinTable[tableIdx] else -sinTable[tableIdx]
                    val uRe = re[i + k]
                    val uIm = im[i + k]
                    val tRe = re[i + k + half]
                    val tIm = im[i + k + half]
                    val vRe = tRe * wRe - tIm * wIm
                    val vIm = tRe * wIm + tIm * wRe
                    re[i + k] = uRe + vRe
                    im[i + k] = uIm + vIm
                    re[i + k + half] = uRe - vRe
                    im[i + k + half] = uIm - vIm
                    tableIdx += step
                }
                i += len
            }
            len = len shl 1
        }

        if (inverse) {
            val invN = 1f / n
            for (i in 0 until n) {
                re[i] *= invN
                im[i] *= invN
            }
        }
    }
}
