package com.example.audio

import com.example.audio.MedievalDsp.Biquad
import com.example.audio.MedievalDsp.PinkNoise
import com.example.audio.MedievalDsp.SAMPLE_RATE
import com.example.audio.MedievalDsp.expDecay
import com.example.audio.MedievalDsp.finalizeStereo
import com.example.audio.MedievalDsp.pluckString
import com.example.audio.MedievalDsp.widenToStereo
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

/**
 * Multi-layered stereo medieval acoustic SFX synthesizer.
 * Every sound combines real physical layers (transient impact, body cavity, modal ring,
 * surface friction scrape, and subtle stereo width) instead of bare sine-wave pings.
 */
internal object MedievalSfxSynth {

    // ---- 1. UI & Campaign Foley (Warm carved wood, vellum parchment, silver coins, leather boots) ----

    fun uiClick(v: Int): StereoClip {
        val rng = Random(1103 + v * 97)
        val pn = PinkNoise(rng)
        val dur = 0.052f
        val n = (SAMPLE_RATE * dur).toInt()
        val l = FloatArray(n)
        val r = FloatArray(n)
        val bpWood = Biquad().apply { setBandPass(720f + v * 110f, 3.0f) }
        val hpLatch = Biquad().apply { setHighPass(2100f + v * 200f, 0.9f) }
        val lpWarm = Biquad().apply { setLowPass(3600f, 0.72f) }
        for (i in 0 until n) {
            val t = i.toFloat() / SAMPLE_RATE
            val noise = pn.next()
            // Crisp carved oak tick + delicate brass latch detent
            val wood = bpWood.process(noise) * expDecay(t, 170f) * 1.45f
            val body = sin(2.0 * PI * (240.0 * exp(-t * 48f) + 125.0) * t).toFloat() * expDecay(t, 125f) * 0.42f
            val latch = hpLatch.process(noise) * expDecay(t, 280f) * 0.52f
            val s = lpWarm.process(wood + body + latch)
            l[i] = s * (0.96f + 0.06f * (v % 2))
            r[i] = s * (1.00f - 0.04f * (v % 2))
        }
        return finalizeStereo(l, r, targetPeak = 0.62f, fadeInMs = 0.6f, fadeOutMs = 8f, reverbSend = 0.06f)
    }

    fun tabSwitch(v: Int): StereoClip {
        val rng = Random(2053 + v * 61)
        val pn = PinkNoise(rng)
        val dur = 0.135f
        val n = (SAMPLE_RATE * dur).toInt()
        val l = FloatArray(n)
        val r = FloatArray(n)
        val bpPage = Biquad()
        val lpWarm = Biquad().apply { setLowPass(3400f, 0.707f) }
        val dir = if (v % 2 == 0) 1f else -1f
        for (i in 0 until n) {
            val t = i.toFloat() / SAMPLE_RATE
            val p = t / dur
            val env = sin(PI * p).toFloat().let { it * it }
            bpPage.setBandPass(980f + p * 920f + v * 120f, 1.55f)
            val vellum = bpPage.process(pn.next()) * env * 1.25f
            val leatherBrush = sin(2.0 * PI * (155.0 * exp(-t * 24f)) * t).toFloat() * expDecay(t, 56f) * 0.16f
            val s = lpWarm.process(vellum + leatherBrush)
            val pan = 0.5f + 0.28f * dir * (p - 0.5f)
            l[i] = s * (1f - pan * 0.35f)
            r[i] = s * (0.65f + pan * 0.35f)
        }
        return finalizeStereo(l, r, targetPeak = 0.64f, fadeInMs = 2f, fadeOutMs = 14f, reverbSend = 0.09f)
    }

    fun mapMarch(v: Int): StereoClip {
        val rng = Random(3089 + v * 113)
        val pn = PinkNoise(rng)
        val dur = 0.28f
        val n = (SAMPLE_RATE * dur).toInt()
        val l = FloatArray(n)
        val r = FloatArray(n)
        val bpGravel = Biquad().apply { setBandPass(1150f + v * 140f, 1.3f) }
        val lpEarth = Biquad().apply { setLowPass(260f, 0.9f) }
        val hpLeather = Biquad().apply { setHighPass(2400f, 0.8f) }
        val beats = floatArrayOf(0.0f, 0.095f, 0.17f)
        val weights = floatArrayOf(0.95f, 0.68f, 0.52f)
        val pans = floatArrayOf(-0.22f, 0.24f, -0.08f)
        for (i in 0 until n) {
            val t = i.toFloat() / SAMPLE_RATE
            val noise = pn.next()
            var sl = 0f
            var sr = 0f
            for (b in beats.indices) {
                val dt = t - beats[b]
                if (dt >= 0f && dt < 0.09f) {
                    val thud = lpEarth.process(noise) * expDecay(dt, 36f) * 1.35f
                    val grit = bpGravel.process(noise) * expDecay(dt, 64f) * 0.85f
                    val gear = hpLeather.process(noise) * expDecay(dt, 90f) * 0.28f
                    val hit = (thud + grit + gear) * weights[b]
                    sl += hit * (0.5f - pans[b] * 0.5f)
                    sr += hit * (0.5f + pans[b] * 0.5f)
                }
            }
            l[i] = sl
            r[i] = sr
        }
        widenToStereo(l, r, earlyWet = 0.18f, roomMs = 18f, dampingHz = 2100f)
        return finalizeStereo(l, r, targetPeak = 0.72f, fadeOutMs = 20f, reverbSend = 0.18f)
    }

    // ---- 2. Forged Steel, Sword Clashes, Swings & Heavy Impacts ----

    fun swordSwing(v: Int, isHeavy: Boolean): StereoClip {
        val rng = Random(4019 + v * 151 + if (isHeavy) 500 else 0)
        val pn = PinkNoise(rng)
        val dur = if (isHeavy) 0.30f else 0.21f
        val n = (SAMPLE_RATE * dur).toInt()
        val l = FloatArray(n)
        val r = FloatArray(n)
        val bpCore = Biquad()
        val bpEdge = Biquad()
        val hpAir = Biquad().apply { setHighPass(if (isHeavy) 120f else 220f, 0.7f) }
        val peakHz = if (isHeavy) 980f + v * 90f else 1750f + v * 180f
        for (i in 0 until n) {
            val t = i.toFloat() / SAMPLE_RATE
            val p = t / dur
            val accel = sin(PI * Math.pow(p.toDouble(), 0.72)).toFloat()
            val env = accel * accel * (1f - 0.12f * p)
            val noise = pn.next()
            bpCore.setBandPass((if (isHeavy) 190f else 310f) + peakHz * accel, 1.55f)
            bpEdge.setBandPass((if (isHeavy) 1100f else 2100f) + 1450f * accel, 2.6f)
            val whoosh = bpCore.process(noise) * env * 1.45f
            val steelAir = bpEdge.process(noise) * env * (if (isHeavy) 0.32f else 0.56f)
            val leather = if (t < 0.04f) noise * expDecay(t, 120f) * 0.22f else 0f
            val s = hpAir.process(whoosh + steelAir + leather)
            val panSweep = -0.35f + 0.70f * p
            l[i] = s * (0.65f - panSweep * 0.32f)
            r[i] = s * (0.65f + panSweep * 0.32f)
        }
        return finalizeStereo(l, r, targetPeak = 0.74f, fadeOutMs = 16f, reverbSend = 0.16f)
    }

