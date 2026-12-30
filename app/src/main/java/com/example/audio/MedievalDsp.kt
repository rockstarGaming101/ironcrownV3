package com.example.audio

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh
import kotlin.random.Random

/**
 * Stereo 16-bit PCM clip with per-clip reverb send hint so each SFX naturally
 * sits in the right acoustic space (tight parchment desk, open field, stone hall).
 */
internal class StereoClip(
    val left: ShortArray,
    val right: ShortArray,
    val reverbSend: Float = 0.22f
) {
    val frames: Int get() = left.size
}

/**
 * Lightweight studio-grade 44.1 kHz DSP primitives used for medieval physical modeling:
 * biquad filters (LP/HP/BP/Peak/Shelf), pink/brown noise, Karplus-Strong plucked strings,
 * true stereo decorrelated reverb tank, and soft-knee peak-safe mastering.
 */
internal object MedievalDsp {
    const val SAMPLE_RATE = 44100
    const val INV_SR = 1f / SAMPLE_RATE

    class Biquad {
        private var b0 = 1f
        private var b1 = 0f
        private var b2 = 0f
        private var a1 = 0f
        private var a2 = 0f
        private var z1 = 0f
        private var z2 = 0f

        fun reset() {
            z1 = 0f
            z2 = 0f
        }

        fun process(x: Float): Float {
            val y = b0 * x + z1
            z1 = b1 * x - a1 * y + z2
            z2 = b2 * x - a2 * y
            return y
        }

        fun setLowPass(freqHz: Float, q: Float = 0.707f) {
            val w0 = (2.0 * PI * freqHz.coerceIn(30f, SAMPLE_RATE * 0.44f) / SAMPLE_RATE)
            val cosW = cos(w0).toFloat()
            val alpha = (sin(w0) / (2.0 * q.coerceAtLeast(0.15f))).toFloat()
            val a0 = 1f + alpha
            b0 = ((1f - cosW) * 0.5f) / a0
            b1 = (1f - cosW) / a0
            b2 = ((1f - cosW) * 0.5f) / a0
            a1 = (-2f * cosW) / a0
            a2 = (1f - alpha) / a0
        }

        fun setHighPass(freqHz: Float, q: Float = 0.707f) {
            val w0 = (2.0 * PI * freqHz.coerceIn(25f, SAMPLE_RATE * 0.44f) / SAMPLE_RATE)
            val cosW = cos(w0).toFloat()
            val alpha = (sin(w0) / (2.0 * q.coerceAtLeast(0.15f))).toFloat()
            val a0 = 1f + alpha
            b0 = ((1f + cosW) * 0.5f) / a0
            b1 = -(1f + cosW) / a0
            b2 = ((1f + cosW) * 0.5f) / a0
            a1 = (-2f * cosW) / a0
            a2 = (1f - alpha) / a0
        }

        fun setBandPass(freqHz: Float, q: Float = 1.4f) {
            val w0 = (2.0 * PI * freqHz.coerceIn(40f, SAMPLE_RATE * 0.44f) / SAMPLE_RATE)
            val cosW = cos(w0).toFloat()
            val alpha = (sin(w0) / (2.0 * q.coerceAtLeast(0.2f))).toFloat()
            val a0 = 1f + alpha
            b0 = alpha / a0
            b1 = 0f
            b2 = -alpha / a0
            a1 = (-2f * cosW) / a0
            a2 = (1f - alpha) / a0
        }

        fun setPeak(freqHz: Float, q: Float, gainDb: Float) {
            val a = Math.pow(10.0, (gainDb / 40.0)).toFloat()
            val w0 = (2.0 * PI * freqHz.coerceIn(40f, SAMPLE_RATE * 0.44f) / SAMPLE_RATE)
            val cosW = cos(w0).toFloat()
            val alpha = (sin(w0) / (2.0 * q.coerceAtLeast(0.2f))).toFloat()
            val a0 = 1f + alpha / a
            b0 = (1f + alpha * a) / a0
            b1 = (-2f * cosW) / a0
            b2 = (1f - alpha * a) / a0
            a1 = (-2f * cosW) / a0
            a2 = (1f - alpha / a) / a0
        }

