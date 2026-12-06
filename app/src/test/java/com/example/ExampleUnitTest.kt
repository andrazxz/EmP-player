package com.example

import com.example.dsp.BiquadFilter
import com.example.dsp.DspEngine
import com.example.dsp.softClipTanh
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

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
  fun biquadFilterRemainsBoundedAndFinite() {
    val filter = BiquadFilter()
    filter.configureBandPass(sampleRate = 44100, centerHz = 1000f, q = 1.0f)
    var maxAbs = 0f
    for (i in 0 until 1000) {
      val input = if (i == 0) 1f else 0f
      val out = filter.process(input)
      assertTrue(out.isFinite())
      if (kotlin.math.abs(out) > maxAbs) maxAbs = kotlin.math.abs(out)
    }
    assertTrue(maxAbs > 0f && maxAbs <= 1.0f)
    assertTrue(softClipTanh(5.0f) <= 1.0f)
    assertTrue(softClipTanh(-5.0f) >= -1.0f)
  }
}