    /**
     * Authentic broadsword-on-broadsword parry/clash:
     * 1) High-energy metallic spark crack transient (broadband burst + sharp FM snap)
     * 2) Two detuned forged-steel blades vibrating in inharmonic bending modes (stereo L/R!)
     * 3) Scraping razor edge slide down the fuller
     * 4) Heavy crossguard/wrist impact thump for weight and realism (never a hollow "tung"!)
     */
    fun swordClash(v: Int): StereoClip {
        val rng = Random(5107 + v * 211)
        val pn = PinkNoise(rng)
        val dur = 0.44f
        val n = (SAMPLE_RATE * dur).toInt()
        val l = FloatArray(n)
        val r = FloatArray(n)

        // Forged high-carbon steel inharmonic blade modes (shifted per variant for organic battles)
        val baseA = 940.0 + v * 115.0 + rng.nextDouble(-45.0, 45.0)
        val baseB = baseA * (1.032 + rng.nextDouble(0.015, 0.065)) // Second blade slightly different mass!
        val modes = doubleArrayOf(1.0, 1.54, 2.13, 2.91, 3.84, 5.12, 6.48)
        val amps = floatArrayOf(0.11f, 0.13f, 0.19f, 0.16f, 0.12f, 0.08f, 0.05f)
        val decays = floatArrayOf(11.5f, 15.0f, 17.5f, 22.0f, 27.0f, 34.0f, 44.0f)
        val phaseShiftA = DoubleArray(modes.size) { rng.nextDouble(0.0, 2.0 * PI) }
        val phaseShiftB = DoubleArray(modes.size) { rng.nextDouble(0.0, 2.0 * PI) }

        val hpSpark = Biquad().apply { setHighPass(2900f, 0.8f) }
        val bpScrape = Biquad()
        val bpBody = Biquad().apply { setBandPass(420f + v * 45f, 1.6f) }
        val lpSilk = Biquad().apply { setLowPass(9200f, 0.72f) }
        val peakPresence = Biquad().apply { setPeak(3400f, 1.2f, -3.5f) } // Removes ear-piercing screech
        val scratchStart = 0.008f + v * 0.004f
        val scrapeFreqStart = 3900f + v * 350f

        for (i in 0 until n) {
            val t = i.toFloat() / SAMPLE_RATE
            val white = pn.white()
            val pink = pn.next()

            // Slight downward flex pitch-bend during initial strike energy
            val flex = 1.0 + 0.018 * exp(-t * 55f)
            val fm = sin(2.0 * PI * (baseA * 2.41) * t) * exp(-t * 85f) * 0.42
            var ringA = 0f
            var ringB = 0f
            for (k in modes.indices) {
                val dec = expDecay(t, decays[k])
                val a = amps[k] * dec
                val fa = baseA * modes[k] * flex
                val fb = baseB * modes[k] * flex
                ringA += sin(2.0 * PI * fa * t + phaseShiftA[k] + fm).toFloat() * a
                ringB += sin(2.0 * PI * fb * t + phaseShiftB[k] - fm * 0.8).toFloat() * a
            }
            // Razor-sharp transient click + micro-second bounce (real double contact of ringing steel!)
            val spark1 = hpSpark.process(white) * expDecay(t, 210f) * 1.65f
            val dt2 = (t - 0.014f).coerceAtLeast(0f)
            val spark2 = if (t >= 0.014f) hpSpark.process(pink) * expDecay(dt2, 165f) * 0.65f else 0f

            // Blade sliding scrape sweeping slightly downward in pitch
            val scrapeT = (t - scratchStart).coerceAtLeast(0f)
            bpScrape.setBandPass((scrapeFreqStart - scrapeT * 5200f).coerceAtLeast(1650f), 2.1f)
            val scrape = if (t >= scratchStart) bpScrape.process(pink) * expDecay(scrapeT, 22f) * 0.95f else 0f

            // Solid crossguard & wrist shock so the hit has real physical weight
            val guardThump = sin(2.0 * PI * (185.0 * exp(-t * 28f) + 88.0) * t).toFloat() * expDecay(t, 38f) * 0.34f +
                bpBody.process(pink) * expDecay(t, 44f) * 0.72f

            val rawL = ringA * 0.68f + ringB * 0.34f + spark1 * 0.92f + spark2 * 0.6f + scrape * 0.88f + guardThump
            val rawR = ringB * 0.68f + ringA * 0.34f + spark1 * 0.76f + spark2 * 0.85f + scrape * 1.02f + guardThump * 0.94f
            l[i] = lpSilk.process(peakPresence.process(rawL))
            r[i] = lpSilk.process(rawR)
        }
        widenToStereo(l, r, earlyWet = 0.22f, roomMs = 22f, dampingHz = 4400f)
        return finalizeStereo(l, r, targetPeak = 0.84f, fadeInMs = 0.4f, fadeOutMs = 26f, reverbSend = 0.28f)
    }