        fun setLowShelf(freqHz: Float, gainDb: Float, slope: Float = 0.9f) {
            val a = Math.pow(10.0, (gainDb / 40.0)).toFloat()
            val w0 = (2.0 * PI * freqHz.coerceIn(30f, SAMPLE_RATE * 0.40f) / SAMPLE_RATE)
            val cosW = cos(w0).toFloat()
            val sinW = sin(w0).toFloat()
            val alpha = (sinW * 0.5f * sqrt(((a + 1f / a) * (1f / slope - 1f) + 2f).coerceAtLeast(0.05f)))
            val twoSqrtAAlpha = 2f * sqrt(a) * alpha
            val a0 = (a + 1f) + (a - 1f) * cosW + twoSqrtAAlpha
            b0 = (a * ((a + 1f) - (a - 1f) * cosW + twoSqrtAAlpha)) / a0
            b1 = (2f * a * ((a - 1f) - (a + 1f) * cosW)) / a0
            b2 = (a * ((a + 1f) - (a - 1f) * cosW - twoSqrtAAlpha)) / a0
            a1 = (-2f * ((a - 1f) + (a + 1f) * cosW)) / a0
            a2 = ((a + 1f) + (a - 1f) * cosW - twoSqrtAAlpha) / a0
        }
    }

    /** Voss-style 7-pole pink noise approximation: silky, natural acoustic body. */
    class PinkNoise(private val rng: Random) {
        private var b0 = 0f
        private var b1 = 0f
        private var b2 = 0f
        private var b3 = 0f
        private var b4 = 0f
        private var b5 = 0f
        private var b6 = 0f

        fun next(): Float {
            val w = rng.nextFloat() * 2f - 1f
            b0 = 0.99886f * b0 + w * 0.0555179f
            b1 = 0.99332f * b1 + w * 0.0750759f
            b2 = 0.96900f * b2 + w * 0.1538520f
            b3 = 0.86650f * b3 + w * 0.3104856f
            b4 = 0.55000f * b4 + w * 0.5329522f
            b5 = -0.7616f * b5 - w * 0.0168980f
            val out = b0 + b1 + b2 + b3 + b4 + b5 + b6 + w * 0.5362f
            b6 = w * 0.115926f
            return (out * 0.145f).coerceIn(-1f, 1f)
        }

        fun white(): Float = rng.nextFloat() * 2f - 1f
    }

    /** Warm brown noise for wind, hearth rumble, distant battle roar, and turf thuds. */
    class BrownNoise(private val rng: Random) {
        private var y = 0f
        fun next(): Float {
            val w = rng.nextFloat() * 2f - 1f
            y = (y + 0.045f * w) / 1.045f
            return (y * 3.4f).coerceIn(-1f, 1f)
        }
    }

    /**
     * Real-time stereo Schroeder-Freeverb style diffused ambience tank.
     * Shared across all voices in the mixer so every sound occupies the same
     * cohesive medieval acoustic space (zero boxed mono comb ringing).
     */
    class StereoReverbTank {
        private val combDelaysL = intArrayOf(1116, 1188, 1277, 1356)
        private val combDelaysR = intArrayOf(1139, 1211, 1300, 1379)
        private val allpassDelaysL = intArrayOf(556, 441)
        private val allpassDelaysR = intArrayOf(579, 464)

        private val combBufL = Array(combDelaysL.size) { FloatArray(combDelaysL[it]) }
        private val combBufR = Array(combDelaysR.size) { FloatArray(combDelaysR[it]) }
        private val combIdxL = IntArray(combDelaysL.size)
        private val combIdxR = IntArray(combDelaysR.size)
        private val combFiltL = FloatArray(combDelaysL.size)
        private val combFiltR = FloatArray(combDelaysR.size)

        private val apBufL = Array(allpassDelaysL.size) { FloatArray(allpassDelaysL[it]) }
        private val apBufR = Array(allpassDelaysR.size) { FloatArray(allpassDelaysR[it]) }
        private val apIdxL = IntArray(allpassDelaysL.size)
        private val apIdxR = IntArray(allpassDelaysR.size)

        private var feedback = 0.72f
        private var damping = 0.42f

        fun configure(roomFeedback: Float, hfDamping: Float) {
            feedback = roomFeedback.coerceIn(0.35f, 0.86f)
            damping = hfDamping.coerceIn(0.18f, 0.75f)
        }

        fun clear() {
            for (b in combBufL) b.fill(0f)
            for (b in combBufR) b.fill(0f)
            for (b in apBufL) b.fill(0f)
            for (b in apBufR) b.fill(0f)
            combFiltL.fill(0f)
            combFiltR.fill(0f)
        }

