package com.example.dsp

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Direct Form I Biquad IIR filter (RBJ Audio EQ Cookbook) for stereo/mono audio DSP.
 */
class BiquadFilter {

    private var b0 = 1f
    private var b1 = 0f
    private var b2 = 0f
    private var a1 = 0f
    private var a2 = 0f

    private var x1 = 0f
    private var x2 = 0f
    private var y1 = 0f
    private var y2 = 0f

    fun reset() {
        x1 = 0f; x2 = 0f; y1 = 0f; y2 = 0f
    }

    fun configureLowPass(sampleRate: Int, cutoffHz: Float, q: Float = 0.7071f) {
        val w0 = (2.0 * PI * cutoffHz.coerceIn(20f, sampleRate * 0.45f) / sampleRate).toFloat()
        val cosW0 = cos(w0)
        val alpha = sin(w0) / (2f * q)
        val a0 = 1f + alpha
        b0 = ((1f - cosW0) * 0.5f) / a0
        b1 = (1f - cosW0) / a0
        b2 = ((1f - cosW0) * 0.5f) / a0
        a1 = (-2f * cosW0) / a0
        a2 = (1f - alpha) / a0
    }

    fun configureHighPass(sampleRate: Int, cutoffHz: Float, q: Float = 0.7071f) {
        val w0 = (2.0 * PI * cutoffHz.coerceIn(20f, sampleRate * 0.45f) / sampleRate).toFloat()
        val cosW0 = cos(w0)
        val alpha = sin(w0) / (2f * q)
        val a0 = 1f + alpha
        b0 = ((1f + cosW0) * 0.5f) / a0
        b1 = -(1f + cosW0) / a0
        b2 = ((1f + cosW0) * 0.5f) / a0
        a1 = (-2f * cosW0) / a0
        a2 = (1f - alpha) / a0
    }

    fun configureBandPass(sampleRate: Int, centerHz: Float, q: Float = 1.0f) {
        val w0 = (2.0 * PI * centerHz.coerceIn(20f, sampleRate * 0.45f) / sampleRate).toFloat()
        val cosW0 = cos(w0)
        val alpha = sin(w0) / (2f * q)
        val a0 = 1f + alpha
        b0 = alpha / a0
        b1 = 0f
        b2 = -alpha / a0
        a1 = (-2f * cosW0) / a0
        a2 = (1f - alpha) / a0
    }

    fun configurePeaking(sampleRate: Int, centerHz: Float, q: Float = 1.2f, gainDb: Float) {
        val a = 10f.pow(gainDb / 40f)
        val w0 = (2.0 * PI * centerHz.coerceIn(20f, sampleRate * 0.45f) / sampleRate).toFloat()
        val cosW0 = cos(w0)
        val alpha = sin(w0) / (2f * q)
        val a0 = 1f + alpha / a
        b0 = (1f + alpha * a) / a0
        b1 = (-2f * cosW0) / a0
        b2 = (1f - alpha * a) / a0
        a1 = (-2f * cosW0) / a0
        a2 = (1f - alpha / a) / a0
    }

    fun process(input: Float): Float {
        val out = b0 * input + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2
        x2 = x1
        x1 = input
        y2 = y1
        y1 = out
        return out
    }
}

class StereoBiquadChain(private val stageCount: Int) {
    private val leftStages = Array(stageCount) { BiquadFilter() }
    private val rightStages = Array(stageCount) { BiquadFilter() }

    fun configureStage(index: Int, block: BiquadFilter.() -> Unit) {
        leftStages[index].block()
        rightStages[index].block()
    }

    fun processLeft(sample: Float): Float {
        var x = sample
        for (i in 0 until stageCount) {
            x = leftStages[i].process(x)
        }
        return x
    }

    fun processRight(sample: Float): Float {
        var x = sample
        for (i in 0 until stageCount) {
            x = rightStages[i].process(x)
        }
        return x
    }
}

fun softClipTanh(x: Float): Float {
    // Fast rational tanh approximation for anti-clipping headroom
    if (x > 3f) return 1f
    if (x < -3f) return -1f
    val x2 = x * x
    return (x * (27f + x2) / (27f + 9f * x2)).coerceIn(-1f, 1f)
}