    /** Meaty hit against leather/mail/flesh — distinct from metallic sword-on-sword parry! */
    fun meleeHit(v: Int, isHeavy: Boolean): StereoClip {
        val rng = Random(5827 + v * 173 + if (isHeavy) 400 else 0)
        val pn = PinkNoise(rng)
        val dur = if (isHeavy) 0.34f else 0.24f
        val n = (SAMPLE_RATE * dur).toInt()
        val l = FloatArray(n)
        val r = FloatArray(n)
        val lpFlesh = Biquad().apply { setLowPass(if (isHeavy) 240f else 310f, 0.9f) }
        val bpCut = Biquad().apply { setBandPass(1650f + v * 190f, 1.3f) }
        val bpMail = Biquad().apply { setBandPass(4200f + v * 280f, 2.2f) }
        for (i in 0 until n) {
            val t = i.toFloat() / SAMPLE_RATE
            val noise = pn.next()
            val white = pn.white()
            val punchHz = if (isHeavy) 88.0 else 118.0
            val punch = sin(2.0 * PI * (punchHz * exp(-t * 16f) + 48.0) * t).toFloat() * expDecay(t, if (isHeavy) 16f else 24f) * (if (isHeavy) 0.88f else 0.62f)
            val flesh = lpFlesh.process(noise) * expDecay(t, 20f) * 1.45f
            val slice = bpCut.process(white) * expDecay(t, 46f) * (if (isHeavy) 0.72f else 0.96f)
            val mailCrunch = bpMail.process(noise) * expDecay(t, 38f) * 0.52f
            val ringHint = sin(2.0 * PI * (1850.0 + v * 160.0) * t).toFloat() * expDecay(t, 48f) * 0.08f
            val s = punch + flesh + slice + mailCrunch + ringHint
            l[i] = s * 0.97f + mailCrunch * 0.14f
            r[i] = s * 0.97f - mailCrunch * 0.10f
        }
        widenToStereo(l, r, earlyWet = 0.18f, roomMs = 20f, dampingHz = 2800f)
        return finalizeStereo(l, r, targetPeak = 0.84f, fadeInMs = 0.5f, fadeOutMs = 18f, reverbSend = 0.22f)
    }

    /** Heavy mace / two-handed axe / shield-shove crunching impact. */
    fun heavyBash(v: Int): StereoClip {
        val rng = Random(6091 + v * 193)
        val pn = PinkNoise(rng)
        val dur = 0.42f
        val n = (SAMPLE_RATE * dur).toInt()
        val l = FloatArray(n)
        val r = FloatArray(n)
        val lpSub = Biquad().apply { setLowPass(195f, 1.0f) }
        val bpPlate = Biquad().apply { setBandPass(840f + v * 130f, 1.4f) }
        val hpCrunch = Biquad().apply { setHighPass(2200f, 0.85f) }
        val dentF = 580.0 + v * 65.0
        for (i in 0 until n) {
            val t = i.toFloat() / SAMPLE_RATE
            val noise = pn.next()
            val sub = sin(2.0 * PI * (78.0 * exp(-t * 11f) + 40.0) * t).toFloat() * expDecay(t, 11.5f) * 0.92f
            val thump = lpSub.process(noise) * expDecay(t, 12f) * 1.55f
            val crunch = bpPlate.process(noise) * expDecay(t, 28f) * 0.95f
            val splinters = hpCrunch.process(pn.white()) * expDecay(t, 52f) * 0.58f
            val plateDent = (sin(2.0 * PI * dentF * t).toFloat() * 0.16f +
                sin(2.0 * PI * dentF * 1.63 * t).toFloat() * 0.11f) * expDecay(t, 18f)
            l[i] = sub + thump + crunch * 1.04f + splinters * 0.9f + plateDent * 0.85f
            r[i] = sub + thump + crunch * 0.94f + splinters * 1.05f + plateDent * 1.1f
        }
        widenToStereo(l, r, earlyWet = 0.24f, roomMs = 28f, dampingHz = 2200f)
        return finalizeStereo(l, r, targetPeak = 0.90f, fadeInMs = 0.5f, fadeOutMs = 28f, reverbSend = 0.34f)
    }

    /** Massive siege battering-ram slam against heavy iron-banded oak fortress gate. */
    fun gateSlam(v: Int): StereoClip {
        val rng = Random(6619 + v * 157)
        val pn = PinkNoise(rng)
        val dur = 0.92f
        val n = (SAMPLE_RATE * dur).toInt()
        val l = FloatArray(n)
        val r = FloatArray(n)
        val lpBoom = Biquad().apply { setLowPass(145f, 1.1f) }
        val bpTimber = Biquad().apply { setBandPass(440f + v * 60f, 1.6f) }
        val hpCrack = Biquad().apply { setHighPass(1400f, 0.85f) }
        for (i in 0 until n) {
            val t = i.toFloat() / SAMPLE_RATE
            val noise = pn.next()
            val boom = sin(2.0 * PI * (58.0 * exp(-t * 5.5f) + 34.0) * t).toFloat() * expDecay(t, 4.8f) * 1.15f +
                lpBoom.process(noise) * expDecay(t, 6.2f) * 1.45f
            val timber = bpTimber.process(noise) * expDecay(t, 12f) * 1.15f
            val crack = hpCrack.process(pn.white()) * expDecay(t, 28f) * 0.72f
            val chain = sin(2.0 * PI * (720.0 + v * 40.0) * t).toFloat() * expDecay(t, 9f) * 0.14f
            l[i] = boom + timber * 1.05f + crack * 0.92f + chain
            r[i] = boom + timber * 0.92f + crack * 1.08f + chain * 0.7f
        }
        widenToStereo(l, r, earlyWet = 0.36f, roomMs = 42f, dampingHz = 1850f)
        return finalizeStereo(l, r, targetPeak = 0.92f, fadeInMs = 1f, fadeOutMs = 80f, reverbSend = 0.48f)
    }

    /** Boiling oil pouring from gatehouse murder-holes: explosive sizzle + roaring flame crackle. */
    fun oilSizzle(v: Int): StereoClip {
        val rng = Random(6947 + v * 89)
        val pn = PinkNoise(rng)
        val dur = 0.88f
        val n = (SAMPLE_RATE * dur).toInt()
        val l = FloatArray(n)
        val r = FloatArray(n)
        val hpSteam = Biquad().apply { setHighPass(2200f, 0.75f) }
        val bpFlame = Biquad().apply { setBandPass(620f, 1.1f) }
        for (i in 0 until n) {
            val t = i.toFloat() / SAMPLE_RATE
            val env = (1f - exp(-t * 16f)) * expDecay(t, 2.3f)
            val steam = hpSteam.process(pn.white()) * env * 0.92f
            val roar = bpFlame.process(pn.next()) * env * 0.85f
            val pop = if (rng.nextFloat() < 0.008f) (rng.nextFloat() * 2f - 1f) * 0.75f * env else 0f
            l[i] = steam * 0.95f + roar + pop
            r[i] = steam * 1.05f + roar * 0.95f - pop * 0.6f
        }
        widenToStereo(l, r, earlyWet = 0.28f, roomMs = 28f, dampingHz = 4200f)
        return finalizeStereo(l, r, targetPeak = 0.80f, fadeOutMs = 60f, reverbSend = 0.30f)
    }

    // ---- 3. Shield Defense ----