        fun processBlock(inL: FloatArray, inR: FloatArray, outL: FloatArray, outR: FloatArray, frames: Int, wetGain: Float) {
            val fb = feedback
            val damp = damping
            val dampInv = 1f - damp
            for (i in 0 until frames) {
                val monoIn = (inL[i] + inR[i]) * 0.14f
                var sumL = 0f
                var sumR = 0f
                for (c in 0 until 4) {
                    val idxL = combIdxL[c]
                    val yL = combBufL[c][idxL]
                    combFiltL[c] = yL * dampInv + combFiltL[c] * damp
                    combBufL[c][idxL] = monoIn + inL[i] * 0.08f + combFiltL[c] * fb
                    combIdxL[c] = if (idxL + 1 >= combDelaysL[c]) 0 else idxL + 1
                    sumL += yL

                    val idxR = combIdxR[c]
                    val yR = combBufR[c][idxR]
                    combFiltR[c] = yR * dampInv + combFiltR[c] * damp
                    combBufR[c][idxR] = monoIn + inR[i] * 0.08f + combFiltR[c] * fb
                    combIdxR[c] = if (idxR + 1 >= combDelaysR[c]) 0 else idxR + 1
                    sumR += yR
                }
                for (a in 0 until 2) {
                    val idxL = apIdxL[a]
                    val bufL = apBufL[a][idxL]
                    val vL = sumL + bufL * 0.5f
                    apBufL[a][idxL] = vL
                    sumL = bufL - vL * 0.5f
                    apIdxL[a] = if (idxL + 1 >= allpassDelaysL[a]) 0 else idxL + 1

                    val idxR = apIdxR[a]
                    val bufR = apBufR[a][idxR]
                    val vR = sumR + bufR * 0.5f
                    apBufR[a][idxR] = vR
                    sumR = bufR - vR * 0.5f
                    apIdxR[a] = if (idxR + 1 >= allpassDelaysR[a]) 0 else idxR + 1
                }
                outL[i] += sumL * wetGain
                outR[i] += sumR * wetGain
            }
        }
    }

    /** Karplus-Strong plucked string resonator — authentic bowstrings, crossbow cords, and medieval harp. */
    fun pluckString(
        freqHz: Float,
        length: Int,
        rng: Random,
        damping: Float = 0.994f,
        brightness: Float = 0.5f,
        pluckPos: Float = 0.25f
    ): FloatArray {
        val period = (SAMPLE_RATE / freqHz.coerceIn(45f, 4000f)).toInt().coerceAtLeast(8)
        val line = FloatArray(period)
        val lp = Biquad().apply { setLowPass((900f + brightness * 4200f).coerceAtMost(9000f), 0.72f) }
        for (i in 0 until period) {
            val raw = (rng.nextFloat() * 2f - 1f)
            line[i] = lp.process(raw)
        }
        // Comb pluck-position shaping removes harsh digital edge
        val pOff = (period * pluckPos.coerceIn(0.08f, 0.45f)).toInt().coerceAtLeast(1)
        val initCopy = line.copyOf()
        for (i in 0 until period) {
            line[i] = initCopy[i] - initCopy[(i + pOff) % period] * 0.55f
        }
        val out = FloatArray(length)
        var idx = 0
        var prev = 0f
        for (i in 0 until length) {
            val cur = line[idx]
            val next = line[(idx + 1) % period]
            out[i] = cur
            val filtered = (cur * 0.5f + next * 0.5f) * 0.92f + prev * 0.08f
            line[idx] = filtered * damping
            prev = cur
            idx = if (idx + 1 >= period) 0 else idx + 1
        }
        return out
    }

    /** Softly spreads a mono buffer with decorrelated micro-delays + subtle early reflections into stereo. */
    fun widenToStereo(
        left: FloatArray,
        right: FloatArray,
        earlyWet: Float = 0.16f,
        roomMs: Float = 18f,
        dampingHz: Float = 3200f
    ) {
        val n = left.size
        if (earlyWet <= 0.01f || n < 256) return
        val tapsL = floatArrayOf(0.43f, 0.91f, 1.49f, 2.27f)
        val tapsR = floatArrayOf(0.61f, 1.09f, 1.73f, 2.53f)
        val gains = floatArrayOf(0.36f, 0.25f, 0.18f, 0.12f)
        val wL = FloatArray(n)
        val wR = FloatArray(n)
        for (k in tapsL.indices) {
            val dL = (SAMPLE_RATE * roomMs * tapsL[k] / 1000f).toInt()
            val dR = (SAMPLE_RATE * roomMs * tapsR[k] / 1000f).toInt()
            val g = gains[k]
            if (dL in 1 until n) {
                for (i in dL until n) wL[i] += right[i - dL] * g
            }
            if (dR in 1 until n) {
                for (i in dR until n) wR[i] += left[i - dR] * g
            }
        }
        val lpL = Biquad().apply { setLowPass(dampingHz, 0.707f) }
        val lpR = Biquad().apply { setLowPass(dampingHz, 0.707f) }
        for (i in 0 until n) {
            left[i] = left[i] * (1f - earlyWet * 0.30f) + lpL.process(wL[i]) * earlyWet
            right[i] = right[i] * (1f - earlyWet * 0.30f) + lpR.process(wR[i]) * earlyWet
        }
    }

