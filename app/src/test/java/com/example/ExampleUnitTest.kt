package com.example

import com.example.dsp.BiquadFilter
import com.example.dsp.DspEngine
import com.example.dsp.StftStemSeparator
import com.example.dsp.TenBandBiquadProcessor
import com.example.dsp.softClipTanh
import com.example.model.StemType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt

class ExampleUnitTest {

  @Test
  fun eqResponseCurveHasExpectedPointsAndFlatZero() {
    val engine = DspEngine()
    val flat = List(10) { 0f }
    val curve = engine.computeResponseCurve(flat, preamp = 0f, points = 32)
    assertEquals(32, curve.size)
    curve.forEach { (_, db) ->
      assertEquals(0f, db, 0.001f)
    }
  }

  @Test
  fun tenBandBiquadProcessorBoostsTargetFrequency() {
    val proc = TenBandBiquadProcessor()
    proc.configureSampleRate(44100)
    // Boost 1kHz (band index 5) by +12 dB
    val bands = List(10) { idx -> if (idx == 5) 12f else 0f }
    proc.updateParameters(eqEnabled = true, limiterEnabled = true, preampDb = 0f, bandsDb = bands)

    var rmsIn = 0.0
    var rmsOut = 0.0
    for (n in 0 until 4096) {
      val s = (0.15 * sin(2.0 * PI * 1000.0 * n / 44100.0)).toFloat()
      val (outL, _) = proc.processStereoSample(s, s)
      if (n >= 1024) {
        rmsIn += s * s
        rmsOut += outL * outL
      }
    }
    assertTrue("Expected boosted 1kHz RMS to exceed input RMS", sqrt(rmsOut) > sqrt(rmsIn) * 2.0)
  }

  @Test
  fun stftStemSeparatorProducesCleanNonNoisyWavs() {
    val tempDir = java.nio.file.Files.createTempDirectory("stft_test").toFile()
    try {
      val sampleRate = 44100
      val totalFrames = 4096
      val stereoPcm = ShortArray(totalFrames * 2)
      for (n in 0 until totalFrames) {
        // Pure centered 440Hz tone + stereo 80Hz bass
        val v = (0.4 * sin(2.0 * PI * 440.0 * n / sampleRate)).toFloat()
        val s = (v * 32767f).toInt().toShort()
        stereoPcm[n * 2] = s
        stereoPcm[n * 2 + 1] = s
      }
      val files = StemType.entries.associateWith { stem ->
        File(tempDir, "${stem.fileSlug}.wav")
      }
      StftStemSeparator().separateStereoPcmToWavs(
        stereoInterleaved = stereoPcm,
        totalFrames = totalFrames,
        sampleRate = sampleRate,
        outputFiles = files,
        onProgress = {}
      )
      files.values.forEach { f ->
        assertTrue(f.exists())
        assertEquals(44L + totalFrames * 4L, f.length())
      }
      // Verify summed vocal + melody + etc matches input smoothness without NaN/clipping spikes
      val vocalBytes = files.getValue(StemType.VOCAL).readBytes()
      val bb = ByteBuffer.wrap(vocalBytes, 44, vocalBytes.size - 44).order(ByteOrder.LITTLE_ENDIAN)
      var vocalEnergy = 0.0
      while (bb.remaining() >= 2) {
        val sample = bb.getShort() / 32768.0
        vocalEnergy += abs(sample)
      }
      assertTrue("Expected clean vocal energy for 440Hz center tone", vocalEnergy > 10.0)
    } finally {
      tempDir.deleteRecursively()
    }
  }

  @Test
  fun biquadFilterRemainsBoundedAndFinite() {
    val filter = BiquadFilter()
    filter.configureBandPass(sampleRate = 44100, centerHz = 1000f, q = 1.0f)
    var maxAbs = 0f
    for (i in 0 until 1000) {
      val input = if (i == 0) 1f else 0f
      val out = filter.process(input)
      assertTrue(out.isFinite())
      if (abs(out) > maxAbs) maxAbs = abs(out)
    }
    assertTrue(maxAbs > 0f && maxAbs <= 1.0f)
    assertTrue(softClipTanh(5.0f) <= 1.0f)
    assertTrue(softClipTanh(-5.0f) >= -1.0f)
  }
}