    /** Authentic oak plank shield block with iron umbo/boss ring & leather arm-strap jolt. */
    fun shieldBlock(v: Int): StereoClip {
        val rng = Random(9029 + v * 179)
        val pn = PinkNoise(rng)
        val dur = 0.27f
        val n = (SAMPLE_RATE * dur).toInt()
        val l = FloatArray(n)
        val r = FloatArray(n)
        val bpWood = Biquad().apply { setBandPass(290f + v * 32f, 2.4f) }
        val lpCavity = Biquad().apply { setLowPass(560f, 0.9f) }
        val bpBoss = Biquad().apply { setBandPass(1950f + v * 210f, 2.6f) }
        val hpDeflect = Biquad().apply { setHighPass(3200f, 0.9f) }
        val bossF = 1120.0 + v * 135.0
        for (i in 0 until n) {
            val t = i.toFloat() / SAMPLE_RATE
            val noise = pn.next()
            val plankBody = sin(2.0 * PI * (152.0 * exp(-t * 22f) + 84.0) * t).toFloat() * expDecay(t, 28f) * 0.62f
            val oak = bpWood.process(noise) * expDecay(t, 36f) * 1.45f
            val woodTotal = lpCavity.process(plankBody + oak)
            val boss = bpBoss.process(noise) * expDecay(t, 64f) * 0.62f +
                (sin(2.0 * PI * bossF * t).toFloat() * 0.08f + sin(2.0 * PI * bossF * 2.19 * t).toFloat() * 0.06f) * expDecay(t, 24f)
            val deflect = hpDeflect.process(pn.white()) * expDecay(t, 120f) * 0.62f
            l[i] = woodTotal + boss * 0.92f + deflect * 1.05f
            r[i] = woodTotal * 0.95f + boss * 1.08f + deflect * 0.85f
        }
        widenToStereo(l, r, earlyWet = 0.20f, roomMs = 20f, dampingHz = 2800f)
        return finalizeStereo(l, r, targetPeak = 0.84f, fadeInMs = 0.4f, fadeOutMs = 18f, reverbSend = 0.24f)
    }

    // ---- 4. Bows, Crossbows, Javelins & Arrow Impacts (NO more "tung" arrows!) ----

    /** Real medieval longbow release: Karplus-Strong hemp string twang + yew limb snap + rushing fletching zip. */
    fun bowShoot(v: Int): StereoClip {
        val rng = Random(10037 + v * 191)
        val pn = PinkNoise(rng)
        val dur = 0.30f
        val n = (SAMPLE_RATE * dur).toInt()
        val stringWave = pluckString(freqHz = 128f + v * 13f, length = n, rng = rng, damping = 0.986f, brightness = 0.42f, pluckPos = 0.30f)
        val l = FloatArray(n)
        val r = FloatArray(n)
        val lpBow = Biquad().apply { setLowPass(950f, 0.85f) }
        val bpZip = Biquad()
        val bpFletch = Biquad()
        for (i in 0 until n) {
            val t = i.toFloat() / SAMPLE_RATE
            val noise = pn.next()
            // Warm wooden yew-limb release thump + Karplus-Strong hemp bowstring
            val stringLayer = lpBow.process(stringWave[i] * expDecay(t, 15f) * 1.25f)
            val limbSnap = sin(2.0 * PI * (180.0 * exp(-t * 42f) + 76.0) * t).toFloat() * expDecay(t, 45f) * 0.34f
            // Accelerating feathered-shaft air zip with realistic Doppler drop
            val dt = (t - 0.015f).coerceAtLeast(0f)
            val zipHz = (3200f + v * 280f) * exp(-dt * 4.5f)
            bpZip.setBandPass(zipHz.coerceAtLeast(780f), 2.2f)
            bpFletch.setBandPass((1650f - dt * 2800f).coerceAtLeast(520f), 3.0f)
            val zipEnv = exp(-((t - 0.075f) * (t - 0.075f)) / 0.0052f)
            val fletchEnv = exp(-((t - 0.11f) * (t - 0.11f)) / 0.0068f)
            val air = bpZip.process(noise) * zipEnv * 1.15f + bpFletch.process(pn.white()) * fletchEnv * 0.48f
            val pan = (t / dur) * 0.34f
            l[i] = stringLayer + limbSnap + air * (0.95f - pan)
            r[i] = stringLayer * 0.96f + limbSnap + air * (0.65f + pan)
        }
        widenToStereo(l, r, earlyWet = 0.16f, roomMs = 18f, dampingHz = 3600f)
        return finalizeStereo(l, r, targetPeak = 0.78f, fadeInMs = 0.8f, fadeOutMs = 18f, reverbSend = 0.18f)
    }

    /** Crisp mechanical medieval crossbow: iron trigger clack + tight cord snap + sharp bolt hiss. */
    fun crossbowShoot(v: Int): StereoClip {
        val rng = Random(10429 + v * 149)
        val pn = PinkNoise(rng)
        val dur = 0.24f
        val n = (SAMPLE_RATE * dur).toInt()
        val prod = pluckString(freqHz = 215f + v * 18f, length = n, rng = rng, damping = 0.980f, brightness = 0.65f, pluckPos = 0.22f)
        val l = FloatArray(n)
        val r = FloatArray(n)
        val hpClack = Biquad().apply { setHighPass(2400f, 1.0f) }
        val bpBolt = Biquad()
        for (i in 0 until n) {
            val t = i.toFloat() / SAMPLE_RATE
            val clack = hpClack.process(pn.white()) * expDecay(t, 240f) * 1.25f
            val snap = prod[i] * expDecay(t, 24f) * 1.10f +
                sin(2.0 * PI * (260.0 * exp(-t * 50f) + 92.0) * t).toFloat() * expDecay(t, 52f) * 0.42f
            val boltHz = (4200f + v * 260f) * exp(-t * 6.5f)
            bpBolt.setBandPass(boltHz.coerceAtLeast(1100f), 2.8f)
            val boltEnv = exp(-((t - 0.045f) * (t - 0.045f)) / 0.0024f)
            val bolt = bpBolt.process(pn.white()) * boltEnv * 1.18f
            val s = clack + snap + bolt
            l[i] = s * 0.96f
            r[i] = s * 1.02f
        }
        widenToStereo(l, r, earlyWet = 0.14f, roomMs = 16f, dampingHz = 3800f)
        return finalizeStereo(l, r, targetPeak = 0.80f, fadeInMs = 0.4f, fadeOutMs = 14f, reverbSend = 0.16f)
    }