    /** Peak-normalizes and soft-limits a stereo clip cleanly without harsh fuzz or DC clicks. */
    fun finalizeStereo(
        left: FloatArray,
        right: FloatArray,
        targetPeak: Float = 0.86f,
        fadeInMs: Float = 1.2f,
        fadeOutMs: Float = 14f,
        reverbSend: Float = 0.22f
    ): StereoClip {
        val n = minOf(left.size, right.size)
        var peak = 0.0001f
        for (i in 0 until n) {
            val al = abs(left[i])
            val ar = abs(right[i])
            if (al > peak) peak = al
            if (ar > peak) peak = ar
        }
        val scale = (targetPeak / peak).coerceAtMost(targetPeak * 3.0f)
        val fi = (SAMPLE_RATE * fadeInMs / 1000f).toInt().coerceAtLeast(16)
        val fo = (SAMPLE_RATE * fadeOutMs / 1000f).toInt().coerceAtLeast(48)
        val outL = ShortArray(n)
        val outR = ShortArray(n)
        for (i in 0 until n) {
            val envIn = if (i < fi) i.toFloat() / fi else 1f
            val envOut = if (i > n - fo) (n - i).toFloat() / fo else 1f
            val env = envIn * envOut
            val sl = tanh((left[i] * scale).toDouble()).toFloat() * env
            val sr = tanh((right[i] * scale).toDouble()).toFloat() * env
            outL[i] = (sl * 32000f).toInt().coerceIn(-32767, 32767).toShort()
            outR[i] = (sr * 32000f).toInt().coerceIn(-32767, 32767).toShort()
        }
        return StereoClip(outL, outR, reverbSend)
    }

    /** Gentle RMS-based stereo glue compressor + transparent limiter for the master output bus. */
    class MasterBus {
        private var env = 0f
        private var dcX1L = 0f
        private var dcY1L = 0f
        private var dcX1R = 0f
        private var dcY1R = 0f
        private val lowShelfL = Biquad().apply { setLowShelf(135f, 1.5f) }
        private val lowShelfR = Biquad().apply { setLowShelf(135f, 1.5f) }
        private val airLpL = Biquad().apply { setLowPass(13500f, 0.707f) }
        private val airLpR = Biquad().apply { setLowPass(13500f, 0.707f) }

        fun process(mixL: FloatArray, mixR: FloatArray, outStereo: ShortArray, frames: Int) {
            val threshold = 0.56f
            for (i in 0 until frames) {
                // High-pass DC remove
                val rawL = mixL[i]
                val rawR = mixR[i]
                val dcL = rawL - dcX1L + 0.996f * dcY1L
                val dcR = rawR - dcX1R + 0.996f * dcY1R
                dcX1L = rawL; dcY1L = dcL
                dcX1R = rawR; dcY1R = dcR

                // Warm analog tilt & silky top air ceiling
                val eqL = airLpL.process(lowShelfL.process(dcL))
                val eqR = airLpR.process(lowShelfR.process(dcR))

                val peak = maxOf(abs(eqL), abs(eqR))
                val coef = if (peak > env) 0.018f else 0.00055f
                env += (peak - env) * coef
                val compGain = if (env > threshold) {
                    val over = env - threshold
                    val target = threshold + over * 0.34f
                    (target / env).coerceIn(0.42f, 1f)
                } else {
                    1f
                }
                val l = tanh((eqL * compGain * 0.96f).toDouble()).toFloat()
                val r = tanh((eqR * compGain * 0.96f).toDouble()).toFloat()
                val idx = i * 2
                outStereo[idx] = (l * 32000f).toInt().coerceIn(-32767, 32767).toShort()
                outStereo[idx + 1] = (r * 32000f).toInt().coerceIn(-32767, 32767).toShort()
            }
        }
    }

    fun expDecay(t: Float, rate: Float): Float = exp((-t * rate).toDouble()).toFloat()
}