    /** Heavy thrown javelin: cloth-arm throw whoosh + low ash-shaft Doppler whistle. */
    fun javelinThrow(v: Int): StereoClip {
        val rng = Random(10711 + v * 127)
        val pn = PinkNoise(rng)
        val dur = 0.30f
        val n = (SAMPLE_RATE * dur).toInt()
        val l = FloatArray(n)
        val r = FloatArray(n)
        val bp = Biquad()
        for (i in 0 until n) {
            val t = i.toFloat() / SAMPLE_RATE
            val p = t / dur
            val env = sin(PI * p).toFloat().let { it * it }
            bp.setBandPass(620f + 780f * sin(PI * p).toFloat() + v * 90f, 1.9f)
            val s = bp.process(pn.next()) * env * 1.38f
            l[i] = s * (0.95f - 0.28f * p)
            r[i] = s * (0.68f + 0.32f * p)
        }
        return finalizeStereo(l, r, targetPeak = 0.72f, fadeOutMs = 16f, reverbSend = 0.15f)
    }

    /** Arrow/bolt thudding deep into an oak shield (wood thwack + vibrating ash shaft tail!). */
    fun arrowShieldImpact(v: Int): StereoClip {
        val rng = Random(10867 + v * 163)
        val pn = PinkNoise(rng)
        val dur = 0.24f
        val n = (SAMPLE_RATE * dur).toInt()
        val l = FloatArray(n)
        val r = FloatArray(n)
        val bpOak = Biquad().apply { setBandPass(420f + v * 55f, 2.8f) }
        val hpTip = Biquad().apply { setHighPass(2200f, 1.0f) }
        for (i in 0 until n) {
            val t = i.toFloat() / SAMPLE_RATE
            val noise = pn.next()
            val thwack = bpOak.process(noise) * expDecay(t, 44f) * 1.65f +
                sin(2.0 * PI * (190.0 * exp(-t * 32f) + 98.0) * t).toFloat() * expDecay(t, 38f) * 0.56f
            val tip = hpTip.process(pn.white()) * expDecay(t, 160f) * 0.58f
            // Vibrating embedded wooden arrow shaft wobble!
            val shaftWob = sin(2.0 * PI * (38.0 + v * 5.0) * t).toFloat() *
                sin(2.0 * PI * (340.0 + v * 28.0) * t).toFloat() * expDecay(t, 16f) * 0.16f
            val s = thwack + tip + shaftWob
            l[i] = s * 0.98f + shaftWob * 0.2f
            r[i] = s * 0.95f - shaftWob * 0.2f
        }
        widenToStereo(l, r, earlyWet = 0.16f, roomMs = 18f, dampingHz = 2600f)
        return finalizeStereo(l, r, targetPeak = 0.78f, fadeInMs = 0.4f, fadeOutMs = 16f, reverbSend = 0.18f)
    }

    /** Arrow/bolt striking armor/flesh: crisp bodkin *thwip-thud* with tiny mail clink (NOT a sword ping!). */
    fun arrowBodyImpact(v: Int): StereoClip {
        val rng = Random(10993 + v * 139)
        val pn = PinkNoise(rng)
        val dur = 0.18f
        val n = (SAMPLE_RATE * dur).toInt()
        val l = FloatArray(n)
        val r = FloatArray(n)
        val lpThud = Biquad().apply { setLowPass(360f, 0.9f) }
        val bpRip = Biquad().apply { setBandPass(1850f + v * 220f, 1.8f) }
        for (i in 0 until n) {
            val t = i.toFloat() / SAMPLE_RATE
            val thud = lpThud.process(pn.next()) * expDecay(t, 36f) * 1.45f +
                sin(2.0 * PI * (145.0 * exp(-t * 36f) + 64.0) * t).toFloat() * expDecay(t, 44f) * 0.45f
            val rip = bpRip.process(pn.white()) * expDecay(t, 76f) * 0.92f
            val s = thud + rip
            l[i] = s * 0.96f
            r[i] = s * 1.02f
        }
        return finalizeStereo(l, r, targetPeak = 0.74f, fadeInMs = 0.4f, fadeOutMs = 14f, reverbSend = 0.15f)
    }

    // ---- 5. Cavalry, Falling Armor, Drums & Horns ----

    /** Staggered multi-horse gallop thunder with turf thuds, sharp hooves, and faint harness jingle. */
    fun cavalryCharge(v: Int): StereoClip {
        val rng = Random(7043 + v * 227)
        val pn = PinkNoise(rng)
        val dur = 0.92f
        val n = (SAMPLE_RATE * dur).toInt()
        val l = FloatArray(n)
        val r = FloatArray(n)
        val lpTurf = Biquad().apply { setLowPass(195f, 0.95f) }
        val bpHoof = Biquad().apply { setBandPass(740f + v * 70f, 2.0f) }
        val hpTack = Biquad().apply { setHighPass(3600f, 1.2f) }
        val times = floatArrayOf(0.00f, 0.09f, 0.17f, 0.30f, 0.39f, 0.48f, 0.61f, 0.71f, 0.05f, 0.14f, 0.24f, 0.35f, 0.44f, 0.54f, 0.66f, 0.77f)
        val weights = floatArrayOf(1.0f, 0.76f, 0.90f, 0.96f, 0.78f, 0.88f, 0.82f, 0.68f, 0.55f, 0.48f, 0.58f, 0.52f, 0.48f, 0.52f, 0.44f, 0.36f)
        val pans = FloatArray(times.size) { (rng.nextFloat() * 1.4f - 0.7f) }
        for (i in 0 until n) {
            val t = i.toFloat() / SAMPLE_RATE
            val noise = pn.next()
            var sl = 0f
            var sr = 0f
            for (h in times.indices) {
                val dt = t - times[h]
                if (dt >= 0f && dt < 0.09f) {
                    val turf = lpTurf.process(noise) * expDecay(dt, 38f) * 1.35f
                    val snap = bpHoof.process(noise) * expDecay(dt, 72f) * 0.82f
                    val tack = if (h % 3 == 0) hpTack.process(noise) * expDecay(dt, 95f) * 0.16f else 0f
                    val hit = (turf + snap + tack) * weights[h]
                    val pan = pans[h]
                    sl += hit * (0.6f - pan * 0.35f)
                    sr += hit * (0.6f + pan * 0.35f)
                }
            }
            val rumbleEnv = sin(PI * (t / dur)).toFloat().coerceAtLeast(0f)
            val rumble = lpTurf.process(noise) * rumbleEnv * 0.44f
            l[i] = sl * 0.80f + rumble
            r[i] = sr * 0.80f + rumble * 0.95f
        }
        widenToStereo(l, r, earlyWet = 0.24f, roomMs = 30f, dampingHz = 1800f)
        return finalizeStereo(l, r, targetPeak = 0.86f, fadeOutMs = 45f, reverbSend = 0.28f)
    }

    /** Armored soldier collapse: heavy earth thud + staggered chainmail/plate cascade. */
    fun deathFall(v: Int): StereoClip {
        val rng = Random(8039 + v * 107)
        val pn = PinkNoise(rng)
        val dur = 0.38f
        val n = (SAMPLE_RATE * dur).toInt()
        val l = FloatArray(n)
        val r = FloatArray(n)
        val lpGround = Biquad().apply { setLowPass(230f, 0.9f) }
        val bpArmor = Biquad().apply { setBandPass(1350f + v * 180f, 2.0f) }
        val hpMail = Biquad().apply { setHighPass(3000f, 0.9f) }
        for (i in 0 until n) {
            val t = i.toFloat() / SAMPLE_RATE
            val noise = pn.next()
            val thud = lpGround.process(noise) * expDecay(t, 13f) * 1.45f +
                sin(2.0 * PI * (82.0 * exp(-t * 14f) + 38.0) * t).toFloat() * expDecay(t, 14f) * 0.48f
            val clatter1 = if (t > 0.04f) bpArmor.process(noise) * expDecay(t - 0.04f, 24f) * 0.56f else 0f
            val clatter2 = if (t > 0.11f) hpMail.process(noise) * expDecay(t - 0.11f, 34f) * 0.34f else 0f
            l[i] = thud + clatter1 * 1.05f + clatter2 * 0.82f
            r[i] = thud + clatter1 * 0.88f + clatter2 * 1.12f
        }
        widenToStereo(l, r, earlyWet = 0.22f, roomMs = 24f, dampingHz = 2100f)
        return finalizeStereo(l, r, targetPeak = 0.72f, fadeOutMs = 28f, reverbSend = 0.24f)
    }

    /** Deep medieval tabor/war drum double-strike: stretched calfskin + felt mallet + rim shell + gut snare. */
    fun orderDrum(v: Int): StereoClip {
        val rng = Random(12037 + v * 127)
        val pn = PinkNoise(rng)
        val dur = 0.58f
        val n = (SAMPLE_RATE * dur).toInt()
        val l = FloatArray(n)
        val r = FloatArray(n)
        val lpSkin = Biquad().apply { setLowPass(240f, 1.0f) }
        val bpRim = Biquad().apply { setBandPass(560f + v * 60f, 2.2f) }
        val hpSnare = Biquad().apply { setHighPass(2600f, 0.9f) }
        val beats = floatArrayOf(0f, 0.135f)
        val amps = floatArrayOf(1.0f, 0.78f)
        for (i in 0 until n) {
            val t = i.toFloat() / SAMPLE_RATE
            val noise = pn.next()
            var s = 0f
            for (b in beats.indices) {
                val dt = t - beats[b]
                if (dt >= 0f) {
                    val f = (78.0 + v * 5.0) * (1.0 + 0.52 * exp(-dt * 24f))
                    val membrane = (sin(2.0 * PI * f * dt).toFloat() * 0.78f +
                        sin(2.0 * PI * f * 1.59 * dt).toFloat() * 0.22f) * expDecay(dt, 9.2f)
                    val felt = lpSkin.process(noise) * expDecay(dt, 32f) * 0.95f
                    val rim = bpRim.process(noise) * expDecay(dt, 62f) * 0.42f
                    val snare = hpSnare.process(pn.white()) * expDecay(dt, 22f) * 0.18f
                    s += (membrane + felt + rim + snare) * amps[b]
                }
            }
            l[i] = s * 0.85f
            r[i] = s * 0.82f
        }
        widenToStereo(l, r, earlyWet = 0.28f, roomMs = 36f, dampingHz = 1800f)
        return finalizeStereo(l, r, targetPeak = 0.86f, fadeOutMs = 45f, reverbSend = 0.42f)
    }

    /** Regal distant medieval war horn ensemble: lip-buzz transient, warm brass formants, fifth harmony & valley tail. */
    fun warHorn(v: Int): StereoClip {
        val rng = Random(11083 + v * 251)
        val pn = PinkNoise(rng)
        val dur = 2.05f
        val n = (SAMPLE_RATE * dur).toInt()
        val l = FloatArray(n)
        val r = FloatArray(n)
        val lpL = Biquad()
        val lpR = Biquad()
        val bpFormant = Biquad().apply { setBandPass(480f, 1.3f) }
        val bpBreath = Biquad().apply { setBandPass(760f, 1.2f) }
        val root = when (v % 3) {
            0 -> 146.83 // D3
            1 -> 130.81 // C3
            else -> 164.81 // E3
        }
        val freqs = doubleArrayOf(root, root * 1.0035, root * 1.498)
        val phases = DoubleArray(freqs.size)
        val harm = floatArrayOf(0.55f, 0.34f, 0.22f, 0.13f, 0.08f, 0.05f, 0.03f)
        for (i in 0 until n) {
            val t = i.toFloat() / SAMPLE_RATE
            val atk = 1f - expDecay(t, 5.2f)
            val rel = if (t < 1.08f) 1f else expDecay(t - 1.08f, 2.2f)
            val env = atk * rel
            val scoop = 1.0 - 0.032 * exp(-t * 8.5f)
            val vib = 1.0 + 0.0055 * sin(2.0 * PI * 4.6 * t) * (1.0 - exp(-t * 2.5f))
            var hornL = 0f
            var hornR = 0f
            for (k in freqs.indices) {
                val delay = if (k == 2) 0.24f else 0f
                if (t < delay) continue
                val lt = t - delay
                val voiceEnv = if (k == 2) ((lt / 0.38f).coerceIn(0f, 1f) * 0.42f) else 0.72f
                phases[k] += (freqs[k] * scoop * vib) / SAMPLE_RATE
                var vSum = 0f
                for (h in harm.indices) {
                    val brassScale = if (h >= 2) (0.45f + 0.55f * env) else 1f
                    vSum += sin(2.0 * PI * phases[k] * (h + 1)).toFloat() * harm[h] * brassScale
                }
                val ch = vSum * voiceEnv
                when (k) {
                    0 -> { hornL += ch * 0.9f; hornR += ch * 0.65f }
                    1 -> { hornL += ch * 0.65f; hornR += ch * 0.9f }
                    else -> { hornL += ch * 0.8f; hornR += ch * 0.8f }
                }
            }
            val noise = pn.next()
            val breath = bpBreath.process(noise) * (0.07f + 0.14f * (1f - atk))
            val buzz = bpFormant.process(noise) * expDecay(t, 12f) * 0.18f
            val cut = 460f + env * 1120f
            lpL.setLowPass(cut, 0.85f)
            lpR.setLowPass(cut * 0.97f, 0.85f)
            l[i] = lpL.process(hornL + breath + buzz) * env
            r[i] = lpR.process(hornR + breath * 0.95f + buzz) * env
        }
        widenToStereo(l, r, earlyWet = 0.34f, roomMs = 58f, dampingHz = 1950f)
        return finalizeStereo(l, r, targetPeak = 0.86f, fadeInMs = 8f, fadeOutMs = 180f, reverbSend = 0.62f)
    }

    // ---- 6. Economy, Professions & Musical Stingers ----

    /** Cascaded silver denar clink cluster + soft leather pouch brush. */
    fun coins(v: Int): StereoClip {
        val rng = Random(13001 + v * 71)
        val pn = PinkNoise(rng)
        val dur = 0.42f
        val n = (SAMPLE_RATE * dur).toInt()
        val l = FloatArray(n)
        val r = FloatArray(n)
        val count = 8
        val hits = FloatArray(count) { it * 0.032f + rng.nextFloat() * 0.022f }
        val freqs = DoubleArray(count) { 2800.0 + rng.nextDouble(0.0, 2200.0) }
        val pans = FloatArray(count) { rng.nextFloat() * 0.8f - 0.4f }
        val bpPouch = Biquad().apply { setBandPass(900f, 1.4f) }
        val lpSilk = Biquad().apply { setLowPass(6800f, 0.72f) }
        for (i in 0 until n) {
            val t = i.toFloat() / SAMPLE_RATE
            val pouch = bpPouch.process(pn.next()) * expDecay(t, 12f) * 0.24f
            var clL = pouch
            var clR = pouch
            for (k in 0 until count) {
                val dt = t - hits[k]
                if (dt >= 0f && dt < 0.16f) {
                    val f = freqs[k]
                    val clink = (sin(2.0 * PI * f * dt).toFloat() * 0.42f +
                        sin(2.0 * PI * f * 1.49 * dt).toFloat() * 0.22f +
                        sin(2.0 * PI * f * 2.27 * dt).toFloat() * 0.12f) * expDecay(dt, 34f)
                    val p = pans[k]
                    clL += clink * (0.6f - p * 0.4f)
                    clR += clink * (0.6f + p * 0.4f)
                }
            }
            l[i] = lpSilk.process(clL)
            r[i] = clR
        }
        widenToStereo(l, r, earlyWet = 0.15f, roomMs = 16f, dampingHz = 4200f)
        return finalizeStereo(l, r, targetPeak = 0.68f, fadeOutMs = 26f, reverbSend = 0.18f)
    }

    /** Authentic blacksmith anvil ring with heavy iron hammer strike + ember hiss. */
    fun forgeHammer(v: Int): StereoClip {
        val rng = Random(13093 + v * 83)
        val pn = PinkNoise(rng)
        val dur = 0.72f
        val n = (SAMPLE_RATE * dur).toInt()
        val l = FloatArray(n)
        val r = FloatArray(n)
        val f0 = 760.0 + v * 52.0
        val ratios = doubleArrayOf(1.0, 1.88, 2.74, 3.92, 5.18)
        val amps = floatArrayOf(0.24f, 0.20f, 0.14f, 0.09f, 0.05f)
        val dec = floatArrayOf(5.2f, 7.6f, 10.5f, 14.5f, 19.0f)
        val lp = Biquad().apply { setLowPass(320f, 0.9f) }
        val hp = Biquad().apply { setHighPass(2800f, 0.8f) }
        for (i in 0 until n) {
            val t = i.toFloat() / SAMPLE_RATE
            val noise = pn.next()
            var anvil = 0f
            for (k in ratios.indices) {
                anvil += sin(2.0 * PI * f0 * ratios[k] * t).toFloat() * amps[k] * expDecay(t, dec[k])
            }
            val thud = lp.process(noise) * expDecay(t, 28f) * 0.90f
            val spark = hp.process(pn.white()) * expDecay(t, 125f) * 0.52f
            val rebound = if (t > 0.14f) anvil * 0.22f * expDecay(t - 0.14f, 12f) else 0f
            l[i] = anvil + thud + spark * 1.1f + rebound
            r[i] = anvil * 0.94f + thud + spark * 0.85f + rebound * 0.85f
        }
        widenToStereo(l, r, earlyWet = 0.28f, roomMs = 36f, dampingHz = 3200f)
        return finalizeStereo(l, r, targetPeak = 0.80f, fadeOutMs = 60f, reverbSend = 0.36f)
    }

    fun alePour(v: Int): StereoClip {
        val rng = Random(14029 + v * 61)
        val pn = PinkNoise(rng)
        val dur = 0.44f
        val n = (SAMPLE_RATE * dur).toInt()
        val l = FloatArray(n)
        val r = FloatArray(n)
        val bp = Biquad()
        for (i in 0 until n) {
            val t = i.toFloat() / SAMPLE_RATE
            val p = t / dur
            val env = sin(PI * p).toFloat()
            val f = 340f + 460f * p + 155f * sin(t * 42f)
            bp.setBandPass(f, 3.6f)
            val glug = bp.process(pn.next()) * env * 1.35f
            val fizz = pn.white() * env * 0.08f
            l[i] = glug + fizz
            r[i] = glug * 0.96f - fizz * 0.5f
        }
        return finalizeStereo(l, r, targetPeak = 0.72f, fadeOutMs = 30f, reverbSend = 0.14f)
    }

    fun harvest(v: Int): StereoClip {
        val rng = Random(15031 + v * 47)
        val pn = PinkNoise(rng)
        val dur = 0.22f
        val n = (SAMPLE_RATE * dur).toInt()
        val l = FloatArray(n)
        val r = FloatArray(n)
        val bp = Biquad().apply { setBandPass(1850f + v * 260f, 1.4f) }
        for (i in 0 until n) {
            val t = i.toFloat() / SAMPLE_RATE
            val s = bp.process(pn.next()) * expDecay(t, 14f) * 1.25f
            l[i] = s * 0.92f
            r[i] = s * 1.04f
        }
        return finalizeStereo(l, r, targetPeak = 0.68f, fadeOutMs = 16f, reverbSend = 0.12f)
    }

    /** Cathedral cast-bronze bell peal using real minor-third partial ratios. */
    fun marriageBells(): StereoClip {
        val dur = 2.4f
        val n = (SAMPLE_RATE * dur).toInt()
        val l = FloatArray(n)
        val r = FloatArray(n)
        val hits = floatArrayOf(0.0f, 0.36f, 0.74f, 1.12f)
        val freqs = doubleArrayOf(392.0, 493.88, 587.33, 783.99)
        val pans = floatArrayOf(-0.35f, 0.35f, -0.15f, 0.15f)
        for (i in 0 until n) {
            val t = i.toFloat() / SAMPLE_RATE
            var sl = 0f
            var sr = 0f
            for (k in hits.indices) {
                val dt = t - hits[k]
                if (dt >= 0f) {
                    val f = freqs[k]
                    val bell = sin(2.0 * PI * f * 0.5 * dt).toFloat() * 0.20f * expDecay(dt, 1.1f) +
                        sin(2.0 * PI * f * dt).toFloat() * 0.36f * expDecay(dt, 1.8f) +
                        sin(2.0 * PI * f * 1.189 * dt).toFloat() * 0.15f * expDecay(dt, 2.3f) +
                        sin(2.0 * PI * f * 1.50 * dt).toFloat() * 0.12f * expDecay(dt, 2.7f) +
                        sin(2.0 * PI * f * 2.00 * dt).toFloat() * 0.18f * expDecay(dt, 3.3f)
                    val p = pans[k]
                    sl += bell * (0.65f - p * 0.35f)
                    sr += bell * (0.65f + p * 0.35f)
                }
            }
            l[i] = sl * 0.55f
            r[i] = sr * 0.55f
        }
        widenToStereo(l, r, earlyWet = 0.36f, roomMs = 64f, dampingHz = 2800f)
        return finalizeStereo(l, r, targetPeak = 0.80f, fadeOutMs = 260f, reverbSend = 0.68f)
    }

    /** Crisp medieval harp arpeggio + warm rising brass swell for level-ups & promotions. */
    fun levelUp(): StereoClip {
        val rng = Random(16111)
        val dur = 1.65f
        val n = (SAMPLE_RATE * dur).toInt()
        val l = FloatArray(n)
        val r = FloatArray(n)
        val notes = floatArrayOf(293.66f, 369.99f, 440.00f, 587.33f, 739.99f) // D major pentatonic flourish
        for (k in notes.indices) {
            val start = (k * 0.085f * SAMPLE_RATE).toInt()
            val len = (n - start).coerceAtLeast(1)
            val str = pluckString(notes[k], len, rng, damping = 0.9965f, brightness = 0.58f, pluckPos = 0.24f)
            val pan = -0.45f + k * 0.22f
            for (i in 0 until len) {
                val s = str[i] * 0.38f
                l[start + i] += s * (0.65f - pan * 0.35f)
                r[start + i] += s * (0.65f + pan * 0.35f)
            }
        }
        // Subtle warm fifth horn pad entering behind the harp
        val lp = Biquad().apply { setLowPass(950f, 0.8f) }
        for (i in 0 until n) {
            val t = i.toFloat() / SAMPLE_RATE
            val padEnv = (1f - expDecay(t, 3.2f)) * expDecay(t, 1.85f) * 0.22f
            val pad = lp.process(
                (sin(2.0 * PI * 146.83 * t).toFloat() * 0.6f + sin(2.0 * PI * 220.0 * t).toFloat() * 0.4f) * padEnv
            )
            l[i] += pad
            r[i] += pad
        }
        widenToStereo(l, r, earlyWet = 0.32f, roomMs = 52f, dampingHz = 3400f)
        return finalizeStereo(l, r, targetPeak = 0.80f, fadeOutMs = 200f, reverbSend = 0.58f)
    }

    /** Full noble brass & timpani cadence for victory fanfares or solemn defeat tolls. */
    fun brassCadence(major: Boolean): StereoClip {
        val rng = Random(if (major) 17011 else 17093)
        val pn = PinkNoise(rng)
        val dur = if (major) 2.25f else 2.45f
        val n = (SAMPLE_RATE * dur).toInt()
        val l = FloatArray(n)
        val r = FloatArray(n)
        val lp = Biquad()
        val lpDrum = Biquad().apply { setLowPass(220f, 0.9f) }
        val freqs = if (major) {
            doubleArrayOf(146.83, 220.00, 293.66, 369.99, 440.00) // Noble D major horn chorus
        } else {
            doubleArrayOf(110.00, 130.81, 164.81, 220.00) // Solemn A minor lament
        }
        val harm = floatArrayOf(0.54f, 0.32f, 0.18f, 0.10f, 0.05f)
        val phases = DoubleArray(freqs.size)
        for (i in 0 until n) {
            val t = i.toFloat() / SAMPLE_RATE
            val env = (1f - expDecay(t, 4.6f)) * expDecay((t - dur * 0.38f).coerceAtLeast(0f), 1.9f)
            var sL = 0f
            var sR = 0f
            for (k in freqs.indices) {
                val delay = k * (if (major) 0.085f else 0.22f)
                if (t < delay) continue
                val lt = t - delay
                val vib = 1.0 + 0.0045 * sin(2.0 * PI * 4.5 * lt)
                phases[k] += (freqs[k] * vib) / SAMPLE_RATE
                var vSum = 0f
                for (h in harm.indices) {
                    vSum += sin(2.0 * PI * phases[k] * (h + 1)).toFloat() * harm[h]
                }
                val ch = vSum * (1f - expDecay(lt, 7.2f))
                val pan = (k.toFloat() / freqs.size - 0.5f) * 0.6f
                sL += ch * (0.65f - pan * 0.35f)
                sR += ch * (0.65f + pan * 0.35f)
            }
            // Timpani bloom (or funeral bronze bell toll on defeat!)
            val perc = if (major) {
                val d = lpDrum.process(pn.next()) * expDecay(t, 8f) * 0.85f +
                    sin(2.0 * PI * (73.42 * (1.0 + 0.3 * exp(-t * 16f))) * t).toFloat() * expDecay(t, 5.2f) * 0.42f
                d
            } else {
                (sin(2.0 * PI * 110.0 * t).toFloat() * 0.26f * expDecay(t, 0.9f) +
                    sin(2.0 * PI * 220.0 * t).toFloat() * 0.14f * expDecay(t, 1.4f) +
                    sin(2.0 * PI * 261.6 * t).toFloat() * 0.10f * expDecay(t, 1.9f))
            }
            lp.setLowPass(380f + env * (if (major) 1180f else 620f), 0.85f)
            l[i] = lp.process((sL + perc) / freqs.size * 1.4f) * env
            r[i] = (sR + perc) / freqs.size * 1.3f * env
        }
        widenToStereo(l, r, earlyWet = 0.36f, roomMs = 66f, dampingHz = 2300f)
        return finalizeStereo(l, r, targetPeak = 0.86f, fadeOutMs = 280f, reverbSend = 0.65f)
    }
}
